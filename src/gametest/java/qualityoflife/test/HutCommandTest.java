package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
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
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.building.BuildingPiece;
import qualityoflife.building.BuildingSearch;
import qualityoflife.building.TeleportCommand;
import qualityoflife.shroom.MushroomHutPiece;
import qualityoflife.shroom.Shrooms;

/** The command "/teleport mushroom_hut". The world of these tests has no mushroom islands, so the parts of it are tested one by one. */
public class HutCommandTest {
	private static final LevelHeightAccessor OVERWORLD_HEIGHT = LevelHeightAccessor.create(-64, 384);
	/** Of the ocean with the made-up islands. */
	private static final long SEED = 5L;

	private static Holder<Structure> hut(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id("mushroom_hut")));
	}

	private static Holder<StructureSet> huts(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, QualityOfLife.id("mushroom_huts")));
	}

	private static RandomSpreadStructurePlacement placement(ServerLevel level) {
		return (RandomSpreadStructurePlacement) huts(level).value().placement();
	}

	// Typing it

	private static List<String> suggestions(CommandDispatcher<CommandSourceStack> commands, String text, CommandSourceStack source) {
		return commands.getCompletionSuggestions(commands.parse(text, source)).join().getList().stream().map(Suggestion::getText).toList();
	}

	@GameTest
	public void isPartOfTheTeleportCommand(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		CommandDispatcher<CommandSourceStack> commands = server.getCommands().getDispatcher();
		CommandSourceStack operator = server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);
		CommandSourceStack guest = server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ALL);
		CommandNode<CommandSourceStack> teleport = commands.getRoot().getChild("teleport");
		helper.assertTrue(teleport.getChild("mushroom_hut") != null, "The teleport command does not know the huts");
		helper.assertTrue(teleport.getChild("targets") != null && teleport.getChild("location") != null && teleport.getChild("destination") != null, "The rest of the command is gone");
		helper.assertTrue(teleport.canUse(operator) && !teleport.canUse(guest), "The command has another permission");
		helper.assertTrue(commands.getRoot().getChild("tp").getRedirect() == teleport, "The short command leads somewhere else");

		for (String name : List.of("teleport", "tp")) {
			for (String start : List.of(" ", " mush")) {
				helper.assertTrue(suggestions(commands, name + start, operator).contains("mushroom_hut"), "No suggestion after /" + name + start);
				helper.assertTrue(!suggestions(commands, name + start, guest).contains("mushroom_hut"), "A suggestion for everybody after /" + name + start);
			}

			ParseResults<CommandSourceStack> whole = commands.parse(name + " mushroom_hut", operator);
			helper.assertTrue(!whole.getReader().canRead() && whole.getContext().getLastChild().getCommand() != null, "/" + name + " mushroom_hut is not a command");
			helper.assertTrue(commands.parse(name + " mushroom_hut", guest).getReader().canRead(), "Everybody can use /" + name + " mushroom_hut");

			for (String known : List.of(" ~ ~1 ~", " @s ~ ~1 ~", " @a @s", " @s 1 2 3 facing 4 5 6")) {
				ParseResults<CommandSourceStack> usual = commands.parse(name + known, operator);
				helper.assertTrue(!usual.getReader().canRead() && usual.getContext().getLastChild().getCommand() != null, "/" + name + known + " does not work any more");
			}
		}

		helper.succeed();
	}

	private static CommandSyntaxException refuse(GameTestHelper helper, String command, CommandSourceStack source) {
		try {
			source.getServer().getCommands().getDispatcher().execute(command, source);
		} catch (CommandSyntaxException problem) {
			return problem;
		}

		throw helper.assertionException("Nothing was wrong with /" + command);
	}

	@GameTest
	public void saysWhatIsWrong(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		Vec3 before = player.position();
		// These worlds are flat, and usually made without structures.
		String problem = server.overworld().structureManager().shouldGenerateStructures() ? "no_biomes" : "no_structures";

		for (String command : List.of("teleport mushroom_hut", "tp mushroom_hut")) {
			helper.assertTrue(refuse(helper, command, server.createCommandSourceStack()).getType() == CommandSourceStack.ERROR_NOT_PLAYER, "The console should be told that it is not a player");

			for (ServerLevel level : server.getAllLevels()) {
				CommandSyntaxException refusal = refuse(helper, command, player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER).withLevel(level));
				helper.assertTrue(((Component) refusal.getRawMessage()).getContents() instanceof TranslatableContents text
						&& text.getKey().equals("commands.quality_of_life.mushroom_hut." + problem), "In " + level.dimension() + " it says " + refusal.getMessage());
			}

			helper.assertTrue(player.position().equals(before) && player.level() == helper.getLevel(), "The player was moved to " + player.position());
		}

		BuildingSearch search = BuildingSearch.in(server.overworld(), Shrooms.HUT.key());
		helper.assertTrue(!search.isPossible() && search.find(BlockPos.ZERO, hut -> true).start() == null, "A hut in a flat world");
		player.discard();
		helper.succeed();
	}

	// The search

	private record Island(int x, int z, int radius) {
		private boolean contains(int x, int z) {
			return Math.hypot(x - this.x, z - this.z) <= radius;
		}

		private boolean contains(BlockPos pos) {
			return contains(pos.getX(), pos.getZ());
		}
	}

	/** An ocean with round mushroom islands in it. */
	private static final class Islands extends BiomeSource {
		private final Holder<Biome> fields;
		private final Holder<Biome> ocean;
		private final List<Island> islands;

		private Islands(ServerLevel level, List<Island> islands) {
			fields = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.MUSHROOM_FIELDS);
			ocean = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.OCEAN);
			this.islands = islands;
		}

		@Override
		protected MapCodec<? extends BiomeSource> codec() {
			return MapCodec.unit(this);
		}

		@Override
		protected Stream<Holder<Biome>> collectPossibleBiomes() {
			return Stream.of(fields, ocean);
		}

		@Override
		public BiomeResolver createResolver(Climate.Sampler climate) {
			return (x, y, z) -> islands.stream().anyMatch(island -> island.contains(x * 4 + 2, z * 4 + 2)) ? fields : ocean;
		}
	}

	private static RandomState random(ServerLevel level, ResourceKey<NoiseGeneratorSettings> settings, long seed) {
		return RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings).value());
	}

	private static BuildingSearch search(ServerLevel level, ChunkGenerator generator, ResourceKey<NoiseGeneratorSettings> settings, long seed, WorldBorder border) {
		return new BuildingSearch(Shrooms.HUT.key(), level.registryAccess(), generator,
				ChunkGeneratorStructureState.createForFlat(random(level, settings, seed), seed, ChunkPos.ZERO, generator.getBiomeSource(), Stream.of(huts(level))),
				level.getStructureTemplateManager(), OVERWORLD_HEIGHT, border, chunk -> null);
	}

	/** Even land, so that the hut of each island is near its middle. */
	private static BuildingSearch search(ServerLevel level, WorldBorder border, Island... islands) {
		Islands source = new Islands(level, List.of(islands));
		FlatLevelGeneratorSettings settings = new FlatLevelGeneratorSettings(Optional.empty(), source.fields, List.of())
				.withBiomeAndLayers(List.of(new FlatLayerInfo(1, Blocks.BEDROCK), new FlatLayerInfo(3, Blocks.MYCELIUM)), Optional.empty(), source.fields);
		return search(level, new FlatLevelSource(settings) {
			@Override
			public BiomeSource getBiomeSource() {
				return source;
			}
		}, NoiseGeneratorSettings.OVERWORLD, SEED, border);
	}

	private static void assertFound(GameTestHelper helper, BuildingSearch.Result result, Island island, String when) {
		helper.assertTrue(result.start() != null, "No hut " + when + ", within " + result.radius());
		BlockPos middle = BuildingPiece.of(result.start()).middle();
		helper.assertTrue(island.contains(middle), "A hut at " + middle + " instead of one on " + island + " " + when);
	}

	@GameTest(maxTicks = 100)
	public void findsTheNearestHut(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Island large = new Island(0, -1500, 1200);
		Island small = new Island(900, 0, 150);
		// Only a single chunk, in which the game asks for a hut.
		ChunkPos chunk = placement(level).getPotentialStructureChunk(SEED, 12, 4);
		Island tiny = new Island(chunk.getMiddleBlockX() + 2, chunk.getMiddleBlockZ() + 2, 10);
		BuildingSearch search = search(level, new WorldBorder(), large, small, tiny);
		helper.assertTrue(search.isPossible(), "Mushroom islands without huts");

		// The coast of the large one is nearer, but its hut is further away. The tiny one has none.
		BuildingSearch.Result first = search.find(BlockPos.ZERO, hut -> true);
		assertFound(helper, first, small, "from the origin");
		assertFound(helper, search.find(new BlockPos(0, 200, -700), hut -> true), large, "from the coast of the large island");
		assertFound(helper, search.find(new BlockPos(0, -50, -1500), hut -> true), large, "from the middle of the large island");
		assertFound(helper, search.find(new BlockPos(5000, 64, 3000), hut -> true), small, "from far away");
		assertFound(helper, search.find(BlockPos.ZERO, hut -> !small.contains(BuildingPiece.of(hut).middle())), large, "when the nearest one is refused");
		helper.assertTrue(search.find(BlockPos.ZERO, hut -> false).start() == null, "A hut although all were refused");

		// The same one from everywhere.
		StructureStart again = search(level, new WorldBorder(), small, large).find(new BlockPos(1500, 64, 900), hut -> true).start();
		helper.assertTrue(again.getChunkPos().equals(first.start().getChunkPos()) && BuildingPiece.of(again).middle().equals(BuildingPiece.of(first.start()).middle())
				&& again.getPieces().getFirst().getRotation() == first.start().getPieces().getFirst().getRotation(), "The hut depends on where one looks for it");

		// Nobody can go beyond the world border.
		WorldBorder border = new WorldBorder();
		border.setSize(2200.0);
		assertFound(helper, search(level, border, large, small).find(new BlockPos(0, 64, -900), hut -> true), small, "within the border");
		border.setSize(1000.0);
		helper.assertTrue(search(level, border, large, small).find(BlockPos.ZERO, hut -> true).start() == null, "A hut beyond the border");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void looksFarAway(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Island far = new Island(-29000, 21000, 300);
		long time = System.nanoTime();
		BuildingSearch.Result result = search(level, new WorldBorder(), far).find(BlockPos.ZERO, hut -> true);
		System.out.println("Hut search: an island 29000 blocks away in " + (System.nanoTime() - time) / 1000000 + " ms");
		assertFound(helper, result, far, "29000 blocks away");

		time = System.nanoTime();
		result = search(level, new WorldBorder()).find(new BlockPos(1000, 64, -1000), hut -> true);
		System.out.println("Hut search: no island within " + result.radius() + " blocks in " + (System.nanoTime() - time) / 1000000 + " ms");
		helper.assertTrue(result.start() == null && result.radius() >= 30000, "It ends after " + result.radius() + " blocks with " + result.start());
		helper.succeed();
	}

	private static ChunkGenerator generator(ServerLevel level, ResourceKey<NoiseGeneratorSettings> settings) {
		return new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(level.registryAccess().lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
				.getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings));
	}

	private static BuildingSearch overworld(ServerLevel level, ResourceKey<NoiseGeneratorSettings> settings, long seed) {
		return search(level, generator(level, settings), settings, seed, new WorldBorder());
	}

	/** In real worlds: compares it with what the game says for every single chunk that could have a hut, without any shortcut. */
	@GameTest(maxTicks = 400)
	public void agreesWithTheGame(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Holder<Structure> hut = hut(level);
		int compared = 0;

		for (long seed : new long[] {1L, 20250731L, -77L, 4L, 181L}) {
			BuildingSearch search = overworld(level, NoiseGeneratorSettings.OVERWORLD, seed);
			long time = System.nanoTime();
			BuildingSearch.Result result = search.find(BlockPos.ZERO, start -> true);
			long duration = (System.nanoTime() - time) / 1000000;
			helper.assertTrue(result.start() != null, "No hut with the seed " + seed + " within " + result.radius());
			BlockPos middle = BuildingPiece.of(result.start()).middle();
			double distance = Math.hypot(middle.getX(), middle.getZ());
			System.out.println("Hut search: with the seed " + seed + " the nearest hut is at " + middle.toShortString() + ", " + (int) distance + " blocks away, found in " + duration + " ms");
			helper.assertTrue(duration < 8000, "The search took " + duration + " ms");

			if (distance > 6000 || compared == 3) {
				continue;
			}

			RandomState random = random(level, NoiseGeneratorSettings.OVERWORLD, seed);
			ChunkGenerator generator = generator(level, NoiseGeneratorSettings.OVERWORLD);
			Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
			int range = (int) distance / 16 + 8;
			double least = Double.MAX_VALUE;
			StructureStart nearest = null;

			for (int x = -range; x <= range; x++) {
				for (int z = -range; z <= range; z++) {
					ChunkPos chunk = new ChunkPos(x, z);

					if (!placement(level).getPotentialStructureChunk(seed, x, z).equals(chunk)) {
						continue;
					}

					StructureStart start = hut.value().generate(hut, Level.OVERWORLD, level.registryAccess(), generator, generator.getBiomeSource(), climate, random,
							level.getStructureTemplateManager(), seed, chunk, 0, OVERWORLD_HEIGHT, hut.value().biomes()::contains);

					if (start.isValid() && Math.hypot(BuildingPiece.of(start).middle().getX(), BuildingPiece.of(start).middle().getZ()) < least) {
						least = Math.hypot(BuildingPiece.of(start).middle().getX(), BuildingPiece.of(start).middle().getZ());
						nearest = start;
					}
				}
			}

			helper.assertTrue(nearest != null && BuildingPiece.of(nearest).middle().equals(middle) && nearest.getChunkPos().equals(result.start().getChunkPos())
					&& nearest.getPieces().getFirst().getRotation() == result.start().getPieces().getFirst().getRotation(), "With the seed " + seed + " the nearest hut is "
					+ (nearest == null ? "nowhere" : "at " + BuildingPiece.of(nearest).middle()) + " instead of " + middle);
			compared++;
		}

		helper.assertTrue(compared > 0, "All huts were too far away to compare them");
		helper.succeed();
	}

	/** The server stands still while it looks. */
	@GameTest(maxTicks = 400)
	public void givesUpInTime(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (ResourceKey<NoiseGeneratorSettings> settings : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES)) {
			for (boolean isOld : new boolean[] {false, true}) {
				BuildingSearch search = overworld(level, settings, 9L);
				long time = System.nanoTime();
				// Where all land is old none of the huts is really there.
				BuildingSearch.Result result = search.find(BlockPos.ZERO, hut -> !isOld);
				long duration = (System.nanoTime() - time) / 1000000;
				System.out.println("Hut search: in " + settings.identifier() + (isOld ? " where all land is old " : " ") + "after " + result.radius() + " blocks and " + duration + " ms "
						+ (result.start() == null ? "nothing" : "a hut at " + BuildingPiece.of(result.start()).middle().toShortString()));
				helper.assertTrue(duration < 8000, "The search took " + duration + " ms");
			}
		}

		helper.succeed();
	}

	/** The chunks of old land know nothing of a hut, even if one belongs there. */
	@GameTest
	public void oldLandHasNoHut(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure structure = hut(level).value();
		ChunkPos home = new ChunkPos(4400, 4400);
		ChunkPos place = new ChunkPos(4402, 4399);
		StructureStart start = new StructureStart(structure, home, 0, new PiecesContainer(List.of(
				new MushroomHutPiece(level.getStructureTemplateManager(), place.getMiddleBlockPosition(70), Rotation.CLOCKWISE_90))));
		ChunkAccess first = level.getChunk(home.x(), home.z());
		ChunkAccess second = level.getChunk(place.x(), place.z());
		helper.assertTrue(!TeleportCommand.isBuilt(level, start), "A hut where none was built");

		try {
			first.setStartForStructure(structure, start);
			helper.assertTrue(!TeleportCommand.isBuilt(level, start), "A hut whose place is on old land");
			second.addReferenceForStructure(structure, home.pack());
			helper.assertTrue(TeleportCommand.isBuilt(level, start), "The hut is not noticed");
		} finally {
			first.setStartForStructure(structure, StructureStart.INVALID_START);
			second.setAllReferences(Map.of());
		}

		helper.succeed();
	}

	// Where one arrives

	/** What is in front of the door, and whether one still arrives a few blocks away from the hut. */
	private enum Obstacle {
		NOTHING(true), LAKE(false), WALL(false), HUGE_MUSHROOM(true), HILL(true), POOL(true), LAVA_AND_NO_WAY(false);

		private final boolean isOutside;

		Obstacle(boolean isOutside) {
			this.isOutside = isOutside;
		}

		/** Which block is there: so far from the middle of the hut towards the door, so far to its side, and so high above its floor. */
		private Block at(int along, int aside, int up) {
			return switch (this) {
				case NOTHING -> Blocks.AIR;
				case LAKE -> along >= 14 && up <= 0 ? Blocks.WATER : Blocks.AIR;
				case WALL -> along == 14 && up > 0 ? Blocks.STONE : Blocks.AIR;
				case HUGE_MUSHROOM -> along >= 15 && along <= 21 && Math.abs(aside) <= 3 && up == 6 ? Blocks.RED_MUSHROOM_BLOCK : Blocks.AIR;
				case HILL -> along >= 15 && up > 0 && up <= 3 ? Blocks.MYCELIUM : Blocks.AIR;
				case POOL -> along >= 16 && along <= 20 && Math.abs(aside) <= 2 && up == 0 ? Blocks.WATER : Blocks.AIR;
				case LAVA_AND_NO_WAY -> along >= 14 && up <= 0 ? Blocks.LAVA : along < 14 && up > 0 && Math.abs(aside) <= 1 ? Blocks.STONE : Blocks.AIR;
			};
		}
	}

	/** In front of a real hut in an empty flat world, far away from all other tests. */
	@GameTest(maxTicks = 100)
	public void bringsPlayersToTheDoor(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 home = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));

		for (Rotation rotation : Rotation.values()) {
			int x = 60000 + 101 * rotation.ordinal();
			int z = 60005;
			level.getChunk(x >> 4, z >> 4);
			BlockPos middle = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
			StructureStart start = place(level, middle, rotation);
			Direction door = rotation.rotate(Direction.SOUTH);

			for (Obstacle obstacle : Obstacle.values()) {
				String when = " with " + obstacle + " in front of the hut with " + rotation;
				// Or the water of one would turn the lava of the next one into obsidian.
				build(level, middle, door, Obstacle.NOTHING);
				build(level, middle, door, obstacle);
				player.snapTo(home, 12.0F, 34.0F);
				boolean isThere = TeleportCommand.bring(player, level, start);

				if (obstacle == Obstacle.LAVA_AND_NO_WAY) {
					helper.assertTrue(!isThere && player.position().equals(home), "The player was brought to " + player.position() + when);
				} else {
					helper.assertTrue(isThere, "No place for the player" + when);
					assertInFront(helper, level, player, middle, door, obstacle, when);
				}
			}

			build(level, middle, door, Obstacle.NOTHING);
		}

		player.snapTo(home);
		player.discard();
		helper.succeed();
	}

	private static void assertInFront(GameTestHelper helper, ServerLevel level, ServerPlayer player, BlockPos middle, Direction door, Obstacle obstacle, String when) {
		Vec3 way = player.position().subtract(Vec3.atBottomCenterOf(middle.above()));
		double along = way.x * door.getStepX() + way.z * door.getStepZ();
		String where = " at " + player.position() + ", " + way + " from the middle," + when;
		helper.assertTrue(obstacle.isOutside ? along >= 14.0 && way.horizontalDistance() < 30.0 : along >= 9.5 && along <= 13.5, "The player is" + where);
		helper.assertTrue(level.noCollision(player) && !level.containsAnyLiquid(player.getBoundingBox()), "The player is stuck" + where);
		BlockPos ground = BlockPos.containing(player.position()).below();
		helper.assertTrue(level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP), level.getBlockState(ground) + " below the player" + where);
		helper.assertTrue(obstacle == Obstacle.HILL ? way.y == 3.0 : way.y == 0.0, "The wrong height" + where);

		Vec3 entrance = Vec3.atBottomCenterOf(middle.above()).add(door.getStepX() * 9.0, 2.0, door.getStepZ() * 9.0);
		double angle = Math.toDegrees(Math.acos(Math.min(1.0, player.getLookAngle().dot(entrance.subtract(player.getEyePosition()).normalize()))));
		helper.assertTrue(angle < 15.0, "The player looks " + angle + " degrees past the door" + where);
		helper.assertTrue(level.clip(new ClipContext(player.getEyePosition(), entrance, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS,
				"Something hides the door" + where);
	}

	private static void build(ServerLevel level, BlockPos middle, Direction door, Obstacle obstacle) {
		for (int along = 10; along <= 28; along++) {
			for (int aside = -10; aside <= 10; aside++) {
				if (along < 14 && Math.abs(aside) > 1) {
					continue;
				}

				BlockPos floor = middle.relative(door, along).relative(door.getClockWise(), aside);

				for (int up = 6; up >= (along < 14 ? 1 : 0); up--) {
					Block block = obstacle.at(along, aside, up);
					level.setBlock(floor.above(up), (up == 0 && block == Blocks.AIR ? Blocks.MYCELIUM : block).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	private static StructureStart place(ServerLevel level, BlockPos middle, Rotation rotation) {
		StructureStart start = new StructureStart(hut(level).value(), ChunkPos.containing(middle), 0,
				new PiecesContainer(List.of(new MushroomHutPiece(level.getStructureTemplateManager(), middle, rotation))));
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> chunks = new ArrayList<>(ChunkPos.rangeClosed(new ChunkPos(box.minX() - 16 >> 4, box.minZ() - 16 >> 4), new ChunkPos(box.maxX() + 16 >> 4, box.maxZ() + 16 >> 4)).toList());
		chunks.forEach(chunk -> level.getChunk(chunk.x(), chunk.z()));
		chunks.forEach(chunk -> start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
				new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk));
		return start;
	}
}
