package qualityoflife.apple;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import qualityoflife.QualityOfLife;

/** What golden apples are for staying alive, these are for fighting. In everything but their effects they are the same. */
public final class PurestIronApples {
	private static final int TWO_MINUTES = 2400;
	private static final int FIVE_MINUTES = 6000;

	public static final Item APPLE = registerItem("purest_iron_apple", food(Foods.GOLDEN_APPLE,
			new MobEffectInstance(MobEffects.STRENGTH, TWO_MINUTES), new MobEffectInstance(MobEffects.SPEED, TWO_MINUTES),
			new MobEffectInstance(SilverHunger.EFFECT, TWO_MINUTES)));
	public static final Item ENCHANTED_APPLE = registerItem("enchanted_purest_iron_apple", food(Foods.ENCHANTED_GOLDEN_APPLE,
			new MobEffectInstance(MobEffects.STRENGTH, TWO_MINUTES, 1), new MobEffectInstance(MobEffects.SPEED, TWO_MINUTES, 1),
			new MobEffectInstance(MobEffects.HASTE, FIVE_MINUTES), new MobEffectInstance(MobEffects.JUMP_BOOST, FIVE_MINUTES),
			new MobEffectInstance(SilverHunger.EFFECT, TWO_MINUTES, 3))
			.rarity(Rarity.RARE).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

	/** From the golden ones to these. */
	static final Map<Item, Item> COUNTERPARTS = Map.of(Items.GOLDEN_APPLE, APPLE, Items.ENCHANTED_GOLDEN_APPLE, ENCHANTED_APPLE);

	private PurestIronApples() {
	}

	public static void initialize() {
		AppleLoot.initialize();
		SilverHunger.initialize();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(tab -> tab.insertAfter(Items.ENCHANTED_GOLDEN_APPLE, APPLE, ENCHANTED_APPLE));
	}

	/** Returns the golden apple that the game should take one of these for, and every other stack as it is. */
	public static ItemStack asGolden(ItemStack stack) {
		for (Map.Entry<Item, Item> pair : COUNTERPARTS.entrySet()) {
			if (stack.is(pair.getValue())) {
				return stack.transmuteCopy(pair.getKey());
			}
		}

		return stack;
	}

	/** For chests that were filled when somebody built the structure, and not by loot. There is one in the middle of some ancient cities. */
	public static void addToChests(StructureTemplate structure) {
		AppleLoot.addToChests(structure);
	}

	private static Item.Properties food(FoodProperties food, MobEffectInstance... effects) {
		return new Item.Properties().food(food, Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(List.of(effects))).build());
	}

	private static Item registerItem(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}
}
