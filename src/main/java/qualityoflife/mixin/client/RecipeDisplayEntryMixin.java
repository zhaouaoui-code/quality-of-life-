package qualityoflife.mixin.client;

import java.util.List;
import java.util.Optional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import qualityoflife.QualityOfLife;
import qualityoflife.RecipeBookItems;

// The recipe book only counts what kinds of items there are, and nothing that is enchanted. For recipes of this mod that need certain potions or an enchantment it has to look closer.
@Mixin(RecipeDisplayEntry.class)
abstract class RecipeDisplayEntryMixin {
	@Shadow
	@Final
	private Optional<List<Ingredient>> craftingRequirements;

	@Shadow
	@Final
	private RecipeDisplay display;

	@WrapMethod(method = "canCraft")
	private boolean qualityOfLife$countAgain(StackedItemContents contents, Operation<Boolean> canCraft) {
		Player player = Minecraft.getInstance().player;
		List<Ingredient> ingredients = this.craftingRequirements.orElse(List.of());

		if (player == null || !Minecraft.getInstance().isSameThread() || !qualityOfLife$isOurs() || ingredients.stream().noneMatch(Ingredient::requiresTesting)) {
			return canCraft.call(contents);
		}

		RecipeBookItems.begin(ingredients);

		try {
			StackedItemContents exact = new StackedItemContents();
			player.getInventory().fillStackedContents(exact);

			if (player.containerMenu instanceof RecipeBookMenu menu) {
				menu.fillCraftSlotsStackedContents(exact);
			}

			return canCraft.call(exact);
		} finally {
			RecipeBookItems.end();
		}
	}

	private boolean qualityOfLife$isOurs() {
		return this.display.result() instanceof SlotDisplay.ItemStackSlotDisplay result
				&& result.stack().item().unwrapKey().filter(key -> key.identifier().getNamespace().equals(QualityOfLife.MOD_ID)).isPresent();
	}
}
