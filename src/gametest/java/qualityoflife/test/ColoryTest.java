package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.colory.Colory;
import qualityoflife.colory.ColoryLand;
import qualityoflife.colory.ColoryPiece;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.OreJock;
import qualityoflife.mixin.StructurePalettesAccessor;

/** Colories in walls that the tests build, and how the jock inside behaves. */
public class ColoryTest {
	private static final int FAR = 90000;
	private static final int AROUND = 18;

	/** A wall of stone with a floor in front of it, and a Colory in it, chunk by chunk as the game does it. */
	private static StructureStart build(ServerLevel level, BlockPos middle, int turn, int seed, boolean isOvergrown) {
		Vec3 way = Vec3.directionFromRotation(0.0F, turn * 22.5F - 90.0F);
		Random random = new Random(seed);
		BlockState rock = (middle.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int[] steps = random.ints(64, -1, 1).toArray();
		ColoryLand land = (x, y, z) -> {
			double deep = (x - middle.getX()) * way.x + (z - middle.getZ()) * way.z;
			int step = deep < 7.0 ? steps[(x >> 1 & 7) * 8 + (z >> 1 & 7)] : 0;
			return deep < 0.4 || y < middle.getY() + step || y > middle.getY() + 9 ? ColoryLand.ROCK : ColoryLand.AIR;
		};

		for (int x = -AROUND; x <= AROUND; x++) {
			for (int z = -AROUND; z <= AROUND; z++) {
				for (int y = -6; y <= 10; y++) {
					pos.setWithOffset(middle, x, y, z);
					level.setBlock(pos, land.at(pos.getX(), pos.getY(), pos.getZ()) == ColoryLand.ROCK ? rock : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}

		ColoryPiece colory = ColoryPiece.make(seed, middle, turn, land);
		StructureStart start = new StructureStart(colory(level).value(), ChunkPos.containing(middle), 0, new PiecesContainer(List.of(colory)));
		// Ores, puddles and dripstone that come from each chunk and reach into its neighbors.
		Structures.place(level, start, seed, chunk -> {
			for (int i = 0; isOvergrown && i < 60; i++) {
				pos.set(chunk.getMinBlockX() + random.nextInt(-6, 22), middle.getY() + random.nextInt(-2, 7), chunk.getMinBlockZ() + random.nextInt(-6, 22));

				Block block = List.of(Blocks.DIAMOND_ORE, Blocks.WATER, Blocks.DRIPSTONE_BLOCK, Blocks.GRAVEL, Blocks.POINTED_DRIPSTONE).get(random.nextInt(5));

				if (colory.getBoundingBox().inflatedBy(3).isInside(pos) && (block != Blocks.POINTED_DRIPSTONE || level.isEmptyBlock(pos))) {
					level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		});
		return start;
	}

	private static Holder<Structure> colory(ServerLevel level) {
		return Structures.get(level, "colory");
	}

	private static void force(ServerLevel level, ColoryPiece colory, boolean isForced) {
		ChunkPos.rangeClosed(ChunkPos.containing(colory.middle()), 2).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), isForced));
	}

	private static void discardAll(ServerLevel level, ColoryPiece colory) {
		level.getEntitiesOfClass(Entity.class, AABB.of(colory.getBoundingBox()).inflate(30.0), entity -> entity instanceof Mob).forEach(Entity::discard);
	}

	@GameTest(maxTicks = 400)
	public void areWhole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<String> problems = new ArrayList<>();
		Map<GremlinType, Integer> kinds = new EnumMap<>(GremlinType.class);
		Set<String> looks = new HashSet<>();

		for (int i = 0; i < 32; i++) {
			// Also where four chunks meet, and right below and above the height at which stone becomes deepslate.
			BlockPos middle = new BlockPos(FAR + 64 * i + i * 3 % 16, List.of(60, -30, 1, 20, -3, -40).get(i % 6), FAR + i * 7 % 16);
			ColoryPiece colory = ColoryPiece.of(build(level, middle, i % 16, 1000 + i, i % 2 == 1));
			Colories.Report report = Colories.report(level, colory);
			int number = i;
			report.problems().forEach(problem -> problems.add(number + ": " + problem));
			Colories.wrongInside(level, colory, false).forEach(problem -> problems.add(number + ": " + problem));
			helper.assertFalse(Colories.isOpen(level, colory), "Number " + i + " is open");
			looks.add(report.counts().toString());
			Colories.gremlins(level, colory).forEach(gremlin -> kinds.merge(gremlin.ore, 1, Integer::sum));
			discardAll(level, colory);
		}

		System.out.println("PLAYTHROUGH measured: gremlins of 32 Colories " + kinds);
		helper.assertTrue(problems.isEmpty(), problems.size() + " problems: " + problems.stream().limit(6).toList());
		helper.assertTrue(looks.size() == 32, "Some look the same");
		helper.assertFalse(kinds.containsKey(GremlinType.PUREST_IRON) || kinds.containsKey(GremlinType.AMETHYST), "There are " + kinds);
		helper.succeed();
	}

	/** Somebody who lives on the other side of the wall. */
	private static ServerPlayer visitor(GameTestHelper helper, ColoryPiece colory, double deep) {
		ServerPlayer player = AngryMushlingTest.player(helper, Vec3.ZERO);
		Vec3 feet = Colories.front(colory, deep, 0.0, 0.0);
		player.snapTo(Vec3.atBottomCenterOf(Colories.floor(helper.getLevel(), feet)));
		return player;
	}

	/** Whether it has just hit the player. Somebody else may come along in the dark and do that too, which doesn't matter. */
	private static boolean isHitBy(ServerPlayer player, OreJock jock) {
		if (player.getHealth() == player.getMaxHealth()) {
			return false;
		}

		player.setHealth(player.getMaxHealth());
		return player.getLastDamageSource() != null && player.getLastDamageSource().getEntity() == jock;
	}

	@GameTest(maxTicks = 400)
	public void jockMindsItsOwnBusiness(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ColoryPiece colory = ColoryPiece.of(build(level, new BlockPos(FAR, 70, FAR + 200), 0, 7, false));
		force(level, colory, true);
		OreJock jock = Colories.jocks(level, colory).getFirst();
		ServerPlayer player = visitor(helper, colory, 7.5);

		for (int i = 0; i < 300; i += 20) {
			helper.runAtTickTime(40 + i, () -> {
				helper.assertTrue(jock.isResting() && jock.getTarget() == null, "It noticed somebody behind the wall");
				helper.assertFalse(jock.hurtServer(level, level.damageSources().playerAttack(player), 30.0F), "It was hurt through the wall");
				helper.assertFalse(jock.hurtServer(level, level.damageSources().explosion(player, player), 30.0F), "It was hurt by an explosion behind the wall");
				helper.assertFalse(jock.addEffect(new MobEffectInstance(MobEffects.POISON, 200), player), "It was poisoned through the wall");
				Vec3 before = jock.getDeltaMovement();
				jock.knockback(3.0, 1.0, 0.0, level.damageSources().playerAttack(player), 3.0F);
				helper.assertTrue(jock.getDeltaMovement().equals(before), "It was pushed through the wall");
				level.explode(null, player.getX(), player.getY() + 1.0, player.getZ(), 1.5F, Level.ExplosionInteraction.NONE);
				player.setHealth(player.getMaxHealth());
				helper.assertTrue(jock.getHealth() == jock.getMaxHealth() && Colories.wrongInside(level, colory, false).isEmpty(), "Somebody inside is missing or hurt: " + Colories.wrongInside(level, colory, false));
			});
		}

		helper.runAtTickTime(360, () -> {
			player.discard();
			discardAll(level, colory);
			force(level, colory, false);
			helper.succeed();
		});
	}

	/** What one digs out of the front, so many blocks wide and high. */
	private static void open(ServerLevel level, ColoryPiece colory, int wide, int high) {
		for (double deep = 2.5; deep < 8.0; deep += 0.4) {
			for (int aside = 0; aside < wide; aside++) {
				for (int up = 0; up < high; up++) {
					BlockPos pos = BlockPos.containing(Colories.front(colory, deep, aside - (wide - 1) / 2.0, up + 0.5));

					if (colory.isPart(pos) && !colory.isHollow(pos)) {
						level.destroyBlock(pos, false);
					}
				}
			}
		}
	}

	@GameTest(maxTicks = 700)
	public void jockWakesUp(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ColoryPiece colory = ColoryPiece.of(build(level, new BlockPos(FAR, 70, FAR + 400), 0, 8, false));
		force(level, colory, true);
		OreJock jock = Colories.jocks(level, colory).getFirst();
		ServerPlayer player = visitor(helper, colory, 9.0);
		int[] times = {-1, -1, -1};
		helper.runAtTickTime(80, () -> {
			helper.assertTrue(jock.isResting(), "It noticed somebody behind the wall");
			open(level, colory, 3, 3);
		});
		helper.onEachTick(() -> {
			int tick = (int) helper.getTick();

			if (tick <= 80) {
				return;
			}

			helper.assertTrue(tick < 600, "The times are " + Arrays.toString(times) + ", the jock is at " + jock.position().subtract(Vec3.atBottomCenterOf(colory.middle())) + " from the middle, the player at " + player.position().subtract(Vec3.atBottomCenterOf(colory.middle())));

			if (times[0] < 0 && !jock.isResting()) {
				times[0] = tick;
			}

			if (times[1] < 0 && jock.getTarget() == player) {
				times[1] = tick;
			}

			if (times[2] < 0 && isHitBy(player, jock)) {
				times[2] = tick;
				System.out.println("PLAYTHROUGH measured: the wall was open at 80, the jock roared at " + times[0] + ", came at " + times[1] + " and hit at " + times[2] + ", " + jock.position().distanceTo(Vec3.atBottomCenterOf(colory.middle())) + " blocks from the middle");
				helper.assertTrue(times[1] - times[0] >= 20, "It came after " + (times[1] - times[0]) + " ticks");
				helper.assertFalse(colory.isHollow(jock.blockPosition()), "It did not come out");
				helper.assertTrue(jock.hurtServer(level, level.damageSources().playerAttack(player), 10.0F) && jock.getHealth() < jock.getMaxHealth(), "Nobody can hurt it");
				player.discard();
				discardAll(level, colory);
				force(level, colory, false);
				helper.succeed();
			}
		});
	}

	/** It is awake and wants to come, but the hole is too small for it. */
	@GameTest(maxTicks = 700)
	public void jockStaysBehindSmallHole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ColoryPiece colory = ColoryPiece.of(build(level, new BlockPos(FAR, 70, FAR + 600), 4, 9, false));
		force(level, colory, true);
		OreJock jock = Colories.jocks(level, colory).getFirst();
		ServerPlayer player = visitor(helper, colory, 11.0);
		Vec3 hole = Colories.front(colory, 5.0, 0.0, 0.0);
		int[] came = {-1};
		double[] nearest = {Double.MAX_VALUE};
		helper.runAtTickTime(40, () -> open(level, colory, 1, 2));
		helper.onEachTick(() -> {
			int tick = (int) helper.getTick();

			if (tick <= 40) {
				return;
			}

			helper.assertTrue(colory.isHollow(jock.blockPosition()), "It came through a hole that is one block wide, to " + jock.position());
			helper.assertFalse(isHitBy(player, jock), "It hit somebody far away");

			if (came[0] < 0 && jock.isResting() && tick % 20 == 0) {
				// From the sides one doesn't see through such a hole.
				Vec3 middle = Vec3.atBottomCenterOf(colory.middle());
				jock.snapTo(middle.x, middle.y, middle.z);
			} else if (came[0] < 0 && jock.getTarget() == player) {
				came[0] = tick;
			}

			helper.assertTrue(tick < 400 || came[0] >= 0, "It didn't notice the hole" + (jock.isResting() ? " at all" : ""));

			if (came[0] < 0) {
				return;
			}

			nearest[0] = Math.min(nearest[0], jock.position().distanceTo(hole));

			if (tick == came[0] + 240) {
				System.out.println("PLAYTHROUGH measured: the jock wanted to come at " + came[0] + " and stood " + nearest[0] + " blocks from the small hole");
				helper.assertTrue(!jock.isResting() && jock.getTarget() == player, "It gave up");
				helper.assertTrue(nearest[0] < 3.0, "It was never nearer to the hole than " + nearest[0]);
				player.discard();
				discardAll(level, colory);
				force(level, colory, false);
				helper.succeed();
			}
		});
	}

	/** The command works out several places at the same time, and then many of them ask the same templates. */
	@GameTest
	public void templatesAnswerManyAtOnce(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CompoundTag saved = level.getStructureTemplateManager().getOrCreate(Identifier.withDefaultNamespace("village/plains/houses/plains_temple_3")).save(new CompoundTag());
		List<Block> blocks = BuiltInRegistries.BLOCK.stream().toList();

		for (int i = 0; i < 40; i++) {
			StructureTemplate template = new StructureTemplate();
			template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK), saved);
			StructureTemplate.Palette palette = ((StructurePalettesAccessor) template).qualityOfLife$getPalettes().getFirst();
			int found = blocks.parallelStream().mapToInt(block -> palette.blocks(block).size()).sum();
			helper.assertTrue(found == palette.blocks().size() && found > 0, "Of " + palette.blocks().size() + " blocks " + found + " were found");
		}

