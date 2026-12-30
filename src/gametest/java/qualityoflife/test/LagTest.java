package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.BatteryBlockEntity;
import qualityoflife.lightning.ElectrifiedFloor;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningNetwork;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.SaplingerSpawner;
import qualityoflife.sapling.SaplingerType;
import qualityoflife.sapling.Saplingers;

/**
 * Measures how long the server is busy with the things of this mod, and writes that to the log. A tick may take 50000
 * microseconds. The limits are wide, because the computers that run this are slow and shared: they are only there to
 * notice when something has become many times slower.
 */
public class LagTest {
	private static final Block COPPER = Blocks.COPPER_BLOCK.weathering().unaffected();
	/** Far above all other tests. */
	private static final int ABOVE = 90;

	private interface Work {
		void run() throws Exception;
	}

	private final Map<String, Double> results = new LinkedHashMap<>();

	/** How long this takes once, in microseconds: the middle one of many tries. */
	private double measure(String name, int rounds, Work work) {
		double[] tries = new double[15];

		try {
			for (int i = 0; i < rounds * 5; i++) {
				work.run();
			}

			for (int i = 0; i < tries.length; i++) {
				long start = System.nanoTime();

				for (int round = 0; round < rounds; round++) {
					work.run();
				}

				tries[i] = (System.nanoTime() - start) / 1000.0 / rounds;
			}
		} catch (Exception e) {
			throw new IllegalStateException(name, e);
		}

		Arrays.sort(tries);
		double middle = tries[tries.length / 2];
		this.results.put(name, middle);
		System.out.printf("LAG %-44s %10.2f us   (from %.2f to %.2f)%n", name, middle, tries[0], tries[tries.length - 1]);
		return middle;
	}

	private void assertBelow(GameTestHelper helper, String name, double limit) {
		helper.assertTrue(this.results.get(name) < limit, name + " takes " + this.results.get(name) + " microseconds");
	}

