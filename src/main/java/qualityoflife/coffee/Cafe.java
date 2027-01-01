package qualityoflife.coffee;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import qualityoflife.QualityOfLife;
import qualityoflife.building.Building;
import qualityoflife.building.TeleportCommand;

/** A small coffee shop in savannas, where a barista sells coffee through a window. */
public final class Cafe {
	/** It reaches 4 blocks from its middle to each side, and the last two of them are a terrace. */
	public static final Building BUILDING = new Building("cafe", 3, 1.5, 10, 6, 20, 4, 3);
	public static final StructureType<CafeStructure> STRUCTURE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, QualityOfLife.id("cafe"), () -> CafeStructure.CODEC);
	public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, QualityOfLife.id("cafe"),
			(StructurePieceType.StructureTemplateType) CafePiece::new);

	private Cafe() {
	}

	static void initialize() {
		TeleportCommand.register(BUILDING);
	}
}
