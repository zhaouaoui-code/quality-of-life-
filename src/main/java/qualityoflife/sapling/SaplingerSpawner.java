package qualityoflife.sapling;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Spawns saplingers in forests around players. Vanilla only adds passive animals to land that has just been
 * generated, so with its spawning they would never show up in forests a player has already visited.
 */
public final class SaplingerSpawner {
	private static final int INTERVAL = 60 * 20;
	/** Few, because every one of them can become a giant tree. */
	private static final int MAX_NEARBY = 2;
	private static final double NEARBY = 64.0;
	private static final int MIN_DISTANCE = 20;
	private static final int MAX_DISTANCE = 48;
	private static final int TRIES = 20;

	private SaplingerSpawner() {
	}

	public static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % INTERVAL != 0 || !level.getGameRules().get(GameRules.SPAWN_MOBS)) {
				return;
			}

			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					spawnNear(level, player.blockPosition());
				}
			}
		});
	}

	/** Tries to add one saplinger around here. Returns whether it did. */
	public static boolean spawnNear(ServerLevel level, BlockPos center) {
		// Counted from the bottom to the top of the world, because they spawn on the surface even if the player is far below it.
		AABB nearby = new AABB(center).inflate(NEARBY).setMinY(level.getMinY()).setMaxY(level.getMaxY() + 1);

		if (level.getEntitiesOfClass(Saplinger.class, nearby).size() >= MAX_NEARBY) {
			return false;
		}

		RandomSource random = level.getRandom();

		for (int i = 0; i < TRIES; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			int distance = random.nextIntBetweenInclusive(MIN_DISTANCE, MAX_DISTANCE);
			BlockPos column = center.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));

			if (level.isPositionEntityTicking(column) && spawnInColumn(level, column, random)) {
				return true;
			}
		}

		return false;
	}

	private static boolean spawnInColumn(ServerLevel level, BlockPos column, RandomSource random) {
		if (!level.dimensionType().hasCeiling()) {
			return spawnAt(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column), random);
		}

		// The Nether has floors at many heights, so look for one near the player's.
		for (int up = 16; up >= -16; up--) {
			if (spawnAt(level, column.above(up), random)) {
				return true;
			}
		}

		return false;
	}

	private static boolean spawnAt(ServerLevel level, BlockPos pos, RandomSource random) {
		List<SaplingerType> choices = new ArrayList<>();

		for (SaplingerType type : SaplingerType.values()) {
			if (type.canGrowAt(level, pos) && level.getBiome(pos).is(type.biomes)) {
				choices.add(type);
			}
		}

		double x = pos.getX() + 0.5;
		double z = pos.getZ() + 0.5;

		if (choices.isEmpty() || level.getNearestPlayer(x, pos.getY(), z, MIN_DISTANCE - 4, false) != null) {
			return false;
		}

		EntityType<Saplinger> type = Saplingers.TYPES.get(choices.get(random.nextInt(choices.size())));

		if (!level.noCollision(type.getSpawnAABB(x, pos.getY(), z))) {
			return false;
		}

		Saplinger saplinger = type.create(level, EntitySpawnReason.NATURAL);

		if (saplinger == null) {
			return false;
		}

		saplinger.snapTo(x, pos.getY(), z, random.nextFloat() * 360.0F, 0.0F);
		return level.addFreshEntity(saplinger);
	}
}
