package qualityoflife.dynamite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * Smoke or fumes that spread from one spot, stay for a while and then get thinner until they are gone. They fill the open space
 * around the spot, also around corners, but do not get through walls or into water.
 */
public class GasCloud extends Entity {
	/** In ticks, until it is as big as it gets, and from when on it gets thinner. */
	private static final int SPREADING = 15;
	private static final int THINNING = 50;
	private static final float LARGEST = 8.0F;
	/** Most of it stays above the ground, so its middle is higher than the spot it comes from. */
	private static final float LIFT = 0.3F;
	/** How far everybody can see in it, in blocks. */
	public static final double SIGHT = 3.0;
	/** Thinner smoke hides nobody. */
	private static final float HIDING = 0.4F;
	/**
	 * How long somebody stays dizzy after leaving it, in ticks. In the last 3 seconds the picture calms down already, so it has
	 * to be a little more for those who are still in it.
	 */
	public static final int NAUSEA = 80;

	private static final EntityDataAccessor<Integer> GAS = SynchedEntityData.defineId(GasCloud.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(GasCloud.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(GasCloud.class, EntityDataSerializers.LONG);
	private static final EntityDataAccessor<Integer> DURATION = SynchedEntityData.defineId(GasCloud.class, EntityDataSerializers.INT);

	/** All smoke on the server, because mobs ask all the time whether they can see somebody. */
	private static final List<GasCloud> SMOKE = new ArrayList<>();

	private LongSet filled = LongSet.of();
	private long lastFilled = Long.MIN_VALUE;

	public GasCloud(EntityType<? extends GasCloud> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	static void initialize() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SMOKE.clear());
	}

	/** Lets it out here. In water it comes to nothing. */
	public static void release(ServerLevel level, Vec3 spot, Gas gas, float radius, int duration) {
		BlockPos opening = findOpening(level, BlockPos.containing(spot));

		if (opening == null) {
			level.sendParticles(ParticleTypes.BUBBLE, spot.x, spot.y, spot.z, 30, 0.4, 0.4, 0.4, 0.1);
			level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.6F);
			return;
		}

		level.playSound(null, spot.x, spot.y, spot.z, gas.sound(), SoundSource.BLOCKS, radius > 5.0F ? 2.0F : 1.2F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		GasCloud near = level.getEntitiesOfClass(GasCloud.class, new AABB(opening).inflate(LARGEST), cloud -> cloud.gas() == gas && cloud.isAlive() && cloud.isAbout(opening, radius))
				.stream().min(Comparator.comparingDouble(cloud -> cloud.distanceToSqr(spot))).orElse(null);

		if (near != null) {
			near.thicken(radius, duration);
			return;
		}

		GasCloud cloud = new GasCloud(Dynamite.GAS_CLOUD, level);
		cloud.snapTo(Vec3.atCenterOf(opening));
		cloud.entityData.set(GAS, gas.ordinal());
		cloud.entityData.set(RADIUS, radius);
		cloud.entityData.set(DURATION, duration);
		cloud.entityData.set(START, level.getGameTime());
		level.addFreshEntity(cloud);
	}

	/** This spot, or one beside it if something is in the way. */
	private static @Nullable BlockPos findOpening(ServerLevel level, BlockPos spot) {
		if (!level.getFluidState(spot).isEmpty()) {
			return null;
		}

		if (isOpen(level, spot)) {
			return spot;
		}

		for (Direction side : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN}) {
			if (isOpen(level, spot.relative(side))) {
				return spot.relative(side);
			}
		}

		return null;
	}

	/** It gets through leaves and past fences, slabs and doors, but not through whole blocks, or into mud and soul sand. */
	private static boolean isOpen(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getFluidState().isEmpty() && (state.is(BlockTags.LEAVES) || !state.isCollisionShapeFullBlock(level, pos) && !state.isSolidRender());
	}

