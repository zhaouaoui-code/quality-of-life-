package qualityoflife.coffee;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import qualityoflife.QualityOfLife;

/** Bushes with coffee berries, a pan to dry them in the sun, and a French press that makes coffee of them. */
public final class Coffee {
	/** A light roast lasts 3 minutes, a mid roast 6 and a dark roast 9: one for each day in the sun. */
	private static final int TICKS_PER_DAY_OF_DRYING = 60 * 20;

	public static final Holder<MobEffect> COFFEE_RUSH = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, QualityOfLife.id("coffee_rush"), new CoffeeRushEffect());

	public static final Block COFFEE_BUSH = registerBlock("coffee_bush", CoffeeBushBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.PLANT).noCollision().instabreak().sound(SoundType.SWEET_BERRY_BUSH).ignitedByLava().pushReaction(PushReaction.POPPED),
			BlockItem::new, new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_MEDIUM));
	public static final Block PAN = registerBlock("pan", PanBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(0.5F).sound(SoundType.WOOD).noOcclusion(), PanItem::new, new Item.Properties());
	public static final BlockEntityType<PanBlockEntity> PAN_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, QualityOfLife.id("pan"),
			FabricBlockEntityTypeBuilder.create(PanBlockEntity::new, PAN).build());
	public static final Block FRENCH_PRESS = registerBlock("french_press", FrenchPressBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(0.3F).sound(SoundType.LANTERN).noOcclusion(), BlockItem::new, new Item.Properties());
	public static final BlockEntityType<FrenchPressBlockEntity> FRENCH_PRESS_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, QualityOfLife.id("french_press"),
			FabricBlockEntityTypeBuilder.create(FrenchPressBlockEntity::new, FRENCH_PRESS).build());
	public static final SimpleParticleType STEAM = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("steam"), FabricParticleTypes.simple());

	/** What can be in a pan: berries and the beans they turn into. */
	public static final Map<Roast, Item> BEANS = new EnumMap<>(Roast.class);
	/** The drinks. There is none of berries. */
	public static final Map<Roast, Item> DRINKS = new EnumMap<>(Roast.class);

	private static final ResourceKey<PlacedFeature> BUSHES = ResourceKey.create(Registries.PLACED_FEATURE, QualityOfLife.id("coffee_bushes"));

	static {
		for (Roast roast : Roast.values()) {
			String name = roast.name().toLowerCase(Locale.ROOT);
			BEANS.put(roast, registerItem(roast == Roast.BERRY ? "coffee_berries" : name + "_roast_beans", Item::new,
					new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_LOW)));

			if (roast != Roast.BERRY) {
				DRINKS.put(roast, registerDrink(name + "_roast_coffee", roast.days * TICKS_PER_DAY_OF_DRYING));
			}
		}
	}

	private Coffee() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(tab -> tab.insertAfter(Items.FIREFLY_BUSH, COFFEE_BUSH));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> tab.insertAfter(Items.COMPOSTER, PAN));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> tab.insertAfter(Items.BREWING_STAND, FRENCH_PRESS));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.insertAfter(Items.BRUSH, PAN));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(tab -> tab.insertAfter(Items.HONEY_BOTTLE, DRINKS.values().toArray(Item[]::new)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.insertAfter(Items.WHEAT, BEANS.values().toArray(Item[]::new)));
		// The same numbers as for grass.
		FlammableBlockRegistry.getDefaultInstance().add(COFFEE_BUSH, 60, 100);
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_SAVANNA).or(BiomeSelectors.tag(BiomeTags.IS_JUNGLE)),
				GenerationStep.Decoration.VEGETAL_DECORATION, BUSHES);
		PanBlock.initialize();
		CoffeeWood.initialize();
		CoffeeTree.initialize();
		FrenchPressBlock.initialize();
		Barista.initialize();
		Cafe.initialize();
	}

	private static Item registerDrink(String name, int ticks) {
		return registerItem(name, properties -> new CoffeeItem(ticks, properties), new Item.Properties().stacksTo(16).usingConvertsTo(Items.GLASS_BOTTLE)
				.component(DataComponents.CONSUMABLE, Consumables.defaultDrink()
						.onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(COFFEE_RUSH, ticks))).build()));
	}

	/** Registers a block and the item that places it. */
	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties,
			BiFunction<Block, Item.Properties, Item> itemFactory, Item.Properties itemProperties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		registerItem(name, propertiesWithId -> itemFactory.apply(block, propertiesWithId), itemProperties.useBlockDescriptionPrefix());
		return block;
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