	private static void floor(ServerLevel level, BlockPos corner, int size, Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(size - 1, 0, size - 1))) {
			level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	private static void clear(ServerLevel level, BlockPos corner, int size, int height) {
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(size - 1, height - 1, size - 1))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, Vec3 pos) {
		T entity = type.create(level, EntitySpawnReason.COMMAND);
		entity.snapTo(pos);
		level.addFreshEntity(entity);
		return entity;
	}

	@GameTest(maxTicks = 100)
	public void creatures(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(ABOVE);
		floor(level, corner, 8, Blocks.STONE);
		Map<String, EntityType<?>> types = new LinkedHashMap<>();
		types.put("silverfish", EntityTypes.SILVERFISH);
		types.put("chicken", EntityTypes.CHICKEN);
		types.put("gremlin", Gremlins.TYPES.get(GremlinType.COPPER));
		types.put("mushling", Mushrooms.MUSHLINGS.get(MushroomType.RED));
		types.put("saplinger", Saplingers.TYPES.get(SaplingerType.OAK));

		for (int round = 0; round < 2; round++) {
			types.forEach((name, type) -> {
				List<Entity> all = new ArrayList<>();

				for (int i = 0; i < 9; i++) {
					all.add(spawn(level, type, Vec3.atBottomCenterOf(corner.offset(1 + i % 3 * 2, 1, 1 + i / 3 * 2))));
				}

				measure("one tick of a " + name, 40, () -> all.forEach(Entity::tick));
				this.results.compute("one tick of a " + name, (key, time) -> time / all.size());
				all.forEach(Entity::discard);
			});
		}

		clear(level, corner, 8, 3);
		assertBelow(helper, "one tick of a gremlin", 1500.0);
		assertBelow(helper, "one tick of a mushling", 1500.0);
		assertBelow(helper, "one tick of a saplinger", 1500.0);
		helper.succeed();
	}

	@SuppressWarnings("unchecked")
	private static void tickBlockEntity(ServerLevel level, BlockPos pos) {
		BlockEntity entity = level.getBlockEntity(pos);
		BlockState state = level.getBlockState(pos);
		BlockEntityTicker<BlockEntity> ticker = (BlockEntityTicker<BlockEntity>) state.getTicker(level, entity.getType());
		ticker.tick(level, pos, state, entity);
	}

	/** 210 wires in a long line, back and forth, from a battery to a floor. */
	@GameTest(maxTicks = 200)
	public void wires(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(ABOVE + 10);
		floor(level, corner, 16, Blocks.STONE);
		List<BlockPos> wires = new ArrayList<>();
		BlockPos battery = corner.above();

		for (int z = 0; z < 16; z += 2) {
			boolean isEven = z / 2 % 2 == 0;

			for (int i = 0; i < 16; i++) {
				wires.add(corner.offset(isEven ? i : 15 - i, 1, z));
			}

			if (z < 14) {
				wires.add(corner.offset(isEven ? 15 : 0, 1, z + 1));
			}
		}

		wires.remove(battery);
		wires.forEach(pos -> level.setBlockAndUpdate(pos, Lightning.COPPER_WIRE.defaultBlockState()));
		level.setBlockAndUpdate(battery, Lightning.BATTERY.defaultBlockState().setValue(BatteryBlock.ON, true));
		// Below the last wires.
		floor(level, corner.offset(0, 0, 14), 2, COPPER);
		BlockPos cut = wires.get(100);
		BlockState wire = level.getBlockState(cut);
		boolean[] done = {false};
		helper.onEachTick(() -> {
			// Batteries only look around at such times, and for hammers at every fourth.
			if (done[0] || level.getGameTime() % 40 != 10) {
				return;
			}

			done[0] = true;
			((BatteryBlockEntity) level.getBlockEntity(battery)).addStrike(level);
			tickBlockEntity(level, battery);
			helper.assertTrue(level.getBlockState(wires.getLast()).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), "The power does not reach the end");
			measure("a battery with " + wires.size() + " wires, all 10 ticks", 20, () -> tickBlockEntity(level, battery));
			measure("placing and breaking a wire", 50, () -> {
				level.setBlockAndUpdate(cut, Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(cut, Lightning.COPPER_WIRE.defaultBlockState());
			});
			helper.assertTrue(level.getBlockState(cut).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, false)
					== wire.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, false), "The wire was " + wire);
			measure("lightning through all wires", 5, () -> {
				LightningNetwork.strike(level, wires.getFirst());
				LightningNetwork.finishAll();
			});
			clear(level, corner, 16, 2);
			assertBelow(helper, "a battery with " + wires.size() + " wires, all 10 ticks", 20000.0);
			assertBelow(helper, "lightning through all wires", 50000.0);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void floors(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(ABOVE);
		floor(level, corner, 12, COPPER);
		BlockPos middle = corner.offset(5, 0, 5);
		ElectrifiedFloor.power(level, List.of(middle), 100000);
		ElectrifiedFloor electrified = level.getEntitiesOfClass(ElectrifiedFloor.class, new net.minecraft.world.phys.AABB(middle).inflate(8.0)).getFirst();
		measure("one tick of an empty electrified floor", 500, electrified::tick);
		measure("keeping a floor electrified", 50, () -> ElectrifiedFloor.power(level, List.of(middle), 1));
		List<BlockPos> many = new ArrayList<>();

		for (int i = 0; i < 12; i++) {
			many.add(corner.offset(i, 0, 0));
		}

		measure("keeping a floor electrified by 12 wires", 50, () -> ElectrifiedFloor.power(level, many, 1));
		List<Entity> victims = new ArrayList<>();

		for (int i = 0; i < 9; i++) {
			victims.add(spawn(level, EntityTypes.ARMOR_STAND, Vec3.atBottomCenterOf(middle.offset(i % 3, 1, i / 3))));
		}

		measure("one tick of a floor with 9 on it", 500, electrified::tick);
		victims.forEach(Entity::discard);
		level.getEntitiesOfClass(ElectrifiedFloor.class, new net.minecraft.world.phys.AABB(middle).inflate(16.0)).forEach(Entity::discard);
		clear(level, corner, 12, 1);
		assertBelow(helper, "one tick of a floor with 9 on it", 1500.0);
		assertBelow(helper, "keeping a floor electrified by 12 wires", 20000.0);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void plants(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(ABOVE);
		floor(level, corner, 5, Blocks.GRASS_BLOCK);
		BlockPos spot = corner.offset(2, 1, 2);

		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.JUNGLE, SaplingerType.CHERRY)) {
			measure("planning a tree: " + type.id(), 2, () -> type.plan(level, spot));
		}

		List<GrowingPlant.Growth> plan = SaplingerType.OAK.plan(level, spot);
		measure("the ways out of " + plan.size() + " blocks, and their order", 1, () -> {
			GrowingPlant.grow(level, spot, plan);
			GrowingPlant.finishAll();
			plan.forEach(growth -> level.setBlock(growth.pos(), growth.before(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		});
		measure("planning and undoing a tree of the game", 1, () -> GrowingPlant.plan(level, spot, () -> {
			level.setBlock(spot, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
			return true;
		}));
		clear(level, corner, 5, 2);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void playersAndThings(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(ABOVE);
		floor(level, corner, 8, Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(Vec3.atBottomCenterOf(corner.offset(1, 1, 1)));
		ItemStack[] armor = {new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS)};
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

		for (int i = 0; i < 4; i++) {
			player.setItemSlot(slots[i], armor[i]);
		}

		measure("alloys of a player without any", 1000, () -> {
			for (Alloy alloy : Alloy.values()) {
				alloy.update(player);
			}
		});

		for (int i = 0; i < 4; i++) {
			armor[i].set(Metallurgy.ALLOY, i < 2 ? Alloy.SEA : Alloy.LEAPING);
		}

		measure("alloys of a player with some", 1000, () -> {
			for (Alloy alloy : Alloy.values()) {
				alloy.update(player);
			}
		});
		measure("looking for a place for a gremlin", 10, () -> {
			var gremlin = GremlinSpawner.spawnNear(level, player.blockPosition());

			if (gremlin != null) {
				gremlin.discard();
			}
		});
		measure("looking for a structure for a gremlin", 10, () -> {
			var gremlin = GremlinSpawner.spawnInStructure(level, player.blockPosition());

			if (gremlin != null) {
				gremlin.discard();
			}
		});
		measure("looking for a geode for a gremlin", 10, () -> {
			var gremlin = GremlinSpawner.spawnAroundGeode(level, player.blockPosition());

			if (gremlin != null) {
				gremlin.discard();
			}
		});
		measure("looking for a mountain for a gremlin", 10, () -> {
			var gremlin = GremlinSpawner.spawnOnTop(level, player.blockPosition());

			if (gremlin != null) {
				gremlin.discard();
			}
		});
		// Far away from the others, or there would soon be saplingers in their way.
		measure("looking for a place for a saplinger", 10, () -> {
			SaplingerSpawner.spawnNear(level, corner.offset(0, 0, 0));
			level.getEntitiesOfClass(qualityoflife.sapling.Saplinger.class, new net.minecraft.world.phys.AABB(corner).inflate(64.0, 300.0, 64.0),
					saplinger -> saplinger.tickCount == 0).forEach(Entity::discard);
		});

		ThrownHammer hammer = new ThrownHammer(level, player, new ItemStack(Lightning.THORS_HAMMER), 3);
		hammer.snapTo(Vec3.atBottomCenterOf(corner.offset(4, 4, 4)));
		level.addFreshEntity(hammer);
		measure("one tick of a thrown hammer", 100, () -> {
			hammer.snapTo(Vec3.atBottomCenterOf(corner.offset(4, 4, 4)));
			hammer.setDeltaMovement(0.1, 0.0, 0.0);

			if (!hammer.isRemoved()) {
				hammer.tick();
			}
		});
		hammer.discard();
		player.getInventory().clearContent();

		for (MushroomType type : MushroomType.values()) {
			measure("a burst of spores: " + type.id(), 2, () -> SporeEffects.burst(type, level, Vec3.atBottomCenterOf(corner.offset(4, 1, 4)), corner.offset(4, 1, 4), player));
		}

		GrowingPlant.finishAll();
		clear(level, corner.offset(-12, -4, -12), 32, 40);
		player.discard();
		helper.succeed();
	}
}
