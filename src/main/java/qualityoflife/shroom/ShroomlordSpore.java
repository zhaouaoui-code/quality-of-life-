package qualityoflife.shroom;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;

/**
 * A glowing spore that the shroomlord shoots. It flies in a slight arc, and bursts at whatever it hits. Whoever is close to that
 * is poisoned, burns, is locked in by plants, or is blown away, depending on the kind of mushroom that it comes from.
 */
public class ShroomlordSpore extends Projectile {
	/** For whoever it hits directly. */
	public static final float DAMAGE = 3.0F;
	/** Blocks a tick. */
	public static final double SPEED = 1.0;
	/** How much faster it falls with each tick. */
	public static final double WEIGHT = 0.01;
	/** How far away from where it bursts it still does something to somebody. */
	public static final double REACH = 2.0;
	private static final int LIFETIME = 80;
	/** Someone it only just misses is hit as well. */
	private static final double MARGIN = 0.2;
	private static final double VISIBLE = 96.0;

	/** In ticks. */
	private static final int POISON = 80;
	private static final float BURN_SECONDS = 2.0F;

	/** How fast the wind blows people away from the shroomlord, in blocks a tick. Those on the ground lose much of it in the first tick. Both end up about seven blocks further back. */
	public static final double PUSH = 1.4;
	public static final double PUSH_IN_AIR = 0.9;
	/** And up. */
	public static final double LIFT = 0.4;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ShroomlordSpore.class, EntityDataSerializers.INT);

	/** Whom the wind has blown away already. All spores that he shoots at once share this, because they don't burst in the same tick, and each would push a little further. */
	private Set<LivingEntity> blown = new HashSet<>();

	public ShroomlordSpore(EntityType<? extends ShroomlordSpore> type, Level level) {
		super(type, level);
	}

	public ShroomlordSpore(Level level, @Nullable Entity owner, MushroomType kind, Vec3 spot) {
		this(Shrooms.SHROOMLORD_SPORE, level);
		setOwner(owner);
		this.entityData.set(KIND, kind.ordinal());
		setPos(spot);
	}

	/** One of several that he shoots at once. */
	ShroomlordSpore together(Set<LivingEntity> blown) {
		this.blown = blown;
		return this;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(KIND, MushroomType.BROWN.ordinal());
	}

	public MushroomType getKind() {
		return kind(this.entityData.get(KIND));
	}

	static MushroomType kind(int number) {
		MushroomType[] kinds = MushroomType.values();
		return kinds[Mth.clamp(number, 0, kinds.length - 1)];
	}

	/** The color that each kind glows in, so that everyone can see what is coming. Those of the spore items are too dark for that. */
	public static int glow(MushroomType kind) {
		return switch (kind) {
			case BROWN -> 0xFFC48A;
			case RED -> 0xFF5548;
			case WARPED -> 0x3EFFE6;
			case CRIMSON -> 0xFF7A1C;
		};
	}

	@Override
	protected double getDefaultGravity() {
		return WEIGHT;
	}

	@Override
	public void tick() {
		super.tick();
		applyGravity();
		Vec3 from = position();
		Vec3 to = from.add(getDeltaMovement());
		BlockHitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));

		if (block.getType() != HitResult.Type.MISS) {
			to = block.getLocation();
		}

		if (level() instanceof ServerLevel level) {
			Entity target = findFirst(level, from, to);

			if (target != null && target.deflection(this) != ProjectileDeflection.NONE) {
				hitTargetOrDeflectSelf(new EntityHitResult(target));

				if (isRemoved()) {
					return;
				}
			} else if (target != null) {
				strike(level, target);
				burst(level, target.getBoundingBox().inflate(MARGIN).clip(from, to).orElse(from), Foes.bodyOf(target));
				return;
			} else if (block.getType() != HitResult.Type.MISS) {
				// Not inside of the wall, or it would be between the spores and everybody.
				Vec3 spot = to.relative(block.getDirection(), 0.1);
				onHit(block);
				burst(level, spot, null);
				return;
			} else if (this.tickCount >= LIFETIME) {
				burst(level, to, null);
				return;
			}
		} else {
			leaveTrail(from, to);
		}

		setPos(to);
		updateRotation();
		applyEffectsFromBlocks();
	}

	/** The first one on its way in this tick, or null. */
	private @Nullable Entity findFirst(ServerLevel level, Vec3 from, Vec3 to) {
		return level.getEntities(this, new AABB(from, to).inflate(1.0), entity -> canHitEntity(entity) && isOnWay(entity, from, to)).stream()
				.min(Comparator.comparingDouble(entity -> entity.getBoundingBox().getCenter().distanceToSqr(from))).orElse(null);
	}

	private static boolean isOnWay(Entity entity, Vec3 from, Vec3 to) {
		AABB box = entity.getBoundingBox().inflate(MARGIN);
		return box.contains(from) || box.clip(from, to).isPresent();
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && !(entity instanceof ShroomlordSpore) && !(entity instanceof LivingEntity living && !isVictim(living));
	}

	private boolean isVictim(LivingEntity entity) {
		return Foes.isFoe(getOwner(), entity) && !(entity instanceof Player player && player.isCreative());
	}

	private void strike(ServerLevel level, Entity target) {
		Entity owner = getOwner();
		target.hurtServer(level, level.damageSources().source(Shrooms.SHROOMLORD_SPORE_DAMAGE, this, owner == null ? this : owner), DAMAGE);
	}

	/** @param hit who was hit directly. It always gets the effect */
	private void burst(ServerLevel level, Vec3 spot, @Nullable Entity hit) {
		MushroomType kind = getKind();
		DustParticleOptions spores = new DustParticleOptions(glow(kind), 1.7F);
		level.sendParticles(spores, spot.x, spot.y, spot.z, 45, 0.7, 0.6, 0.7, 0.0);
		level.sendParticles(ParticleTypes.POOF, spot.x, spot.y, spot.z, 8, 0.3, 0.3, 0.3, 0.08);
		level.playSound(null, spot.x, spot.y, spot.z, Shrooms.SPORE_BURST, SoundSource.HOSTILE, 1.4F, 0.9F + 0.2F * this.random.nextFloat());

		switch (kind) {
			case BROWN -> level.sendParticles(ParticleTypes.MYCELIUM, spot.x, spot.y, spot.z, 40, 0.9, 0.7, 0.9, 0.0);
			case RED -> level.sendParticles(ParticleTypes.HAPPY_VILLAGER, spot.x, spot.y, spot.z, 14, 0.9, 0.6, 0.9, 0.0);
			case WARPED -> {
				level.sendParticles(ParticleTypes.GUST, spot.x, spot.y, spot.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.HOSTILE, 1.0F, 0.8F);
			}
			case CRIMSON -> level.sendParticles(ParticleTypes.FLAME, spot.x, spot.y, spot.z, 30, 0.4, 0.4, 0.4, 0.07);
		}

		for (LivingEntity victim : findVictims(level, spot, hit)) {
			infect(level, kind, victim);
		}

		discard();
	}

	private List<LivingEntity> findVictims(ServerLevel level, Vec3 spot, @Nullable Entity hit) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(REACH), entity -> entity.isAlive()
				&& isVictim(entity) && (entity == hit || entity.getBoundingBox().distanceToSqr(spot) <= REACH * REACH && isOpen(level, spot, entity)));
	}

	/** Whether there is no wall in between. */
	private boolean isOpen(ServerLevel level, Vec3 spot, LivingEntity entity) {
		return isOpen(level, spot, entity.getEyePosition()) || isOpen(level, spot, entity.getBoundingBox().getCenter()) || isOpen(level, spot, entity.position().add(0.0, 0.1, 0.0));
	}

	private boolean isOpen(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	private void infect(ServerLevel level, MushroomType kind, LivingEntity victim) {
		switch (kind) {
			case BROWN -> victim.addEffect(new MobEffectInstance(MobEffects.POISON, POISON), getEffectSource());
			case CRIMSON -> victim.igniteForSeconds(BURN_SECONDS);
			case RED -> overgrow(level, victim);
			case WARPED -> blowAway(level, victim);
		}
	}

	/** Roots hold him by his feet, and mushroom stems shoot up around him. */
	private void overgrow(ServerLevel level, LivingEntity victim) {
		// The world stays as it is where monsters may not change it.
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}

		BlockPos feet = victim.blockPosition();

		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 0, 1))) {
			BlockPos ground = GrownStems.findGround(level, pos.immutable(), 1);

			if (ground != null) {
				level.setBlockAndUpdate(ground, Mushrooms.SLOWING_ROOTS.defaultBlockState());
			}
		}

		// Without him nobody would ever take them away again.
		if (getOwner() instanceof Shroomlord lord && lord.isAlive() && lord.level() == level) {
			lord.getGrownStems().growAround(level, victim, lord.getEyePosition());
		}
	}

	/** Pushes him straight back from the shroomlord, once for all spores that were shot together. */
	private void blowAway(ServerLevel level, LivingEntity victim) {
		double strength = 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);

		if (strength <= 0.0 || victim.getType().builtInRegistryHolder().is(SporeEffects.WARP_IMMUNE) || !this.blown.add(victim)) {
			return;
		}

		Entity owner = getOwner();
		Vec3 start = victim.position();
		Vec3 way = start.subtract(owner == null ? position() : owner.position()).multiply(1.0, 0.0, 1.0);

		if (way.lengthSqr() < 1.0E-4) {
			way = getDeltaMovement().multiply(1.0, 0.0, 1.0);
		}

		way = way.normalize();
		boolean rode = victim.isPassenger();

		if (rode) {
			liftOut(level, victim, victim.getVehicle());
		}

		double speed = (victim.onGround() && !rode ? PUSH : PUSH_IN_AIR) * strength;
		victim.setDeltaMovement(way.x * speed, Math.max(victim.getDeltaMovement().y, LIFT * strength), way.z * speed);
		victim.needsSync = true;
		victim.syncVelocity = true;

		if (victim instanceof ServerPlayer player) {
			// The game would only tell his client after the first tick, when the ground has taken half of it. Whoever rode something has to learn first that he does not any more.
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
			player.syncVelocity = rode;
		}

		for (int i = 0; i < 14; i++) {
			// Around his feet and slower than he is, so that he sees them without looking through them.
			Vec3 spot = start.add(this.random.nextDouble() - 0.5, 0.5 * this.random.nextDouble(), this.random.nextDouble() - 0.5);
			// Without a number of them, this is where they fly.
			level.sendParticles(ParticleTypes.POOF, spot.x, spot.y, spot.z, 0, way.x, 0.1, way.z, 0.05 + 0.3 * this.random.nextDouble());
		}
	}

	/** Nothing that somebody rides holds him. The game would set him down beside it, maybe on the side of the shroomlord, where it would be in his way. */
	private static void liftOut(ServerLevel level, LivingEntity victim, Entity vehicle) {
		// A little above it, because the game already calls it a collision if he touches a boat.
		Vec3 top = new Vec3(victim.getX(), Math.max(victim.getY(), vehicle.getBoundingBox().maxY + 0.01), victim.getZ());
		victim.stopRiding();

		if (level.noCollision(victim, victim.getBoundingBox().move(top.subtract(victim.position())))) {
			victim.teleportTo(top.x, top.y, top.z);
		}
	}

	/** Solid ground, and nothing around him but air and harmless plants. */
	static boolean isSafe(ServerLevel level, LivingEntity victim, EntityDimensions size, BlockPos feet) {
		BlockState ground = level.getBlockState(feet.below());

		if (!level.isInWorldBounds(feet.below()) || !ground.isFaceSturdy(level, feet.below(), Direction.UP) || isDangerous(ground) || ground.is(Blocks.MAGMA_BLOCK)) {
			return false;
		}

		AABB body = size.makeBoundingBox(Vec3.atBottomCenterOf(feet));
		return level.noCollision(victim, body) && level.getWorldBorder().isWithinBounds(body)
				&& BlockPos.betweenClosedStream(body.deflate(1.0E-4)).map(level::getBlockState).allMatch(state -> state.isAir()
						|| state.getFluidState().isEmpty() && !isDangerous(state) && (state.canBeReplaced() || state.is(BlockTags.SMALL_FLOWERS) || MushroomType.of(state) != null));
	}

	private static boolean isDangerous(BlockState state) {
		return state.is(BlockTags.DANGEROUS_FOR_TELEPORTATION) || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(BlockTags.PORTALS)
				|| state.is(Blocks.CACTUS) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW);
	}

	private void leaveTrail(Vec3 from, Vec3 to) {
		DustParticleOptions spores = new DustParticleOptions(glow(getKind()), 1.1F);

		for (int i = 0; i < 4; i++) {
			Vec3 spot = from.lerp(to, this.random.nextDouble()).offsetRandom(this.random, 0.3F);
			level().addParticle(spores, spot.x, spot.y + 0.25, spot.z, 0.0, 0.0, 0.0);
		}

		if (getKind() == MushroomType.CRIMSON) {
			level().addParticle(ParticleTypes.SMALL_FLAME, from.x, from.y + 0.25, from.z, 0.0, 0.0, 0.0);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("kind", getKind().ordinal());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(KIND, input.getIntOr("kind", MushroomType.BROWN.ordinal()));
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < VISIBLE * VISIBLE;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}
}
