package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
			step("chestplate on others", this::photographOthers);
			step("chestplate with something on the head", this::photographHeads);
			step("chestplate with trims", this::photographTrims);
			step("chestplate on you", this::photographPlayer);
			step("walking in it", this::filmWalking);
			step("raising the arms in it", this::filmArms);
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
		arena("noon");
		BlockPos anvil = new BlockPos(0, FLOOR, 2);
		server(level -> {
			level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());
			ItemStack worn = chestplate();
			worn.setDamageValue(500);
			player().getInventory().setItem(9, worn);
			player().getInventory().setItem(10, new ItemStack(Mushrooms.TISSUE));
			player().getInventory().setItem(11, new ItemStack(Mushrooms.TISSUE, 4));
			player().setGameMode(GameType.SURVIVAL);
			player().giveExperienceLevels(10);
			player().teleportTo(0.5, FLOOR, 0.0);
		});
		int levels = onServer(level -> player().experienceLevel);
		context.waitTicks(10);
		lookAt(Vec3.atCenterOf(anvil));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		waitUntil(level -> player().containerMenu instanceof AnvilMenu, 20, "The anvil did not open");
		context.waitTicks(5);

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

	private void photographOthers() {
		arena("noon");
		server(level -> {
			dress(level, EntityTypes.ARMOR_STAND, -4.5, 5.0, 160.0F, chestplate());
			dress(level, EntityTypes.HUSK, -1.0, 5.0, 170.0F, chestplate());
			dress(level, EntityTypes.HUSK, 0.6, 5.0, 180.0F, chestplate()).setBaby(true);
			dress(level, EntityTypes.PIGLIN, 2.2, 5.0, 190.0F, chestplate());
			dress(level, EntityTypes.WITHER_SKELETON, 4.0, 5.0, 200.0F, chestplate());
			dress(level, EntityTypes.PIGLIN_BRUTE, 5.8, 5.0, 210.0F, chestplate());
		});
		command("summon armor_stand -2.8 " + FLOOR + " 5.0 {Small:1b,ShowArms:1b,Rotation:[170f,0f],equipment:{chest:{id:\"quality_of_life:spore_chestplate\"}}}");
		fly(0.6, FLOOR + 0.4, 0.0, 8.0F);
		photograph("shroom-chestplate-on-others");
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

	private void photographTrims() {
		arena("noon");
		int wearers = onServer(level -> {
			List<ItemStack> stacks = trimmed(level);

			for (int i = 0; i < stacks.size(); i++) {
				dress(level, EntityTypes.MANNEQUIN, -4.5 + (i % 6) * 2.0, 5.0 + (i / 6) * 3.0, 165.0F, stacks.get(i));
			}

			return stacks.size();
		});
		check(wearers >= 11, "Only " + wearers + " chestplates");
		fly(0.5, FLOOR + 2.4, -0.5, 18.0F);
		photograph("shroom-chestplate-trims");
		fly(-3.5, FLOOR + 0.2, 2.6, 8.0F);
		photograph("shroom-chestplate-trims-close");
	}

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
