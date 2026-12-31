package qualityoflife.test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.util.ARGB;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.client.shroom.TornLeatherTexture;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.Shrooms;

/** Wears the spore chestplate, looks at it from all sides, and gets hurt in it. */
public class SporeChestplatePlaythroughTest extends Playthrough {
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);
	/** The slot for chestplates in the inventory screen. */
	private static final int CHEST_SLOT = 6;

	/** What the chestplate gave the last time, apart from instant health. */
	private final Set<Holder<MobEffect>> effects = new HashSet<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("spore chestplate")) {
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
			step("chestplate items", this::photographItems);
			step("mushroom tissue", this::photographTissue);
			step("repairing it in an anvil", this::repair);
			step("chestplate in the inventory", this::photographInventory);
			step("chestplate from all sides", this::photographSides);
			step("chestplate on others", () -> photographOthers("shroom-chestplate-on-others", chestplate()));
			step("chestplate with something on the head", this::photographHeads);
			step("chestplate with trims", () -> photographTrims("shroom-chestplate-trims", false));
			step("broken chestplate items", this::photographBrokenItems);
			step("broken chestplate from all sides", this::photographBrokenSides);
			step("broken chestplate on others", () -> photographOthers("shroom-chestplate-broken-on-others", broken(chestplate())));
			step("broken chestplate on little ones", this::photographBrokenOnBabies);
			step("broken chestplate with thin and wide arms", this::photographBrokenArms);
			step("broken chestplate with trims", () -> photographTrims("shroom-chestplate-broken-trims", true));
			step("chestplate on you", this::photographPlayer);
			step("walking in it", this::filmWalking);
			step("raising the arms in it", this::filmArms);
			step("it breaks", this::filmBreaking);
			step("a broken one does not help", this::getHurtInABrokenOne);
			step("repairing a broken one", this::repairBroken);
			step("it helps below two hearts", this::filmFirstHelp);
			step("it helps below one heart", this::filmSecondHelp);
			step("it does not help again at once", this::comeBackDown);
			step("it saves nobody from a deadly hit", this::die);
			step("one hard hit", this::filmBoth);
		}

		finish();
	}

	private void arena(String time) {
		context.setScreen(() -> null);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		command("time set " + time);
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(10);
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR - 1) + " -15 15 " + (FLOOR - 1) + " 15 mycelium");
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 2) + " 15 stone");
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
			// Not enough to heal by itself.
			player().getFoodData().setFoodLevel(17);
		});
		context.waitTicks(10);
	}

	private void clearEntities() {
		server(level -> level.getEntitiesOfClass(Entity.class, ARENA.inflate(20.0), entity -> entity != player()).forEach(Entity::discard));
	}

	private static ItemStack chestplate() {
		return new ItemStack(Shrooms.SPORE_CHESTPLATE);
	}

	/** With only its last durability. */
	private static ItemStack broken(ItemStack stack) {
		stack.setDamageValue(stack.getMaxDamage() - 1);
		return stack;
	}

	/** One with each material, and each of them with another pattern. */
	private static List<ItemStack> trimmed(ServerLevel level) {
		List<Holder.Reference<TrimMaterial>> materials = level.registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL).listElements().toList();
		List<Holder.Reference<TrimPattern>> patterns = level.registryAccess().lookupOrThrow(Registries.TRIM_PATTERN).listElements().toList();
		List<ItemStack> stacks = new ArrayList<>();

		for (int i = 0; i < materials.size(); i++) {
			ItemStack stack = chestplate();
			stack.set(DataComponents.TRIM, new ArmorTrim(materials.get(i), patterns.get(i % patterns.size())));
			stacks.add(stack);
		}

		return stacks;
	}

	/** In survival mode, with the chestplate on, and with full health. */
	private void stand(double x, double z, float yaw, float pitch, CameraType camera) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR, z);
			player().setItemSlot(EquipmentSlot.CHEST, chestplate());
		});
		context.waitTicks(5);
		context.getInput().lookAt(yaw, pitch);
		context.runOnClient(client -> client.options.setCameraType(camera));
		context.waitTicks(10);
	}

	private void filmWithoutHud(String name, int ticks, int picturesPerTick) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, picturesPerTick);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private <T extends LivingEntity> T dress(ServerLevel level, EntityType<T> type, double x, double z, float yaw, ItemStack chestplate) {
		T wearer = spawn(level, type, new Vec3(x, FLOOR, z), yaw);
		wearer.setItemSlot(EquipmentSlot.CHEST, chestplate);

		if (wearer instanceof Mob mob) {
			mob.setNoAi(true);
			mob.setPersistenceRequired();
			mob.setBaby(false);
		}

		if (wearer instanceof AbstractPiglin piglin) {
			piglin.setImmuneToZombification(true);
		}

		if (wearer instanceof ArmorStand stand) {
			stand.setShowArms(true);
		}

		return wearer;
	}

	// What it looks like

	private void photographItems() {
		arena("noon");
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			container.setItem(1, new ItemStack(Items.LEATHER_CHESTPLATE));
			container.setItem(2, new ItemStack(Items.IRON_CHESTPLATE));
			container.setItem(3, new ItemStack(Items.DIAMOND_CHESTPLATE));
			container.setItem(4, chestplate());
			container.setItem(5, new ItemStack(Items.NETHERITE_CHESTPLATE));
			container.setItem(6, new ItemStack(Mushrooms.TISSUE));
			List<ItemStack> trimmed = trimmed(level);

			for (int i = 0; i < Math.min(trimmed.size(), 18); i++) {
				container.setItem(9 + i, trimmed.get(i));
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("From the shroomlord")));
		});
		context.waitTicks(10);
		photographWithHud("shroom-chestplate-items");
		// As long as the server thinks that the chest is open, it does not tell the client what they wear.
		server(level -> player().closeContainer());
		context.waitTicks(3);
	}

	/** Everybody should see at a glance what it is, although it lies among all the things that look a bit like it. */
	private void photographTissue() {
		arena("noon");
		List<Item> items = new ArrayList<>(Mushrooms.SPORES.values());
		items.add(Mushrooms.TISSUE);
		items.addAll(Mushrooms.SPORE_BALLS.values());
		items.addAll(Mushrooms.CAPS.values());
		items.addAll(List.of(Mushrooms.TISSUE, Items.RED_MUSHROOM, Items.BROWN_MUSHROOM, Items.CRIMSON_FUNGUS, Items.NETHER_WART));
		items.addAll(List.of(Items.ROTTEN_FLESH, Items.LEATHER, Items.BEEF, Items.PORKCHOP, Mushrooms.TISSUE, Items.SPIDER_EYE, Items.APPLE, Items.NETHERITE_SCRAP, Shrooms.SPORE_CHESTPLATE));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < items.size(); i++) {
				ItemStack stack = new ItemStack(items.get(i));
				// The number should not hide it either.
				stack.setCount(i > 18 && stack.is(Mushrooms.TISSUE) ? 64 : 1);
				container.setItem(i, stack);
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("From the mushlings")));
		});
		context.waitTicks(10);
		pointAway();
		photographWithHud("shroom-chestplate-tissue-items");
		pointAt(items.indexOf(Mushrooms.TISSUE));
		photographWithHud("shroom-chestplate-tissue-tooltip");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** In survival mode and with real clicks, first with one piece and then with four more. */
	private void repair() {
		ItemStack worn = chestplate();
		worn.setDamageValue(500);
		openAnvil(worn, new ItemStack(Mushrooms.TISSUE), new ItemStack(Mushrooms.TISSUE, 4));
		int levels = onServer(level -> player().experienceLevel);

		// After the three slots of the anvil come the three rows of the inventory.
		click(3);
		click(AnvilMenu.INPUT_SLOT);
		click(4);
		click(AnvilMenu.ADDITIONAL_SLOT);
		pointAway();
		photographWithHud("shroom-chestplate-anvil-with-one-piece");
		check(damageOf(AnvilMenu.RESULT_SLOT) == 500 - 592 / 4, "One piece leaves a damage of " + damageOf(AnvilMenu.RESULT_SLOT));
		click(5);
		click(AnvilMenu.ADDITIONAL_SLOT);
		pointAway();
		photographWithHud("shroom-chestplate-anvil-with-five-pieces");
		pointAt(AnvilMenu.RESULT_SLOT);
		photographWithHud("shroom-chestplate-anvil-result");
		check(damageOf(AnvilMenu.RESULT_SLOT) == 0, "Five pieces leave a damage of " + damageOf(AnvilMenu.RESULT_SLOT));
		click(AnvilMenu.RESULT_SLOT);
		click(3);
		pointAway();
		photographWithHud("shroom-chestplate-repaired");
		check(damageOf(3) == 0, "It was not taken out of the anvil");
		int left = onServer(level -> player().containerMenu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().getCount());
		check(left == 1, left + " pieces are left, but four should be enough");
		int cost = levels - onServer(level -> player().experienceLevel);
		check(cost == 4, "It cost " + cost + " levels");
		closeAnvil();
	}

	/** Puts these things into the first row of the inventory, and clicks on an anvil. */
	private void openAnvil(ItemStack... things) {
		arena("noon");
		BlockPos anvil = new BlockPos(0, FLOOR, 2);
		server(level -> {
			level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());

			for (int i = 0; i < things.length; i++) {
				player().getInventory().setItem(9 + i, things[i]);
			}

			player().setGameMode(GameType.SURVIVAL);
			player().giveExperienceLevels(10);
			player().teleportTo(0.5, FLOOR, 0.0);
		});
		context.waitTicks(10);
		lookAt(Vec3.atCenterOf(anvil));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		waitUntil(level -> player().containerMenu instanceof AnvilMenu, 20, "The anvil did not open");
		context.waitTicks(5);
	}

	private void closeAnvil() {
		context.setScreen(() -> null);
		server(level -> {
			player().closeContainer();
			player().giveExperienceLevels(-player().experienceLevel);
		});
		context.waitTicks(3);
	}

	/** Of the chestplate in this slot, or -1 if there is none. */
	private int damageOf(int slot) {
		return onServer(level -> {
			ItemStack stack = player().containerMenu.getSlot(slot).getItem();
			return stack.is(Shrooms.SPORE_CHESTPLATE) ? stack.getDamageValue() : -1;
		});
	}

	private void click(int slot) {
		pointAt(slot);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	/** Moves the mouse to a slot of the open screen. */
	private void pointAt(int index) {
		double[] position = context.computeOnClient(client -> {
			Slot slot = client.player.containerMenu.getSlot(index);
			int height = client.player.containerMenu instanceof ChestMenu chest ? 114 + chest.getRowCount() * 18 : 166;
			int left = (client.getWindow().getGuiScaledWidth() - 176) / 2;
			int top = (client.getWindow().getGuiScaledHeight() - height) / 2;
			int scale = client.getWindow().getGuiScale();
			return new double[] {(left + slot.x + 8.5) * scale, (top + slot.y + 8.5) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
	}

	/** Or a tooltip would be in the picture. */
	private void pointAway() {
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
	}

	private void photographInventory() {
		arena("noon");
		stand(0.5, 0.5, 0.0F, 0.0F, CameraType.FIRST_PERSON);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof InventoryMenu), "The inventory did not open");
		check(onServer(level -> player().containerMenu.getSlot(CHEST_SLOT).getItem().is(Shrooms.SPORE_CHESTPLATE)), "It is in another slot");
		pointAway();
		photographWithHud("shroom-chestplate-inventory");
		pointAt(CHEST_SLOT);
		photographWithHud("shroom-chestplate-tooltip");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** On people who stand still, so that one can walk around them. */
	private void photographSides() {
		for (String time : List.of("noon", "midnight")) {
			arena(time);
			server(level -> {
				for (int i = 0; i < 5; i++) {
					// From the front, half from the side, from the side, half from behind, and from behind.
					dress(level, EntityTypes.MANNEQUIN, -3.5 + i * 2.0, 5.0, 180.0F - i * 45.0F, chestplate());
				}
			});
			fly(0.5, FLOOR + 0.3, 0.2, 8.0F);
			photograph("shroom-chestplate-all-sides-at-" + time);
			// Close to the first one, from a bit above, and to the last one.
			fly(-3.2, FLOOR + 0.1, 3.2, 14.0F);
			photograph("shroom-chestplate-close-at-" + time);
			fly(4.5, FLOOR + 0.1, 3.2, 14.0F);
			photograph("shroom-chestplate-back-at-" + time);
		}

		// The heart swells once in this time.
		fly(-3.2, FLOOR + 0.1, 3.2, 14.0F);
		filmWithoutHud("shroom-chestplate-heart-at-midnight", 50, 1);
	}

	private void photographOthers(String name, ItemStack chestplate) {
		arena("noon");
		server(level -> {
			dress(level, EntityTypes.ARMOR_STAND, -4.5, 5.0, 160.0F, chestplate.copy());
			dress(level, EntityTypes.HUSK, -1.0, 5.0, 170.0F, chestplate.copy());
			dress(level, EntityTypes.HUSK, 0.6, 5.0, 180.0F, chestplate.copy()).setBaby(true);
			dress(level, EntityTypes.PIGLIN, 2.2, 5.0, 190.0F, chestplate.copy());
			dress(level, EntityTypes.WITHER_SKELETON, 4.0, 5.0, 200.0F, chestplate.copy());
			dress(level, EntityTypes.PIGLIN_BRUTE, 5.8, 5.0, 210.0F, chestplate.copy());
		});
		command("summon armor_stand -2.8 " + FLOOR + " 5.0 {Small:1b,ShowArms:1b,Rotation:[170f,0f],equipment:{chest:" + inCommand(chestplate) + "}}");
		fly(0.6, FLOOR + 0.4, 0.0, 8.0F);
		photograph(name);
	}

	private static String inCommand(ItemStack chestplate) {
		return "{id:\"quality_of_life:spore_chestplate\",components:{\"minecraft:damage\":" + chestplate.getDamageValue() + "}}";
	}

	/** Nothing that one wears on the head may cut into the mushrooms on the shoulder, also when the head is turned. The last one has thin arms. */
	private void photographHeads() {
		arena("noon");
		server(level -> {
			for (int i = 0; i < 4; i++) {
				LivingEntity wearer = dress(level, EntityTypes.MANNEQUIN, -3.5 + i * 2.0, 5.0, 210.0F, chestplate());
				wearer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(i < 2 ? Items.NETHERITE_HELMET : Mushrooms.CAPS.get(MushroomType.RED)));
				wearer.setYHeadRot(i % 2 == 0 ? 210.0F : 165.0F);
			}
		});
		command("summon mannequin 4.5 " + FLOOR + " 5.0 {profile:{model:\"slim\"},Rotation:[210f,0f],equipment:{chest:{id:\"quality_of_life:spore_chestplate\"}}}");
		fly(0.5, FLOOR + 0.3, 0.2, 8.0F);
		photograph("shroom-chestplate-with-something-on-the-head");
		fly(-2.5, FLOOR + 0.6, 2.6, 14.0F);
		photograph("shroom-chestplate-with-a-helmet-close");
		fly(1.5, FLOOR + 0.6, 2.6, 14.0F);
		photograph("shroom-chestplate-with-a-mushroom-cap-close");
		fly(4.5, FLOOR + 0.6, 2.6, 14.0F);
		photograph("shroom-chestplate-with-thin-arms-close");
	}

	private void photographTrims(String name, boolean isBroken) {
		arena("noon");
		int wearers = onServer(level -> {
			List<ItemStack> stacks = trimmed(level);

			if (isBroken) {
				stacks.forEach(SporeChestplatePlaythroughTest::broken);
			}

			for (int i = 0; i < stacks.size(); i++) {
				dress(level, EntityTypes.MANNEQUIN, -4.5 + (i % 6) * 2.0, 5.0 + (i / 6) * 3.0, 165.0F, stacks.get(i));
			}

			return stacks.size();
		});
		check(wearers >= 11, "Only " + wearers + " chestplates");
		fly(0.5, FLOOR + 2.4, -0.5, 18.0F);
		photograph(name);
		fly(-3.5, FLOOR + 0.2, 2.6, 8.0F);
		photograph(name + "-close");
	}

	// What it looks like when it is broken

	/** Each broken one lies below a whole one with the same trim. */
	private void photographBrokenItems() {
		arena("noon");
		server(level -> {
			SimpleContainer container = new SimpleContainer(54);
			container.setItem(2, new ItemStack(Items.IRON_CHESTPLATE));
			container.setItem(3, chestplate());
			container.setItem(4, broken(chestplate()));
			container.setItem(5, new ItemStack(Items.NETHERITE_CHESTPLATE));
			container.setItem(6, broken(new ItemStack(Items.ELYTRA)));
			List<ItemStack> trimmed = trimmed(level);

			for (int i = 0; i < Math.min(trimmed.size(), 18); i++) {
				// The third and fourth row, and then the last two.
				int slot = 18 + i / 9 * 18 + i % 9;
				container.setItem(slot, trimmed.get(i));
				container.setItem(slot + 9, broken(trimmed.get(i).copy()));
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.sixRows(id, inventory, container), Component.literal("Whole and broken")));
		});
		context.waitTicks(10);
		pointAway();
		photographWithHud("shroom-chestplate-broken-items");
		pointAt(4);
		photographWithHud("shroom-chestplate-broken-tooltip");
		pointAt(28);
		photographWithHud("shroom-chestplate-broken-tooltip-with-a-trim");
		context.setScreen(() -> null);
		server(level -> player().closeContainer());
		context.waitTicks(3);
	}

	/** First only broken ones, turned like the whole ones above. Then a whole one and a broken one next to each other, from the front, the side and behind. */
	private void photographBrokenSides() {
		for (String time : List.of("noon", "midnight")) {
			arena(time);
			server(level -> {
				for (int i = 0; i < 5; i++) {
					dress(level, EntityTypes.MANNEQUIN, -3.5 + i * 2.0, 5.0, 180.0F - i * 45.0F, broken(chestplate()));
				}
			});
			fly(0.5, FLOOR + 0.3, 0.2, 8.0F);
			photograph("shroom-chestplate-broken-all-sides-at-" + time);

			arena(time);
			List<String> sides = List.of("front", "side", "back");
			server(level -> {
				for (int i = 0; i < sides.size(); i++) {
					dress(level, EntityTypes.MANNEQUIN, -5.0 + i * 5.0, 5.0, 180.0F - i * 90.0F, chestplate());
					dress(level, EntityTypes.MANNEQUIN, -3.4 + i * 5.0, 5.0, 180.0F - i * 90.0F, broken(chestplate()));
				}
			});

			for (int i = 0; i < sides.size(); i++) {
				fly(-4.2 + i * 5.0, FLOOR + 0.1, 2.9, 10.0F);
				photograph("shroom-chestplate-whole-and-broken-" + sides.get(i) + "-at-" + time);
			}
		}
	}

	/** Each time a whole one, a broken one, and a broken one with a trim. Their picture is made from the one of the game when the client starts. */
	private void photographBrokenOnBabies() throws IOException {
		check(context.computeOnClient(client -> client.getTextureManager().getTexture(TornLeatherTexture.LOCATION)) instanceof TornLeatherTexture, "They wear another picture");
		int[] pixels = context.computeOnClient(client -> {
			try (TextureContents leather = TextureContents.load(client.getResourceManager(), TornLeatherTexture.LEATHER);
					TextureContents torn = new TornLeatherTexture().loadContents(client.getResourceManager())) {
				return new int[] {visiblePixels(leather), visiblePixels(torn)};
			}
		});
		check(pixels[1] < pixels[0] * 0.9 && pixels[1] > pixels[0] * 0.5, "Of " + pixels[0] + " pixels there are " + pixels[1] + " left");

		for (String side : List.of("front", "back")) {
			arena("noon");
			server(level -> {
				List<ItemStack> chestplates = List.of(chestplate(), broken(chestplate()), broken(trimmed(level).getFirst()));

				for (int i = 0; i < chestplates.size(); i++) {
					dress(level, EntityTypes.HUSK, -0.6 + i * 1.1, 5.0, side.equals("front") ? 180.0F : 0.0F, chestplates.get(i)).setBaby(true);
				}
			});
			fly(0.5, FLOOR + 0.1, 3.0, 28.0F);
			photograph("shroom-chestplate-broken-on-little-ones-" + side);
		}
	}

	private static int visiblePixels(TextureContents picture) {
		return (int) Arrays.stream(picture.image().getPixels()).filter(color -> ARGB.alpha(color) > 0).count();
	}

	/** Thin arms, wide ones, and one can look into the empty one through its holes. */
	private void photographBrokenArms() {
		arena("noon");
		String equipment = ",Rotation:[200f,0f],equipment:{chest:" + inCommand(broken(chestplate())) + "}}";
		command("summon mannequin -1.5 " + FLOOR + " 5.0 {profile:{model:\"slim\"}" + equipment);
		command("summon mannequin 0.5 " + FLOOR + " 5.0 {profile:{model:\"wide\"}" + equipment);
		command("summon armor_stand 2.5 " + FLOOR + " 5.0 {ShowArms:1b" + equipment);
		fly(0.5, FLOOR + 0.1, 2.0, 10.0F);
		photograph("shroom-chestplate-broken-with-thin-and-wide-arms");
		fly(2.5, FLOOR + 0.6, 3.4, 16.0F);
		photograph("shroom-chestplate-broken-on-an-armor-stand-close");
	}

	/** In survival mode, by a hit that armor helps against. */
	private void filmBreaking() {
		arena("noon");
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_FRONT);
		int before = onServer(level -> {
			ItemStack chestplate = player().getItemBySlot(EquipmentSlot.CHEST);
			chestplate.setDamageValue(chestplate.getMaxDamage() - 3);
			return timesBroken();
		});
		context.waitTicks(5);
		check(onServer(level -> player().getArmorValue()) == 7, "It protects like " + onServer(level -> player().getArmorValue()) + " before it breaks");
		AtomicInteger tick = new AtomicInteger();
		// Two hits, and only the first one breaks it.
		film("shroom-chestplate-breaks", 45, 1, level -> {
			int now = tick.incrementAndGet();

			if (now == 8 || now == 30) {
				player().hurtServer(level, level.damageSources().cactus(), 8.0F);
			}

			return false;
		});
		int breaks = onServer(level -> timesBroken()) - before;
		check(breaks == 1, "It broke " + breaks + " times");
		check(onServer(level -> BrokenItems.isBroken(player().getItemBySlot(EquipmentSlot.CHEST))), "It is not worn any more, or not broken");
		check(onServer(level -> player().getArmorValue()) == 0, "It still protects like " + onServer(level -> player().getArmorValue()));

		photographWithHud("shroom-chestplate-broken-on-you");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(3);
		photographWithHud("shroom-chestplate-broken-on-you-from-behind");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		pointAt(CHEST_SLOT);
		photographWithHud("shroom-chestplate-broken-inventory");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private int timesBroken() {
		return player().getStats().getValue(Stats.ITEM_BROKEN, Shrooms.SPORE_CHESTPLATE);
	}

	/** Comes before all that helps, so both steps would be ready. */
	private void getHurtInABrokenOne() {
		arena("noon");
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_FRONT);
		server(level -> broken(player().getItemBySlot(EquipmentSlot.CHEST)));
		int helps = hit(19.0F, 1.0F, "shroom-chestplate-broken-does-not-help", 20);
		check(helps == 0, "It helped " + helps + " times, although it is broken");
	}

	/** With real clicks, one piece of tissue, and a trim that has to stay. Then it is worn again. */
	private void repairBroken() {
		ItemStack chestplate = onServer(level -> broken(trimmed(level).getFirst()));
		openAnvil(chestplate, new ItemStack(Mushrooms.TISSUE));
		click(3);
		click(AnvilMenu.INPUT_SLOT);
		click(4);
		click(AnvilMenu.ADDITIONAL_SLOT);
		pointAway();
		photographWithHud("shroom-chestplate-broken-in-the-anvil");
		check(damageOf(AnvilMenu.RESULT_SLOT) == 591 - 592 / 4, "One piece leaves a damage of " + damageOf(AnvilMenu.RESULT_SLOT));
		click(AnvilMenu.RESULT_SLOT);
		click(3);
		pointAt(3);
		photographWithHud("shroom-chestplate-broken-and-repaired");
		check(damageOf(3) == 591 - 592 / 4, "It was not taken out of the anvil");
		closeAnvil();

		server(level -> {
			player().setItemSlot(EquipmentSlot.CHEST, player().getInventory().removeItemNoUpdate(9));
			// Far enough from the anvil for the camera.
			player().teleportTo(0.5, FLOOR, -8.0);
		});
		context.getInput().lookAt(0.0F, 8.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(10);
		photographWithHud("shroom-chestplate-repaired-on-you");
		check(onServer(level -> player().getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.TRIM) && player().getArmorValue() == 7), "It lost its trim, or protects like " + onServer(level -> player().getArmorValue()));
	}

	// On the player

	private void photographPlayer() {
		for (String time : List.of("noon", "midnight")) {
			arena(time);
			stand(0.5, 0.5, 0.0F, 10.0F, CameraType.FIRST_PERSON);
			// Nothing may be in front of the eyes.
			photographWithHud("shroom-chestplate-through-your-eyes-at-" + time);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(3);
			photographWithHud("shroom-chestplate-on-you-from-behind-at-" + time);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(3);
			photographWithHud("shroom-chestplate-on-you-at-" + time);
			context.getInput().holdShift();
			context.waitTicks(8);
			photographWithHud("shroom-chestplate-on-you-sneaking-at-" + time);
			context.getInput().releaseShift();
			context.waitTicks(5);
		}
	}

	private void filmWalking() {
		arena("noon");

		for (CameraType camera : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
			stand(0.5, -10.0, 0.0F, 8.0F, camera);
			context.getInput().holdKey(options -> options.keyUp);
			filmWithoutHud("shroom-chestplate-walking-" + (camera == CameraType.THIRD_PERSON_FRONT ? "front" : "back"), 40, 1);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(5);
		}

		check(onServer(level -> player().getZ()) > -5.0, "The player did not walk");
	}

	/** The caps have to stay on the shoulders. */
	private void filmArms() {
		arena("noon");
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_FRONT);
		server(level -> {
			player().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			player().getInventory().setItem(20, new ItemStack(Items.ARROW, 16));
		});
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUse);
		filmWithoutHud("shroom-chestplate-aiming", 25, 1);
		boolean isAiming = onServer(level -> player().isUsingItem());
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(5);

		// Digging, seen from behind and above.
		server(level -> player().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY));
		context.getInput().lookAt(0.0F, 45.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyAttack);
		filmWithoutHud("shroom-chestplate-digging", 25, 1);
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(5);
		check(isAiming, "The player did not draw the bow");
	}

	// What it does

	/**
	 * Hits the player with something that goes through armor, and films it.
	 *
	 * @return how often it helped. Instant health leaves no effect, but it heals two hearts, more than the others can in this time.
	 */
	private int hit(float damage, float left, String film, int ticks) {
		server(level -> {
			player().removeAllEffects();
			// Otherwise the golden hearts would only be gone with the next tick, and would take a part of the damage.
			player().setAbsorptionAmount(0.0F);
			player().setHealth(left + damage);
			player().hurtServer(level, level.damageSources().magic(), damage);
			check(player().getHealth() == left, "The hit left " + player().getHealth() + " health");
		});
		effects.clear();
		AtomicBoolean isHealed = new AtomicBoolean();
		// Looked at while it is filmed, because the effects are short, and saving the pictures takes some time too.
		film(film, ticks, 1, level -> {
			player().getActiveEffects().forEach(effect -> effects.add(effect.getEffect()));
			isHealed.compareAndSet(false, player().getHealth() >= left + 3.9F);
			return false;
		});
		System.out.println("PLAYTHROUGH measured: a hit that left " + left + " health gave " + effects.stream().map(Holder::getRegisteredName).toList() + (isHealed.get() ? " and instant health" : ""));
		return effects.size() + (isHealed.get() ? 1 : 0);
	}

	private void filmFirstHelp() {
		arena("noon");
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_FRONT);
		int helps = hit(17.0F, 3.0F, "shroom-chestplate-helps-below-two-hearts", 40);
		check(helps == 1, "It helped " + helps + " times");
	}

	/** Right after the first one, and seen from behind. */
	private void filmSecondHelp() {
		Set<Holder<MobEffect>> first = Set.copyOf(effects);
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_BACK);
		int helps = hit(2.0F, 1.0F, "shroom-chestplate-helps-below-one-heart", 40);
		check(helps == 1, "It helped " + helps + " times");
		check(effects.stream().noneMatch(first::contains), "It helped in the same way as before");
	}

	private void comeBackDown() {
		server(level -> player().setHealth(20.0F));
		context.waitTicks(10);
		int helps = hit(19.0F, 1.0F, "shroom-chestplate-does-not-help-again", 20);
		check(helps == 0, "It helped " + helps + " times, although it was not even a minute");
	}

	private void die() {
		server(level -> {
			player().removeAllEffects();
			player().setHealth(20.0F);
		});
		context.waitTicks(15);
		server(level -> player().hurtServer(level, level.damageSources().magic(), 1000.0F));
		context.waitTicks(10);
		boolean isDead = onServer(level -> player().isDeadOrDying());
		photographWithHud("shroom-chestplate-is-no-totem");
		context.runOnClient(client -> {
			if (client.player.isDeadOrDying()) {
				client.player.respawn();
			}
		});
		context.waitTicks(20);
		context.setScreen(() -> null);
		context.waitTicks(5);
		check(isDead, "It saved the player");
		check(onServer(level -> player().isAlive()), "The player did not come back");
	}

	/** After dying it is ready again. This time both at once, through the player's own eyes and then from outside. */
	private void filmBoth() {
		arena("midnight");
		stand(0.5, 0.5, 0.0F, 0.0F, CameraType.FIRST_PERSON);
		int helps = hit(19.0F, 1.0F, "shroom-chestplate-helps-through-your-eyes", 50);
		check(helps == 2, "It helped " + helps + " times");

		// Once more, and everybody who dies starts fresh.
		die();
		arena("midnight");
		stand(0.5, 0.5, 0.0F, 8.0F, CameraType.THIRD_PERSON_FRONT);
		helps = hit(19.0F, 1.0F, "shroom-chestplate-helps-twice-at-night", 40);
		check(helps == 2, "From outside it helped " + helps + " times");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}
}
