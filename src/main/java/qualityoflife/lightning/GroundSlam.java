package qualityoflife.lightning;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A charged hammer hits the ground. The entity only is the lightning that then runs over the ground, for a moment. */
public class GroundSlam extends Entity {
	/** How far it reaches. */
	public static final float RADIUS = 5.0F;
	/** Five hearts for everyone, no matter how far away. */
	public static final float DAMAGE = 10.0F;
	/** First the hammer goes up, and after this many ticks it hits the ground. Clients show a swing about two ticks late. */
	public static final int WINDUP = 7;
	/** Everyone gets to know how a player swings their arm. This is how they can tell that it is a ground slam. */
	public static final SwingAnimation SMASH = new SwingAnimation(SwingAnimationType.WHACK, 12);
	/** How long its lightning can be seen. */
	public static final int VISIBLE_TICKS = 14;

	private static final double HEIGHT = 3.0;
	/** How far above the ground a player can be: a jump, and a little more. */
	private static final double DROP = 3.0;
	private static final int COOLDOWN = 30;
	/** This long before the hit, someone in the air is pulled down. */
	private static final int PULL_TICKS = 2;
	private static final double PULL_SPEED = 1.5;
	/** How much it wears the hammer down. */
	private static final int WEAR = 2;

	public GroundSlam(EntityType<? extends GroundSlam> type, Level level) {
		super(type, level);
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(SlamRequest.TYPE, SlamRequest.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SlamRequest.TYPE, (request, context) -> tryToSlam(context.player()));
	}

	/** Lifts the hammer for a ground slam if the player can do that right now. Returns whether they did. */
	public static boolean tryToSlam(ServerPlayer player) {
		InteractionHand hand = ThorsHammerItem.findHammer(player);

		if (hand == null || ThorsHammerItem.rests(player) || !canSlam(player, hand) || findGroundOrTell(player, DROP) == null) {
			return false;
		}

		ThorsHammerItem.rest(player, COOLDOWN);
		player.swing(hand, SMASH, true);
		player.resetFallDistance();
		play(player.level(), player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 0.6F);
		((SlammingPlayer) player).qualityOfLife$startSlam(hand);
		return true;
	}

	private static boolean canSlam(ServerPlayer player, InteractionHand hand) {
		ItemStack hammer = player.getItemInHand(hand);
		return hammer.getItem() instanceof ThorsHammerItem && ThorsHammerItem.slamsIn(hammer) > 0
				&& player.isAlive() && !player.isSpectator() && !player.isSleeping() && !ShockEffect.isShocked(player);
	}

	/**
	 * Called in every tick after the hammer was lifted, and the last time when it hits. Only then does it lose a charge.
	 * Returns false if the player can't go on, for example because the hammer is not in their hand any more.
	 */
	public static boolean continueSlam(ServerPlayer player, InteractionHand hand, int ticksLeft) {
		if (!canSlam(player, hand)) {
			return false;
		}

		player.resetFallDistance();

		if (ticksLeft == PULL_TICKS && !player.onGround() && !player.isPassenger()) {
			// They may have jumped off an edge since then. Nobody wants to be pulled into the void.
			if (findGroundOrTell(player, DROP + PULL_TICKS * PULL_SPEED) == null) {
				return false;
			}

			player.setDeltaMovement(player.getDeltaMovement().with(Direction.Axis.Y, -PULL_SPEED));
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}

		if (ticksLeft > 0) {
			return true;
		}

		Vec3 ground = findGroundOrTell(player, DROP);

		if (ground != null) {
			ItemStack hammer = player.getItemInHand(hand);
			ThorsHammerItem.useSlam(hammer);
			hammer.hurtWithoutBreaking(WEAR, player);
			slam(player.level(), player, ground);
		}

		return false;
	}

	private static @Nullable Vec3 findGroundOrTell(ServerPlayer player, double distance) {
		Vec3 ground = findGround(player, distance);

		if (ground == null) {
			player.sendOverlayMessage(Component.translatable(Lightning.THORS_HAMMER.getDescriptionId() + ".no_ground"));
		}

		return ground;
	}

	/** The place that a player would hit, or null if they are higher up in the air than this. */
	private static @Nullable Vec3 findGround(ServerPlayer player, double distance) {
		Entity body = player.getRootVehicle();

		if (body.onGround()) {
			return body.position();
		}

		Vec3 feet = body.position();
		BlockHitResult hit = player.level().clip(new ClipContext(feet.add(0.0, 0.1, 0.0), feet.subtract(0.0, distance, 0.0),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
	}

	private static void slam(ServerLevel level, ServerPlayer player, Vec3 center) {
		DamageSource source = level.damageSources().source(Lightning.SLAM_DAMAGE, player);
		// Seen from a little above the ground, or every carpet would be a wall.
		Vec3 eye = center.add(0.0, 0.6, 0.0);

		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(RADIUS, HEIGHT, RADIUS),
				entity -> canHurt(player, entity))) {
			Vec3 way = victim.position().subtract(center).multiply(1.0, 0.0, 1.0);
			float distance = Math.max((float) way.length() - victim.getBbWidth() / 2.0F, 0.0F);

			if (distance <= RADIUS && ServerExplosion.getSeenPercent(eye, victim) > 0.0F) {
				float power = 1.0F - distance / RADIUS;

				if (victim.hurtServer(level, source, DAMAGE)) {
					ShockArcs.show(level, victim);
					push(victim, way.lengthSqr() < 1.0E-4 ? player.getLookAngle().multiply(1.0, 0.0, 1.0) : way, power);
				}
			}
		}

		// The same dust as from the smash of a mace.
		level.levelEvent(2013, BlockPos.containing(center.subtract(0.0, 0.2, 0.0)), 750);
		play(level, center, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, 1.0F);
		play(level, center, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5F, 0.9F);
		play(level, center, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.5F, 1.3F);
		level.gameEvent(player, GameEvent.HIT_GROUND, center);

		GroundSlam lightning = new GroundSlam(Lightning.GROUND_SLAM, level);
		lightning.snapTo(center);
		level.addFreshEntity(lightning);
	}

	private static void play(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** Friends, pets and mounts are safe. */
	private static boolean canHurt(ServerPlayer player, LivingEntity entity) {
		return entity != player && !entity.isSpectator() && !(entity instanceof ArmorStand) && !player.isAlliedTo(entity)
				&& !player.isPassengerOfSameVehicle(entity) && !(entity instanceof Player other && !player.canHarmPlayer(other))
				&& !(entity instanceof OwnableEntity pet && pet.getOwner() == player);
	}

	/** Throws someone away from the middle, and up into the air. */
	private static void push(LivingEntity victim, Vec3 way, float power) {
		double strength = 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);

		if (strength > 0.0) {
			victim.push(way.normalize().scale((0.7 + 0.8 * power) * strength).add(0.0, (0.35 + 0.25 * power) * strength, 0.0));

			if (victim instanceof ServerPlayer player) {
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
			}
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
	}

	@Override
	public void tick() {
		if (!level().isClientSide() && this.tickCount >= VISIBLE_TICKS) {
			discard();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE_ENTITY;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	/** It never lives long enough to be worth saving. */
	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}
}
