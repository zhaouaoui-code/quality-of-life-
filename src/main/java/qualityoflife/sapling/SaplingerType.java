package qualityoflife.sapling;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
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
	/** Fungi and chorus plants vary a lot in size, so the biggest of this many is grown. */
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

		if (!state.canBeReplaced() || !state.getFluidState().isEmpty()) {
			return false;
		}

		return switch (this) {
			case CRIMSON -> level.getBlockState(pos.below()).is(Blocks.CRIMSON_NYLIUM);
			case WARPED -> level.getBlockState(pos.below()).is(Blocks.WARPED_NYLIUM);
			default -> this.plant.defaultBlockState().canSurvive(level, pos);
		};
	}

	/** Works out a large plant for this spot, or returns null if there is no room. */
	public @Nullable List<GrowingPlant.Growth> plan(ServerLevel level, BlockPos pos) {
		RandomSource random = level.getRandom();
		List<GrowingPlant.Growth> biggest = null;

		for (int i = 0; i < attempts(); i++) {
			List<GrowingPlant.Growth> plan = GrowingPlant.plan(level, pos, () -> place(level, pos, random));

			if (plan != null && (biggest == null || plan.size() > biggest.size())) {
				biggest = plan;
			}
		}

		return biggest;
	}

	private int attempts() {
		return this == CRIMSON || this == WARPED || this == CHORUS ? ATTEMPTS : 1;
	}

	private boolean place(ServerLevel level, BlockPos pos, RandomSource random) {
		if (this == CHORUS) {
			ChorusFlowerBlock.generatePlant(level, pos, random, CHORUS_REACH);
			return true;
		}

		return level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(feature()).value()
				.place(level, level.getChunkSource().getGenerator(), random, pos);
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
