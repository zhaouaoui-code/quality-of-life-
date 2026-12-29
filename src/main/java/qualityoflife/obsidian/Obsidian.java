package qualityoflife.obsidian;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

import qualityoflife.QualityOfLife;

public final class Obsidian {
	/** As many uses as an iron pickaxe. */
	private static final int CHIPPER_USES = 250;

	public static final Block CHIPPED_OBSIDIAN = registerChippedObsidian();
	public static final Item CHIP = registerItem("obsidian_chip", Item::new, new Item.Properties());
	public static final Item CHIPPER = registerItem("obsidian_chipper", ObsidianChipperItem::new, new Item.Properties()
			.durability(CHIPPER_USES).repairable(Items.IRON_INGOT)
			.component(DataComponents.INTERACT_ANIMATION, new SwingAnimation(SwingAnimationType.STAB, ObsidianChipperItem.CHIP_TICKS)));
	public static final Item SHURIKEN = registerItem("obsidian_shuriken", ObsidianShurikenItem::new, new Item.Properties());
	public static final EntityType<ObsidianShuriken> THROWN_SHURIKEN = registerShuriken();

	private Obsidian() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(CHIPPER));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.accept(CHIP));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(SHURIKEN));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static Block registerChippedObsidian() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id("chipped_obsidian"));
		return Registry.register(BuiltInRegistries.BLOCK, key,
				new ChippedObsidianBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OBSIDIAN).noOcclusion().noLootTable().setId(key)));
	}

	private static EntityType<ObsidianShuriken> registerShuriken() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("obsidian_shuriken"));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.<ObsidianShuriken>of(ObsidianShuriken::new, MobCategory.MISC)
						.noLootTable().sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20).build(key));
	}
}
