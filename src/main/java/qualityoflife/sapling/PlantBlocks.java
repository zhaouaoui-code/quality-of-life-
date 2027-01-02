package qualityoflife.sapling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.HangingMossBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

import qualityoflife.coffee.CoffeeWood;
import qualityoflife.sapling.shape.PlantPart;
import qualityoflife.sapling.shape.PlantShape;

/** Turns the drawing of a plant into the blocks that have to change. */
final class PlantBlocks {
	private static final int OLD_FLOWER = ChorusFlowerBlock.DEAD_AGE;

	private PlantBlocks() {
	}

	static BlockPos at(BlockPos base, PlantShape.Cell cell) {
		return base.offset(cell.x(), cell.y(), cell.z());
	}

	static List<GrowingPlant.Growth> build(SaplingerType type, ServerLevel level, BlockPos base, PlantShape shape) {
		Map<PlantShape.Cell, Integer> leaves = shape.leafDistances();
		Set<PlantShape.Cell> hanging = hanging(level, base, shape);
		Map<PlantShape.Cell, BlockState> vines = vines(type, shape, hanging, level.getRandom());
		List<GrowingPlant.Growth> plan = new ArrayList<>();

		shape.parts().forEach((cell, part) -> {
			BlockPos pos = at(base, cell);
			BlockState before = level.getBlockState(pos);

			if (part.isHanging() && !hanging.contains(cell) || part == PlantPart.CARPET && !isOpen(level, pos, before)) {
				return;
			}

			BlockState after = switch (part) {
				case LOG_X -> log(type).defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
				case LOG_Y -> log(type).defaultBlockState();
				case LOG_Z -> log(type).defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
				case WOOD -> wood(type).defaultBlockState();
				case LEAVES, LEAVES_2, LEAVES_3 -> leaves(type, part, leaves.getOrDefault(cell, LeavesBlock.DECAY_DISTANCE), before);
				case LIGHT -> Blocks.SHROOMLIGHT.defaultBlockState();
				case VINE -> vines.get(cell);
				case MOSS -> Blocks.PALE_HANGING_MOSS.defaultBlockState().setValue(HangingMossBlock.TIP, !hanging.contains(beside(cell, Direction.DOWN)));
				case ROOT -> Blocks.MANGROVE_ROOTS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, isInWater(before));
				case PROPAGULE -> MangrovePropaguleBlock.createNewHangingPropagule(level.getRandom().nextInt(MangrovePropaguleBlock.MAX_AGE + 1));
				case CARPET -> Blocks.MOSS_CARPET.defaultBlockState();
				case CHORUS -> chorus(shape, cell);
				case FLOWER -> Blocks.CHORUS_FLOWER.defaultBlockState().setValue(ChorusFlowerBlock.AGE, OLD_FLOWER);
			};

			if (after != null) {
				plan.add(new GrowingPlant.Growth(pos, before, after));
			}

			BlockPos below = pos.below();

			// As under any tree.
			if (part.isWood() && level.getBlockState(below).is(Blocks.GRASS_BLOCK)) {
				plan.add(new GrowingPlant.Growth(below, level.getBlockState(below), Blocks.DIRT.defaultBlockState()));
			}
		});
		return plan;
	}

	/**
	 * The vines and moss that have room. They end above water, because it would wash them away, and above the leaves of
	 * other trees, because someone may be standing on those.
	 */
	private static Set<PlantShape.Cell> hanging(ServerLevel level, BlockPos base, PlantShape shape) {
		Set<PlantShape.Cell> hanging = new HashSet<>();

		for (PlantShape.Cell cell : fromTheTop(shape, PlantPart::isHanging)) {
			BlockPos pos = at(base, cell);
			BlockState before = level.getBlockState(pos);
			PlantShape.Cell above = beside(cell, Direction.UP);
			// Moss only hangs from above. Vines may also cling to the side of something.
			boolean isMoss = shape.get(cell) == PlantPart.MOSS;
			boolean isHeld = !isMoss || shape.get(above) != PlantPart.MOSS || hanging.contains(above);
			// Old vines stay where they are, because someone may be climbing on them.
			boolean isOnVine = isMoss && before.is(BlockTags.CLIMBABLE);

			if (isHeld && !isOnVine && isOpen(level, pos, before)) {
				hanging.add(cell);
			}
		}

		return hanging;
	}

	/** Without water, and without leaves that someone may be standing on. */
	private static boolean isOpen(ServerLevel level, BlockPos pos, BlockState state) {
		return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
	}

	private static boolean isInWater(BlockState state) {
		return state.getFluidState().is(Fluids.WATER);
	}

	private static List<PlantShape.Cell> fromTheTop(PlantShape shape, Predicate<PlantPart> which) {
		return shape.parts().entrySet().stream().filter(entry -> which.test(entry.getValue())).map(Map.Entry::getKey)
				.sorted(Comparator.comparingInt(PlantShape.Cell::y).reversed()).toList();
	}

	private static Block log(SaplingerType type) {
		return switch (type) {
			case OAK, CHORUS -> Blocks.OAK_LOG;
			case BIRCH -> Blocks.BIRCH_LOG;
			case SPRUCE -> Blocks.SPRUCE_LOG;
			case JUNGLE -> Blocks.JUNGLE_LOG;
			case DARK_OAK -> Blocks.DARK_OAK_LOG;
			case CHERRY -> Blocks.CHERRY_LOG;
			case PALE_OAK -> Blocks.PALE_OAK_LOG;
			case POPLAR -> Blocks.POPLAR_LOG;
			case MANGROVE -> Blocks.MANGROVE_LOG;
			case ACACIA -> Blocks.ACACIA_LOG;
			case COFFEE -> CoffeeWood.LOG;
			case CRIMSON -> Blocks.CRIMSON_STEM;
			case WARPED -> Blocks.WARPED_STEM;
		};
	}

	private static Block wood(SaplingerType type) {
		return switch (type) {
			case OAK, CHORUS -> Blocks.OAK_WOOD;
			case BIRCH -> Blocks.BIRCH_WOOD;
			case SPRUCE -> Blocks.SPRUCE_WOOD;
			case JUNGLE -> Blocks.JUNGLE_WOOD;
			case DARK_OAK -> Blocks.DARK_OAK_WOOD;
			case CHERRY -> Blocks.CHERRY_WOOD;
			case PALE_OAK -> Blocks.PALE_OAK_WOOD;
			case POPLAR -> Blocks.POPLAR_WOOD;
			case MANGROVE -> Blocks.MANGROVE_WOOD;
			case ACACIA -> Blocks.ACACIA_WOOD;
			case COFFEE -> CoffeeWood.WOOD;
			case CRIMSON -> Blocks.CRIMSON_HYPHAE;
			case WARPED -> Blocks.WARPED_HYPHAE;
		};
	}

	private static BlockState leaves(SaplingerType type, PlantPart part, int distance, BlockState before) {
		Block block = switch (type) {
			case OAK, CHORUS -> Blocks.OAK_LEAVES;
			case BIRCH -> Blocks.BIRCH_LEAVES;
			case SPRUCE -> Blocks.SPRUCE_LEAVES;
			case JUNGLE -> Blocks.JUNGLE_LEAVES;
			case DARK_OAK -> Blocks.DARK_OAK_LEAVES;
			case CHERRY -> Blocks.CHERRY_LEAVES;
			case PALE_OAK -> Blocks.PALE_OAK_LEAVES;
			case POPLAR -> switch (part) {
				case LEAVES_2 -> Blocks.ORANGE_POPLAR_LEAVES;
				case LEAVES_3 -> Blocks.YELLOW_POPLAR_LEAVES;
				default -> Blocks.RED_POPLAR_LEAVES;
			};
			case MANGROVE -> Blocks.MANGROVE_LEAVES;
			case ACACIA -> Blocks.ACACIA_LEAVES;
			case COFFEE -> CoffeeWood.LEAVES;
			case CRIMSON -> Blocks.NETHER_WART_BLOCK;
			case WARPED -> Blocks.WARPED_WART_BLOCK;
		};
		BlockState state = block.defaultBlockState();
		return state.hasProperty(LeavesBlock.DISTANCE)
				? state.setValue(LeavesBlock.DISTANCE, distance).setValue(BlockStateProperties.WATERLOGGED, isInWater(before)) : state;
	}

	private static BlockState chorus(PlantShape shape, PlantShape.Cell cell) {
		BlockState state = Blocks.CHORUS_PLANT.defaultBlockState();

		for (Direction direction : Direction.values()) {
			PlantPart near = shape.get(beside(cell, direction));
			boolean onGround = direction == Direction.DOWN && cell.y() == 0;
			state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction), onGround || near == PlantPart.CHORUS || near == PlantPart.FLOWER);
		}

		return state;
	}

	/** Those without anything to hold on to are left out. */
	private static Map<PlantShape.Cell, BlockState> vines(SaplingerType type, PlantShape shape, Set<PlantShape.Cell> hanging, RandomSource random) {
		Map<PlantShape.Cell, BlockState> vines = new HashMap<>();
		// From the top down, because they hang from each other.
		for (PlantShape.Cell cell : fromTheTop(shape, part -> part == PlantPart.VINE)) {
			if (!hanging.contains(cell)) {
				continue;
			}

			PlantShape.Cell above = beside(cell, Direction.UP);
			PlantPart holder = shape.get(above);

			if (type == SaplingerType.CRIMSON) {
				if (vines.containsKey(above) || holder != null && holder != PlantPart.VINE) {
					boolean isTip = !hanging.contains(beside(cell, Direction.DOWN));
					vines.put(cell, isTip ? Blocks.WEEPING_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, random.nextIntBetweenInclusive(17, GrowingPlantHeadBlock.MAX_AGE))
							: Blocks.WEEPING_VINES_PLANT.defaultBlockState());
				}

				continue;
			}

			BlockState upper = vines.get(above);
			BlockState state = Blocks.VINE.defaultBlockState();
			boolean held = false;

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				PlantPart near = shape.get(beside(cell, direction));
				boolean holds = near != null && near.holdsVines() || upper != null && upper.getValue(VineBlock.getPropertyForFace(direction));
				state = state.setValue(VineBlock.getPropertyForFace(direction), holds);
				held |= holds;
			}

			if (held) {
				vines.put(cell, state);
			}
		}

		return vines;
	}

	private static PlantShape.Cell beside(PlantShape.Cell cell, Direction direction) {
		return cell.offset(direction.getStepX(), direction.getStepY(), direction.getStepZ());
	}
}
