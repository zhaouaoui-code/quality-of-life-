package qualityoflife.test;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;

import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.AlloyLook;
import qualityoflife.metallurgy.Metallurgy;

public class MetallurgyTest {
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
		Map.of(
				Metallurgy.SPEED_COPPER_INGOT, List.of(Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS),
				Metallurgy.SPEED_IRON_INGOT, List.of(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
						Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS),
				Metallurgy.SPEED_GOLD_INGOT, List.of(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS),
				Metallurgy.SPEED_DIAMOND, List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS),
				Metallurgy.SPEED_NETHERITE_INGOT, List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS)
		).forEach((ingot, pieces) -> pieces.forEach(piece -> {
			ItemStack result = craft(helper, new ItemStack(piece), new ItemStack(ingot));
			helper.assertTrue(result.is(piece) && result.get(Metallurgy.ALLOY) == Alloy.SWIFT, "Wrong result for " + piece + ": " + result);
			ItemStack refreshed = AlloyLook.refresh(result.copy());
			helper.assertTrue(ItemStack.isSameItemSameComponents(result, refreshed), "Recipe look differs from AlloyLook for " + piece);
			helper.assertTrue(craft(helper, result, new ItemStack(ingot)).isEmpty(), "Swift armor should not accept a second ingot");
		}));
		helper.succeed();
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
	public void fireproofIngotFitsAllArmor(GameTestHelper helper) {
		List.of(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS,
				Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS,
				Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS,
				Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
				Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS,
				Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
				Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS,
				Items.TURTLE_HELMET
		).forEach(piece -> {
			ItemStack result = craft(helper, new ItemStack(piece), new ItemStack(Metallurgy.FIREPROOF_NETHERITE_INGOT));
			helper.assertTrue(result.is(piece) && result.get(Metallurgy.ALLOY) == Alloy.FIREPROOF, "Wrong result for " + piece + ": " + result);
			helper.assertTrue(ItemStack.isSameItemSameComponents(result, AlloyLook.refresh(result.copy())), "Recipe look differs from AlloyLook for " + piece);
		});
		helper.succeed();
	}

	@GameTest
	public void fireproofChestplateResistsFire(GameTestHelper helper) {
		assertFireproof(helper, true, fireproof(Items.LEATHER_CHESTPLATE));
	}

	@GameTest
	public void twoOtherFireproofPiecesResistFire(GameTestHelper helper) {
		assertFireproof(helper, true, fireproof(Items.TURTLE_HELMET), fireproof(Items.IRON_BOOTS));
	}

	@GameTest
	public void oneFireproofPieceAndOneSwiftPieceDoNothing(GameTestHelper helper) {
		assertFireproof(helper, false, fireproof(Items.IRON_HELMET), swift(Items.IRON_BOOTS));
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
		SmithingRecipeInput input = new SmithingRecipeInput(
				new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), diamond, new ItemStack(Items.NETHERITE_INGOT));
		ItemStack upgraded = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.SMITHING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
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
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (ItemStack stack : armor) {
			player.setItemSlot(player.getEquipmentSlotForItem(stack), stack);
		}

		helper.runAfterDelay(10, () -> {
			helper.assertTrue(player.hasEffect(MobEffects.FIRE_RESISTANCE) == expected, "Expected fire resistance: " + expected);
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

	private static ItemStack craft(GameTestHelper helper, CraftingInput input) {
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}
}
