package qualityoflife.metallurgy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

import qualityoflife.QualityOfLife;

/**
 * Keeps alloyed armor looking like its own material. The recipes set the first look; a smithing
 * upgrade copies it onto the new item, where it has to change to match (diamond to netherite).
 */
public final class AlloyLook {
	private AlloyLook() {
	}

	public static ItemStack refresh(ItemStack stack) {
		Alloy alloy = stack.get(Metallurgy.ALLOY);
		Equippable original = stack.getItem().components().get(DataComponents.EQUIPPABLE);

		if (alloy == null || original == null || original.assetId().isEmpty()) {
			return stack;
		}

		Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());

		if (!item.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
			// Armor from another mod: we have no alloyed look for it, so show its normal one.
			stack.set(DataComponents.ITEM_MODEL, stack.getItem().components().get(DataComponents.ITEM_MODEL));
			stack.set(DataComponents.EQUIPPABLE, original);
			return stack;
		}

		String prefix = alloy.getSerializedName() + "_";
		Identifier asset = QualityOfLife.id(prefix + original.assetId().get().identifier().getPath());
		stack.set(DataComponents.ITEM_MODEL, QualityOfLife.id(prefix + item.getPath()));
		stack.set(DataComponents.EQUIPPABLE, Equippable.builder(original.slot())
				.setEquipSound(original.equipSound())
				.setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, asset))
				.build());
		return stack;
	}
}
