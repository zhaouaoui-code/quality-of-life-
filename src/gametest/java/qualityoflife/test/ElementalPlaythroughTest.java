package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.elemental.Earthquake;
import qualityoflife.elemental.ElementalHome;
import qualityoflife.elemental.Elementals;
import qualityoflife.elemental.Graze;
import qualityoflife.elemental.GrazeBall;
import qualityoflife.elemental.WaterPlume;
import qualityoflife.elemental.Wave;
import qualityoflife.elemental.WaveBall;
import qualityoflife.elemental.WaveSplash;
import qualityoflife.metallurgy.Metallurgy;

/** Meets the graze and the wave, throws their balls, and looks for them in a normal world. */
public class ElementalPlaythroughTest extends Playthrough {
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("elementals") && !part.equals("wild elementals")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			context.waitTicks(5);

			if (part == null || part.equals("elementals")) {
				step("elemental items", this::photographItems);
				step("elemental recipes", this::craftAll);
				step("holding the balls", this::holdBalls);
				step("graze pictures", this::photographGrazes);
				step("graze jumps", this::filmLeap);
				step("graze in slow motion", this::filmQuakeSlowly);
				step("graze against a player", this::fightGraze);
				step("jumping over the ring", this::dodgeQuake);
				step("graze ball by hand", this::throwGrazeBall);
				step("graze ball from the side", this::filmGrazeBall);
				step("wave pictures", this::photographWaves);
				step("wave shoots", this::filmWave);
				step("wave against a player", this::fightWave);
				step("wave ball by hand", this::throwWaveBall);
				step("wave ball bursts", this::filmWaveBall);
				step("wave ball on land", this::filmWaveBallOnLand);
				step("wave ball at your feet", this::filmWaveBallAtFeet);
			}

