package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.PlacedLights;

public class PlacedLightsTest {
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

	/** High above all other tests, so their lights are too far away. */
	private static BlockPos sky(GameTestHelper helper, int height) {
		return helper.absolutePos(new BlockPos(3, height, 3));
	}

	/** This block when it shines the most. */
	private static BlockState brightest(Block block) {
		return block.getStateDefinition().getPossibleStates().stream().max(Comparator.comparingInt(BlockState::getLightEmission)).orElseThrow();
	}

	private static boolean areAround(GameTestHelper helper, BlockPos pos) {
		return new PlacedLights(helper.getLevel()).areAround(pos);
	}

	/** So nobody forgets one when the game gets a new kind. */
	@GameTest
	public void everyLightIsKnown(GameTestHelper helper) {
		List<Block> unknown = new ArrayList<>();
		List<Block> dark = new ArrayList<>();

		for (Block block : BuiltInRegistries.BLOCK) {
			BlockState state = brightest(block);
			int light = state.getLightEmission();

			if (light >= PlacedLights.WEAKEST && !state.is(PlacedLights.AVOIDED) && !state.is(PlacedLights.IGNORED)) {
				unknown.add(block);
			}

			if (light == 0 && state.is(PlacedLights.AVOIDED) || light < PlacedLights.WEAKEST && state.is(PlacedLights.IGNORED)) {
				dark.add(block);
			}

			helper.assertTrue(!state.is(PlacedLights.AVOIDED) || !state.is(PlacedLights.IGNORED), block + " is both");
		}

		helper.assertTrue(unknown.isEmpty(), "Nobody decided about " + unknown);
		helper.assertTrue(dark.isEmpty(), "These are no lights: " + dark);
		helper.succeed();
	}

	@GameTest
	public void lightsOfPeopleCount(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = sky(helper, 90);

		for (Block block : BuiltInRegistries.BLOCK) {
			BlockState state = brightest(block);

			// Of those that people make also the weak ones count, such as a cake with a candle.
			if (state.getLightEmission() >= PlacedLights.WEAKEST || state.is(PlacedLights.AVOIDED)) {
				level.setBlock(pos, state, QUIETLY);
				helper.assertTrue(level.getBlockState(pos) == state, block + " is not there");
				helper.assertTrue(areAround(helper, pos.east(5)) == state.is(PlacedLights.AVOIDED), block + " is wrong");
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIETLY);
			}
		}

