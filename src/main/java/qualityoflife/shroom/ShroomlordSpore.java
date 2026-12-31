package qualityoflife.shroom;

import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.entity.Mob;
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
 * is poisoned, burns, is locked in by plants, or finds himself somewhere else, depending on the kind of mushroom that it comes from.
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

	/** In blocks, how far away from the shroomlord it takes people. */
	public static final double MIN_WARP = 8.0;
	public static final double MAX_WARP = 14.0;
	/** How much higher or lower they can end up. */
	public static final int MAX_WARP_CLIMB = 6;
	/** And at least this far from where he was, or he would hardly notice it. */
	public static final double MIN_WARP_STEP = 4.0;
	private static final int WARP_ATTEMPTS = 64;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ShroomlordSpore.class, EntityDataSerializers.INT);

	public ShroomlordSpore(EntityType<? extends ShroomlordSpore> type, Level level) {
		super(type, level);
	}

	public ShroomlordSpore(Level level, @Nullable Entity owner, MushroomType kind, Vec3 spot) {
		this(Shrooms.SHROOMLORD_SPORE, level);
		setOwner(owner);
		this.entityData.set(KIND, kind.ordinal());
		setPos(spot);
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
			case WARPED -> level.sendParticles(ParticleTypes.REVERSE_PORTAL, spot.x, spot.y, spot.z, 40, 0.3, 0.3, 0.3, 0.12);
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
			case WARPED -> warp(level, victim);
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

	/** Takes him away from the shroomlord. If there is no safe place for that he just stays. */
	private void warp(ServerLevel level, LivingEntity victim) {
		if (victim.getType().builtInRegistryHolder().is(SporeEffects.WARP_IMMUNE)) {
			return;
		}

		Entity owner = getOwner();
		Vec3 refuge = findRefuge(level, victim, owner == null ? position() : owner.position());

		if (refuge == null) {
			return;
		}

		victim.stopRiding();
		showWarp(level, victim);

		if (victim instanceof Mob mob) {
			mob.getNavigation().stop();
		}

		victim.teleportTo(refuge.x, refuge.y, refuge.z);
		victim.setDeltaMovement(Vec3.ZERO);
		victim.resetFallDistance();
		showWarp(level, victim);
	}

	private static void showWarp(ServerLevel level, LivingEntity victim) {
		level.sendParticles(ParticleTypes.PORTAL, victim.getX(), victim.getY(0.5), victim.getZ(), 40, 0.3, 0.6, 0.3, 0.3);
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	/** A safe place this far from the center, rather behind him than elsewhere, that he can see or that is under the open sky. If all of them are close to him, it is one of those. */
	private static @Nullable Vec3 findRefuge(ServerLevel level, LivingEntity victim, Vec3 center) {
		double away = Mth.atan2(victim.getZ() - center.z, victim.getX() - center.x);
		Vec3 near = null;

		for (int i = 0; i < WARP_ATTEMPTS; i++) {
			// Looks further and further around him.
			double angle = away + (victim.getRandom().nextDouble() - 0.5) * 2.0 * Math.PI * Math.min(1.0, (i + 16.0) / WARP_ATTEMPTS);
			double distance = Mth.lerp(victim.getRandom().nextDouble(), MIN_WARP + 1.0, MAX_WARP - 1.0);
			BlockPos start = BlockPos.containing(center.x + distance * Math.cos(angle), victim.getY(), center.z + distance * Math.sin(angle));

			if (!level.isLoaded(start) || !level.getWorldBorder().isWithinBounds(start)) {
				continue;
			}

			for (int step = 0; step <= MAX_WARP_CLIMB; step++) {
				for (BlockPos pos : List.of(start.above(step), start.below(step))) {
					Vec3 spot = Vec3.atBottomCenterOf(pos);

					if (isSafe(level, victim, victim.getDimensions(victim.getPose()), pos) && (level.canSeeSky(pos) || canSee(level, victim, spot.add(0.0, victim.getEyeHeight(), 0.0)))) {
						if (victim.position().subtract(spot).horizontalDistance() >= MIN_WARP_STEP) {
							return spot;
						}

						near = near == null ? spot : near;
					}
				}
			}
		}

		return near;
	}

	private static boolean canSee(ServerLevel level, LivingEntity victim, Vec3 spot) {
		return level.clip(new ClipContext(victim.getEyePosition(), spot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, victim)).getType() == HitResult.Type.MISS;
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