			if (part == null || part.equals("wild elementals")) {
				step("grazes in a mansion", this::waitAtMansion);
				step("waves at a monument", this::waitAtMonument);
			}
		}

		finish();
	}

	// The place for the tests

	private void arena(Block ground) {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(10);
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR - 1) + " -15 15 " + (FLOOR - 1) + " 15 " + BuiltInRegistries.BLOCK.getKey(ground));
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 2) + " 15 stone");
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(17);
		});
		context.waitTicks(10);
	}

	private void clearEntities() {
		server(level -> level.getEntitiesOfClass(Entity.class, ARENA.inflate(20.0), entity -> entity != player()).forEach(Entity::discard));
	}

	/** The arena as the ground of a forest, with a few trunks. */
	private void forest(boolean pale) {
		arena(pale ? Blocks.PALE_MOSS_BLOCK : Blocks.GRASS_BLOCK);
		String log = pale ? "pale_oak_log" : "dark_oak_log";

		for (int[] tree : new int[][] {{-6, 7}, {5, 9}, {-2, 12}, {9, 5}, {-10, 11}, {2, 14}}) {
			command("fill %d %d %d %d %d %d %s".formatted(tree[0], FLOOR, tree[1], tree[0] + 1, FLOOR + 9, tree[1] + 1, log));
		}

		command("fill -15 %d -15 15 %d 15 %s".formatted(FLOOR + 10, FLOOR + 11, pale ? "pale_oak_leaves[persistent=true]" : "dark_oak_leaves[persistent=true]"));
		// Nobody would see much otherwise.
		command("fill -14 %d -14 14 %d 14 light[level=15] replace air".formatted(FLOOR + 5, FLOOR + 5));

		for (int i = 0; i < 30; i++) {
			int x = (i * 7) % 29 - 14;
			int z = (i * 11) % 13 + 2;
			command("setblock %d %d %d %s keep".formatted(x, FLOOR, z, i % 5 == 0 ? (pale ? "closed_eyeblossom" : "red_mushroom") : pale ? "pale_moss_carpet" : i % 2 == 0 ? "short_grass" : "moss_carpet"));
		}

		context.waitTicks(5);
	}

	/** Deep water between walls of stone, open at the front. */
	private void sea() {
		arena(Blocks.PRISMARINE);
		command("fill -14 " + FLOOR + " -14 14 " + (FLOOR + 12) + " 14 glass hollow");
		command("fill -13 " + FLOOR + " -13 13 " + (FLOOR + 5) + " 13 water");
		command("fill -13 " + (FLOOR + 6) + " -13 13 " + (FLOOR + 11) + " 13 water");
		command("fill -13 " + (FLOOR + 5) + " -13 13 " + (FLOOR + 5) + " 13 light[level=15,waterlogged=true]");

		for (int i = 0; i < 14; i++) {
			command("setblock %d %d %d %s".formatted((i * 5) % 25 - 12, FLOOR - 1, (i * 7) % 10 + 3, i % 4 == 0 ? "sea_lantern" : i % 4 == 1 ? "dark_prismarine" : "gravel"));
		}

		context.waitTicks(10);
	}

	private <T extends Entity> List<T> all(ServerLevel level, Class<T> type) {
		return level.getEntitiesOfClass(type, ARENA);
	}

	private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double y, double z, float yaw) {
		T mob = spawn(level, type, new Vec3(x, FLOOR + y, z), yaw);
		mob.setPersistenceRequired();
		return mob;
	}

	private <T extends Mob> T dummy(ServerLevel level, EntityType<T> type, double x, double y, double z, float yaw) {
		T mob = put(level, type, x, y, z, yaw);
		mob.setNoAi(true);
		return mob;
	}

	private Graze graze(ServerLevel level, boolean pale, double x, double z, float yaw) {
		BlockPos pos = BlockPos.containing(x, FLOOR, z);
		level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(),
				"fillbiome %d %d %d %d %d %d %s".formatted(pos.getX() - 8, FLOOR - 4, pos.getZ() - 8, pos.getX() + 8, FLOOR + 8, pos.getZ() + 8, pale ? "pale_garden" : "dark_forest"));
		Graze graze = Elementals.GRAZE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		graze.snapTo(x, FLOOR, z, yaw, 0.0F);
		graze.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), net.minecraft.world.entity.EntitySpawnReason.COMMAND, null);
		graze.setYHeadRot(yaw);
		graze.setYBodyRot(yaw);
		graze.setPersistenceRequired();
		level.addFreshEntity(graze);
		check(graze.isPale() == pale, "The wrong colors");
		return graze;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	/** The player stands here and can be hurt. */
	private void stand(double x, double y, double z, float yaw, float pitch, ItemStack hand) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR + y, z);
			player().setItemInHand(InteractionHand.MAIN_HAND, hand);
		});
		context.waitTicks(5);
		context.getInput().lookAt(yaw, pitch);
		context.waitTicks(8);
	}

	private void withoutHud(Step film) throws Exception {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film.run();
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	// Items

	private void photographItems() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			int i = 9;

			for (Item item : List.of(Elementals.GRAZE_ROD, Elementals.GRAZE_BALL, Elementals.GRAZE_SPAWN_EGG, Items.BLAZE_ROD, Items.BREEZE_ROD, Elementals.WAVE_ROD, Elementals.WAVE_BALL, Elementals.WAVE_SPAWN_EGG, Metallurgy.SEA_STONE)) {
				container.setItem(i++, new ItemStack(item));
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Grazes and waves")));
		});
		context.waitTicks(10);
		photographWithHud("elemental-items");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private void craftAll() {
		Item none = Items.AIR;
		craft("crafting-graze-ball", Elementals.GRAZE_BALL, 4, none, none, none, none, Elementals.GRAZE_ROD);
		craft("crafting-wave-ball", Elementals.WAVE_BALL, 4, none, none, none, none, Elementals.WAVE_ROD);
		craft("crafting-sea-stone", Metallurgy.SEA_STONE, 1, none, Items.TRIDENT, none, Items.SPONGE, Items.HEART_OF_THE_SEA, Items.GLOW_INK_SAC, none, Elementals.WAVE_ROD);
		craft("crafting-liquid-aether", Metallurgy.LIQUID_AETHER, 1, List.of(
				PotionContents.createItemStack(Items.POTION, Potions.HEALING), new ItemStack(Items.BREEZE_ROD), PotionContents.createItemStack(Items.POTION, Potions.REGENERATION),
				new ItemStack(Items.BLAZE_ROD), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Elementals.WAVE_ROD),
				PotionContents.createItemStack(Items.POTION, Potions.REGENERATION), new ItemStack(Elementals.GRAZE_ROD), PotionContents.createItemStack(Items.POTION, Potions.HEALING)));
	}

	private void craft(String name, Item result, int amount, Item... ingredients) {
		craft(name, result, amount, Arrays.stream(ingredients).map(item -> item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item)).toList());
	}

	private void craft(String name, Item result, int amount, List<ItemStack> ingredients) {
		arena(Blocks.GRASS_BLOCK);
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(0.5, 0.0, 0.5, 0.0F, 30.0F, ItemStack.EMPTY);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		server(level -> {
			for (int i = 0; i < ingredients.size(); i++) {
				player().containerMenu.getSlot(i + 1).set(ingredients.get(i));
			}
		});
		context.waitTicks(5);
		photographWithHud(name);
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(result) && made.getCount() == amount, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		context.waitTicks(3);
		check(onServer(level -> player().getInventory().countItem(result)) == amount, "It did not arrive");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void holdBalls() {
		for (Item item : List.of(Elementals.GRAZE_BALL, Elementals.WAVE_BALL)) {
			arena(Blocks.GRASS_BLOCK);
			stand(0.5, 0.0, 0.5, 0.0F, 5.0F, new ItemStack(item, 16));
			context.waitTicks(15);
			photographWithHud("holding-" + BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', '-'));
		}
	}

	// The graze

	private void photographGrazes() {
		for (boolean pale : new boolean[] {false, true}) {
			String name = pale ? "graze-pale" : "graze-dark";
			forest(pale);
			server(level -> {
				graze(level, pale, 0.9, 4.0, 200.0F).setNoAi(true);
				graze(level, pale, -1.8, 5.6, 160.0F).setNoAi(true);
			});
			fly(0.0, FLOOR - 0.5, 0.6, 4.0F);
			photograph(name);
			withoutHudQuietly(() -> film(name + "-idle", 40, 1));
			command("time set midnight");
			command("fill -14 %d -14 14 %d 14 air replace light".formatted(FLOOR + 5, FLOOR + 5));
			context.waitTicks(20);
			photograph(name + "-at-night");
		}
	}

	private void withoutHudQuietly(Step film) {
		try {
			withoutHud(film);
		} catch (Exception problem) {
			throw new IllegalStateException(problem);
		}
	}

	private void filmLeap() {
		for (boolean pale : new boolean[] {false, true}) {
			forest(pale);
			fly(1.0, FLOOR + 0.9, -3.6, 2.0F);
			List<Mob> victims = onServer(level -> {
				Graze graze = graze(level, pale, 6.0, 2.5, 90.0F);
				List<Mob> all = List.of(put(level, EntityTypes.IRON_GOLEM, -1.5, 0.0, 2.5, 270.0F), put(level, EntityTypes.VILLAGER, -3.0, 0.0, 4.5, 250.0F));
				// They stand still, but can be thrown into the air.
				all.forEach(victim -> victim.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.0));
				graze.setTarget(all.getFirst());
				return all;
			});
			withoutHudQuietly(() -> film(pale ? "graze-pale-leaps" : "graze-dark-leaps", 75, 1));
			server(level -> check(victims.stream().allMatch(victim -> lost(victim) > 0.0F), "Nobody was hurt"));
		}
	}

	private void filmQuakeSlowly() {
		forest(false);
		fly(0.5, FLOOR + 2.6, -3.8, 30.0F);
		server(level -> {
			Graze graze = graze(level, false, 0.5, 2.5, 180.0F);
			graze.setNoAi(true);
			put(level, EntityTypes.VILLAGER, 3.2, 0.0, 3.0, 90.0F).getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
			Earthquake.start(level, graze.position(), Earthquake.Size.LARGE, graze);
		});
		withoutHudQuietly(() -> film("graze-quake-slow", 24, 3));
	}

	/** A graze goes for the player, who only stands there. */
	private void fightGraze() {
		forest(false);
		stand(0.5, 0.0, -4.0, 0.0F, 5.0F, ItemStack.EMPTY);
		server(level -> graze(level, false, 0.5, 5.0, 180.0F));
		withoutHudQuietly(() -> film("graze-through-your-eyes", 110, 1, level -> false));
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: a graze did " + lost + " damage to a player without armor in 110 ticks");
		check(lost >= 6.0F, "It did " + lost + " damage");
	}

	/** Whoever jumps when the ring arrives is not hurt. */
	private void dodgeQuake() {
		Map<Boolean, Float> lost = new HashMap<>();

		for (boolean jump : new boolean[] {false, true}) {
			arena(Blocks.GRASS_BLOCK);
			stand(0.5, 0.0, 0.5, 0.0F, 10.0F, ItemStack.EMPTY);
			server(level -> {
				Graze graze = graze(level, false, 0.5, 4.0, 180.0F);
				graze.setNoAi(true);
				Earthquake.start(level, graze.position(), Earthquake.Size.LARGE, graze);
			});

			double[] highest = {0.0};

			for (int i = 0; i < 30; i++) {
				if (jump && i == 6) {
					context.getInput().holdKeyFor(options -> options.keyJump, 1);
				}

				context.waitTick();
				highest[0] = Math.max(highest[0], context.computeOnClient(client -> client.player.getY()) - FLOOR);
			}

			lost.put(jump, onServer(level -> lost(player())));
			System.out.println("PLAYTHROUGH measured: an earthquake did " + lost.get(jump) + " damage to a player who " + (jump ? "jumped" : "stood still") + ", who got " + highest[0] + " blocks up");
			check(jump || highest[0] > 0.8, "The player was not thrown up: " + highest[0]);
		}

		check(lost.get(false) == Earthquake.Size.LARGE.damage && lost.get(true) == 0.0F, "Damage: " + lost);
	}

	private void throwGrazeBall() {
		forest(false);
		server(level -> {
			dummy(level, EntityTypes.HUSK, 0.5, 0.0, 6.0, 180.0F);
			dummy(level, EntityTypes.HUSK, 1.9, 0.0, 6.8, 180.0F);
		});
		stand(0.5, 0.0, -4.0, 0.0F, 0.0F, new ItemStack(Elementals.GRAZE_BALL, 16));
		context.getInput().pressKey(options -> options.keyUse);
		film("graze-ball-through-your-eyes", 40, 1);
		check(onServer(level -> player().getMainHandItem().getCount()) == 15, "It threw the wrong number");
		check(onServer(level -> all(level, net.minecraft.world.entity.monster.zombie.Husk.class).stream().allMatch(husk -> lost(husk) > 0.0F)), "It did not hurt them");
		photograph("graze-ball-afterwards");
	}

	private <T extends Projectile> T launch(ServerLevel level, T ball, double x, double y, double z, Vec3 way, float speed) {
		ball.setPos(x, FLOOR + y, z);
		ball.shoot(way.x, way.y, way.z, speed, 0.0F);
		level.addFreshEntity(ball);
		return ball;
	}

	private void filmGrazeBall() {
		// Close up, so one can see how it tumbles.
		arena(Blocks.GRASS_BLOCK);
		fly(0.5, FLOOR + 0.2, -0.2, 0.0F);
		server(level -> launch(level, new GrazeBall(level, player(), new ItemStack(Elementals.GRAZE_BALL)), 2.6, 1.6, 1.9, new Vec3(-1.0, 0.7, 0.0), 0.3F));
		withoutHudQuietly(() -> film("graze-ball-in-slow-motion", 20, 4));
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			dummy(level, EntityTypes.HUSK, -1.5, 0.0, 3.5, 270.0F);
			put(level, EntityTypes.PIG, 1.0, 0.0, 4.2, 90.0F);
		});
		fly(0.5, FLOOR + 1.4, -2.8, 22.0F);
		server(level -> launch(level, new GrazeBall(level, player(), new ItemStack(Elementals.GRAZE_BALL)), 6.0, 2.2, 3.0, new Vec3(-1.0, 0.1, 0.0), 0.8F));
		withoutHudQuietly(() -> film("graze-ball-from-the-side", 28, 3));
	}

	// The wave

	private void photographWaves() {
		sea();
		server(level -> {
			dummy(level, Elementals.WAVE, 0.9, 1.6, 4.0, 200.0F).setNoGravity(true);
			dummy(level, Elementals.WAVE, -1.8, 2.4, 6.0, 160.0F).setNoGravity(true);
		});
		fly(0.0, FLOOR + 1.0, 0.6, 0.0F);
		context.waitTicks(60);
		photograph("wave");
		withoutHudQuietly(() -> film("wave-idle", 40, 1));
		command("time set midnight");
		context.waitTicks(20);
		photograph("wave-at-night");
	}

	private void filmWave() {
		sea();
		fly(0.5, FLOOR + 1.0, -2.2, 3.0F);
		context.waitTicks(60);
		Mob victim = onServer(level -> {
			Mob golem = put(level, EntityTypes.IRON_GOLEM, -4.0, 0.0, 3.0, 270.0F);
			golem.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
			put(level, Elementals.WAVE, 5.0, 2.5, 3.0, 90.0F).setTarget(golem);
			return golem;
		});
		withoutHudQuietly(() -> film("wave-shoots", 90, 1));
		check(onServer(level -> lost(victim)) > 0.0F, "It did not hit the golem");
	}

	/** It finds the player on its own, but only one who is in the water. */
	private void fightWave() {
		sea();
		stand(0.5, 2.0, -4.0, 0.0F, 0.0F, ItemStack.EMPTY);
		command("effect give @p water_breathing 60 0 true");
		Wave wave = onServer(level -> put(level, Elementals.WAVE, 0.5, 2.5, 3.0, 180.0F));
		withoutHudQuietly(() -> film("wave-through-your-eyes", 120, 1));
		float lost = onServer(level -> lost(player()));
		System.out.println("PLAYTHROUGH measured: a wave did " + lost + " damage to a player without armor in 120 ticks");
		check(lost > 0.0F && onServer(level -> wave.getTarget() == player()), "It does not attack a player in the water, " + lost);

		// Above the water, as in a boat.
		sea();
		command("fill -1 " + (FLOOR + 6) + " -7 1 " + (FLOOR + 6) + " -5 glass");
		command("fill -13 " + (FLOOR + 7) + " -13 13 " + (FLOOR + 11) + " 13 air");
		stand(0.5, 7.0, -5.5, 0.0F, 40.0F, ItemStack.EMPTY);
		Wave other = onServer(level -> put(level, Elementals.WAVE, 0.5, 3.0, 1.0, 180.0F));
		context.waitTicks(80);
		check(onServer(level -> other.getTarget() == null && lost(player()) == 0.0F), "It attacks someone who is not in the water");
	}

	private void throwWaveBall() {
		sea();
		server(level -> {
			for (int i = 0; i < 4; i++) {
				dummy(level, EntityTypes.DROWNED, 0.5 + 0.2 * i, 1.0, 1.0 + 2.5 * i, 180.0F).setNoGravity(true);
			}
		});
		stand(0.5, 1.0, -6.0, 0.0F, 2.0F, new ItemStack(Elementals.WAVE_BALL, 16));
		// Or they would be well again too soon.
		server(level -> player().getFoodData().setFoodLevel(15));
		context.waitTicks(40);
		// The player sinks to the ground.
		context.getInput().lookAt(0.0F, -2.0F);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		film("wave-ball-through-your-eyes", 30, 1);
		check(onServer(level -> player().getMainHandItem().getCount()) == 15, "It threw the wrong number");
		List<Float> wet = onServer(level -> all(level, net.minecraft.world.entity.monster.zombie.Drowned.class).stream().map(ElementalPlaythroughTest::lost).toList());
		check(wet.stream().allMatch(some -> some > 0.0F), "Not everyone got wet: " + wet);
		check(onServer(level -> lost(player())) == WaveSplash.Size.LARGE.damage, "The thrower lost " + onServer(level -> lost(player())));
	}

	private void filmWaveBall() {
		sea();
		fly(0.5, FLOOR + 0.6, 0.2, 0.0F);
		context.waitTicks(60);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 2.4, 2.2, 2.2, new Vec3(-1.0, 0.0, 0.0), 0.25F));
		withoutHudQuietly(() -> film("wave-ball-in-slow-motion", 18, 4));
		clearEntities();
		List<Mob> row = onServer(level -> {
			List<Mob> all = new ArrayList<>();

			for (int i = 0; i < 4; i++) {
				Mob drowned = dummy(level, EntityTypes.DROWNED, 3.5 - 2.3 * i, 1.0, 3.5, 270.0F);
				drowned.setNoGravity(true);
				all.add(drowned);
			}

			return all;
		});
		fly(0.0, FLOOR + 2.5, -8.0, 0.0F);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 7.5, 2.2, 3.5, new Vec3(-1.0, 0.0, 0.0), 1.5F));
		withoutHudQuietly(() -> film("wave-ball-bursts", 32, 3));
		List<Float> lost = onServer(level -> row.stream().map(ElementalPlaythroughTest::lost).toList());
		System.out.println("PLAYTHROUGH measured: four drowned in a row lost " + lost);
		check(lost.getFirst() > 2.5F && lost.stream().skip(1).allMatch(some -> some > 2.5F && some <= WaveSplash.Size.LARGE.damage), "They lost " + lost);
	}

	private void filmWaveBallOnLand() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 3; i++) {
				dummy(level, EntityTypes.HUSK, 2.5 - 2.6 * i, 0.0, 3.5, 270.0F);
			}

			dummy(level, EntityTypes.HUSK, 0.4, 0.0, 5.0, 220.0F);
		});
		fly(0.5, FLOOR + 2.0, -6.5, 0.0F);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 7.5, 1.5, 3.5, new Vec3(-1.0, 0.05, 0.0), 1.5F));
		withoutHudQuietly(() -> film("wave-ball-on-land", 32, 3));
		// High up in the air, where nothing is in its way.
		arena(Blocks.GRASS_BLOCK);
		server(level -> dummy(level, EntityTypes.PHANTOM, 0.5, 8.0, 5.0, 90.0F).setNoGravity(true));
		fly(0.5, FLOOR + 6.5, -6.0, -4.0F);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 7.5, 8.2, 5.0, new Vec3(-1.0, 0.0, 0.0), 1.5F));
		withoutHudQuietly(() -> film("wave-ball-in-the-air", 32, 3));
		// In a river, where most of it gets out of the water.
		arena(Blocks.GRASS_BLOCK);
		command("fill -9 " + (FLOOR - 1) + " -3 9 " + (FLOOR - 1) + " 11 sand");
		command("fill -10 " + FLOOR + " -4 10 " + (FLOOR + 1) + " 12 grass_block");
		command("fill -9 " + FLOOR + " -3 9 " + (FLOOR + 1) + " 11 water");
		server(level -> dummy(level, EntityTypes.DROWNED, 0.5, 0.2, 3.5, 180.0F).setNoGravity(true));
		fly(0.5, FLOOR + 3.5, -6.5, 8.0F);
		context.waitTicks(10);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 0.5, 5.5, -2.5, new Vec3(0.0, -0.6, 1.0), 1.0F));
		withoutHudQuietly(() -> film("wave-ball-in-a-river", 32, 3));
		burstAtWindow();
		// The whole of it, from far away. The last two are too far away to get wet.
		arena(Blocks.GRASS_BLOCK);
		List<Mob> mobs = onServer(level -> {
			List<Mob> all = new ArrayList<>();
			EntityType<?>[] types = {EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.SKELETON, EntityTypes.PIG, EntityTypes.HUSK, EntityTypes.COW};
			double[][] places = {{0.5, 5.0}, {-3.0, 3.0}, {4.0, 7.0}, {-5.5, 8.0}, {5.5, 2.0}, {2.0, 11.0}, {-10.5, 5.0}, {11.5, 6.0}};

			for (int i = 0; i < types.length; i++) {
				Mob mob = (Mob) types[i].create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				mob.snapTo(places[i][0], FLOOR, places[i][1], 180.0F, 0.0F);
				mob.setNoAi(true);
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
				level.addFreshEntity(mob);
				all.add(mob);
			}

			return all;
		});
		fly(0.5, FLOOR + 8.0, -9.0, 32.0F);
		server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 0.5, 5.0, -3.0, new Vec3(0.0, -0.45, 1.0), 1.0F));
		withoutHudQuietly(() -> film("wave-ball-splash-from-above", 32, 3));
		List<Float> wet = onServer(level -> mobs.stream().map(ElementalPlaythroughTest::lost).toList());
		System.out.println("PLAYTHROUGH measured: the splash took " + wet);
		check(wet.stream().limit(6).allMatch(some -> some > 0.0F) && wet.stream().skip(6).allMatch(some -> some == 0.0F), "They lost " + wet);
	}

	/** Whoever is behind a window or a closed door stays dry, and sees nothing of it in their room. */
	private void burstAtWindow() {
		for (String wall : List.of("glass_pane[east=true,west=true]", "stone")) {
			arena(Blocks.GRASS_BLOCK);
			command("fill -15 " + FLOOR + " 4 15 " + (FLOOR + 14) + " 4 " + wall);
			Mob husk = onServer(level -> dummy(level, EntityTypes.HUSK, 0.5, 0.0, 6.5, 180.0F));
			fly(-5.5, FLOOR + 2.0, -5.0, 10.0F);
			context.waitTicks(5);
			server(level -> launch(level, new WaveBall(level, player(), new ItemStack(Elementals.WAVE_BALL)), 0.5, 1.5, 0.5, new Vec3(0.0, 0.0, 1.0), 1.5F));
			int most = 0;
			int inside = 0;

			for (int tick = 0; tick < 24; tick++) {
				int[] count = context.computeOnClient(client -> {
					int[] found = new int[2];

					for (Entity entity : client.level.entitiesForRendering()) {
						if (entity instanceof WaveSplash splash) {
							for (WaterPlume.Drop drop : splash.plume().drops()) {
								if (splash.plume().isVisible(drop, splash.tickCount)) {
									found[0]++;
									found[1] += splash.position().add(splash.plume().position(drop, splash.tickCount)).z > 4.6 ? 1 : 0;
								}
							}
						}
					}

					return found;
				});
				most = Math.max(most, count[0]);
				inside = Math.max(inside, count[1]);

				if (tick == 5) {
					photographWithHud("wave-ball-at-" + wall.replaceAll("[^a-z].*", ""));
				}

				context.waitTick();
			}

			System.out.println("PLAYTHROUGH measured: of " + most + " drops " + inside + " got behind " + wall);
			check(most > 200 && inside == 0, "Of " + most + " drops " + inside + " got behind " + wall);
			check(onServer(level -> lost(husk)) == 0.0F, "The one behind it got wet");
		}
	}

	private void filmWaveBallAtFeet() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 3; i++) {
				dummy(level, EntityTypes.HUSK, 3.0 - 2.5 * i, 0.0, 3.5, 180.0F);
			}
		});
		stand(0.5, 0.0, -2.0, 0.0F, 28.0F, new ItemStack(Elementals.WAVE_BALL, 16));
		server(level -> player().getFoodData().setFoodLevel(15));
		context.getInput().pressKey(options -> options.keyUse);
		film("wave-ball-through-your-eyes-on-land", 40, 2);
		List<Float> lost = onServer(level -> all(level, net.minecraft.world.entity.monster.zombie.Husk.class).stream().map(ElementalPlaythroughTest::lost).toList());
		check(lost.size() == 3 && lost.stream().allMatch(some -> some > 0.0F && some <= WaveSplash.Size.LARGE.damage), "They lost " + lost);
		check(onServer(level -> lost(player())) == WaveSplash.Size.LARGE.damage, "The thrower lost " + onServer(level -> lost(player())));
	}

	// In a normal world

	/** Goes to the nearest one, and stays above it, out of everyone's reach. */
	private BoundingBox visit(ElementalHome home) {
		BlockPos start = onServer(level -> level.findNearestMapStructure(home.structures, BlockPos.ZERO, 200, false));
		check(start != null, "No " + home + " in this world");
		goTo(Level.OVERWORLD, start.getX() + 0.5, 150.0, start.getZ() + 0.5);
		BoundingBox box = onServer(level -> {
			BlockPos inside = null;

			for (int y = level.getMaxY(); y > level.getMinY() && inside == null; y--) {
				BlockPos pos = start.atY(y);
				inside = home.contains(level.structureManager(), pos) ? pos : null;
			}

			check(inside != null, "The " + home + " is not at " + start);
			return level.structureManager().getStructureAt(inside, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(home.structures)).getBoundingBox();
		});
		BlockPos middle = box.getCenter();
		System.out.println("PLAYTHROUGH measured: the " + home + " is at " + box + " in " + onServer(level -> level.getBiome(middle).unwrapKey().map(key -> key.identifier().getPath()).orElse("?")));
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = true;
			player().onUpdateAbilities();
			player().teleportTo(middle.getX() + 0.5, box.maxY() + 26.0, middle.getZ() + 0.5);
		});
		context.waitTicks(20);
		return box;
	}

	/**
	 * Counts all that appear by themselves around a player who does nothing. Ours have to be at home.
	 * The game removes monsters this far away again after a while. If all are gone at the end, it waits until another one comes.
	 */
	private <T extends Mob> List<T> wait(Class<T> type, BoundingBox home, int ticks) {
		Map<UUID, T> found = new HashMap<>();
		Map<String, Integer> inside = new HashMap<>();
		java.util.Set<UUID> seen = new java.util.HashSet<>();
		int[] first = {-1};
		int[] most = {0};
		server(level -> level.getEntitiesOfClass(Mob.class, AABB.of(home).inflate(128.0), mob -> mob instanceof net.minecraft.world.entity.monster.Enemy).forEach(Entity::discard));

		int waited = 0;

		while (waited < ticks || waited < ticks * 3 && !found.isEmpty() && onServer(level -> found.values().stream().noneMatch(Entity::isAlive))) {
			context.waitTicks(10);
			int tick = waited;
			waited += 10;
			server(level -> {
				level.getEntitiesOfClass(Mob.class, AABB.of(home).inflate(100.0), mob -> mob instanceof net.minecraft.world.entity.monster.Enemy && seen.add(mob.getUUID())).forEach(mob -> {
					if (home.isInside(mob.blockPosition())) {
						inside.merge(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath(), 1, Integer::sum);
					}

					if (type.isInstance(mob)) {
						check(AABB.of(home).inflate(4.0).contains(mob.position()), "One appeared far away from home: " + mob.position());
						check(!(mob instanceof Graze graze) || graze.isPale() == level.getBiome(graze.blockPosition()).is(Graze.PALE_FORESTS), "It does not match its forest");
						found.put(mob.getUUID(), type.cast(mob));
						first[0] = first[0] < 0 ? tick : first[0];
					}
				});
				most[0] = Math.max(most[0], (int) found.values().stream().filter(Entity::isAlive).count());
			});
		}

		System.out.println("PLAYTHROUGH measured: in " + waited + " ticks " + found.size() + " " + type.getSimpleName() + ", the first after " + first[0] + ", up to " + most[0] + " at a time; monsters inside: " + inside);
		check(!found.isEmpty(), "None appeared");
		return found.values().stream().filter(Entity::isAlive).toList();
	}

	private void waitAtMansion() {
		command("time set noon");
		command("weather clear");
		BoundingBox mansion = visit(ElementalHome.MANSION);
		Vec3 above = onServer(level -> player().position());
		server(level -> player().teleportTo(mansion.minX() - 14.0, mansion.maxY() + 14.0, mansion.minZ() - 14.0));
		context.waitTicks(20);
		lookAt(Vec3.atCenterOf(mansion.getCenter()));
		context.waitTicks(40);
		photograph("mansion");
		command("time set midnight");
		server(level -> player().teleportTo(above.x, above.y, above.z));
		List<Graze> grazes = wait(Graze.class, mansion, 2400);
		check(!grazes.isEmpty(), "All of them are gone again");
		photographWild(grazes.getFirst(), "wild-graze-dark");

		// The same mansion, but in a pale garden.
		command("time set midnight");
		server(level -> {
			for (int x = mansion.minX() - 16; x <= mansion.maxX() + 16; x += 16) {
				for (int z = mansion.minZ() - 16; z <= mansion.maxZ() + 16; z += 16) {
					level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(),
							"fillbiome %d %d %d %d %d %d pale_garden".formatted(x, mansion.minY() - 8, z, x + 15, mansion.minY() + 80, z + 15));
				}
			}

			check(level.getBiome(mansion.getCenter()).is(Biomes.PALE_GARDEN), "The forest did not change");
			player().removeAllEffects();
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = true;
			player().onUpdateAbilities();
			player().teleportTo(mansion.getCenter().getX() + 0.5, mansion.maxY() + 26.0, mansion.getCenter().getZ() + 0.5);
		});
		List<Graze> pale = wait(Graze.class, mansion, 1600);
		check(!pale.isEmpty() && pale.stream().allMatch(Graze::isPale), "Not all of them are pale");
		photographWild(pale.getFirst(), "wild-graze-pale");
	}

	private void waitAtMonument() {
		command("time set noon");
		BoundingBox monument = visit(ElementalHome.MONUMENT);
		List<Wave> waves = wait(Wave.class, monument, 2400);
		waves.forEach(wave -> check(onServer(level -> wave.isInWater()), "A wave out of the water"));
		check(!waves.isEmpty(), "All of them are gone again");
		photographWild(waves.getFirst(), "wild-wave");
	}

	/** Takes a picture of one that appeared by itself, from the most open side. */
	private void photographWild(Mob mob, String name) {
		command("effect give @p night_vision 60 0 true");
		server(level -> {
			mob.setNoAi(true);
			mob.setNoGravity(mob.isInWater());
			Vec3 middle = mob.position().add(0.0, 1.2, 0.0);
			Vec3 best = middle;

			for (int i = 0; i < 16; i++) {
				Vec3 way = Vec3.directionFromRotation(0.0F, i * 22.5F);

				for (double far = 1.0; far <= 4.0; far += 0.2) {
					Vec3 pos = middle.add(way.scale(far));

					if (!here().getBlockState(BlockPos.containing(pos)).getCollisionShape(here(), BlockPos.containing(pos)).isEmpty()) {
						break;
					}

					if (far > best.distanceTo(middle)) {
						best = pos;
					}
				}
			}

			float yaw = (float) Math.toDegrees(Math.atan2(-(best.x - mob.getX()), best.z - mob.getZ()));
			mob.snapTo(mob.getX(), mob.getY(), mob.getZ(), yaw, 0.0F);
			mob.setYHeadRot(yaw);
			mob.setYBodyRot(yaw);
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(best.x, best.y - player().getEyeHeight(), best.z);
		});
		context.waitTicks(20);
		lookAt(mob.position().add(0.0, 1.0, 0.0));
		context.waitTicks(10);
		photograph(name);
	}
}