		helper.assertTrue(!areAround(helper, pos), "Nothing should be left");
		helper.succeed();
	}

	/** Walls don't matter, so there are no dark corners. */
	@GameTest
	public void lightsReachSixteenBlocks(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = sky(helper, 140);
		level.setBlock(pos, Blocks.TORCH.defaultBlockState(), QUIETLY);

		for (Direction way : Direction.values()) {
			helper.assertTrue(areAround(helper, pos.relative(way, 16)), "16 blocks " + way);
			helper.assertTrue(!areAround(helper, pos.relative(way, 17)), "17 blocks " + way);
		}

		helper.assertTrue(!areAround(helper, pos.offset(12, 0, 12)), "It should be round");
		BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach(wall -> {
			if (!wall.equals(pos)) {
				level.setBlock(wall, Blocks.STONE.defaultBlockState(), QUIETLY);
			}
		});
		helper.assertTrue(areAround(helper, pos.east(10)), "Behind a wall");
		BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach(wall -> level.setBlock(wall, Blocks.AIR.defaultBlockState(), QUIETLY));
		helper.assertTrue(!areAround(helper, pos), "The torch is gone");
		helper.succeed();
	}

	/** What grows by itself doesn't count, but the same from the hand of a player does. */
	@GameTest
	public void placedLightsOfNatureCount(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos ground = sky(helper, 190);
		BlockPos pos = ground.above();
		BlockState air = Blocks.AIR.defaultBlockState();
		level.setBlock(ground, Blocks.STONE.defaultBlockState(), QUIETLY);
		player.snapTo(Vec3.atBottomCenterOf(pos.north(2)));

		ItemStack lichen = new ItemStack(Items.GLOW_LICHEN);
		lichen.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, lichen, new BlockHitResult(Vec3.upFromBottomCenterOf(ground, 1.0), Direction.UP, ground, false)));
		BlockState placed = level.getBlockState(pos);
		helper.assertTrue(placed.is(Blocks.GLOW_LICHEN), "It is not there");
		helper.assertTrue(areAround(helper, pos.east(8)), "Lichen that a player placed");
		level.setBlock(pos, air, QUIETLY);
		helper.assertTrue(!areAround(helper, pos.east(8)), "It is gone");
		// Not at the same place, because that one is remembered.
		level.setBlock(pos.above(), placed, QUIETLY);
		helper.assertTrue(!areAround(helper, pos.east(8)), "Lichen that grew there");
		level.setBlock(pos.above(), air, QUIETLY);

		BlockPos pool = ground.above(3);
		level.setBlock(pool.above(), Blocks.LAVA.defaultBlockState(), QUIETLY);
		helper.assertTrue(!areAround(helper, pool.east(8)), "Lava that was always there");
		level.setBlock(pool.above(), air, QUIETLY);
		helper.assertTrue(((BucketItem) Items.LAVA_BUCKET).emptyContents(player, level, pool, null) && level.getBlockState(pool).is(Blocks.LAVA), "The bucket is not empty");
		helper.assertTrue(areAround(helper, pool.east(8)), "Lava that a player poured out");
		level.setBlock(pool, air, QUIETLY);
		helper.assertTrue(((BucketItem) Items.WATER_BUCKET).emptyContents(player, level, pool, null) && !areAround(helper, pool.east(8)), "Water is no light");
		level.setBlock(pool, air, QUIETLY);

		// Planted vines only count while they have glow berries, no matter how far down.
		BlockPos ceiling = ground.above(7);
		level.setBlock(ceiling, Blocks.STONE.defaultBlockState(), QUIETLY);
		ItemStack berries = new ItemStack(Items.GLOW_BERRIES);
		berries.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, berries, new BlockHitResult(Vec3.atBottomCenterOf(ceiling), Direction.DOWN, ceiling, false)));
		BlockPos vine = ceiling.below();
		helper.assertTrue(level.getBlockState(vine).is(Blocks.CAVE_VINES), "The vine is not there but " + level.getBlockState(vine));
		helper.assertTrue(!areAround(helper, vine.east(8)), "A vine without berries");
		BlockState withBerries = brightest(Blocks.CAVE_VINES);
		level.setBlock(vine, Blocks.CAVE_VINES_PLANT.defaultBlockState(), QUIETLY);
		level.setBlock(vine.below(), withBerries, QUIETLY);
		helper.assertTrue(areAround(helper, vine.east(8)), "Glow berries on a vine that a player planted");
		level.setBlock(vine, air, QUIETLY);
		helper.assertTrue(!areAround(helper, vine.east(8)), "Glow berries that grew there");
		level.setBlock(vine.below(), air, QUIETLY);
		level.setBlock(ceiling, air, QUIETLY);

		// Only while it burns.
		BlockState candle = Blocks.CANDLE.defaultBlockState();
		level.setBlock(pos, candle, QUIETLY);
		helper.assertTrue(!areAround(helper, pos.east(8)), "A candle that nobody lit");
		level.setBlock(pos, candle.setValue(CandleBlock.LIT, true), QUIETLY);
		helper.assertTrue(areAround(helper, pos.east(8)), "A candle that burns");
		// Their own light is no reason to stay away from each other.
		level.setBlock(pos, Gremlins.GLOW.defaultBlockState(), QUIETLY);
		helper.assertTrue(!areAround(helper, pos.east(1)), "The light of a gremlin");
		level.setBlock(pos, air, QUIETLY);
		level.setBlock(ground, air, QUIETLY);
		helper.succeed();
	}
}
