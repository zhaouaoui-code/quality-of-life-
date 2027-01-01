package qualityoflife.gremlin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.colory.Colory;

/**
 * Spawns gremlins underground around players, but not where someone has placed lights: see {@link PlacedLights}. Which one it is
 * depends on how much of its ore there is at that height, and on the place: see {@link GremlinHome}. On top of mountains and mesas
 * they come out into the open.
 */
public final class GremlinSpawner {
	public static final TagKey<Block> CAVE_GROUND = ground("cave_gremlins_spawn_on");
	/** Ferrite caves have patches of cobblestone. Elsewhere that is what people build with. */
	public static final TagKey<Block> FERRITE_CAVE_GROUND = ground("ferrite_cave_gremlins_spawn_on");
	/** What the floors of the structures they love are made of. */
	public static final TagKey<Block> STRUCTURE_GROUND = ground("structure_gremlins_spawn_on");
	public static final TagKey<Block> TOP_GROUND = ground("surface_gremlins_spawn_on");
	public static final TagKey<Block> GEODE_GROUND = ground("amethyst_gremlins_spawn_on");
	public static final TagKey<Block> NETHER_GROUND = ground("nether_gremlins_spawn_on");

	private static final int INTERVAL = 10 * 20;
	private static final double NEARBY = 48.0;
	private static final int MAX_NEARBY = 8;
	/** Those around a geode don't count for the others, but there are never more than this. */
	private static final int MAX_AROUND_GEODE = 4;
	/** Those out in the open don't count for the others either. They only come every sixth time. No more than this walk out of caves. */
	private static final int MAX_ON_TOP = 3;
	private static final int ON_TOP_RARITY = 6;
	/** But on mountains there are lots of them. */
	private static final int MAX_IN_CROWD = 10;
	/** This many come every time on mountains. */
	private static final int CROWD = 3;
	private static final int MIN_DISTANCE = 16;
	private static final int MAX_DISTANCE = 40;
	private static final int MAX_HEIGHT_DIFFERENCE = 24;
	/** How far a geode may be away from the player, and an amethyst gremlin from its geode. */
	private static final int GEODE_DISTANCE = 32;
	private static final int AROUND_GEODE = 9;
	private static final int TRIES = 40;
	private static final int TRIES_IN_CAVES = 80;
	/** One of this many that appear in caves or in the Nether is an ore jock. Diamond gremlins are about as rare where their ore is. */
	private static final int JOCK_RARITY = 100;
	/** Few places are big enough, so it takes longer to find one. This hardly ever happens. */
	private static final int TRIES_FOR_JOCKS = 400;
	/** There is never more than one in this distance. */
	private static final double JOCK_DISTANCE = 64.0;

	private GremlinSpawner() {
	}

	private static TagKey<Block> ground(String name) {
		return TagKey.create(Registries.BLOCK, QualityOfLife.id(name));
	}