	/** Whether another cloud from there would be more or less the same. Many explosions at once should not make many clouds. */
	private boolean isAbout(BlockPos other, float otherRadius) {
		Vec3 there = Vec3.atCenterOf(other);
		return position().closerThan(there, Math.max(radius(), otherRadius) * 0.6)
				&& level().clip(new ClipContext(position(), there, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}

	private void thicken(float otherRadius, int duration) {
		long now = level().getGameTime();
		int left = this.entityData.get(DURATION) - age();
		this.entityData.set(RADIUS, Math.min(Math.max(radius(), otherRadius) + 0.5F, LARGEST));
		// It does not have to spread again.
		int age = Math.min(age(), SPREADING);
		this.entityData.set(START, now - age);
		this.entityData.set(DURATION, Math.max(left, duration) + age);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(GAS, Gas.SMOKE.ordinal());
		data.define(RADIUS, 1.0F);
		data.define(START, 0L);
		data.define(DURATION, 0);
	}

	public Gas gas() {
		return this.entityData.get(GAS) == Gas.SULFUR.ordinal() ? Gas.SULFUR : Gas.SMOKE;
	}

	public float radius() {
		return this.entityData.get(RADIUS);
	}

	private int age() {
		return (int) Mth.clamp(level().getGameTime() - this.entityData.get(START), 0L, Integer.MAX_VALUE);
	}

	/** From 1 down to 0 when it is gone. */
	public float thickness() {
		return Mth.clamp((this.entityData.get(DURATION) - age()) / (float) THINNING, 0.0F, 1.0F);
	}

	/** Every block of open space that it has reached. */
	public LongSet filled() {
		return this.filled;
	}

	public boolean fills(BlockPos pos) {
		return this.filled.contains(pos.asLong());
	}

	@Override
	public void tick() {
		super.tick();
		long now = level().getGameTime();
		boolean spreading = age() <= SPREADING + 1;

		// Walls can fall and doors can close, but not that often.
		if (this.lastFilled == Long.MIN_VALUE || now - this.lastFilled >= (spreading ? 2 : 10)) {
			this.lastFilled = now;
			fill();
		}

		if (level() instanceof ServerLevel level) {
			if (age() >= this.entityData.get(DURATION)) {
				discard();
			} else if (gas() == Gas.SULFUR) {
				if (this.tickCount % 5 == 0) {
					makeDizzy(level);
				}
			} else if (!SMOKE.contains(this)) {
				SMOKE.add(this);
			}
		}
	}

	private void fill() {
		float share = 1.0F - Math.min(age() / (float) SPREADING, 1.0F);
		double reach = radius() * (1.0F - share * share * share) + 0.3;
		Vec3 middle = position().add(0.0, radius() * LIFT, 0.0);
		BlockPos start = blockPosition();
		LongSet reached = new LongOpenHashSet();
		Queue<BlockPos> next = new ArrayDeque<>();

		for (BlockPos pos : findSources(start)) {
			reached.add(pos.asLong());
			next.add(pos);
		}

		while (!next.isEmpty()) {
			BlockPos pos = next.remove();

			for (Direction side : Direction.values()) {
				BlockPos beside = pos.relative(side);

				if (!reached.contains(beside.asLong()) && Vec3.atCenterOf(beside).closerThan(middle, reach) && isOpen(level(), beside)) {
					reached.add(beside.asLong());
					next.add(beside);
				}
			}
		}

		this.filled = reached;
	}

	/** Where it spreads from. If something was put on the spot where it came from, the rest of it is still there. */
	private List<BlockPos> findSources(BlockPos start) {
		if (isOpen(level(), start)) {
			return List.of(start);
		}

		// Nothing is filled yet if it was just loaded.
		Stream<BlockPos> before = this.filled.isEmpty() ? Direction.stream().map(start::relative) : this.filled.longStream().mapToObj(BlockPos::of);
		return before.filter(pos -> isOpen(level(), pos)).toList();
	}

	private void makeDizzy(ServerLevel level) {
		if (thickness() < HIDING) {
			return;
		}

		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(blockPosition()).inflate(radius() * (1.0F + LIFT) + 1.0F), EntitySelector.NO_SPECTATORS)) {
			MobEffectInstance dizzy = victim.getEffect(MobEffects.NAUSEA);

			if (victim.isAlive() && victim.isAffectedByPotions() && fills(BlockPos.containing(victim.getEyePosition())) && (dizzy == null || dizzy.endsWithin(NAUSEA - 5))) {
				victim.addEffect(new MobEffectInstance(MobEffects.NAUSEA, NAUSEA));
			}
		}
	}

	/** Whether there is so much smoke between these two places that nobody can see from one to the other. */
	public static boolean hides(Level level, Vec3 from, Vec3 to) {
		if (level.isClientSide() || SMOKE.isEmpty()) {
			return false;
		}

		Vec3 way = to.subtract(from);
		double distance = way.length();

		if (distance <= SIGHT) {
			return false;
		}

		List<GasCloud> between = SMOKE.stream().filter(cloud -> cloud.level() == level && !cloud.isRemoved() && cloud.thickness() >= HIDING
				&& new AABB(cloud.blockPosition()).inflate(cloud.radius() * (1.0F + LIFT) + 1.0F).intersects(from, to)).toList();

		if (between.isEmpty()) {
			return false;
		}

		int steps = Mth.ceil(distance * 2.0);
		double smoke = 0.0;

		for (int i = 0; i < steps; i++) {
			BlockPos pos = BlockPos.containing(from.add(way.scale((i + 0.5) / steps)));

			if (between.stream().anyMatch(cloud -> cloud.fills(pos))) {
				smoke += distance / steps;
			}
		}

		return smoke > SIGHT;
	}

	@Override
	public void onRemoval(RemovalReason reason) {
		super.onRemoval(reason);

		if (!level().isClientSide()) {
			SMOKE.remove(this);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putInt("gas", this.entityData.get(GAS));
		output.putFloat("radius", radius());
		output.putInt("age", age());
		output.putInt("duration", this.entityData.get(DURATION));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(GAS, input.getIntOr("gas", 0));
		this.entityData.set(RADIUS, Mth.clamp(input.getFloatOr("radius", 3.0F), 1.0F, LARGEST));
		this.entityData.set(START, level().getGameTime() - input.getIntOr("age", 0));
		this.entityData.set(DURATION, input.getIntOr("duration", 0));
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	public boolean ignoreExplosion(Explosion explosion) {
		return true;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE_ENTITY;
	}
}
