package qualityoflife;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

/**
 * Whoever clicks a recipe in the recipe book gets the first items of the right kind that they have, no matter what is in them.
 * For a recipe of this mod that needs certain potions, a water bottle would do. This skips everything that doesn't fit.
 */
public final class RecipeBookItems {
	/** What the recipe that is just laid out needs, or null if it is not one of this mod. Only the thread of the server uses this. */
	private static @Nullable List<Ingredient> ingredients;

	private RecipeBookItems() {
	}

	public static void begin(RecipeHolder<?> recipe) {
		ingredients = recipe.id().identifier().getNamespace().equals(QualityOfLife.MOD_ID) ? recipe.value().placementInfo().ingredients() : null;
	}

	public static void end() {
		ingredients = null;
	}

	/** Returns another slot if what is in this one doesn't fit, or -1 if there is none. */
	public static int correct(Inventory inventory, int slot, Holder<Item> item, ItemStack existing) {
		if (ingredients == null || slot < 0 || fits(inventory.getItem(slot))) {
			return slot;
		}

		NonNullList<ItemStack> stacks = inventory.getNonEquipmentItems();

		for (int other = slot + 1; other < stacks.size(); other++) {
			ItemStack stack = stacks.get(other);

			if (!stack.isEmpty() && stack.is(item) && Inventory.isUsableForCrafting(stack)
					&& (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)) && fits(stack)) {
				return other;
			}
		}

		return -1;
	}

	private static boolean fits(ItemStack stack) {
		return ingredients.stream().anyMatch(ingredient -> ingredient.test(stack));
	}
}
