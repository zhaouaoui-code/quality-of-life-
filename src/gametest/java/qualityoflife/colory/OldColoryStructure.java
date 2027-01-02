package qualityoflife.colory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.MapMaker;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.Findable;

/** A small dome in the wall of a large cave. The game asks for one here and there, and it comes to the best wall around that place. */
final class OldColoryStructure {
	/** So far to each side of the chunk in which it starts it looks for a wall, in blocks. The distance between two such chunks keeps two of them at least 300 blocks apart. */
	private static final int REACH = 48;
	private static final int LOWEST = -50;
	/** Except for ferrite caves, which are high up in mountains. */
	private static final int HIGHEST = 50;
	/** There is at least so much above the cave that it isn't just a dent in the ground. */
	private static final int ROOF = 12;
	/** So far around it there are no springs, lakes, geodes, fossils and monster rooms, and above it even further. */
	private static final int SURROUNDINGS = 24;
	private static final int ABOVE = 40;
	/** To look for a wall takes about half a second, and the game asks several times for the same one. */
	private static final int MAX_KNOWN = 64;

	/** One that fits into the land. */
	record Place(OldColorySites.Site site, ColoryModel model, long seed) {
		BlockPos middle() {
			return new BlockPos(site.x(), site.y(), site.z());
		}
	}

	static @Nullable Place find(Structure.GenerationContext context, NoiseBasedChunkGenerator generator) {
		long seed = context.random().nextLong();
		ChunkPos chunk = context.chunkPos();
		OldLandAhead land = new OldLandAhead(context, generator);
		BoundingBox low = new BoundingBox(chunk.getMiddleBlockX() - REACH, LOWEST, chunk.getMiddleBlockZ() - REACH, chunk.getMiddleBlockX() + REACH, HIGHEST, chunk.getMiddleBlockZ() + REACH);
		BoundingBox middles = low.encapsulate(new BlockPos(low.minX(), land.highestFerriteCave(low, HIGHEST), low.minZ()));
		ColoryLand around = land.roughly(surroundings(middles));

		for (OldColorySites.Site rough : new OldColorySites(around, seed).find(middles.minX(), middles.minY(), middles.minZ(), middles.maxX(), middles.maxY(), middles.maxZ())) {
			ColoryLand exact = land.exactly(surroundings(new BoundingBox(new BlockPos(rough.x(), rough.y(), rough.z())).inflatedBy(2)));
			OldColorySites.Site site = OldColorySites.isDry(exact, rough) ? new OldColorySites(exact, seed).again(rough).orElse(null) : null;

			if (site == null || !OldColorySites.isDry(exact, site) || !isGood(land, site)) {
				continue;
			}

			ColoryModel model = ColoryModel.make(seed, (x, y, z) -> exact.at(site.x() + x, site.y() + y, site.z() + z), site.wayX(), site.wayZ());

			if (model != null) {
				return new Place(site, model, seed);
			}
		}

		return null;
	}

	/** What one has to know about the land to judge the places in this box. */
	static BoundingBox surroundings(BoundingBox middles) {
		return new BoundingBox(middles.minX() - OldColorySites.SURROUNDINGS, middles.minY() - OldColorySites.BELOW, middles.minZ() - OldColorySites.SURROUNDINGS,
				middles.maxX() + OldColorySites.SURROUNDINGS, middles.maxY() + OldColorySites.ABOVE, middles.maxZ() + OldColorySites.SURROUNDINGS);
	}

	static String describe(OldLandAhead land, OldColorySites.Site site) {
		StringBuilder text = new StringBuilder("at " + site + ", in a ferrite cave " + land.isInFerriteCave(new BlockPos(site.x(OldColorySites.DEEP / 2.0, 0), site.y() + 2, site.z(OldColorySites.DEEP / 2.0, 0))));

		for (int deep = 0; deep <= OldColorySites.DEEP; deep += OldColorySites.DEEP / 2) {
			text.append(", ground ").append(land.ground(site.x(deep, 0), site.z(deep, 0))).append(" ").append(land.biome(site.x(deep, 0), site.y(), site.z(deep, 0)).getRegisteredName());
		}

		BlockPos front = new BlockPos(site.x(OldColorySites.DEEP, 0), site.y(), site.z(OldColorySites.DEEP, 0));
		BoundingBox dome = new BoundingBox(site.x(), site.y(), site.z(), site.x(), site.y(), site.z()).inflatedBy(ColoryModel.RADIUS);
		return text + ", " + land.describe(dome.encapsulate(new BoundingBox(front).inflatedBy(3)));
	}

	/** Below the ground, not in the deep dark, and with nothing else in the same cave. */
	static boolean isGood(OldLandAhead land, OldColorySites.Site site) {
		if (site.y() > HIGHEST && !land.isInFerriteCave(new BlockPos(site.x(OldColorySites.DEEP / 2.0, 0), site.y() + 2, site.z(OldColorySites.DEEP / 2.0, 0)))) {
			return false;
		}

		for (int deep = 0; deep <= OldColorySites.DEEP; deep += OldColorySites.DEEP / 2) {
			if (land.ground(site.x(deep, 0), site.z(deep, 0)) < site.y() + ROOF || land.biome(site.x(deep, 0), site.y(), site.z(deep, 0)).is(Biomes.DEEP_DARK)) {
				return false;
			}
		}

		BlockPos front = new BlockPos(site.x(OldColorySites.DEEP, 0), site.y(), site.z(OldColorySites.DEEP, 0));
		BoundingBox dome = new BoundingBox(site.x(), site.y(), site.z(), site.x(), site.y(), site.z()).inflatedBy(ColoryModel.RADIUS);
		return !land.hasStructure(dome.encapsulate(new BoundingBox(front).inflatedBy(3)));
	}

}
