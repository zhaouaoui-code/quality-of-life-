package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinHome;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.PlacedLights;
import qualityoflife.katana.Katanas;

/** The gremlins in ferrite caves, and above all the kind that lives nowhere else. */
public class PurestIronGremlinTest {
	private static final BlockPos SPOT = new BlockPos(3, 2, 3);
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** So much rock is around the cave in which it is tested. */
	private static final int ROCK = 26;
	private static final String HUT = "a hut in the cave";

	private static Gremlin spawn(GameTestHelper helper) {
		Gremlin gremlin = Gremlins.TYPES.get(GremlinType.PUREST_IRON).spawn(helper.getLevel(), helper.absolutePos(SPOT), EntitySpawnReason.SPAWN_ITEM_USE);
		gremlin.setNoAi(true);
		gremlin.setPersistenceRequired();
		return gremlin;
	}

	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos, block));
	}

	/** Looting changes nothing, as with the others. */
	@GameTest
	public void dropsNuggets(GameTestHelper helper) {
		floor(helper, Ferrite.FERRITE);
		ServerLevel level = helper.getLevel();
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		Map<String, Supplier<DamageSource>> ways = Map.of(
				"a bare hand", () -> {
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					return level.damageSources().playerAttack(player);
				},
				"looting", () -> {
					player.setItemInHand(InteractionHand.MAIN_HAND, KatanaTest.enchanted(helper, new ItemStack(Items.IRON_SWORD), Enchantments.LOOTING, 3));
					return level.damageSources().playerAttack(player);
				},
				"a fall", () -> level.damageSources().fall(),
				"lava", () -> level.damageSources().lava());

		ways.forEach((name, way) -> {
			int[] amounts = new int[10];
			Set<Integer> experience = new HashSet<>();

			for (int i = 0; i < 100; i++) {
				Gremlin gremlin = spawn(helper);
				gremlin.hurtServer(level, way.get(), 11.9F);
				helper.assertTrue(gremlin.isAlive(), "It has less than 12 health");
				// So soon after the first blow only what it does more counts.
				gremlin.hurtServer(level, way.get(), 12.2F);
				helper.assertTrue(!gremlin.isAlive(), "It survives " + name);
				AABB around = gremlin.getBoundingBox().inflate(2.0);
				List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, around);
				helper.assertTrue(items.stream().allMatch(item -> item.getItem().is(Katanas.PUREST_IRON_NUGGET)), name + " gives " + items);
				amounts[items.stream().mapToInt(item -> item.getItem().getCount()).sum()]++;
				List<ExperienceOrb> orbs = level.getEntitiesOfClass(ExperienceOrb.class, around);
				experience.add(orbs.stream().mapToInt(ExperienceOrb::getValue).sum());
				items.forEach(Entity::discard);
				orbs.forEach(Entity::discard);
				gremlin.discard();
			}

			System.out.println("GREMLINS of purest iron killed by " + name + ": 3 to 6 nuggets " + amounts[3] + ", " + amounts[4] + ", " + amounts[5] + ", " + amounts[6] + " times of 100, experience " + experience);
			helper.assertTrue(amounts[3] + amounts[4] + amounts[5] + amounts[6] == 100 && amounts[3] > 5 && amounts[6] > 5, name + " gives another number of nuggets");
			helper.assertTrue(experience.equals(Set.of(name.equals("a bare hand") || name.equals("looting") ? 3 : 0)), name + " gives " + experience + " experience");
		});
		helper.succeed();
	}

	/** From its egg, with a name or on a lead, saved and loaded. */
	@GameTest(maxTicks = 60)
	public void isLikeTheOthers(GameTestHelper helper) {
		floor(helper, Blocks.DEEPSLATE);
		ServerLevel level = helper.getLevel();
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos below = helper.absolutePos(SPOT.below());
		ItemStack egg = new ItemStack(Gremlins.SPAWN_EGGS.get(GremlinType.PUREST_IRON));
		egg.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, egg, new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false)));
		List<Gremlin> hatched = level.getEntitiesOfClass(Gremlin.class, new AABB(helper.absolutePos(SPOT)).inflate(1.0));
		helper.assertTrue(hatched.size() == 1 && hatched.getFirst().ore == GremlinType.PUREST_IRON, "The egg gives " + hatched);
		Gremlin gremlin = hatched.getFirst();
		gremlin.setNoAi(true);
		helper.assertTrue(gremlin.getHealth() == 12.0F && !gremlin.isDeepslate() && !gremlin.fireImmune(), "It is not as it should be");
		helper.assertTrue(gremlin.removeWhenFarAway(200.0 * 200.0) && !gremlin.isPersistenceRequired(), "A wild one should not stay forever");

		ItemStack tag = new ItemStack(Items.NAME_TAG);
		tag.set(DataComponents.CUSTOM_NAME, Component.literal("Silver"));
		tag.interactLivingEntity(player, gremlin, InteractionHand.MAIN_HAND);
		helper.assertTrue(gremlin.isPersistenceRequired() && gremlin.getName().getString().equals("Silver"), "The name tag does nothing");
		gremlin.setHealth(7.0F);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		gremlin.saveWithoutId(output);
		Gremlin loaded = Gremlins.TYPES.get(GremlinType.PUREST_IRON).create(level, EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
		helper.assertTrue(loaded.getHealth() == 7.0F && loaded.isPersistenceRequired() && loaded.getName().getString().equals("Silver"), "It is another one after loading");

		Gremlin second = spawn(helper);
		second.setLeashedTo(player, true);
		helper.assertTrue(second.isLeashed() && !second.removeWhenFarAway(200.0 * 200.0), "It doesn't stay on a lead");
		second.discard();
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(level.getBlockState(gremlin.glowPos()).is(Gremlins.GLOW), "It gives no light");
			gremlin.discard();
		}).thenSucceed();
	}

	// In a cave

	/** What was found where. */
	private static final class Found {
		private int tries;
		private long time;
		private final Map<String, Map<GremlinType, Integer>> places = new HashMap<>();
		/** Of every other kind, how many there should be in the cave. */
		private final Map<GremlinType, Double> expected = new EnumMap<>(GremlinType.class);

		private int count(String place) {
			return places.getOrDefault(place, Map.of()).values().stream().mapToInt(Integer::intValue).sum();
		}

		private int purest(String place) {
			return places.getOrDefault(place, Map.of()).getOrDefault(GremlinType.PUREST_IRON, 0);
		}
	}

	/** A cave of another world, in a block of stone that is large enough for some rooms of a player. */
	private static final class Ground {
		private final ServerLevel level;
		private final StructureStart start;
		private final FerriteCavePiece cave;
		private final BoundingBox rock;
		private final RandomSource random = RandomSource.create(7L);
		private final Map<BlockPos, String> places = new HashMap<>();
		private final List<BlockPos> targets = new ArrayList<>();
		private List<CompletableFuture<?>> light = List.of();

		private Ground(ServerLevel level) {
			this.level = level;
			List<StructureStart> caves = Caves.in(Structures.World.overworld(level, 42L), 0, 0, 320).stream()
					.sorted(Comparator.comparingInt(one -> one.getBoundingBox().getXSpan() * one.getBoundingBox().getZSpan())).toList();
			// The smallest one belongs to another test.
			this.start = caves.stream().skip(1).filter(one -> one.getChunkPos().getChessboardDistance(caves.getFirst().getChunkPos()) > 24 && one.getChunkPos().getChessboardDistance(new ChunkPos(0, 0)) > 60).findFirst().orElseThrow();
			this.cave = FerriteCavePiece.of(start);
			BoundingBox box = cave.cave();
			this.rock = new BoundingBox(box.minX() - ROCK, Math.max(level.getMinY() + 1, box.minY() - 12), box.minZ() - ROCK, box.maxX() + ROCK, cave.show().getY(), box.maxZ() + ROCK);
		}

		private List<ChunkPos> chunks() {
			return ChunkPos.rangeClosed(new ChunkPos(rock.minX() >> 4, rock.minZ() >> 4), new ChunkPos(rock.maxX() >> 4, rock.maxZ() >> 4)).toList();
		}

		private void force(boolean isForced) {
			chunks().forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), isForced));
		}

		private boolean isReady() {
			return chunks().stream().allMatch(chunk -> level.isPositionEntityTicking(chunk.getWorldPosition()));
		}

		/** Another thread works out the light, and on a slow machine it can take long after so many blocks. Until then parts of the cave are as bright as the day. */
		private void askForLight() {
			light = chunks().stream().<CompletableFuture<?>>map(chunk -> level.getChunkSource().getLightEngine().waitForPendingTasks(chunk.x(), chunk.z())).toList();
		}

		private boolean hasLight() {
			return light.stream().allMatch(CompletableFuture::isDone);
		}

		private void fill(ChunkPos chunk, boolean isRock) {
			for (BlockPos pos : BlockPos.betweenClosed(Math.max(rock.minX(), chunk.getMinBlockX()), rock.minY(), Math.max(rock.minZ(), chunk.getMinBlockZ()),
					Math.min(rock.maxX(), chunk.getMaxBlockX()), rock.maxY() + 6, Math.min(rock.maxZ(), chunk.getMaxBlockZ()))) {
				int depth = rock.maxY() - pos.getY();
				Block block = !isRock || depth <= 0 ? Blocks.AIR : depth == 1 ? Blocks.GRASS_BLOCK : depth < 5 ? Blocks.DIRT : Blocks.STONE;
				level.setBlock(pos, block.defaultBlockState(), QUIETLY);
			}
		}

		/** The world of the tests has no caves of its own, so it has to be told. */
		private void dig() {
			Structures.place(level, start, 5);
			level.getChunk(start.getChunkPos().x(), start.getChunkPos().z()).setStartForStructure(start.getStructure(), start);
			chunks().forEach(chunk -> level.getChunk(chunk.x(), chunk.z()).addReferenceForStructure(start.getStructure(), start.getChunkPos().pack()));
		}

		private boolean isSolid(BlockPos pos) {
			return level.getBlockState(pos).isSolidRender();
		}

		/** Another hole in the same rock, and in the box of the cave. */
		private void build(String name, Block walls) {
			BoundingBox box = start.getBoundingBox();

			for (int i = 0; i < 20000; i++) {
				BlockPos corner = new BlockPos(random.nextIntBetweenInclusive(box.minX() + 2, box.maxX() - 10), random.nextIntBetweenInclusive(rock.minY() + 2, rock.maxY() - 16), random.nextIntBetweenInclusive(box.minZ() + 2, box.maxZ() - 10));
				List<BlockPos> room = BlockPos.betweenClosedStream(corner, corner.offset(8, 5, 8)).map(BlockPos::immutable).toList();

				if (room.stream().anyMatch(pos -> cave.isHollow(pos) || !isSolid(pos))) {
					continue;
				}

				for (BlockPos pos : room) {
					BlockPos in = pos.subtract(corner);
					boolean isWall = in.getX() % 8 == 0 || in.getZ() % 8 == 0 || in.getY() % 5 == 0;
					level.setBlock(pos, (isWall ? walls : Blocks.AIR).defaultBlockState(), QUIETLY);

					if (!isWall) {
						places.put(pos, name);

						if (in.getY() == 1) {
							targets.add(pos);
						}
					}
				}

				return;
			}

			throw new AssertionError("No room for " + name);
		}

		/** Parts of the cave stay as they are, parts get another ground, and in parts someone lays a floor. */
		private void furnish() {
			for (BlockPos pos : BlockPos.betweenClosed(cave.cave().minX(), cave.cave().minY(), cave.cave().minZ(), cave.cave().maxX(), cave.cave().maxY(), cave.cave().maxZ())) {
				if (!cave.isHollow(pos) || cave.isHollow(pos.below()) || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above()) || !isSolid(pos.below())) {
					continue;
				}

				int part = Math.floorMod(Mth.murmurHash3Mixer((pos.getX() >> 1) * 31 + (pos.getZ() >> 1)), 10);
				BlockPos floor = pos.immutable();

				if (part < 4) {
					places.put(floor, "cave");
				} else if (part < 8) {
					level.setBlock(floor.below(), (part < 6 ? Blocks.COBBLESTONE : Ferrite.IRON_FERRITE).defaultBlockState(), QUIETLY);
					places.put(floor, part < 6 ? "cobblestone of the cave" : "iron ferrite of the cave");
				} else if (level.isEmptyBlock(pos.above(2))) {
					level.setBlock(floor, (part == 8 ? Blocks.COBBLESTONE : Ferrite.FERRITE).defaultBlockState(), QUIETLY);
					floor = floor.above();
					places.put(floor, part == 8 ? "laid cobblestone" : "laid ferrite");
				}

				targets.add(floor);
			}
		}

		/** A hut that stands on the ground of the cave, where most of it fits in. */
		private void buildHut() {
			BlockPos corner = targets.stream().map(pos -> pos.offset(-4, -2, -4)).max(Comparator.comparingInt(one -> ownFloors(one).size())).orElseThrow();
			ownFloors(corner).forEach(pos -> places.put(pos, HUT));

			for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(8, 5, 8))) {
				BlockPos in = pos.subtract(corner);

				if ((in.getX() % 8 == 0 || in.getZ() % 8 == 0 || in.getY() == 5) && !isSolid(pos)) {
					level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), QUIETLY);
				}
			}
		}

		/** The places inside of such a hut where one stands on what the cave was born with. */
		private List<BlockPos> ownFloors(BlockPos corner) {
			return BlockPos.betweenClosedStream(corner.offset(1, 1, 1), corner.offset(7, 3, 7)).filter(pos -> places.getOrDefault(pos, "").endsWith("cave")).map(BlockPos::immutable).toList();
		}

		private Gremlin tryOne() {
			BlockPos target = targets.get(random.nextInt(targets.size()));
			float angle = random.nextFloat() * Mth.TWO_PI;
			return GremlinSpawner.spawnNear(level, target.offset(Math.round(Mth.cos(angle) * 28), 0, Math.round(Mth.sin(angle) * 28)));
		}

		private void spawnMany(Found found, int tries) {
			for (int i = 0; i < tries; i++) {
				long before = System.nanoTime();
				Gremlin gremlin = tryOne();
				found.time += System.nanoTime() - before;
				found.tries++;

				if (gremlin != null) {
					BlockPos pos = gremlin.blockPosition();
					String place = places.getOrDefault(pos, cave.isHollow(pos) ? "elsewhere in the cave" : "other rock");
					found.places.computeIfAbsent(place, key -> new EnumMap<>(GremlinType.class)).merge(gremlin.ore, 1, Integer::sum);

					if (cave.isHollow(pos) && gremlin.ore != GremlinType.PUREST_IRON) {
						int all = List.of(GremlinType.values()).stream().filter(type -> type.home == GremlinType.Home.CAVES).mapToInt(type -> type.amountAt(pos.getY())).sum();
						List.of(GremlinType.values()).stream().filter(type -> type.home == GremlinType.Home.CAVES).forEach(type -> found.expected.merge(type, (double) type.amountAt(pos.getY()) / all, Double::sum));
					}

					gremlin.discard();
				}
			}
		}
	}

	/**
	 * Only where the cave itself is, on the ground that it was born with, also if that has a hut around it: not in the rock around
	 * the cave, in other holes there or on what someone built, be it out of ferrite. The others live there as in every cave, also on cobblestone, but only there.
	 */
	@GameTest(maxTicks = 6000)
	public void livesOnlyInTheCave(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Ground ground = new Ground(level);
		Found found = new Found();
		List<ChunkPos> chunks = ground.chunks();
		ground.force(true);
		var sequence = helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ground.isReady(), "The chunks are not there yet"));
		chunks.forEach(chunk -> sequence.thenExecute(() -> ground.fill(chunk, true)).thenIdle(1));
		sequence.thenExecute(() -> {
			ground.dig();
			ground.furnish();
			ground.buildHut();
			ground.build("a hole in stone", Blocks.STONE);
			ground.build("a room of ferrite", Ferrite.FERRITE);
			ground.build("another room of ferrite", Ferrite.FERRITE);
			ground.build("a room of cobblestone", Blocks.COBBLESTONE);
		}).thenIdle(60).thenExecute(ground::askForLight).thenWaitUntil(() -> helper.assertTrue(ground.hasLight(), "The light is not there yet"));

		for (int i = 0; i < 200; i++) {
			sequence.thenExecute(() -> ground.spawnMany(found, 60)).thenIdle(1);
		}

		sequence.thenExecute(() -> check(helper, ground, found)).thenExecute(() -> limits(helper, ground)).thenExecute(() -> lights(helper, ground));
		chunks.forEach(chunk -> sequence.thenExecute(() -> ground.fill(chunk, false)).thenIdle(1));
		sequence.thenExecute(() -> ground.force(false)).thenSucceed();
	}

	private static void check(GameTestHelper helper, Ground ground, Found found) {
		System.out.println("GREMLINS in a " + Caves.size(ground.cave) + " ferrite cave, of " + found.tries + " tries, " + found.time / found.tries / 1000 + " microseconds each: " + found.places + ", expected besides purest iron " + found.expected);
		int all = 0;
		int purest = 0;

		for (String place : List.of("cave", "cobblestone of the cave", "iron ferrite of the cave", HUT)) {
			helper.assertTrue(found.count(place) > 40, "Too few on the ground of the cave: " + found.places);
			all += found.count(place);
			purest += found.purest(place);
		}

		helper.assertTrue(found.purest("cobblestone of the cave") + found.purest("iron ferrite of the cave") > 0, "There are none of purest iron on all grounds of the cave: " + found.places);
		helper.assertTrue(found.purest(HUT) > 0, "There are none of purest iron in a hut on the ground of the cave: " + found.places);
		helper.assertTrue(all > 800 && Math.abs((double) purest / all - 0.1) < 4.0 * Math.sqrt(0.09 / all), purest + " of " + all + " are of purest iron");

		for (String place : List.of("a hole in stone", "a room of ferrite", "another room of ferrite", "laid ferrite")) {
			helper.assertTrue(found.count(place) > 40, "Too few in " + place + " to say anything: " + found.places);
		}

		found.places.keySet().stream().filter(place -> !place.endsWith("cave")).forEach(place -> helper.assertTrue(found.purest(place) == 0, "There are some of purest iron in " + place + ": " + found.places));
		helper.assertTrue(found.count("a room of cobblestone") == 0 && found.count("laid cobblestone") == 0, "Cobblestone of players is a ground: " + found.places);
		Map<GremlinType, Integer> others = new EnumMap<>(GremlinType.class);
		found.places.forEach((place, kinds) -> {
			if (place.startsWith("laid") || place.endsWith("cave")) {
				kinds.forEach((type, count) -> others.merge(type, count, Integer::sum));
			}
		});
		found.expected.forEach((type, count) -> helper.assertTrue(Math.abs(others.getOrDefault(type, 0) - count) < 5.0 * Math.sqrt(count + 1.0), type + " should come " + count + " times: " + others));
	}

	/** It is one of the 8 around a player, and doesn't come on top of them. */
	private static void limits(GameTestHelper helper, Ground ground) {
		BlockPos center = ground.cave.room();
		AABB around = new AABB(center).inflate(80.0);
		Set<Integer> most = new HashSet<>();
		int purest = 0;

		for (int turn = 0; turn < 12; turn++) {
			for (int i = 0; i < 600; i++) {
				GremlinSpawner.spawnNear(ground.level, center);
			}

			List<Gremlin> gremlins = ground.level.getEntitiesOfClass(Gremlin.class, around);
			most.add(gremlins.size());
			purest += (int) gremlins.stream().filter(gremlin -> gremlin.ore == GremlinType.PUREST_IRON).count();
			gremlins.forEach(Entity::discard);
		}

		System.out.println("GREMLINS around one place in a ferrite cave: " + most + " at a time, " + purest + " of 96 of purest iron");
		helper.assertTrue(most.equals(Set.of(8)), "At a time there are " + most);
	}

	/** They don't mind the glow berries of the cave, but those of a player and torches. */
	private static void lights(GameTestHelper helper, Ground ground) {
		ServerLevel level = ground.level;
		BlockPos place = ground.cave.room();
		BlockPos vine = BlockPos.betweenClosedStream(ground.cave.cave()).filter(pos -> level.getBlockState(pos).is(BlockTags.CAVE_VINES) && level.getBlockState(pos).getLightEmission() > 0)
				.map(BlockPos::immutable).min(Comparator.comparingDouble(pos -> pos.distSqr(place))).orElse(null);

		if (vine != null) {
			helper.assertTrue(near(ground, vine) > 15, "The glow berries of the cave keep them away");
			PlacedLights.remember(level, vine, level.getBlockState(vine));
			helper.assertTrue(near(ground, vine) == 0, "They come to glow berries that someone planted");
		}

		BlockPos torch = ground.targets.stream().filter(pos -> ground.cave.isHollow(pos) && (vine == null || !pos.closerThan(vine, 20.0))).findFirst().orElseThrow();
		int before = near(ground, torch);
		BlockState air = level.getBlockState(torch);
		level.setBlock(torch, Blocks.TORCH.defaultBlockState(), QUIETLY);
		int after = near(ground, torch);
		level.setBlock(torch, air, QUIETLY);
		System.out.println("GREMLINS near a torch in a ferrite cave: " + after + " instead of " + before + (vine == null ? ", no glow berries there" : ""));
		helper.assertTrue(before > 15 && after == 0, "Near a torch there are " + after + " instead of " + before);
	}

	private static int near(Ground ground, BlockPos place) {
		int count = 0;

		for (int i = 0; i < 600; i++) {
			Gremlin gremlin = GremlinSpawner.spawnNear(ground.level, place.offset(i % 2 == 0 ? 22 : -22, 0, i % 4 < 2 ? 8 : -8));

			if (gremlin != null) {
				count += gremlin.blockPosition().distSqr(place) <= PlacedLights.DISTANCE * PlacedLights.DISTANCE ? 1 : 0;
				gremlin.discard();
			}
		}

		return count;
	}

	/** The home is asked by the structure and not by the blocks, so it takes nothing away from the others. */
	@GameTest
	public void needsACaveAroundIt(GameTestHelper helper) {
		floor(helper, Ferrite.FERRITE);
		helper.assertTrue(!GremlinHome.isInFerriteCave(helper.getLevel(), helper.absolutePos(SPOT)), "A floor of ferrite is a cave");
		helper.succeed();
	}
}
