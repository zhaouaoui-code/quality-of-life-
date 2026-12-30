package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.SaplingerType;

public class SaplingerTest {
	/** Many drawings of each plant high up in the air, where nothing is in the way. */
	@GameTest
	public void plantsHaveTheRightSize(GameTestHelper helper) {
		BlockPos base = helper.absolutePos(BlockPos.ZERO).atY(240);

		for (SaplingerType type : SaplingerType.values()) {
			for (int i = 0; i < 40; i++) {
				List<GrowingPlant.Growth> plan = type.plan(helper.getLevel(), base);
				helper.assertTrue(plan != null, type + " does not fit into the open air");
				helper.assertTrue(plan.stream().anyMatch(growth -> growth.pos().equals(base) && SaplingerType.isTrunk(growth.after())), type + " has no trunk where it was planted");
				int top = 0;

				for (GrowingPlant.Growth growth : plan) {
					BlockPos pos = growth.pos().subtract(base);
					top = Math.max(top, pos.getY() + 1);
					helper.assertTrue(Math.abs(pos.getX()) <= 14 && Math.abs(pos.getZ()) <= 14 && pos.getY() >= -5, type + " reaches " + pos);
					helper.assertTrue(growth.after().getValueOrElse(LeavesBlock.DISTANCE, 1) < LeavesBlock.DECAY_DISTANCE, type + " has leaves that decay");
				}

				helper.assertTrue(top >= 11 && top <= 44, type + " is " + top + " blocks high");
				helper.assertTrue(plan.stream().map(GrowingPlant.Growth::pos).distinct().count() == plan.size(), type + " changes a block twice");
			}
		}

		helper.succeed();
	}

	@GameTest
	public void everySaplingerHasAHome(GameTestHelper helper) {
		var registries = helper.getLevel().registryAccess();

		for (SaplingerType type : SaplingerType.values()) {
			helper.assertTrue(registries.lookupOrThrow(Registries.BIOME).get(type.biomes).map(biomes -> biomes.size() > 0).orElse(false), type + " has no biome");
		}

		helper.succeed();
	}

	@GameTest
	public void saplingersLikeTheRightFood(GameTestHelper helper) {
		ItemStack apple = new ItemStack(Items.APPLE);
		ItemStack carrot = new ItemStack(Items.CARROT);
		ItemStack fungus = new ItemStack(Items.WARPED_FUNGUS);
		ItemStack chorus = new ItemStack(Items.CHORUS_FRUIT);
		helper.assertTrue(SaplingerType.OAK.likes(carrot) && !SaplingerType.OAK.likes(apple) && !SaplingerType.OAK.likes(fungus) && !SaplingerType.OAK.likes(chorus), "Oak");
		helper.assertTrue(SaplingerType.CRIMSON.likes(fungus) && SaplingerType.WARPED.likes(fungus) && !SaplingerType.WARPED.likes(carrot), "Nether");
		helper.assertTrue(SaplingerType.CHORUS.likes(chorus) && !SaplingerType.CHORUS.likes(carrot), "Chorus");
		helper.succeed();
	}

	// Nobody comes to harm beside a growing plant

	private static final BlockPos SPOT = new BlockPos(3, 2, 3);

	/** Lets this block appear as part of a plant. */
	private static void grow(GameTestHelper helper, BlockPos pos, Block block) {
		BlockPos there = helper.absolutePos(pos);
		GrowingPlant.growNow(helper.getLevel(), there, List.of(new GrowingPlant.Growth(there, helper.getLevel().getBlockState(there), block.defaultBlockState())));
	}

