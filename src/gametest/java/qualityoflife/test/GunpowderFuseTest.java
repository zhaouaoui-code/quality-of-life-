package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.GunpowderFuseBlock;

/** Gunpowder on the ground, which burns away and lights TNT. */
public class GunpowderFuseTest {
	private static final int STEP = GunpowderFuseBlock.STEP;

	private static void room(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.STONE : Blocks.AIR);
		});
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(4.5));
	}

	private static void pour(GameTestHelper helper, BlockPos... places) {
		for (BlockPos place : places) {
			BlockPos pos = helper.absolutePos(place);
			helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(Dynamite.GUNPOWDER_FUSE.defaultBlockState(), helper.getLevel(), pos));
		}
	}

	private static void ignite(GameTestHelper helper, BlockPos pos) {
		helper.assertTrue(GunpowderFuseBlock.ignite(helper.getLevel(), helper.absolutePos(pos)), "It can't be lit at " + pos);
	}

	/** 0 if it is not lit, and -1 if there is none. */
	private static int burning(GameTestHelper helper, BlockPos pos) {
		BlockState state = helper.getBlockState(pos);
		return state.is(Dynamite.GUNPOWDER_FUSE) ? state.getValue(GunpowderFuseBlock.BURNING) : -1;
	}

	private static InteractionResult click(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		BlockPos real = helper.absolutePos(pos);
		return player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(real).add(0.0, 0.5, 0.0), Direction.UP, real, false));
	}

	@GameTest
	public void gunpowderIsPoured(GameTestHelper helper) {
		room(helper);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 1.5), new ItemStack(Items.GUNPOWDER, 8));
		Stat<Item> used = Stats.ITEM_USED.get(Items.GUNPOWDER);
		int before = player.getStats().getValue(used);
		click(helper, player, new BlockPos(3, 0, 3));
		helper.assertBlockPresent(Dynamite.GUNPOWDER_FUSE, new BlockPos(3, 1, 3));
		helper.assertTrue(player.getStats().getValue(used) == before + 1, "It counts as " + (player.getStats().getValue(used) - before));
		// Anything else would let the other hand have a go, which may hold flint and steel.
		helper.assertTrue(click(helper, player, new BlockPos(3, 1, 3)) == InteractionResult.FAIL && click(helper, player, new BlockPos(3, 0, 3)) == InteractionResult.FAIL, "The other hand would be next");
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 2, 3));
		// Chests still open.
		helper.setBlock(new BlockPos(5, 1, 5), Blocks.CHEST);
		click(helper, player, new BlockPos(5, 1, 5));
		helper.assertTrue(player.containerMenu instanceof ChestMenu, "The chest did not open");
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 2, 5));
		player.closeContainer();
		// Not into water, and not where nothing holds it.
		helper.setBlock(new BlockPos(1, 1, 5), Blocks.WATER);
		click(helper, player, new BlockPos(1, 0, 5));
		helper.assertBlockPresent(Blocks.WATER, new BlockPos(1, 1, 5));
		helper.setBlock(new BlockPos(1, 1, 5), Blocks.OAK_FENCE);
		click(helper, player, new BlockPos(1, 1, 5));
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 2, 5));
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void itConnects(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(3, 1, 2), Blocks.STONE);
		helper.setBlock(new BlockPos(3, 1, 6), Blocks.TNT);
		pour(helper, new BlockPos(3, 2, 2), new BlockPos(3, 1, 3), new BlockPos(3, 1, 4), new BlockPos(3, 1, 5), new BlockPos(4, 1, 4), new BlockPos(1, 1, 1));
		BlockState step = helper.getBlockState(new BlockPos(3, 1, 3));
		helper.assertTrue(step.getValue(GunpowderFuseBlock.NORTH) == RedstoneSide.UP && step.getValue(GunpowderFuseBlock.SOUTH) == RedstoneSide.SIDE
				&& step.getValue(GunpowderFuseBlock.EAST) == RedstoneSide.NONE, "Below the step it is " + step);
		helper.assertTrue(helper.getBlockState(new BlockPos(3, 2, 2)).getValue(GunpowderFuseBlock.SOUTH) == RedstoneSide.SIDE, "It should go down the step");
		BlockState corner = helper.getBlockState(new BlockPos(3, 1, 4));
		helper.assertTrue(corner.getValue(GunpowderFuseBlock.EAST) == RedstoneSide.SIDE && corner.getValue(GunpowderFuseBlock.WEST) == RedstoneSide.NONE, "In the middle it is " + corner);
		helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 5)).getValue(GunpowderFuseBlock.SOUTH) == RedstoneSide.SIDE, "It should reach the TNT");
		helper.assertTrue(helper.getBlockState(new BlockPos(1, 1, 1)) == Dynamite.GUNPOWDER_FUSE.defaultBlockState(), "Alone it should be a small heap");
		// Taking away the powder on the step takes away the connection.
		helper.setBlock(new BlockPos(3, 2, 2), Blocks.AIR);
		helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 3)).getValue(GunpowderFuseBlock.NORTH) == RedstoneSide.NONE, "It still goes up");
		pour(helper, new BlockPos(3, 2, 2));
		helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 3)).getValue(GunpowderFuseBlock.NORTH) == RedstoneSide.UP, "The lower one did not notice the upper one");
		room(helper);
		helper.succeed();
	}

	/** One block after the other, with light, and nothing is left. */
	@GameTest(maxTicks = 80)
	public void theFlameRunsAlong(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(1, 0, 3), Blocks.OAK_PLANKS);
		helper.setBlock(new BlockPos(3, 1, 4), Blocks.OAK_PLANKS);
		// The one at the end lies diagonally, so the flame does not reach it.
		BlockPos[] line = {new BlockPos(1, 1, 3), new BlockPos(2, 1, 3), new BlockPos(3, 1, 3), new BlockPos(4, 1, 3), new BlockPos(5, 1, 3)};
		BlockPos apart = new BlockPos(6, 1, 4);
		pour(helper, line);
		pour(helper, apart);
		ignite(helper, line[0]);
		helper.assertTrue(!GunpowderFuseBlock.ignite(helper.getLevel(), helper.absolutePos(line[0])), "It was lit twice");

		for (int i = 0; i < line.length; i++) {
			int place = i;
			helper.runAfterDelay(STEP * i + 2, () -> {
				helper.assertTrue(burning(helper, line[place]) == 1 && helper.getBlockState(line[place]).getLightEmission() > 7, place + " should have just caught fire, but is at " + burning(helper, line[place]));
				helper.assertTrue(place + 1 == line.length || burning(helper, line[place + 1]) == 0, "The flame is too fast");
				helper.assertTrue(place < 2 || burning(helper, line[place - 2]) == 3, "The one before is at " + burning(helper, line[Math.max(place - 2, 0)]));
				helper.assertTrue(place < 4 || burning(helper, line[place - 4]) == -1, "The first should be gone");
			});
		}

		helper.runAfterDelay(STEP * (line.length + 3) + 3, () -> {
			for (BlockPos pos : line) {
				helper.assertBlockPresent(Blocks.AIR, pos);
			}

			helper.assertTrue(burning(helper, apart) == 0, "It jumped over the corner");
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "Something was dropped");
			helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(3, 1, 4));
			helper.assertTrue(BlockPos.betweenClosedStream(1, 1, 1, 6, 6, 6).noneMatch(pos -> helper.getBlockState(pos).is(Blocks.FIRE)), "It set something on fire");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void theFlameClimbsSteps(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.STONE);
		BlockPos end = new BlockPos(5, 1, 3);
		pour(helper, new BlockPos(1, 1, 3), new BlockPos(2, 1, 3), new BlockPos(3, 2, 3), new BlockPos(4, 1, 3), end);
		ignite(helper, new BlockPos(1, 1, 3));
		helper.runAfterDelay(STEP * 4 + 2, () -> helper.assertTrue(burning(helper, end) == 1, "It did not get over the step"));
		helper.runAfterDelay(STEP * 8 + 3, () -> {
			helper.assertTrue(BlockPos.betweenClosedStream(1, 1, 1, 6, 6, 6).noneMatch(pos -> helper.getBlockState(pos).is(Dynamite.GUNPOWDER_FUSE)), "Some is left");
			helper.succeed();
		});
	}

	/** The TNT goes off, but the powder on top of it passes the flame on before it falls. */
	@GameTest(maxTicks = 60)
	public void theFlameGetsOverTnt(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(2, 1, 3), Blocks.TNT);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.TNT);
		BlockPos end = new BlockPos(5, 1, 3);
		pour(helper, new BlockPos(1, 1, 3), new BlockPos(2, 2, 3), new BlockPos(3, 2, 3), new BlockPos(4, 1, 3), end);
		ignite(helper, new BlockPos(1, 1, 3));
		helper.runAfterDelay(STEP * 4 + 2, () -> {
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			lit.forEach(PrimedTnt::discard);
			helper.assertTrue(lit.size() == 2, lit.size() + " of the two are lit");
			helper.assertTrue(burning(helper, end) == 1, "It did not get over the TNT");
			room(helper);
			helper.succeed();
		});
	}

	/** Two flames reach the same TNT, in any order, and only one of them goes on over it. */
	@GameTest(maxTicks = 60)
	public void theFlameGetsOverTntFromTwoSides(GameTestHelper helper) {
		getOverTntFromTwoSides(helper, false);
	}

	@GameTest(maxTicks = 60)
	public void theFlameGetsOverTntFromTwoOtherSides(GameTestHelper helper) {
		getOverTntFromTwoSides(helper, true);
	}

	private static void getOverTntFromTwoSides(GameTestHelper helper, boolean swapped) {
		room(helper);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.TNT);
		helper.setBlock(swapped ? new BlockPos(3, 2, 2) : new BlockPos(2, 2, 3), Blocks.STONE);
		BlockPos start = new BlockPos(2, 1, 2);
		BlockPos end = new BlockPos(5, 1, 3);
		pour(helper, start, new BlockPos(3, 1, 2), new BlockPos(2, 1, 3), new BlockPos(3, 2, 3), new BlockPos(4, 1, 3), end);
		ignite(helper, start);
		assertReached(helper, end, 4, 1);
	}

	/** The line goes up on TNT, and from there back on more TNT that is right above its start. */
	@GameTest(maxTicks = 60)
	public void theFlameClimbsATowerOfTnt(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.TNT);
		helper.setBlock(new BlockPos(2, 2, 3), Blocks.TNT);
		helper.setBlock(new BlockPos(1, 2, 3), Blocks.STONE);
		BlockPos start = new BlockPos(2, 1, 3);
		BlockPos end = new BlockPos(1, 3, 3);
		pour(helper, start, new BlockPos(3, 2, 3), new BlockPos(2, 3, 3), end);
		ignite(helper, start);
		assertReached(helper, end, 3, 2);
	}

	private static void assertReached(GameTestHelper helper, BlockPos end, int steps, int tnt) {
		helper.runAfterDelay(STEP * steps + 2, () -> {
			helper.assertTrue(burning(helper, end) == 1, "The end is at " + burning(helper, end));
		});
		helper.runAfterDelay(STEP * (steps + 1) + 2, () -> {
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			lit.forEach(PrimedTnt::discard);
			helper.assertTrue(lit.size() == tnt && all(helper, ItemEntity.class).isEmpty(), lit.size() + " TNT are lit, and there lie " + all(helper, ItemEntity.class));
			room(helper);
			helper.succeed();
		});
	}

	/** Somebody closes a gap while the end before it still burns. */
	@GameTest(maxTicks = 60)
	public void whatIsPouredLateBurnsToo(GameTestHelper helper) {
		room(helper);
		BlockPos place = new BlockPos(3, 1, 3);
		pour(helper, place);
		ignite(helper, place);
		helper.runAfterDelay(STEP * 2 + 2, () -> pour(helper, place.east()));
		helper.runAfterDelay(STEP * 3 + 2, () -> {
			helper.assertTrue(burning(helper, place.east()) == 1, "It stayed cold");
			helper.succeed();
		});
	}

	/** Beside it, above it and under it, and every kind stays what it is. */
	@GameTest(maxTicks = 60)
	public void itLightsTnt(GameTestHelper helper) {
		room(helper);
		BlockPos middle = new BlockPos(3, 2, 3);
		List<Block> kinds = List.of(Blocks.TNT, Dynamite.SMOKE_TNT, Dynamite.NAUSEA_TNT, Dynamite.FIRE_TNT);
		helper.setBlock(middle.below(), kinds.get(0));
		helper.setBlock(middle.above(), kinds.get(1));
		helper.setBlock(middle.east(), kinds.get(2));
		helper.setBlock(middle.north(), kinds.get(3));
		pour(helper, middle);
		ignite(helper, middle);
		helper.runAfterDelay(STEP + 2, () -> {
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			helper.assertTrue(lit.size() == 4 && kinds.stream().allMatch(kind -> lit.stream().anyMatch(tnt -> tnt.getBlockState().is(kind))), "Lit: " + lit.stream().map(PrimedTnt::getBlockState).toList());
			lit.forEach(PrimedTnt::discard);
			helper.assertBlockPresent(Blocks.AIR, middle);
			helper.assertBlockPresent(Blocks.AIR, middle.above());
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "Something was dropped");
			helper.succeed();
		});
	}

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 60)
	public void itObeysTheRuleForTnt(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		BlockPos place = new BlockPos(3, 1, 3);
		pour(helper, place);
		helper.setBlock(place.east(), Blocks.TNT);
		ignite(helper, place);
		// Other tests need the rule, so it only changes within this moment.
		level.getGameRules().set(GameRules.TNT_EXPLODES, false, level.getServer());

		try {
			helper.getBlockState(place).tick(level, helper.absolutePos(place), level.getRandom());
		} finally {
			level.getGameRules().set(GameRules.TNT_EXPLODES, true, level.getServer());
		}

		helper.assertBlockPresent(Blocks.TNT, place.east());
		helper.assertTrue(burning(helper, place) == 2, "It should go on burning");
		helper.getBlockState(place).tick(level, helper.absolutePos(place), level.getRandom());
		helper.assertBlockPresent(Blocks.AIR, place.east());
		all(helper, PrimedTnt.class).forEach(PrimedTnt::discard);
		room(helper);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void whatLightsIt(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		BlockPos place = new BlockPos(3, 1, 3);
		// In survival, so that it wears out what it holds.
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(1.5, 1.0, 1.5));
		ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
		ItemStack unbreakable = new ItemStack(Items.FLINT_AND_STEEL);
		unbreakable.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
		ItemStack charge = new ItemStack(Items.FIRE_CHARGE, 2);

		for (ItemStack lighter : List.of(flint, unbreakable, charge)) {
			room(helper);
			pour(helper, place);
			player.setItemInHand(InteractionHand.MAIN_HAND, lighter);
			click(helper, player, place);
			helper.assertTrue(burning(helper, place) == 1, lighter + " did not light it");
		}

		helper.assertTrue(flint.getDamageValue() == 1 && unbreakable.getCount() == 1 && charge.getCount() == 1, "Left are " + flint + ", " + unbreakable + " and " + charge);
		player.discard();

		// Into the fire itself.
		room(helper);
		helper.setBlock(place.below(), Blocks.NETHERRACK);
		helper.setBlock(place, Blocks.FIRE);
		pour(helper, place);
		helper.assertTrue(burning(helper, place) == 1, "Powder poured into fire should burn");
		// A burning mob, but not if mobs may not change anything.
		room(helper);
		pour(helper, place);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(5.5, 1.0, 5.5));
		husk.igniteForSeconds(10.0F);
		level.getGameRules().set(GameRules.MOB_GRIEFING, false, level.getServer());

		try {
			helper.getBlockState(place).entityInside(level, helper.absolutePos(place), husk, InsideBlockEffectApplier.NOOP, true);
			helper.assertTrue(burning(helper, place) == 0, "A mob lit it against the rule");
		} finally {
			level.getGameRules().set(GameRules.MOB_GRIEFING, true, level.getServer());
		}

		helper.getBlockState(place).entityInside(level, helper.absolutePos(place), husk, InsideBlockEffectApplier.NOOP, true);
		husk.discard();
		helper.assertTrue(burning(helper, place) == 1, "A burning mob did not light it");

		for (Block fire : List.of(Blocks.FIRE, Dynamite.FADING_SOUL_FIRE, Blocks.LAVA)) {
			room(helper);
			pour(helper, place);
			helper.setBlock(place.east(), fire);
			helper.assertTrue(burning(helper, place) == 1, fire + " beside it did not light it");
			room(helper);
			helper.setBlock(place.east(), fire);
			pour(helper, place);
			helper.assertTrue(burning(helper, place) == 1, "Powder poured beside " + fire + " should burn");
		}

		for (Block light : List.of(Blocks.TORCH, Blocks.REDSTONE_BLOCK, Blocks.GLOWSTONE, Blocks.STONE)) {
			room(helper);
			pour(helper, place);
			helper.setBlock(place.east(), light);
			helper.assertTrue(burning(helper, place) == 0, light + " should not light it");
		}

		room(helper);
		pour(helper, place, new BlockPos(5, 1, 5));
		Arrow arrow = new Arrow(EntityTypes.ARROW, level);
		arrow.snapTo(helper.absoluteVec(new Vec3(3.5, 3.0, 3.5)));
		arrow.setDeltaMovement(0.0, -1.0, 0.0);
		arrow.igniteForSeconds(10.0F);
		level.addFreshEntity(arrow);
		Arrow cold = new Arrow(EntityTypes.ARROW, level);
		cold.snapTo(helper.absoluteVec(new Vec3(5.5, 3.0, 5.5)));
		cold.setDeltaMovement(0.0, -1.0, 0.0);
		level.addFreshEntity(cold);
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(burning(helper, place) != 0, "A burning arrow did not light it");
			helper.assertTrue(burning(helper, new BlockPos(5, 1, 5)) == 0, "A normal arrow lit it");
			arrow.discard();
			cold.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void dispensersLightIt(GameTestHelper helper) {
		room(helper);
		BlockPos place = new BlockPos(1, 1, 3);
		helper.setBlock(place, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
		helper.getBlockEntity(place, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
		pour(helper, place.east());
		helper.setBlock(place.above(), Blocks.REDSTONE_BLOCK);
		// Without powder it does what it always did.
		BlockPos other = new BlockPos(1, 1, 5);
		helper.setBlock(other, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
		helper.getBlockEntity(other, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
		helper.setBlock(other.above(), Blocks.REDSTONE_BLOCK);
		helper.runAfterDelay(7, () -> {
			helper.assertTrue(burning(helper, place.east()) > 0, "The dispenser did not light it");
			helper.assertTrue(helper.getBlockEntity(place, DispenserBlockEntity.class).getItem(0).getDamageValue() == 1, "It should wear out the flint and steel");
			helper.assertBlockPresent(Blocks.FIRE, other.east());
			room(helper);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void itIsPickedUpAgain(GameTestHelper helper) {
		room(helper);
		BlockPos place = new BlockPos(3, 1, 3);
		pour(helper, place);
		helper.getLevel().destroyBlock(helper.absolutePos(place), true);
		assertDrop(helper, "Breaking it");
		helper.setBlock(place.below(), Blocks.GRAVEL);
		pour(helper, place);
		helper.setBlock(place.below(), Blocks.AIR);
		assertDrop(helper, "Taking away the ground");
		room(helper);
		pour(helper, place);
		ignite(helper, place);
		helper.getLevel().destroyBlock(helper.absolutePos(place), true);
		helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "Burning powder should be gone");
		pour(helper, place);
		helper.setBlock(place.east(2), Blocks.WATER);
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(burning(helper, place) == -1, "The water did not wash it away");
			assertDrop(helper, "Water");
			room(helper);
			helper.succeed();
		});
	}

	private static void assertDrop(GameTestHelper helper, String how) {
		List<ItemEntity> items = all(helper, ItemEntity.class);
		helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(Items.GUNPOWDER) && items.getFirst().getItem().getCount() == 1, how + " dropped " + items);
		items.forEach(ItemEntity::discard);
	}
}