		helper.succeed();
	}

	/** Worlds can be higher or lower, or look quite different, and the game asks for Colories in all of them. */
	@GameTest(maxTicks = 100)
	public void looksForThemInAllKindsOfWorlds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BiomeSource biomes = Structures.World.overworld(level, 3L).generator().getBiomeSource();
		Map<String, Integer> found = new TreeMap<>();

		for (ResourceKey<NoiseGeneratorSettings> key : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES, NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS)) {
			Structures.World world = Structures.World.of(level, key, biomes, 3L);
			NoiseSettings noise = ((NoiseBasedChunkGenerator) world.generator()).generatorSettings().value().noiseSettings();

			for (LevelHeightAccessor height : List.of(LevelHeightAccessor.create(noise.minY(), noise.height()), LevelHeightAccessor.create(0, 48))) {
				Colories.Found colories = Colories.in(new Structures.World(level, world.generator(), world.random(), world.seed(), height), 1);
				found.put(key.identifier().getPath() + " up to " + height.getMaxY(), colories.starts().size());
				helper.assertTrue(colories.starts().stream().map(start -> ColoryPiece.of(start).getBoundingBox()).noneMatch(box -> height.isOutsideBuildHeight(box.minY()) || height.isOutsideBuildHeight(box.maxY())), "One is partly outside of " + key.identifier());
			}
		}

		System.out.println("PLAYTHROUGH measured: among 4 places in each kind of world there are Colories " + found);
		helper.succeed();
	}

	/** In a large world from before the update there is a lot to read before there is one, and the command still doesn't give up. */
	@GameTest(maxTicks = 100)
	public void commandLooksBeyondOldLand(GameTestHelper helper) {
		Structures.World world = Structures.World.overworld(helper.getLevel(), 7L);
		Colories.Search search = Colories.search(world, BlockPos.ZERO, chunk -> {
			if (Math.hypot(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()) > 2000) {
				return null;
			}

			try {
				Thread.sleep(60);
			} catch (InterruptedException problem) {
				throw new IllegalStateException(problem);
			}

			return StructureStart.INVALID_START;
		});
		System.out.println("PLAYTHROUGH measured: beyond 2000 blocks of old land the command began to work out places after " + search.times() + " ms and was done after " + search.time());
		helper.assertTrue(search.times().getFirst() > 2000, "This doesn't take long enough to show anything");
		helper.assertTrue(search.start() != null, "The command gave up");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void nobodyElseAppears(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		StructureStart start = build(level, new BlockPos(FAR, 70, FAR + 800), 8, 10, false);
		ColoryPiece colory = ColoryPiece.of(start);
		Structure structure = colory(level).value();
		BoundingBox box = start.getBoundingBox();
		force(level, colory, true);
		level.structureManager().setStartForStructure(structure, start, level.getChunk(start.getChunkPos().x(), start.getChunkPos().z()));
		ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4))
				.forEach(chunk -> level.structureManager().addReferenceForStructure(structure, start.getChunkPos().pack(), level.getChunk(chunk.x(), chunk.z())));
		BlockPos middle = colory.middle();
		helper.assertTrue(Colory.isInside(level, middle) && !Colory.isInside(level, middle.above(12)) && !Colory.isInside(level, middle.east(14)), "It doesn't know what is inside");

		for (MobCategory category : List.of(MobCategory.MONSTER, MobCategory.AMBIENT, MobCategory.CREATURE)) {
			helper.assertTrue(level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), category, middle).isEmpty(), "Others of the kind " + category + " may appear inside");
		}

		helper.runAtTickTime(60, () -> {
			Set<Gremlin> before = new HashSet<>(Colories.gremlins(level, colory));
			int others = 0;

			for (int i = 0; i < 1500; i++) {
				Gremlin gremlin = GremlinSpawner.spawnNear(level, middle.offset(level.getRandom().nextIntBetweenInclusive(-30, 30), 2, level.getRandom().nextIntBetweenInclusive(-30, 30)));

				if (gremlin != null) {
					others++;
					helper.assertFalse(colory.isHollow(gremlin.blockPosition()), "A new gremlin is inside at " + gremlin.blockPosition());
					gremlin.discard();
				}
			}

			System.out.println("PLAYTHROUGH measured: " + others + " gremlins came around a Colory, and none of them inside");
			helper.assertTrue(before.equals(new HashSet<>(Colories.gremlins(level, colory))) && others > 0, "There are others inside, or " + others + " outside");
			discardAll(level, colory);
			force(level, colory, false);
			helper.succeed();
		});
	}

	@GameTest(environment = QualityOfLifeTests.PEACEFUL, maxTicks = 100)
	public void hasNoJockInPeaceful(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
		ColoryPiece colory = ColoryPiece.of(build(level, new BlockPos(FAR, 70, FAR + 1000), 12, 11, false));
		force(level, colory, true);
		List<String> peaceful = Colories.wrongInside(level, colory, true);
		level.getServer().setDifficulty(before, true);
		helper.assertTrue(peaceful.isEmpty(), "In peaceful there are " + peaceful);
		helper.runAtTickTime(60, () -> {
			helper.assertTrue(Colories.wrongInside(level, colory, true).isEmpty(), "Afterwards there are " + Colories.wrongInside(level, colory, true));
			discardAll(level, colory);
			force(level, colory, false);
			helper.succeed();
		});
	}
}
