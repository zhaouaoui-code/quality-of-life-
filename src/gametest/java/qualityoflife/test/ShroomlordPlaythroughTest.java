package qualityoflife.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;
import qualityoflife.shroom.ShroomlordSpore;
import qualityoflife.shroom.Shrooms;

/** Fights the shroomlord. */
public class ShroomlordPlaythroughTest extends Playthrough {
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);
	private static final List<MushroomType> CAPS = List.of(MushroomType.BROWN, MushroomType.RED, MushroomType.WARPED, MushroomType.CRIMSON);

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("shroomlord")) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			context.waitTicks(5);
			// Nobody else on the pictures at night.
			server(level -> level.getGameRules().set(GameRules.SPAWN_MOBS, false, level.getServer()));
			step("shroomlord egg", this::photographEgg);
			step("shroomlord from all sides", this::photographSides);
			step("shroomlord caps", this::photographCaps);
			step("angry shroomlord", this::photographAnger);
			step("shroomlord awakens", this::filmAwakening);
			step("shroomlord walks", this::filmWalking);

			for (MushroomType kind : CAPS) {
				step("shroomlord shoots " + kind.id(), () -> filmSpores(kind));
				step("shroomlord shoots you with " + kind.id(), () -> filmSporesThroughYourEyes(kind));
			}

			step("shroomlord smashes", this::filmSmash);
			step("shroomlord smashes you", this::filmSmashThroughYourEyes);
			step("shroomlord fights", this::filmFight);
			step("shroomlord digs", this::filmDigging);
			step("shroomlord tears down a hut", this::filmTearingDown);
			step("shroomlord dies", this::filmDeath);
			step("shroomlord boss bar", this::photographBossBar);
			step("leaving the shroomlord", this::prepareToLeave);
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back to the shroomlord", this::comeBack);
		}

		finish();
	}

	/** Mycelium in the sky. */
	private void arena() {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(10);
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR - 1) + " -15 15 " + (FLOOR - 1) + " 15 mycelium");
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 2) + " 15 dirt");
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().clearFire();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(17);
		});
		context.waitTicks(10);
	}

	private void clearEntities() {
		server(level -> level.getEntitiesOfClass(Entity.class, ARENA.inflate(20.0), entity -> entity != player()).forEach(Entity::discard));
	}

	private <T extends Entity> List<T> all(ServerLevel level, Class<T> type) {
		return level.getEntitiesOfClass(type, ARENA);
	}

	private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double z, float yaw) {
		T mob = spawn(level, type, new Vec3(x, FLOOR, z), yaw);
		mob.setPersistenceRequired();
		return mob;
	}

	/** One who only does what he is told. */
	private Shroomlord statue(ServerLevel level, MushroomType cap, double x, double z, float yaw) {
		Shroomlord lord = put(level, Shrooms.SHROOMLORD, x, z, yaw);
		lord.setNoAi(true);
		lord.setCap(cap);
		return lord;
	}

	private Mob dummy(ServerLevel level, EntityType<? extends Mob> type, double x, double z, float yaw) {
		Mob mob = put(level, type, x, z, yaw);
		mob.setNoAi(true);
		return mob;
	}

	/** Someone who takes a lot. */
	private Mob golem(ServerLevel level, double x, double z, float yaw) {
		Mob golem = dummy(level, EntityTypes.IRON_GOLEM, x, z, yaw);
		golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		golem.setHealth(1000.0F);
		return golem;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private void stand(double x, double z, float pitch) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR, z);
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
		});
		context.waitTicks(5);
		context.getInput().lookAt(0.0F, pitch);
		context.waitTicks(8);
	}

	private void filmWithoutHud(String name, int ticks, int picturesPerTick) {
		context.getInput().pressKey(InputConstants.KEY_F1);

		try {
			film(name, ticks, picturesPerTick);
		} finally {
			context.getInput().pressKey(InputConstants.KEY_F1);
		}
	}

	// What he looks like

	private void photographEgg() {
		arena();
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			int i = 11;

			for (Item item : List.of(Items.IRON_GOLEM_SPAWN_EGG, Shrooms.SHROOMLORD_SPAWN_EGG, Items.WITHER_SPAWN_EGG)) {
				container.setItem(i++, new ItemStack(item));
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Bosses")));
		});
		context.waitTicks(10);
		photographWithHud("shroom-lord-egg");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private void photographSides() {
		arena();
		server(level -> {
			float[] yaws = {180.0F, 230.0F, 270.0F, 0.0F};

			for (int i = 0; i < 4; i++) {
				statue(level, MushroomType.RED, -6.25 + 4.5 * i, 4.0, yaws[i]);
			}
		});
		fly(0.5, FLOOR + 0.8, -4.5, 2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-from-all-sides");
		// Next to a player's height, to see how big he is.
		clearEntities();
		server(level -> {
			statue(level, MushroomType.RED, 0.5, 4.0, 180.0F);
			dummy(level, EntityTypes.VILLAGER, 3.1, 4.0, 180.0F);
			dummy(level, EntityTypes.IRON_GOLEM, -2.6, 4.0, 180.0F);
		});
		fly(0.5, FLOOR + 0.4, -1.4, -2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-next-to-others");
		clearEntities();
		server(level -> statue(level, MushroomType.RED, 0.5, 4.0, 200.0F));
		fly(0.5, FLOOR + 1.1, 0.9, -4.0F);
		context.waitTicks(20);
		photograph("shroom-lord-face");
		filmWithoutHud("shroom-lord-standing", 40, 1);
	}

	private void photographCaps() {
		arena();
		server(level -> {
			for (int i = 0; i < 4; i++) {
				statue(level, CAPS.get(i), -6.25 + 4.5 * i, 4.0, 180.0F);
			}
		});
		fly(0.5, FLOOR + 0.8, -4.5, 2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-caps");
		command("time set midnight");
		context.waitTicks(20);
		photograph("shroom-lord-caps-at-night");
		fly(0.5, FLOOR + 9.0, -4.0, 45.0F);
		command("time set noon");
		context.waitTicks(20);
		photograph("shroom-lord-caps-from-above");
	}

	/** On the left as usual, on the right below half of his health. */
	private void photographAnger() {
		arena();
		command("time set midnight");
		List<Shroomlord> lords = onServer(level -> List.of(statue(level, MushroomType.RED, 3.0, 4.0, 180.0F), statue(level, MushroomType.RED, -2.0, 4.0, 180.0F)));
		server(level -> lords.getLast().setHealth(60.0F));
		fly(0.5, FLOOR + 0.8, -2.5, 0.0F);
		context.waitTicks(40);
		filmWithoutHud("shroom-lord-angry", 30, 1);
		photograph("shroom-lord-angry");
	}

	// What he does

	/** The blocks are taken away by the heart, which is tested elsewhere. */
	private void filmAwakening() {
		arena();
		command("setblock 0 " + FLOOR + " 5 mushroom_stem");
		command("setblock 0 " + (FLOOR + 1) + " 5 quality_of_life:spore_heart");
		command("setblock -1 " + (FLOOR + 1) + " 5 mushroom_stem");
		command("setblock 1 " + (FLOOR + 1) + " 5 mushroom_stem");
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		photograph("shroom-lord-before-awakening");
		server(level -> {
			BlockPos stem = new BlockPos(0, FLOOR, 5);

			for (BlockPos pos : List.of(stem.above(), stem.above().west(), stem.above().east(), stem)) {
				level.destroyBlock(pos, false);
			}

			check(Shroomlord.awaken(level, stem, 180.0F, MushroomType.RED, player()), "He did not come");
			all(level, Shroomlord.class).getFirst().setNoAi(true);
		});
		film("shroom-lord-awakening", 66, 1);
		Shroomlord lord = onServer(level -> all(level, Shroomlord.class).getFirst());
		check(onServer(level -> lord.getAct() == Act.NONE && lord.getBossBar().getProgress() == 1.0F && lord.getBossBar().getPlayers().contains(player())), "He is not awake, or without a bar");
		photographWithHud("shroom-lord-awake");
	}

	private void filmWalking() {
		arena();
		Shroomlord lord = onServer(level -> {
			Shroomlord walker = put(level, Shrooms.SHROOMLORD, -5.0, 3.5, -90.0F);
			walker.setCap(MushroomType.BROWN);
			return walker;
		});
		fly(-0.5, FLOOR + 0.9, -3.5, 0.0F);
		double before = onServer(level -> lord.getX());
		context.getInput().pressKey(InputConstants.KEY_F1);
		film("shroom-lord-walking", 60, 1, level -> {
			lord.getNavigation().moveTo(8.0, FLOOR, 3.5, 1.0);
			return false;
		});
		context.getInput().pressKey(InputConstants.KEY_F1);
		double way = onServer(level -> lord.getX()) - before;
		System.out.println("PLAYTHROUGH measured: the shroomlord walked " + way + " blocks in 60 ticks");
		check(way > 3.0, "He only walked " + way + " blocks");
	}

	private static boolean isDark(MushroomType kind) {
		return kind == MushroomType.WARPED || kind == MushroomType.CRIMSON;
	}

	/** Two by day, and the others at night. */
	private void filmSpores(MushroomType kind) {
		arena();
		command("time set " + (isDark(kind) ? "midnight" : "noon"));
		Mob victim = onServer(level -> dummy(level, EntityTypes.VILLAGER, 4.0, 3.5, 90.0F));
		Vec3 before = onServer(level -> victim.position());
		Shroomlord lord = onServer(level -> statue(level, kind, -5.5, 3.5, -90.0F));
		fly(-0.5, FLOOR + 1.4, -5.5, 3.0F);
		context.waitTicks(15);
		server(level -> {
			lord.setTarget(victim);
			lord.charge(kind);
		});
		filmWithoutHud("shroom-lord-shoots-" + kind.id(), 45, 1);
		Vec3 after = onServer(level -> victim.position());
		System.out.println("PLAYTHROUGH measured: " + kind + " did " + onServer(level -> lost(victim)) + " damage and moved the villager from " + before + " to " + after);
		check(onServer(level -> lost(victim)) >= ShroomlordSpore.DAMAGE, "The spores missed");

		switch (kind) {
			case BROWN -> check(onServer(level -> victim.hasEffect(MobEffects.POISON)), "No poison");
			case CRIMSON -> check(onServer(level -> victim.getRemainingFireTicks() > 0), "He does not burn");
			case WARPED -> check(after.distanceTo(before) > 1.0, "He is still there");
			case RED -> {
				int stems = countStems();
				check(stems >= 8, "Only " + stems + " stems grew");
				check(onServer(level -> lord.hasLineOfSight(victim)), "The stems hide the villager from him");
				fly(4.0, FLOOR + 3.6, -2.6, 30.0F);
				photograph("shroom-lord-stems");
				waitUntil(level -> count(level, Blocks.MUSHROOM_STEM) < stems, 200, "The stems don't wither");
				filmWithoutHud("shroom-lord-stems-wither", 50, 1);
				waitUntil(level -> count(level, Blocks.MUSHROOM_STEM) == 0, 60, "Some stems are left");
				photograph("shroom-lord-stems-withered");
			}
		}
	}

	private int countStems() {
		return onServer(level -> count(level, Blocks.MUSHROOM_STEM));
	}

	/** The other way around: what was seen by day from the side is seen at night here. */
	private void filmSporesThroughYourEyes(MushroomType kind) {
		arena();
		command("time set " + (isDark(kind) ? "noon" : "midnight"));
		Shroomlord lord = onServer(level -> statue(level, kind, 0.5, 10.0, 180.0F));
		stand(0.5, 0.5, -6.0F);
		Vec3 before = onServer(level -> player().position());
		server(level -> {
			lord.setTarget(player());
			lord.charge(kind);
		});
		film("shroom-lord-through-your-eyes-" + kind.id(), 45, 1);
		Vec3 after = onServer(level -> player().position());
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: " + kind + " did " + lost + " damage to the player and moved him from " + before + " to " + after);
		check(lost >= 2.0F, "The spores missed");

		if (kind == MushroomType.WARPED) {
			double distance = onServer(level -> player().distanceTo(lord));
			check(after.distanceTo(before) > 1.0 && distance > 7.0 && distance < 15.5, "The player is " + distance + " blocks away");
			// The game of the player must know it as well.
			double apart = context.computeOnClient(client -> client.player.position()).distanceTo(after);
			check(apart < 0.5, "For the player he is " + apart + " blocks from there");
			photographWithHud("shroom-lord-warped-away");
		} else if (kind == MushroomType.RED) {
			check(countStems() >= 8, "Only " + countStems() + " stems grew");
			photographWithHud("shroom-lord-locked-in");
		}
	}

	private void filmSmash() {
		arena();
		Mob victim = onServer(level -> dummy(level, EntityTypes.IRON_GOLEM, 1.7, 3.5, 90.0F));
		Shroomlord lord = onServer(level -> statue(level, MushroomType.CRIMSON, -1.0, 3.5, -90.0F));
		fly(0.3, FLOOR + 0.6, -2.0, 0.0F);
		context.waitTicks(10);
		server(level -> {
			lord.setTarget(victim);
			lord.start(Act.SMASHING);
		});
		filmWithoutHud("shroom-lord-smashes", 24, 2);
		check(onServer(level -> lost(victim)) == 12.0F, "He did " + onServer(level -> lost(victim)) + " damage");
	}

	private void filmSmashThroughYourEyes() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, MushroomType.WARPED, 0.5, 3.0, 180.0F));
		stand(0.5, 0.5, -18.0F);
		server(level -> {
			lord.setTarget(player());
			lord.start(Act.SMASHING);
		});
		film("shroom-lord-smashes-you", 24, 2);
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: his fists did " + lost + " damage to the player, who is at " + onServer(level -> player().position()));
		check(lost > 10.0F, "He did " + lost + " damage");
	}

	/** All by himself. */
	private void filmFight() {
		arena();
		Mob victim = onServer(level -> golem(level, 4.0, 3.5, 90.0F));
		server(level -> {
			Shroomlord lord = put(level, Shrooms.SHROOMLORD, -4.0, 3.5, -90.0F);
			lord.setCap(MushroomType.RED);
			lord.setTarget(victim);
		});
		fly(0.0, FLOOR + 1.0, -5.0, 0.0F);
		filmWithoutHud("shroom-lord-fights", 60, 1);
		waitUntil(level -> lost(victim) >= 12.0F, 100, "He does not fight");
	}

	/** Behind a wall that is as long as the whole arena. The camera is above it. */
	private void filmDigging() {
		arena();
		command("fill 0 " + FLOOR + " -15 0 " + (FLOOR + 4) + " 15 stone_bricks");
		Mob victim = onServer(level -> golem(level, 5.5, 4.0, 90.0F));
		Shroomlord lord = onServer(level -> {
			Shroomlord digger = put(level, Shrooms.SHROOMLORD, -5.0, 4.0, -90.0F);
			digger.setCap(MushroomType.BROWN);
			digger.setTarget(victim);
			return digger;
		});
		fly(0.5, FLOOR + 7.5, -5.0, 38.0F);
		waitUntil(level -> lord.getAct() == Act.SINKING, 260, "He does not dig");
		filmWithoutHud("shroom-lord-digs", 50, 1);
		check(onServer(level -> lord.getX()) > 1.0, "He is still on the other side");
		waitUntil(level -> lost(victim) > 0.0F, 100, "He does not fight on");
	}

	/** Like the walls of his hut, and as long as the arena so that he can't walk around it. The wood at its end he must not touch. */
	private void filmTearingDown() {
		arena();
		command("fill 0 " + FLOOR + " -15 0 " + (FLOOR + 4) + " 9 mushroom_stem");
		command("fill -3 " + (FLOOR + 5) + " -15 0 " + (FLOOR + 5) + " 9 red_mushroom_block");
		command("fill 0 " + FLOOR + " 10 0 " + (FLOOR + 5) + " 15 oak_planks");
		Mob victim = onServer(level -> golem(level, 7.0, 4.0, 90.0F));
		server(level -> {
			Shroomlord lord = put(level, Shrooms.SHROOMLORD, -4.5, 4.0, -90.0F);
			lord.setCap(MushroomType.RED);
			lord.setTarget(victim);
		});
		int stems = onServer(ShroomlordPlaythroughTest::countWall);
		int planks = onServer(level -> count(level, Blocks.OAK_PLANKS));
		fly(5.5, FLOOR + 2.2, -7.0, 8.0F);
		context.getInput().lookAt(28.0F, 8.0F);
		filmWithoutHud("shroom-lord-tears-down", 60, 1);
		waitUntil(level -> countWall(level) < stems, 60, "The stems keep him in");
		check(onServer(level -> count(level, Blocks.OAK_PLANKS)) == planks, "He broke the planks");
		check(onServer(level -> all(level, ItemEntity.class).isEmpty()), "Something dropped");
	}

	/** Without those that his spores let grow around the golem. */
	private static int countWall(ServerLevel level) {
		return (int) BlockPos.betweenClosedStream(0, FLOOR, -15, 0, FLOOR + 4, 9).filter(pos -> level.getBlockState(pos).is(Blocks.MUSHROOM_STEM)).count();
	}

	private static int count(ServerLevel level, Block block) {
		return (int) BlockPos.betweenClosedStream(-15, FLOOR, -15, 15, FLOOR + 6, 15).filter(pos -> level.getBlockState(pos).is(block)).count();
	}

	private void filmDeath() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, MushroomType.RED, 0.5, 4.0, 200.0F));
		fly(0.5, FLOOR + 0.9, -1.6, 4.0F);
		context.waitTicks(15);
		server(level -> lord.hurtServer(level, level.damageSources().playerAttack(player()), 10000.0F));
		filmWithoutHud("shroom-lord-dies", 60, 1);
		check(onServer(level -> lord.isRemoved()), "He is still there");
		List<String> drops = onServer(level -> all(level, ItemEntity.class).stream()
				.map(drop -> drop.getItem().getCount() + " " + BuiltInRegistries.ITEM.getKey(drop.getItem().getItem())).toList());
		System.out.println("PLAYTHROUGH measured: the shroomlord dropped " + drops);
		fly(0.5, FLOOR + 0.6, 1.0, 25.0F);
		photograph("shroom-lord-drops");
		check(onServer(level -> all(level, ItemEntity.class).stream().filter(drop -> drop.getItem().is(Shrooms.SPORE_CHESTPLATE)).count()) == 1, "Among " + drops + " there is no chestplate");
	}

	// The bar

	private void photographBossBar() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, MushroomType.WARPED, 0.5, 5.0, 180.0F));
		server(level -> lord.setHealth(120.0F));
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		context.waitTicks(20);
		photographWithHud("shroom-lord-boss-bar");
		check(onServer(level -> lord.getBossBar().getPlayers().contains(player())), "The player does not see the bar");
		server(level -> lord.discard());
		context.waitTicks(10);
		check(onServer(level -> lord.getBossBar().getPlayers().isEmpty()), "The bar is still there");
		photographWithHud("shroom-lord-boss-bar-gone");
	}

	private void prepareToLeave() {
		arena();
		server(level -> statue(level, MushroomType.CRIMSON, 0.5, 5.0, 180.0F).setHealth(70.0F));
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		context.waitTicks(20);
	}

	private void comeBack() {
		waitUntil(level -> all(level, Shroomlord.class).stream().anyMatch(lord -> lord.getBossBar().getPlayers().contains(player())), 200, "There is no shroomlord with a bar for the player");
		Shroomlord lord = onServer(level -> all(level, Shroomlord.class).getFirst());
		check(onServer(level -> lord.getCap() == MushroomType.CRIMSON && lord.getHealth() == 70.0F && Math.abs(lord.getBossBar().getProgress() - 0.35F) < 0.001F),
				"He came back as " + onServer(level -> lord.getCap() + " with " + lord.getHealth()));
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		context.waitTicks(40);
		photographWithHud("shroom-lord-after-coming-back");
	}
}
