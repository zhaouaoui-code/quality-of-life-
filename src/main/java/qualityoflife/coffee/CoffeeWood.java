package qualityoflife.coffee;

import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.item.v1.BlockTransformerHelper;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.block.type.WoodTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.dispenser.BoatDispenseItemBehavior;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.HangingSignItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import qualityoflife.QualityOfLife;

/** The light red-brown wood of the coffee tree. Everything is as with poplar, the newest wood of the game, apart from the colors. */
public final class CoffeeWood {
	/** How long the button of any wood stays pressed. */
	private static final int TICKS_PRESSED = 30;
	private static final MapColor INSIDE = MapColor.DIRT;
	private static final MapColor BARK = MapColor.PODZOL;

	private static final BlockSetType SET = BlockSetTypeBuilder.copyOf(BlockSetType.POPLAR).register(QualityOfLife.id("coffee"));
	private static final WoodType TYPE = WoodTypeBuilder.copyOf(WoodType.POPLAR).register(QualityOfLife.id("coffee"), SET);

	public static final Block LEAVES = registerBlock("coffee_leaves", CoffeeLeavesBlock::new, like(Blocks.OAK_LEAVES), BlockItem::new, plant());
	public static final Block SAPLING = registerBlock("coffee_sapling", properties -> new SaplingBlock(CoffeeTree.GROWER, properties), like(Blocks.OAK_SAPLING), BlockItem::new,
			plant().cookingFuel(ContextIntProviders.COOKING_TIME_DRY_PLANTS));
	public static final Block POTTED_SAPLING = registerBlock("potted_coffee_sapling", properties -> new FlowerPotBlock(SAPLING, properties), like(Blocks.POTTED_OAK_SAPLING));

