package qualityoflife.gremlin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Spawns gremlins in the dark places around players. Which one it is depends on how much of its ore there is at that height. */
public final class GremlinSpawner {
	public static final TagKey<Block> CAVE_GROUND = ground("cave_gremlins_spawn_on");
	public static final TagKey<Block> GEODE_GROUND = ground("amethyst_gremlins_spawn_on");
	public static final TagKey<Block> NETHER_GROUND = ground("nether_gremlins_spawn_on");

	private static final int INTERVAL = 40 * 20;
	private static final double NEARBY = 48.0;
	private static final int MAX_NEARBY = 3;
	/** Those around a geode don't count for the others, but there are never more than this. */
	private static final int MAX_AROUND_GEODE = 2;
	private static final int MIN_DISTANCE = 16;
	private static final int MAX_DISTANCE = 40;
	private static final int MAX_HEIGHT_DIFFERENCE = 24;
	/** How far a geode may be away from the player, and an amethyst gremlin from its geode. */
	private static final int GEODE_DISTANCE = 32;
	private static final int AROUND_GEODE = 9;
	private static final int TRIES = 40;
	/** They like it dark. Geodes and the Nether shine a bit themselves. */
	private static final int MAX_LIGHT = 7;
	/** Less in caves, so they stay out of places with torches. */
	private static final int MAX_LIGHT_IN_CAVES = 3;

	private GremlinSpawner() {
	}

	private static TagKey<Block> ground(String name) {
		return TagKey.create(Registries.BLOCK, QualityOfLife.id(name));
	}

	public static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % INTERVAL != 0 || !level.getGameRules().get(GameRules.SPAWN_MOBS)) {
				return;
			}

			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					spawnNear(level, player.blockPosition());
					spawnAroundGeode(level, player.blockPosition());
				}
			}
		});
	}

	/** Tries to add one gremlin in a cave around here, or anywhere in the Nether. Returns it, or null if there is no place or there are enough. */
	public static @Nullable Gremlin spawnNear(ServerLevel level, BlockPos center) {
		if (count(level, center, gremlin -> gremlin.ore != GremlinType.AMETHYST) >= MAX_NEARBY) {
			return null;
		}

		RandomSource random = level.getRandom();
		boolean isNether = level.dimension() == Level.NETHER;

		for (int i = 0; i < TRIES; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			int distance = random.nextIntBetweenInclusive(MIN_DISTANCE, MAX_DISTANCE);
			int up = random.nextIntBetweenInclusive(-MAX_HEIGHT_DIFFERENCE, MAX_HEIGHT_DIFFERENCE);
			BlockPos floor = findFloor(level, center.offset(Math.round(Mth.cos(angle) * distance), up, Math.round(Mth.sin(angle) * distance)), isNether ? MAX_LIGHT : MAX_LIGHT_IN_CAVES);

			if (floor != null && level.getBlockState(floor.below()).is(isNether ? NETHER_GROUND : CAVE_GROUND)) {
				GremlinType type = pick(random, floor.getY(), isNether, level.getBiome(floor).is(BiomeTags.IS_MOUNTAIN));
				return type == null ? null : spawn(level, type, floor);
			}
		}

		return null;
	}

	/** Tries to add an amethyst gremlin beside or inside a geode, if there is one around here. */
	public static @Nullable Gremlin spawnAroundGeode(ServerLevel level, BlockPos center) {
		BlockPos geode = findGeode(level, center);

		if (geode == null || count(level, center, gremlin -> gremlin.ore == GremlinType.AMETHYST) >= MAX_AROUND_GEODE) {
			return null;
		}

		RandomSource random = level.getRandom();

		for (int i = 0; i < TRIES; i++) {
			BlockPos floor = findFloor(level, geode.offset(random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE),
					random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE), random.nextIntBetweenInclusive(-AROUND_GEODE, AROUND_GEODE)), MAX_LIGHT);

			if (floor != null && floor.closerThan(geode, AROUND_GEODE * 2) && level.getBlockState(floor.below()).is(GEODE_GROUND)) {
				return spawn(level, GremlinType.AMETHYST, floor);
			}
		}

		return null;
	}

	/** One of the kinds that live here. The more of its ore there is at this height, the more likely it is. */
	public static @Nullable GremlinType pick(RandomSource random, int y, boolean isNether, boolean isMountain) {
		List<GremlinType> choices = new ArrayList<>();
		int total = 0;

		for (GremlinType type : GremlinType.values()) {
			boolean livesHere = switch (type.home) {
				case CAVES -> !isNether;
				case MOUNTAIN_CAVES -> !isNether && isMountain;
				case NETHER -> isNether;
				case GEODE -> false;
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

	/** The first dark place to stand from here down, or null if there is none nearby. */
	private static @Nullable BlockPos findFloor(ServerLevel level, BlockPos from, int maxLight) {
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
						&& level.getBrightness(LightLayer.SKY, pos) == 0 && level.getBrightness(LightLayer.BLOCK, pos) <= maxLight
						&& level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, MIN_DISTANCE - 4, false) == null;
				return isGood ? pos.immutable() : null;
			}
		}

		return null;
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
		EntityType<Gremlin> type = Gremlins.TYPES.get(kind);

		if (!level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) {
			return null;
		}

		Gremlin gremlin = type.create(level, EntitySpawnReason.NATURAL);

		if (gremlin == null) {
			return null;
		}

		gremlin.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		gremlin.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.NATURAL, null);
		return level.addFreshEntity(gremlin) ? gremlin : null;
	}
}
