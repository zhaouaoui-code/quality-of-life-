package qualityoflife;

import java.util.List;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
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
	/** What the recipe that is just laid out needs, or nothing if it is not one of this mod. The recipe book on the screen counts items at the same time, on another thread. */
	private static final ThreadLocal<@Nullable List<Ingredient>> INGREDIENTS = new ThreadLocal<>();

	private RecipeBookItems() {
	}

	public static void begin(RecipeHolder<?> recipe) {
		if (recipe.id().identifier().getNamespace().equals(QualityOfLife.MOD_ID)) {
			begin(recipe.value().placementInfo().ingredients());
		}
	}

	public static void begin(List<Ingredient> ingredients) {
		INGREDIENTS.set(ingredients);
	}

	public static void end() {
		INGREDIENTS.remove();
	}

	/** Whether this must not be counted, because it can't be used. Or the game would look for a second splash potion where only a drinkable one is left. */
	public static boolean ignores(ItemStack stack) {
		return INGREDIENTS.get() != null && !fits(stack);
	}

	/** Whether this can be used although it is enchanted or damaged, because the recipe asks for something enchanted. Not if someone has given it a name. */
	public static boolean allows(ItemStack stack) {
		List<Ingredient> ingredients = INGREDIENTS.get();
		return ingredients != null && !stack.has(DataComponents.CUSTOM_NAME)
				&& ingredients.stream().anyMatch(ingredient -> ingredient.getCustomIngredient() instanceof EnchantedIngredient && ingredient.test(stack));
	}

	/** Returns another slot if what is in this one doesn't fit, or -1 if there is none. Of several enchanted things it takes the one that is worth the least. */
	public static int correct(Inventory inventory, int slot, Holder<Item> item, ItemStack existing) {
		List<Ingredient> ingredients = INGREDIENTS.get();

		if (ingredients == null || slot < 0) {
			return slot;
		}

		boolean enchanted = ingredients.stream().anyMatch(ingredient -> ingredient.getCustomIngredient() instanceof EnchantedIngredient custom && custom.item().equals(item));
		NonNullList<ItemStack> stacks = inventory.getNonEquipmentItems();
		int best = -1;

		for (int other = slot; other < stacks.size(); other++) {
			ItemStack stack = stacks.get(other);

			if (!stack.isEmpty() && stack.is(item) && Inventory.isUsableForCrafting(stack)
					&& (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)) && fits(stack)) {
				if (!enchanted) {
					return other;
				}

				if (best < 0 || worth(stack) < worth(stacks.get(best))) {
					best = other;
				}
			}
		}

		return best;
	}

	/** Every level of an enchantment counts more than any damage. */
	private static int worth(ItemStack stack) {
		int levels = stack.getEnchantments().entrySet().stream().mapToInt(Object2IntMap.Entry::getIntValue).sum();
		return levels * 10000 - stack.getDamageValue();
	}

	private static boolean fits(ItemStack stack) {
		return INGREDIENTS.get().stream().anyMatch(ingredient -> ingredient.test(stack));
	}
}
