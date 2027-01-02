package qualityoflife.colory;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The large caves of some land, seen from afar. To ask for each block of it took longest of all when a place for a Colory was
 * looked for. So this only asks at every eighth one. In between, the land changes evenly.
 */
final class Rooms implements ColoryLand {
	private static final int STEP = 8;
	/** So far beyond the places that it looks for it knows the land, and so far above them. */
	private static final int EDGE = 16;
	private static final int ABOVE = 8;
	/** How dense the land is where a ferrite cave changes it. */
	private static final float EVEN = 0.1F;
	/** How many of the 8 around one have to be open, or it is in a narrow cave. */
	private static final int MIN_OPEN = 3;
	/** How far the wall is at least and at most from such a block. */
	private static final int NEAREST = 6;
	private static final int FURTHEST = 24;
	/** Where in front of the wall the floor has the height of the Colory. */
	private static final int FRONT = 8;

	private final LandAhead land;
	private final DensityVolume volume;
	private final float[] density;

	Rooms(LandAhead land) {
		this.land = land;
		BoundingBox middles = land.middles();
		int minX = Math.floorDiv(middles.minX() - EDGE, STEP) * STEP;
		int minY = Math.floorDiv(middles.minY(), STEP) * STEP;
		int minZ = Math.floorDiv(middles.minZ() - EDGE, STEP) * STEP;
		volume = new DensityVolume(Math.ceilDiv(middles.maxX() + EDGE - minX, STEP) + 1, Math.ceilDiv(middles.maxY() + ABOVE - minY, STEP) + 1, Math.ceilDiv(middles.maxZ() + EDGE - minZ, STEP) + 1, minX, minY, minZ, STEP, STEP, STEP);
		density = new float[volume.size()];
		DensityBuffer corners = Clock.time("new 4 density", () -> land.corners(volume));

		for (int x = 0; x < volume.sizeX(); x++) {
			for (int z = 0; z < volume.sizeZ(); z++) {
				for (int y = 0; y < volume.sizeY(); y++) {
					int index = volume.indexUnchecked(x, y, z);
					byte before = corners.get(index) > 0.0F ? ROCK : AIR;
					byte after = land.withFerriteCaves(volume.blockX(x), volume.blockY(y), volume.blockZ(z), before);
					density[index] = after == before ? corners.get(index) : after == ROCK ? EVEN : -EVEN;
				}
			}
		}
	}

	private boolean isOpen(int x, int y, int z) {
		return x >= 0 && x < volume.sizeX() && y >= 0 && y < volume.sizeY() && z >= 0 && z < volume.sizeZ() && density[volume.indexUnchecked(x, y, z)] <= 0.0F;
	}

	/** Where a Colory may fit into the wall of one of them. */
	List<ColorySites.Site> findSites(long seed) {
		ColorySites sites = new ColorySites(this);
		Random random = new Random(seed);
		List<ColorySites.Site> found = new ArrayList<>();

		for (int x = 0; x < volume.sizeX(); x++) {
			for (int z = 0; z < volume.sizeZ(); z++) {
				for (int y = 1; y < volume.sizeY(); y++) {
					int index = volume.indexUnchecked(x, y, z);

					if (!isOpen(x, y, z) || isOpen(x, y - 1, z) || countOpen(x, y, z) < MIN_OPEN) {
						continue;
					}

					Clock.count("floors", 1);

					if (land.ifOpen(volume.blockX(x), volume.blockY(y), volume.blockZ(z)) == FLUID) {
						Clock.count("floors wet", 1);
						continue;
					}

					float below = density[volume.indexUnchecked(x, y - 1, z)];
					int floor = (int) Math.floor(volume.blockY(y - 1) + STEP * below / (below - density[index])) + 1;
					findWalls(sites, volume.blockX(x), floor, volume.blockZ(z), random, found);
				}
			}
		}

		Clock.count("sites far", found.size());
		return ColorySites.best(found);
	}

	private int countOpen(int x, int y, int z) {
		int open = 0;

		for (int side = 0; side < 9; side++) {
			open += side != 4 && isOpen(x + side % 3 - 1, y, z + side / 3 - 1) ? 1 : 0;
		}

		return open;
	}

	/** Goes back from a place on the floor to the walls around it. */
	private void findWalls(ColorySites sites, int fromX, int floor, int fromZ, Random random, List<ColorySites.Site> found) {
		for (int turn = 0; turn < ColorySites.TURNS; turn++) {
			int wall = 2;

			while (wall <= FURTHEST && !isRock((int) Math.round(fromX - wall * ColorySites.wayX(turn)), floor + 2, (int) Math.round(fromZ - wall * ColorySites.wayZ(turn)))) {
				wall += 2;
			}

			if (wall < NEAREST || wall > FURTHEST) {
				continue;
			}

			// The wall isn't even, so a little further back or in front it may fit better.
			for (int far = wall - 2; far <= wall + 2; far += 2) {
				int x = (int) Math.round(fromX - far * ColorySites.wayX(turn));
				int z = (int) Math.round(fromZ - far * ColorySites.wayZ(turn));
				int y = land.middles().isInside(x, floor, z) ? sites.floor(x, floor, z, turn, FRONT) : ColorySites.NO_FLOOR;
				double score = y == ColorySites.NO_FLOOR ? 0.0 : sites.lookAt(x, y, z, turn);

				if (score > 0.0) {
					found.add(new ColorySites.Site(x, y, z, turn, score + 0.2 * random.nextDouble()));
				}
			}
		}
	}

	/** Whether no water or lava is seen from here near a place. */
	boolean isDry(ColorySites.Site site) {
		for (int deep = -ColorySites.DRY; deep <= ColorySites.DEEP; deep += 3) {
			for (int aside = -ColorySites.DRY; aside <= ColorySites.DRY; aside += 3) {
				for (int up = -2; up <= 12; up += 3) {
					int x = site.x(deep, aside);
					int z = site.z(deep, aside);

					if (!isRock(x, site.y() + up, z) && land.ifOpen(x, site.y() + up, z) == FLUID) {
						return false;
					}
				}
			}
		}

		return true;
	}

	/** Beyond its edge everything counts as rock. */
	@Override
	public byte at(int x, int y, int z) {
		x -= volume.minBlockX();
		y -= volume.minBlockY();
		z -= volume.minBlockZ();

		if (x < 0 || y < 0 || z < 0 || x >= STEP * (volume.sizeX() - 1) || y >= STEP * (volume.sizeY() - 1) || z >= STEP * (volume.sizeZ() - 1)) {
			return ROCK;
		}

		int cellX = x / STEP;
		int cellY = y / STEP;
		int cellZ = z / STEP;
		float partX = (float) (x % STEP) / STEP;
		float partY = (float) (y % STEP) / STEP;
		float low = across(cellX, cellY, cellZ, partX, partY);
		float high = across(cellX, cellY, cellZ + 1, partX, partY);
		return low + (high - low) * (z % STEP) / STEP > 0.0F ? ROCK : AIR;
	}

	private float across(int cellX, int cellY, int cellZ, float partX, float partY) {
		float low = between(cellX, cellY, cellZ, partX);
		return low + (between(cellX, cellY + 1, cellZ, partX) - low) * partY;
	}

	private float between(int cellX, int cellY, int cellZ, float partX) {
		float low = density[volume.indexUnchecked(cellX, cellY, cellZ)];
		return low + (density[volume.indexUnchecked(cellX + 1, cellY, cellZ)] - low) * partX;
	}
}
