package qualityoflife.ferrite;

import net.minecraft.world.level.levelgen.structure.StructureStart;

import qualityoflife.colory.ColoryLand;

/** What a ferrite cave makes of the land, for those who plan something in it before it is there. */
public final class FerriteLand {
	private FerriteLand() {
	}

	/** @param kind what the land has there without the cave, one of those in {@link ColoryLand} */
	public static byte change(StructureStart cave, int x, int y, int z, byte kind) {
		return switch (FerriteCavePiece.of(cave).model().at(x, y, z)) {
			case CaveModel.LAND -> kind;
			case CaveModel.AIR, CaveModel.OPEN, CaveModel.PETALS, CaveModel.VINE -> ColoryLand.AIR;
			case CaveModel.WATER -> ColoryLand.FLUID;
			case CaveModel.ROCK -> ColoryLand.ROCK;
			default -> kind == ColoryLand.FLUID ? ColoryLand.ROCK : kind;
		};
	}
}
