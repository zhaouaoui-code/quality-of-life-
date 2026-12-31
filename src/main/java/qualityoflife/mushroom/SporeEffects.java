package qualityoflife.mushroom;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.sapling.GrowingPlant;

/** What each spore ball does where it lands. */
public final class SporeEffects {
	/** Bosses and near-bosses, which warped spore balls do nothing to. */
	public static final TagKey<EntityType<?>> WARP_IMMUNE = TagKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("warp_immune"));

	/** Natural ground that red and crimson spore balls grow plants on. Built floors are left alone. */
	public static final TagKey<Block> RED_SPORES_GROW_ON = TagKey.create(Registries.BLOCK, QualityOfLife.id("red_spores_grow_on"));

	private static final int RING_POINTS = 24;
	private static final int MAX_DROP = 24;
	private static final int PLANT_RADIUS = 4;
	private static final int PLANT_COUNT = 24;
	private static final int PLANT_ATTEMPTS = 100;
	private static final int TREE_COUNT = 2;
	private static final int TREE_ATTEMPTS = 12;
	private static final int ROOT_RADIUS = 2;
	private static final int NETHER_PLANT_COUNT = 20;
	private static final int FLAME_COUNT = 5;
	private static final int FLAME_ATTEMPTS = 40;
	/** How many blocks above its foot even the lowest tree needs. */
	private static final int LOWEST_TREE = 4;

	private static final List<TreeGrower> TREES = List.of(
			TreeGrower.OAK, TreeGrower.BIRCH, TreeGrower.SPRUCE, TreeGrower.ACACIA);
	private static final List<Block> CROPS = List.of(
			Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS, Blocks.MELON_STEM, Blocks.PUMPKIN_STEM);
	private static final List<Block> WILD_PLANTS = List.of(
			Blocks.SHORT_GRASS, Blocks.FERN, Blocks.DANDELION, Blocks.POPPY, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY,
			Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.SWEET_BERRY_BUSH);

	/** What crimson spore balls grow. Those that are in here more than once are more common. */
	private static final List<Block> NETHER_PLANTS = List.of(
			Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_FUNGUS, Blocks.CRIMSON_FUNGUS,
			Blocks.NETHER_SPROUTS, Blocks.NETHER_SPROUTS, Blocks.WARPED_ROOTS, Blocks.WARPED_FUNGUS, Blocks.NETHER_WART);

	private SporeEffects() {
	}

	public static void burst(MushroomType type, ServerLevel level, Vec3 center, BlockPos pos, @Nullable Entity thrower) {
		splat(type, level, center);

		switch (type) {
			case WARPED -> root(level, dropToGround(level, pos), thrower, Mushrooms.THORNY_ROOTS);
			case CRIMSON -> growNether(level, dropToGround(level, pos), thrower);
			case RED -> grow(level, dropToGround(level, pos), thrower);
			case BROWN -> root(level, dropToGround(level, pos), thrower, Mushrooms.SLOWING_ROOTS);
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

	private static void root(ServerLevel level, BlockPos center, @Nullable Entity thrower, Block roots) {
		level.playSound(null, center, SoundEvents.ROOTS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		forEachGroundInCircle(level, center, ROOT_RADIUS, thrower, pos -> {
			// The same roots again would change nothing, and wither when the old ones would have.
			if (level.getBlockState(pos).is(roots)) {
				level.removeBlock(pos, false);
			}

			level.setBlockAndUpdate(pos, roots.defaultBlockState());
		});
	}

	/** Grows a giant fungus and small plants of the Nether, with a few flames between them. */
	private static void growNether(ServerLevel level, BlockPos center, @Nullable Entity thrower) {
		RandomSource random = level.getRandom();
		level.playSound(null, center, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.playSound(null, center, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.CRIMSON_SPORE, center.getX() + 0.5, center.getY() + 1.0, center.getZ() + 0.5, 80, 2.5, 1.0, 2.5, 0.0);
		boolean grown = false;

		for (int i = 0; i < TREE_ATTEMPTS && !grown; i++) {
			BlockPos pos = randomNaturalGround(level, center, random, thrower);
			grown = pos != null && growGiantFungus(level, pos, random);
		}

		int plants = 0;

		for (int i = 0; i < PLANT_ATTEMPTS && plants < NETHER_PLANT_COUNT; i++) {
			BlockPos pos = randomNaturalGround(level, center, random, thrower);

			if (pos != null && !isNetherPlant(level, pos) && growNetherPlant(level, pos, random)) {
				plants++;
			}
		}

		int flames = 0;

		for (int i = 0; i < FLAME_ATTEMPTS && flames < FLAME_COUNT; i++) {
			BlockPos pos = randomGround(level, center, random, thrower);

			if (pos != null && !isNetherPlant(level, pos) && !(level.getBlockState(pos).getBlock() instanceof BaseFireBlock)
					&& (thrower == null || !thrower.getBoundingBox().intersects(new AABB(pos)))) {
				level.destroyBlock(pos, false);

				if (BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) {
					level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
					flames++;
				}
			}
		}
	}

	private static boolean isNetherPlant(ServerLevel level, BlockPos pos) {
		return NETHER_PLANTS.contains(level.getBlockState(pos).getBlock());
	}

	/** The same as from bone meal, but it leaves the ground as it is. */
	private static boolean growGiantFungus(ServerLevel level, BlockPos pos, RandomSource random) {
		if (!isFreeForTrunk(level, pos)) {
			return false;
		}

		BlockPos below = pos.below();
		Feature fungus = level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(TreeFeatures.CRIMSON_FUNGUS_PLANTED).value();
		List<GrowingPlant.Growth> plan = GrowingPlant.plan(level, pos, () -> {
			level.setBlock(below, Blocks.CRIMSON_NYLIUM.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			return fungus.place(level, level.getChunkSource().getGenerator(), random, pos);
		});

		if (plan == null || !isWhole(level, plan, pos)) {
			return false;
		}

		GrowingPlant.growNow(level, pos, plan.stream().filter(growth -> !growth.pos().equals(below)).toList());
		return true;
	}

	/** The game lets a giant fungus go on above a ceiling or roof, so this looks for a stem without a gap, and for the middle of the hat on top of it. */
	private static boolean isWhole(ServerLevel level, List<GrowingPlant.Growth> plan, BlockPos foot) {
		int top = plan.stream().mapToInt(growth -> growth.pos().getY()).max().orElse(foot.getY());
		long stems = plan.stream().filter(growth -> growth.after().is(Blocks.CRIMSON_STEM) && growth.pos().getX() == foot.getX() && growth.pos().getZ() == foot.getZ()).count();
		return stems >= top - foot.getY() && level.getBlockState(foot.atY(top)).canBeReplaced();
	}

	/** Most of them need ground from the Nether, so it changes where they could not grow otherwise. */
	private static boolean growNetherPlant(ServerLevel level, BlockPos pos, RandomSource random) {
		BlockState plant = NETHER_PLANTS.get(random.nextInt(NETHER_PLANTS.size())).defaultBlockState();

		if (plant.is(Blocks.NETHER_WART)) {
			plant = plant.setValue(NetherWartBlock.AGE, random.nextInt(NetherWartBlock.MAX_AGE + 1));
		}

		BlockPos below = pos.below();
		BlockState ground = level.getBlockState(below);

		if (!plant.canSurvive(level, pos)) {
			// Suspicious sand holds an item, so leave it alone.
			if (ground.hasBlockEntity()) {
				return false;
			}

			Block needed = plant.is(Blocks.NETHER_WART) ? Blocks.SOUL_SAND
					: plant.is(Blocks.WARPED_ROOTS) || plant.is(Blocks.WARPED_FUNGUS) ? Blocks.WARPED_NYLIUM : Blocks.CRIMSON_NYLIUM;
			level.removeBlock(pos, false);
			// Paths and soul sand are lower than that, and nobody should sink into it.
			level.setBlockAndUpdate(below, Block.pushEntitiesUp(ground, needed.defaultBlockState(), level, below));
		}

		return level.setBlockAndUpdate(pos, plant);
	}

	/** Grows trees, crops and wild plants on natural ground. Crops turn the ground into farmland, so they grow on sand and stone too. */
	private static void grow(ServerLevel level, BlockPos center, @Nullable Entity thrower) {
		RandomSource random = level.getRandom();
		level.playSound(null, center, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, 60, 2.5, 0.5, 2.5, 0.0);
		int trees = 0;

		for (int i = 0; i < TREE_ATTEMPTS && trees < TREE_COUNT; i++) {
			BlockPos pos = randomNaturalGround(level, center, random, thrower);

			if (pos != null && growTree(level, pos, random, thrower)) {
				trees++;
			}
		}

		int plants = 0;

		// Low branches of the trees can cover much of the ground, so look for other spots.
		for (int i = 0; i < PLANT_ATTEMPTS && plants < PLANT_COUNT; i++) {
			BlockPos pos = randomNaturalGround(level, center, random, thrower);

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
		if (!isFreeForTrunk(level, pos)) {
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

	/** Leaves room around anything alive, so nobody ends up inside a trunk. The ground can turn to dirt, so nothing may be hidden in it, and trunks can't replace roots. */
	private static boolean isFreeForTrunk(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(1.0)).isEmpty()
				&& !level.getBlockState(pos.below()).hasBlockEntity() && level.getBlockState(pos).canBeReplaced() && hasRoomForTrunk(level, pos);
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
		level.setBlockAndUpdate(below, Block.pushEntitiesUp(level.getBlockState(below), Blocks.FARMLAND.defaultBlockState(), level, below));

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
		return findGround(level, center.offset(x, 0, z), thrower);
	}

	private static @Nullable BlockPos randomNaturalGround(ServerLevel level, BlockPos center, RandomSource random, @Nullable Entity thrower) {
		BlockPos pos = randomGround(level, center, random, thrower);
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

				// Roots make way for whatever comes next, or a second ball would do nothing.
				if ((state.canBeReplaced() || state.getBlock() instanceof SlowingRootsBlock) && state.getFluidState().isEmpty()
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
