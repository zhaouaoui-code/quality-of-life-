package qualityoflife.coffee;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import qualityoflife.QualityOfLife;

/** A mini tree: one log to see, and a round crown of leaves around the rest of the trunk. Hardly two of them look the same. */
public record CoffeeTree() implements Feature {
	public static final MapCodec<CoffeeTree> CODEC = MapCodec.unit(new CoffeeTree());
	public static final ResourceKey<Feature> KEY = ResourceKey.create(Registries.FEATURE, QualityOfLife.id("coffee_tree"));
	static final TreeGrower GROWER = new TreeGrower("coffee", WeightedList.of(KEY), WeightedList.of(), WeightedList.of(), null);

	private static final ResourceKey<PlacedFeature> IN_SAVANNAS = ResourceKey.create(Registries.PLACED_FEATURE, QualityOfLife.id("coffee_trees_in_savannas"));
	private static final ResourceKey<PlacedFeature> IN_BAMBOO_JUNGLES = ResourceKey.create(Registries.PLACED_FEATURE, QualityOfLife.id("coffee_trees_in_bamboo_jungles"));
	private static final ResourceKey<PlacedFeature> IN_JUNGLES = ResourceKey.create(Registries.PLACED_FEATURE, QualityOfLife.id("coffee_trees_in_jungles"));

	/** In a tight place it may still fit when it is drawn again. */
	private static final int ATTEMPTS = 4;

	private enum Size {
		SMALL, MID, BIG;

		private int trunk() {
			return this == SMALL ? 2 : 3;
		}
	}

	static void initialize() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, KEY.identifier(), CODEC);
		// The fewer attempts find room, the more there are. A sparse jungle has as much room as a savanna, and a dense one the least.
		Predicate<BiomeSelectionContext> sparse = BiomeSelectors.includeByKey(Biomes.SPARSE_JUNGLE);
		Predicate<BiomeSelectionContext> bamboo = BiomeSelectors.includeByKey(Biomes.BAMBOO_JUNGLE);
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_SAVANNA).or(sparse), GenerationStep.Decoration.VEGETAL_DECORATION, IN_SAVANNAS);
		BiomeModifications.addFeature(bamboo, GenerationStep.Decoration.VEGETAL_DECORATION, IN_BAMBOO_JUNGLES);
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_JUNGLE).and(sparse.or(bamboo).negate()), GenerationStep.Decoration.VEGETAL_DECORATION, IN_JUNGLES);
	}

	@Override
	public MapCodec<CoffeeTree> codec() {
		return CODEC;
	}

	/** A smaller one if there is no room for a bigger one. It never grows into something else. Only beside other trees it does without some of its leaves. */
	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos base) {
		for (int size = random.nextInt(Size.values().length); size >= 0; size--) {
			for (int i = 0; i < ATTEMPTS; i++) {
				Map<BlockPos, BlockState> tree = draw(Size.values()[size], base, random);

				if (tree.entrySet().stream().allMatch(part -> hasRoom(level, part.getKey(), part.getValue()))) {
					tree.entrySet().removeIf(part -> part.getValue().is(CoffeeWood.LEAVES) && isTree(level.getBlockState(part.getKey())));
					tree.keySet().forEach(pos -> clear(level, pos));
					tree.forEach((pos, state) -> setBlock(level, pos, state));

					if (level.getBlockState(base.below()).is(Blocks.GRASS_BLOCK)) {
						setBlock(level, base.below(), Blocks.DIRT.defaultBlockState());
					}

					return true;
				}
			}
		}

		return false;
	}

	private static boolean isTree(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
	}

	/** Trees that somebody planted may grow into each other, like those of the game. In new land they keep away from others, so that every crown is whole. */
	private static boolean hasRoom(WorldGenLevel level, BlockPos pos, BlockState part) {
		BlockState state = level.getBlockState(pos);
		boolean isPlant = state.is(BlockTags.REPLACEABLE_BY_TREES) && state.getFluidState().isEmpty();
		boolean isFree = level instanceof ServerLevel ? isPlant || part.is(CoffeeWood.LEAVES) && isTree(state) : isPlant && !isTree(state) && !state.is(Blocks.VINE);
		return level.isInsideBuildHeight(pos) && (state.isAir() || isFree);
	}

	/** The other half of a tall plant would be left over. */
	private void clear(WorldGenLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (state.getBlock() instanceof DoublePlantBlock) {
			BlockPos other = state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();

			if (level.getBlockState(other).is(state.getBlock())) {
				level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	private static Map<BlockPos, BlockState> draw(Size size, BlockPos base, RandomSource random) {
		Set<BlockPos> leaves = new HashSet<>();
		BlockPos ring = base.above();
		BlockPos top = base.above(size.trunk());
		addSides(leaves, ring);
		addCorners(leaves, ring, size == Size.BIG ? 3 + random.nextInt(2) : random.nextInt(3), random);
		leaves.add(top);

		if (size != Size.SMALL) {
			addSides(leaves, ring.above());
		}

		// One more, so that the crown leans to one side.
		if (size == Size.SMALL || random.nextBoolean()) {
			leaves.add(top.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random)));
		} else {
			addCorners(leaves, ring.above(), 1, random);
		}

		Map<BlockPos, BlockState> tree = new HashMap<>();

		for (int y = 0; y < size.trunk(); y++) {
			tree.put(base.above(y), CoffeeWood.LOG.defaultBlockState());
		}

		for (BlockPos pos : leaves) {
			// Beside the trunk or on top of it, or beside a leaf which is.
			boolean nearLog = Direction.stream().anyMatch(direction -> tree.containsKey(pos.relative(direction)) && tree.get(pos.relative(direction)).is(CoffeeWood.LOG));
			tree.put(pos, CoffeeWood.LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, nearLog ? 1 : 2));
		}

		return tree;
	}

	private static void addSides(Set<BlockPos> leaves, BlockPos middle) {
		Direction.Plane.HORIZONTAL.forEach(direction -> leaves.add(middle.relative(direction)));
	}

	private static void addCorners(Set<BlockPos> leaves, BlockPos middle, int count, RandomSource random) {
		List<BlockPos> corners = new ArrayList<>(List.of(middle.offset(1, 0, 1), middle.offset(1, 0, -1), middle.offset(-1, 0, 1), middle.offset(-1, 0, -1)));

		for (int i = 0; i < count; i++) {
			leaves.add(corners.remove(random.nextInt(corners.size())));
		}
	}
}