	private static ServerPlayer playerAt(GameTestHelper helper, double x, double y, double z) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(x, y, z)));
		return player;
	}

	private static void ground(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos, Blocks.GRASS_BLOCK));
	}

	private static BlockState oldLeaves() {
		return Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
	}

	@GameTest(maxTicks = 60)
	public void leavesAroundAHeadWait(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = playerAt(helper, 3.5, 2.0, 3.5);
		helper.setBlock(SPOT.above(), oldLeaves());
		grow(helper, SPOT.above(), Blocks.OAK_WOOD);
		helper.startSequence().thenExecuteFor(20, () -> helper.assertBlockPresent(Blocks.OAK_LEAVES, SPOT.above()))
				.thenExecute(() -> player.snapTo(helper.absoluteVec(new Vec3(0.5, 2.0, 0.5)))).thenIdle(3)
				.thenExecute(() -> helper.assertBlockPresent(Blocks.OAK_WOOD, SPOT.above())).thenSucceed();
	}

	@GameTest(maxTicks = 60)
	public void leavesUnderFeetStay(GameTestHelper helper) {
		ground(helper);
		playerAt(helper, 3.5, 3.0, 3.5);

		for (Block block : List.of(Blocks.PALE_HANGING_MOSS, Blocks.VINE, Blocks.WEEPING_VINES_PLANT)) {
			helper.setBlock(SPOT, oldLeaves());
			grow(helper, SPOT, block);
			helper.assertBlockPresent(Blocks.OAK_LEAVES, SPOT);
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void carpetHidesNobody(GameTestHelper helper) {
		ground(helper);
		helper.setBlock(SPOT, Blocks.PALE_MOSS_CARPET);
		Mob chicken = helper.spawn(EntityTypes.CHICKEN, new Vec3(3.5, 2.1, 3.5));
		chicken.setNoAi(true);
		grow(helper, SPOT, Blocks.PALE_OAK_WOOD);
		helper.startSequence().thenExecuteFor(20, () -> helper.assertBlockPresent(Blocks.PALE_MOSS_CARPET, SPOT))
				.thenExecute(chicken::discard).thenIdle(3)
				.thenExecute(() -> helper.assertBlockPresent(Blocks.PALE_OAK_WOOD, SPOT)).thenSucceed();
	}

	/** Beside a boat and above it, where someone stands up to get off. */
	@GameTest(maxTicks = 60)
	public void boatKeepsItsRoom(GameTestHelper helper) {
		ground(helper);
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(3.5, 2.0, 3.5));
		ServerPlayer player = playerAt(helper, 3.5, 2.0, 3.5);
		helper.assertTrue(player.startRiding(boat), "The player did not get into the boat");
		List<BlockPos> close = List.of(SPOT.east(), SPOT.above(2));
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> close.forEach(pos -> grow(helper, pos, Blocks.OAK_WOOD)))
				.thenExecuteFor(20, () -> close.forEach(pos -> helper.assertBlockPresent(Blocks.AIR, pos)))
				.thenExecute(() -> {
					player.stopRiding();
					player.snapTo(helper.absoluteVec(new Vec3(0.5, 2.0, 0.5)));
					boat.discard();
				}).thenIdle(3)
				.thenExecute(() -> close.forEach(pos -> helper.assertBlockPresent(Blocks.OAK_WOOD, pos))).thenSucceed();
	}

	/** Someone who left the game comes back to the same spot. */
	@GameTest(maxTicks = 60)
	public void absentPlayersKeepTheirRoom(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = playerAt(helper, 3.5, 2.0, 3.5);
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.assertFalse(helper.getLevel().players().contains(player), "The player is still there");
		grow(helper, SPOT, Blocks.OAK_WOOD);
		grow(helper, SPOT.above(), Blocks.OAK_WOOD);
		grow(helper, SPOT.east(3), Blocks.OAK_WOOD);
		helper.startSequence().thenExecuteFor(20, () -> {
			helper.assertBlockPresent(Blocks.AIR, SPOT);
			helper.assertBlockPresent(Blocks.AIR, SPOT.above());
			helper.assertBlockPresent(Blocks.OAK_WOOD, SPOT.east(3));
		}).thenSucceed();
	}

	/** After a restart nobody knows where players had left. */
	@GameTest
	public void playersComeBackBesideTrunk(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = playerAt(helper, 3.5, 2.0, 3.5);
		Vec3 before = player.position();
		GrowingPlant.leaveTrunk(player);
		helper.assertTrue(player.position().equals(before), "Moved without a trunk");
		BlockPos.betweenClosed(SPOT.offset(-1, 0, -1), SPOT.offset(1, 3, 1)).forEach(pos -> helper.setBlock(pos, Blocks.OAK_WOOD));
		helper.assertTrue(player.isInWall(), "The player should be inside the trunk");
		GrowingPlant.leaveTrunk(player);
		helper.assertFalse(player.isInWall(), "Still inside the trunk at " + player.position());
		helper.assertTrue(player.position().distanceTo(before) < 6.0 && helper.getLevel().noCollision(player), "Moved to " + player.position() + " from " + before);
		helper.succeed();
	}

	@GameTest
	public void climbedVinesStay(GameTestHelper helper) {
		ground(helper);
		helper.setBlock(SPOT.north(), Blocks.STONE);
		helper.setBlock(SPOT, Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true));
		grow(helper, SPOT, Blocks.PALE_HANGING_MOSS);
		helper.assertBlockPresent(Blocks.VINE, SPOT);
		grow(helper, SPOT, Blocks.OAK_WOOD);
		helper.assertBlockPresent(Blocks.OAK_WOOD, SPOT);
		helper.succeed();
	}

	@GameTest(maxTicks = 140)
	public void playersAreNotShutIn(GameTestHelper helper) {
		ground(helper);
		playerAt(helper, 4.5, 2.0, 3.5);
		growWideFoot(helper, SPOT.east(), 2);
	}

	@GameTest(maxTicks = 140)
	public void absentPlayersAreNotShutIn(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = playerAt(helper, 4.5, 2.0, 3.5);
		helper.getLevel().getServer().getPlayerList().remove(player);
		growWideFoot(helper, SPOT.east(), 2);
	}

	@GameTest(maxTicks = 140)
	public void animalsAreNotShutIn(GameTestHelper helper) {
		ground(helper);
		Mob chicken = helper.spawn(EntityTypes.CHICKEN, new Vec3(3.5, 2.0, 4.5));
		chicken.setNoAi(true);
		growWideFoot(helper, SPOT.south(), 1);
	}

	/** Without a way out, a solid foot of 5 x 5 blocks would close around whoever stands in it. */
	private static void growWideFoot(GameTestHelper helper, BlockPos someone, int height) {
		List<GrowingPlant.Growth> plan = new ArrayList<>();
		BlockPos.betweenClosed(SPOT.offset(-2, 0, -2), SPOT.offset(2, 2, 2)).forEach(pos ->
				plan.add(new GrowingPlant.Growth(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Blocks.OAK_WOOD.defaultBlockState())));
		GrowingPlant.grow(helper.getLevel(), helper.absolutePos(SPOT), plan);
		helper.startSequence().thenIdle(100).thenExecute(() -> {
			long grown = plan.stream().filter(growth -> helper.getLevel().getBlockState(growth.pos()).is(Blocks.OAK_WOOD)).count();
			// The 9 columns that touch a player wait.
			helper.assertTrue(grown >= plan.size() - 27, "Only " + grown + " of " + plan.size() + " blocks grew");
			helper.assertTrue(canLeave(helper, someone, height), "Shut in by the foot of the plant");
		}).thenSucceed();
	}

	private static boolean canLeave(GameTestHelper helper, BlockPos start, int height) {
		List<BlockPos> reached = new ArrayList<>(List.of(start));

		for (int i = 0; i < reached.size(); i++) {
			BlockPos pos = reached.get(i);

			if (Math.max(Math.abs(pos.getX() - SPOT.getX()), Math.abs(pos.getZ() - SPOT.getZ())) > 2) {
				return true;
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos next = pos.relative(direction);

				if (!reached.contains(next) && helper.getBlockState(next).isAir() && (height == 1 || helper.getBlockState(next.above()).isAir())) {
					reached.add(next);
				}
			}
		}

		return false;
	}
}
