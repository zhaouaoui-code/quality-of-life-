package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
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
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.AngryMushling;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;
import qualityoflife.shroom.ShroomlordSpore;
import qualityoflife.shroom.Shrooms;

/** Fights the shroomlord. */
public class ShroomlordPlaythroughTest extends Playthrough {
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);
	private static final List<MushroomType> KINDS = List.of(MushroomType.BROWN, MushroomType.RED, MushroomType.WARPED, MushroomType.CRIMSON);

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
			step("shroomlord at night and from above", this::photographNight);
			step("angry shroomlord", this::photographAnger);
			step("shroomlord awakens", this::filmAwakening);
			step("shroomlord walks", this::filmWalking);

			for (MushroomType kind : KINDS) {
				step("shroomlord shoots " + kind.id(), () -> filmSpores(kind));
				step("shroomlord shoots you with " + kind.id(), () -> filmSporesThroughYourEyes(kind));
			}

			step("shroomlord blows you out of a boat", this::blowOutOfABoat);

			step("shroomlord smashes", this::filmSmash);
			step("shroomlord smashes you", this::filmSmashThroughYourEyes);
			step("shroomlord fights", this::filmFight);
			step("fighting the shroomlord in iron armor", this::fightInIronArmor);
			step("shroomlord digs", this::filmDigging);
			step("hiding from the shroomlord", this::hide);
			step("shroomlord tears down a hut", this::filmTearingDown);
			step("shroomlord calls mushlings", this::filmMushlings);
			step("green spores", this::filmGreenSpores);
			step("green spores through your eyes", this::filmGreenSporesThroughYourEyes);
			step("angry mushlings attack you", this::filmMushlingsThroughYourEyes);
			step("shroomlord calls mushlings by himself", this::waitForMushlings);
			step("angry mushling", this::photographAngryMushling);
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
	private Shroomlord statue(ServerLevel level, double x, double z, float yaw) {
		Shroomlord lord = put(level, Shrooms.SHROOMLORD, x, z, yaw);
		lord.setNoAi(true);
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
				statue(level, -6.25 + 4.5 * i, 4.0, yaws[i]);
			}
		});
		fly(0.5, FLOOR + 0.8, -4.5, 2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-from-all-sides");
		// Next to a player's height, to see how big he is.
		clearEntities();
		server(level -> {
			statue(level, 0.5, 4.0, 180.0F);
			dummy(level, EntityTypes.VILLAGER, 3.1, 4.0, 180.0F);
			dummy(level, EntityTypes.IRON_GOLEM, -2.6, 4.0, 180.0F);
		});
		fly(0.5, FLOOR + 0.4, -1.4, -2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-next-to-others");
		clearEntities();
		server(level -> statue(level, 0.5, 4.0, 200.0F));
		fly(0.5, FLOOR + 1.1, 0.9, -4.0F);
		context.waitTicks(20);
		photograph("shroom-lord-face");
		filmWithoutHud("shroom-lord-standing", 40, 1);
	}

	/** From the front and from behind, so that all four mushlings can be seen that he is made of. */
	private void photographNight() {
		arena();
		server(level -> {
			statue(level, -2.5, 4.0, 180.0F);
			statue(level, 3.5, 4.0, 0.0F);
		});
		command("time set midnight");
		fly(0.5, FLOOR + 0.8, -3.0, 2.0F);
		context.waitTicks(20);
		photograph("shroom-lord-at-night");
		fly(0.5, FLOOR + 9.0, -4.0, 45.0F);
		command("time set noon");
		context.waitTicks(20);
		photograph("shroom-lord-from-above");
	}

	/** On the left as usual, on the right below half of his health. */
	private void photographAnger() {
		arena();
		command("time set midnight");
		List<Shroomlord> lords = onServer(level -> List.of(statue(level, 3.0, 4.0, 180.0F), statue(level, -2.0, 4.0, 180.0F)));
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

			check(Shroomlord.awaken(level, stem, 180.0F, player()), "He did not come");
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

	/** Three by day, and one at night. */
	private void filmSpores(MushroomType kind) {
		arena();
		boolean wind = kind == MushroomType.WARPED;
		// Someone who flies far away is hard to see at night.
		command("time set " + (isDark(kind) && !wind ? "midnight" : "noon"));
		// Only someone who is not frozen can be pushed.
		Mob victim = onServer(level -> dummy(level, EntityTypes.VILLAGER, wind ? 1.0 : 4.0, 3.5, 90.0F));

		if (wind) {
			server(level -> {
				victim.setNoAi(false);
				victim.removeFreeWill();
			});
		}

		Vec3 before = onServer(level -> victim.position());
		Shroomlord lord = onServer(level -> statue(level, -5.5, 3.5, -90.0F));
		fly(wind ? 1.0 : -0.5, FLOOR + 1.4, wind ? -4.8 : -5.5, 3.0F);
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
			case WARPED -> check(after.x - before.x > 5.0 && after.x - before.x < 9.0 && Math.abs(after.z - before.z) < 1.5, "He was pushed " + after.subtract(before));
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

	/** By day what glows, and the others at night. */
	private void filmSporesThroughYourEyes(MushroomType kind) {
		arena();
		command("time set " + (isDark(kind) ? "noon" : "midnight"));
		Shroomlord lord = onServer(level -> statue(level, 0.5, 10.0, 180.0F));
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
			Vec3 way = after.subtract(before);
			check(way.z < -5.0 && way.z > -9.0 && Math.abs(way.x) < 1.5, "The player was pushed " + way);
			check(lost < 3.5F, "The push hurts: " + lost);
			// The game of the player must know it as well.
			double apart = context.computeOnClient(client -> client.player.position()).distanceTo(after);
			check(apart < 0.5, "For the player he is " + apart + " blocks from there");
			photographWithHud("shroom-lord-pushed-back");
		} else if (kind == MushroomType.RED) {
			check(countStems() >= 8, "Only " + countStems() + " stems grew");
			photographWithHud("shroom-lord-locked-in");
		}
	}

	private void blowOutOfABoat() {
		arena();
		command("time set noon");
		Shroomlord lord = onServer(level -> statue(level, 0.5, 10.0, 180.0F));
		stand(0.5, 0.5, -6.0F);
		Entity boat = onServer(level -> {
			Entity spawned = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
			spawned.setPos(0.5, FLOOR, 0.5);
			level.addFreshEntity(spawned);
			check(player().startRiding(spawned), "The player did not get into the boat");
			return spawned;
		});
		context.waitTicks(10);
		server(level -> {
			lord.setTarget(player());
			lord.charge(MushroomType.WARPED);
		});
		context.waitTicks(60);
		Vec3 way = onServer(level -> player().position().subtract(boat.position()));
		double apart = context.computeOnClient(client -> client.player.position()).distanceTo(onServer(level -> player().position()));
		System.out.println("PLAYTHROUGH measured: a warped spore threw the player out of a boat, and " + way + " away from it");
		check(onServer(level -> !player().isPassenger()) && context.computeOnClient(client -> !client.player.isPassenger()), "The player still sits in the boat");
		check(way.z < -3.0 && way.z > -9.0 && Math.abs(way.x) < 1.5, "The player was pushed " + way);
		check(apart < 0.5, "For the player he is " + apart + " blocks from there");
		server(level -> boat.discard());
	}

	private void filmSmash() {
		arena();
		Mob victim = onServer(level -> dummy(level, EntityTypes.IRON_GOLEM, 1.7, 3.5, 90.0F));
		Shroomlord lord = onServer(level -> statue(level, -1.0, 3.5, -90.0F));
		fly(0.3, FLOOR + 0.6, -2.0, 0.0F);
		context.waitTicks(10);
		server(level -> {
			lord.setTarget(victim);
			lord.start(Act.SMASHING);
		});
		filmWithoutHud("shroom-lord-smashes", 32, 2);
		check(Math.abs(onServer(level -> lost(victim)) - Shroomlord.DAMAGE) <= Shroomlord.DAMAGE_SPREAD, "He did " + onServer(level -> lost(victim)) + " damage");
	}

	private void filmSmashThroughYourEyes() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, 0.5, 3.0, 180.0F));
		stand(0.5, 0.5, -18.0F);
		server(level -> {
			lord.setTarget(player());
			lord.start(Act.SMASHING);
		});
		double[] top = {0.0};
		film("shroom-lord-smashes-you", 40, 2, level -> {
			top[0] = Math.max(top[0], player().getY() - FLOOR);
			return false;
		});
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: his fists threw the player " + top[0] + " blocks up");
		check(top[0] > 1.3 && top[0] < 3.5, "They threw the player " + top[0] + " blocks up");
		System.out.println("PLAYTHROUGH measured: his fists did " + lost + " damage to the player, who is at " + onServer(level -> player().position()));
		check(lost > 5.0F && lost <= Shroomlord.DAMAGE + Shroomlord.DAMAGE_SPREAD, "He did " + lost + " damage");
	}

	/** They reach a villager next to him. */
	private void filmGreenSpores() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, 0.5, 6.0, 180.0F));
		Mob victim = onServer(level -> dummy(level, EntityTypes.VILLAGER, 5.5, 6.0, 90.0F));
		fly(0.5, FLOOR + 1.6, -4.5, 5.0F);
		context.waitTicks(10);
		server(level -> lord.setHealth(Shroomlord.BURST_HEALTH * (float) Shroomlord.HEALTH));
		filmWithoutHud("shroom-lord-green-spores", 72, 1);
		check(onServer(level -> victim.hasEffect(MobEffects.NAUSEA) && lost(victim) >= Shroomlord.LEAST_BURST_DAMAGE), "The villager is not dizzy, or not hurt");
	}

	private void filmGreenSporesThroughYourEyes() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, 0.5, 6.0, 180.0F));
		stand(0.5, 0.0, -10.0F);
		server(level -> lord.setHealth(Shroomlord.BURST_HEALTH * (float) Shroomlord.HEALTH));
		film("shroom-lord-green-spores-through-your-eyes", 112, 1);
		check(onServer(level -> player().hasEffect(MobEffects.NAUSEA) && lost(player()) >= Shroomlord.LEAST_BURST_DAMAGE && lost(player()) <= Shroomlord.MOST_BURST_DAMAGE), "The player is not dizzy, or lost " + onServer(level -> lost(player())));
		photographWithHud("shroom-lord-you-are-dizzy");
		server(level -> player().removeAllEffects());
	}

	// Whether he can be beaten

	/** In ticks. Nobody reacts any faster. */
	private static final int REACTION = 5;
	private static final int BITE = 34;
	private static final int LONGEST_FIGHT = 3600;
	private static final int FIGHTS = 5;
	/** How many pictures of the film of a whole fight go onto one sheet. That is eight seconds. */
	private static final int SHEET = 160;

	/** While this is true the player doesn't die, but that counts as a defeat. */
	private volatile boolean immortal;
	private volatile boolean defeated;
	/** How much of what hurt the player. */
	private final Map<String, Float> wounds = new ConcurrentHashMap<>();

	/** Someone with nothing but iron armor, an iron sword and two golden apples has to be able to beat him. */
	private void fightInIronArmor() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!this.immortal || !(entity instanceof Player)) {
				return true;
			}

			this.defeated = true;
			entity.setHealth(1.0F);
			return false;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (this.immortal && entity instanceof Player) {
				String kind = source.getEntity() instanceof AngryMushling ? "mushlings" : source.getMsgId();
				this.wounds.merge(kind, taken, Float::sum);
			}
		});
		int won = 0;

		for (int round = 1; round <= FIGHTS; round++) {
			// The film ends well, so the first one that is won is the last one that is filmed.
			won += fight(round, won == 0) ? 1 : 0;
		}

		System.out.println("PLAYTHROUGH measured: in iron armor " + won + " of " + FIGHTS + " fights are won");
		check(won > 0, "Nobody can beat him in iron armor");
	}

	private void filmRound(int round, int picture) {
		filmOne("shroom-lord-whole-fight-%d-part-%02d".formatted(round, picture / SHEET), picture % SHEET);
	}

	/** With a real click on the heart. Returns how many pictures it took. */
	private int awakenHim(int round) {
		command("setblock 0 " + FLOOR + " 6 mushroom_stem");
		command("setblock 0 " + (FLOOR + 1) + " 6 quality_of_life:spore_heart");
		command("setblock -1 " + (FLOOR + 1) + " 6 mushroom_stem");
		command("setblock 1 " + (FLOOR + 1) + " 6 mushroom_stem");
		server(level -> {
			player().teleportTo(0.5, FLOOR, 2.7);
			player().getInventory().setItem(2, new ItemStack(Mushrooms.CAPS.get(MushroomType.RED)));
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[2]);
		context.waitTicks(5);
		lookAt(new Vec3(0.5, FLOOR + 1.6, 6.0));
		context.waitTicks(10);
		int pictures = 0;

		while (pictures < 60 && onServer(level -> all(level, Shroomlord.class).isEmpty())) {
			filmRound(round, pictures++);

			if (pictures == 25) {
				context.getInput().pressKey(options -> options.keyUse);
			}

			context.waitTick();
		}

		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		return pictures;
	}

	/** One that is filmed begins with the heart, and ends with what he drops. */
	private boolean fight(int round, boolean filmed) {
		arena();

		for (String side : List.of("-15 %1$d -15 15 %2$d -15", "-15 %1$d 15 15 %2$d 15", "-15 %1$d -15 -15 %2$d 15", "15 %1$d -15 15 %2$d 15")) {
			command("fill " + side.formatted(FLOOR, FLOOR + 5) + " barrier");
		}

		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(0.5, FLOOR, -7.5);
			player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			player().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			player().setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
			player().setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
			player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
			player().getInventory().setItem(1, new ItemStack(Items.GOLDEN_APPLE, 2));
			player().getFoodData().setFoodLevel(20);
			// As after a steak.
			player().getFoodData().setSaturation(12.8F);
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(10);
		int pictures = filmed ? awakenHim(round) : 0;
		Shroomlord lord = onServer(level -> filmed ? all(level, Shroomlord.class).getFirst() : put(level, Shrooms.SHROOMLORD, 0.5, 7.5, 180.0F));
		this.defeated = false;
		this.wounds.clear();
		this.immortal = true;
		Deque<Act> acts = new ArrayDeque<>();
		int ticks = 0;
		int bites = 0;
		int side = 1;
		float health = 20.0F;
		float worst = 0.0F;
		float all = 0.0F;

		try {
			for (; ticks < LONGEST_FIGHT && !this.defeated && onServer(level -> lord.isAlive()); ticks++) {
				Act now = onServer(level -> lord.getAct());
				acts.addLast(now);
				Act seen = acts.size() > REACTION ? acts.removeFirst() : Act.NONE;
				float left = onServer(level -> player().getHealth() + player().getAbsorptionAmount());
				worst = Math.max(worst, health - left);
				all += Math.max(health - left, 0.0F);
				health = left;
				// The small ones first, if there are any.
				Mob enemy = onServer(level -> all(level, Mob.class).stream().filter(mob -> mob != lord && mob.isAlive() && mob.distanceTo(player()) < 3.5F)
						.min(Comparator.comparing(mob -> mob.distanceTo(player()))).orElse(lord));
				lookAt(onServer(level -> enemy.getBoundingBox().getCenter()));
				double gap = onServer(level -> Math.sqrt(enemy.getBoundingBox().distanceToSqr(player().getEyePosition())));

				if (bites == 0 && left <= 9.0F && onServer(level -> player().getInventory().getItem(1).is(Items.GOLDEN_APPLE))) {
					bites = BITE;
					context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
				} else if (bites > 0 && --bites == 0) {
					context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
				}

				if (seen == Act.CHARGING && now != Act.CHARGING) {
					side = -side;
				}

				boolean back = bites > 0 || seen == Act.SMASHING;
				boolean aside = seen == Act.CHARGING || seen == Act.SHOOTING;
				hold(options -> options.keyUse, bites > 1);
				hold(options -> options.keyDown, back);
				hold(options -> options.keyUp, !back && gap > 2.2);
				hold(options -> options.keyLeft, aside && side > 0);
				hold(options -> options.keyRight, aside && side < 0);

				if (bites == 0 && context.computeOnClient(client -> client.crosshairPickEntity instanceof Mob && client.player.getAttackStrengthScale(0.0F) >= 1.0F)) {
					context.getInput().pressKey(options -> options.keyAttack);
				}

				if (filmed) {
					filmRound(round, pictures++);
				}

				context.waitTick();
			}
		} finally {
			this.immortal = false;

			for (Function<Options, KeyMapping> key : List.<Function<Options, KeyMapping>>of(options -> options.keyUse, options -> options.keyDown, options -> options.keyUp,
					options -> options.keyLeft, options -> options.keyRight)) {
				hold(key, false);
			}

			context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		}

		boolean won = !this.defeated && ticks < LONGEST_FIGHT;

		for (int i = 0; filmed && won && i < 90; i++) {
			// First he sinks down, and then everything lies there.
			lookAt(onServer(level -> all(level, ItemEntity.class).stream().findFirst().map(Entity::position).orElse(lord.position().add(0.0, 1.0, 0.0))));
			filmRound(round, pictures++);
			context.waitTick();
		}

		System.out.println("PLAYTHROUGH measured: fight " + round + " in iron armor " + (won ? "won" : "lost") + " after " + ticks / 20 + " seconds, with " + health + " health left, and "
				+ onServer(level -> lord.getHealth()) + " for him, " + onServer(level -> player().getInventory().getItem(1).getCount()) + " golden apples left, lost " + all + " in all, and " + worst + " at once: " + this.wounds);
		// What a wither's skull does to someone in iron armor, and what poison or fire may add in the same tick.
		check(worst <= 5.0F, "He took " + worst + " health at once");
		return won;
	}

	private void hold(Function<Options, KeyMapping> key, boolean down) {
		if (context.computeOnClient(client -> key.apply(client.options).isDown()) == down) {
			return;
		}

		if (down) {
			context.getInput().holdKey(key);
		} else {
			context.getInput().releaseKey(key);
		}
	}

	/** All by himself. */
	private void filmFight() {
		arena();
		Mob victim = onServer(level -> golem(level, 4.0, 3.5, 90.0F));
		server(level -> {
			Shroomlord lord = put(level, Shrooms.SHROOMLORD, -4.0, 3.5, -90.0F);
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
			digger.setTarget(victim);
			return digger;
		});
		fly(0.5, FLOOR + 7.5, -5.0, 38.0F);
		waitUntil(level -> lord.getAct() == Act.SINKING, 260, "He does not dig");
		filmWithoutHud("shroom-lord-digs", 50, 1);
		check(onServer(level -> lord.getX()) > 1.0, "He is still on the other side");
		waitUntil(level -> lost(victim) > 0.0F, 100, "He does not fight on");
	}

	/** Nobody tells him whom to fight here. Only for real players, because the ones of the server tests always count as creative. */
	private void hide() {
		arena();
		command("fill 0 " + FLOOR + " -15 0 " + (FLOOR + 4) + " 15 stone_bricks");
		stand(5.5, 4.0, 0.0F);
		Shroomlord lord = onServer(level -> put(level, Shrooms.SHROOMLORD, -5.0, 4.0, -90.0F));
		waitUntil(level -> lord.getTarget() == player(), 100, "He does not look for anybody");
		check(onServer(level -> !lord.hasLineOfSight(player())), "He sees the player");
		waitUntil(level -> lord.getAct() == Act.SINKING, 260, "He does not dig");
		waitUntil(level -> lord.getAct() == Act.NONE && lord.getX() > 1.0, 100, "He did not come out next to the player");
		server(level -> lord.discard());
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

	/** From the side. Then he dies, and they wither. */
	private void filmMushlings() {
		arena();
		Mob lord = onServer(level -> dummy(level, Shrooms.SHROOMLORD, 0.5, 4.0, -90.0F));
		fly(0.5, FLOOR + 1.4, -5.5, 6.0F);
		context.waitTicks(15);
		server(level -> ((Shroomlord) lord).start(Act.CALLING));
		filmWithoutHud("shroom-lord-calls-mushlings", 45, 1);
		List<MushroomType> kinds = onServer(level -> all(level, AngryMushling.class).stream().map(mushling -> mushling.mushroom).toList());
		System.out.println("PLAYTHROUGH measured: the shroomlord called " + kinds);
		check(kinds.size() >= Shroomlord.MIN_MUSHLINGS && kinds.size() <= Shroomlord.MAX_MUSHLINGS && kinds.stream().distinct().count() > 1, "He called " + kinds);
		server(level -> lord.hurtServer(level, level.damageSources().playerAttack(player()), 10000.0F));
		filmWithoutHud("shroom-lord-mushlings-wither", 35, 1);
		check(onServer(level -> all(level, AngryMushling.class).isEmpty()), "Some mushlings are left");
	}

	private void filmMushlingsThroughYourEyes() {
		arena();
		Mob lord = onServer(level -> dummy(level, Shrooms.SHROOMLORD, 0.5, 9.0, 180.0F));
		stand(0.5, 0.5, 4.0F);
		server(level -> {
			lord.setTarget(player());
			((Shroomlord) lord).start(Act.CALLING);
		});
		film("shroom-lord-mushlings-attack", 80, 1);
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: angry mushlings did " + lost + " damage to the player within 80 ticks");
		check(lost >= 2.0F, "They did " + lost + " damage");
	}

	/** Nobody tells him what to do here, or whom to fight. The player only stands there. */
	private void waitForMushlings() {
		arena();
		stand(0.5, 0.5, 4.0F);
		// Or his fists would throw the player off the arena before the first ones come.
		toughen(1000.0, 1.0);

		try {
			Shroomlord lord = onServer(level -> put(level, Shrooms.SHROOMLORD, 0.5, 9.0, 180.0F));
			long start = onServer(ServerLevel::getGameTime);
			waitUntil(level -> lord.getAct() == Act.CALLING, 2 * Shroomlord.FIRST_CALL, "He does not call anybody");
			long time = onServer(ServerLevel::getGameTime) - start;
			waitUntil(level -> !all(level, AngryMushling.class).isEmpty(), Shroomlord.CALL_TICK + 5, "Nobody comes");
			// Whether each of them is after the player.
			List<Boolean> after = onServer(level -> all(level, AngryMushling.class).stream().map(mushling -> mushling.getTarget() == player()).toList());
			System.out.println("PLAYTHROUGH measured: the shroomlord called " + after.size() + " mushlings after " + time + " ticks");
			check(time >= Shroomlord.FIRST_CALL, "He called them after only " + time + " ticks");
			check(after.size() >= Shroomlord.MIN_MUSHLINGS && after.size() <= Shroomlord.MAX_MUSHLINGS && !after.contains(false), "Are they after the player? " + after);
		} finally {
			toughen(20.0, 0.0);
		}
	}

	private void toughen(double health, double resistance) {
		server(level -> {
			player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
			player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(resistance);
			player().setHealth(player().getMaxHealth());
		});
	}

	/** On the left an angry one, on the right one like all others. */
	private void photographAngryMushling() {
		arena();
		server(level -> {
			dummy(level, Shrooms.ANGRY_MUSHLINGS.get(MushroomType.RED), 1.1, 3.0, 180.0F);
			dummy(level, Mushrooms.MUSHLINGS.get(MushroomType.RED), -0.1, 3.0, 180.0F);
		});
		// Low enough to see their faces below the caps.
		fly(0.5, FLOOR - 0.8, 1.0, 8.0F);
		context.waitTicks(20);
		photograph("shroom-lord-angry-mushling");
		command("time set midnight");
		context.waitTicks(20);
		photograph("shroom-lord-angry-mushling-at-night");
	}

	private void filmDeath() {
		arena();
		Shroomlord lord = onServer(level -> statue(level, 0.5, 4.0, 200.0F));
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
		Shroomlord lord = onServer(level -> statue(level, 0.5, 5.0, 180.0F));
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
		server(level -> statue(level, 0.5, 5.0, 180.0F).setHealth(70.0F));
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		context.waitTicks(20);
	}

	private void comeBack() {
		waitUntil(level -> all(level, Shroomlord.class).stream().anyMatch(lord -> lord.getBossBar().getPlayers().contains(player())), 200, "There is no shroomlord with a bar for the player");
		Shroomlord lord = onServer(level -> all(level, Shroomlord.class).getFirst());
		check(onServer(level -> lord.getHealth() == 70.0F && Math.abs(lord.getBossBar().getProgress() - 70.0F / (float) Shroomlord.HEALTH) < 0.001F),
				"He came back as " + onServer(level -> lord.getAct() + " with " + lord.getHealth()));
		fly(0.5, FLOOR + 1.0, -2.0, 0.0F);
		context.waitTicks(40);
		photographWithHud("shroom-lord-after-coming-back");
	}
}