	public static final Block LOG = registerBlock("coffee_log", RotatedPillarBlock::new, like(Blocks.POPLAR_LOG)
			.mapColor(state -> state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y ? INSIDE : BARK), BlockItem::new, blockFuel());
	public static final Block WOOD = registerBlock("coffee_wood", RotatedPillarBlock::new, like(Blocks.POPLAR_WOOD).mapColor(BARK), BlockItem::new, blockFuel());
	public static final Block STRIPPED_LOG = registerBlock("stripped_coffee_log", RotatedPillarBlock::new, like(Blocks.STRIPPED_POPLAR_LOG).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block STRIPPED_WOOD = registerBlock("stripped_coffee_wood", RotatedPillarBlock::new, like(Blocks.STRIPPED_POPLAR_WOOD).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block PLANKS = registerBlock("coffee_planks", Block::new, like(Blocks.POPLAR_PLANKS).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block STAIRS = registerBlock("coffee_stairs", properties -> new StairBlock(PLANKS.defaultBlockState(), properties), like(Blocks.POPLAR_STAIRS).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block SLAB = registerBlock("coffee_slab", SlabBlock::new, like(Blocks.POPLAR_SLAB).mapColor(INSIDE), BlockItem::new,
			new Item.Properties().cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_SLABS));
	public static final Block FENCE = registerBlock("coffee_fence", FenceBlock::new, like(Blocks.POPLAR_FENCE).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block FENCE_GATE = registerBlock("coffee_fence_gate", properties -> new FenceGateBlock(TYPE, properties), like(Blocks.POPLAR_FENCE_GATE).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block DOOR = registerBlock("coffee_door", properties -> new DoorBlock(SET, properties), like(Blocks.POPLAR_DOOR).mapColor(INSIDE), DoubleHighBlockItem::new,
			new Item.Properties().cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_ITEMS_LARGE));
	public static final Block TRAPDOOR = registerBlock("coffee_trapdoor", properties -> new TrapDoorBlock(SET, properties), like(Blocks.POPLAR_TRAPDOOR).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block PRESSURE_PLATE = registerBlock("coffee_pressure_plate", properties -> new PressurePlateBlock(SET, properties), like(Blocks.POPLAR_PRESSURE_PLATE).mapColor(INSIDE), BlockItem::new, blockFuel());
	public static final Block BUTTON = registerBlock("coffee_button", properties -> new ButtonBlock(SET, TICKS_PRESSED, properties), like(Blocks.POPLAR_BUTTON), BlockItem::new,
			new Item.Properties().cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_ITEMS_EXTRA_SMALL));
	public static final Block SHELF = registerBlock("coffee_shelf", ShelfBlock::new, like(Blocks.POPLAR_SHELF).mapColor(INSIDE), BlockItem::new,
			blockFuel().component(DataComponents.CONTAINER, ItemContainerContents.EMPTY));

	public static final Block WALL_SIGN = registerBlock("coffee_wall_sign", properties -> new WallSignBlock(TYPE, properties), onWall("coffee_sign", Blocks.POPLAR_WALL_SIGN));
	public static final Block SIGN = registerBlock("coffee_sign", properties -> new StandingSignBlock(TYPE, properties), like(Blocks.POPLAR_SIGN).mapColor(INSIDE),
			(block, properties) -> new StandingAndWallBlockItem(block, WALL_SIGN, Direction.DOWN, properties),
			new Item.Properties().stacksTo(16).signText().cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_ITEMS_LARGE));
	public static final Block WALL_HANGING_SIGN = registerBlock("coffee_wall_hanging_sign", properties -> new WallHangingSignBlock(TYPE, properties), onWall("coffee_hanging_sign", Blocks.POPLAR_WALL_HANGING_SIGN));
	public static final Block HANGING_SIGN = registerBlock("coffee_hanging_sign", properties -> new CeilingHangingSignBlock(TYPE, properties), like(Blocks.POPLAR_HANGING_SIGN).mapColor(INSIDE),
			(block, properties) -> new HangingSignItem(block, WALL_HANGING_SIGN, properties),
			new Item.Properties().stacksTo(16).signText().cookingFuel(ContextIntProviders.COOKING_TIME_HANGING_SIGNS));

	public static final EntityType<Boat> BOAT = registerBoat("coffee_boat", (type, level) -> new Boat(type, level, CoffeeWood::boatItem));
	public static final EntityType<ChestBoat> CHEST_BOAT = registerBoat("coffee_chest_boat", (type, level) -> new ChestBoat(type, level, CoffeeWood::chestBoatItem));
	public static final Item BOAT_ITEM = registerBoatItem("coffee_boat", BOAT);
	public static final Item CHEST_BOAT_ITEM = registerBoatItem("coffee_chest_boat", CHEST_BOAT);

	private CoffeeWood() {
	}

	static void initialize() {
		BlockEntityTypes.SIGN.addValidBlock(SIGN);
		BlockEntityTypes.SIGN.addValidBlock(WALL_SIGN);
		BlockEntityTypes.HANGING_SIGN.addValidBlock(HANGING_SIGN);
		BlockEntityTypes.HANGING_SIGN.addValidBlock(WALL_HANGING_SIGN);
		BlockEntityTypes.SHELF.addValidBlock(SHELF);
		BlockTransformerHelper.registerStripping(LOG, STRIPPED_LOG);
		BlockTransformerHelper.registerStripping(WOOD, STRIPPED_WOOD);
		DispenserBlock.registerBehavior(BOAT_ITEM, new BoatDispenseItemBehavior(BOAT));
		DispenserBlock.registerBehavior(CHEST_BOAT_ITEM, new BoatDispenseItemBehavior(CHEST_BOAT));

		FlammableBlockRegistry fire = FlammableBlockRegistry.getDefaultInstance();

		for (Block block : new Block[] {LOG, WOOD, STRIPPED_LOG, STRIPPED_WOOD}) {
			fire.add(block, 5, 5);
		}

		for (Block block : new Block[] {PLANKS, STAIRS, SLAB, FENCE, FENCE_GATE}) {
			fire.add(block, 5, 20);
		}

		fire.add(SHELF, 30, 20);
		fire.add(LEAVES, 30, 60);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(tab -> tab.insertAfter(Items.WARPED_BUTTON,
				LOG, WOOD, STRIPPED_LOG, STRIPPED_WOOD, PLANKS, STAIRS, SLAB, FENCE, FENCE_GATE, DOOR, TRAPDOOR, PRESSURE_PLATE, BUTTON));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(tab -> {
			tab.insertAfter(Items.POPLAR_LOG, LOG);
			tab.insertAfter(Items.YELLOW_POPLAR_LEAVES, LEAVES);
			tab.insertAfter(Items.POPLAR_SAPLING, SAPLING);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> {
			tab.insertAfter(Items.WARPED_SHELF, SHELF);
			tab.insertAfter(Items.WARPED_HANGING_SIGN, SIGN, HANGING_SIGN);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.insertAfter(Items.BAMBOO_CHEST_RAFT, BOAT_ITEM, CHEST_BOAT_ITEM));
	}

	private static BlockBehaviour.Properties like(Block block) {
		return BlockBehaviour.Properties.ofFullCopy(block);
	}

	/** Has the name of the sign that stands or hangs, and drops the same. */
	private static BlockBehaviour.Properties onWall(String name, Block block) {
		return like(block).mapColor(INSIDE).overrideDescription("block.%s.%s".formatted(QualityOfLife.MOD_ID, name))
				.overrideLootTable(Optional.of(ResourceKey.create(Registries.LOOT_TABLE, QualityOfLife.id("blocks/" + name))));
	}

	private static Item.Properties plant() {
		return new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_LOW);
	}

	private static Item.Properties blockFuel() {
		return new Item.Properties().cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_BLOCKS);
	}

	static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties,
			BiFunction<Block, Item.Properties, Item> itemFactory, Item.Properties itemProperties) {
		Block block = registerBlock(name, factory, properties);
		registerItem(name, propertiesWithId -> itemFactory.apply(block, propertiesWithId), itemProperties.useBlockDescriptionPrefix());
		return block;
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static <T extends AbstractBoat> EntityType<T> registerBoat(String name, EntityType.EntityFactory<T> factory) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(factory, MobCategory.MISC).noLootTable()
				.sized(EntityTypes.POPLAR_BOAT.getWidth(), EntityTypes.POPLAR_BOAT.getHeight()).eyeHeight(EntityTypes.POPLAR_BOAT.getHeight())
				.clientTrackingRange(EntityTypes.POPLAR_BOAT.clientTrackingRange()).build(key));
	}

	private static Item registerBoatItem(String name, EntityType<? extends AbstractBoat> type) {
		return registerItem(name, properties -> new BoatItem(type, properties), new Item.Properties().stacksTo(1).cookingFuel(ContextIntProviders.COOKING_TIME_BOATS));
	}

	private static Item boatItem() {
		return BOAT_ITEM;
	}

	private static Item chestBoatItem() {
		return CHEST_BOAT_ITEM;
	}
}
