package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/** Draws stems, branches and roots along a curve, in steps that touch each other with a whole side. */
final class CrookedWood {
	/** Where a curve is after this part of it, from 0 to 1. */
	interface Curve {
		Cell at(double part);
	}

	private CrookedWood() {
	}

	/** A trunk, which needs every block of its way. Returns its last block. */
	static Cell drawTrunk(PlantShape plant, Cell from, int steps, Curve curve) {
		List<Cell> path = path(from, steps, curve);

		for (int i = 0; i < path.size(); i++) {
			plant.trunk(path.get(i), bark(from, path, i));
		}

		return path.getLast();
	}

	/** Draws wood that ends where something is in its way. Returns its last block, which is {@code from} if there was no room at all. */
	static Cell draw(PlantShape plant, Cell from, int steps, Curve curve) {
		List<Cell> path = path(from, steps, curve);
		PlantPart holder = plant.get(from);

		// What it should grow out of may itself have had no room.
		if (holder == null || !holder.isTrunk()) {
			plant.lose(path.size());
			return from;
		}

		for (int i = 0; i < path.size(); i++) {
			if (!plant.branch(path.get(i), bark(from, path, i))) {
				plant.lose(path.size() - i - 1);
				return i == 0 ? from : path.get(i - 1);
			}
		}

		return path.isEmpty() ? from : path.getLast();
	}

	/** Where wood goes straight on, its bark runs the same way. At a bend there is bark on every side, or a cut end would show. */
	private static PlantPart bark(Cell from, List<Cell> path, int i) {
		Cell last = i == 0 ? from : path.get(i - 1);
		Cell cell = path.get(i);

		if (i + 1 == path.size() || !path.get(i + 1).equals(cell.offset(cell.x() - last.x(), cell.y() - last.y(), cell.z() - last.z()))) {
			return PlantPart.WOOD;
		}

		return cell.x() != last.x() ? PlantPart.LOG_X : cell.y() != last.y() ? PlantPart.LOG_Y : PlantPart.LOG_Z;
	}

	/** The way of the curve, without the block it starts from. */
	static List<Cell> path(Cell from, int steps, Curve curve) {
		List<Cell> path = new ArrayList<>();
		Cell last = from;

		for (int i = 1; i <= steps; i++) {
			Cell to = curve.at((double) i / steps);

			while (!last.equals(to)) {
				int x = Integer.signum(to.x() - last.x());
				int y = Integer.signum(to.y() - last.y());
				int z = Integer.signum(to.z() - last.z());
				last = x != 0 ? last.offset(x, 0, 0) : z != 0 ? last.offset(0, 0, z) : last.offset(0, y, 0);
				path.add(last);
			}
		}

		return path;
	}

	static Cell cell(double x, double y, double z) {
		return new Cell((int) Math.round(x), (int) Math.round(y), (int) Math.round(z));
	}
}
