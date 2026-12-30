package qualityoflife.dynamite;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.DispenserBlock;

import qualityoflife.QualityOfLife;

public final class Dynamite {
	public static final Item DYNAMITE = registerItem();
	public static final EntityType<ThrownDynamite> THROWN_DYNAMITE = registerThrown();

	private Dynamite() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(DYNAMITE));
		DispenserBlock.registerProjectileBehavior(DYNAMITE);
		QualityOfLife.keepOtherHandDown(stack -> stack.is(DYNAMITE));
	}

	private static Item registerItem() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id("dynamite"));
		return Registry.register(BuiltInRegistries.ITEM, key, new DynamiteItem(new Item.Properties().setId(key)));
	}

	private static EntityType<ThrownDynamite> registerThrown() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("dynamite"));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ThrownDynamite>of(ThrownDynamite::new, MobCategory.MISC)
				.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(key));
	}
}
