package qualityoflife.corn;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.loot.LootTable;

import qualityoflife.QualityOfLife;
import qualityoflife.building.TeleportCommand;

/** A maze of corn stalks beside villages, with a scarecrow in the middle. */
public final class CornMaze {
	static final String NAME = "corn_maze";
	static final StructureType<CornMazeStructure> STRUCTURE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, QualityOfLife.id(NAME), () -> CornMazeStructure.CODEC);
	static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, QualityOfLife.id(NAME), (StructurePieceType.ContextlessType) CornMazePiece::new);
	static final TagKey<Structure> VILLAGES = TagKey.create(Registries.STRUCTURE, QualityOfLife.id("villages_with_corn_maze"));
	static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, QualityOfLife.id("chests/" + NAME));

	private CornMaze() {
	}

	static void initialize() {
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, QualityOfLife.id("beside"), VillagePlacement.CODEC);
		TeleportCommand.register(NAME, MazeArrival::arrive);
		MazeGuide.initialize();
	}
}
