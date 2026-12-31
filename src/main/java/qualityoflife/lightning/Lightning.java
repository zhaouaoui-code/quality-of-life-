package qualityoflife.lightning;

import java.util.function.BiFunction;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import qualityoflife.QualityOfLife;

/** Lightning that is led away from a lightning rod, and everything that can be done with it. */
public final class Lightning {
	/** Four times as many as a trident. */
	private static final int HAMMER_USES = 1000;

	public static final Block COPPER_WIRE = registerBlock("copper_wire", CopperWireBlock::new, BlockBehaviour.Properties.of()
			.noCollision().instabreak().sound(SoundType.COPPER).pushReaction(PushReaction.POPPED)
			.lightLevel(state -> state.getValue(CopperWireBlock.LIT) ? 7 : 0));
	public static final Block TESLA_COIL = registerBlock("tesla_coil", TeslaCoilBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_ORANGE).strength(3.0F, 6.0F).sound(SoundType.COPPER).noOcclusion()
			.lightLevel(state -> state.getValue(TeslaCoilBlock.LIT) ? 12 : 0));
	public static final Block BATTERY = registerBlock("battery", BatteryBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.GOLD).strength(3.0F, 6.0F).sound(SoundType.COPPER).noOcclusion());
	public static final Block RESISTOR = registerBlock("resistor", ResistorBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_ORANGE).strength(0.5F).sound(SoundType.COPPER).noOcclusion());
	/** What can't destroy a hammer that lies on the ground. */
	private static final TagKey<DamageType> HAMMER_RESISTS = TagKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("thors_hammer_resists"));
	/** Explosions can't move it, and it drops by itself. */
	public static final Block THORS_HAMMER = registerBlock("thors_hammer", ThorsHammerBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(3.0F, 1200.0F).sound(SoundType.HEAVY_CORE).noOcclusion().noLootTable()
			.lightLevel(state -> state.getValue(ThorsHammerBlock.LIT) ? 10 : 0), ThorsHammerItem::new, new Item.Properties()
			.durability(HAMMER_USES).repairable(Items.END_ROD).rarity(Rarity.EPIC)
			.delayedComponent(DataComponents.DAMAGE_RESISTANT, registries -> new DamageResistant(
					registries.get(HAMMER_RESISTS).orElseGet(() -> registries.getOrThrow(DamageTypeTags.IS_FIRE))))
			.attributes(TridentItem.createAttributes()).component(DataComponents.TOOL, TridentItem.createToolProperties())
			.component(DataComponents.WEAPON, new Weapon(1)));

	public static final BlockEntityType<TeslaCoilBlockEntity> TESLA_COIL_ENTITY = registerBlockEntity("tesla_coil", TeslaCoilBlockEntity::new, TESLA_COIL);
	public static final BlockEntityType<BatteryBlockEntity> BATTERY_ENTITY = registerBlockEntity("battery", BatteryBlockEntity::new, BATTERY);
	public static final BlockEntityType<ThorsHammerBlockEntity> THORS_HAMMER_ENTITY = registerBlockEntity("thors_hammer", ThorsHammerBlockEntity::new, THORS_HAMMER);

	public static final EntityType<ElectrifiedFloor> ELECTRIFIED_FLOOR = registerEntity("electrified_floor",
			EntityType.Builder.<ElectrifiedFloor>of(ElectrifiedFloor::new, MobCategory.MISC)
					.sized(ElectrifiedFloor.SIZE, 0.25F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(10).updateInterval(20));
	public static final EntityType<ShockArcs> SHOCK_ARCS = registerEntity("shock_arcs",
			EntityType.Builder.<ShockArcs>of(ShockArcs::new, MobCategory.MISC)
					.sized(0.5F, 0.5F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(10).updateInterval(5));
	public static final EntityType<LightningBall> THROWN_LIGHTNING_BALL = registerEntity("lightning_ball",
			EntityType.Builder.<LightningBall>of(LightningBall::new, MobCategory.MISC)
					.sized(0.25F, 0.25F).noLootTable().clientTrackingRange(4).updateInterval(10));
	public static final EntityType<ThrownHammer> THROWN_HAMMER = registerEntity("thors_hammer",
			EntityType.Builder.<ThrownHammer>of(ThrownHammer::new, MobCategory.MISC)
					.sized(0.5F, 0.5F).eyeHeight(0.13F).noLootTable().fireImmune().clientTrackingRange(6).updateInterval(20));
	public static final EntityType<GroundSlam> GROUND_SLAM = registerEntity("ground_slam",
			EntityType.Builder.<GroundSlam>of(GroundSlam::new, MobCategory.MISC)
					.sized(2.0F * GroundSlam.RADIUS, 1.0F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(6).updateInterval(20));
	/** Seen from where it hits too. */
	public static final EntityType<HammerBolt> HAMMER_BOLT = registerEntity("hammer_bolt",
			EntityType.Builder.<HammerBolt>of(HammerBolt::new, MobCategory.MISC)
					.sized(0.5F, 0.5F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(16).updateInterval(20));

	/** How often a weapon can still strike like lightning. Only a charged weapon has it. */
	public static final DataComponentType<LightningCharge> CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, QualityOfLife.id("lightning_charge"),
			DataComponentType.<LightningCharge>builder().persistent(LightningCharge.CODEC)
					.networkSynchronized(LightningCharge.STREAM_CODEC).ignoreSwapAnimation().build());
	/** Until version 1.3.0 batteries kept their charge as items. It does nothing any more, but without it these items could not be loaded. */
	public static final DataComponentType<Integer> BATTERY_CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, QualityOfLife.id("battery_charge"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(1, BatteryBlockEntity.FULL))
					.networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation().build());

	public static final Item LIGHTNING_BALL = registerItem("lightning_ball", LightningBallItem::new, new Item.Properties().stacksTo(16));

	/** A mob that was struck by a charged weapon. */
	public static final Holder<MobEffect> SHOCKED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, QualityOfLife.id("shocked"), new ShockEffect());

	/** Weapons that a tesla coil can charge. */
	public static final TagKey<Item> CHARGEABLE = TagKey.create(Registries.ITEM, QualityOfLife.id("chargeable"));
	/** Blocks that make a floor lightning can run through. */
	public static final TagKey<Block> ELECTRIFIABLE = TagKey.create(Registries.BLOCK, QualityOfLife.id("electrifiable"));
	/** Floors that stun more often than others: gold one and a half times, and netherite twice as often. */
	public static final TagKey<Block> STUNS_MORE_OFTEN = TagKey.create(Registries.BLOCK, QualityOfLife.id("stuns_more_often"));
	public static final TagKey<Block> STUNS_TWICE_AS_OFTEN = TagKey.create(Registries.BLOCK, QualityOfLife.id("stuns_twice_as_often"));
	public static final ResourceKey<DamageType> FLOOR_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("electrified_floor"));
	public static final ResourceKey<DamageType> HAMMER_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("thors_hammer"));
	public static final ResourceKey<DamageType> SLAM_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("ground_slam"));
	/** Unlike the smash of a mace it pushes nobody away. */
	public static final ResourceKey<DamageType> LANDING_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("hammer_landing"));
	public static final ResourceKey<DamageType> BOLT_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("hammer_bolt"));
	public static final ResourceKey<DamageType> BOLT_ARC_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("hammer_bolt_arc"));

	private Lightning() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(tab -> {
			tab.accept(COPPER_WIRE);
			tab.accept(TESLA_COIL);
			tab.accept(BATTERY);
			tab.accept(RESISTOR);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			tab.accept(THORS_HAMMER);
			tab.accept(LIGHTNING_BALL);
		});
		LightningNetwork.initialize();
		ChargedWeapons.initialize();
		ThorsHammerItem.initialize();
		ThrownHammer.initialize();
		ReturningHammers.initialize();
		GroundSlam.initialize();
		HammerBolt.initialize();
		HammerLeap.initialize();
		TeslaCoilBlock.initialize();
	}

	/** Registers a block and the item that places it. */
	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		return registerBlock(name, factory, properties, BlockItem::new, new Item.Properties());
	}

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

	private static <T extends BlockEntity> BlockEntityType<T> registerBlockEntity(String name, FabricBlockEntityTypeBuilder.Factory<T> factory, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, QualityOfLife.id(name), FabricBlockEntityTypeBuilder.create(factory, block).build());
	}

	private static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}
}
