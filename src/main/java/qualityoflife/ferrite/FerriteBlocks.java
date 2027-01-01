package qualityoflife.ferrite;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;

import qualityoflife.QualityOfLife;

/** What players make of ferrite to build with. All of it is as strong as ferrite. The land has none of it, so it never counts as natural rock. */
public final class FerriteBlocks {
	/** How long a button of stone stays pressed. */
	private static final int TICKS_PRESSED = 20;
	private static final BlockSetType SET = BlockSetTypeBuilder.copyOf(BlockSetType.POLISHED_BLACKSTONE).soundType(SoundType.TUFF).register(QualityOfLife.id("ferrite"));

	public static final Block POLISHED = registerCube("polished_ferrite");
	public static final Block BRICKS = registerCube("ferrite_bricks");
	public static final Block CRACKED_BRICKS = registerCube("cracked_ferrite_bricks");
	public static final Block TILES = registerCube("ferrite_tiles");
	public static final Block CHISELED = registerCube("chiseled_ferrite");
	public static final Block PILLAR = Ferrite.register("ferrite_pillar", RotatedPillarBlock::new, likeFerrite(), BlockItem::new);
	public static final Block IRONBOUND = registerCube("ironbound_ferrite");

	public static final Shapes SHAPES = registerShapes("ferrite", Ferrite.FERRITE);
	public static final Shapes POLISHED_SHAPES = registerShapes("polished_ferrite", POLISHED);
	public static final Shapes BRICK_SHAPES = registerShapes("ferrite_brick", BRICKS);
	public static final Shapes TILE_SHAPES = registerShapes("ferrite_tile", TILES);

	public static final Block PRESSURE_PLATE = Ferrite.register("polished_ferrite_pressure_plate", properties -> new PressurePlateBlock(SET, properties),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE).mapColor(MapColor.DEEPSLATE), BlockItem::new);
	public static final Block BUTTON = Ferrite.register("polished_ferrite_button", properties -> new ButtonBlock(SET, TICKS_PRESSED, properties),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_BLACKSTONE_BUTTON), BlockItem::new);

	public record Shapes(Block stairs, Block slab, Block wall) {
	}

	private FerriteBlocks() {
	}

	static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(tab -> tab.insertAfter(Items.CHISELED_TUFF_BRICKS,
				Ferrite.FERRITE, SHAPES.stairs, SHAPES.slab, SHAPES.wall, CHISELED,
				POLISHED, POLISHED_SHAPES.stairs, POLISHED_SHAPES.slab, POLISHED_SHAPES.wall, PRESSURE_PLATE, BUTTON, PILLAR, IRONBOUND,
				BRICKS, CRACKED_BRICKS, BRICK_SHAPES.stairs, BRICK_SHAPES.slab, BRICK_SHAPES.wall,
				TILES, TILE_SHAPES.stairs, TILE_SHAPES.slab, TILE_SHAPES.wall));
	}

	private static BlockBehaviour.Properties likeFerrite() {
		return BlockBehaviour.Properties.ofFullCopy(Ferrite.FERRITE);
	}

	private static Block registerCube(String name) {
		return Ferrite.register(name, Block::new, likeFerrite(), BlockItem::new);
	}

	private static Shapes registerShapes(String name, Block block) {
		return new Shapes(Ferrite.register(name + "_stairs", properties -> new StairBlock(block.defaultBlockState(), properties), likeFerrite(), BlockItem::new),
				Ferrite.register(name + "_slab", SlabBlock::new, likeFerrite(), BlockItem::new),
				Ferrite.register(name + "_wall", WallBlock::new, likeFerrite().forceSolidOn(), BlockItem::new));
	}
}
