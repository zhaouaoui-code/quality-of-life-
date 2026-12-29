package qualityoflife.sapling;

import java.util.EnumMap;
import java.util.Map;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

import qualityoflife.QualityOfLife;

public final class Saplingers {
	public static final Map<SaplingerType, EntityType<Saplinger>> TYPES = new EnumMap<>(SaplingerType.class);
	public static final Map<SaplingerType, Item> SPAWN_EGGS = new EnumMap<>(SaplingerType.class);

	private Saplingers() {
	}

	public static void initialize() {
		for (SaplingerType type : SaplingerType.values()) {
			register(type);
		}

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(tab -> SPAWN_EGGS.values().forEach(tab::accept));
		GrowingPlant.initialize();
		SaplingerSpawner.initialize();
	}

	/** They are in no spawn category, like villagers, so they never take the place of cows and sheep. */
	private static void register(SaplingerType type) {
		String name = type.id() + "_saplinger";
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		EntityType<Saplinger> entity = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.<Saplinger>of((entityType, level) -> new Saplinger(entityType, level, type), MobCategory.MISC)
						.sized(0.6F, 1.2F).clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(entity, Saplinger.createAttributes());
		TYPES.put(type, entity);

		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name + "_spawn_egg"));
		SPAWN_EGGS.put(type, Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(entity).setId(egg))));
	}
}
