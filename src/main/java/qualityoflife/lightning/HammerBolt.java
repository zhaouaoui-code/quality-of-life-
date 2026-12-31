package qualityoflife.lightning;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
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
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.SporeEffects;

/**
 * The attack of a charged hammer over a long distance. Its owner gathers lightning in it for a while, and then it shoots
 * straight to where they look, hits the first one there, and jumps on to a few others close by. The entity only is what can be
 * seen of it, for a moment. It is where the hammer is, because far away nothing may be ticking.
 */
public class HammerBolt extends Entity {
	/** About as far as an arrow from a fully drawn bow can fly. */
	public static final double RANGE = 120.0;
	/** The strongest leaders of zombies have almost 100 health, and armor doesn't help against it. */
	public static final float DAMAGE = 100.0F;
	/** For bosses, and those who almost are. The ender dragon only loses that much at its head, as with every weapon. */
	public static final float BOSS_DAMAGE = 25.0F;
	/** Two hearts for those that it jumps to. */
	public static final float ARC_DAMAGE = 4.0F;
	/** How far it jumps. */
	public static final double ARC_REACH = 4.0;
	public static final int MOST_ARCS = 5;
	/** How long it takes to gather enough lightning. The key has to be held down for a moment before that, which makes two seconds. */
	public static final int CHARGE_TICKS = 32;
	/** How long it can be seen. */
	public static final int VISIBLE_TICKS = 12;
	/** Everyone gets to know how a player swings their arm. This is how they can tell that a bolt came out of the hammer. */
	public static final SwingAnimation SHOT = new SwingAnimation(SwingAnimationType.WHACK, 9);

	/** Who gathers lightning right now. */
	public static final AttachmentType<BoltCharge> CHARGING = AttachmentRegistry.create(QualityOfLife.id("bolt_charge"),
			builder -> builder.syncWith(BoltCharge.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static final int COOLDOWN = 30;
	/** How much it wears the hammer down. */
	private static final int WEAR = 2;
	/** It goes this far at once, and only where the world is loaded. */
	private static final double STEP = 16.0;
	/** The same as for arrows: how far off it can be. */
	private static final double MARGIN = 0.3;
	private static final int CRACKLE_EVERY = 8;

	private static final Vector3fc NOTHING = new Vector3f();
	/** From the hammer to where it hits. */
	private static final EntityDataAccessor<Vector3fc> WAY = SynchedEntityData.defineId(HammerBolt.class, EntityDataSerializers.VECTOR3);
	/** From the hammer to those that it jumps to. */
	private static final List<EntityDataAccessor<Vector3fc>> ARCS = new ArrayList<>();

	static {
		for (int i = 0; i < MOST_ARCS; i++) {
			ARCS.add(SynchedEntityData.defineId(HammerBolt.class, EntityDataSerializers.VECTOR3));
		}
	}

	/** Where it ends, and who is there. */
	private record Hit(Vec3 spot, @Nullable Entity target) {
	}

	public HammerBolt(EntityType<? extends HammerBolt> type, Level level) {
		super(type, level);
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(BoltRequest.TYPE, BoltRequest.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BoltRequest.TYPE, (request, context) -> {
			switch (request.action()) {
				case CHARGE -> startCharging(context.player());
				case SHOOT -> release(context.player());
				case STOP -> stopCharging(context.player());
			}
		});
	}

	/** Begins to gather lightning if the player can do that right now. Returns whether they do. */
	public static boolean startCharging(ServerPlayer player) {
		InteractionHand hand = ThorsHammerItem.findHammer(player);

		if (hand == null || !canCharge(player, hand)) {
			return false;
		}

		BoltCharge already = player.getAttached(CHARGING);

		// Who asks twice does not begin again.
		if (already != null && already.hand() == hand) {
			return true;
		}

		player.setAttached(CHARGING, new BoltCharge(hand, player.level().getGameTime(), false));
		return true;
	}

	/** The player lets go. On a slow server it is too early for that, and then the bolt comes as soon as it can. */
	public static void release(ServerPlayer player) {
		BoltCharge charge = player.getAttached(CHARGING);

		if (charge != null) {
			player.setAttached(CHARGING, charge.release());
		}
	}

	/** Whether they let go already, but the server is slow, and the bolt is still to come. */
	public static boolean isAboutToShoot(Player player) {
		BoltCharge charge = player.getAttached(CHARGING);
		return charge != null && charge.released();
	}

	public static void stopCharging(ServerPlayer player) {
		player.removeAttached(CHARGING);
	}

	private static boolean canCharge(ServerPlayer player, InteractionHand hand) {
		return GroundSlam.canSlam(player, hand) && !ThorsHammerItem.rests(player);
	}

	/** Called in every tick of every player. */
	public static void tick(ServerPlayer player) {
		BoltCharge charge = player.getAttached(CHARGING);

		if (charge == null) {
			return;
		}

		if (!canCharge(player, charge.hand())) {
			stopCharging(player);
			return;
		}

		long ticks = player.level().getGameTime() - charge.start();

		if (ticks <= CHARGE_TICKS) {
			crackle(player, charge.hand(), ticks);
		}

		// It only costs something when it shoots.
		if (ticks >= CHARGE_TICKS && charge.released()) {
			stopCharging(player);
			shoot(player, charge.hand());
		}
	}

	/** Faster and higher, until it is ready. */
	private static void crackle(ServerPlayer player, InteractionHand hand, long ticks) {
		ServerLevel level = player.level();
		Vec3 above = player.getEyePosition().add(side(player, hand).scale(0.45)).add(0.0, 0.55, 0.0);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, above.x, above.y, above.z, 1 + (int) ticks / 12, 0.2, 0.2, 0.2, 0.15);

		if (ticks == CHARGE_TICKS) {
			play(level, above, SoundEvents.BEACON_POWER_SELECT, 0.6F, 2.0F);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, above.x, above.y, above.z, 15, 0.1, 0.1, 0.1, 0.5);
		} else if (ticks % CRACKLE_EVERY == 0) {
			play(level, above, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.3F, 0.8F + 1.1F * ticks / CHARGE_TICKS);
		}
	}

