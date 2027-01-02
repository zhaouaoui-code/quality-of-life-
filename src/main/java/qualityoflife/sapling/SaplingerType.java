package qualityoflife.sapling;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.CoffeeWood;
import qualityoflife.sapling.shape.AcaciaShape;
import qualityoflife.sapling.shape.BirchShape;
import qualityoflife.sapling.shape.CherryShape;
import qualityoflife.sapling.shape.ChorusShape;
import qualityoflife.sapling.shape.CoffeeShape;
import qualityoflife.sapling.shape.CrimsonShape;
import qualityoflife.sapling.shape.DarkOakShape;
import qualityoflife.sapling.shape.JungleShape;
import qualityoflife.sapling.shape.MangroveShape;
import qualityoflife.sapling.shape.OakShape;
import qualityoflife.sapling.shape.PaleOakShape;
import qualityoflife.sapling.shape.PlantShape;
import qualityoflife.sapling.shape.PoplarShape;
import qualityoflife.sapling.shape.SpruceShape;
import qualityoflife.sapling.shape.WarpedShape;

public enum SaplingerType {
	OAK(Blocks.OAK_SAPLING, 1, OakShape::draw),
	BIRCH(Blocks.BIRCH_SAPLING, 1, BirchShape::draw),
	SPRUCE(Blocks.SPRUCE_SAPLING, 2, SpruceShape::draw),
	JUNGLE(Blocks.JUNGLE_SAPLING, 2, JungleShape::draw),
	DARK_OAK(Blocks.DARK_OAK_SAPLING, 2, DarkOakShape::draw),
	CHERRY(Blocks.CHERRY_SAPLING, 1, CherryShape::draw),
	PALE_OAK(Blocks.PALE_OAK_SAPLING, 2, PaleOakShape::draw),
	POPLAR(Blocks.POPLAR_SAPLING, 1, PoplarShape::draw),
	MANGROVE(Blocks.MANGROVE_PROPAGULE, 1, MangroveShape::draw),
	ACACIA(Blocks.ACACIA_SAPLING, 1, AcaciaShape::draw),
	COFFEE(CoffeeWood.SAPLING, 1, CoffeeShape::draw),
	CRIMSON(Blocks.CRIMSON_FUNGUS, 1, CrimsonShape::draw),
	WARPED(Blocks.WARPED_FUNGUS, 1, WarpedShape::draw),
	CHORUS(Blocks.CHORUS_FLOWER, 1, ChorusShape::draw);

	/** No plant grows further than this. */
	private static final int LARGEST = 45;
	/** Every drawing is a little different, so in a tight place the biggest of this many that fits is grown. */
	private static final int ATTEMPTS = 8;
	/** The swamps of mangroves are half water. */
	private static final int DEEPEST_WATER = 2;

	private final Block plant;
	/** The trunk is this many blocks wide. */
	public final int trunkWidth;
	private final Consumer<PlantShape> artist;
	/** The biomes they live in. */
	public final TagKey<Biome> biomes;

	SaplingerType(Block plant, int trunkWidth, Consumer<PlantShape> artist) {
		this.plant = plant;
		this.trunkWidth = trunkWidth;
		this.artist = artist;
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
		if (!canReplace(level.getBlockState(pos)) || !isShallow(level, pos)) {
			return false;
		}

		return switch (this) {
			case CRIMSON -> level.getBlockState(pos.below()).is(Blocks.CRIMSON_NYLIUM);
			case WARPED -> level.getBlockState(pos.below()).is(Blocks.WARPED_NYLIUM);
			default -> this.plant.defaultBlockState().canSurvive(level, pos);
		};
	}

	/** Most of them need dry ground, while mangroves may also stand in some still water. */
	private boolean isShallow(ServerLevel level, BlockPos pos) {
		BlockPos highest = this == MANGROVE ? pos.above(DEEPEST_WATER) : pos;
		BlockPos surface = pos;

		while (!surface.equals(highest) && level.getFluidState(surface).is(Fluids.WATER)) {
			surface = surface.above();
		}

		return level.getFluidState(surface).isEmpty();
	}

