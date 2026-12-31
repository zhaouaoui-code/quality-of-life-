package qualityoflife.mushroom;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

public final class Mushrooms {
	/** One in this many broken mushrooms turns into a mushling. */
	private static final int MUSHLING_ODDS = 10;
	/** Four and a half seconds to break one, with any tool. */
	private static final float ROOT_HARDNESS = 3.0F;

	public static final Map<MushroomType, EntityType<Mushling>> MUSHLINGS = forEachType(Mushrooms::registerMushling);
	public static final EntityType<SporeBall> SPORE_BALL = registerEntity("spore_ball",
			EntityType.Builder.<SporeBall>of(SporeBall::new, MobCategory.MISC).sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));

	public static final Map<MushroomType, Item> SPORES = forEachType(type ->
			registerItem(type.id() + "_spores", Item::new, new Item.Properties()));
	public static final Map<MushroomType, Item> SPORE_BALLS = forEachType(type ->
			registerItem(type.id() + "_spore_ball", properties -> new SporeBallItem(type, properties), new Item.Properties().stacksTo(16)));
	public static final Map<MushroomType, Item> CAPS = forEachType(type ->
			registerItem(type.id() + "_mushroom_cap", Item::new, new Item.Properties().stacksTo(1).equippable(EquipmentSlot.HEAD)));
	/** The same from every mushling. Repairs the spore chestplate, see its item tag. */
	public static final Item TISSUE = registerItem("mushroom_tissue", MushroomTissueItem::new, new Item.Properties());
	public static final Map<MushroomType, Item> SPAWN_EGGS = forEachType(type ->
			registerItem(type.id() + "_mushling_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(MUSHLINGS.get(type))));

	public static final Block SLOWING_ROOTS = registerRoots("slowing_roots", false);
	public static final Block THORNY_ROOTS = registerRoots("thorny_roots", true);
	public static final ResourceKey<DamageType> THORNS_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("thorny_roots"));

	private Mushrooms() {
	}

	public static void initialize() {
		QualityOfLife.registerLast(PlayerBlockBreakEvents.BEFORE, Mushrooms::beforeBreak);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> SPORES.values().forEach(tab::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			SPORE_BALLS.values().forEach(tab::accept);
			CAPS.values().forEach(tab::accept);
			tab.accept(TISSUE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(tab -> SPAWN_EGGS.values().forEach(tab::accept));
	}

	private static boolean beforeBreak(Level level, Player player, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
		MushroomType type = MushroomType.of(state);

		if (type == null || !(level instanceof ServerLevel serverLevel) || !player.getAbilities().mayBuild
				|| level.getRandom().nextInt(MUSHLING_ODDS) != 0) {
			return true;
		}

		return !turnIntoMushling(serverLevel, pos, type);
	}

	/** Replaces a mushroom with a mushling, so it drops no item. */
	public static boolean turnIntoMushling(ServerLevel level, BlockPos pos, MushroomType type) {
		Mushling mushling = MUSHLINGS.get(type).create(level, EntitySpawnReason.TRIGGERED);

		if (mushling == null) {
			return false;
		}

		level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(level.getBlockState(pos)));
		level.removeBlock(pos, false);
		mushling.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		return level.addFreshEntity(mushling);
	}

	private static EntityType<Mushling> registerMushling(MushroomType type) {
		EntityType<Mushling> entity = registerEntity(type.id() + "_mushling",
				EntityType.Builder.<Mushling>of((entityType, level) -> new Mushling(entityType, level, type), MobCategory.CREATURE)
						.sized(0.6F, 0.9F).clientTrackingRange(10));
		FabricDefaultAttributeRegistry.register(entity, Mushling.createAttributes());
		return entity;
	}

	private static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static Block registerRoots(String name, boolean haveThorns) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, new SlowingRootsBlock(haveThorns, BlockBehaviour.Properties.of()
				.setId(key).sound(SoundType.ROOTS).noCollision().strength(ROOT_HARDNESS, 0.0F).noLootTable().pushReaction(PushReaction.POPPED)));
	}

	public static <T> Map<MushroomType, T> forEachType(Function<MushroomType, T> factory) {
		Map<MushroomType, T> map = new EnumMap<>(MushroomType.class);

		for (MushroomType type : MushroomType.values()) {
			map.put(type, factory.apply(type));
		}

		return map;
	}
}
