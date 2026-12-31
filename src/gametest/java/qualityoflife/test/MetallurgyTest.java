package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.Elementals;
import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.AlloyLook;
import qualityoflife.metallurgy.Metallurgy;

public class MetallurgyTest {
	/** What belongs around the totem: above, left, right and below. */
	private static final List<Item> AETHER_RODS = List.of(Items.BREEZE_ROD, Items.BLAZE_ROD, Elementals.WAVE_ROD, Elementals.GRAZE_ROD);

	@GameTest
	public void craftsSpeedMaterials(GameTestHelper helper) {
		Map.of(
				Items.COPPER_INGOT, Metallurgy.SPEED_COPPER_INGOT,
				Items.IRON_INGOT, Metallurgy.SPEED_IRON_INGOT,
				Items.GOLD_INGOT, Metallurgy.SPEED_GOLD_INGOT,
				Items.DIAMOND, Metallurgy.SPEED_DIAMOND,
				Items.NETHERITE_INGOT, Metallurgy.SPEED_NETHERITE_INGOT
		).forEach((base, speed) -> {
			ItemStack result = craft(helper, new ItemStack(Items.BREEZE_ROD), new ItemStack(Items.BONE), new ItemStack(base));
			helper.assertTrue(result.is(speed), "Wrong result for " + base + ": " + result);
		});
		helper.succeed();
	}

	@GameTest
	public void everyArmorPieceCanBecomeSwift(GameTestHelper helper) {
		assertFitsMatchingArmor(helper, Alloy.SWIFT, Metallurgy.SPEED_COPPER_INGOT, Metallurgy.SPEED_IRON_INGOT,
				Metallurgy.SPEED_GOLD_INGOT, Metallurgy.SPEED_DIAMOND, Metallurgy.SPEED_NETHERITE_INGOT);
	}

	@GameTest
	public void everyArmorPieceCanBecomeAether(GameTestHelper helper) {
		assertFitsMatchingArmor(helper, Alloy.AETHER, Metallurgy.AETHER_COPPER_INGOT, Metallurgy.AETHER_IRON_INGOT,
				Metallurgy.AETHER_GOLD_INGOT, Metallurgy.AETHER_DIAMOND, Metallurgy.AETHER_NETHERITE_INGOT);
	}

