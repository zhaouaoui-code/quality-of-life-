package qualityoflife.lightning;

import java.util.function.Function;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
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

	public static final BlockEntityType<TeslaCoilBlockEntity> TESLA_COIL_ENTITY = registerBlockEntity("tesla_coil", TeslaCoilBlockEntity::new, TESLA_COIL);
	public static final BlockEntityType<BatteryBlockEntity> BATTERY_ENTITY = registerBlockEntity("battery", BatteryBlockEntity::new, BATTERY);

	public static final EntityType<ElectrifiedFloor> ELECTRIFIED_FLOOR = registerEntity("electrified_floor",
			EntityType.Builder.<ElectrifiedFloor>of(ElectrifiedFloor::new, MobCategory.MISC)
					.sized(ElectrifiedFloor.SIZE, 0.25F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(10).updateInterval(20));
	public static final EntityType<ShockArcs> SHOCK_ARCS = registerEntity("shock_arcs",
			EntityType.Builder.<ShockArcs>of(ShockArcs::new, MobCategory.MISC)
					.sized(0.5F, 0.5F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(10).updateInterval(5));
	public static final EntityType<LightningBall> THROWN_LIGHTNING_BALL = registerEntity("lightning_ball",
			EntityType.Builder.<LightningBall>of(LightningBall::new, MobCategory.MISC)
					.sized(0.25F, 0.25F).noLootTable().clientTrackingRange(4).updateInterval(10));

	/** How often a weapon can still strike like lightning. Only a charged weapon has it. */
	public static final DataComponentType<LightningCharge> CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, QualityOfLife.id("lightning_charge"),
			DataComponentType.<LightningCharge>builder().persistent(LightningCharge.CODEC)
					.networkSynchronized(LightningCharge.STREAM_CODEC).ignoreSwapAnimation().build());
	/** How many ticks a battery can still power a floor. An empty one does not have it. */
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
	public static final ResourceKey<DamageType> FLOOR_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("electrified_floor"));

	private Lightning() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(tab -> {
			tab.accept(COPPER_WIRE);
			tab.accept(TESLA_COIL);
			tab.accept(BATTERY);
			tab.accept(RESISTOR);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(LIGHTNING_BALL));
		LightningNetwork.initialize();
		ChargedWeapons.initialize();
	}

	/** Registers a block and the item that places it. */
	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		registerItem(name, itemProperties -> new BlockItem(block, itemProperties), new Item.Properties().useBlockDescriptionPrefix());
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
