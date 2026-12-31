package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.obsidian.Obsidian;
import qualityoflife.obsidian.ObsidianShuriken;
import qualityoflife.obsidian.ObsidianShurikenItem;

/** What a shuriken does to glass and vines. */
public class ShurikenCutsTest {
	private static final Vec3 AHEAD = new Vec3(0.0, 0.0, 1.0);
	/** On its south side is what it hangs on. */
	private static final BlockState VINE = Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, true);

	/** Closed, so that none hits something in another test. */
	private static void room(GameTestHelper helper) {
		all(helper, ItemEntity.class).forEach(Entity::discard);
		all(helper, ObsidianShuriken.class).forEach(Entity::discard);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.BEDROCK : Blocks.AIR);
		});
	}

	private static void fill(GameTestHelper helper, int x, int y, int z, int toX, int toY, int toZ, Block block) {
		BlockPos.betweenClosed(x, y, z, toX, toY, toZ).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(1, 1, 1, 6, 6, 6).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(4.5));
	}

	private static int dropped(GameTestHelper helper, Item item) {
		return all(helper, ItemEntity.class).stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}

	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.snapTo(helper.absoluteVec(pos));
		mob.setPersistenceRequired();
		mob.setNoAi(true);
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private static ObsidianShuriken launch(GameTestHelper helper, @Nullable Entity owner, Vec3 from) {
		ObsidianShuriken shuriken = new ObsidianShuriken(Obsidian.THROWN_SHURIKEN, helper.getLevel());

		if (owner != null) {
			shuriken.setOwner(owner);
		}

		shuriken.snapTo(helper.absoluteVec(from));
		shuriken.shoot(AHEAD.x, AHEAD.y, AHEAD.z, ObsidianShurikenItem.SPEED, 0.0F);
		helper.getLevel().addFreshEntity(shuriken);
		return shuriken;
	}

	/** Lets it fly until it sticks or breaks, all in one tick of the world. */
	private static ObsidianShuriken land(GameTestHelper helper, ObsidianShuriken shuriken) {
		for (int i = 0; i < 80 && !shuriken.isRemoved() && !shuriken.isStuck(); i++) {
			shuriken.tick();
		}

		helper.assertTrue(shuriken.isRemoved() || shuriken.isStuck(), "It still flies, at " + helper.relativeVec(shuriken.position()));
		return shuriken;
	}

	@GameTest
	public void allGlassAndAllHangingVines(GameTestHelper helper) {
		int glass = 0;
		int vines = 0;

		for (Block block : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);

			if (!id.getNamespace().equals("minecraft")) {
				continue;
			}

			BlockState state = block.defaultBlockState();
			boolean isGlass = id.getPath().contains("glass");
			boolean isVine = id.getPath().contains("vine") && !id.getPath().contains("twisting");
			helper.assertTrue(state.is(ObsidianShuriken.BREAKS) == isGlass, id + " is " + (isGlass ? "missing" : "no glass"));
			helper.assertTrue(state.is(ObsidianShuriken.CUTS) == isVine, id + " is " + (isVine ? "missing" : "no vine"));
			glass += isGlass ? 1 : 0;
			vines += isVine ? 1 : 0;
		}

		helper.assertTrue(glass >= 35 && vines == 5, "There are " + glass + " kinds of glass and " + vines + " of vines");
		helper.succeed();
	}

	/** Through a window, and it still hurts as much as ever. */
	@GameTest
	public void itFliesThroughAWindow(GameTestHelper helper) {
		for (Block glass : List.of(Blocks.GLASS, Blocks.GLASS_PANE, Blocks.TINTED_GLASS)) {
			room(helper);
			fill(helper, 1, 1, 3, 6, 6, 3, glass);
			Mob cow = dummy(helper, EntityTypes.COW, new Vec3(3.5, 1.0, 5.5));
			land(helper, launch(helper, null, new Vec3(3.5, 2.3, 1.4)));
			helper.assertTrue(helper.getBlockState(new BlockPos(3, 2, 3)).isAir(), "It did not break the " + glass);
			helper.assertTrue(count(helper, glass) == 35, "Of the 36 " + glass + " " + count(helper, glass) + " are left");
			helper.assertTrue(lost(cow) == ObsidianShuriken.DAMAGE, "Behind the " + glass + " it did " + lost(cow) + " damage");
			// As if someone had broken it by hand.
			int items = all(helper, ItemEntity.class).size();
			helper.assertTrue(items == dropped(helper, Items.TINTED_GLASS) && items == (glass == Blocks.TINTED_GLASS ? 1 : 0), "It left " + all(helper, ItemEntity.class));
			cow.discard();
		}

		room(helper);
		helper.succeed();
	}

	/** Each block of glass slows it down. */
	@GameTest
	public void thickGlassStopsIt(GameTestHelper helper) {
		room(helper);
		fill(helper, 1, 1, 2, 6, 6, 6, Blocks.GLASS);
		land(helper, launch(helper, null, new Vec3(3.5, 3.5, 1.3)));
		int broken = 180 - count(helper, Blocks.GLASS);
		helper.assertTrue(broken == 4, "It broke " + broken + " blocks");
		room(helper);
		helper.succeed();
	}

	/** After hitting somebody it only drops to the ground. */
	@GameTest
	public void whatDropsBreaksNothing(GameTestHelper helper) {
		room(helper);
		fill(helper, 1, 1, 1, 6, 1, 6, Blocks.GLASS);
		int stayed = 0;

		for (int i = 0; i < 40 && stayed < 3; i++) {
			Mob golem = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 5.0));
			ObsidianShuriken shuriken = launch(helper, null, new Vec3(3.5, 3.5, 1.5));

			for (int tick = 0; tick < 10 && lost(golem) == 0.0F; tick++) {
				shuriken.tick();
			}

			helper.assertTrue(lost(golem) == ObsidianShuriken.DAMAGE, "It missed");
			// As after a deep fall, fast enough for glass.
			shuriken.setDeltaMovement(0.0, -1.0, 0.0);
			land(helper, shuriken);
			stayed += shuriken.isRemoved() ? 0 : 1;
			shuriken.discard();
			golem.discard();
		}

		helper.assertTrue(stayed == 3 && count(helper, Blocks.GLASS) == 36, "Of the floor " + count(helper, Blocks.GLASS) + " blocks are left, and " + stayed + " stayed whole");
		room(helper);
		helper.succeed();
	}

	private static void assertBreaks(GameTestHelper helper, @Nullable Entity owner, boolean may, String who) {
		room(helper);
		fill(helper, 1, 1, 4, 6, 6, 4, Blocks.GLASS);
		BlockPos.betweenClosed(1, 1, 3, 6, 6, 3).forEach(pos -> helper.setBlock(pos.immutable(), VINE));
		land(helper, launch(helper, owner, new Vec3(3.5, 3.5, 1.4)));
		int glass = count(helper, Blocks.GLASS);
		int vines = count(helper, Blocks.VINE);
		helper.assertTrue(may ? glass == 35 && vines < 36 : glass == 36 && vines == 36, who + " left " + glass + " glass and " + vines + " vines");
	}

	private static void without(GameTestHelper helper, GameRule<Boolean> rule, Runnable test) {
		ServerLevel level = helper.getLevel();
		// Within one tick, or other tests would notice it.
		level.getGameRules().set(rule, false, level.getServer());

		try {
			test.run();
		} finally {
			level.getGameRules().set(rule, true, level.getServer());
		}
	}

	@GameTest
	public void onlyWhoMay(GameTestHelper helper) {
		room(helper);
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(1.5, 1.0, 1.5));
		Mob golem = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(5.5, 1.0, 1.5));
		assertBreaks(helper, player, true, "A player");
		assertBreaks(helper, golem, true, "A golem");
		assertBreaks(helper, null, true, "Nobody");
		without(helper, GameRules.PROJECTILES_CAN_BREAK_BLOCKS, () -> assertBreaks(helper, player, false, "A player when projectiles may not break blocks"));
		without(helper, GameRules.MOB_GRIEFING, () -> {
			assertBreaks(helper, golem, false, "A golem without griefing");
			assertBreaks(helper, player, true, "A player without griefing");
		});
		player.setGameMode(GameType.ADVENTURE);
		assertBreaks(helper, player, false, "A player on an adventure");
		player.setGameMode(GameType.SURVIVAL);
		assertBreaks(helper, player, true, "A player after the adventure");
		golem.discard();
		assertBreaks(helper, golem, false, "Somebody who is gone");
		player.discard();
		room(helper);
		helper.succeed();
	}

	/** The vine that it hits falls off a tree, and all that is below it. */
	@GameTest
	public void itCutsVinesOffTrees(GameTestHelper helper) {
		room(helper);
		fill(helper, 3, 1, 4, 3, 6, 4, Blocks.JUNGLE_LOG);

		for (int y = 6; y >= 1; y--) {
			helper.setBlock(new BlockPos(3, y, 3), VINE);
			helper.setBlock(new BlockPos(2, y, 3), Blocks.VINE.defaultBlockState().setValue(VineBlock.EAST, true));
		}

		// These have no log behind them.
		int others = count(helper, Blocks.VINE) - 6;
		ObsidianShuriken shuriken = land(helper, launch(helper, null, new Vec3(3.5, 4.6, 1.2)));

		for (int y = 1; y <= 6; y++) {
			helper.assertTrue(helper.getBlockState(new BlockPos(3, y, 3)).is(Blocks.VINE) == y > 4, "Wrong at height " + y);
		}

		helper.assertTrue(count(helper, Blocks.VINE) == 2 + others && count(helper, Blocks.JUNGLE_LOG) == 6, "It cut more than that");
		helper.assertTrue(dropped(helper, Items.VINE) == 4, dropped(helper, Items.VINE) + " vines dropped");
		helper.assertTrue(shuriken.isRemoved() || helper.relativeVec(shuriken.position()).z > 3.8, "The vines stopped it");
		room(helper);
		helper.succeed();
	}

	/** It flies on through what hangs in the air. */
	@GameTest
	public void itCutsHangingVines(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(3, 6, 4), Blocks.JUNGLE_LEAVES);

		for (int y = 6; y >= 1; y--) {
			helper.setBlock(new BlockPos(3, y, 3), VINE);
		}

		helper.assertTrue(count(helper, Blocks.VINE) == 6, "They do not hang");
		ObsidianShuriken shuriken = land(helper, launch(helper, null, new Vec3(3.5, 3.6, 1.2)));
		helper.assertTrue(count(helper, Blocks.VINE) == 3 && helper.getBlockState(new BlockPos(3, 4, 3)).is(Blocks.VINE), count(helper, Blocks.VINE) + " vines are left");
		helper.assertTrue(dropped(helper, Items.VINE) == 3, dropped(helper, Items.VINE) + " vines dropped");
		helper.assertTrue(shuriken.isRemoved() || helper.relativeVec(shuriken.position()).z > 6.5, "The vines stopped it");
		room(helper);
		helper.setBlock(new BlockPos(3, 6, 3), Blocks.NETHER_WART_BLOCK);

		for (int y = 5; y >= 1; y--) {
			helper.setBlock(new BlockPos(3, y, 3), y == 1 ? Blocks.WEEPING_VINES : Blocks.WEEPING_VINES_PLANT);
		}

		land(helper, launch(helper, null, new Vec3(3.5, 4.6, 1.2)));
		helper.assertTrue(helper.getBlockState(new BlockPos(3, 5, 3)).is(ObsidianShuriken.CUTS), "The upper one is gone");
		helper.assertTrue(count(helper, Blocks.WEEPING_VINES) + count(helper, Blocks.WEEPING_VINES_PLANT) == 1, "Some are still there");
		helper.assertTrue(dropped(helper, Items.WEEPING_VINES) == 4, dropped(helper, Items.WEEPING_VINES) + " weeping vines dropped");
		room(helper);
		helper.succeed();
	}

	/** Without the glass behind it a vine would only disappear. */
	@GameTest
	public void vinesOnGlassDropToo(GameTestHelper helper) {
		// From different places, so that it gets to both of them in one tick or not.
		for (double z : new double[] {1.2, 1.6, 2.0, 2.4, 2.8}) {
			room(helper);
			fill(helper, 3, 1, 4, 3, 4, 4, Blocks.GLASS);
			BlockPos.betweenClosed(3, 1, 3, 3, 4, 3).forEach(pos -> helper.setBlock(pos.immutable(), VINE));
			land(helper, launch(helper, null, new Vec3(3.5, 4.6, z)));
			helper.assertTrue(count(helper, Blocks.GLASS) == 3 && count(helper, Blocks.VINE) == 0 && dropped(helper, Items.VINE) == 4,
					"From " + z + " it left " + count(helper, Blocks.GLASS) + " glass and " + count(helper, Blocks.VINE) + " vines, and " + dropped(helper, Items.VINE) + " dropped");
		}

		room(helper);
		helper.succeed();
	}

	/** They are flat, and what flies past in front of them does nothing. */
	@GameTest
	public void itHasToTouchThem(GameTestHelper helper) {
		for (double x : new double[] {3.8, 3.2}) {
			room(helper);
			fill(helper, 4, 1, 3, 4, 6, 3, Blocks.JUNGLE_LOG);
			BlockPos.betweenClosed(3, 1, 3, 3, 6, 3).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.VINE.defaultBlockState().setValue(VineBlock.EAST, true)));
			land(helper, launch(helper, null, new Vec3(x, 4.6, 1.2)));
			helper.assertTrue(count(helper, Blocks.VINE) == (x > 3.5 ? 2 : 6), "At " + x + " it left " + count(helper, Blocks.VINE) + " vines");
		}

		room(helper);
		helper.succeed();
	}

	/** Whoever stands right in front of a tree stands in its vines, but only climbers hold on to them. */
	@GameTest
	public void itCutsTheOnesRightInFront(GameTestHelper helper) {
		room(helper);
		fill(helper, 3, 1, 5, 3, 6, 5, Blocks.JUNGLE_LOG);
		BlockPos.betweenClosed(3, 1, 4, 3, 6, 4).forEach(pos -> helper.setBlock(pos.immutable(), VINE));
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(3.5, 1.0, 4.3));
		player.setOnGround(true);
		throwFrom(helper, player, AHEAD);
		helper.assertTrue(count(helper, Blocks.VINE) == 4, count(helper, Blocks.VINE) + " vines are left");
		player.discard();
		room(helper);
		helper.succeed();
	}

	private static void throwFrom(GameTestHelper helper, ServerPlayer player, Vec3 way) {
		ObsidianShuriken shuriken = new ObsidianShuriken(helper.getLevel(), player, new ItemStack(Obsidian.SHURIKEN), null);
		shuriken.shoot(way.x, way.y, way.z, ObsidianShurikenItem.SPEED, 0.0F);
		helper.getLevel().addFreshEntity(shuriken);
		land(helper, shuriken);
	}

	/** Not the ones that its thrower holds on to. */
	@GameTest
	public void climbersDoNotFall(GameTestHelper helper) {
		room(helper);
		fill(helper, 3, 1, 2, 3, 6, 2, Blocks.JUNGLE_LOG);

		for (int y = 6; y >= 1; y--) {
			helper.setBlock(new BlockPos(3, y, 3), Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true));
		}

		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(3.5, 2.0, 3.3));
		player.setOnGround(false);

		// Level, up, and at the tree right above.
		for (Vec3 way : List.of(AHEAD, new Vec3(0.0, 1.0, 0.3), new Vec3(0.0, 1.0, -0.2))) {
			throwFrom(helper, player, way);
			helper.assertTrue(count(helper, Blocks.VINE) == 6, "After throwing one to " + way + " " + count(helper, Blocks.VINE) + " vines are left");
		}

		// Those are below, and do not hold anybody.
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 4.2, 3.3)));
		player.setOnGround(false);
		throwFrom(helper, player, new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(count(helper, Blocks.VINE) < 6 && helper.getBlockState(new BlockPos(3, 4, 3)).is(Blocks.VINE), "Below the climber it left " + count(helper, Blocks.VINE) + " vines");
		player.discard();
		room(helper);
		helper.succeed();
	}
}
