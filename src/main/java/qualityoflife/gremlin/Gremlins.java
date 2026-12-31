package qualityoflife.gremlin;

import java.util.EnumMap;
import java.util.Map;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

import qualityoflife.QualityOfLife;

public final class Gremlins {
	public static final Block GLOW = registerGlow();
	public static final Map<GremlinType, EntityType<Gremlin>> TYPES = new EnumMap<>(GremlinType.class);
	public static final Map<GremlinType, Item> SPAWN_EGGS = new EnumMap<>(GremlinType.class);
	public static final Map<JockType, EntityType<OreJock>> JOCKS = new EnumMap<>(JockType.class);
	public static final Map<JockType, Item> JOCK_SPAWN_EGGS = new EnumMap<>(JockType.class);

	private Gremlins() {
	}

	public static void initialize() {
		for (GremlinType type : GremlinType.values()) {
			register(type);
		}

		for (JockType type : JockType.values()) {
			register(type);
		}

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(tab -> {
			SPAWN_EGGS.values().forEach(tab::accept);
			JOCK_SPAWN_EGGS.values().forEach(tab::accept);
		});
		GremlinSpawner.initialize();
	}

	private static Block registerGlow() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id("gremlin_glow"));
		return Registry.register(BuiltInRegistries.BLOCK, key, new GremlinGlowBlock(BlockBehaviour.Properties.of()
				.replaceable().noCollision().noOcclusion().noLootTable().noTerrainParticles().sound(SoundType.EMPTY).pushReaction(PushReaction.POPPED)
				.randomTicks().lightLevel(state -> GremlinGlowBlock.LIGHT).setId(key)));
	}

	/** They are in no spawn category, so they never take the place of other mobs. */
	private static void register(GremlinType type) {
		String name = type.id() + "_gremlin";
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		EntityType.Builder<Gremlin> builder = EntityType.Builder.<Gremlin>of((entityType, level) -> new Gremlin(entityType, level, type), MobCategory.MISC)
				.sized(0.6F, 0.85F).eyeHeight(0.6F).clientTrackingRange(10);

		if (type.home == GremlinType.Home.NETHER) {
			builder.fireImmune();
		}

		EntityType<Gremlin> entity = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
		FabricDefaultAttributeRegistry.register(entity, Gremlin.createAttributes(type));
		TYPES.put(type, entity);
		SPAWN_EGGS.put(type, registerEgg(name, entity));
	}

	/** They are monsters. There are so few that others hardly notice. */
	private static void register(JockType type) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(type.id));
		EntityType.Builder<OreJock> builder = EntityType.Builder.<OreJock>of((entityType, level) -> new OreJock(entityType, level, type), MobCategory.MONSTER)
				.sized(1.4F, 2.3F).eyeHeight(1.35F).clientTrackingRange(10).notInPeaceful();

		if (type == JockType.NETHER) {
			builder.fireImmune();
		}

		EntityType<OreJock> entity = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
		FabricDefaultAttributeRegistry.register(entity, OreJock.createAttributes());
		JOCKS.put(type, entity);
		JOCK_SPAWN_EGGS.put(type, registerEgg(type.id, entity));
	}

	private static Item registerEgg(String name, EntityType<? extends Mob> entity) {
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name + "_spawn_egg"));
		return Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(entity).setId(egg)));
	}
}
