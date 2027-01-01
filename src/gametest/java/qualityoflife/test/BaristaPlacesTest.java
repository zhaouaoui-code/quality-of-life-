package qualityoflife.test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.VillageSiege;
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
	@GameTest(maxTicks = 1200)
	public void comesInThroughTheDoor(GameTestHelper helper) {
		List<Worker> workers = IntStream.range(0, 6).mapToObj(i -> {
			BlockPos corner = land(helper, i);
			rooms(helper.getLevel(), corner, true);
			return startBehindWall(helper.getLevel(), corner, corner.offset(5, 0, 1), i);
		}).toList();
		helper.startSequence().thenWaitUntil(() -> workers.forEach(worker -> worker.assertWorks(helper))).thenExecute(() -> workers.forEach(worker -> leave(helper, worker.corner))).thenSucceed();
	}

	/** Only the French press may be further away than other workstations, because of counters. */
	@GameTest(maxTicks = 1200)
	public void noOtherJobThroughTheWall(GameTestHelper helper) {
		List<Worker> workers = IntStream.range(0, 6).mapToObj(i -> {
			BlockPos corner = land(helper, 10 + i);
			rooms(helper.getLevel(), corner, false);
			helper.getLevel().setBlockAndUpdate(corner.offset(5, 0, 1), Blocks.LECTERN.defaultBlockState());
			return startBehindWall(helper.getLevel(), corner, corner.offset(1, 0, SIZE - 2), i);
		}).toList();
		helper.startSequence().thenWaitUntil(() -> workers.forEach(worker -> worker.assertWorks(helper))).thenExecute(() -> workers.forEach(worker -> leave(helper, worker.corner))).thenSucceed();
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

	/** Who has no bed stays at the workstation at night, and walks to no other place because that is a village. */
	@GameTest(maxTicks = 4000)
	public void staysAtItsPressAtNight(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos[] places = {land(helper, 20).offset(8, 0, 8), land(helper, 21).offset(8, 0, 8)};
		Villager barista = Barista.create(level, places[0], Direction.SOUTH);
		Villager librarian = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		librarian.snapTo(Vec3.atBottomCenterOf(places[1]));
		librarian.setVillagerData(librarian.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.LIBRARIAN));
		librarian.refreshBrain(level);
		librarian.setVillagerXp(1);
		librarian.setPersistenceRequired();
		List<Villager> villagers = List.of(barista, librarian);
		villagers.forEach(level::addFreshEntity);
		level.setBlockAndUpdate(places[0].south(), Coffee.FRENCH_PRESS.defaultBlockState());
		level.setBlockAndUpdate(places[1].south(), Blocks.LECTERN.defaultBlockState());
		double[] furthest = new double[2];
		AtomicReference<Long> night = new AtomicReference<>();
		helper.onEachTick(() -> {
			if (night.get() != null) {
				for (int i = 0; i < 2; i++) {
					villagers.get(i).getBrain().setActiveActivityIfPossible(Activity.REST);
					furthest[i] = Math.max(furthest[i], villagers.get(i).position().distanceTo(Vec3.atBottomCenterOf(places[i])));
				}
			}
		});
		helper.startSequence().thenWaitUntil(() -> {
			helper.assertTrue(worksAt(barista, places[0].south()), describe(barista, places[0]));
			helper.assertTrue(worksAt(librarian, places[1].south()), describe(librarian, places[1]));
		}).thenExecute(() -> night.set(level.getGameTime())).thenExecuteAfter(2400, () -> {
			System.out.println("Barista: at night it was up to " + furthest[0] + " blocks away from its press, and a librarian up to " + furthest[1] + " blocks from its lectern");
			helper.assertTrue(furthest[0] < furthest[1] + 4.0, "The barista was " + furthest[0] + " blocks away from its press, and a librarian " + furthest[1]);
			List.of(places).forEach(place -> leave(helper, place));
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
	@GameTest(maxTicks = 2400, environment = QualityOfLifeTests.ALONE)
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
	@GameTest(maxTicks = 8000)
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
