package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;

import qualityoflife.RecipeBookItems;

@Mixin(AbstractCraftingMenu.class)
abstract class AbstractCraftingMenuMixin {
	@WrapMethod(method = "handlePlacement")
	private RecipeBookMenu.PostPlaceAction qualityOfLife$rememberRecipe(boolean useMaxItems, boolean isCreative, RecipeHolder<?> recipe, ServerLevel level, Inventory inventory,
			Operation<RecipeBookMenu.PostPlaceAction> handlePlacement) {
		RecipeBookItems.begin(recipe);

		try {
			return handlePlacement.call(useMaxItems, isCreative, recipe, level, inventory);
		} finally {
			RecipeBookItems.end();
		}
	}
}
