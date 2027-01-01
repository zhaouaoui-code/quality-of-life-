package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;

/** Places where one kind is more common than its ore would make it. */
public enum GremlinHome {
	ANCIENT_CITY("ancient_cities", GremlinType.DIAMOND, 0.12F, null),
	TRIAL_CHAMBERS("trial_chambers", GremlinType.COPPER, 0.7F, null),
	MINESHAFT("mineshafts", GremlinType.IRON, 0.7F, null),
	/** Only a little more than elsewhere in the Nether. */
	FORTRESS("fortresses", GremlinType.NETHER_GOLD, 0.25F, null),
	/** Still very rare, but elsewhere in the Nether it is one of hundreds or even thousands. */
	BASTION("bastions", GremlinType.ANCIENT_DEBRIS, 0.015F, null),
	/** The only place for this kind. Of their boxes only the cave itself counts: see {@link #isInFerriteCave}. */
	FERRITE_CAVE("ferrite_caves", GremlinType.PUREST_IRON, 0.1F, null),
	MESA("mesas", GremlinType.GOLD, 0.6F, GremlinType.GOLD),
	/** On top it is full of coal ones. Emerald ones live below, and very few of them on top. */
	MOUNTAIN("mountains", GremlinType.EMERALD, 0.05F, GremlinType.COAL);

	/** Mountain biomes also have valleys and slopes further down. */
	private static final int MOUNTAIN_TOP = 100;
	/** How many of those on top are the favorite of the place. */
	private static final float FAVORITE_ON_TOP = 0.01F;
	/** So much ferrite is so near to every place in a ferrite cave. */
	private static final int ENOUGH_FERRITE = 12;
	private static final int NEAR = 3;

	/** The kind that is at home in the dark here. */
	public final GremlinType favorite;
	/** How many of all that appear in the dark here are of that kind, besides those that would come anyway. */
	public final float share;
	/** The kind that also walks around under the open sky here, or null. See {@link #pickOnTop} for the few others. */
	public final @Nullable GremlinType onTop;
	/** One of these two says where it is. */
	public final @Nullable TagKey<Structure> structures;
	public final @Nullable TagKey<Biome> biomes;

	GremlinHome(String tag, GremlinType favorite, float share, @Nullable GremlinType onTop) {
		this.favorite = favorite;
		this.share = share;
		this.onTop = onTop;
		this.structures = onTop == null ? TagKey.create(Registries.STRUCTURE, QualityOfLife.id("gremlins_love/" + tag)) : null;
		this.biomes = onTop == null ? null : TagKey.create(Registries.BIOME, QualityOfLife.id("gremlins_love/" + tag));
	}

	/** The home that such a structure is, or null. */
	public static @Nullable GremlinHome ofStructure(Holder<Structure> structure) {
		for (GremlinHome home : values()) {
			if (home.structures != null && structure.is(home.structures)) {
				return home;
			}
		}

		return null;
	}

	/**
	 * Whether this is inside of a ferrite cave. Around it there are rock and other caves, and someone may have built something in it.
	 * Where it runs through a huge cave of the land, nothing of it is left.
	 */
	public static boolean isInFerriteCave(ServerLevel level, BlockPos pos) {
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		return level.structureManager().startsForStructure(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()),
				structure -> structures.wrapAsHolder(structure).is(FERRITE_CAVE.structures)).stream().flatMap(start -> start.getPieces().stream())
				.anyMatch(piece -> piece instanceof FerriteCavePiece cave ? cave.isHollow(pos) && !cave.isHollow(pos.below()) && isFerriteAround(level, pos) : piece.getBoundingBox().isInside(pos));
	}

	private static boolean isFerriteAround(ServerLevel level, BlockPos pos) {
		return BlockPos.betweenClosedStream(pos.offset(-NEAR, -NEAR, -NEAR), pos.offset(NEAR, NEAR, NEAR)).filter(near -> level.getBlockState(near).is(Ferrite.FERRITE)).limit(ENOUGH_FERRITE).count() == ENOUGH_FERRITE;
	}

	/** The landscape above this place, or null if it is none of these. Caves have biomes of their own, so only the surface counts. */
	public static @Nullable GremlinHome landscape(ServerLevel level, BlockPos pos) {
		return ofBiome(level.getBiome(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos)));
	}

	/** The home that such a biome is, or null. */
	public static @Nullable GremlinHome ofBiome(Holder<Biome> biome) {
		for (GremlinHome home : values()) {
			if (home.biomes != null && biome.is(home.biomes)) {
				return home;
			}
		}

		return null;
	}

	/** Whether the kind that walks around under the open sky here likes a place at this height. */
	public boolean isHighEnough(int y) {
		return this != MOUNTAIN || y >= MOUNTAIN_TOP;
	}

	/** Whether lots of them walk around under the open sky here. */
	public boolean isCrowdedOnTop() {
		return this == MOUNTAIN;
	}

	/** One of the kinds that walk around under the open sky here, or null if there are none. */
	public @Nullable GremlinType pickOnTop(RandomSource random) {
		return this.onTop != null && random.nextFloat() < FAVORITE_ON_TOP ? this.favorite : this.onTop;
	}

	/** One of the kinds that live in the dark here. */
	public @Nullable GremlinType pick(RandomSource random, int y) {
		return pick(random, y, null);
	}

	/** One of the kinds that live in the dark here, in a structure below such a landscape. */
	public @Nullable GremlinType pick(RandomSource random, int y, @Nullable GremlinHome landscape) {
		if (random.nextFloat() < this.share) {
			return this.favorite;
		}

		return landscape == null ? GremlinSpawner.pick(random, y, this.favorite.home == GremlinType.Home.NETHER) : landscape.pick(random, y);
	}
}
