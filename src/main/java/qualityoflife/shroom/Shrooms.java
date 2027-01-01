package qualityoflife.shroom;

import java.util.Map;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import qualityoflife.QualityOfLife;
import qualityoflife.building.Building;
import qualityoflife.building.TeleportCommand;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;

/** The mushroom hut, the spore heart in it, the boss that it brings to life, and the chestplate that he leaves behind. */
public final class Shrooms {
	public static final SoundEvent SHROOMLORD_AMBIENT = registerSound("entity.shroomlord.ambient");
	public static final SoundEvent SHROOMLORD_HURT = registerSound("entity.shroomlord.hurt");
	public static final SoundEvent SHROOMLORD_DEATH = registerSound("entity.shroomlord.death");
	public static final SoundEvent SHROOMLORD_AWAKEN = registerSound("entity.shroomlord.awaken");
	public static final SoundEvent SHROOMLORD_ROAR = registerSound("entity.shroomlord.roar");
	public static final SoundEvent SHROOMLORD_CHARGE = registerSound("entity.shroomlord.charge");
	public static final SoundEvent SHROOMLORD_SHOOT = registerSound("entity.shroomlord.shoot");
	public static final SoundEvent SHROOMLORD_SMASH = registerSound("entity.shroomlord.smash");
	public static final SoundEvent SHROOMLORD_BURROW = registerSound("entity.shroomlord.burrow");
	public static final SoundEvent SPORE_BURST = registerSound("entity.shroomlord_spore.burst");
	/** When a spore chestplate helps its wearer. */
	public static final SoundEvent CHESTPLATE_HELP = registerSound("item.spore_chestplate.help");

	/** Of the spores that the shroomlord shoots. His fists do the damage of any other monster. */
	public static final ResourceKey<DamageType> SHROOMLORD_SPORE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("shroomlord_spore"));
	/** Those that burst out of him when he is weak. They fly everywhere at once, so they are no projectile. */
	public static final ResourceKey<DamageType> GREEN_SPORES_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("green_spores"));

	public static final EntityType<Shroomlord> SHROOMLORD = registerEntity("shroomlord",
			EntityType.Builder.<Shroomlord>of(Shroomlord::new, MobCategory.MONSTER).sized(1.8F, 3.6F).eyeHeight(2.1F).fireImmune().clientTrackingRange(10).notInPeaceful());
	public static final EntityType<ShroomlordSpore> SHROOMLORD_SPORE = registerEntity("shroomlord_spore",
			EntityType.Builder.<ShroomlordSpore>of(ShroomlordSpore::new, MobCategory.MISC).sized(0.5F, 0.5F).noLootTable().clientTrackingRange(6).updateInterval(10));
	/** Those that the shroomlord calls. They are types of their own, so that nothing changes for all other mushlings. */
	public static final Map<MushroomType, EntityType<AngryMushling>> ANGRY_MUSHLINGS = Mushrooms.forEachType(kind -> registerEntity("angry_" + kind.id() + "_mushling",
			EntityType.Builder.<AngryMushling>of((type, level) -> new AngryMushling(type, level, kind), MobCategory.MONSTER)
					.sized(0.6F, 0.9F).noLootTable().clientTrackingRange(10).notInPeaceful()));

	/** Only found in mushroom huts. With mushroom stems below and on two sides it waits for a mushroom cap. */
	public static final Block SPORE_HEART = registerBlock("spore_heart", SporeHeartBlock::new, BlockBehaviour.Properties.of()
			.strength(3.0F, 6.0F).sound(SoundType.SHROOMLIGHT).lightLevel(state -> 9));

	/** As tough as netherite, and it protects better than iron, but worse than diamond. Only its number for the chestplate is ever used, and nothing enchants it. */
	private static final ArmorMaterial SPORE_ARMOR = new ArmorMaterial(37, ArmorMaterials.makeDefense(2, 5, 7, 2, 9), 0, SoundEvents.ARMOR_EQUIP_GENERIC, 1.0F, 0.0F,
			TagKey.create(Registries.ITEM, QualityOfLife.id("repairs_spore_armor")), ResourceKey.create(EquipmentAssets.ROOT_ID, QualityOfLife.id("spore")));

	public static final Item SPORE_HEART_ITEM = registerItem("spore_heart", properties -> new BlockItem(SPORE_HEART, properties),
			new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON));
	public static final Item SPORE_CHESTPLATE = registerItem("spore_chestplate", SporeChestplateItem::new,
			chestplateWithoutEnchantments(SPORE_ARMOR).fireResistant().rarity(Rarity.EPIC));
	public static final Item SHROOMLORD_SPAWN_EGG = registerItem("shroomlord_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(SHROOMLORD));

	/** It reaches 13 blocks from its middle to each side, its door is 8 blocks away and 4 blocks high, and a path leads to it. */
	public static final Building HUT = new Building("mushroom_hut", 9, 2.5, 18, 15, 26, 12, 11, 10);
	public static final StructureType<MushroomHutStructure> MUSHROOM_HUT = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, QualityOfLife.id("mushroom_hut"), () -> MushroomHutStructure.CODEC);
	public static final StructurePieceType MUSHROOM_HUT_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, QualityOfLife.id("mushroom_hut"),
			(StructurePieceType.StructureTemplateType) MushroomHutPiece::new);

	private Shrooms() {
	}

	public static void initialize() {
		FabricDefaultAttributeRegistry.register(SHROOMLORD, Shroomlord.createAttributes());
		ANGRY_MUSHLINGS.values().forEach(type -> FabricDefaultAttributeRegistry.register(type, AngryMushling.createAttributes()));
		TeleportCommand.register(HUT);
		SporeChestplate.initialize();
		SporeHeartBlock.initialize();

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(tab -> tab.accept(SPORE_HEART_ITEM));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(SPORE_CHESTPLATE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(tab -> tab.accept(SHROOMLORD_SPAWN_EGG));
	}

	/** The same as {@link Item.Properties#humanoidArmor}, but without what an enchanting table asks for. Anvils ask the tags for enchantments, and it is in none of them. No mob can wear it. */
	private static Item.Properties chestplateWithoutEnchantments(ArmorMaterial material) {
		return new Item.Properties().durability(ArmorType.CHESTPLATE.getDurability(material.durability())).attributes(material.createAttributes(ArmorType.CHESTPLATE))
				.component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.CHEST).setEquipSound(material.equipSound()).setAsset(material.assetId())
						.setAllowedEntities(EntityTypes.PLAYER, EntityTypes.MANNEQUIN, EntityTypes.ARMOR_STAND).build())
				.repairable(material.repairIngredient());
	}

	private static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static SoundEvent registerSound(String name) {
		Identifier id = QualityOfLife.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
