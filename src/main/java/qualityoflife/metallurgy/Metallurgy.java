package qualityoflife.metallurgy;

import java.util.List;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.ItemComponentTooltipProviderRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

import qualityoflife.QualityOfLife;

/** Alloy items, and the armor data they add. The recipes are in the mod's data folder. */
public final class Metallurgy {
	public static final DataComponentType<Alloy> ALLOY = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			QualityOfLife.id("alloy"),
			DataComponentType.<Alloy>builder().persistent(Alloy.CODEC).build());

	public static final Item SPEED_COPPER_INGOT = register("speed_copper_ingot", new Item.Properties());
	public static final Item SPEED_IRON_INGOT = register("speed_iron_ingot", new Item.Properties());
	public static final Item SPEED_GOLD_INGOT = register("speed_gold_ingot", new Item.Properties());
	public static final Item SPEED_DIAMOND = register("speed_diamond", new Item.Properties());
	public static final Item SPEED_NETHERITE_INGOT = register("speed_netherite_ingot", new Item.Properties().fireResistant());

	/** Eating a goldfish gives this. It only does something with sea armor on, in water: see {@link Alloy#SEA}. */
	public static final Holder<MobEffect> GOLDFISH_SPEED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
			QualityOfLife.id("goldfish_speed"), new MobEffect(MobEffectCategory.BENEFICIAL, 0xF7A928) { });
	private static final int GOLDFISH_SPEED_TICKS = 60 * 20;

	public static final Item GOLDFISH = register("goldfish", new Item.Properties().food(
			new FoodProperties.Builder().nutrition(2).saturationModifier(0.1f).alwaysEdible().build(),
			Consumables.defaultFood()
					.onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(GOLDFISH_SPEED, GOLDFISH_SPEED_TICKS), 1.0f))
					.build()));

	/** These three fit every kind of armor that takes alloys. */
	public static final Item SEA_STONE = register("sea_stone", new Item.Properties());
	public static final Item LEAPING_EMERALD = register("leaping_emerald", new Item.Properties());
	public static final Item FIREPROOF_NETHERITE_INGOT = register("fireproof_netherite_ingot", new Item.Properties().fireResistant());

	public static final Item LIQUID_AETHER = register("liquid_aether", new Item.Properties());
	public static final Item AETHER_COPPER_INGOT = register("aether_copper_ingot", new Item.Properties());
	public static final Item AETHER_IRON_INGOT = register("aether_iron_ingot", new Item.Properties());
	public static final Item AETHER_GOLD_INGOT = register("aether_gold_ingot", new Item.Properties());
	public static final Item AETHER_DIAMOND = register("aether_diamond", new Item.Properties());
	public static final Item AETHER_NETHERITE_INGOT = register("aether_netherite_ingot", new Item.Properties().fireResistant());

	private static final List<Item> ITEMS = List.of(
			SPEED_COPPER_INGOT, SPEED_IRON_INGOT, SPEED_GOLD_INGOT, SPEED_DIAMOND, SPEED_NETHERITE_INGOT,
			FIREPROOF_NETHERITE_INGOT, LEAPING_EMERALD, SEA_STONE, LIQUID_AETHER,
			AETHER_COPPER_INGOT, AETHER_IRON_INGOT, AETHER_GOLD_INGOT, AETHER_DIAMOND, AETHER_NETHERITE_INGOT);

	private Metallurgy() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> ITEMS.forEach(tab::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(tab -> tab.accept(GOLDFISH));
		ItemComponentTooltipProviderRegistry.addBefore(DataComponents.ENCHANTMENTS, ALLOY);

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				for (Alloy alloy : Alloy.values()) {
					alloy.update(player);
				}
			}
		});
	}

	private static Item register(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}
}
