package qualityoflife.sapling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

public enum SaplingerType {
	OAK(Blocks.OAK_SAPLING, 1),
	BIRCH(Blocks.BIRCH_SAPLING, 1),
	SPRUCE(Blocks.SPRUCE_SAPLING, 2),
	JUNGLE(Blocks.JUNGLE_SAPLING, 2),
	DARK_OAK(Blocks.DARK_OAK_SAPLING, 2),
	CRIMSON(Blocks.CRIMSON_FUNGUS, 1),
	WARPED(Blocks.WARPED_FUNGUS, 1),
	CHORUS(Blocks.CHORUS_FLOWER, 1);

	private static final int CHORUS_REACH = 8;
	/** No plant grows further than this. */
	private static final int LARGEST = 45;
	/** Plants vary a lot in size, so the biggest of this many that fits is grown. */
	private static final int ATTEMPTS = 5;

	private final Block plant;
	/** The trunk is this many blocks wide. */
	public final int trunkWidth;
	/** The biomes they live in. */
	public final TagKey<Biome> biomes;

	SaplingerType(Block plant, int trunkWidth) {
		this.plant = plant;
		this.trunkWidth = trunkWidth;
		this.biomes = TagKey.create(Registries.BIOME, QualityOfLife.id(id() + "_saplingers_spawn_in"));
	}

	/** Name used in ids, such as "oak" in "oak_saplinger". */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Carrots for trees, either fungus in the Nether, and chorus fruit in the End. */
	public boolean likes(ItemStack stack) {
		return switch (this) {
			case CRIMSON, WARPED -> stack.is(Items.CRIMSON_FUNGUS) || stack.is(Items.WARPED_FUNGUS);
			case CHORUS -> stack.is(Items.CHORUS_FRUIT);
			default -> stack.is(Items.CARROT);
		};
	}

	/** The same ground the plant needs in vanilla. */
	public boolean canGrowAt(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (!GrowingPlant.canReplace(state) || !state.getFluidState().isEmpty()) {
			return false;
		}

		return switch (this) {
			case CRIMSON -> level.getBlockState(pos.below()).is(Blocks.CRIMSON_NYLIUM);
			case WARPED -> level.getBlockState(pos.below()).is(Blocks.WARPED_NYLIUM);
			default -> this.plant.defaultBlockState().canSurvive(level, pos);
		};
	}

	/**
	 * Works out a large plant that fits here, or returns null if its trunk or branches would need the place of
	 * other blocks, or of pictures and item frames. Leaves and vines grow around whatever is in their way.
	 */
	public @Nullable List<GrowingPlant.Growth> plan(ServerLevel level, BlockPos pos) {
		List<GrowingPlant.Growth> biggest = null;
		Set<BlockPos> decorated = new HashSet<>();
		level.getEntitiesOfClass(HangingEntity.class, new AABB(pos).inflate(LARGEST)).forEach(entity ->
				BlockPos.betweenClosedStream(entity.getBoundingBox()).forEach(near -> decorated.add(near.immutable())));

		for (int i = 0; i < ATTEMPTS; i++) {
			List<GrowingPlant.Growth> plan = fit(level, pos, PlantingSketch.draw(level, pos, sketch -> place(sketch, pos)), decorated);

			if (plan != null && (biggest == null || plan.size() > biggest.size())) {
				biggest = plan;
			}
		}

		return biggest;
	}

	private static @Nullable List<GrowingPlant.Growth> fit(ServerLevel level, BlockPos base, Map<BlockPos, BlockState> drawing, Set<BlockPos> decorated) {
		List<GrowingPlant.Growth> plan = new ArrayList<>();
		boolean hasTrunk = false;

		for (Map.Entry<BlockPos, BlockState> entry : drawing.entrySet()) {
			BlockPos pos = entry.getKey();
			BlockState after = entry.getValue();
			BlockState before = level.getBlockState(pos);
			boolean isTrunk = isTrunk(after);
			hasTrunk |= isTrunk;

			if (isChorus(after) && !isFree(level, base, pos, drawing)) {
				return null;
			}

			if (level.isInsideBuildHeight(pos) && GrowingPlant.canReplace(before) && !decorated.contains(pos)) {
				if (!after.isAir()) {
					plan.add(new GrowingPlant.Growth(pos, before, after));
				}
			} else if (isTrunk) {
				return null;
			}
		}

		cutLooseVines(plan);
		return hasTrunk ? plan : null;
	}

	/** The vines of a huge fungus hang down to anywhere, and what is below a gap in one would drop as an item. */
	private static void cutLooseVines(List<GrowingPlant.Growth> plan) {
		Set<BlockPos> growing = new HashSet<>();
		plan.forEach(growth -> growing.add(growth.pos()));
		plan.sort(Comparator.comparingInt((GrowingPlant.Growth growth) -> growth.pos().getY()).reversed());
		plan.removeIf(growth -> growth.after().getBlock() instanceof GrowingPlantBlock && !growing.contains(growth.pos().above()) && growing.remove(growth.pos()));
	}

	/** Trunks, branches and stems, which need every block of their room. */
	public static boolean isTrunk(BlockState state) {
		return state.is(BlockTags.LOGS) || isChorus(state);
	}

	private static boolean isChorus(BlockState state) {
		return state.is(Blocks.CHORUS_PLANT) || state.is(Blocks.CHORUS_FLOWER);
	}

	/** Chorus falls apart where it touches other blocks, or another chorus plant. */
	private static boolean isFree(ServerLevel level, BlockPos base, BlockPos pos, Map<BlockPos, BlockState> drawing) {
		for (Direction direction : Direction.values()) {
			BlockPos near = pos.relative(direction);

			if (!isChorus(drawing.getOrDefault(near, Blocks.AIR.defaultBlockState()))) {
				// The lowest block stands on the ground, and may stand beside a step.
				boolean free = pos.equals(base) ? !isChorus(level.getBlockState(near)) : level.isEmptyBlock(near);

				if (!free) {
					return false;
				}
			}
		}

		return true;
	}

	private void place(WorldGenLevel level, BlockPos pos) {
		if (this == CHORUS) {
			ChorusFlowerBlock.generatePlant(level, pos, level.getRandom(), CHORUS_REACH);
		} else {
			level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(feature()).value()
					.place(level, level.getLevel().getChunkSource().getGenerator(), level.getRandom(), pos);
		}
	}

	public ResourceKey<Feature> feature() {
		return switch (this) {
			case CRIMSON -> TreeFeatures.CRIMSON_FUNGUS_PLANTED;
			case WARPED -> TreeFeatures.WARPED_FUNGUS_PLANTED;
			case CHORUS -> throw new IllegalStateException("Chorus plants are not a feature");
			default -> ResourceKey.create(Registries.FEATURE, QualityOfLife.id("large_" + id()));
		};
	}

	/** Every place the trunk can stand so that it covers this spot and has the right ground all the way under it. */
	public List<BlockPos> trunkSpots(ServerLevel level, BlockPos spot) {
		List<BlockPos> spots = new ArrayList<>();

		for (BlockPos corner : BlockPos.betweenClosed(spot.offset(1 - this.trunkWidth, 0, 1 - this.trunkWidth), spot)) {
			boolean fits = true;

			for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(this.trunkWidth - 1, 0, this.trunkWidth - 1))) {
				fits &= canGrowAt(level, pos);
			}

			if (fits) {
				spots.add(corner.immutable());
			}
		}

		return spots;
	}

	/** Which ground to ask for, as the end of a translation key. */
	public String groundName() {
		return switch (this) {
			case CRIMSON, WARPED, CHORUS -> id();
			default -> "sapling";
		};
	}
}
