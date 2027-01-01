package qualityoflife.katana;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

import qualityoflife.QualityOfLife;

/** Boots like those of iron, for jumping off the water: see {@link WaterJumps}. */
public final class PurestIronBoots {
	private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, QualityOfLife.id("purest_iron_boots"));
	private static final TagKey<Item> REPAIRS = TagKey.create(Registries.ITEM, QualityOfLife.id("repairs_purest_iron_boots"));
	private static final ArmorMaterial PUREST_IRON = new ArmorMaterial(15, ArmorMaterials.makeDefense(2, 5, 6, 2, 5), 9, SoundEvents.ARMOR_EQUIP_IRON, 0.0F, 0.0F,
			REPAIRS, ResourceKey.create(EquipmentAssets.ROOT_ID, QualityOfLife.id("purest_iron")));

	public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, KEY, new PurestIronBootsItem(new Item.Properties().setId(KEY).humanoidArmor(PUREST_IRON, ArmorType.BOOTS)));

	private PurestIronBoots() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.insertAfter(Items.IRON_BOOTS, ITEM));
		WaterJumps.initialize();
	}
}
