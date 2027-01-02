package qualityoflife.colory;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The large dry caves of some land, seen from afar. To ask for each block of it takes longest of all when a place for a Colory
 * is looked for. So this only asks at every eighth one, and not where all is under water. In between, the land changes evenly.
 */
final class Rooms implements ColoryLand {
	private static final int STEP = 8;
	/** So far beyond the places that it looks for it knows the land. */
	private static final int EDGE = 8;
	/** So many of these blocks to each side are asked at once. */
	private static final int PART = 5;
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
	private final boolean[] isWet;

	Rooms(LandAhead land) {
		this.land = land;
		BoundingBox middles = land.middles();
		int minX = Math.floorDiv(middles.minX() - EDGE, STEP) * STEP;
		int minY = Math.floorDiv(middles.minY(), STEP) * STEP;
		int minZ = Math.floorDiv(middles.minZ() - EDGE, STEP) * STEP;
		volume = new DensityVolume(Math.ceilDiv(middles.maxX() + EDGE - minX, STEP) + 1, Math.ceilDiv(middles.maxY() + EDGE - minY, STEP) + 1, Math.ceilDiv(middles.maxZ() + EDGE - minZ, STEP) + 1, minX, minY, minZ, STEP, STEP, STEP);
		density = new float[volume.size()];
		isWet = new boolean[volume.size()];
		Clock.time("new 3 water", () -> {
			for (int x = 0; x < volume.sizeX(); x++) {
				for (int z = 0; z < volume.sizeZ(); z++) {
					for (int y = 0; y < volume.sizeY(); y++) {
						int index = volume.indexUnchecked(x, y, z);
						isWet[index] = land.fluid(volume.blockX(x), volume.blockY(y), volume.blockZ(z)) == FLUID;
						density[index] = 1.0F;
						Clock.count("nodes", 1);
						Clock.count("nodes wet", isWet[index] ? 1 : 0);
					}
				}
			}
			return null;
		});
		Clock.time("new 4 density", () -> {
			for (int x = 0; x < volume.sizeX(); x += PART) {
				for (int z = 0; z < volume.sizeZ(); z += PART) {
					look(x, z);
				}
			}
			return null;
		});
	}

	/** Asks for the land of one part, as far up and down as there is something dry. */
	private void look(int fromX, int fromZ) {
		int sizeX = Math.min(PART, volume.sizeX() - fromX);
		int sizeZ = Math.min(PART, volume.sizeZ() - fromZ);
		int lowest = volume.sizeY();
		int highest = -1;

		for (int y = 0; y < volume.sizeY(); y++) {
			for (int i = 0; i < sizeX * sizeZ; i++) {
				if (land.hasFerriteCave() || !isWet[volume.indexUnchecked(fromX + i / sizeZ, y, fromZ + i % sizeZ)]) {
					lowest = Math.min(lowest, y);
					highest = y;
				}
			}
		}

		if (highest < 0) {
			Clock.count("parts wet", 1);
			return;
		}

		lowest = Math.max(0, lowest - 1);
		highest = Math.min(volume.sizeY() - 1, highest + 1);
		Clock.count("nodes asked", sizeX * sizeZ * (highest - lowest + 1));
		DensityVolume part = new DensityVolume(sizeX, highest - lowest + 1, sizeZ, volume.blockX(fromX), volume.blockY(lowest), volume.blockZ(fromZ), STEP, STEP, STEP);
		DensityBuffer corners = land.corners(part);

		for (int x = 0; x < sizeX; x++) {
			for (int z = 0; z < sizeZ; z++) {
				for (int y = 0; y < part.sizeY(); y++) {
					int index = volume.indexUnchecked(fromX + x, lowest + y, fromZ + z);
					float dense = corners.get(part.indexUnchecked(x, y, z));

					if (land.hasFerriteCave()) {
						byte before = dense > 0.0F ? ROCK : isWet[index] ? FLUID : AIR;
						byte after = land.withFerriteCaves(part.blockX(x), part.blockY(y), part.blockZ(z), before);
						dense = after == before ? dense : after == ROCK ? 0.1F : -0.1F;
						isWet[index] = after == FLUID || after == ROCK && isWet[index];
					}

					density[index] = dense;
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

					if (!isOpen(x, y, z) || isWet[index] || isOpen(x, y - 1, z) || countOpen(x, y, z) < MIN_OPEN) {
						continue;
					}

					Clock.count("floors", 1);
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
		for (int turn = 0; turn < ColorySites.TURNS; turn += 2) {
			for (int far = 2; far <= FURTHEST; far += 2) {
				int x = (int) Math.round(fromX - far * ColorySites.wayX(turn));
				int z = (int) Math.round(fromZ - far * ColorySites.wayZ(turn));

				if (isRock(x, floor + 2, z)) {
					int y = far < NEAREST || !land.middles().isInside(x, floor, z) ? ColorySites.NO_FLOOR : sites.floor(x, floor, z, turn, FRONT);
					double score = y == ColorySites.NO_FLOOR ? 0.0 : sites.lookAt(x, y, z, turn);

					if (score > 0.0) {
						found.add(new ColorySites.Site(x, y, z, turn, score + 0.2 * random.nextDouble()));
					}

					break;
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

					if (!isRock(x, site.y() + up, z) && land.withFerriteCaves(x, site.y() + up, z, land.fluid(x, site.y() + up, z)) == FLUID) {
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