	/** Whoever floats stands above this place. Only a mangrove grows on the ground below the water. */
	BlockPos groundBelow(ServerLevel level, BlockPos spot) {
		BlockPos ground = spot;

		while (this == MANGROVE && level.getFluidState(ground.below()).is(Fluids.WATER)) {
			ground = ground.below();
		}

		return ground;
	}

	/** Mangroves grow through the moss on other roots, as in vanilla, and through the lily pads on the water they stand in. */
	private boolean canReplace(BlockState state) {
		return GrowingPlant.canReplace(state) || this == MANGROVE && (state.is(Blocks.MOSS_CARPET) || state.is(Blocks.LILY_PAD));
	}

	/** Farmland and paths are a little lower than a whole block. */
	private static boolean isFirm(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isFaceSturdy(level, pos, Direction.UP) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH);
	}

	/**
	 * Works out a large plant that fits here, or returns null if its trunk or most of its branches would need the
	 * place of other blocks, or of pictures and item frames. Everything else grows around what is in its way.
	 */
	public @Nullable List<GrowingPlant.Growth> plan(ServerLevel level, BlockPos base) {
		Set<BlockPos> decorated = new HashSet<>();
		level.getEntitiesOfClass(HangingEntity.class, new AABB(base).inflate(LARGEST)).forEach(entity ->
				BlockPos.betweenClosedStream(entity.getBoundingBox()).forEach(near -> decorated.add(near.immutable())));
		PlantShape.Room room = new PlantShape.Room() {
			@Override
			public boolean isFree(PlantShape.Cell cell) {
				BlockPos pos = PlantBlocks.at(base, cell);
				return level.isInsideBuildHeight(pos) && !decorated.contains(pos) && (SaplingerType.this == CHORUS ? hasRoomForChorus(level, base, pos) : canReplace(level.getBlockState(pos)));
			}

			@Override
			public boolean isFirm(PlantShape.Cell cell) {
				return SaplingerType.isFirm(level, PlantBlocks.at(base, cell));
			}
		};
		PlantShape biggest = null;

		for (int i = 0; i < ATTEMPTS; i++) {
			PlantShape shape = new PlantShape(room, new SplittableRandom(level.getRandom().nextLong()));

			if (shape.draw(this.artist, !isInNether()) && (biggest == null || shape.parts().size() > biggest.parts().size())) {
				biggest = shape;

				if (shape.isWhole()) {
					break;
				}
			}
		}

		return biggest == null ? null : PlantBlocks.build(this, level, base, biggest);
	}

	/** Chorus falls apart where it touches other blocks, or another chorus plant. */
	private static boolean hasRoomForChorus(ServerLevel level, BlockPos base, BlockPos pos) {
		// The lowest block stands on the ground, and may stand beside a step.
		boolean isBase = pos.equals(base);

		if (!(isBase ? GrowingPlant.canReplace(level.getBlockState(pos)) : level.isEmptyBlock(pos))) {
			return false;
		}

		for (Direction direction : Direction.values()) {
			BlockPos near = pos.relative(direction);

			if (!near.equals(base) && !(isBase ? !isChorus(level.getBlockState(near)) : level.isEmptyBlock(near))) {
				return false;
			}
		}

		return true;
	}

	private boolean isInNether() {
		return this == CRIMSON || this == WARPED;
	}

	/** Trunks, branches, stems and roots, which need every block of their room. */
	public static boolean isTrunk(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(Blocks.MANGROVE_ROOTS) || isChorus(state);
	}

	/** The full blocks of a plant, inside which nobody can breathe. */
	public static boolean isDense(BlockState state) {
		return isTrunk(state) || state.is(BlockTags.WART_BLOCKS) || state.is(Blocks.SHROOMLIGHT);
	}

	private static boolean isChorus(BlockState state) {
		return state.is(Blocks.CHORUS_PLANT) || state.is(Blocks.CHORUS_FLOWER);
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
			case MANGROVE, CRIMSON, WARPED, CHORUS -> id();
			default -> "sapling";
		};
	}
}