	public static void initialize() {
		PlacedLights.initialize();
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % INTERVAL != 0 || !level.getGameRules().get(GameRules.SPAWN_MOBS)) {
				return;
			}

			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					spawnAround(level, player.blockPosition());
				}
			}
		});
	}

	/** Tries to add gremlins to all kinds of places around here. This happens every ten seconds for every player. */
	public static void spawnAround(ServerLevel level, BlockPos center) {
		boolean isJock = level.getRandom().nextInt(JOCK_RARITY) == 0 && spawnJock(level, center) != null;

		if (!isJock && spawnInStructure(level, center) == null) {
			spawnNear(level, center);
		}

		for (int i = 0; i < CROWD; i++) {
			spawnOnTop(level, center, GremlinHome::isCrowdedOnTop);
		}

		if (level.getRandom().nextInt(ON_TOP_RARITY) == 0) {
			spawnOnTop(level, center, home -> !home.isCrowdedOnTop());
		}

		spawnAroundGeode(level, center);
	}

	/** Tries to add one gremlin in a cave around here, or anywhere in the Nether. Returns it, or null if there is no place or there are enough. */
	public static @Nullable Gremlin spawnNear(ServerLevel level, BlockPos center) {
		if (isFull(level, center)) {
			return null;
		}

		RandomSource random = level.getRandom();
		PlacedLights lights = new PlacedLights(level);
		boolean isNether = level.dimension() == Level.NETHER;

		for (int i = 0; i < TRIES_IN_CAVES; i++) {
			int up = random.nextIntBetweenInclusive(-MAX_HEIGHT_DIFFERENCE, MAX_HEIGHT_DIFFERENCE);
			BlockPos floor = findFloor(level, somewhereAround(random, center).above(up), lights);

			if (floor != null && isCaveGround(level, floor)) {
				GremlinHome home = isNether ? null : GremlinHome.landscape(level, floor);
				GremlinType type = isFromFerriteCave(level, floor) ? GremlinHome.FERRITE_CAVE.favorite : home == null ? pick(random, floor.getY(), isNether) : home.pick(random, floor.getY());
				return type == null ? null : spawn(level, type, floor);
			}
		}

		return null;
	}

	/** Tries to add an ore jock where a gremlin could be, if it is big enough for one. Returns it, or null if there is no place, there is one already, or the world is peaceful. */
	public static @Nullable OreJock spawnJock(ServerLevel level, BlockPos center) {
		if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().get(GameRules.SPAWN_MONSTERS) || isFull(level, center)
				|| !level.getEntitiesOfClass(OreJock.class, new AABB(center).inflate(JOCK_DISTANCE), jock -> !jock.isPersistenceRequired()).isEmpty()) {
			return null;
		}

		RandomSource random = level.getRandom();
		PlacedLights lights = new PlacedLights(level);
		boolean isNether = level.dimension() == Level.NETHER;

		for (int i = 0; i < TRIES_FOR_JOCKS; i++) {
			int up = random.nextIntBetweenInclusive(-MAX_HEIGHT_DIFFERENCE, MAX_HEIGHT_DIFFERENCE);
			BlockPos floor = findFloor(level, somewhereAround(random, center).above(up), lights);

			if (floor != null && isCaveGround(level, floor)) {
				OreJock jock = spawn(level, Gremlins.JOCKS.get(isNether ? JockType.NETHER : JockType.OVERWORLD), floor);

				if (jock != null) {
					return jock;
				}
			}
		}

		return null;
	}

	/** Tries to add one gremlin inside of an ancient city or another structure that they love, if there is one around here. */
	public static @Nullable Gremlin spawnInStructure(ServerLevel level, BlockPos center) {
		if (isFull(level, center)) {
			return null;
		}

		List<Room> rooms = findRooms(level, center);
		RandomSource random = level.getRandom();
		PlacedLights lights = new PlacedLights(level);

		for (int i = 0; i < TRIES && !rooms.isEmpty(); i++) {
			Room room = rooms.get(random.nextInt(rooms.size()));
			BoundingBox box = room.box;
			BlockPos floor = findFloor(level, new BlockPos(random.nextIntBetweenInclusive(box.minX(), box.maxX()),
					random.nextIntBetweenInclusive(box.minY(), box.maxY()), random.nextIntBetweenInclusive(box.minZ(), box.maxZ())), lights);

			if (floor != null && box.isInside(floor) && around(center).isInside(floor) && isStructureGround(level, floor)) {
				GremlinType type = isFromFerriteCave(level, floor) ? GremlinHome.FERRITE_CAVE.favorite : room.home.pick(random, floor.getY(), GremlinHome.landscape(level, floor));
				return type == null ? null : spawn(level, type, floor);
			}
		}

		return null;
	}

	/** Whether the block below is a natural ground of this world. */
	private static boolean isCaveGround(ServerLevel level, BlockPos floor) {
		BlockState ground = level.getBlockState(floor.below());

		if (level.dimension() == Level.NETHER) {
			return ground.is(NETHER_GROUND);
		}

		return ground.is(CAVE_GROUND) || isFerriteCaveGround(level, floor, ground);
	}

	private static boolean isFerriteCaveGround(ServerLevel level, BlockPos floor, BlockState ground) {
		return ground.is(FERRITE_CAVE_GROUND) && GremlinHome.isInFerriteCave(level, floor);
	}

	private static boolean isStructureGround(ServerLevel level, BlockPos floor) {
		BlockState ground = level.getBlockState(floor.below());
		return ground.is(STRUCTURE_GROUND) || ground.is(CAVE_GROUND) || ground.is(NETHER_GROUND) || isFerriteCaveGround(level, floor, ground);
	}

	/** Whether this is the turn of the kind that only lives in ferrite caves. */
	private static boolean isFromFerriteCave(ServerLevel level, BlockPos floor) {
		return level.getRandom().nextFloat() < GremlinHome.FERRITE_CAVE.share && isFerriteCaveGround(level, floor, level.getBlockState(floor.below()));
	}

	/** Tries to add a gremlin under the open sky, if there is such a mountain or mesa around here. */
	public static @Nullable Gremlin spawnOnTop(ServerLevel level, BlockPos center, Predicate<GremlinHome> which) {
		if (level.dimension() != Level.OVERWORLD || hasTooMany(level, center)) {
			return null;
		}

		RandomSource random = level.getRandom();
		PlacedLights lights = new PlacedLights(level);

		for (int i = 0; i < TRIES; i++) {
			BlockPos column = somewhereAround(random, center);

			if (!level.isPositionEntityTicking(column)) {
				continue;
			}

			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);

			if (Math.abs(top.getY() - center.getY()) > MAX_HEIGHT_DIFFERENCE) {
				continue;
			}

			BlockState there = level.getBlockState(top);
			GremlinHome home = GremlinHome.landscape(level, top);

			if (home != null && home.onTop != null && which.test(home) && home.isHighEnough(top.getY())
					&& (there.isAir() || there.is(Blocks.SNOW)) && level.getBlockState(top.below()).is(TOP_GROUND)
					&& isAwayFromPlayers(level, top) && !lights.areAround(top)) {
				// Others that walk out of caves or down from a mountain don't keep them away.
				int already = count(level, center, gremlin -> (gremlin.ore == home.onTop || gremlin.ore == home.favorite) && isOnTop(level, gremlin));
				return already >= (home.isCrowdedOnTop() ? MAX_IN_CROWD : MAX_ON_TOP) ? null : spawn(level, home.pickOnTop(random), top);
			}
		}

		return null;
	}

	private static boolean isOnTop(ServerLevel level, Gremlin gremlin) {
		return !isUnderground(level, gremlin.blockPosition());
	}

	/** Whether this is one of the many on top of a mountain. */
	private static boolean isInCrowd(ServerLevel level, Gremlin gremlin) {
		if (gremlin.ore != GremlinHome.MOUNTAIN.onTop && gremlin.ore != GremlinHome.MOUNTAIN.favorite || !isOnTop(level, gremlin)) {
			return false;
		}

		GremlinHome home = GremlinHome.landscape(level, gremlin.blockPosition());
		return home != null && home.isCrowdedOnTop();
	}

	/** Some walk out of their cave. This keeps them from becoming more and more. */
	private static boolean hasTooMany(ServerLevel level, BlockPos center) {
		return count(level, center, gremlin -> gremlin.ore != GremlinType.AMETHYST && !isInCrowd(level, gremlin)) >= MAX_NEARBY + MAX_ON_TOP;
	}

	/** Whether there are enough in the caves around here. */
	private static boolean isFull(ServerLevel level, BlockPos center) {
		return hasTooMany(level, center) || count(level, center, gremlin -> gremlin.ore != GremlinType.AMETHYST && !isOnTop(level, gremlin)) >= MAX_NEARBY;
	}

	/** A place at the same height, neither close nor far away. */
	private static BlockPos somewhereAround(RandomSource random, BlockPos center) {
		float angle = random.nextFloat() * Mth.TWO_PI;
		int distance = random.nextIntBetweenInclusive(MIN_DISTANCE, MAX_DISTANCE);
		return center.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));
	}

	/** Everything that is not too far away. */
	private static BoundingBox around(BlockPos center) {
		return new BoundingBox(center).inflatedBy(MAX_DISTANCE, MAX_HEIGHT_DIFFERENCE, MAX_DISTANCE);
	}

	/** A part of a structure that they love. */
	private record Room(GremlinHome home, BoundingBox box) {
	}

	/** All parts of such structures around here. */
	private static List<Room> findRooms(ServerLevel level, BlockPos center) {
		Set<Room> rooms = new LinkedHashSet<>();
		BoundingBox around = around(center);
		StructureManager structures = level.structureManager();

		// Every chunk knows which structures reach into it.
		for (int x = -MAX_DISTANCE; x <= MAX_DISTANCE; x += 16) {
			for (int z = -MAX_DISTANCE; z <= MAX_DISTANCE; z += 16) {
				BlockPos pos = center.offset(x, 0, z);

				if (level.isPositionEntityTicking(pos)) {
					structures.getAllStructuresAt(pos).forEach((structure, starts) -> {
						GremlinHome home = GremlinHome.ofStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(structure));

						// Ferrite caves are like every other cave, and most of their box is rock.
						if (home != null && home != GremlinHome.FERRITE_CAVE) {
							structures.fillStartsForStructure(structure, starts, start -> start.getPieces().stream()
									.map(StructurePiece::getBoundingBox).filter(around::intersects).forEach(box -> rooms.add(new Room(home, box))));
						}
					});
				}
			}
		}

		return new ArrayList<>(rooms);
	}

	/** Tries to add an amethyst gremlin beside or inside a geode, if there is one around here. */
	public static @Nullable Gremlin spawnAroundGeode(ServerLevel level, BlockPos center) {
		BlockPos geode = findGeode(level, center);

		if (geode == null || count(level, center, gremlin -> gremlin.ore == GremlinType.AMETHYST) >= MAX_AROUND_GEODE) {
			return null;
		}

		RandomSource random = level.getRandom();
		PlacedLights lights = new PlacedLights(level);

		for (int i = 0; i < TRIES; i++) {
			BlockPos floor = findFloor(level, geode.offset(random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE),
					random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE), random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE)), lights);

			if (floor != null && floor.closerThan(geode, AROUND_GEODE * 2) && level.getBlockState(floor.below()).is(GEODE_GROUND)) {
				return spawn(level, GremlinType.AMETHYST, floor);
			}
		}

		return null;
	}

	/** One of the kinds that live here. The more of its ore there is at this height, the more likely it is. */
	public static @Nullable GremlinType pick(RandomSource random, int y, boolean isNether) {
		List<GremlinType> choices = new ArrayList<>();
		int total = 0;

		for (GremlinType type : GremlinType.values()) {
			boolean livesHere = switch (type.home) {
				case CAVES -> !isNether;
				case NETHER -> isNether;
				case GEODE, FERRITE_CAVE -> false;
			};

			if (livesHere) {
				choices.add(type);
				total += type.amountAt(y);
			}
		}

		int number = total == 0 ? 0 : random.nextInt(total);

		for (GremlinType type : choices) {
			number -= type.amountAt(y);

			if (number < 0) {
				return type;
			}
		}

		return null;
	}

	/** Those that someone keeps don't count, so new ones still come. */
	private static int count(ServerLevel level, BlockPos center, Predicate<Gremlin> which) {
		return level.getEntitiesOfClass(Gremlin.class, new AABB(center).inflate(NEARBY),
				gremlin -> !gremlin.isPersistenceRequired() && !gremlin.requiresCustomPersistence() && which.test(gremlin)).size();
	}

	/** The first place to stand from here down that is underground and where nobody has placed a light, or null if there is none nearby. */
	private static @Nullable BlockPos findFloor(ServerLevel level, BlockPos from, PlacedLights lights) {
		if (!level.isPositionEntityTicking(from)) {
			return null;
		}

		BlockPos.MutableBlockPos pos = from.mutable();

		for (int i = 0; i < 12 && pos.getY() > level.getMinY(); i++, pos.move(Direction.DOWN)) {
			if (!level.isEmptyBlock(pos)) {
				return null;
			}

			BlockPos below = pos.below();

			if (!level.isEmptyBlock(below)) {
				boolean isGood = level.isEmptyBlock(pos.above()) && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)
						&& isUnderground(level, pos) && isAwayFromPlayers(level, pos) && !lights.areAround(pos) && !Colory.isInside(level, pos);
				return isGood ? pos.immutable() : null;
			}
		}

		return null;
	}

	/** The sun may shine into a cave, but then there has to be rock above. A roof that someone built makes no cave. */
	private static boolean isUnderground(ServerLevel level, BlockPos pos) {
		if (level.getBrightness(LightLayer.SKY, pos) == 0) {
			return true;
		}

		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());

		for (BlockPos.MutableBlockPos above = pos.above(2).mutable(); above.getY() < surface; above.move(Direction.UP)) {
			BlockState state = level.getBlockState(above);

			if (state.isFaceSturdy(level, above, Direction.DOWN)) {
				return state.is(CAVE_GROUND) || state.is(TOP_GROUND) || state.is(FERRITE_CAVE_GROUND) && GremlinHome.isInFerriteCave(level, pos);
			}
		}

		return false;
	}

	/** Nobody should see one appear in front of them. */
	private static boolean isAwayFromPlayers(ServerLevel level, BlockPos pos) {
		return level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, MIN_DISTANCE - 4, false) == null;
	}

	/** One of the budding amethysts around here, or null. Asks whole sections first, which costs almost nothing. */
	private static @Nullable BlockPos findGeode(ServerLevel level, BlockPos center) {
		List<BlockPos> found = new ArrayList<>();
		int reach = GEODE_DISTANCE;

		for (int x = SectionPos.blockToSectionCoord(center.getX() - reach); x <= SectionPos.blockToSectionCoord(center.getX() + reach); x++) {
			for (int z = SectionPos.blockToSectionCoord(center.getZ() - reach); z <= SectionPos.blockToSectionCoord(center.getZ() + reach); z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);

				for (int y = SectionPos.blockToSectionCoord(center.getY() - reach); chunk != null && y <= SectionPos.blockToSectionCoord(center.getY() + reach); y++) {
					int index = level.getSectionIndexFromSectionY(y);

					if (index >= 0 && index < chunk.getSectionsCount()) {
						LevelChunkSection section = chunk.getSection(index);

						if (section.maybeHas(state -> state.is(Blocks.BUDDING_AMETHYST))) {
							addBuds(found, section, SectionPos.of(x, y, z).origin());
						}
					}
				}
			}
		}

		return found.isEmpty() ? null : found.get(level.getRandom().nextInt(found.size()));
	}

	private static void addBuds(List<BlockPos> found, LevelChunkSection section, BlockPos origin) {
		for (BlockPos inside : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
			if (section.getBlockState(inside.getX(), inside.getY(), inside.getZ()).is(Blocks.BUDDING_AMETHYST)) {
				found.add(origin.offset(inside));
			}
		}
	}

	private static @Nullable Gremlin spawn(ServerLevel level, GremlinType kind, BlockPos pos) {
		return spawn(level, Gremlins.TYPES.get(kind), pos);
	}

	private static <T extends Mob> @Nullable T spawn(ServerLevel level, EntityType<T> type, BlockPos pos) {
		AABB box = type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

		if (!level.noCollision(box) || level.containsAnyLiquid(box)) {
			return null;
		}

		T mob = type.create(level, EntitySpawnReason.NATURAL);

		if (mob == null) {
			return null;
		}

		mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.NATURAL, null);
		return level.addFreshEntity(mob) ? mob : null;
	}
}
