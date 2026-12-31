package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.MushroomHutPiece;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shrooms;

public class MushroomHutTest {
	private static final ResourceKey<Structure> HUT = ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id("mushroom_hut"));
	private static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, QualityOfLife.id("chests/mushroom_hut"));
	private static final LevelHeightAccessor OVERWORLD_HEIGHT = LevelHeightAccessor.create(-64, 384);

	/** Parts of the names of what is only found in the nether, or made of it. None of that may be in the hut. */
	private static final List<String> ONLY_IN_THE_NETHER = List.of("crimson", "warped", "nether", "soul", "quartz", "blaze", "shroomlight", "glowstone", "froglight", "magma",
			"basalt", "blackstone", "redstone_lamp", "copper_bulb", "respawn_anchor", "brewing", "weeping", "twisting", "ghast", "wither", "ancient_debris");

	private static boolean isFromTheNether(Identifier id) {
		return ONLY_IN_THE_NETHER.stream().anyMatch(id.getPath()::contains);
	}

	private static boolean isFromTheNether(ItemStack stack) {
		return isFromTheNether(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	// What the data files say

	@GameTest
	public void dataIsThere(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		RegistryAccess registries = level.registryAccess();
		Holder<Biome> fields = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.MUSHROOM_FIELDS);
		Structure hut = hut(level).value();
		helper.assertTrue(hut.type() == Shrooms.MUSHROOM_HUT, "The structure has another type");
		helper.assertTrue(hut.biomes().size() == 1 && hut.biomes().contains(fields), "It is not only in mushroom fields");
		helper.assertTrue(placement(level).spacing() <= 4, "Small islands would have no start chunk");

		StructureTemplate template = level.getStructureTemplateManager().get(QualityOfLife.id("mushroom_hut")).orElse(null);
		helper.assertTrue(template != null, "No template");
		helper.assertTrue(template.getSize().equals(new BlockPos(27, 21, 27)), "The template has a size of " + template.getSize());

		for (var block : Map.of(Blocks.CHEST, 3, Shrooms.SPORE_HEART, 1).entrySet()) {
			int count = template.filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), block.getKey()).size();
			helper.assertTrue(count == block.getValue(), count + " of " + block.getKey());
		}

		helper.succeed();
	}

	@GameTest
	public void chestsAlwaysHaveSpores(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LootTable table = level.getServer().reloadableRegistries().getLootTable(LOOT);
		Set<Item> spores = Set.of(Mushrooms.SPORES.get(MushroomType.BROWN), Mushrooms.SPORES.get(MushroomType.RED));
		Set<Item> balls = Set.of(Mushrooms.SPORE_BALLS.get(MushroomType.BROWN), Mushrooms.SPORE_BALLS.get(MushroomType.RED));
		Set<Item> all = new HashSet<>();
		int withBalls = 0;

		for (int i = 0; i < 400; i++) {
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO)).create(LootContextParamSets.CHEST);
			List<ItemStack> loot = table.getRandomItems(params);
			Set<Item> items = loot.stream().map(ItemStack::getItem).collect(Collectors.toSet());
			helper.assertTrue(loot.size() <= 27, loot.size() + " stacks don't fit");
			helper.assertTrue(items.containsAll(spores), "Not both kinds of spores in " + loot);
			helper.assertTrue(loot.stream().noneMatch(MushroomHutTest::isFromTheNether), "Something from the nether in " + loot);
			helper.assertTrue(items.stream().anyMatch(item -> !spores.contains(item) && !balls.contains(item)), "Nothing else in " + loot);
			withBalls += items.stream().anyMatch(balls::contains) ? 1 : 0;
			all.addAll(items);
		}

		helper.assertTrue(withBalls > 280 && withBalls < 400, "Spore balls in " + withBalls + " of 400 chests");
		helper.assertTrue(all.containsAll(balls), "One kind of spore balls is missing in " + all);
		helper.assertTrue(all.containsAll(Set.of(Items.BREAD, Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.ARROW, Items.NAME_TAG)), "No regular loot in " + all);
		helper.assertTrue(Collections.disjoint(all, Mushrooms.CAPS.values()) && !all.contains(Shrooms.SPORE_CHESTPLATE), "The boss would be too easy to get: " + all);
		helper.assertFalse(all.contains(Mushrooms.TISSUE), "Only mushlings should have tissue");
		helper.succeed();
	}

	// The building

	/** Far away from all other tests, in an empty flat world. */
	@GameTest(maxTicks = 100)
	public void standsInEveryDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (Rotation rotation : Rotation.values()) {
			// Not in the middle of a chunk, so that all of its chunks cut it differently.
			BlockPos ground = surface(level, 40000 + 100 * rotation.ordinal() + rotation.ordinal() * 3, 40005);
			// Some hang in the air a bit.
			BlockPos middle = ground.above(rotation.ordinal() * 2);
			level.setBlockAndUpdate(ground.above(1).east(3), Blocks.WATER.defaultBlockState());
			place(level, new MushroomHutPiece(level.getStructureTemplateManager(), middle, rotation), rotation.ordinal());
			assertHut(helper, level, middle, rotation, ground.getY());
		}

		helper.succeed();
	}

	/** When the game saves a hut whose chunks are only there in part, the rest must not turn around. */
	@GameTest
	public void isSavedWithItsDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);

		for (Rotation rotation : Rotation.values()) {
			BlockPos middle = new BlockPos(1234, 70, -987);
			ChunkPos chunk = ChunkPos.containing(middle);
			StructureStart start = new StructureStart(hut(level).value(), chunk, 0, new PiecesContainer(List.of(new MushroomHutPiece(level.getStructureTemplateManager(), middle, rotation))));
			CompoundTag tag = start.createTag(context, chunk);
			StructureStart loaded = StructureStart.loadStaticStart(context, tag, level.getSeed());
			MushroomHutPiece piece = piece(loaded);
			helper.assertTrue(piece.getRotation() == rotation && piece.middle().equals(middle), rotation + " became " + piece.getRotation() + " at " + piece.middle());
			helper.assertTrue(loaded.getBoundingBox().equals(start.getBoundingBox()), "The box changed to " + loaded.getBoundingBox());
		}

		helper.succeed();
	}

	/** As with the place command, which allows every biome. */
	@GameTest(maxTicks = 100)
	public void canBePlacedByHand(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(2600, 2600);
		StructureStart start = hut(level).value().generate(hut(level), level.dimension(), level.registryAccess(), level.getChunkSource().getGenerator(),
				level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED),
				level.getChunkSource().randomState(), level.getStructureTemplateManager(), level.getSeed(), chunk, 0, level, biome -> true);
		helper.assertTrue(start.isValid(), "Nothing to place");
		MushroomHutPiece piece = piece(start);
		BlockPos ground = surface(level, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
		helper.assertTrue(piece.middle().equals(ground), "It should be at " + ground + ", but is at " + piece.middle());
		place(level, start, 7);
		assertHut(helper, level, ground, piece.getRotation(), ground.getY());
		helper.succeed();
	}

	private static Holder<Structure> hut(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(HUT);
	}

	private static RandomSpreadStructurePlacement placement(ServerLevel level) {
		var set = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, QualityOfLife.id("mushroom_huts")));
		return (RandomSpreadStructurePlacement) set.value().placement();
	}

	private static MushroomHutPiece piece(StructureStart start) {
		return (MushroomHutPiece) start.getPieces().getFirst();
	}

	/** The topmost block of the ground. */
	private static BlockPos surface(ServerLevel level, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		return new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
	}

	private static void place(ServerLevel level, MushroomHutPiece piece, int seed) {
		place(level, new StructureStart(hut(level).value(), ChunkPos.containing(piece.middle()), 0, new PiecesContainer(List.of(piece))), seed);
	}

	/** Chunk by chunk, in any order, as the game does it. */
	private static void place(ServerLevel level, StructureStart start, int seed) {
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = box.minX() - 16 >> 4; x <= box.maxX() + 16 >> 4; x++) {
			for (int z = box.minZ() - 16 >> 4; z <= box.maxZ() + 16 >> 4; z++) {
				chunks.add(new ChunkPos(x, z));
				level.getChunk(x, z);
			}
		}

		Collections.shuffle(chunks, new Random(seed));
		chunks.forEach(chunk -> start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
				new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk));
	}

	private static boolean isFree(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	private static void assertHut(GameTestHelper helper, ServerLevel level, BlockPos middle, Rotation rotation, int groundHeight) {
		String where = " in the hut with " + rotation;
		MushroomHutPiece piece = new MushroomHutPiece(level.getStructureTemplateManager(), middle, rotation);

		// Every block of the file, turned the right way.
		int count = 0;

		for (Block block : BuiltInRegistries.BLOCK) {
			for (var info : piece.template().filterBlocks(piece.templatePosition(), piece.placeSettings(), block)) {
				BlockState state = level.getBlockState(info.pos());
				helper.assertTrue(state == info.state(), state + " instead of " + info.state() + " at " + info.pos().subtract(middle) + where);
				helper.assertTrue(!isFromTheNether(BuiltInRegistries.BLOCK.getKey(block)), state + " is from the nether" + where);
				count++;
			}
		}

		helper.assertTrue(count > 5000, "Only " + count + " blocks" + where);

		// The T.
		Direction door = rotation.rotate(Direction.SOUTH);
		Direction side = door.getClockWise();
		BlockPos heart = middle.above(2);
		Set<BlockPos> body = Set.of(heart, heart.below(), heart.relative(side), heart.relative(side, -1));
		helper.assertTrue(level.getBlockState(heart).is(Shrooms.SPORE_HEART), "No heart" + where);
		helper.assertTrue(body.stream().filter(pos -> level.getBlockState(pos).is(Blocks.MUSHROOM_STEM)).count() == 3, "The stems are not around the heart" + where);

		// Room for a fight.
		for (int across = -4; across <= 4; across++) {
			for (int along = -3; along <= 3; along++) {
				BlockPos floor = middle.relative(side, across).relative(door, along);
				helper.assertTrue(level.getBlockState(floor).isSolidRender(), "No floor at " + across + ", " + along + where);

				for (int up = 1; up <= 5; up++) {
					helper.assertTrue(body.contains(floor.above(up)) || isFree(level, floor.above(up)), level.getBlockState(floor.above(up)) + " in the way" + where);
				}
			}
		}

		for (int up = 3; up <= 10; up++) {
			helper.assertTrue(level.getBlockState(middle.above(up)).isAir(), "Not enough room above the heart" + where);
		}

		// The way in and out, 3 wide and 4 high.
		for (int along = 4; along <= 12; along++) {
			for (int across = -1; across <= 1; across++) {
				for (int up = 1; up <= 4; up++) {
					BlockPos pos = middle.relative(door, along).relative(side, across).above(up);
					helper.assertTrue(isFree(level, pos), level.getBlockState(pos) + " in the doorway" + where);
				}
			}
		}

		// Three chests with something in them.
		int chests = 0;
		int shelves = 0;

		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-13, 0, -13), middle.offset(13, 21, 13))) {
			if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
				chests++;
				helper.assertTrue(LOOT.equals(chest.getLootTable()), "A chest has the loot of " + chest.getLootTable() + where);
				chest.unpackLootTable(null);
				helper.assertTrue(chest.countItem(Mushrooms.SPORES.get(MushroomType.BROWN)) >= 3 && chest.countItem(Mushrooms.SPORES.get(MushroomType.RED)) >= 3, "Not enough spores in a chest" + where);
			} else if (level.getBlockEntity(pos) instanceof ShelfBlockEntity shelf) {
				shelves++;
				helper.assertTrue(shelf.getItems().stream().noneMatch(ItemStack::isEmpty), "Not all three things are on a shelf: " + shelf.getItems() + where);
				helper.assertTrue(shelf.getItems().stream().noneMatch(MushroomHutTest::isFromTheNether), "Something from the nether is on a shelf: " + shelf.getItems() + where);
			}
		}

		helper.assertTrue(chests == 3, chests + " chests" + where);
		helper.assertTrue(shelves == 3, shelves + " shelves" + where);

		// Nothing hangs in the air or stands in water.
		for (BlockPos floor : BlockPos.betweenClosed(middle.offset(-11, 0, -11), middle.offset(11, 0, 11))) {
			if (floor.distSqr(middle) <= 121) {
				for (int y = middle.getY(); y >= groundHeight; y--) {
					helper.assertTrue(level.getBlockState(floor.atY(y)).isCollisionShapeFullBlock(level, floor.atY(y)), level.getBlockState(floor.atY(y)) + " below the floor" + where);
				}
			}
		}
	}

	// Where in the world

	/** A world that is never built. Its random state is new, so that nothing is remembered from the last time. */
	private record World(ServerLevel level, ChunkGenerator generator, RandomState random, long seed, LevelHeightAccessor height) {
		private static World of(ServerLevel level, ResourceKey<NoiseGeneratorSettings> settings, BiomeSource biomes, long seed) {
			Holder<NoiseGeneratorSettings> noise = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings);
			return new World(level, new NoiseBasedChunkGenerator(biomes, noise), RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, noise.value()), seed, OVERWORLD_HEIGHT);
		}

		private static World overworld(ServerLevel level, long seed) {
			return of(level, NoiseGeneratorSettings.OVERWORLD, MultiNoiseBiomeSource.createFromPreset(level.registryAccess()
					.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), seed);
		}

		private World forgetful() {
			return generator instanceof NoiseBasedChunkGenerator noise
					? new World(level, generator, RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, noise.generatorSettings().value()), seed, height)
					: this;
		}

		private StructureStart ask(ChunkPos chunk, Predicate<Holder<Biome>> allowed) {
			return hut(level).value().generate(hut(level), Level.OVERWORLD, level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED),
					random, level.getStructureTemplateManager(), seed, chunk, 0, height, allowed);
		}

		/** The chunk that asks, the middle of the hut and its direction, or nothing. */
		private Optional<String> find(ChunkPos chunk) {
			StructureStart start = ask(chunk, hut(level).value().biomes()::contains);
			return start.isValid() ? Optional.of(chunk + " " + piece(start).middle().toShortString() + " " + piece(start).getRotation()) : Optional.empty();
		}

		private int ground(int x, int z) {
			return generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
		}
	}

	private static boolean asksIn(ServerLevel level, long seed, ChunkPos chunk) {
		return placement(level).getPotentialStructureChunk(seed, chunk.x(), chunk.z()).equals(chunk);
	}

	/** All islands of which a part is near the origin, each as a list of its chunks. */
	private static List<List<ChunkPos>> findIslands(World world, int radius) {
		BiomeResolver biomes = world.generator.getBiomeSource().createUncachedResolver(world.random);
		Predicate<ChunkPos> isIsland = chunk -> biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(world.generator.getSeaLevel()),
				QuartPos.fromBlock(chunk.getMiddleBlockZ())).is(Biomes.MUSHROOM_FIELDS);
		Set<ChunkPos> seen = new HashSet<>();
		List<List<ChunkPos>> islands = new ArrayList<>();

		for (int x = -radius; x <= radius; x += 4) {
			for (int z = -radius; z <= radius; z += 4) {
				ChunkPos first = new ChunkPos(x, z);

				if (seen.contains(first) || !isIsland.test(first)) {
					continue;
				}

				List<ChunkPos> island = new ArrayList<>();
				ArrayDeque<ChunkPos> waiting = new ArrayDeque<>(List.of(first));
				seen.add(first);

				while (!waiting.isEmpty()) {
					ChunkPos chunk = waiting.poll();
					island.add(chunk);
					ChunkPos.rangeClosed(chunk, 1).filter(next -> !seen.contains(next) && isIsland.test(next)).forEach(next -> {
						seen.add(next);
						waiting.add(next);
					});
				}

				islands.add(island);
			}
		}

		return islands;
	}

	/** Whether a hut could stand here without getting wet. */
	private static boolean isDry(World world, ChunkPos chunk) {
		for (int x = -10; x <= 10; x += 10) {
			for (int z = -10; z <= 10; z += 10) {
				if (world.ground(chunk.getMiddleBlockX() + x, chunk.getMiddleBlockZ() + z) < world.generator.getSeaLevel()) {
					return false;
				}
			}
		}

		return true;
	}

	/** In real worlds, no matter who asks first, and how many at the same time. */
	@GameTest(maxTicks = 200)
	public void oneForEachIsland(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int islands = 0;

		for (long seed : new long[] {1L, 20250731L, -77L}) {
			World world = World.overworld(level, seed);
			int looked = 0;

			for (List<ChunkPos> island : findIslands(world, 400)) {
				List<ChunkPos> starts = new ArrayList<>(island.stream().filter(chunk -> asksIn(level, seed, chunk)).toList());

				if (island.size() < 12 || starts.isEmpty() || looked == 3) {
					continue;
				}

				long time = System.nanoTime();
				List<String> found = starts.stream().map(world::find).flatMap(Optional::stream).toList();
				String all = " on an island of " + island.size() + " chunks around " + island.getFirst() + " with the seed " + seed;
				System.out.println("Mushroom hut: " + found + all + ", " + starts.size() + " asked, in " + (System.nanoTime() - time) / 1000000 + " ms");
				helper.assertTrue(found.size() <= 1, found.size() + " huts" + all + ": " + found);
				helper.assertTrue(found.size() == 1 || starts.stream().noneMatch(chunk -> isDry(world, chunk)), "No hut" + all);

				Collections.shuffle(starts, new Random(seed));
				World second = world.forgetful();
				helper.assertTrue(starts.stream().map(second::find).flatMap(Optional::stream).toList().equals(found), "Another hut in another order" + all);
				World third = world.forgetful();
				helper.assertTrue(starts.parallelStream().map(third::find).flatMap(Optional::stream).toList().equals(found), "Another hut from several threads" + all);
				helper.assertTrue(world.forgetful().find(starts.getFirst()).equals(world.find(starts.getFirst())), "Another answer when asked alone" + all);

				if (!found.isEmpty()) {
					ChunkPos home = starts.stream().filter(chunk -> world.find(chunk).isPresent()).findFirst().orElseThrow();
					helper.assertTrue(world.forgetful().find(home).equals(Optional.of(found.getFirst())), "Another hut when asked alone" + all);
					BlockPos middle = piece(world.ask(home, hut(level).value().biomes()::contains)).middle();
					helper.assertTrue(middle.getY() >= world.generator.getSeaLevel() && middle.getY() < 200, "At a height of " + middle.getY() + all);
					helper.assertTrue(world.ground(middle.getX(), middle.getZ()) >= world.generator.getSeaLevel() - 1, "In the water" + all);
					helper.assertTrue(island.stream().anyMatch(chunk -> chunk.equals(ChunkPos.containing(middle))), "Not on its island" + all);
					// The game does not look further for the start of a structure.
					helper.assertTrue(ChunkPos.containing(middle).getChessboardDistance(home) <= 3, "Too far from its start" + all);
					islands++;
					looked++;
				}
			}
		}

		helper.assertTrue(islands >= 3, "Only " + islands + " islands");
		helper.succeed();
	}

	/** Worlds that are one mushroom field without an end get a hut now and then, and nothing breaks in caves, in the void or between islands in the sky. */
	@GameTest(maxTicks = 200)
	public void oddWorldsAreFine(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Holder<Biome> fields = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.MUSHROOM_FIELDS);
		RandomState random = World.overworld(level, 5L).random;
		World grass = new World(level, flat(fields, new FlatLayerInfo(1, Blocks.BEDROCK), new FlatLayerInfo(3, Blocks.MYCELIUM)), random, 5L, OVERWORLD_HEIGHT);
		List<ChunkPos> square = ChunkPos.rangeClosed(new ChunkPos(-64, -64), new ChunkPos(63, 63)).filter(chunk -> asksIn(level, 5L, chunk)).toList();
		long huts = square.stream().map(grass::find).filter(Optional::isPresent).count();
		helper.assertTrue(huts == 4, huts + " huts in four squares");

		World nothing = new World(level, flat(fields), World.overworld(level, 5L).random, 5L, OVERWORLD_HEIGHT);
		helper.assertTrue(square.stream().limit(50).map(nothing::find).noneMatch(Optional::isPresent), "A hut in the void");
		helper.assertTrue(!nothing.ask(new ChunkPos(3, 3), biome -> true).isValid(), "A hut in the void, by hand");

		for (var settings : List.of(NoiseGeneratorSettings.NETHER, NoiseGeneratorSettings.END, NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS,
				NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.LARGE_BIOMES)) {
			World world = World.of(level, settings, new FixedBiomeSource(fields), 5L);
			World low = new World(level, world.generator, world.random, 5L, LevelHeightAccessor.create(0, 256));

			for (World each : List.of(world.forgetful(), low)) {
				List<StructureStart> starts = new ArrayList<>(ChunkPos.rangeClosed(new ChunkPos(0, 0), new ChunkPos(63, 63)).filter(chunk -> asksIn(level, 5L, chunk))
						.map(chunk -> each.ask(chunk, hut(level).value().biomes()::contains)).filter(StructureStart::isValid).toList());
				helper.assertTrue(starts.size() <= 1, starts.size() + " huts in one square of " + settings);
				starts.add(each.ask(new ChunkPos(100, -50), biome -> true));
				starts.stream().filter(StructureStart::isValid).map(start -> piece(start).getBoundingBox()).forEach(box ->
						helper.assertTrue(box.minY() > each.height.getMinY() && box.maxY() <= each.height.getMaxY(), "A hut at " + box + " in " + settings));
			}
		}

		helper.succeed();
	}

	private static FlatLevelSource flat(Holder<Biome> biome, FlatLayerInfo... layers) {
		return new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of()).withBiomeAndLayers(List.of(layers), Optional.empty(), biome));
	}

	// The heart

	private static final BlockPos HEART = new BlockPos(3, 2, 3);
	private static final Vec3 PLACE_OF_PLAYER = new Vec3(3.5, 1.0, 6.5);

	/** A floor, the four blocks on it, and nothing else. */
	private static void build(GameTestHelper helper, Direction.Axis arms) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), pos.getY() == 0 ? Blocks.MYCELIUM : Blocks.AIR));
		helper.setBlock(HEART.below(), Blocks.MUSHROOM_STEM);
		helper.setBlock(HEART.relative(arms, 1), Blocks.MUSHROOM_STEM);
		helper.setBlock(HEART.relative(arms, -1), Blocks.MUSHROOM_STEM);
		helper.setBlock(HEART, Shrooms.SPORE_HEART);
	}

	private static List<BlockPos> body(Direction.Axis arms) {
		return List.of(HEART, HEART.below(), HEART.relative(arms, 1), HEART.relative(arms, -1));
	}

	private static List<BlockState> states(GameTestHelper helper) {
		List<BlockState> states = new ArrayList<>();
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> states.add(helper.getBlockState(pos)));
		return states;
	}

	private static ServerPlayer player(GameTestHelper helper, GameType mode) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(mode);
		player.snapTo(helper.absoluteVec(PLACE_OF_PLAYER), 180.0F, 0.0F);
		return player;
	}

	private static List<Shroomlord> bosses(GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(Shroomlord.class, new AABB(helper.absolutePos(HEART)).inflate(5.0));
	}

	/** Clicks on the heart as a client does: if the block does nothing, the item is used, which puts helmets on the head. */
	private static InteractionResult click(GameTestHelper helper, ServerPlayer player, ItemStack stack, InteractionHand hand) {
		player.setItemInHand(hand, stack);
		BlockPos heart = helper.absolutePos(HEART);
		InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), stack, hand, new BlockHitResult(Vec3.atCenterOf(heart).add(0.0, 0.0, 0.5), Direction.SOUTH, heart, false));

		if (!result.consumesAction() && result != InteractionResult.FAIL && !stack.isEmpty()) {
			player.gameMode.useItem(player, helper.getLevel(), stack, hand);
		}

		return result;
	}

	private static void assertUnchanged(GameTestHelper helper, ServerPlayer player, InteractionHand hand, List<BlockState> before, String when) {
		helper.assertTrue(states(helper).equals(before), "Blocks changed " + when);
		helper.assertTrue(player.getItemInHand(hand).getCount() == 1, "The cap is gone from the hand " + when);
		helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "The cap is on the head " + when);
		helper.assertTrue(bosses(helper).isEmpty(), "He came " + when);
	}

	@GameTest(maxTicks = 40)
	public void capWakesTheShroomlord(GameTestHelper helper) {
		int round = 0;

		for (Direction.Axis arms : List.of(Direction.Axis.X, Direction.Axis.Z)) {
			for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
				for (InteractionHand hand : InteractionHand.values()) {
					for (boolean sneaks : new boolean[] {false, true}) {
						MushroomType type = MushroomType.values()[round++ % 4];
						String when = " with a " + type + " cap, arms along " + arms + ", " + mode + ", " + hand + (sneaks ? ", sneaking" : "");
						build(helper, arms);
						ServerPlayer player = player(helper, mode);
						player.setShiftKeyDown(sneaks);
						InteractionResult result = click(helper, player, new ItemStack(Mushrooms.CAPS.get(type), 1), hand);
						helper.assertTrue(result.consumesAction(), "Nothing happened" + when);
						helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "The cap is on the head" + when);
						helper.assertTrue(bosses(helper).size() == 1, bosses(helper).size() + " came" + when);
						helper.assertTrue(player.getItemInHand(hand).getCount() == (mode == GameType.CREATIVE ? 1 : 0), "The wrong number of caps is left" + when);
						helper.assertTrue(body(arms).stream().allMatch(pos -> helper.getBlockState(pos).isAir()), "Blocks are left" + when);
						helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(helper.absolutePos(HEART)).inflate(4.0)).isEmpty(), "Something dropped" + when);
						Vec3 feet = helper.absoluteVec(Vec3.atBottomCenterOf(HEART.below()));
						helper.assertTrue(bosses(helper).getFirst().position().distanceTo(feet) < 0.6, "He came elsewhere" + when);
						bosses(helper).forEach(Shroomlord::discard);
						player.discard();
					}
				}
			}
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void incompleteBodyDoesNothing(GameTestHelper helper) {
		List<Runnable> faults = List.of(
				() -> helper.setBlock(HEART.below(), Blocks.AIR),
				() -> helper.setBlock(HEART.below(), Blocks.RED_MUSHROOM_BLOCK),
				() -> helper.setBlock(HEART.east(), Blocks.AIR),
				() -> helper.setBlock(HEART.west(), Blocks.BROWN_MUSHROOM_BLOCK),
				() -> {
					helper.setBlock(HEART.west(), Blocks.AIR);
					helper.setBlock(HEART.north(), Blocks.MUSHROOM_STEM);
				},
				() -> {
					helper.setBlock(HEART.west(), Blocks.AIR);
					helper.setBlock(HEART.above(), Blocks.MUSHROOM_STEM);
				});

		for (int i = 0; i < faults.size(); i++) {
			for (InteractionHand hand : InteractionHand.values()) {
				build(helper, Direction.Axis.X);
				faults.get(i).run();
				List<BlockState> before = states(helper);
				ServerPlayer player = player(helper, GameType.SURVIVAL);
				InteractionResult result = click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.RED)), hand);
				helper.assertTrue(result.consumesAction(), "The click should not go on to something else");
				assertUnchanged(helper, player, hand, before, "with fault " + i);
				player.discard();
			}
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void needsRoomAbove(GameTestHelper helper) {
		for (BlockPos obstacle : List.of(HEART.above(), HEART.above(2), HEART.above().north(), HEART.south())) {
			build(helper, Direction.Axis.X);
			helper.setBlock(obstacle, Blocks.STONE);
			List<BlockState> before = states(helper);
			ServerPlayer player = player(helper, GameType.SURVIVAL);
			click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.CRIMSON)), InteractionHand.MAIN_HAND);
			assertUnchanged(helper, player, InteractionHand.MAIN_HAND, before, "with a block at " + obstacle);
			player.discard();
		}

		// Things that one can walk through are not in the way.
		build(helper, Direction.Axis.X);
		helper.setBlock(HEART.below().north(), Blocks.RED_MUSHROOM);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.CRIMSON)), InteractionHand.MAIN_HAND);
		helper.assertTrue(bosses(helper).size() == 1, "A mushroom on the floor kept him away");
		bosses(helper).forEach(Shroomlord::discard);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void sleepsInPeacefulWorlds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);

		try {
			build(helper, Direction.Axis.Z);
			List<BlockState> blocks = states(helper);
			ServerPlayer player = player(helper, GameType.SURVIVAL);
			InteractionResult result = click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.WARPED)), InteractionHand.MAIN_HAND);
			helper.assertTrue(result.consumesAction(), "The click should not go on to something else");
			assertUnchanged(helper, player, InteractionHand.MAIN_HAND, blocks, "in a peaceful world");
		} finally {
			level.getServer().setDifficulty(before, true);
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void onlyForThoseWhoMayBuild(GameTestHelper helper) {
		for (GameType mode : List.of(GameType.ADVENTURE, GameType.SPECTATOR)) {
			for (InteractionHand hand : InteractionHand.values()) {
				for (boolean sneaks : new boolean[] {false, true}) {
					build(helper, Direction.Axis.X);
					List<BlockState> before = states(helper);
					ServerPlayer player = player(helper, mode);
					player.setShiftKeyDown(sneaks);
					InteractionResult result = click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.BROWN)), hand);
					// Or the game would put the cap on the head next.
					helper.assertTrue(mode == GameType.SPECTATOR || result.consumesAction(), "The click goes on to something else" + (sneaks ? ", sneaking" : ""));
					assertUnchanged(helper, player, hand, before, "in " + mode + (sneaks ? ", sneaking" : ""));
					player.discard();
				}
			}
		}

		helper.succeed();
	}

	/** The cap is always the last step. Building does nothing, and neither do other things in the hand. */
	@GameTest(maxTicks = 40)
	public void buildingDoesNotWakeHim(GameTestHelper helper) {
		build(helper, Direction.Axis.X);
		helper.setBlock(HEART.east(), Blocks.AIR);
		helper.setBlock(HEART.east(), Blocks.MUSHROOM_STEM);
		helper.setBlock(HEART, Blocks.AIR);
		helper.setBlock(HEART, Shrooms.SPORE_HEART);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		click(helper, player, ItemStack.EMPTY, InteractionHand.MAIN_HAND);
		click(helper, player, new ItemStack(Items.RED_MUSHROOM), InteractionHand.MAIN_HAND);
		click(helper, player, new ItemStack(Items.STICK), InteractionHand.OFF_HAND);
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(bosses(helper).isEmpty(), "He came without a cap");
			helper.assertTrue(body(Direction.Axis.X).stream().noneMatch(pos -> helper.getBlockState(pos).isAir()), "The blocks are gone");

			// Blocks are placed against it, as with any other.
			ItemStack stone = new ItemStack(Items.STONE);
			click(helper, player, stone, InteractionHand.MAIN_HAND);
			helper.assertBlockPresent(Blocks.STONE, HEART.south());
			helper.succeed();
		});
	}

	/** Torches on the stems and the like notice that the stems are gone. */
	@GameTest(maxTicks = 40)
	public void whatHungOnTheStemsFalls(GameTestHelper helper) {
		build(helper, Direction.Axis.X);
		BlockPos torch = HEART.east(2);
		helper.setBlock(torch, Blocks.WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, Direction.EAST));
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		click(helper, player, new ItemStack(Mushrooms.CAPS.get(MushroomType.RED)), InteractionHand.MAIN_HAND);
		bosses(helper).forEach(Shroomlord::discard);
		player.discard();
		helper.runAfterDelay(3, () -> {
			helper.assertBlockPresent(Blocks.AIR, torch);
			helper.succeed();
		});
	}

	@GameTest
	public void heartDropsItself(GameTestHelper helper) {
		BlockState heart = Shrooms.SPORE_HEART.defaultBlockState();
		ServerPlayer player = player(helper, GameType.SURVIVAL);

		for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.STICK), new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.IRON_HOE), new ItemStack(Items.IRON_AXE))) {
			List<ItemStack> drops = Block.getDrops(heart, helper.getLevel(), helper.absolutePos(HEART), null, player, tool);
			helper.assertTrue(drops.size() == 1 && drops.getFirst().is(Shrooms.SPORE_HEART_ITEM) && drops.getFirst().getCount() == 1, tool + " leaves " + drops);
		}

		helper.assertTrue(heart.is(BlockTags.MINEABLE_WITH_HOE) && heart.is(BlockTags.MINEABLE_WITH_AXE), "Hoes and axes should be best");
		helper.assertTrue(new ItemStack(Items.IRON_HOE).getDestroySpeed(heart) > 2.0F && new ItemStack(Items.IRON_AXE).getDestroySpeed(heart) > 2.0F, "Hoes and axes are slow");
		helper.assertTrue(heart.getLightEmission() == 9 && heart.isCollisionShapeFullBlock(helper.getLevel(), helper.absolutePos(HEART)), "It should glow and be a full block");
		helper.assertTrue(Objects.equals(Shrooms.SPORE_HEART.asItem(), Shrooms.SPORE_HEART_ITEM), "The block has another item");
		helper.succeed();
	}
}
