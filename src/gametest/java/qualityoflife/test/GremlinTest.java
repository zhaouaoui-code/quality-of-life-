package qualityoflife.test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinGlowBlock;
import qualityoflife.gremlin.GremlinHome;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.JockType;
import qualityoflife.gremlin.OreJock;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.Lightning;

public class GremlinTest {
	private static final BlockPos SPOT = new BlockPos(2, 2, 2);

	private record Drop(Item item, int least, int most) {
	}

	private static Drop drop(GremlinType type) {
		return switch (type) {
			case COAL -> new Drop(Items.COAL, 2, 2);
			case COPPER -> new Drop(Items.RAW_COPPER, 2, 2);
			case IRON -> new Drop(Items.RAW_IRON, 1, 2);
			case GOLD -> new Drop(Items.RAW_GOLD, 1, 2);
			case REDSTONE -> new Drop(Items.REDSTONE, 1, 2);
			case LAPIS -> new Drop(Items.LAPIS_LAZULI, 1, 2);
			case EMERALD -> new Drop(Items.EMERALD, 1, 2);
			case DIAMOND -> new Drop(Items.DIAMOND, 1, 2);
			case AMETHYST -> new Drop(Items.AMETHYST_SHARD, 1, 2);
			case PUREST_IRON -> new Drop(Katanas.PUREST_IRON_NUGGET, 3, 6);
			case NETHER_GOLD -> new Drop(Items.GOLD_NUGGET, 1, 9);
			case NETHER_QUARTZ -> new Drop(Items.QUARTZ, 1, 2);
			case ANCIENT_DEBRIS -> new Drop(Items.ANCIENT_DEBRIS, 1, 2);
		};
	}

	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos, block));
	}

	/** As from a spawn egg. */
	private static Gremlin spawn(GameTestHelper helper, GremlinType type, BlockPos pos) {
		Gremlin gremlin = Gremlins.TYPES.get(type).spawn(helper.getLevel(), helper.absolutePos(pos), EntitySpawnReason.SPAWN_ITEM_USE);
		gremlin.setNoAi(true);
		// The only players here are those of other tests, which can be far away.
		gremlin.setPersistenceRequired();
		return gremlin;
	}

	private static boolean glows(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos).is(Gremlins.GLOW);
	}

	@GameTest
	public void gremlinsDropTheirOre(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();

		for (GremlinType type : GremlinType.values()) {
			Drop drop = drop(type);
			int least = Integer.MAX_VALUE;
			int most = 0;

			for (int i = 0; i < 120; i++) {
				Gremlin gremlin = spawn(helper, type, SPOT);
				gremlin.kill(level);
				List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, gremlin.getBoundingBox().inflate(2.0));
				helper.assertTrue(items.stream().allMatch(item -> item.getItem().is(drop.item)), type + " drops " + items);
				int count = items.stream().mapToInt(item -> item.getItem().getCount()).sum();
				least = Math.min(least, count);
				most = Math.max(most, count);
				items.forEach(ItemEntity::discard);
				gremlin.discard();
			}

			helper.assertTrue(least == drop.least && most == drop.most, type + " drops " + least + " to " + most);
		}

		helper.succeed();
	}

	private static OreJock spawnJock(GameTestHelper helper, JockType type, BlockPos pos) {
		OreJock jock = Gremlins.JOCKS.get(type).spawn(helper.getLevel(), helper.absolutePos(pos), EntitySpawnReason.SPAWN_ITEM_USE);
		jock.setNoAi(true);
		jock.setPersistenceRequired();
		return jock;
	}

	/** Always five, of everything that gremlins of its world are made of but coal. */
	@GameTest
	public void jocksDropFiveOres(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Map<JockType, Set<Item>> ores = Map.of(
				JockType.OVERWORLD, Set.of(Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD, Items.REDSTONE, Items.LAPIS_LAZULI, Items.EMERALD, Items.DIAMOND, Items.AMETHYST_SHARD),
				JockType.NETHER, Set.of(Items.GOLD_NUGGET, Items.QUARTZ, Items.ANCIENT_DEBRIS));

		for (JockType type : JockType.values()) {
			Map<Item, Integer> all = new HashMap<>();
			int withDebris = 0;

			for (int i = 0; i < 300; i++) {
				OreJock jock = spawnJock(helper, type, SPOT);
				jock.kill(level);
				List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, jock.getBoundingBox().inflate(2.0));
				Map<Item, Integer> some = new HashMap<>();
				items.forEach(item -> some.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum));
				int count = some.values().stream().mapToInt(Integer::intValue).sum();
				int nuggets = some.getOrDefault(Items.GOLD_NUGGET, 0);
				helper.assertTrue(nuggets == 0 ? count == 5 : count > 5 && count <= 5 * 6, type + " drops " + some);
				some.forEach((item, amount) -> all.merge(item, amount, Integer::sum));
				withDebris += some.containsKey(Items.ANCIENT_DEBRIS) ? 1 : 0;
				items.forEach(ItemEntity::discard);
				jock.discard();
			}

			System.out.println("PLAYTHROUGH measured: 300 of " + type + " drop " + all + ", and " + withDebris + " of them ancient debris");
			helper.assertTrue(all.keySet().equals(ores.get(type)), type + " drops " + all);
			helper.assertTrue(type == JockType.OVERWORLD || withDebris > 85 && withDebris < 165, withDebris + " of 300 drop ancient debris");
		}

		helper.succeed();
	}

	/** Tougher than any leader of zombies, who has up to 100 health. */
	@GameTest
	public void jocksAreTough(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();

		for (JockType type : JockType.values()) {
			OreJock jock = spawnJock(helper, type, SPOT);
			Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, SPOT.east(2));
			helper.assertTrue(jock.getHealth() == 120.0F, type + " has " + jock.getHealth() + " health");
			// It pushes where it looks.
			jock.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
			jock.setYBodyRot(jock.getYRot());
			jock.doHurtTarget(level, pig);
			helper.assertTrue(pig.getMaxHealth() - pig.getHealth() == 6.0F, type + " takes " + (pig.getMaxHealth() - pig.getHealth()));
			helper.assertTrue(pig.getDeltaMovement().horizontalDistance() > 0.4, type + " should push others away");
			jock.hurtServer(level, level.damageSources().source(Lightning.BOLT_DAMAGE), HammerBolt.DAMAGE);
			helper.assertTrue(jock.getHealth() == 20.0F, type + " has " + jock.getHealth() + " health after a bolt");
			helper.assertTrue(jock.isAlive() && jock.removeWhenFarAway(200.0 * 200.0), type + " should not stay forever");
			jock.discard();
			pig.discard();
		}

		helper.succeed();
	}

	/** One that rests in a Colory can't be hurt through the wall, but whoever sees only its shoulder through a narrow hole can hit that. */
	@GameTest
	public void restingJocksCanBeHitThroughHoles(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(4.6, 2.0, 0.5));
		OreJock jock = spawnJock(helper, JockType.OVERWORLD, SPOT);
		jock.snapTo(helper.absoluteVec(new Vec3(3.2, 2.0, 5.0)));
		jock.rest();
		BlockPos.betweenClosed(0, 2, 2, 7, 7, 2).forEach(pos -> helper.setBlock(pos, Blocks.STONE));
		helper.assertFalse(jock.hurtServer(level, level.damageSources().playerAttack(player), 10.0F), "It was hurt through the wall");
		helper.assertTrue(jock.isResting() && jock.getHealth() == 120.0F, "It should still rest");
		helper.setBlock(new BlockPos(4, 3, 2), Blocks.AIR);
		helper.assertFalse(jock.hasLineOfSight(player), "Its eyes should be hidden");
		helper.assertTrue(jock.hurtServer(level, level.damageSources().playerAttack(player), 10.0F), "Its shoulder can't be hit");
		helper.assertFalse(jock.isResting(), "It should wake up");
		BlockPos.betweenClosed(0, 2, 2, 7, 7, 2).forEach(pos -> helper.setBlock(pos, Blocks.AIR));
		player.discard();
		jock.discard();
		helper.succeed();
	}

	/** Like gremlins they are made of what they stand on, and shine. */
	@GameTest(maxTicks = 60)
	public void jocksAreLikeGremlins(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		helper.assertFalse(spawnJock(helper, JockType.OVERWORLD, new BlockPos(5, 2, 5)).isDeepslate(), "It should not be made of deepslate on stone");
		floor(helper, Blocks.DEEPSLATE);
		OreJock jock = spawnJock(helper, JockType.OVERWORLD, SPOT);
		helper.assertTrue(jock.isDeepslate() && !jock.fireImmune(), "It should be made of deepslate");
		OreJock nether = spawnJock(helper, JockType.NETHER, new BlockPos(5, 2, 2));
		helper.assertTrue(!nether.isDeepslate() && nether.fireImmune(), "That from the Nether should not burn");
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		jock.saveWithoutId(output);
		OreJock loaded = Gremlins.JOCKS.get(JockType.OVERWORLD).create(helper.getLevel(), EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		helper.assertTrue(loaded.isDeepslate(), "It forgets what it is made of");
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(helper.getLevel().getBlockState(jock.glowPos()).is(Gremlins.GLOW), "No light at the jock");
			jock.kill(helper.getLevel());
		}).thenIdle(30).thenExecute(() -> helper.assertFalse(helper.getLevel().getBlockState(jock.glowPos()).is(Gremlins.GLOW), "Its light stayed"))
		.thenSucceed();
	}

	/** Those from the Overworld are made of what they stand on, and stay like that. */
	@GameTest
	public void deepslateGremlinsLookDifferent(GameTestHelper helper) {
		for (GremlinType type : GremlinType.values()) {
			floor(helper, Blocks.STONE);
			helper.assertTrue(!spawn(helper, type, SPOT).isDeepslate(), type + " should not be made of deepslate on stone");
			floor(helper, Blocks.DEEPSLATE);
			Gremlin gremlin = spawn(helper, type, SPOT);
			helper.assertTrue(gremlin.isDeepslate() == type.canBeDeepslate(), type + " on deepslate");
			helper.assertTrue(reload(helper, gremlin).isDeepslate() == gremlin.isDeepslate(), type + " after saving");
			helper.assertTrue(gremlin.fireImmune() == (type.home == GremlinType.Home.NETHER), type + " in fire");
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void lightFollowsAGremlin(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos there = SPOT.offset(3, 0, 3);
		Gremlin[] gremlin = {spawn(helper, GremlinType.COPPER, SPOT)};
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(glows(helper, SPOT), "No light at the gremlin");
			helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(SPOT)).getLightEmission() == GremlinGlowBlock.LIGHT, "Wrong light");
			gremlin[0].snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(there)));
		}).thenIdle(8).thenExecute(() -> {
			helper.assertTrue(glows(helper, there), "The light does not follow");
			helper.assertBlockPresent(Blocks.AIR, SPOT);
			gremlin[0].kill(helper.getLevel());
		}).thenIdle(8).thenExecute(() -> {
			helper.assertBlockPresent(Blocks.AIR, there);
			helper.assertTrue(BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).noneMatch(pos -> glows(helper, pos)), "Light stayed behind");
		}).thenSucceed();
	}

	/** Everything can be built where it shines, and nothing disappears for it. Where a plant or water is, the light is above it. */
	@GameTest(maxTicks = 40)
	public void lightTakesNoSpace(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		BlockPos forgotten = new BlockPos(7, 2, 0);
		helper.setBlock(forgotten, Gremlins.GLOW);
		helper.assertTrue(helper.getBlockState(forgotten).canBeReplaced(), "The light is in the way");
		List<Block> blocks = List.of(Blocks.TORCH, Blocks.RAIL, Blocks.SHORT_GRASS, Blocks.STONE_PRESSURE_PLATE, Blocks.SNOW, Blocks.MOSS_CARPET, Blocks.WATER);
		Map<BlockPos, Block> places = new HashMap<>();

		for (int i = 0; i < blocks.size(); i++) {
			BlockPos pos = new BlockPos(1 + i % 4 * 2, 2, 3 + i / 4 * 3);

			if (blocks.get(i) == Blocks.WATER) {
				Direction.Plane.HORIZONTAL.forEach(side -> helper.setBlock(pos.relative(side), Blocks.STONE));
			}

			helper.setBlock(pos, blocks.get(i));
			places.put(pos, blocks.get(i));
			spawn(helper, GremlinType.IRON, pos).setNoGravity(true);
		}

		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertBlockPresent(Blocks.AIR, forgotten);
			places.forEach((pos, block) -> {
				helper.assertBlockPresent(block, pos);
				helper.assertTrue(glows(helper, pos.above()), "No light above " + block);
			});
		}).thenSucceed();
	}

	/** Water flows on as if there was no light. */
	@GameTest(maxTicks = 80)
	public void waterFlowsThroughLight(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 2, 2, 7, 2, 4).forEach(pos -> helper.setBlock(pos, pos.getZ() == 3 && pos.getX() > 0 && pos.getX() < 7 ? Blocks.AIR : Blocks.STONE));
		spawn(helper, GremlinType.COAL, new BlockPos(3, 2, 3));
		helper.startSequence().thenIdle(8).thenExecute(() -> {
			helper.assertTrue(glows(helper, new BlockPos(3, 2, 3)), "No light in the channel");
			helper.setBlock(new BlockPos(1, 2, 3), Blocks.WATER);
		}).thenIdle(50).thenExecute(() -> {
			for (int x = 1; x < 7; x++) {
				helper.assertBlockPresent(Blocks.WATER, new BlockPos(x, 2, 3));
			}
		}).thenSucceed();
	}

	/** Where no block is far and wide, the game takes shortcuts with air. */
	@GameTest(maxTicks = 4000)
	public void lightWorksInEmptyAir(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// The lowest layer of a cube of 16 blocks that has nothing in it.
		BlockPos pos = helper.absolutePos(SPOT).atY(240);
		Gremlin gremlin = Gremlins.TYPES.get(GremlinType.GOLD).spawn(level, pos, EntitySpawnReason.SPAWN_ITEM_USE);
		gremlin.setNoAi(true);
		gremlin.setNoGravity(true);
		gremlin.setPersistenceRequired();
		gremlin.snapTo(Vec3.atBottomCenterOf(pos));
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(!gremlin.isRemoved() && gremlin.blockPosition().equals(pos), "The gremlin is gone: " + gremlin);
			helper.assertTrue(level.getBlockState(pos).is(Gremlins.GLOW), "No light in the air");
			// The game works out the brightness besides everything else, and the ticks of a test don't wait for it.
		}).thenWaitUntil(() -> helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) == GremlinGlowBlock.LIGHT, "It is " + level.getBrightness(LightLayer.BLOCK, pos) + " bright"))
		.thenExecute(gremlin::discard).thenIdle(12)
		.thenExecute(() -> helper.assertTrue(level.getBlockState(pos).is(Blocks.AIR), "The light stayed"))
		.thenWaitUntil(() -> helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) == 0, "It is still bright")).thenSucceed();
	}

	/** Those that someone keeps are not removed when nobody is around, also right after loading. */
	@GameTest
	public void keptGremlinsStay(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Gremlin gremlin = spawn(helper, GremlinType.LAPIS, SPOT);
		helper.assertTrue(gremlin.removeWhenFarAway(200.0 * 200.0), "A wild one should not stay forever");
		helper.setBlock(SPOT.east(2), Blocks.OAK_FENCE);
		gremlin.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(SPOT.east(2))), true);
		helper.assertTrue(!gremlin.removeWhenFarAway(200.0 * 200.0), "On a lead it should stay");
		Gremlin loaded = reload(helper, gremlin);
		helper.assertTrue(!loaded.removeWhenFarAway(200.0 * 200.0), "On a lead it should stay after loading");
		helper.succeed();
	}

	private static Gremlin reload(GameTestHelper helper, Gremlin gremlin) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		gremlin.saveWithoutId(output);
		Gremlin loaded = Gremlins.TYPES.get(gremlin.ore).create(helper.getLevel(), EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		return loaded;
	}

	/** Out of 20000 at every height. */
	private static Map<GremlinType, Integer> pick(int y, Function<RandomSource, GremlinType> choice) {
		Map<GremlinType, Integer> picked = new EnumMap<>(GremlinType.class);
		RandomSource random = RandomSource.create(y);

		for (int i = 0; i < 20000; i++) {
			picked.merge(choice.apply(random), 1, Integer::sum);
		}

		return picked;
	}

	@GameTest
	public void gremlinsAreAsRareAsTheirOre(GameTestHelper helper) {
		Map<GremlinType, Integer> caves = new EnumMap<>(GremlinType.class);
		Map<GremlinType, Integer> nether = new EnumMap<>(GremlinType.class);

		for (int y = -60; y <= 60; y += 8) {
			int height = y;
			pick(y, random -> GremlinSpawner.pick(random, height, false)).forEach((type, count) -> caves.merge(type, count, Integer::sum));
		}

		for (int y = 8; y <= 120; y += 8) {
			int height = y;
			pick(y, random -> GremlinSpawner.pick(random, height, true)).forEach((type, count) -> nether.merge(type, count, Integer::sum));
		}

		System.out.println("GREMLINS in caves " + caves + ", in the Nether " + nether + ", at -56 " + pick(-56, random -> GremlinSpawner.pick(random, -56, false)));
		helper.assertTrue(caves.keySet().equals(Set.of(GremlinType.COAL, GremlinType.COPPER, GremlinType.IRON, GremlinType.GOLD, GremlinType.REDSTONE, GremlinType.LAPIS, GremlinType.DIAMOND)), "In caves live " + caves);
		helper.assertTrue(caves.get(GremlinType.DIAMOND) * 5 < caves.get(GremlinType.COPPER), "Diamonds are too common: " + caves);
		helper.assertTrue(caves.get(GremlinType.GOLD) < caves.get(GremlinType.IRON), "Gold is too common: " + caves);
		helper.assertTrue(nether.keySet().equals(Set.of(GremlinType.NETHER_GOLD, GremlinType.NETHER_QUARTZ, GremlinType.ANCIENT_DEBRIS)), "In the Nether live " + nether);
		helper.assertTrue(nether.get(GremlinType.ANCIENT_DEBRIS) * 100 < nether.get(GremlinType.NETHER_QUARTZ), "Ancient debris is too common: " + nether);
		helper.succeed();
	}

	/** Caves, the Nether and mountains are full of gremlins, but only few of these are among them. */
	@GameTest
	public void rareGremlinsStayRare(GameTestHelper helper) {
		for (int y = -60; y <= 120; y += 12) {
			int height = y;
			Map<GremlinType, Integer> cave = pick(y, random -> GremlinSpawner.pick(random, height, false));
			helper.assertTrue(cave.getOrDefault(GremlinType.DIAMOND, 0) < 20000 * 0.02, "At " + y + " there are too many diamond ones: " + cave);

			// The Nether starts at 0.
			if (y >= 0) {
				Map<GremlinType, Integer> nether = pick(y, random -> GremlinSpawner.pick(random, height, true));
				helper.assertTrue(nether.getOrDefault(GremlinType.ANCIENT_DEBRIS, 0) < 20000 * 0.004, "At " + y + " there are too many of ancient debris: " + nether);
			}
		}

		Map<GremlinType, Integer> mountain = pick(120, GremlinHome.MOUNTAIN::pickOnTop);
		helper.assertTrue(mountain.keySet().equals(Set.of(GremlinType.COAL, GremlinType.EMERALD)) && Math.abs(mountain.get(GremlinType.EMERALD) - 200) < 80, "On mountains live " + mountain);
		helper.assertTrue(pick(120, GremlinHome.MESA::pickOnTop).keySet().equals(Set.of(GremlinType.GOLD)), "On mesas live others");
		helper.succeed();
	}

	/** Everyone has a place where they are much more common than elsewhere. */
	@GameTest
	public void gremlinsLoveTheirHomes(GameTestHelper helper) {
		Map<GremlinHome, Integer> heights = Map.of(GremlinHome.ANCIENT_CITY, -51, GremlinHome.TRIAL_CHAMBERS, -30, GremlinHome.MINESHAFT, 20, GremlinHome.FERRITE_CAVE, 20, GremlinHome.MESA, 40, GremlinHome.MOUNTAIN, 40,
				GremlinHome.FORTRESS, 60, GremlinHome.BASTION, 50);

		heights.forEach((home, y) -> {
			Map<GremlinType, Integer> here = pick(y, random -> home.pick(random, y));
			int usual = pick(y, random -> GremlinSpawner.pick(random, y, home.favorite.home == GremlinType.Home.NETHER)).getOrDefault(home.favorite, 0);
			double expected = usual * (1.0 - home.share) + 20000 * home.share;
			System.out.println("GREMLINS at home in " + home + ": " + here + ", elsewhere " + usual + " " + home.favorite);
			helper.assertTrue(here.get(home.favorite) > usual * 1.5 && Math.abs(here.get(home.favorite) - expected) < 6.0 * Math.sqrt(expected), home + " has " + here + " and not " + expected);
			helper.assertTrue(here.keySet().stream().allMatch(type -> type.home == home.favorite.home || home == GremlinHome.FERRITE_CAVE && type.home == GremlinType.Home.CAVES), "In " + home + " live " + here);
		});
		// A mineshaft under a mountain has both.
		Map<GremlinType, Integer> both = pick(40, random -> GremlinHome.MINESHAFT.pick(random, 40, GremlinHome.MOUNTAIN));
		helper.assertTrue(both.get(GremlinType.IRON) > 13500 && Math.abs(both.get(GremlinType.EMERALD) - 300) < 120, "In a mineshaft under a mountain live " + both);
		helper.succeed();
	}

	/** These lists come from the game, and could have other names one day. */
	@GameTest
	public void homesAreTheRightPlaces(GameTestHelper helper) {
		Registry<Structure> structures = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Registry<Biome> biomes = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);

		Map.of(BuiltinStructures.ANCIENT_CITY, GremlinHome.ANCIENT_CITY, BuiltinStructures.TRIAL_CHAMBERS, GremlinHome.TRIAL_CHAMBERS,
				BuiltinStructures.MINESHAFT, GremlinHome.MINESHAFT, BuiltinStructures.MINESHAFT_MESA, GremlinHome.MINESHAFT,
				Ferrite.CAVE, GremlinHome.FERRITE_CAVE, BuiltinStructures.FORTRESS, GremlinHome.FORTRESS, BuiltinStructures.BASTION_REMNANT, GremlinHome.BASTION)
				.forEach((key, home) -> helper.assertTrue(GremlinHome.ofStructure(structures.getOrThrow(key)) == home, key + " is no home"));
		helper.assertTrue(GremlinHome.ofStructure(structures.getOrThrow(BuiltinStructures.STRONGHOLD)) == null, "A stronghold is a home");

		Map.of(Biomes.BADLANDS, GremlinHome.MESA, Biomes.ERODED_BADLANDS, GremlinHome.MESA, Biomes.WOODED_BADLANDS, GremlinHome.MESA, Biomes.JAGGED_PEAKS, GremlinHome.MOUNTAIN,
				Biomes.STONY_PEAKS, GremlinHome.MOUNTAIN, Biomes.FROZEN_PEAKS, GremlinHome.MOUNTAIN, Biomes.SNOWY_SLOPES, GremlinHome.MOUNTAIN, Biomes.WINDSWEPT_HILLS, GremlinHome.MOUNTAIN, Biomes.GROVE, GremlinHome.MOUNTAIN)
				.forEach((key, home) -> helper.assertTrue(GremlinHome.ofBiome(biomes.getOrThrow(key)) == home, key + " is no home"));

		// The emerald ones live in ferrite caves too.
		helper.assertTrue(GremlinHome.ofBiome(biomes.getOrThrow(Biomes.CHERRY_GROVE)) == GremlinHome.MOUNTAIN, "A cherry grove is no mountain");

		for (ResourceKey<Biome> key : List.of(Biomes.PLAINS, Biomes.DESERT, Biomes.FOREST, Biomes.DEEP_DARK)) {
			helper.assertTrue(GremlinHome.ofBiome(biomes.getOrThrow(key)) == null, key + " is a home");
		}

		helper.succeed();
	}

	/** Else it would hunt them all the time and never leave. */
	@GameTest
	public void wardenLeavesGremlinsAlone(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Warden warden = helper.spawnWithNoFreeWill(EntityTypes.WARDEN, new BlockPos(2, 2, 2));
		helper.assertTrue(!warden.canTargetEntity(spawn(helper, GremlinType.DIAMOND, new BlockPos(5, 2, 5))), "The warden hunts a gremlin");
		helper.assertTrue(warden.canTargetEntity(helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 2, 2))), "The warden hunts nobody");
		warden.discard();
		helper.succeed();
	}

	/** Else ancient cities would never be quiet. */
	@GameTest(maxTicks = 4000)
	public void sculkDoesNotHearGremlins(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		// Wool around it, so that it doesn't hear the other tests.
		BlockPos.betweenClosed(0, 1, 0, 7, 6, 7).forEach(pos -> {
			if (pos.getX() % 7 == 0 || pos.getZ() % 7 == 0 || pos.getY() == 6) {
				helper.setBlock(pos, Blocks.WOOL.pick(DyeColor.WHITE));
			}
		});
		BlockPos sensor = new BlockPos(3, 2, 3);
		helper.setBlock(sensor, Blocks.SCULK_SENSOR);
		// A sensor only listens while all chunks around its own are running. Where the test stands is random.
		// They stay loaded, because others that run at the same time may need them.
		ServerLevel level = helper.getLevel();
		ChunkPos middle = ChunkPos.containing(helper.absolutePos(sensor));
		List<ChunkPos> chunks = ChunkPos.rangeClosed(middle, 1).toList();
		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		var pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 2, 5));
		List<Gremlin> gremlins = new ArrayList<>();
		// These chunks may take longer to load than the test takes, so the pig goes on until it is heard.
		helper.startSequence().thenWaitUntil(() -> {
			boolean heard = SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.ACTIVE;

			if (!heard) {
				pig.gameEvent(GameEvent.STEP);
			}

			helper.assertTrue(heard, "The sensor hears nobody");
		}).thenExecute(pig::discard).thenWaitUntil(() -> {
			helper.assertTrue(SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE, "The sensor does not calm down");
		}).thenExecute(() -> gremlins.add(spawn(helper, GremlinType.DIAMOND, new BlockPos(3, 2, 5)))).thenExecuteFor(40, () -> {
			gremlins.getFirst().gameEvent(GameEvent.STEP);
			helper.assertTrue(SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE, "The sensor heard a gremlin");
		}).thenSucceed();
	}

	/** A mistake in one of these lists would leave it empty. */
	@GameTest
	public void gremlinsHaveAGround(GameTestHelper helper) {
		for (Block block : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRANITE, Blocks.GRAVEL, Blocks.DRIPSTONE_BLOCK, Blocks.SCULK)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.CAVE_GROUND), block + " in caves");
		}

		for (Block block : List.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Ferrite.THERMITE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.MOSS_BLOCK, Blocks.STONE, Blocks.GRAVEL)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.FERRITE_CAVE_GROUND), block + " in ferrite caves");
		}

		for (Block block : List.of(Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_BRICKS, Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF, Blocks.OAK_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.NETHER_BRICKS, Blocks.POLISHED_BLACKSTONE_BRICKS)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.STRUCTURE_GROUND), block + " in structures");
		}

		for (Block block : List.of(Blocks.STONE, Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.GRASS_BLOCK, Blocks.RED_SAND, Blocks.TERRACOTTA)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.TOP_GROUND), block + " on top");
		}

		for (Block block : List.of(Blocks.AMETHYST_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.DEEPSLATE)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.GEODE_GROUND), block + " at a geode");
		}

		for (Block block : List.of(Blocks.NETHERRACK, Blocks.BASALT, Blocks.CRIMSON_NYLIUM, Blocks.SOUL_SAND, Blocks.GRAVEL)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.NETHER_GROUND), block + " in the Nether");
		}

		for (Block block : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.GRASS_BLOCK, Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE)) {
			helper.assertTrue(!block.defaultBlockState().is(GremlinSpawner.CAVE_GROUND), block + " is no cave");
		}

		helper.succeed();
	}
}