	private static void assertFitsMatchingArmor(GameTestHelper helper, Alloy alloy, Item copper, Item iron, Item gold, Item diamond, Item netherite) {
		Map.of(
				copper, List.of(Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS),
				iron, List.of(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.TURTLE_HELMET),
				gold, List.of(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS),
				diamond, List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS),
				netherite, List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS)
		).forEach((ingot, pieces) -> pieces.forEach(piece -> {
			ItemStack result = craft(helper, new ItemStack(piece), new ItemStack(ingot));
			helper.assertTrue(result.is(piece) && result.get(Metallurgy.ALLOY) == alloy, "Wrong result for " + piece + ": " + result);
			ItemStack refreshed = AlloyLook.refresh(result.copy());
			helper.assertTrue(ItemStack.isSameItemSameComponents(result, refreshed), "Recipe look differs from AlloyLook for " + piece);
			assertKeepsProperties(helper, piece, result);
			helper.assertTrue(craft(helper, result, new ItemStack(ingot)).isEmpty(), "Armor should not accept the same alloy twice");
		}));
		helper.succeed();
	}

	/** A totem, one of each rod, and four potions that heal, in any mix. */
	@GameTest
	public void craftsLiquidAetherFromAnyHealingPotions(GameTestHelper helper) {
		List<ItemStack> healing = Stream.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION)
				.flatMap(bottle -> Stream.of(Potions.HEALING, Potions.STRONG_HEALING, Potions.REGENERATION, Potions.LONG_REGENERATION, Potions.STRONG_REGENERATION)
						.map(potion -> PotionContents.createItemStack(bottle, potion)))
				.toList();

		for (int i = 0; i < healing.size(); i++) {
			List<ItemStack> potions = List.of(healing.get(i), healing.get((i + 1) % healing.size()), healing.get((i + 4) % healing.size()), healing.get((i + 8) % healing.size()));
			ItemStack made = craftAether(helper, potions, AETHER_RODS);
			helper.assertTrue(made.is(Metallurgy.LIQUID_AETHER) && made.getCount() == 1, "Should craft from " + potions + ", but gave " + made);
			helper.assertTrue(craftAether(helper, Collections.nCopies(4, healing.get(i)), AETHER_RODS).is(Metallurgy.LIQUID_AETHER), "Should craft from four " + healing.get(i));
		}

		List<Item> mirrored = List.of(Items.BREEZE_ROD, Elementals.WAVE_ROD, Items.BLAZE_ROD, Elementals.GRAZE_ROD);
		List<ItemStack> potions = Collections.nCopies(4, healing.getFirst());
		helper.assertTrue(craftAether(helper, potions, mirrored).is(Metallurgy.LIQUID_AETHER), "Left and right should not matter");

		for (int i = 0; i < 4; i++) {
			for (ItemStack wrong : List.of(ItemStack.EMPTY, PotionContents.createItemStack(Items.POTION, Potions.WATER), PotionContents.createItemStack(Items.POTION, Potions.POISON))) {
				List<ItemStack> three = new ArrayList<>(potions);
				three.set(i, wrong);
				helper.assertTrue(craftAether(helper, three, AETHER_RODS).isEmpty(), "Three potions and " + wrong + " should not be enough");
			}

			for (Item wrong : List.of(Items.AIR, Items.STICK, AETHER_RODS.get((i + 1) % 4))) {
				List<Item> three = new ArrayList<>(AETHER_RODS);
				three.set(i, wrong);
				helper.assertTrue(craftAether(helper, potions, three).isEmpty(), "Three rods and " + wrong + " should not be enough");
			}
		}

		ItemStack diamond = new ItemStack(Items.DIAMOND);
		ItemStack wart = new ItemStack(Items.NETHER_WART);
		helper.assertTrue(craft(helper, CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, healing.getFirst(), ItemStack.EMPTY,
				diamond, new ItemStack(Items.TOTEM_OF_UNDYING), diamond, wart, healing.getFirst(), wart))).isEmpty(), "The old recipe should be gone");
		helper.succeed();
	}

	private static ItemStack craftAether(GameTestHelper helper, List<ItemStack> potions, List<Item> rods) {
		List<ItemStack> sides = rods.stream().map(rod -> rod == Items.AIR ? ItemStack.EMPTY : new ItemStack(rod)).toList();
		return craft(helper, CraftingInput.of(3, 3, List.of(
				potions.get(0), sides.get(0), potions.get(1),
				sides.get(1), new ItemStack(Items.TOTEM_OF_UNDYING), sides.get(2),
				potions.get(2), sides.get(3), potions.get(3))));
	}

	/** A click on the recipe in the recipe book must not put water or another potion into a corner. */
	@GameTest
	public void recipeBookFindsTheRightPotions(GameTestHelper helper) {
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 2.0, 1.5), ItemStack.EMPTY);
		var recipe = helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("liquid_aether"))).orElseThrow();
		List<ItemStack> wrong = List.of(PotionContents.createItemStack(Items.POTION, Potions.WATER), PotionContents.createItemStack(Items.POTION, Potions.FIRE_RESISTANCE),
				PotionContents.createItemStack(Items.SPLASH_POTION, Potions.POISON), PotionContents.createItemStack(Items.LINGERING_POTION, Potions.WATER));
		List<ItemStack> right = List.of(PotionContents.createItemStack(Items.POTION, Potions.HEALING), PotionContents.createItemStack(Items.POTION, Potions.STRONG_REGENERATION),
				PotionContents.createItemStack(Items.POTION, Potions.REGENERATION), PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING));
		Inventory inventory = player.getInventory();

		for (int potions = 4; potions >= 3; potions--) {
			inventory.clearContent();
			int slot = 0;

			for (ItemStack stack : wrong) {
				inventory.setItem(slot++, stack.copy());
			}

			for (ItemStack stack : right.subList(0, potions)) {
				inventory.setItem(slot++, stack.copy());
			}

			inventory.setItem(slot++, new ItemStack(Items.TOTEM_OF_UNDYING));

			for (Item rod : AETHER_RODS) {
				inventory.setItem(slot++, new ItemStack(rod));
			}

			CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1))));
			RecipeBookMenu.PostPlaceAction action = menu.handlePlacement(false, false, recipe, helper.getLevel(), inventory);
			ItemStack made = menu.getResultSlot().getItem();
			// Then the recipe is shown in the table, and nothing lies in it.
			helper.assertTrue((action == RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE) == (potions < 4), "With " + potions + " right potions: " + action);
			helper.assertTrue(made.is(Metallurgy.LIQUID_AETHER) == (potions == 4), "With " + potions + " right potions the table offers " + made + " from " + menu.getInputGridSlots().stream().map(Slot::getItem).toList());

			for (int i = 0; i < wrong.size(); i++) {
				helper.assertTrue(ItemStack.isSameItemSameComponents(inventory.getItem(i), wrong.get(i)), wrong.get(i) + " was used");
			}
		}

		player.discard();
		helper.succeed();
	}

	@GameTest
	public void craftsAetherMaterials(GameTestHelper helper) {
		Map.of(
				Items.COPPER_INGOT, Metallurgy.AETHER_COPPER_INGOT,
				Items.IRON_INGOT, Metallurgy.AETHER_IRON_INGOT,
				Items.GOLD_INGOT, Metallurgy.AETHER_GOLD_INGOT,
				Items.DIAMOND, Metallurgy.AETHER_DIAMOND,
				Items.NETHERITE_INGOT, Metallurgy.AETHER_NETHERITE_INGOT
		).forEach((base, aether) -> {
			ItemStack result = craft(helper, new ItemStack(Metallurgy.LIQUID_AETHER), new ItemStack(base));
			helper.assertTrue(result.is(aether), "Wrong result for " + base + ": " + result);
		});
		helper.succeed();
	}

	@GameTest
	public void aetherChestplateAddsHealth(GameTestHelper helper) {
		assertMaxHealth(helper, 25, withAlloy(Items.IRON_CHESTPLATE, Alloy.AETHER));
	}

	@GameTest
	public void twoOtherAetherPiecesAddHealth(GameTestHelper helper) {
		assertMaxHealth(helper, 25, withAlloy(Items.IRON_HELMET, Alloy.AETHER), withAlloy(Items.DIAMOND_LEGGINGS, Alloy.AETHER));
	}

	@GameTest
	public void oneOtherAetherPieceDoesNothing(GameTestHelper helper) {
		assertMaxHealth(helper, 20, withAlloy(Items.IRON_BOOTS, Alloy.AETHER));
	}

	/** Leaving the game and coming back, or coming home from the End, must not cost the extra hearts. */
	@GameTest
	public void aetherHeartsAreSaved(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemSlot(EquipmentSlot.CHEST, withAlloy(Items.IRON_CHESTPLATE, Alloy.AETHER));
		helper.runAfterDelay(5, () -> {
			player.setHealth(25);
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
			player.saveWithoutId(output);
			ServerPlayer loaded = helper.makeMockServerPlayerInLevel();
			loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
			helper.assertTrue(loaded.getHealth() == 25, "After loading the health is " + loaded.getHealth());
			ServerPlayer fromTheEnd = helper.makeMockServerPlayerInLevel();
			fromTheEnd.restoreFrom(player, true);
			helper.assertTrue(fromTheEnd.getHealth() == 25, "After the End the health is " + fromTheEnd.getHealth());

			// Two ticks later, they still have it once and not twice, and without the armor it goes away.
			helper.runAfterDelay(2, () -> {
				helper.assertTrue(loaded.getMaxHealth() == 25 && loaded.getHealth() == 25, "The health is " + loaded.getHealth() + " of " + loaded.getMaxHealth());
				loaded.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			});
			helper.runAfterDelay(4, () -> {
				helper.assertTrue(loaded.getMaxHealth() == 20 && loaded.getHealth() == 20, "Without armor the health is " + loaded.getHealth() + " of " + loaded.getMaxHealth());
				List.of(player, loaded, fromTheEnd).forEach(ServerPlayer::discard);
				helper.succeed();
			});
		});
	}

	private static void assertMaxHealth(GameTestHelper helper, float expected, ItemStack... armor) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (ItemStack stack : armor) {
			player.setItemSlot(player.getEquipmentSlotForItem(stack), stack);
		}

		helper.runAfterDelay(5, () -> {
			helper.assertTrue(player.getMaxHealth() == expected, "Expected max health " + expected + " but was " + player.getMaxHealth());
			player.setHealth(expected);

			for (EquipmentSlot slot : EquipmentSlot.values()) {
				player.setItemSlot(slot, ItemStack.EMPTY);
			}
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(player.getMaxHealth() == 20 && player.getHealth() <= 20, "Extra health should end when the armor comes off");
			helper.succeed();
		});
	}

	@GameTest
	public void craftsFireproofIngot(GameTestHelper helper) {
		ItemStack rod = new ItemStack(Items.BLAZE_ROD);
		ItemStack cream = new ItemStack(Items.MAGMA_CREAM);
		CraftingInput input = CraftingInput.of(3, 3, List.of(
				ItemStack.EMPTY, cream, ItemStack.EMPTY,
				rod, new ItemStack(Items.NETHERITE_INGOT), rod,
				ItemStack.EMPTY, cream, ItemStack.EMPTY));
		helper.assertTrue(craft(helper, input).is(Metallurgy.FIREPROOF_NETHERITE_INGOT), "Fireproof ingot should craft");
		helper.succeed();
	}

	@GameTest
	public void fireproofIngotFitsEveryAlloyableArmor(GameTestHelper helper) {
		assertFitsAllArmor(helper, Metallurgy.FIREPROOF_NETHERITE_INGOT, Alloy.FIREPROOF);
	}

	@GameTest
	public void leapingEmeraldFitsEveryAlloyableArmor(GameTestHelper helper) {
		assertFitsAllArmor(helper, Metallurgy.LEAPING_EMERALD, Alloy.LEAPING);
	}

	private static void assertFitsAllArmor(GameTestHelper helper, Item material, Alloy alloy) {
		List.of(Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS,
				Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
				Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS,
				Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
				Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS,
				Items.TURTLE_HELMET
		).forEach(piece -> {
			ItemStack result = craft(helper, new ItemStack(piece), new ItemStack(material));
			helper.assertTrue(result.is(piece) && result.get(Metallurgy.ALLOY) == alloy, "Wrong result for " + piece + ": " + result);
			helper.assertTrue(ItemStack.isSameItemSameComponents(result, AlloyLook.refresh(result.copy())), "Recipe look differs from AlloyLook for " + piece);
			assertKeepsProperties(helper, piece, result);
		});
		helper.succeed();
	}

	@GameTest
	public void seaStoneFitsEveryAlloyableArmor(GameTestHelper helper) {
		assertFitsAllArmor(helper, Metallurgy.SEA_STONE, Alloy.SEA);
	}

	@GameTest
	public void craftsSeaStoneInAnyOrder(GameTestHelper helper) {
		ItemStack heart = new ItemStack(Items.HEART_OF_THE_SEA);
		ItemStack trident = new ItemStack(Items.TRIDENT);
		ItemStack sponge = new ItemStack(Items.SPONGE);
		ItemStack ink = new ItemStack(Items.GLOW_INK_SAC);
		ItemStack rod = new ItemStack(Elementals.WAVE_ROD);

		for (List<ItemStack> around : List.of(List.of(trident, sponge, ink, rod), List.of(ink, rod, trident, sponge), List.of(rod, sponge, ink, trident))) {
			CraftingInput input = CraftingInput.of(3, 3, List.of(
					ItemStack.EMPTY, around.get(0), ItemStack.EMPTY,
					around.get(1), heart, around.get(2),
					ItemStack.EMPTY, around.get(3), ItemStack.EMPTY));
			helper.assertTrue(craft(helper, input).is(Metallurgy.SEA_STONE), "Sea stone should craft in any order");
		}

		helper.assertTrue(craft(helper, heart, trident, sponge, ink).isEmpty(), "Sea stone should need a wave rod");

		helper.succeed();
	}

	@GameTest
	public void seaChestplateHelpsUnderwater(GameTestHelper helper) {
		assertSea(helper, true, withAlloy(Items.IRON_CHESTPLATE, Alloy.SEA));
	}

	@GameTest
	public void twoOtherSeaPiecesHelpUnderwater(GameTestHelper helper) {
		assertSea(helper, true, withAlloy(Items.TURTLE_HELMET, Alloy.SEA), withAlloy(Items.IRON_BOOTS, Alloy.SEA));
	}

	@GameTest
	public void oneOtherSeaPieceDoesNothing(GameTestHelper helper) {
		assertSea(helper, false, withAlloy(Items.IRON_BOOTS, Alloy.SEA));
	}

	private static void assertSea(GameTestHelper helper, boolean active, ItemStack... armor) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		double gravity = player.getAttributeValue(Attributes.GRAVITY);

		for (ItemStack stack : armor) {
			player.setItemSlot(player.getEquipmentSlotForItem(stack), stack);
		}

		helper.runAfterDelay(5, () -> {
			helper.assertTrue(player.hasEffect(MobEffects.WATER_BREATHING) == active, "Expected water breathing: " + active);
			helper.assertTrue(player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY) == (active ? 1 : 0), "Expected water speed: " + active);
			helper.assertTrue(player.getAttributeValue(Attributes.GRAVITY) == gravity, "Falling out of water should not change");
			helper.succeed();
		});
	}

	// Armor stands sink with the same movement code as players, and the server can move them.
	@GameTest(maxTicks = 60)
	public void seaArmorSinksFaster(GameTestHelper helper) {
		for (int x = 0; x <= 4; x++) {
			for (int z = 0; z <= 2; z++) {
				for (int y = 0; y <= 7; y++) {
					boolean column = z == 1 && (x == 1 || x == 3) && y > 0;
					helper.setBlock(new BlockPos(x, y, z), column ? Blocks.WATER : Blocks.GLASS);
				}
			}
		}

		ArmorStand plain = helper.spawn(EntityTypes.ARMOR_STAND, new BlockPos(1, 5, 1));
		ArmorStand sea = helper.spawn(EntityTypes.ARMOR_STAND, new BlockPos(3, 5, 1));
		sea.setItemSlot(EquipmentSlot.CHEST, withAlloy(Items.IRON_CHESTPLATE, Alloy.SEA));
		double start = plain.getY();
		helper.onEachTick(() -> Alloy.SEA.update(sea));
		helper.runAfterDelay(25, () -> {
			double normal = start - plain.getY();
			double faster = start - sea.getY();
			helper.assertTrue(normal > 0.1 && faster > normal * 2, "Sank " + faster + " blocks, against " + normal + " normally");
			helper.succeed();
		});
	}

	@GameTest
	public void craftsGoldfishFromAnyFish(GameTestHelper helper) {
		for (Item fish : List.of(Items.COD, Items.COOKED_COD, Items.SALMON, Items.COOKED_SALMON, Items.PUFFERFISH, Items.TROPICAL_FISH)) {
			helper.assertTrue(craft(helper, new ItemStack(fish), new ItemStack(Items.GOLD_NUGGET)).is(Metallurgy.GOLDFISH), fish + " should make a goldfish");
		}

		helper.succeed();
	}

	@GameTest
	public void eatingGoldfishGivesItsEffect(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		new ItemStack(Metallurgy.GOLDFISH).finishUsingItem(helper.getLevel(), player);
		helper.assertTrue(player.hasEffect(Metallurgy.GOLDFISH_SPEED), "Goldfish should give its effect");
		helper.succeed();
	}

	@GameTest
	public void goldfishNeedsSeaArmorAndWater(GameTestHelper helper) {
		for (int x = 0; x <= 2; x++) {
			for (int z = 0; z <= 4; z++) {
				for (int y = 0; y <= 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 1 && y > 0 && (z == 1 || z == 3) ? Blocks.WATER : Blocks.GLASS);
				}
			}
		}

		Zombie armored = goldfishZombie(helper, new BlockPos(1, 1, 1), true);
		Zombie unarmored = goldfishZombie(helper, new BlockPos(1, 1, 3), false);
		Zombie dry = goldfishZombie(helper, new BlockPos(5, 1, 5), true);
		helper.runAfterDelay(5, () -> {
			List.of(armored, unarmored, dry).forEach(Alloy.SEA::update);
			helper.assertTrue(hasGoldfishSpeed(armored), "Should be faster in water with sea armor");
			helper.assertFalse(hasGoldfishSpeed(unarmored), "Should need sea armor");
			helper.assertFalse(hasGoldfishSpeed(dry), "Should need water");
			armored.removeEffect(Metallurgy.GOLDFISH_SPEED);
			Alloy.SEA.update(armored);
			helper.assertFalse(hasGoldfishSpeed(armored), "Should end with the effect");
			helper.succeed();
		});
	}

	private static Zombie goldfishZombie(GameTestHelper helper, BlockPos pos, boolean seaArmor) {
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, pos);
		zombie.setItemSlot(EquipmentSlot.CHEST, seaArmor ? withAlloy(Items.IRON_CHESTPLATE, Alloy.SEA) : ItemStack.EMPTY);
		zombie.addEffect(new MobEffectInstance(Metallurgy.GOLDFISH_SPEED, 200));
		return zombie;
	}

	private static boolean hasGoldfishSpeed(Zombie zombie) {
		return zombie.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(QualityOfLife.id("alloy/sea_goldfish"));
	}

	@GameTest
	public void craftsLeapingEmerald(GameTestHelper helper) {
		ItemStack emerald = new ItemStack(Items.EMERALD);
		ItemStack apple = new ItemStack(Items.GOLDEN_APPLE);
		ItemStack obsidian = new ItemStack(Items.OBSIDIAN);
		CraftingInput input = CraftingInput.of(3, 3, List.of(
				ItemStack.EMPTY, obsidian, ItemStack.EMPTY,
				emerald, apple, emerald,
				ItemStack.EMPTY, obsidian, ItemStack.EMPTY));
		helper.assertTrue(craft(helper, input).is(Metallurgy.LEAPING_EMERALD), "Leaping emerald should craft");
		helper.assertTrue(craft(helper, emerald, apple, emerald).isEmpty(), "Leaping emerald should need obsidian");
		helper.succeed();
	}

	@GameTest
	public void leapingChestplateBoostsJumps(GameTestHelper helper) {
		assertEffect(helper, MobEffects.JUMP_BOOST, true, withAlloy(Items.IRON_CHESTPLATE, Alloy.LEAPING));
	}

	@GameTest
	public void twoOtherLeapingPiecesBoostJumps(GameTestHelper helper) {
		assertEffect(helper, MobEffects.JUMP_BOOST, true, withAlloy(Items.TURTLE_HELMET, Alloy.LEAPING), withAlloy(Items.GOLDEN_BOOTS, Alloy.LEAPING));
	}

	@GameTest
	public void oneOtherLeapingPieceDoesNothing(GameTestHelper helper) {
		assertEffect(helper, MobEffects.JUMP_BOOST, false, withAlloy(Items.IRON_BOOTS, Alloy.LEAPING));
	}

	@GameTest
	public void fireproofChestplateResistsFire(GameTestHelper helper) {
		assertFireproof(helper, true, fireproof(Items.IRON_CHESTPLATE));
	}

	@GameTest
	public void twoOtherFireproofPiecesResistFire(GameTestHelper helper) {
		assertFireproof(helper, true, fireproof(Items.TURTLE_HELMET), fireproof(Items.IRON_BOOTS));
	}

	@GameTest
	public void oneFireproofPieceAndOneSwiftPieceDoNothing(GameTestHelper helper) {
		assertFireproof(helper, false, fireproof(Items.IRON_HELMET), swift(Items.IRON_BOOTS));
	}

	/** Everything but the alloy and its look must match the plain armor piece. */
	private static void assertKeepsProperties(GameTestHelper helper, Item piece, ItemStack result) {
		ItemStack plain = new ItemStack(piece);

		for (TypedDataComponent<?> component : plain.getComponents()) {
			if (component.type() != DataComponents.ITEM_MODEL && component.type() != DataComponents.EQUIPPABLE) {
				helper.assertTrue(Objects.equals(component.value(), result.get(component.type())), piece + " lost " + component.type());
			}
		}

		Equippable before = plain.get(DataComponents.EQUIPPABLE);
		Equippable after = result.get(DataComponents.EQUIPPABLE);
		helper.assertTrue(before.slot() == after.slot()
				&& before.equipSound().equals(after.equipSound())
				&& before.cameraOverlay().equals(after.cameraOverlay())
				&& before.allowedEntities().equals(after.allowedEntities())
				&& before.dispensable() == after.dispensable()
				&& before.swappable() == after.swappable()
				&& before.damageOnHurt() == after.damageOnHurt(), piece + " equips differently");
	}

	@GameTest
	public void alloyedGoldStillPacifiesPiglins(GameTestHelper helper) {
		for (Item alloy : List.of(Metallurgy.SPEED_GOLD_INGOT, Metallurgy.FIREPROOF_NETHERITE_INGOT, Metallurgy.LEAPING_EMERALD, Metallurgy.SEA_STONE, Metallurgy.AETHER_GOLD_INGOT)) {
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			helper.assertFalse(PiglinAi.isWearingSafeArmor(player), "Unarmored players should not be safe");
			player.setItemSlot(EquipmentSlot.FEET, craft(helper, new ItemStack(Items.GOLDEN_BOOTS), new ItemStack(alloy)));
			helper.assertTrue(PiglinAi.isWearingSafeArmor(player), "Piglins should accept gold boots with " + alloy);
		}

		helper.succeed();
	}

	@GameTest
	public void everyTrimWorksWithEveryAlloy(GameTestHelper helper) {
		List<Item> patterns = BuiltInRegistries.ITEM.stream()
				.filter(item -> BuiltInRegistries.ITEM.getKey(item).getPath().endsWith("_armor_trim_smithing_template")).toList();
		List<Item> materials = BuiltInRegistries.ITEM.stream()
				.filter(item -> new ItemStack(item).is(ItemTags.TRIM_MATERIALS)).toList();
		helper.assertTrue(patterns.size() >= 18 && materials.size() >= 11, "Found " + patterns.size() + " patterns and " + materials.size() + " materials");

		for (Item alloy : List.of(Metallurgy.SPEED_IRON_INGOT, Metallurgy.FIREPROOF_NETHERITE_INGOT, Metallurgy.LEAPING_EMERALD, Metallurgy.SEA_STONE, Metallurgy.AETHER_IRON_INGOT)) {
			for (Item pattern : patterns) {
				for (Item material : materials) {
					assertTrims(helper, Items.IRON_CHESTPLATE, alloy, pattern, material);
				}
			}
		}

		helper.succeed();
	}

	@GameTest
	public void everyAlloyedPieceCanBeTrimmed(GameTestHelper helper) {
		Map.of(
				"copper", List.of(Metallurgy.SPEED_COPPER_INGOT, Metallurgy.AETHER_COPPER_INGOT),
				"iron", List.of(Metallurgy.SPEED_IRON_INGOT, Metallurgy.AETHER_IRON_INGOT),
				"turtle", List.of(Metallurgy.SPEED_IRON_INGOT, Metallurgy.AETHER_IRON_INGOT),
				"golden", List.of(Metallurgy.SPEED_GOLD_INGOT, Metallurgy.AETHER_GOLD_INGOT),
				"diamond", List.of(Metallurgy.SPEED_DIAMOND, Metallurgy.AETHER_DIAMOND),
				"netherite", List.of(Metallurgy.SPEED_NETHERITE_INGOT, Metallurgy.AETHER_NETHERITE_INGOT)
		).forEach((set, alloys) -> {
			for (String slot : set.equals("turtle") ? List.of("helmet") : List.of("helmet", "chestplate", "leggings", "boots")) {
				Item piece = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(set + "_" + slot));
				alloys.forEach(alloy -> assertTrims(helper, piece, alloy, Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE, Items.EMERALD));
				List.of(Metallurgy.FIREPROOF_NETHERITE_INGOT, Metallurgy.LEAPING_EMERALD, Metallurgy.SEA_STONE)
						.forEach(alloy -> assertTrims(helper, piece, alloy, Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE, Items.EMERALD));
			}
		});
		helper.succeed();
	}

	/** Trimming then alloying must give the same armor as alloying then trimming. */
	private static void assertTrims(GameTestHelper helper, Item piece, Item alloy, Item pattern, Item material) {
		String what = piece + " with " + alloy + ", " + pattern + " and " + material;
		ItemStack trimmed = smith(helper, new ItemStack(pattern), new ItemStack(piece), new ItemStack(material));
		ItemStack trimmedFirst = craft(helper, trimmed, new ItemStack(alloy));
		ItemStack alloyed = craft(helper, new ItemStack(piece), new ItemStack(alloy));
		ItemStack alloyedFirst = smith(helper, new ItemStack(pattern), alloyed, new ItemStack(material));

		helper.assertTrue(trimmed.has(DataComponents.TRIM), "Could not trim plain " + piece);
		helper.assertTrue(alloyedFirst.get(Metallurgy.ALLOY) != null, "Alloy missing on " + what);
		helper.assertTrue(Objects.equals(trimmed.get(DataComponents.TRIM), alloyedFirst.get(DataComponents.TRIM)), "Trim missing on " + what);
		helper.assertTrue(ItemStack.isSameItemSameComponents(trimmedFirst, alloyedFirst), "Order changes the result for " + what);
	}

	@GameTest
	public void chainmailAndLeatherTakeNoAlloy(GameTestHelper helper) {
		for (Item piece : List.of(
				Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS,
				Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS)) {
			for (Item alloy : List.of(Metallurgy.SPEED_IRON_INGOT, Metallurgy.FIREPROOF_NETHERITE_INGOT, Metallurgy.LEAPING_EMERALD, Metallurgy.SEA_STONE, Metallurgy.AETHER_IRON_INGOT)) {
				helper.assertTrue(craft(helper, new ItemStack(piece), new ItemStack(alloy)).isEmpty(), piece + " should not accept " + alloy);
			}
		}

		helper.succeed();
	}

	@GameTest
	public void mismatchedMaterialDoesNotCraft(GameTestHelper helper) {
		ItemStack result = craft(helper, new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Metallurgy.SPEED_IRON_INGOT));
		helper.assertTrue(result.isEmpty(), "Iron should not fit diamond armor");
		helper.succeed();
	}

	@GameTest
	public void craftingKeepsEnchantmentsAndDamage(GameTestHelper helper) {
		var protection = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
		ItemStack armor = new ItemStack(Items.IRON_CHESTPLATE);
		armor.setDamageValue(7);
		armor.enchant(protection, 3);

		ItemStack result = craft(helper, armor, new ItemStack(Metallurgy.SPEED_IRON_INGOT));
		helper.assertTrue(result.getDamageValue() == 7, "Damage was lost");
		helper.assertTrue(result.getEnchantments().getLevel(protection) == 3, "Enchantment was lost");
		helper.assertFalse(result.getHoverName().equals(armor.getHoverName()), "Name should change");
		helper.succeed();
	}

	@GameTest
	public void netheriteUpgradeStaysSwift(GameTestHelper helper) {
		ItemStack diamond = craft(helper, new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Metallurgy.SPEED_DIAMOND));
		ItemStack expected = craft(helper, new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Metallurgy.SPEED_NETHERITE_INGOT));
		ItemStack upgraded = smith(helper, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), diamond, new ItemStack(Items.NETHERITE_INGOT));
		helper.assertTrue(ItemStack.isSameItemSameComponents(upgraded, expected), "Expected " + expected.getComponentsPatch() + " but was " + upgraded.getComponentsPatch());
		helper.succeed();
	}

	@GameTest
	public void chestplateAloneIsFaster(GameTestHelper helper) {
		assertSpeed(helper, true, swift(Items.IRON_CHESTPLATE));
	}

	@GameTest
	public void oneOtherPieceDoesNothing(GameTestHelper helper) {
		assertSpeed(helper, false, swift(Items.IRON_BOOTS), new ItemStack(Items.IRON_CHESTPLATE));
	}

	@GameTest
	public void twoOtherPiecesAreFaster(GameTestHelper helper) {
		assertSpeed(helper, true, swift(Items.DIAMOND_HELMET), swift(Items.IRON_BOOTS));
	}

	@GameTest
	public void fullSetDoesNotStack(GameTestHelper helper) {
		assertSpeed(helper, true, swift(Items.IRON_HELMET), swift(Items.IRON_CHESTPLATE), swift(Items.IRON_LEGGINGS), swift(Items.IRON_BOOTS));
	}

	private static void assertSpeed(GameTestHelper helper, boolean faster, ItemStack... armor) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		double normal = player.getAttributeValue(Attributes.MOVEMENT_SPEED);

		for (ItemStack stack : armor) {
			player.setItemSlot(player.getEquipmentSlotForItem(stack), stack);
		}

		helper.runAfterDelay(5, () -> {
			double expected = faster ? normal * 1.1 : normal;
			double actual = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
			helper.assertTrue(Math.abs(actual - expected) < 1.0E-6, "Expected speed " + expected + " but was " + actual);

			for (EquipmentSlot slot : EquipmentSlot.values()) {
				player.setItemSlot(slot, ItemStack.EMPTY);
			}
		});
		helper.runAfterDelay(10, () -> {
			double actual = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
			helper.assertTrue(Math.abs(actual - normal) < 1.0E-6, "Bonus should end when the armor comes off");
			helper.succeed();
		});
	}

	private static void assertFireproof(GameTestHelper helper, boolean expected, ItemStack... armor) {
		assertEffect(helper, MobEffects.FIRE_RESISTANCE, expected, armor);
	}

	private static void assertEffect(GameTestHelper helper, Holder<MobEffect> effect, boolean expected, ItemStack... armor) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (ItemStack stack : armor) {
			player.setItemSlot(player.getEquipmentSlotForItem(stack), stack);
		}

		helper.runAfterDelay(10, () -> {
			helper.assertTrue(player.hasEffect(effect) == expected, "Expected effect: " + expected);
			helper.succeed();
		});
	}

	private static ItemStack fireproof(Item item) {
		return withAlloy(item, Alloy.FIREPROOF);
	}

	private static ItemStack swift(Item item) {
		return withAlloy(item, Alloy.SWIFT);
	}

	private static ItemStack withAlloy(Item item, Alloy alloy) {
		ItemStack stack = new ItemStack(item);
		stack.set(Metallurgy.ALLOY, alloy);
		return stack;
	}

	private static ItemStack craft(GameTestHelper helper, ItemStack... ingredients) {
		return craft(helper, CraftingInput.of(ingredients.length, 1, List.of(ingredients)));
	}

	private static ItemStack smith(GameTestHelper helper, ItemStack template, ItemStack base, ItemStack addition) {
		SmithingRecipeInput input = new SmithingRecipeInput(template, base, addition);
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.SMITHING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	private static ItemStack craft(GameTestHelper helper, CraftingInput input) {
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}
}
