package qualityoflife.lightning;

import java.util.Comparator;
import java.util.List;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;

/**
 * A charged hammer pulls its owner up into the air. They point it at the sky, and off they go. It costs a charge, like a ground
 * slam and a bolt. The way down hurts like any other fall, unless they land on somebody. Then those below get hurt instead.
 */
public final class HammerLeap {
	/** How high they get, in blocks. */
	public static final double HEIGHT = 12.0;
	/** That takes this speed, in blocks per tick. */
	public static final double SPEED = 1.5;
	/** After this many ticks they are at the top. */
	public static final int RISE_TICKS = 17;

	/** Who is on their way up, with which hand and since when. */
	public static final AttachmentType<Leap> LEAPING = AttachmentRegistry.create(QualityOfLife.id("hammer_leap"),
			builder -> builder.syncWith(Leap.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** The most that a landing does to each of those below. A ground slam does more than twice as much. */
	public static final float MOST_DAMAGE = 4.0F;
	/** How many of them it hits. */
	public static final int MOST_VICTIMS = 4;
	/** How far around the player they can be. */
	public static final float LANDING_RADIUS = 2.5F;
	private static final double LANDING_HEIGHT = 1.5;
	/** Someone counts as below the player if they are this close to them. They may have moved since the player aimed at them. */
	private static final double LANDING_ROOM = 0.5;

	/** Who has not been on the ground since their leap, and the game time when they left it. */
	private static final AttachmentType<Long> IN_THE_AIR = AttachmentRegistry.create(QualityOfLife.id("hammer_leap_landing"));

	/** It is over before they are down again, so that they can slam the ground when they land. */
	private static final int COOLDOWN = 20;
	/** For this long the game does not wonder about their speed. It is the same after a wind charge. */
	private static final int GRACE_TICKS = 40;
	/** How much space there has to be over their head. */
	private static final double ROOM = 1.0;

	/**
	 * @param hand the hand with the hammer
	 * @param start the game time when they left the ground
	 */
	public record Leap(InteractionHand hand, long start) {
		static final StreamCodec<RegistryFriendlyByteBuf, Leap> STREAM_CODEC = StreamCodec.composite(
				InteractionHand.STREAM_CODEC, Leap::hand, ByteBufCodecs.VAR_LONG, Leap::start, Leap::new);
	}

	private HammerLeap() {
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(LeapRequest.TYPE, LeapRequest.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LeapRequest.TYPE, (request, context) -> tryToLeap(context.player()));
	}

	/** Pulls the player up if they can do that right now. Returns whether they go. */
	public static boolean tryToLeap(ServerPlayer player) {
		InteractionHand hand = ThorsHammerItem.findHammer(player);
		// The first of the two taps has already lifted the hammer for a ground slam.
		boolean lifted = ((SlammingPlayer) player).qualityOfLife$isSlamming();

		if (hand == null || !lifted && ThorsHammerItem.rests(player) || !GroundSlam.canSlam(player, hand) || HammerBolt.isAboutToShoot(player)) {
			return false;
		}

		ServerLevel level = player.level();

		String problem = findProblem(level, player);

		if (problem != null) {
			// If it can't be a leap, it still is a ground slam.
			if (!lifted) {
				player.sendOverlayMessage(Component.translatable(Lightning.THORS_HAMMER.getDescriptionId() + problem));
			}

			return false;
		}

		((SlammingPlayer) player).qualityOfLife$stopSlam();
		// If the first tap was in the air, it only said that the ground is too far away.
		player.sendOverlayMessage(Component.empty());
		HammerBolt.stopCharging(player);

		if (player.isPassenger()) {
			player.stopRiding();
		}

		ItemStack hammer = player.getItemInHand(hand);
		ThorsHammerItem.useSlam(hammer);
		hammer.hurtAndBreak(1, player, hand);
		ThorsHammerItem.rest(player, COOLDOWN);
		player.awardStat(Stats.ITEM_USED.get(hammer.getItem()));
		show(level, player, hand);
		pull(player);
		player.setAttached(LEAPING, new Leap(hand, level.getGameTime()));
		player.setAttached(IN_THE_AIR, level.getGameTime());
		return true;
	}

	/** What keeps them on the ground, or null. */
	private static @Nullable String findProblem(ServerLevel level, ServerPlayer player) {
		AABB box = player.getBoundingBox();

		if (level.getBlockStates(box.deflate(1.0E-5)).anyMatch(state -> state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW))) {
			return ".stuck";
		}

		// Not where they are already: the feet of someone on a boat are a tiny bit inside of it.
		AABB above = new AABB(box.minX, box.maxY, box.minZ, box.maxX, box.maxY + ROOM, box.maxZ).deflate(1.0E-5);
		return level.noCollision(player, above) ? null : ".no_room";
	}

	private static void pull(ServerPlayer player) {
		// A wind charge from before does not make the way down any softer. The game only has to know that nobody cheats.
		player.resetCurrentImpulseContext();
		player.applyPostImpulseGraceTime(GRACE_TICKS);
		// It stops a fall, and the next one begins at the top.
		player.resetFallDistance();
		move(player, SPEED);
	}

	private static void move(ServerPlayer player, double speed) {
		// They keep running. Only their client knows how fast that is, but it tells where they are.
		Vec3 way = player.getKnownMovement();
		player.setDeltaMovement(way.x, speed, way.z);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
	}

	/** How fast they rise after this many ticks. */
	private static double speedAfter(long ticks) {
		double speed = SPEED;

		for (long i = 0; i < ticks; i++) {
			speed = (speed - 0.08) * 0.98;
		}

		return speed;
	}

	/** Lightning comes down to the hammer, and pulls it up. */
	private static void show(ServerLevel level, ServerPlayer player, InteractionHand hand) {
		Vec3 head = player.getEyePosition();
		Vec3 above = head.add(HammerBolt.side(player, hand).scale(0.45)).add(0.0, 0.3, 0.0);
		Vec3 sky = level.clip(new ClipContext(above, above.add(0.0, HEIGHT + 2.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
		HammerBolt.show(level, above, sky);

		Vec3 feet = player.position();
		level.sendParticles(ParticleTypes.GUST, feet.x, feet.y + 0.2, feet.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, feet.x, feet.y + 0.1, feet.z, 14, 0.3, 0.05, 0.3, 0.12);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, feet.x, feet.y + 0.3, feet.z, 25, 0.3, 0.2, 0.3, 0.4);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.TRIDENT_RIPTIDE_2, SoundSource.PLAYERS, 1.0F, 1.1F);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.8F, 1.5F);
		level.gameEvent(player, GameEvent.ITEM_INTERACT_FINISH, feet);
	}

	/**
	 * Called when a player hits the ground after a fall. If that was a leap and there is somebody below, those take the damage.
	 *
	 * @param distance how far they fell
	 * @return whether the player does not get hurt
	 */
	public static boolean land(ServerPlayer player, double distance) {
		float damage = Math.min(Mth.floor(distance + 1.0E-6 - player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE)), MOST_DAMAGE);

		// Until their client takes off, the server can still see the end of a jump or a step down. That is not the landing.
		if (damage <= 0.0F || player.removeAttached(IN_THE_AIR) == null || player.isSpectator()) {
			return false;
		}

		ServerLevel level = player.level();
		Vec3 feet = player.position();
		AABB below = player.getBoundingBox().inflate(LANDING_ROOM);
		DamageSource source = level.damageSources().source(Lightning.LANDING_DAMAGE, player);
		List<LivingEntity> foes = GroundSlam.findFoes(player, feet, LANDING_RADIUS, LANDING_HEIGHT).stream()
				.filter(foe -> foe.canBeSeenAsEnemy() && !foe.isInvulnerableTo(level, source))
				.sorted(Comparator.comparingDouble(foe -> GroundSlam.distance(feet, foe))).toList();

		// Somebody has to take the damage, or it stays with the player.
		if (foes.stream().noneMatch(foe -> foe.getBoundingBox().intersects(below))) {
			return false;
		}

		foes.stream().limit(MOST_VICTIMS).forEach(foe -> foe.hurtServer(level, source, damage));
		// A little of what the smash of a mace looks like.
		level.levelEvent(2013, BlockPos.containing(feet.subtract(0.0, 0.2, 0.0)), 200);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	/** Whether they are not falling any more, although they may not have felt the ground. */
	private static boolean isCaught(ServerPlayer player) {
		return player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable() || player.isPassenger() || player.isFallFlying()
				|| player.getAbilities().flying || !player.isAlive();
	}

	/** Called in every tick of every player. */
	public static void tick(ServerPlayer player) {
		Leap leap = player.getAttached(LEAPING);

		if (leap == null) {
			Long start = player.getAttached(IN_THE_AIR);

			// If the hammer left their hand right at the start, they may not even have taken off yet.
			if (start != null && player.level().getGameTime() - start >= RISE_TICKS && isCaught(player)) {
				player.removeAttached(IN_THE_AIR);
			}

			return;
		}

		long ticks = player.level().getGameTime() - leap.start();
		ItemStack hammer = player.getItemInHand(leap.hand());

		if (ticks >= RISE_TICKS || !player.isAlive() || !(hammer.getItem() instanceof ThorsHammerItem)) {
			player.removeAttached(LEAPING);
			return;
		}

		// Whoever holds on to a ladder or a vine would only climb it.
		if (ticks > 0 && player.onClimbable()) {
			move(player, speedAfter(ticks));
		}

		// If this leap was the last thing it could do, it still pulls them up, but there is no lightning in it any more.
		if (BrokenItems.isBroken(hammer)) {
			return;
		}

		Vec3 above = player.getEyePosition().add(HammerBolt.side(player, leap.hand()).scale(0.4)).add(0.0, 0.9, 0.0);
		player.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, above.x, above.y, above.z, 3, 0.1, 0.2, 0.1, 0.1);
	}
}
