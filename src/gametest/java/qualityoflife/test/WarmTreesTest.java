package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.CoffeeWood;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerType;
import qualityoflife.sapling.Saplingers;

/** The trees that mangrove, acacia and coffee saplingers turn into, each on ground of its own. */
public class WarmTreesTest {
	private static final int AROUND = 16;
	private static final int DEEPEST = 6;
	private static final int DRAWINGS = 30;

	/** Mud high up in the air, as uneven as a swamp, with water on it. Around the trunk it is always as deep as asked for. */
	private static void swamp(ServerLevel level, BlockPos base, int depth, double hills) {
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-AROUND, -DEEPEST, -AROUND), base.offset(AROUND, 3, AROUND))) {
			BlockPos from = pos.subtract(base);
			boolean isMiddle = Math.abs(from.getX()) + Math.abs(from.getZ()) <= 2;
			int ground = isMiddle ? 0 : (int) Math.round(hills * (Math.sin(from.getX() * 0.5) * 1.6 + Math.cos(from.getZ() * 0.4) * 1.4 - 0.8));
			boolean isBasin = Math.max(Math.abs(from.getX()), Math.abs(from.getZ())) == AROUND;
			Block block = from.getY() < ground || isBasin && from.getY() < depth ? Blocks.MUD : from.getY() < depth ? Blocks.WATER : Blocks.AIR;
			level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	/** Lily pads on the water, one of them above the place of the trunk, and torches and chests that somebody put on the land. */
	private static void litter(ServerLevel level, BlockPos base, int depth) {
		RandomSource random = RandomSource.create(depth);

		for (int x = 1 - AROUND; x < AROUND; x++) {
			for (int z = 1 - AROUND; z < AROUND; z++) {
				BlockPos pos = base.offset(x, 3, z);

				while (level.getBlockState(pos.below()).isAir()) {
					pos = pos.below();
				}

				boolean isWater = isInWater(level.getBlockState(pos.below()));
				boolean isMiddle = Math.abs(x) + Math.abs(z) <= 2;

				if (isWater && x == 0 && z == 0 || random.nextInt(8) == 0 && (isWater || !isMiddle)) {
					Block thing = isWater ? Blocks.LILY_PAD : (x + z) % 2 == 0 ? Blocks.CHEST : Blocks.TORCH;
					level.setBlock(pos, thing.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	private static void clear(ServerLevel level, BlockPos base) {
		BlockPos.betweenClosed(base.offset(-AROUND, -DEEPEST, -AROUND), base.offset(AROUND, 26, AROUND))
				.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
	}

	private static Map<BlockPos, BlockState> plan(GameTestHelper helper, SaplingerType type, BlockPos base) {
		List<GrowingPlant.Growth> plan = type.plan(helper.getLevel(), base);
		helper.assertTrue(plan != null, type + " does not fit");
		Map<BlockPos, BlockState> plant = new HashMap<>();
		plan.forEach(growth -> plant.put(growth.pos(), growth.after()));
		return plant;
	}

	private static long count(Map<BlockPos, BlockState> plant, Predicate<BlockState> which) {
		return plant.values().stream().filter(which).count();
	}

	/** Ends of roots that neither stand on firm ground nor lean on it. */
	static List<BlockPos> looseRoots(ServerLevel level, Map<BlockPos, BlockState> plant) {
		return plant.keySet().stream().filter(pos -> plant.get(pos).is(Blocks.MANGROVE_ROOTS)
				&& Direction.stream().filter(side -> SaplingerType.isTrunk(plant.getOrDefault(pos.relative(side), Blocks.AIR.defaultBlockState()))).count() < 2
				&& Direction.stream().map(pos::relative).noneMatch(near -> level.getBlockState(near).isFaceSturdy(level, near, Direction.UP))).toList();
	}

	private static boolean isInWater(BlockState state) {
		return state.getFluidState().is(Fluids.WATER);
	}

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 200)
	public void mangrovesStandInWater(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos base = helper.absolutePos(BlockPos.ZERO).above(150);

		for (int depth = 0; depth <= 3; depth++) {
			swamp(level, base, depth, 1.0);
			litter(level, base, depth);
			helper.assertTrue(SaplingerType.MANGROVE.canGrowAt(level, base) == depth <= 2, "Wrong in water " + depth + " deep");
			helper.assertTrue(depth == 0 || !SaplingerType.OAK.canGrowAt(level, base), "An oak grows in water");

			if (depth > 2) {
				continue;
			}

			int feet = 0;
			int carpets = 0;

			for (int i = 0; i < DRAWINGS; i++) {
				String where = " in water " + depth + " deep";
				Map<BlockPos, BlockState> plant = plan(helper, SaplingerType.MANGROVE, base);
				Set<BlockPos> standing = new HashSet<>();

				plant.forEach((pos, state) -> {
					BlockState before = level.getBlockState(pos);
					helper.assertTrue(before.isAir() || before.is(Blocks.WATER) || before.is(Blocks.LILY_PAD), "It replaces " + before + where);
					helper.assertTrue(isInWater(before) == isInWater(state), state + " in place of " + before + where);

					if (state.is(Blocks.MANGROVE_ROOTS)) {
						if (level.getBlockState(pos.below()).is(Blocks.MUD) && !pos.equals(base)) {
							standing.add(pos);
						}
					} else if (state.is(Blocks.MOSS_CARPET)) {
						helper.assertTrue(plant.get(pos.below()).is(Blocks.MANGROVE_ROOTS), "Moss lies on " + plant.get(pos.below()));
					} else if (state.is(Blocks.MANGROVE_PROPAGULE)) {
						helper.assertTrue(state.getValue(MangrovePropaguleBlock.HANGING) && plant.get(pos.above()).is(Blocks.MANGROVE_LEAVES), "A propagule hangs from " + plant.get(pos.above()));
					}
				});
				List<BlockPos> loose = looseRoots(level, plant);
				helper.assertTrue(loose.isEmpty(), "A root ends in the air or on a lily pad or torch at " + loose + where);
				feet += standing.size();
				carpets += count(plant, state -> state.is(Blocks.MOSS_CARPET));
				helper.assertTrue(standing.size() >= 4, "Only " + standing.size() + " roots on the ground" + where);
				helper.assertTrue(count(plant, state -> state.is(Blocks.MANGROVE_PROPAGULE)) >= 10 && count(plant, state -> state.is(Blocks.VINE)) >= 5, "Nothing hangs from it" + where);
			}

			System.out.println("MANGROVE in water " + depth + " deep: " + (double) feet / DRAWINGS + " roots on the ground, " + (double) carpets / DRAWINGS + " moss carpets");
			leavesNoHole(helper, base);
			clear(level, base);
		}

		clear(level, base);
		helper.succeed();
	}

	/** A saplinger that follows a carrot walks over the lily pads of its swamp. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 200)
	public void mangrovesGrowFromALilyPad(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos base = helper.absolutePos(BlockPos.ZERO).above(150);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.snapTo(Vec3.atBottomCenterOf(base.offset(AROUND, 2, 0)));

		for (int depth = 1; depth <= 2; depth++) {
			swamp(level, base, depth, 0.0);
			litter(level, base, depth);
			Saplinger saplinger = Saplingers.TYPES.get(SaplingerType.MANGROVE).create(level, EntitySpawnReason.COMMAND);
			saplinger.snapTo(Vec3.atBottomCenterOf(base.above(depth)).add(0.0, 0.1, 0.0));
			level.addFreshEntity(saplinger);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT, 2));
			player.interactOn(saplinger, InteractionHand.MAIN_HAND, Vec3.ZERO);
			helper.assertTrue(player.getMainHandItem().getCount() == 1 && saplinger.isRemoved(), "It does not grow from a lily pad on water " + depth + " deep");
			GrowingPlant.finishAll();

			for (int y = 0; y <= depth; y++) {
				helper.assertTrue(level.getBlockState(base.above(y)).is(Blocks.MANGROVE_ROOTS), level.getBlockState(base.above(y)) + " in place of its trunk");
			}

			clear(level, base);
		}

		helper.succeed();
	}

	/** Sand, gravel and stone are no ground for it, whatever is above them. */
	@GameTest
	public void mangrovesNeedTheirGround(GameTestHelper helper) {
		BlockPos ground = helper.absolutePos(new BlockPos(3, 1, 3));
		ServerLevel level = helper.getLevel();

		for (int depth = 0; depth <= 2; depth++) {
			for (Block block : List.of(Blocks.MUD, Blocks.CLAY, Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.GRAVEL, Blocks.STONE)) {
				boolean isRight = !List.of(Blocks.SAND, Blocks.GRAVEL, Blocks.STONE).contains(block);
				level.setBlock(ground, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				helper.assertTrue(SaplingerType.MANGROVE.canGrowAt(level, ground.above()) == isRight, "Wrong on " + block + " below " + depth + " blocks of water");
			}

			level.setBlock(ground.above(depth + 1), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		BlockPos.betweenClosed(ground, ground.above(3)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
		helper.succeed();
	}

	private static void leavesNoHole(GameTestHelper helper, BlockPos base) {
		ServerLevel level = helper.getLevel();
		Set<BlockPos> water = new HashSet<>();
		BlockPos.betweenClosed(base.offset(-AROUND, -DEEPEST, -AROUND), base.offset(AROUND, 3, AROUND)).forEach(pos -> {
			if (isInWater(level.getBlockState(pos))) {
				water.add(pos.immutable());
			}
		});
		List<GrowingPlant.Growth> plan = SaplingerType.MANGROVE.plan(level, base);
		GrowingPlant.growNow(level, base, plan);
		water.forEach(pos -> helper.assertTrue(isInWater(level.getBlockState(pos)), level.getBlockState(pos) + " is a hole in the water at " + pos.subtract(base)));
		plan.forEach(growth -> helper.assertTrue(level.getBlockState(growth.pos()).is(growth.after().getBlock()), growth.after() + " did not stay at " + growth.pos().subtract(base)));
	}

	/** From every free place between the roots, for somebody on foot and for a boat on the water. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 200)
	public void nobodyIsCaughtBetweenRoots(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos base = helper.absolutePos(BlockPos.ZERO).above(150);
		swamp(level, base, 1, 0.0);

		for (int i = 0; i < DRAWINGS; i++) {
			Map<BlockPos, BlockState> plant = plan(helper, SaplingerType.MANGROVE, base);

			for (int width = 1; width <= 2; width++) {
				Set<BlockPos> reached = new HashSet<>(Set.of(base.offset(12, 0, 12)));
				Deque<BlockPos> edge = new ArrayDeque<>(reached);

				while (!edge.isEmpty()) {
					BlockPos pos = edge.remove();

					for (Direction side : Direction.Plane.HORIZONTAL) {
						BlockPos next = pos.relative(side);

						if (Math.max(Math.abs(next.getX() - base.getX()), Math.abs(next.getZ() - base.getZ())) <= 13 && isFree(plant, next, width) && reached.add(next)) {
							edge.add(next);
						}
					}
				}

				for (BlockPos pos : BlockPos.betweenClosed(base.offset(-7, 0, -7), base.offset(7, 0, 7))) {
					helper.assertTrue(!isFree(plant, pos, width) || reached.contains(pos), "Somebody " + width + " wide is caught at " + pos.subtract(base));
				}
			}
		}

		clear(level, base);
		helper.succeed();
	}

	private static boolean isFree(Map<BlockPos, BlockState> plant, BlockPos corner, int width) {
		return BlockPos.betweenClosedStream(corner, corner.offset(width - 1, 1, width - 1)).noneMatch(pos -> plant.containsKey(pos) && !plant.get(pos).is(Blocks.MOSS_CARPET));
	}

	/** One carrot is no harvest for a year, and nobody takes it for a coffee tree. */
	@GameTest
	public void coffeeStaysSmall(GameTestHelper helper) {
		BlockPos base = helper.absolutePos(BlockPos.ZERO).atY(240);
		long fewest = Long.MAX_VALUE;
		long most = 0;
		long all = 0;

		for (int i = 0; i < 100; i++) {
			Map<BlockPos, BlockState> plant = plan(helper, SaplingerType.COFFEE, base);
			long leaves = count(plant, state -> state.is(CoffeeWood.LEAVES));
			fewest = Math.min(fewest, leaves);
			most = Math.max(most, leaves);
			all += leaves;
			int top = plant.keySet().stream().mapToInt(pos -> pos.getY() - base.getY() + 1).max().orElseThrow();
			int reach = plant.keySet().stream().mapToInt(pos -> Math.max(Math.abs(pos.getX() - base.getX()), Math.abs(pos.getZ() - base.getZ()))).max().orElseThrow();
			helper.assertTrue(top >= 14 && top <= 18 && reach >= 7 && reach <= 10, "It is " + top + " blocks high and reaches " + reach + " blocks to a side");
			helper.assertTrue(count(plant, state -> !state.is(CoffeeWood.LEAVES) && !state.is(CoffeeWood.LOG) && !state.is(CoffeeWood.WOOD)) == 0, "Something else is in it");
		}

		System.out.println("COFFEE saplingers grow " + fewest + " to " + most + " leaves, " + all / 100 + " on average");
		// Of 5500 trees the smallest had 319 and the largest 403.
		helper.assertTrue(fewest >= 300 && most <= 420 && all >= 340 * 100 && all <= 370 * 100, fewest + " to " + most + " leaves, " + all / 100 + " on average");
		helper.succeed();
	}

	/** What earlier trees of these kinds leave, other plants treat like the parts of any tree. */
	@GameTest
	public void othersKnowTheirParts(GameTestHelper helper) {
		for (Block leaves : List.of(Blocks.MANGROVE_LEAVES, Blocks.ACACIA_LEAVES, CoffeeWood.LEAVES)) {
			helper.assertTrue(GrowingPlant.canReplace(leaves.defaultBlockState()) && leaves.defaultBlockState().is(BlockTags.LEAVES), leaves + " should give way");
		}

		for (Block wood : List.of(Blocks.MANGROVE_LOG, Blocks.MANGROVE_WOOD, Blocks.MANGROVE_ROOTS, Blocks.ACACIA_LOG, Blocks.ACACIA_WOOD, CoffeeWood.LOG, CoffeeWood.WOOD)) {
			helper.assertTrue(SaplingerType.isTrunk(wood.defaultBlockState()) && !GrowingPlant.canReplace(wood.defaultBlockState()), wood + " should stay");
		}

		helper.assertTrue(GrowingPlant.canReplace(MangrovePropaguleBlock.createNewHangingPropagule()), "A hanging propagule should give way");
		helper.assertFalse(GrowingPlant.canReplace(Blocks.MANGROVE_PROPAGULE.defaultBlockState()), "A planted propagule should stay");
		helper.assertFalse(GrowingPlant.canReplace(Blocks.MOSS_CARPET.defaultBlockState()), "Somebody's carpet should stay");

		// Another tree grows through the leaf, and its propagule doesn't stay in the air.
		BlockPos leaf = new BlockPos(3, 4, 3);
		helper.setBlock(leaf, Blocks.MANGROVE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
		helper.setBlock(leaf.below(), MangrovePropaguleBlock.createNewHangingPropagule());
		BlockPos there = helper.absolutePos(leaf);
		GrowingPlant.growNow(helper.getLevel(), there, List.of(new GrowingPlant.Growth(there, helper.getLevel().getBlockState(there), Blocks.OAK_WOOD.defaultBlockState())));
		helper.assertBlockPresent(Blocks.OAK_WOOD, leaf);
		helper.assertBlockPresent(Blocks.AIR, leaf.below());
		helper.succeed();
	}
}
