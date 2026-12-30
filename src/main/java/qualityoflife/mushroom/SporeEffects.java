package qualityoflife.mushroom;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.sapling.GrowingPlant;

/** What each spore ball does where it lands. */
public final class SporeEffects {
	/** Bosses and near-bosses, which warped spore balls cannot move. */
	public static final TagKey<EntityType<?>> WARP_IMMUNE = TagKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("warp_immune"));

	/** Natural ground that red spore balls grow plants on. Built floors are left alone. */
	public static final TagKey<Block> RED_SPORES_GROW_ON = TagKey.create(Registries.BLOCK, QualityOfLife.id("red_spores_grow_on"));

	private static final double WARP_REACH = 3.0;
	private static final double WARP_DISTANCE = 6.0;
	private static final int RING_POINTS = 24;
	private static final int MAX_DROP = 24;
	private static final int FIRE_RADIUS = 5;
	private static final int PLANT_RADIUS = 4;
	private static final int PLANT_COUNT = 24;
	private static final int PLANT_ATTEMPTS = 100;
	private static final int TREE_COUNT = 2;
	private static final int TREE_ATTEMPTS = 12;
	private static final int ROOT_RADIUS = 2;
	/** How many blocks above its foot even the lowest tree needs. */
	private static final int LOWEST_TREE = 4;

	private static final List<TreeGrower> TREES = List.of(
			TreeGrower.OAK, TreeGrower.BIRCH, TreeGrower.SPRUCE, TreeGrower.ACACIA);
	private static final List<Block> CROPS = List.of(
			Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS, Blocks.MELON_STEM, Blocks.PUMPKIN_STEM);
	private static final List<Block> WILD_PLANTS = List.of(
			Blocks.SHORT_GRASS, Blocks.FERN, Blocks.DANDELION, Blocks.POPPY, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY,
			Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.SWEET_BERRY_BUSH);

	private SporeEffects() {
	}

	public static void burst(MushroomType type, ServerLevel level, Vec3 center, BlockPos pos, @Nullable Entity thrower) {
		splat(type, level, center);

		switch (type) {
			case WARPED -> warp(level, center, thrower);
			case CRIMSON -> burn(level, dropToGround(level, pos), thrower);
			case RED -> grow(level, dropToGround(level, pos), thrower);
			case BROWN -> root(level, dropToGround(level, pos), thrower);
		}
	}

	/** The ball bursting: a puff of spores in its color, a ring rolling outwards, and bits of mushroom. */
	private static void splat(MushroomType type, ServerLevel level, Vec3 center) {
		DustParticleOptions spores = new DustParticleOptions(type.sporeColor, 1.6F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, type.block.defaultBlockState()), center.x, center.y + 0.2, center.z, 30, 0.2, 0.2, 0.2, 0.15);
		level.sendParticles(spores, center.x, center.y + 0.4, center.z, 40, 0.4, 0.3, 0.4, 0.0);
		level.sendParticles(ParticleTypes.POOF, center.x, center.y + 0.2, center.z, 8, 0.2, 0.1, 0.2, 0.05);

		for (int i = 0; i < RING_POINTS; i++) {
			double angle = Math.TAU * i / RING_POINTS;
			level.sendParticles(spores, center.x + Math.cos(angle) * 1.3, center.y + 0.15, center.z + Math.sin(angle) * 1.3, 2, 0.05, 0.05, 0.05, 0.0);
		}

		level.playSound(null, center.x, center.y, center.z, SoundEvents.FUNGUS_BREAK, SoundSource.BLOCKS, 1.5F, 0.7F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.BLOCKS, 0.7F, 1.3F);
	}

	/** A ball can hit a wall, tree or flying mob, so find the ground below. */
	private static BlockPos dropToGround(ServerLevel level, BlockPos pos) {
		for (int down = 0; down <= MAX_DROP; down++) {
			if (isGround(level, pos.below(down + 1))) {
				return pos.below(down);
			}
		}

		return pos;
	}

	/** Whether roots and plants can sit on this block. Farmland and paths are a little lower than a full block. */
	static boolean isGround(LevelReader level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isFaceSturdy(level, pos, Direction.UP) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH);
	}

	/** Teleports every mob near the landing spot 6 blocks away from the thrower, but never the thrower. */
	private static void warp(ServerLevel level, Vec3 center, @Nullable Entity thrower) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y + 0.5, center.z, 60, 1.0, 0.5, 1.0, 0.1);
		AABB area = AABB.ofSize(center, WARP_REACH * 2, WARP_REACH * 2, WARP_REACH * 2);

		for (Mob target : level.getEntitiesOfClass(Mob.class, area, mob -> canWarp(mob))) {
			Vec3 away = target.position().subtract(thrower == null ? center : thrower.position()).multiply(1.0, 0.0, 1.0);

			if (away.lengthSqr() < 1.0E-4) {
				away = new Vec3(1.0, 0.0, 0.0);
			}

			target.stopRiding();
			warpBack(level, target, away.normalize());
		}
	}

	/** Whoever carries a player stays, because the player would be moved along. */
	private static boolean canWarp(Mob mob) {
		return mob.isAlive() && mob.countPlayerPassengers() == 0 && !mob.getType().builtInRegistryHolder().is(WARP_IMMUNE);
	}

	private static void warpBack(ServerLevel level, Mob target, Vec3 direction) {
		// A wall or drop can block the full distance, so settle for the furthest free spot.
		for (double distance = WARP_DISTANCE; distance >= 1.0; distance--) {
			for (int up = 0; up <= 3; up++) {
				Vec3 goal = target.position().add(direction.scale(distance)).add(0.0, up, 0.0);

				if (level.noCollision(target, target.getBoundingBox().move(goal.subtract(target.position())))) {
					target.getNavigation().stop();
					target.teleportTo(goal.x, goal.y, goal.z);
					target.setDeltaMovement(Vec3.ZERO);
					level.sendParticles(ParticleTypes.PORTAL, goal.x, goal.y + target.getBbHeight() / 2, goal.z, 30, 0.3, 0.5, 0.3, 0.2);
					level.playSound(null, target.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.NEUTRAL, 1.0F, 1.0F);
					return;
				}
			}
		}
	}

	/** Leaves a filled circle of fire. */
	private static void burn(ServerLevel level, BlockPos center, @Nullable Entity thrower) {
		level.playSound(null, center, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		forEachGroundInCircle(level, center, FIRE_RADIUS, thrower, pos -> {
			if (!level.getBlockState(pos).isAir()) {
				level.destroyBlock(pos, false);
			}

			if (BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) {
				level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
			}
		});
	}

	private static void root(ServerLevel level, BlockPos center, @Nullable Entity thrower) {
		level.playSound(null, center, SoundEvents.ROOTS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		forEachGroundInCircle(level, center, ROOT_RADIUS, thrower, pos ->
				level.setBlockAndUpdate(pos, Mushrooms.SLOWING_ROOTS.defaultBlockState()));
	}

	/** Grows trees, crops and wild plants on natural ground. Crops turn the ground into farmland, so they grow on sand and stone too. */
	private static void grow(ServerLevel level, BlockPos center, @Nullable Entity thrower) {
		RandomSource random = level.getRandom();
		level.playSound(null, center, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, 60, 2.5, 0.5, 2.5, 0.0);
		int trees = 0;

		for (int i = 0; i < TREE_ATTEMPTS && trees < TREE_COUNT; i++) {
			BlockPos pos = randomGround(level, center, random, thrower);

			if (pos != null && growTree(level, pos, random, thrower)) {
				trees++;
			}
		}

		int plants = 0;

		// Low branches of the trees can cover much of the ground, so look for other spots.
		for (int i = 0; i < PLANT_ATTEMPTS && plants < PLANT_COUNT; i++) {
			BlockPos pos = randomGround(level, center, random, thrower);

			if (pos == null) {
				continue;
			}

			plants++;

			if (random.nextBoolean() || !growWildPlant(level, pos, random)) {
				growCrop(level, pos, random);
			}
		}
	}

	private static boolean growTree(ServerLevel level, BlockPos pos, RandomSource random, @Nullable Entity thrower) {
		// Leave room around anything alive, so nobody ends up inside a trunk. The ground turns to dirt, so nothing may be hidden in it.
		if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(1.0)).isEmpty()
				|| level.getBlockState(pos.below()).hasBlockEntity() || !hasRoomForTrunk(level, pos)) {
			return false;
		}

		// The game makes a giant spruce if the same plant is on four blocks, and all four turn to dirt. So where they
		// are not all natural ground, it is told about a sapling, and finds only one block of that.
		BlockState before = hasWideGround(level, pos, thrower) ? level.getBlockState(pos) : Blocks.SPRUCE_SAPLING.defaultBlockState();
		TreeGrower tree = TREES.get(random.nextInt(TREES.size()));
		// Anyone in the way of the trunk or branches gets time to move before they appear.
		List<GrowingPlant.Growth> plan = GrowingPlant.plan(level, pos,
				() -> tree.growTree(level, level.getChunkSource().getGenerator(), pos, before, random));

		if (plan == null) {
			return false;
		}

		GrowingPlant.growNow(level, pos, plan);
		return true;
	}

	/** Whether the lowest tree of the game would fit. Trying to grow one takes much longer than looking first. */
	private static boolean hasRoomForTrunk(ServerLevel level, BlockPos pos) {
		for (int up = 1; up <= LOWEST_TREE; up++) {
			BlockState state = level.getBlockState(pos.above(up));

			if (!GrowingPlant.canReplace(state) && !state.is(BlockTags.LOGS)) {
				return false;
			}
		}

		return true;
	}

	/** Whether there is natural ground on all sides, too, that the thrower may change. */
	private static boolean hasWideGround(ServerLevel level, BlockPos pos, @Nullable Entity thrower) {
		return BlockPos.betweenClosedStream(pos.offset(-1, -1, -1), pos.offset(1, -1, 1)).allMatch(ground -> {
			BlockState state = level.getBlockState(ground);
			return state.is(RED_SPORES_GROW_ON) && !state.hasBlockEntity() && mayChange(level, ground, thrower);
		});
	}

	private static boolean growWildPlant(ServerLevel level, BlockPos pos, RandomSource random) {
		BlockState plant = WILD_PLANTS.get(random.nextInt(WILD_PLANTS.size())).defaultBlockState();

		if (plant.is(Blocks.SWEET_BERRY_BUSH)) {
			plant = plant.setValue(SweetBerryBushBlock.AGE, SweetBerryBushBlock.MAX_AGE);
		}

		return plant.canSurvive(level, pos) && level.setBlockAndUpdate(pos, plant);
	}

	private static void growCrop(ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos below = pos.below();
		BlockState ground = level.getBlockState(below);

		// Suspicious sand holds an item, so leave it alone.
		if (ground.hasBlockEntity()) {
			return;
		}

		Block block = CROPS.get(random.nextInt(CROPS.size()));
		BlockState crop = block instanceof CropBlock growing
				? growing.getStateForAge(random.nextInt(growing.getMaxAge() + 1))
				: block.defaultBlockState().setValue(StemBlock.AGE, random.nextInt(StemBlock.MAX_AGE + 1));
		level.removeBlock(pos, false);
		level.setBlockAndUpdate(below, Blocks.FARMLAND.defaultBlockState());

		if (crop.canSurvive(level, pos)) {
			level.setBlockAndUpdate(pos, crop);
		} else if (!growWildPlant(level, pos, random)) {
			// Too dark for crops, and nothing else took hold either.
			level.setBlockAndUpdate(below, ground);
		}
	}

	private static @Nullable BlockPos randomGround(ServerLevel level, BlockPos center, RandomSource random, @Nullable Entity thrower) {
		int x = random.nextIntBetweenInclusive(-PLANT_RADIUS, PLANT_RADIUS);
		int z = random.nextIntBetweenInclusive(-PLANT_RADIUS, PLANT_RADIUS);
		BlockPos pos = findGround(level, center.offset(x, 0, z), thrower);
		return pos != null && level.getBlockState(pos.below()).is(RED_SPORES_GROW_ON) ? pos : null;
	}

	private static void forEachGroundInCircle(ServerLevel level, BlockPos center, int radius, @Nullable Entity thrower, Consumer<BlockPos> action) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (x * x + z * z <= radius * radius) {
					BlockPos pos = findGround(level, center.offset(x, 0, z), thrower);

					if (pos != null) {
						action.accept(pos);
					}
				}
			}
		}
	}

	/** The free spot on top of the ground nearest to this height, or null if there is none the thrower may change. */
	private static @Nullable BlockPos findGround(ServerLevel level, BlockPos start, @Nullable Entity thrower) {
		for (int step = 0; step <= 3; step++) {
			for (BlockPos pos : List.of(start.below(step), start.above(step))) {
				BlockState state = level.getBlockState(pos);

				if (state.canBeReplaced() && state.getFluidState().isEmpty()
						&& isGround(level, pos.below())) {
					return mayChange(level, pos, thrower) ? pos : null;
				}
			}
		}

		return null;
	}

	private static boolean mayChange(ServerLevel level, BlockPos pos, @Nullable Entity thrower) {
		return !(thrower instanceof Player player) || player.getAbilities().mayBuild && level.mayInteract(player, pos);
	}
}
