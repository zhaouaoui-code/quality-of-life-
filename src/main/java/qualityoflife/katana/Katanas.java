package qualityoflife.katana;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;

import qualityoflife.QualityOfLife;

/** The katana, and the purest iron that it is made of. */
public final class Katanas {
	private static final TagKey<Item> REPAIRS_KATANA = TagKey.create(Registries.ITEM, QualityOfLife.id("repairs_katana"));
	/** Like iron in everything but what repairs it. */
	private static final ToolMaterial PUREST_IRON = new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL, 250, 6.0F, 2.0F, 14, REPAIRS_KATANA);

	public static final Item FERRITE_DUST = registerItem("ferrite_dust", Item::new, new Item.Properties());
	public static final Item PUREST_IRON_NUGGET = registerItem("purest_iron_nugget", Item::new, new Item.Properties());
	public static final Item PUREST_IRON_INGOT = registerItem("purest_iron_ingot", Item::new, new Item.Properties());
	public static final Item KATANA = registerItem("katana", KatanaItem::new, new Item.Properties().sword(PUREST_IRON, 3.0F, -2.4F));

	private Katanas() {
	}

	public static void initialize() {
		TwoKatanas.initialize();
		Slashes.initialize();
		Guard.initialize();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> {
			tab.insertAfter(Items.IRON_NUGGET, FERRITE_DUST, PUREST_IRON_NUGGET);
			tab.insertAfter(Items.IRON_INGOT, PUREST_IRON_INGOT);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.insertAfter(Items.IRON_SWORD, KATANA));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
