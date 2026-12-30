package qualityoflife.elemental;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;

/**
 * A ring of ground that jumps up and falls down again, further and further away from the middle. Whoever stands on it is
 * thrown into the air, and whoever jumps over it is not. The ground only seems to move: no block is changed.
 */
public class Earthquake extends Entity {
	/** How big it is. */
	public enum Size {
		/** Where a graze lands. As strong as the fangs of an evoker. */
		LARGE(5.5F, 6.0F, 0.55F, 0.5),
		/** Where a graze ball lands. */
		SMALL(2.5F, 4.0F, 0.35F, 0.4);

		/** How far it gets, in blocks. */
		public final float radius;
		public final float damage;
		/** How high the ground jumps, in blocks. */
		public final float height;
		/** How fast it throws someone into the air, in blocks per tick. */
		private final double push;

		Size(float radius, float damage, float height, double push) {
			this.radius = radius;
			this.damage = damage;
			this.height = height;
			this.push = push;
		}
	}

	/** How fast the ring grows, in blocks per tick. */
	public static final float SPEED = 0.35F;
	/** How wide the ring is, in blocks. */
	public static final float WIDTH = 1.5F;

	/** How far above the ground one is still thrown up. The lowest part of a jump is not enough to get over the ring. */
	private static final double REACH = 0.35;
	/** How far below the highest point of a block one can stand on it, as on the lower step of stairs. */
	private static final double STEP = 0.51;
	private static final double AWAY = 0.35;

	private static final EntityDataAccessor<Boolean> SMALL = SynchedEntityData.defineId(Earthquake.class, EntityDataSerializers.BOOLEAN);

	private @Nullable Entity owner;
	private final Set<Entity> struck = new HashSet<>();
	private @Nullable Map<BlockPos, QuakeGround.Piece> ground;

	public Earthquake(EntityType<? extends Earthquake> type, Level level) {
		super(type, level);
	}

	/** Starts one on the ground at this place. */
	public static void start(ServerLevel level, Vec3 center, Size size, @Nullable Entity owner) {
		Earthquake quake = new Earthquake(Elementals.EARTHQUAKE, level);
		quake.owner = owner;
		quake.entityData.set(SMALL, size == Size.SMALL);
		quake.snapTo(center);
		level.addFreshEntity(quake);
		level.playSound(null, center.x, center.y, center.z, Elementals.QUAKE_SOUND, SoundSource.HOSTILE,
				size == Size.SMALL ? 0.7F : 1.2F, size == Size.SMALL ? 1.3F : 0.9F);
		level.gameEvent(owner, GameEvent.HIT_GROUND, center);
	}

	public Size size() {
		return this.entityData.get(SMALL) ? Size.SMALL : Size.LARGE;
	}

	/** The ground that it runs over. Both sides find it on their own. */
	private Map<BlockPos, QuakeGround.Piece> ground() {
		if (this.ground == null) {
			this.ground = QuakeGround.around(level(), position(), size().radius);
		}

		return this.ground;
	}

	/** Calls this with every block of the ground that is in the air right now, and how high it is, from 0 to 1. */
	public void forEachLifted(float partialTick, BiConsumer<BlockPos, Float> action) {
		double front = (this.tickCount + partialTick) * SPEED;

		for (QuakeGround.Piece piece : ground().values()) {
			double way = (front - piece.distance()) / WIDTH;

			if (way > 0.0 && way < 1.0) {
				action.accept(piece.pos(), (float) Math.sin(way * Math.PI));
			}
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(SMALL, false);
	}

	@Override
	public void tick() {
		double front = this.tickCount * SPEED;

		if (level() instanceof ServerLevel level) {
			shake(level, front);

			if (front - WIDTH > size().radius) {
				discard();
			}
		} else {
			throwDust(front);
		}
	}

	private void shake(ServerLevel level, double front) {
		float radius = size().radius;
		Vec3 center = position();

		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius + 1.0),
				entity -> entity.isAlive() && !this.struck.contains(entity) && Foes.isFoe(this.owner, entity) && isOnRing(entity, front))) {
			this.struck.add(victim);
			DamageSource source = level.damageSources().source(Elementals.QUAKE_DAMAGE, this, this.owner == null ? this : this.owner);

			if (victim.hurtServer(level, source, size().damage)) {
				push(victim, victim.position().subtract(center).multiply(1.0, 0.0, 1.0));
			}
		}
	}

	/** Whether the ground below someone is just being thrown up. */
	private boolean isOnRing(LivingEntity entity, double front) {
		AABB box = entity.getBoundingBox();

		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, 0.0, box.minZ), BlockPos.containing(box.maxX, 0.0, box.maxZ))) {
			QuakeGround.Piece piece = ground().get(pos);

			if (piece != null && piece.distance() <= front && piece.distance() > front - WIDTH && box.minY - piece.top() <= REACH && box.minY - piece.top() >= -STEP) {
				return true;
			}
		}

		return false;
	}

	/** Throws someone up into the air, and a little away from the middle. */
	private void push(LivingEntity victim, Vec3 way) {
		double strength = 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);

		if (strength > 0.0) {
			Vec3 movement = victim.getDeltaMovement();
			Vec3 away = way.normalize().scale(AWAY * strength);
			victim.setDeltaMovement(movement.x + away.x, Math.max(movement.y, size().push * strength), movement.z + away.z);
			victim.needsSync = true;

			if (victim instanceof ServerPlayer player) {
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
			}
		}
	}

	private void throwDust(double front) {
		for (QuakeGround.Piece piece : ground().values()) {
			if (piece.distance() <= front && piece.distance() > front - SPEED) {
				BlockState state = level().getBlockState(piece.pos());

				if (state.getRenderShape() != RenderShape.INVISIBLE) {
					for (int i = 0; i < 3; i++) {
						level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), piece.pos().getX() + this.random.nextDouble(), piece.top() + 0.1,
								piece.pos().getZ() + this.random.nextDouble(), 0.0, 0.15 + 0.15 * this.random.nextDouble(), 0.0);
					}
				}
			}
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
