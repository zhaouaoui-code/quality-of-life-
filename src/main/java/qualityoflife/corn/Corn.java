package qualityoflife.corn;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import qualityoflife.QualityOfLife;

/** Corn and its kernels, butter, and popcorn that is made in a bundle. */
public final class Corn {
	private static final int BAGS_PER_STACK = 16;

	public static final Block CROP = registerBlock("corn_crop", CornCropBlock::new, BlockBehaviour.Properties.of()
			.mapColor(state -> state.getValue(CornCropBlock.AGE) == CornCropBlock.MAX_AGE ? MapColor.COLOR_YELLOW : MapColor.PLANT)
			.noCollision().randomTicks().instabreak().sound(SoundType.CROP).pushReaction(PushReaction.POPPED));
	public static final Block STALKS = registerBlock("corn_stalks", CornStalksBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.PLANT).instabreak().sound(SoundType.CROP).noOcclusion().ignitedByLava().pushReaction(PushReaction.POPPED)
			.isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
			.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, view) -> false));

	public static final Item STALKS_ITEM = registerItem("corn_stalks", properties -> new BlockItem(STALKS, properties),
			new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_LOW).useBlockDescriptionPrefix());
	public static final Item KERNELS = registerItem("corn_kernels", properties -> new BlockItem(CROP, properties),
			new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_LOW).useItemDescriptionPrefix());
	public static final Item CORN = registerItem("corn", Item::new, food(2, 0.6F).compostable(ContextIntProviders.COMPOSTABLE_MEDIUM));
	public static final Item BUTTER = registerItem("butter", Item::new, food(1, 0.3F));
	public static final Item UNPOPPED_BAG = registerItem("unpopped_popcorn_bag", Item::new, new Item.Properties().stacksTo(BAGS_PER_STACK));
	public static final Item BAG = registerItem("popcorn_bag", Item::new, bag(4, 0.3F));
	public static final Item UNPOPPED_BUTTERED_BAG = registerItem("unpopped_buttered_popcorn_bag", Item::new, new Item.Properties().stacksTo(BAGS_PER_STACK));
	public static final Item BUTTERED_BAG = registerItem("buttered_popcorn_bag", Item::new, bag(6, 0.6F));

	private Corn() {
	}

	public static void initialize() {
		CornMaze.initialize();
		FlammableBlockRegistry.getDefaultInstance().add(STALKS, 30, 60);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(tab -> tab.insertAfter(Items.BEETROOT_SEEDS, KERNELS, STALKS_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(tab -> {
			tab.insertAfter(Items.BEETROOT, CORN);
			tab.insertAfter(Items.COOKIE, BUTTER, UNPOPPED_BAG, BAG, UNPOPPED_BUTTERED_BAG, BUTTERED_BAG);
		});
	}

	private static Item.Properties food(int hunger, float saturation) {
		return new Item.Properties().food(new FoodProperties.Builder().nutrition(hunger).saturationModifier(saturation).build());
	}

	/** Whoever eats one keeps the bundle. */
	private static Item.Properties bag(int hunger, float saturation) {
		return food(hunger, saturation).stacksTo(BAGS_PER_STACK).usingConvertsTo(Items.BUNDLE);
	}

	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
