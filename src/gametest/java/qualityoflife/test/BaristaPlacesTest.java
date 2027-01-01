package qualityoflife.test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;

/** What players may build for a barista. Each place is far away from the workstations of all other tests, which villagers would notice. */
public class BaristaPlacesTest {
	private static final int SIZE = 9;

	/** A piece of flat land that goes on living as long as the test. This is its corner, one block above the ground. */
	private static BlockPos land(GameTestHelper helper, int number) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(3500 + 20 * number, 3500);
		ChunkPos.rangeClosed(chunk, 1).forEach(each -> level.setChunkForced(each.x(), each.z(), true));
		// Mobs only move where the land around is there too. Nobody waits for it, and a thousand ticks of an empty world are over in a moment.
		ChunkPos.rangeClosed(chunk, 3).forEach(each -> level.getChunk(each.x(), each.z()));
		return Structures.surface(level, chunk.getMinBlockX(), chunk.getMinBlockZ()).above();
	}

	private static void leave(GameTestHelper helper, BlockPos corner) {
		ServerLevel level = helper.getLevel();
		level.getEntitiesOfClass(Entity.class, new AABB(corner).inflate(40.0)).forEach(Entity::discard);
		ChunkPos.rangeClosed(ChunkPos.containing(corner), 1).forEach(each -> level.setChunkForced(each.x(), each.z(), false));
	}

	/** Two long rooms side by side: x 1 to 3, a wall, and x 5 to 7. */
	private static void rooms(ServerLevel level, BlockPos corner, boolean hasDoor) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, SIZE - 1, 2, SIZE - 1)) {
			boolean isWall = pos.getX() % 4 == 0 || pos.getZ() % (SIZE - 1) == 0;
			boolean isDoor = hasDoor && pos.getX() == 4 && pos.getZ() == SIZE - 2 && pos.getY() < 2;
			level.setBlockAndUpdate(corner.offset(pos), (isWall && !isDoor ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
		}
	}

	private static Villager villager(ServerLevel level, Vec3 pos) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		villager.snapTo(pos);
		villager.setPersistenceRequired();
		level.addFreshEntity(villager);
		return villager;
	}

	private static boolean worksAt(Villager villager, BlockPos workstation) {
		return villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(site -> site.pos().equals(workstation)).isPresent();
	}

	private static String describe(Villager villager, BlockPos corner) {
		return "It is a " + villager.getVillagerData().profession().getRegisteredName() + " at " + villager.position().subtract(Vec3.atLowerCornerOf(corner)) + " with a job at "
				+ villager.getBrain().getMemory(MemoryModuleType.JOB_SITE) + " and perhaps one at " + villager.getBrain().getMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
	}

	/** The press stands on the floor behind a wall, and the door is at the other end. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY)
	public void comesInThroughTheDoor(GameTestHelper helper) {
		List<Worker> workers = IntStream.range(0, 6).mapToObj(i -> {
			BlockPos corner = land(helper, i);
			rooms(helper.getLevel(), corner, true);
			return startBehindWall(helper.getLevel(), corner, corner.offset(5, 0, 1), i);
		}).toList();
		helper.startSequence().thenWaitUntil(() -> workers.forEach(worker -> worker.assertWorks(helper))).thenExecute(() -> workers.forEach(worker -> leave(helper, worker.corner))).thenSucceed();
	}

	/** Only the French press may be further away than other workstations, because of counters. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY)
	public void noOtherJobThroughTheWall(GameTestHelper helper) {
		List<Worker> workers = IntStream.range(0, 6).mapToObj(i -> {
			BlockPos corner = land(helper, 10 + i);
			rooms(helper.getLevel(), corner, false);
			helper.getLevel().setBlockAndUpdate(corner.offset(5, 0, 1), Blocks.LECTERN.defaultBlockState());
			return startBehindWall(helper.getLevel(), corner, corner.offset(1, 0, SIZE - 2), i);
		}).toList();
		helper.startSequence().thenWaitUntil(() -> workers.forEach(worker -> worker.assertWorks(helper))).thenExecute(() -> workers.forEach(worker -> leave(helper, worker.corner))).thenSucceed();
	}

	/** The game remembers for which place it looked for a way last, and then it takes the way on which the villager is for that one. */
	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = land(helper, 24);
		rooms(level, corner, false);
		BlockPos press = corner.offset(6, 1, 1);
		level.setBlockAndUpdate(press.below(), Blocks.OAK_PLANKS.defaultBlockState());
		level.setBlockAndUpdate(press, Coffee.FRENCH_PRESS.defaultBlockState());
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		villager.snapTo(Vec3.atBottomCenterOf(corner.offset(1, 0, 1)));
		level.addFreshEntity(villager);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(villager.onGround(), "It is in the air")).thenExecute(() -> {
			Set<Pair<Holder<PoiType>, BlockPos>> places = Set.of(Pair.of(level.getPoiManager().getType(press).orElseThrow(), press));
			helper.assertTrue(villager.getNavigation().moveTo(corner.getX() + 2.5, corner.getY(), corner.getZ() + 7.5, 0.5), "It doesn't walk");

			for (int i = 0; i < 3; i++) {
				helper.assertTrue(Barista.findPressOnCounter(villager, places).isEmpty(), "It finds a way through the wall when it is asked for the time " + (i + 1));
			}

			villager.snapTo(Vec3.atBottomCenterOf(corner.offset(5, 0, 7)));
			villager.getNavigation().stop();
			helper.assertTrue(Barista.findPressOnCounter(villager, places).filter(path -> path.canReach() && path.getTarget().equals(press)).isPresent(), "It finds no way in the same room");
			leave(helper, corner);
		}).thenSucceed();
	}

	/** Nine blocks of floor, and in the middle of the wall behind them a press on a counter that only reaches from one side. This is the press. */
	private static BlockPos kiosk(ServerLevel level, BlockPos corner) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 4, 2, 4)) {
			level.setBlockAndUpdate(corner.offset(pos), (pos.getX() % 4 == 0 || pos.getZ() % 4 == 0 ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
		}

		BlockPos press = corner.offset(2, 1, 4);
		level.setBlockAndUpdate(press.below(), Blocks.OAK_PLANKS.defaultBlockState());
		level.setBlockAndUpdate(press, Coffee.FRENCH_PRESS.defaultBlockState());
		return press;
	}

	/** They stop as soon as they are in the block in front of the counter, and in the rear part of it the game finds a press that stands so high too far away. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY)
	public void fromAllOverInFrontOfACounter(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos land = land(helper, 25);
		// Eight are there already, and eight come diagonally, four from each side.
		List<Vec3> starts = Stream.concat(DoubleStream.of(-0.42, -0.3, -0.15, 0.0, 0.05, 0.2, 0.35, 0.44).mapToObj(x -> new Vec3(2.5 + x, 0.0, 3.08)),
				DoubleStream.of(0.2, 0.3, 0.4, 0.5).boxed().flatMap(way -> Stream.of(new Vec3(2.0 - way, 0.0, 3.0 - way), new Vec3(3.0 + way, 0.0, 3.0 - way)))).toList();
		List<Worker> workers = new ArrayList<>();
		Map<Worker, Double> distances = new HashMap<>();

		for (int i = 0; i < starts.size(); i++) {
			BlockPos corner = land.offset(i % 4 * 4, 0, i / 4 * 5);
			BlockPos press = kiosk(level, corner);
			workers.add(new Worker(villager(level, Vec3.atLowerCornerOf(corner).add(starts.get(i))), press, corner));
		}

		helper.onEachTick(() -> {
			for (int i = 0; i < workers.size(); i++) {
				Worker worker = workers.get(i);

				if (worksAt(worker.villager, worker.press)) {
					distances.putIfAbsent(worker, worker.villager.position().distanceTo(Vec3.atCenterOf(worker.press)));
				} else if (!worker.villager.getBrain().hasMemoryValue(MemoryModuleType.POTENTIAL_JOB_SITE)) {
					// So that it doesn't stroll before it has noticed the press.
					worker.villager.getNavigation().stop();
					worker.villager.snapTo(Vec3.atLowerCornerOf(worker.corner).add(starts.get(i)));
				}
			}
		});
		List<Worker> others = IntStream.range(0, 4).mapToObj(i -> {
			BlockPos corner = land.offset(i * 4, 0, 20);
			BlockPos lectern = kiosk(level, corner);
			level.setBlockAndUpdate(lectern, Blocks.LECTERN.defaultBlockState());
			Villager villager = villager(level, Vec3.atLowerCornerOf(corner).add(i == 0 ? new Vec3(2.5, 0.0, 3.3) : i == 1 ? new Vec3(2.5, 0.0, 3.08) : i == 2 ? new Vec3(2.1, 0.0, 3.08) : new Vec3(1.5, 0.0, 2.5)));
			villager.getBrain().setMemory(MemoryModuleType.POTENTIAL_JOB_SITE, GlobalPos.of(level.dimension(), lectern));
			return new Worker(villager, lectern, corner);
		}).toList();
		helper.runAfterDelay(560, () -> others.forEach(other -> System.out.println("PLAYTHROUGH measured: at a lectern on a counter " + other.villager.position().distanceTo(Vec3.atCenterOf(other.press)) + ". "
				+ describe(other.villager, other.corner))));
		helper.startSequence().thenWaitUntil(() -> workers.forEach(worker -> worker.assertWorks(helper))).thenExecute(() -> {
			System.out.println("PLAYTHROUGH measured: they got the job after " + helper.getTick() + " ticks, and were as far away from the press as " + distances.values().stream().sorted().toList());
			helper.assertTrue(distances.values().stream().filter(distance -> distance > 2.0).count() >= 8, "They were too near to show anything: " + distances.values());
		}).thenExecuteAfter(570, () -> leave(helper, land)).thenSucceed();
	}

	private record Worker(Villager villager, BlockPos press, BlockPos corner) {
		private void assertWorks(GameTestHelper helper) {
			helper.assertTrue(villager.getVillagerData().profession().is(Barista.PROFESSION) && worksAt(villager, press), describe(villager, corner));
		}
	}

	/** Every second one leans against the wall, from where it can almost touch what is behind it. */
	private static Worker startBehindWall(ServerLevel level, BlockPos corner, BlockPos press, int number) {
		level.setBlockAndUpdate(press, Coffee.FRENCH_PRESS.defaultBlockState());
		return new Worker(villager(level, Vec3.atLowerCornerOf(corner).add(number % 2 == 0 ? 3.5 : 3.69, 0.0, 1.5)), press, corner);
	}

	/** Who has no bed stays at the workstation at night. Baristas would walk around if their press was no village for them. */
	@GameTest(maxTicks = 5000, environment = QualityOfLifeTests.NIGHT)
	public void staysAtItsPressAtNight(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerClockManager clocks = level.getServer().clockManager();
		Holder<WorldClock> clock = level.dimensionType().defaultClock().orElseThrow();
		List<BlockPos> places = IntStream.range(0, 8).mapToObj(i -> land(helper, 30 + i).offset(8, 0, 8)).toList();
		List<Villager> villagers = new ArrayList<>();

		for (int i = 0; i < 8; i++) {
			BlockPos place = places.get(i);
			level.setBlockAndUpdate(place.south(), (i < 4 ? Coffee.FRENCH_PRESS : Blocks.LECTERN).defaultBlockState());
			villagers.add(villager(level, Vec3.atBottomCenterOf(place)));
		}

		Vec3[] last = new Vec3[8];
		double[] walked = new double[2];
		helper.startSequence().thenWaitUntil(() -> {
			for (int i = 0; i < 8; i++) {
				helper.assertTrue(worksAt(villagers.get(i), places.get(i).south()), describe(villagers.get(i), places.get(i)));
			}
		}).thenExecute(() -> clocks.setTotalTicks(clock, 14000L)).thenExecuteAfter(200, () -> helper.onEachTick(() -> {
			for (int i = 0; i < 8; i++) {
				Vec3 pos = villagers.get(i).position();
				walked[i / 4] += last[i] == null ? 0.0 : pos.distanceTo(last[i]) / 4.0;
				last[i] = pos;
			}
		})).thenExecuteAfter(3000, () -> {
			System.out.println("Barista: in 3000 ticks of a night baristas walk " + walked[0] + " blocks, and librarians " + walked[1] + " at " + level.getDefaultClockTime() + ", they are "
					+ villagers.stream().map(villager -> villager.getBrain().getActiveNonCoreActivity()).toList());
			places.forEach(place -> leave(helper, place));
			helper.assertTrue(walked[0] < walked[1] + 5.0, "Baristas walk " + walked[0] + " blocks at night, and librarians " + walked[1]);
		}).thenSucceed();
	}

	private static boolean startsRaid(ServerLevel level, ServerPlayer player) {
		player.removeAllEffects();
		player.addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, 1000));
		MobEffects.BAD_OMEN.value().applyEffectTick(level, player, 0);
		return player.hasEffect(MobEffects.RAID_OMEN);
	}

	/** By itself the game tries it only in one of ten nights, and not every place that it chooses is good. */
	private static boolean startsSiege(ServerLevel level) {
		try {
			Method method = VillageSiege.class.getDeclaredMethod("tryToSetupSiege", ServerLevel.class);
			method.setAccessible(true);
			boolean starts = false;

			for (int i = 0; i < 20 && !starts; i++) {
				starts = (boolean) method.invoke(new VillageSiege(), level);
			}

			return starts;
		} catch (ReflectiveOperationException problem) {
			throw new AssertionError(problem);
		}
	}

	/** No beds and no bell are there, so nobody should besiege or raid it. With any other workstation it is a village, as always. */
	@GameTest(maxTicks = 2400, environment = QualityOfLifeTests.DAY)
	public void aCafeIsNoVillage(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = land(helper, 22);
		rooms(level, corner, false);
		BlockPos press = corner.offset(1, 0, 1);
		level.setBlockAndUpdate(press, Coffee.FRENCH_PRESS.defaultBlockState());
		Villager barista = villager(level, Vec3.atBottomCenterOf(corner.offset(2, 0, 4)));
		ServerPlayer player = CoffeeTest.join(level);
		player.snapTo(Vec3.atBottomCenterOf(corner.offset(6, 0, 4)));
		BlockPos lectern = corner.offset(5, 0, 1);
		AtomicReference<Villager> librarian = new AtomicReference<>();
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(worksAt(barista, press), describe(barista, corner))).thenExecuteAfter(20, () -> {
			helper.assertTrue(level.isCloseToVillage(player.blockPosition(), 1), "Patrols should keep away from a press");
			helper.assertFalse(startsRaid(level, player), "A raid starts in a café");
			helper.assertFalse(startsSiege(level), "Zombies besiege a café");
			level.setBlockAndUpdate(lectern, Blocks.LECTERN.defaultBlockState());
			librarian.set(villager(level, Vec3.atBottomCenterOf(corner.offset(6, 0, 2))));
		}).thenWaitUntil(() -> helper.assertTrue(worksAt(librarian.get(), lectern), describe(librarian.get(), corner))).thenExecuteAfter(20, () -> {
			helper.assertTrue(startsRaid(level, player), "No raid starts where a librarian lives");
			helper.assertTrue(startsSiege(level), "Zombies don't besiege a place where a librarian lives");
			CoffeeTest.leave(player);
			leave(helper, corner);
		}).thenSucceed();
	}

	/** Others throw what fits to their job, and those without one seeds. */
	@GameTest(maxTicks = 8000, environment = QualityOfLifeTests.DAY)
	public void thanksHeroes(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = land(helper, 23);
		rooms(level, corner, false);
		level.setBlockAndUpdate(corner.offset(1, 0, 1), Coffee.FRENCH_PRESS.defaultBlockState());
		Villager barista = Barista.create(level, corner.offset(2, 0, 2), Direction.SOUTH);
		level.addFreshEntity(barista);
		ServerPlayer player = CoffeeTest.join(level);
		player.snapTo(Vec3.atBottomCenterOf(corner.offset(2, 0, 5)));
		player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1000000));
		List<Item> gifts = List.of(Coffee.BEANS.get(Roast.BERRY), Coffee.BEANS.get(Roast.LIGHT));
		// Not while they sleep.
		helper.onEachTick(() -> barista.getBrain().setActiveActivityIfPossible(Activity.IDLE));
		helper.startSequence().thenWaitUntil(() -> {
			List<ItemStack> thrown = level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(12.0)).stream().map(ItemEntity::getItem).toList();
			helper.assertTrue(!thrown.isEmpty(), "It thanks nobody");
			helper.assertTrue(thrown.stream().allMatch(stack -> gifts.contains(stack.getItem())), "It throws " + thrown.stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())).toList());
		}).thenExecute(() -> {
			CoffeeTest.leave(player);
			leave(helper, corner);
		}).thenSucceed();
	}
}
