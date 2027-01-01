package qualityoflife.ferrite;

import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * What a cave has in its walls before it is in any land.
 *
 * @param walls how many blocks of rock one sees
 * @param iron all iron ferrite, also what one doesn't see
 * @param ores how many blocks of ordinary ore one sees
 */
public record CaveContents(int walls, int iron, int ores) {
	public static CaveContents of(FerriteCavePiece cave) {
		CaveModel model = cave.model();
		BoundingBox box = cave.cave();
		int walls = 0;
		int iron = 0;
		int ores = 0;
		// With an empty block around it.
		int high = model.sizeY + 2;
		int deep = model.sizeZ + 2;
		byte[] cells = new byte[(model.sizeX + 2) * deep * high];
		byte[] column = new byte[model.sizeY];

		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				model.column(x, z, column);
				System.arraycopy(column, 0, cells, ((x - box.minX() + 1) * deep + z - box.minZ() + 1) * high + 1, model.sizeY);
			}
		}

		for (int cell = deep * high; cell < cells.length - deep * high; cell++) {
			if (CaveModel.isHollow(cells[cell])) {
				continue;
			}

			iron += cells[cell] == CaveModel.IRON ? 1 : 0;

			if (CaveModel.isHollow(cells[cell - 1]) || CaveModel.isHollow(cells[cell + 1]) || CaveModel.isHollow(cells[cell - high]) || CaveModel.isHollow(cells[cell + high])
					|| CaveModel.isHollow(cells[cell - deep * high]) || CaveModel.isHollow(cells[cell + deep * high])) {
				walls++;
				ores += cells[cell] == CaveModel.ORE ? 1 : 0;
			}
		}

		return new CaveContents(walls, iron, ores);
	}
}