	/** Where the hand is, seen from the middle of the player. */
	static Vec3 side(ServerPlayer player, InteractionHand hand) {
		return Vec3.directionFromRotation(0.0F, player.getYRot() + (hand.asArm(player.getMainArm()) == HumanoidArm.RIGHT ? 90.0F : -90.0F));
	}

	/** Lightning from here to there that only can be seen. */
	static void show(ServerLevel level, Vec3 from, Vec3 to) {
		HammerBolt bolt = new HammerBolt(Lightning.HAMMER_BOLT, level);
		bolt.entityData.set(WAY, to.subtract(from).toVector3f());
		bolt.snapTo(from);
		level.addFreshEntity(bolt);
	}

	private static void shoot(ServerPlayer player, InteractionHand hand) {
		ServerLevel level = player.level();
		ItemStack hammer = player.getItemInHand(hand);
		Vec3 eye = player.getEyePosition();
		Hit hit = aim(level, player, eye, player.getLookAngle());
		// In front of the hand, unless there is a wall.
		Vec3 start = eye.add(player.getLookAngle().scale(Math.min(1.0, eye.distanceTo(hit.spot) / 2.0))).add(side(player, hand).scale(0.35)).subtract(0.0, 0.2, 0.0);
		HammerBolt bolt = new HammerBolt(Lightning.HAMMER_BOLT, level);
		bolt.entityData.set(WAY, hit.spot.subtract(start).toVector3f());

		ThorsHammerItem.useSlam(hammer);
		hammer.hurtWithoutBreaking(WEAR, player);
		ThorsHammerItem.rest(player, COOLDOWN);
		player.awardStat(Stats.ITEM_USED.get(hammer.getItem()));
		player.swing(hand, SHOT, true);

		if (hit.target != null) {
			strike(level, player, hit, bolt, start);
		}

		bolt.snapTo(start);
		level.addFreshEntity(bolt);
		play(level, start, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.5F, 1.7F);
		play(level, start, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0F, 1.4F);
		play(level, hit.spot, SoundEvents.LIGHTNING_BOLT_IMPACT, 2.0F, 1.0F);
		// Also for the one who shot it, who may be far away.
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, true, true, hit.spot.x, hit.spot.y, hit.spot.z, 30, 0.15, 0.15, 0.15, 0.6);
		level.gameEvent(player, GameEvent.PROJECTILE_SHOOT, start);
		level.gameEvent(player, GameEvent.PROJECTILE_LAND, hit.spot);
	}

	/** Goes on until something is in the way. */
	private static Hit aim(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look) {
		Vec3 from = eye;

		for (double way = STEP; way - STEP < RANGE; way += STEP) {
			Vec3 to = eye.add(look.scale(Math.min(way, RANGE)));

			if (!isLoaded(level, from, to)) {
				break;
			}

			BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			boolean isBlocked = block.getType() != HitResult.Type.MISS;

			if (isBlocked) {
				to = block.getLocation();
			}

			Hit hit = findTarget(level, player, from, to);

			if (hit != null || isBlocked) {
				return hit != null ? hit : new Hit(to, null);
			}

			from = to;
		}

		return new Hit(from, null);
	}

	/** Never waits for those that are still on their way. */
	private static boolean isLoaded(ServerLevel level, Vec3 from, Vec3 to) {
		for (int x = SectionPos.blockToSectionCoord(Math.min(from.x, to.x)); x <= SectionPos.blockToSectionCoord(Math.max(from.x, to.x)); x++) {
			for (int z = SectionPos.blockToSectionCoord(Math.min(from.z, to.z)); z <= SectionPos.blockToSectionCoord(Math.max(from.z, to.z)); z++) {
				if (level.getChunkSource().getChunkNow(x, z) == null) {
					return false;
				}
			}
		}

		return true;
	}

	private static @Nullable Hit findTarget(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to) {
		Hit closest = null;

		for (Entity entity : level.getEntities(player, new AABB(from, to).inflate(1.0), entity -> canHit(player, entity))) {
			Optional<Vec3> spot = findSpot(entity.getBoundingBox(), from, to);

			if (spot.isPresent() && (closest == null || spot.get().distanceToSqr(from) < closest.spot.distanceToSqr(from))) {
				closest = new Hit(spot.get(), entity);
			}
		}

		return closest;
	}

	private static Optional<Vec3> findSpot(AABB body, Vec3 from, Vec3 to) {
		AABB box = body.inflate(MARGIN);

		if (!box.contains(from)) {
			return box.clip(from, to);
		}

		// Someone who touches the player, maybe from behind.
		if (body.contains(from)) {
			return to.subtract(from).dot(body.getCenter().subtract(from)) > 0.0 ? Optional.of(from) : Optional.empty();
		}

		return body.clip(from, to);
	}

	/** Friends, pets, boats and the like are not in the way, and those who can't move because every player is too far away from them neither. */
	private static boolean canHit(ServerPlayer player, Entity entity) {
		return entity.canBeHitByProjectile() && player.level().isPositionEntityTicking(entity.blockPosition()) && (entity instanceof EndCrystal || Foes.bodyOf(entity) instanceof LivingEntity body && Foes.isFoe(player, body));
	}

	private static void strike(ServerLevel level, ServerPlayer player, Hit hit, HammerBolt bolt, Vec3 start) {
		Entity target = hit.target;
		Entity body = Foes.bodyOf(target);
		Vec3 center = body == target ? target.getBoundingBox().getCenter() : hit.spot;
		// Before it dies, because then it may be gone.
		List<Mob> others = findOthers(level, player, body, center);

		if (body instanceof LivingEntity) {
			player.setLastHurtMob(body);
		}

		if (target.hurtServer(level, level.damageSources().source(Lightning.BOLT_DAMAGE, player), body.is(SporeEffects.WARP_IMMUNE) ? BOSS_DAMAGE : DAMAGE)
				&& body instanceof LivingEntity) {
			ShockArcs.show(level, body, ChargedWeapons.SHOCK_TICKS);
		}

		DamageSource jump = level.damageSources().source(Lightning.BOLT_ARC_DAMAGE, player);
		int jumps = 0;

		for (Mob other : others) {
			if (other.hurtServer(level, jump, ARC_DAMAGE)) {
				ShockArcs.show(level, other, ChargedWeapons.SHOCK_TICKS);
				bolt.entityData.set(ARCS.get(jumps++), other.getBoundingBox().getCenter().subtract(start).toVector3f());
			}
		}
	}

	/** Like the hammer it only seeks monsters, those who attack its owner, and more of what it was meant for. */
	private static List<Mob> findOthers(ServerLevel level, ServerPlayer player, Entity target, Vec3 center) {
		return level.getEntitiesOfClass(Mob.class, new AABB(center, center).inflate(ARC_REACH), mob -> mob != target && mob.isAlive()
						&& mob.getBoundingBox().distanceToSqr(center) <= ARC_REACH * ARC_REACH && Foes.isWorthSeeking(player, mob, target.getType())
						&& ServerExplosion.getSeenPercent(center, mob) > 0.0F).stream()
				.sorted(Comparator.comparingDouble(mob -> mob.getBoundingBox().distanceToSqr(center))).limit(MOST_ARCS).toList();
	}

	private static void play(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** From here to where it hit. */
	public Vector3fc getWay() {
		return this.entityData.get(WAY);
	}

	/** From here to everyone it jumped to. */
	public List<Vector3fc> getArcs() {
		return ARCS.stream().map(this.entityData::get).filter(arc -> !arc.equals(NOTHING)).toList();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(WAY, NOTHING);
		ARCS.forEach(arc -> data.define(arc, NOTHING));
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
