package qualityoflife.corn;

import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/**
 * Shows those who live in a village the way out of its maze. They look for ways of a few blocks only, so they would stay in there
 * for good. Where the corn is cut, nobody is lost any more and everybody goes where they want to.
 */
final class MazeGuide {
	private static final int TICKS_BETWEEN = 40;
	private static final float VILLAGER_SPEED = 0.5F;
	private static final double SPEED = 0.8;
	/** Free beds and workstations so close to them keep villagers in the maze. Further away walls would be between them. */
	private static final int SIGHT = 5;
	/** So far away all players have to be from somebody who is brought on. */
	private static final double UNSEEN = 12.0;

	private static final int TICKS_UNTIL_STUCK = 320;
	/** Who is led, by themselves and not by their number. */
	private static final Map<Mob, Led> LED = new MapMaker().weakKeys().makeMap();

	/** @param steps how far it was out of the maze when they were the closest @param since when that was @param last when they were led the last time */
	private record Led(int steps, long since, long last) {
	}

	private MazeGuide() {
	}

	static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(MazeGuide::tick);
	}

	private static void tick(ServerLevel level) {
		if (level.getGameTime() % TICKS_BETWEEN != 0) {
			return;
		}

		for (Mob mob : level.getEntities(EntityTypeTest.forClass(Mob.class), MazeGuide::isFree)) {
			StructureStart start = level.structureManager().getStructureWithPieceAt(mob.blockPosition(), structure -> structure.value() instanceof CornMazeStructure);

			if (start.isValid()) {
				lead(mob, CornMazePiece.of(start));
			}
		}
	}

	/** Whether nobody has brought or made them and they have nothing else to do. */
	private static boolean isFree(Mob mob) {
		boolean isFree = switch (mob) {
			case Villager villager -> !villager.isSleeping() && !villager.isTrading();
			case IronGolem golem -> !golem.isPlayerCreated() && golem.getTarget() == null;
			case Cat cat -> !cat.isTame();
			default -> false;
		};

		return isFree && !mob.isPassenger() && !mob.isLeashed() && !mob.isNoAi();
	}

	private static void lead(Mob mob, CornMazePiece maze) {
		BlockPos way = maze.wayOut(mob.blockPosition());

		if (way == null || !maze.standsAround(mob.level(), mob.blockPosition())) {
			return;
		}

		if (!(mob instanceof Villager villager)) {
			Vec3 feet = Vec3.atBottomCenterOf(way);
			mob.getNavigation().moveTo(feet.x, feet.y, feet.z, SPEED);
		} else if (!livesIn(villager, maze) && !findsPlaceIn(villager, maze)) {
			villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(way, VILLAGER_SPEED, 1));
		} else {
			return;
		}

		if (isStuck(mob, maze.stepsOut(mob.blockPosition()))) {
			bringOn(mob, Vec3.atBottomCenterOf(way));
		}
	}

	/** Whether somebody has been led for a while without getting any closer to the way out. */
	private static boolean isStuck(Mob mob, int steps) {
		long now = mob.level().getGameTime();
		Led before = LED.get(mob);
		Led led = before == null || before.last < now - TICKS_BETWEEN || steps < before.steps ? new Led(steps, now, now) : new Led(before.steps, before.since, now);
		LED.put(mob, led);
		return now - led.since >= TICKS_UNTIL_STUCK;
	}

	/** Golems are too wide to get past the arms of the scarecrow, and those behind them don't get past the golems. If nobody sees it, they are further on all of a sudden. */
	private static void bringOn(Mob mob, Vec3 feet) {
		Level level = mob.level();

		if (level.hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), UNSEEN) || level.hasNearbyAlivePlayer(feet.x, feet.y, feet.z, UNSEEN)) {
			return;
		}

		// A path is two blocks wide, and they need both of them.
		for (double x : new double[] {0.0, 0.5, -0.5}) {
			for (double z : new double[] {0.0, 0.5, -0.5}) {
				Vec3 place = feet.add(x, 0.0, z);

				if (level.noCollision(mob, mob.getBoundingBox().move(place.subtract(mob.position())))) {
					mob.teleportTo(place.x, place.y, place.z);
					return;
				}
			}
		}
	}

	/**
	 * Somebody may have built a house or a shop into the maze. Whoever is still on the way to a workstation has none yet. A bell only
	 * counts while they meet there, because after that they may want to go home to another place.
	 */
	private static boolean livesIn(Villager villager, CornMazePiece maze) {
		Brain<Villager> brain = villager.getBrain();
		return Stream.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT)
				.filter(memory -> memory != MemoryModuleType.MEETING_POINT || brain.isActive(Activity.MEET)).flatMap(memory -> brain.getMemory(memory).stream())
				.anyMatch(place -> place.dimension() == villager.level().dimension() && maze.wayOut(place.pos()) != null);
	}

	/** They need a while to notice a bed or a workstation beside them. They can't get at the barrel of the maze on its bale. */
	private static boolean findsPlaceIn(Villager villager, CornMazePiece maze) {
		Brain<Villager> brain = villager.getBrain();
		Predicate<Holder<PoiType>> job = villager.getVillagerData().profession().value().acquirableJobSite();
		ServerLevel level = (ServerLevel) villager.level();
		return level.getPoiManager().getInRange(type -> !brain.hasMemoryValue(MemoryModuleType.JOB_SITE) && job.test(type) || !brain.hasMemoryValue(MemoryModuleType.HOME) && type.is(PoiTypes.HOME), villager.blockPosition(), SIGHT, PoiManager.Occupancy.HAS_SPACE)
				.anyMatch(place -> maze.wayOut(place.getPos()) != null && !level.getBlockState(place.getPos().below()).is(Blocks.HAY_BLOCK));
	}
}
