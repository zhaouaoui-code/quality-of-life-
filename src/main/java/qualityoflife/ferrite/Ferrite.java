package qualityoflife.ferrite;

import java.util.function.BiFunction;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;

import qualityoflife.QualityOfLife;
import qualityoflife.building.TeleportCommand;

/** Ferrite and what is found in it, in caves below cherry groves. */
public final class Ferrite {
	public static final Block FERRITE = register("ferrite", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.TUFF).mapColor(MapColor.DEEPSLATE), BlockItem::new);
	public static final Block IRON_FERRITE = register("iron_ferrite", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_ORE).mapColor(MapColor.DEEPSLATE).sound(SoundType.TUFF), BlockItem::new);
	public static final Block THERMITE = register("thermite", ThermiteBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.TUFF).mapColor(MapColor.TERRACOTTA_BROWN), ThermiteItem::new);
	/** Nobody can hold it, mine it or push it away. */
	public static final Block BURNING_THERMITE = registerBlock("burning_thermite", BurningThermiteBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.FIRE).sound(SoundType.TUFF)
			.strength(-1.0F, 3600000.0F).noLootTable().lightLevel(state -> 15).emissiveRendering(state -> true).isValidSpawn((state, level, pos, type) -> false)
			.isRedstoneConductor((state, level, pos) -> true));
	public static final ResourceKey<Structure> CAVE = ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id(CaveArrival.NAME));
	public static final StructureType<FerriteCaveStructure> CAVE_TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, QualityOfLife.id(CaveArrival.NAME), () -> FerriteCaveStructure.CODEC);
	public static final StructurePieceType CAVE_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, QualityOfLife.id(CaveArrival.NAME), (StructurePieceType.ContextlessType) FerriteCavePiece::new);
	public static final SoundEvent THERMITE_BURNS = registerSound("block.thermite.burn");

	private Ferrite() {
	}

	public static void initialize() {
		FerriteBlocks.initialize();
		TeleportCommand.register(CaveArrival.NAME, CaveArrival::arrive);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(tab -> {
			tab.insertAfter(Items.TUFF, FERRITE, THERMITE);
			tab.insertAfter(Items.DEEPSLATE_IRON_ORE, IRON_FERRITE);
		});
	}

	static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties, BiFunction<Block, Item.Properties, Item> item) {
		Block block = registerBlock(name, factory, properties);
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		Registry.register(BuiltInRegistries.ITEM, key, item.apply(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
		return block;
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
