package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Deposit;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.PanMetal;
import qualityoflife.coffee.RiverStretch;
import qualityoflife.coffee.Scoop;

/** Finds rivers in the deserts and mesas and near the cherry groves and pale gardens of a new world, and pans for gold and iron in their water. */
public class RiverPanningPlaythroughTest extends Playthrough {
	/** How many rivers to look at for each of them. */
	private static final int RIVERS = 6;
	/** How much of each river. */
	private static final int RADIUS = 32;
	/** Someone swims here. */
	private static final int DEEP = 4;
	/** How many other worlds to look at for cherry groves, and how much of each. */
	private static final int WORLDS = 4;
	private static final int WORLD_RADIUS = 8000;

	/** Where someone stands who looks that way, where they look into the water, and how good the view is. */
	private record Spot(BlockPos ground, Direction ahead, Vec3 water, int view) {
		Vec3 feet() {
			return Vec3.atBottomCenterOf(this.ground.above());
		}

		BlockPos river() {
			return BlockPos.containing(this.water.x, this.water.y - 0.1, this.water.z);
		}

		static @Nullable Spot better(@Nullable Spot one, @Nullable Spot other) {
			return other != null && other.view > (one == null ? 0 : one.view) ? other : one;
		}
	}

	/** What the rivers near some land are like. */
	private static class Land {
		final String name;
		final @Nullable Deposit deposit;
		final Predicate<Holder<Biome>> biome;
		/** What makes a good picture, and how far away it can be. */
		final BiPredicate<ServerLevel, BlockPos> sight;
		final int sightDistance;
		Spot shallow;
		Spot deep;
		Spot dry;
		/** On dry ground too, but the water belongs to this land already. */
		Spot edge;
		/** Where this land is as far away as it can be. */
		Spot far;
		/** Whoever stands here has their eyes just below the surface. */
		Spot low;
		List<BlockPos> rivers = List.of();

		Land(String name, @Nullable Deposit deposit, Predicate<Holder<Biome>> biome, BiPredicate<ServerLevel, BlockPos> sight, int sightDistance) {
			this.name = name;
			this.deposit = deposit;
			this.biome = biome;
			this.sight = sight;
			this.sightDistance = sightDistance;
		}
	}

	private final Land desert = new Land("desert", Deposit.DESERT, biome -> biome.is(Biomes.DESERT), (level, top) -> level.getBiome(top).is(Biomes.DESERT) && !level.getBlockState(top).is(BlockTags.LEAVES), 40);
	private final Land mesa = new Land("mesa", Deposit.MESA, biome -> biome.is(BiomeTags.IS_BADLANDS), (level, top) -> level.getBiome(top).is(BiomeTags.IS_BADLANDS) && !level.getBlockState(top).is(BlockTags.LEAVES), 40);
	private final Land grove = new Land("cherry grove", Deposit.CHERRY_GROVE, biome -> biome.is(Biomes.CHERRY_GROVE), (level, top) -> level.getBlockState(top).is(Blocks.CHERRY_LEAVES), 100);
	private final Land paleGarden = new Land("pale garden", Deposit.PALE_GARDEN, biome -> biome.is(Biomes.PALE_GARDEN), (level, top) -> level.getBlockState(top).is(Blocks.PALE_OAK_LEAVES), 40);
	/** Rivers that have nothing. */
	private final Land elsewhere = new Land("river without anything", null, biome -> true, (level, top) -> !level.getFluidState(top).is(FluidTags.WATER), 20);
	private int frames;
	/** What a river was like before the game was closed. */
	private RiverStretch left;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("river")) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("weather clear");
			command("recipe give @p *");
			context.waitTicks(150);
			step("how near rivers are to cherry groves", this::measureGroves);
			step("rivers near cherry groves", () -> explore(this.grove));
			step("rivers at pale gardens", () -> explore(this.paleGarden));
			step("rivers in mesas", () -> explore(this.mesa));
			step("rivers in deserts", () -> explore(this.desert));
			step("the whole width of rivers in deserts", () -> followRivers(this.desert));
			step("the whole width of rivers in mesas", () -> followRivers(this.mesa));
			step("other rivers", () -> explore(this.elsewhere));
			step("how the pan looks", this::photographPans);
			step("placing the pan in a river", () -> place(this.desert.shallow));
			step("something sparkles on the water", this::sparkle);
			step("gold in a river of a mesa", () -> pan(this.mesa, this.mesa.dry, "river-panning-in-a-mesa", gold(2), List.of(), gold(1)));
			step("gold from the side", () -> filmSomeoneElse(this.mesa, HumanoidArm.RIGHT, "river-panning-seen-by-others", 2));
			step("a left hand from the side", () -> filmSomeoneElse(this.mesa, HumanoidArm.LEFT, "river-panning-with-the-left-hand-seen-by-others", 1));
			step("iron in a river near a cherry grove", () -> pan(this.grove, this.grove.shallow, "river-panning-near-a-cherry-grove",
					iron(2), List.of(new Deposit.Find(Metal.FERRITE_DUST, 1), new Deposit.Find(Metal.IRON_NUGGET, 1))));
			step("iron in a river at a pale garden", () -> pan(this.paleGarden, this.paleGarden.dry, "river-panning-at-a-pale-garden", iron(1), List.of(new Deposit.Find(Metal.FERRITE_DUST, 1))));
			step("gold at the edge of a river in a desert", () -> pan(this.desert, this.desert.edge, "river-panning-in-a-desert", gold(1), List.of()));
			step("gold at the edge of a river in a mesa", () -> pan(this.mesa, this.mesa.edge, "river-panning-at-the-edge-in-a-mesa", gold(2)));
			step("an empty river", () -> runOut(this.mesa.dry));
			step("taking everything out", () -> takeOut(this.mesa, "river-taking-everything-out",
					Map.of(Metal.GOLD_INGOT, 1, Metal.IRON_INGOT, 1, Metal.GOLD_NUGGET, 12, Metal.IRON_NUGGET, 7, Metal.FERRITE_DUST, 3)));
			step("an ingot with the left hand", this::panWithTheLeftHand);
			step("panning with the other hand", this::panWithTheOtherHand);
			step("panning while swimming", () -> swim(this.desert.deep));
			step("with the eyes below the surface", () -> dive(this.mesa.low));
			step("a stack of pans", () -> panWithStack(this.mesa.dry));
			step("rivers without gold", () -> findNothing(this.elsewhere.dry));
			step("a well and pools in a desert", this::panInWells);
			step("a client that sees little", () -> withRenderDistance(2, this::seeLittle));
			step("before a restart", () -> {
				visit(this.mesa.dry, this.mesa.dry.water, new ItemStack(Coffee.PAN));
				take(this.mesa.dry, RiverStretch.SCOOPS, 0);
				this.left = onServer(level -> stretch(level, this.mesa.dry));
			});
			save = singleplayer.getWorldSave();
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			singleplayer.getConnection().waitForChunksRender();
			step("after a restart", () -> comeBack(this.mesa.dry));
		}

		finish();
	}

	/** A step that fails must not hold any keys in the next one. */
	@Override
	protected void step(String name, Step step) {
		super.step(name, step);
		context.getInput().releaseKey(options -> options.keyUse);
		context.getInput().releaseKey(options -> options.keyJump);
		context.getInput().releaseKey(options -> options.keyShift);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		server(level -> PanningLuck.end());
	}

	// The rivers of the world

	/** Places in rivers with this land on at least half of all sides, or a quarter for pale gardens, which are small. Cherry groves are never that near, so there it is those from which someone should see the most of them. */
	private List<BlockPos> findRivers(Land land) {
		return onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
			List<BlockPos> rivers = new ArrayList<>();
			List<BlockPos> groveRivers = new ArrayList<>();

			for (BlockPos place : BlockPos.spiralAround(BlockPos.ZERO, 250, Direction.EAST, Direction.SOUTH)) {
				BlockPos pos = place.multiply(32).atY(level.getSeaLevel());

				if (!biomeAt(biomes, pos).is(BiomeTags.IS_RIVER) || land != this.grove && rivers.stream().anyMatch(river -> river.closerThan(pos, 300.0))) {
					continue;
				}

				if (land == this.grove) {
					if (IntStream.range(0, 24).anyMatch(i -> biomeAt(biomes, around(pos, 32 + i / 8 * 32, i % 8 * 2).above(64)).is(Biomes.CHERRY_GROVE)) && Deposit.at(level, pos) == land.deposit) {
						groveRivers.add(pos);
					}
				} else if (Deposit.at(level, pos) == land.deposit && (land == this.elsewhere || Stream.of(Direction.values()).filter(side -> side.getAxis().isHorizontal())
						.flatMap(side -> Stream.of(pos.relative(side, 28), pos.relative(side, 20).relative(side.getClockWise(), 20))).filter(near -> land.biome.test(biomeAt(biomes, near))).count() >= (land == this.paleGarden ? 2 : 4))) {
					rivers.add(pos);

					if (rivers.size() == RIVERS) {
						break;
					}
				}
			}

			Map<BlockPos, Double> views = groveRivers.parallelStream().collect(Collectors.toMap(pos -> pos, pos -> visibleGroves(level, biomes, pos)));
			System.out.println("PLAYTHROUGH measured: " + views.size() + " places in rivers near cherry groves, and someone sees them from " + views.values().stream().filter(view -> view > 0.0).count());
			groveRivers.stream().sorted(Comparator.comparingDouble(pos -> -views.get(pos))).forEach(pos -> {
				if (rivers.size() < RIVERS && rivers.stream().noneMatch(river -> river.closerThan(pos, 300.0))) {
					rivers.add(pos);
				}
			});
			return rivers;
		});
	}

	/** How much of the cherry trees someone in this river should see, without any land. */
	private static double visibleGroves(ServerLevel level, BiomeResolver biomes, BlockPos river) {
		double visible = 0.0;

		for (int i = 0; i < 16; i++) {
			double horizon = 0.0;

			for (int distance = 8; distance <= 88; distance += 8) {
				BlockPos pos = around(river, distance, i);
				BlockPos top = pos.atY(level.getChunkSource().getGenerator().getBaseHeight(pos.getX(), pos.getZ(), Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState()));
				double ground = (top.getY() - level.getSeaLevel() - 1.0) / distance;

				if (biomeAt(biomes, top).is(Biomes.CHERRY_GROVE) && ground < 0.7) {
					visible += Math.max(ground + 7.0 / distance - horizon, 0.0);
				}

				horizon = Math.max(horizon, ground);
			}
		}

		return visible;
	}

	/** One of 16 directions. */
	private static BlockPos around(BlockPos pos, int distance, int direction) {
		double angle = direction * Math.PI / 8.0;
		return pos.offset((int) Math.round(distance * Math.cos(angle)), 0, (int) Math.round(distance * Math.sin(angle)));
	}

	private static Holder<Biome> biomeAt(BiomeResolver biomes, BlockPos pos) {
		return biomes.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
	}

	private void explore(Land land) {
		List<BlockPos> rivers = findRivers(land);
		System.out.println("PLAYTHROUGH measured: rivers in a " + land.name + " at " + rivers.stream().map(BlockPos::toShortString).collect(Collectors.joining("; ")));
		check(!rivers.isEmpty(), "No river flows through a " + land.name);
		land.rivers = rivers;

		for (BlockPos river : rivers) {
			server(level -> explore(level, land, river));
			context.waitTick();
		}

		System.out.println("PLAYTHROUGH measured: in a " + land.name + " shallow " + land.shallow + ", deep " + land.deep + ", dry " + land.dry + ", edge " + land.edge + ", far " + land.far);
	}

	private void explore(ServerLevel level, Land land, BlockPos river) {
		int chunks = SectionPos.blockToSectionCoord(RADIUS + land.sightDistance);

		for (int x = -chunks; x <= chunks; x++) {
			for (int z = -chunks; z <= chunks; z++) {
				level.getChunk(SectionPos.blockToSectionCoord(river.getX()) + x, SectionPos.blockToSectionCoord(river.getZ()) + z);
			}
		}

		if (land == this.grove) {
			List<BlockPos> groves = BlockPos.betweenClosedStream(river.offset(-96, 64, -96), river.offset(96, 64, 96)).filter(pos -> pos.getX() % 4 == 0 && pos.getZ() % 4 == 0).map(BlockPos::immutable)
					.filter(pos -> biomeAt(level, pos).is(Biomes.CHERRY_GROVE)).toList();
			System.out.println("PLAYTHROUGH measured: around the river at " + river.toShortString() + " there are " + groves.size() + " pieces of cherry grove of 4 by 4 blocks, and without the land "
					+ groves.stream().filter(pos -> !level.getUncachedNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ())).is(Biomes.CHERRY_GROVE)).count() + " of them are something else");
		}

		for (int x = -RADIUS; x <= RADIUS; x++) {
			for (int z = -RADIUS; z <= RADIUS; z++) {
				BlockPos ground = bed(level, river.offset(x, 0, z));
				int depth = depth(level, ground);

				// Under open sky.
				if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, ground.getX(), ground.getZ()) != ground.getY() + depth + 1) {
					continue;
				}

				for (Direction ahead : Direction.Plane.HORIZONTAL) {
					if (depth == 0 && ground.getY() == level.getSeaLevel() - 1) {
						Spot spot = atTheWater(level, land, ground, 0, ahead);

						if (isInRiver(level, spot)) {
							land.dry = Spot.better(land.dry, spot);
						} else {
							land.edge = Spot.better(land.edge, spot);
						}
					} else if (depth == 1) {
						Spot spot = atTheWater(level, land, ground, depth, ahead);

						if (isInRiver(level, spot)) {
							land.shallow = Spot.better(land.shallow, spot);
						}

						if (spot != null && land == this.grove) {
							land.far = Spot.better(land.far, new Spot(spot.ground, spot.ahead, spot.water, distance(level, land, spot.river())));
						}
					} else if (depth == DEEP) {
						Spot spot = atTheWater(level, land, ground, depth, ahead);

						if (isInRiver(level, spot)) {
							land.deep = Spot.better(land.deep, spot);
						}
					} else if (depth == 2) {
						land.low = Spot.better(land.low, atTheWater(level, land, ground, depth, ahead));
					}
				}
			}
		}
	}

	/** MEASURE */
	private void followRivers(Land land) {
		List<String> lines = new ArrayList<>();

		for (BlockPos river : land.rivers.subList(0, Math.min(3, land.rivers.size()))) {
			lines.add(onServer(level -> followRiver(level, land, river)));
			context.waitTick();
		}

		System.out.println("PLAYTHROUGH measured: water in a " + land.name + " " + lines);
	}

	private static String followRiver(ServerLevel level, Land land, BlockPos river) {
		int radius = 64;

		for (int x = -8; x <= 8; x++) {
			for (int z = -8; z <= 8; z++) {
				level.getChunk(SectionPos.blockToSectionCoord(river.getX()) + x, SectionPos.blockToSectionCoord(river.getZ()) + z);
			}
		}

		int sea = level.getSeaLevel() - 1;
		BlockPos middle = river.atY(sea);
		List<BlockPos> water = BlockPos.betweenClosedStream(middle.offset(-radius, 0, -radius), middle.offset(radius, 0, radius)).map(BlockPos::immutable).filter(pos -> isWater(level, pos)).toList();
		List<BlockPos> ofRiver = water.stream().filter(pos -> biomeAt(level, pos).is(BiomeTags.IS_RIVER)).toList();
		java.util.Set<BlockPos> joined = new java.util.HashSet<>(ofRiver);
		Deque<BlockPos> next = new ArrayDeque<>(ofRiver);

		while (!next.isEmpty()) {
			BlockPos here = next.remove();

			if (biomeAt(level, here).is(BiomeTags.IS_OCEAN)) {
				continue;
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos near = here.relative(side);

				if (isWater(level, near) && Math.abs(near.getX() - middle.getX()) <= radius && Math.abs(near.getZ() - middle.getZ()) <= radius && joined.add(near)) {
					next.add(near);
				}
			}
		}

		Map<Integer, int[]> byDistance = new java.util.TreeMap<>();
		int[] alone = new int[2];
		long longest = 0;
		long all = 0;
		int asked = 0;
		List<Integer> searched = new ArrayList<>();
		List<String> missed = new ArrayList<>();

		for (BlockPos pos : water) {
			if (!land.biome.test(level.getBiome(pos))) {
				continue;
			}

			long time = System.nanoTime();
			boolean counts = Deposit.at(level, pos) == land.deposit;
			long took = System.nanoTime() - time;
			longest = Math.max(longest, took);
			all += took;
			asked++;

			if (joined.contains(pos)) {
				double distance = ofRiver.stream().mapToDouble(pos::distSqr).min().orElse(1.0E6);
				int bucket = (int) Math.ceil(Math.sqrt(distance) / 8.0) * 8;
				int[] count = byDistance.computeIfAbsent(bucket, any -> new int[2]);
				count[0]++;
				count[1] += counts ? 1 : 0;
				int steps = search(level, pos);

				if (steps > 0) {
					searched.add(steps);
				}

				if (!counts && bucket <= 48 && missed.size() < 5) {
					missed.add(pos.toShortString() + " " + bucket + " " + steps);
				}
			} else {
				alone[0]++;
				alone[1] += counts ? 1 : 0;
			}
		}

		searched.sort(null);
		return "at " + river.toShortString() + ": " + water.size() + " blocks, " + ofRiver.size() + " in the river biome, of this land by distance "
				+ byDistance.entrySet().stream().map(entry -> entry.getKey() + ": " + entry.getValue()[1] + " of " + entry.getValue()[0]).collect(Collectors.joining(", ")) + ", joined to nothing " + alone[1] + " of " + alone[0]
				+ ", searched " + (searched.isEmpty() ? "" : IntStream.of(50, 90, 99, 100).mapToObj(part -> part + "% " + searched.get((searched.size() - 1) * part / 100)).collect(Collectors.joining(", ")))
				+ ", longest " + longest / 1000 + " us, mean " + all / Math.max(asked, 1) / 1000 + " us, missed " + missed + ";";
	}

	private static int search(ServerLevel level, BlockPos pos) {
		BlockPos river = null;

		for (int distance = 4; distance <= 48 && river == null; distance += 4) {
			for (int i = 0; i < 16 && river == null; i++) {
				BlockPos near = around(pos, distance, i);

				if (biomeAt(level, near).is(BiomeTags.IS_RIVER)) {
					river = near;
				}
			}
		}

		if (river == null) {
			return -1;
		}

		java.util.Queue<BlockPos> next = new java.util.PriorityQueue<>(Comparator.comparingDouble(river::distSqr));
		java.util.Set<BlockPos> seen = new java.util.HashSet<>();
		next.add(pos);

		while (!next.isEmpty()) {
			BlockPos here = next.remove();

			if (biomeAt(level, here).is(BiomeTags.IS_RIVER)) {
				return Math.max(seen.size(), 1);
			}

			if (biomeAt(level, here).is(BiomeTags.IS_OCEAN)) {
				continue;
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos near = here.relative(side);

				if (near.closerThan(pos, 52) && seen.add(near) && isWater(level, near)) {
					next.add(near);
				}
			}
		}

		return -seen.size();
	}

	private static boolean isInRiver(ServerLevel level, @Nullable Spot spot) {
		return spot != null && level.getBiome(spot.river()).is(BiomeTags.IS_RIVER);
	}

	/** The highest block of the ground, also below water. */
	private static BlockPos bed(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, pos).below();
	}

	private static int depth(ServerLevel level, BlockPos bed) {
		int depth = 0;

		while (level.getFluidState(bed.above(depth + 1)).is(FluidTags.WATER)) {
			depth++;
		}

		return depth;
	}

	/** Someone who stands here, or swims if it is deep, with nothing but water in front of them. */
	private @Nullable Spot atTheWater(ServerLevel level, Land land, BlockPos ground, int depth, Direction ahead) {
		for (int distance = 1; distance <= 4; distance++) {
			for (int side = -1; side <= 1; side++) {
				BlockPos top = ground.relative(ahead, distance).relative(ahead.getClockWise(), side).atY(level.getSeaLevel() - 1);

				if (!level.getBlockState(top).is(Blocks.WATER) || !level.getBlockState(top.above()).isAir()) {
					return null;
				}
			}
		}

		// Groves are far away and high up, so there they look further ahead.
		Vec3 water = Vec3.atBottomCenterOf(ground).relative(ahead, land == this.grove ? 3.4 : 2.1);
		Spot spot = new Spot(ground, ahead, new Vec3(water.x, level.getSeaLevel() - 0.111, water.z), view(level, land, ground.above(depth), ahead));
		return Deposit.at(level, spot.river()) == land.deposit ? spot : null;
	}

	/** How much water and how much of the land behind it someone sees who stands on this block, without anything in the way. */
	private static int view(ServerLevel level, Land land, BlockPos from, Direction ahead) {
		double eyes = from.getY() + 2.62;
		double water = 0.0;
		double sight = 0.0;

		for (int angle = -35; angle <= 35; angle += 5) {
			Vec3 way = Vec3.directionFromRotation(0.0F, ahead.toYRot() + angle);
			double horizon = -1.0;

			for (int distance = 2; distance <= land.sightDistance; distance++) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(Vec3.atCenterOf(from).add(way.scale(distance)))).below();
				double steepness = (top.getY() + 1.0 - eyes) / distance;

				if (distance <= 12 && Math.abs(angle) <= 25 && steepness > 0.3) {
					return 0;
				}

				if (steepness > horizon && steepness < 0.8) {
					if (level.getFluidState(top).is(FluidTags.WATER)) {
						water += steepness - horizon;
					} else if (land.sight.test(level, top)) {
						sight += steepness - horizon;
					}

					horizon = steepness;
				}
			}
		}

		return (int) (Math.min(water, 6.0) * sight * 1000.0);
	}

	/** To the land that decides about a river. */
	private static int distance(ServerLevel level, Land land, BlockPos pos) {
		for (int distance = 8; distance <= 128; distance += 8) {
			for (int i = 0; i < 16; i++) {
				BlockPos near = around(pos, distance, i);

				if (land.biome.test(level.getBiome(near)) || land.biome.test(level.getBiome(near.above(64)))) {
					return distance;
				}
			}
		}

		return 0;
	}

	/** Asks the biomes of other worlds, without any land. Groves are high up in the mountains, so it is not clear whether a river comes near them at all. */
	private void measureGroves() {
		int size = WORLD_RADIUS / 8;
		int[] groves = new int[4];
		int[] rivers = new int[4];
		int[] paleRivers = new int[4];
		int[] all = new int[2];
		List<String> worlds = onServer(level -> {
			NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
			return LongStream.rangeClosed(1, WORLDS).parallel().mapToObj(seed -> {
				BiomeResolver biomes = generator.getBiomeSource().createUncachedResolver(RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value()));
				byte[][] map = new byte[size][size];

				for (int x = 0; x < size; x++) {
					for (int z = 0; z < size; z++) {
						Holder<Biome> biome = biomeAt(biomes, new BlockPos(x * 16 - WORLD_RADIUS, level.getSeaLevel() + 64, z * 16 - WORLD_RADIUS));
						map[x][z] = (byte) (biome.is(Biomes.CHERRY_GROVE) ? 1 : biome.is(BiomeTags.IS_RIVER) ? 2 : biome.is(Biomes.PALE_GARDEN) ? 4 : 0);
					}
				}

				int here = 0;
				int nearHere = 0;

				for (int x = 0; x < size; x++) {
					for (int z = 0; z < size; z++) {
						if (map[x][z] == 2) {
							count(rivers, nearest(map, x, z, 1));
							count(paleRivers, nearest(map, x, z, 4));
						} else if (map[x][z] == 1) {
							int river = grove(map, x, z);
							count(groves, river);
							here++;
							nearHere += river <= 64 ? 1 : 0;
						}
					}
				}

				synchronized (all) {
					all[0] += here;
				}

				return "world " + seed + ": " + nearHere + " of " + here;
			}).toList();
		});
		System.out.println("PLAYTHROUGH measured: cherry groves with a river within 64 blocks, in " + 2 * WORLD_RADIUS + " blocks each way: " + worlds);
		System.out.println("PLAYTHROUGH measured: of " + all[0] + " cherry groves " + groves[0] + " have a river within 32 blocks, " + groves[1] + " within 64, " + groves[2] + " within 96, " + groves[3] + " within 128");
		System.out.println("PLAYTHROUGH measured: pieces of river of 16 by 16 blocks with a cherry grove within 32 blocks: " + rivers[0] + ", within 64: " + rivers[1] + ", within 96: " + rivers[2] + ", within 128: " + rivers[3]);
		System.out.println("PLAYTHROUGH measured: and with a pale garden within 32 blocks: " + paleRivers[0] + ", within 64: " + paleRivers[1]);
	}

	/** In steps of 32 blocks. */
	private static synchronized void count(int[] counts, int distance) {
		for (int i = 0; i < counts.length; i++) {
			counts[i] += distance <= 32 * (i + 1) ? 1 : 0;
		}
	}

	private static int nearest(byte[][] map, int x, int z, int what) {
		double nearest = Double.MAX_VALUE;

		for (int nearX = Math.max(x - 8, 0); nearX <= Math.min(x + 8, map.length - 1); nearX++) {
			for (int nearZ = Math.max(z - 8, 0); nearZ <= Math.min(z + 8, map.length - 1); nearZ++) {
				if (map[nearX][nearZ] == what) {
					nearest = Math.min(nearest, Math.hypot(nearX - x, nearZ - z) * 16.0);
				}
			}
		}

		return (int) nearest;
	}

	/** Takes a whole grove off the map. Returns how far the nearest river is away from it. */
	private static int grove(byte[][] map, int x, int z) {
		Deque<int[]> next = new ArrayDeque<>();
		int nearest = Integer.MAX_VALUE;
		map[x][z] = 3;
		next.add(new int[] {x, z});

		while (!next.isEmpty()) {
			int[] place = next.remove();
			nearest = Math.min(nearest, nearest(map, place[0], place[1], 2));

			for (int nearX = Math.max(place[0] - 1, 0); nearX <= Math.min(place[0] + 1, map.length - 1); nearX++) {
				for (int nearZ = Math.max(place[1] - 1, 0); nearZ <= Math.min(place[1] + 1, map.length - 1); nearZ++) {
					if (map[nearX][nearZ] == 1) {
						map[nearX][nearZ] = 3;
						next.add(new int[] {nearX, nearZ});
					}
				}
			}
		}

		return nearest;
	}

	// Getting there

	private void noon() {
		command("time set noon");
		server(level -> level.getEntitiesOfClass(Entity.class, player().getBoundingBox().inflate(60.0), entity -> !(entity instanceof Player)).forEach(Entity::discard));
	}

	private static ItemStack pan(Map<Metal, Integer> metal) {
		ItemStack stack = new ItemStack(Coffee.PAN);

		if (!metal.isEmpty()) {
			stack.set(Coffee.PAN_METAL, new PanMetal(metal));
		}

		return stack;
	}

	/** In survival mode, with this in the hand, and looking there. */
	private void stand(Vec3 pos, Vec3 target, ItemStack stack) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().setDeltaMovement(Vec3.ZERO);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().setAirSupply(player().getMaxAirSupply());
			player().getFoodData().setFoodLevel(20);
			player().getInventory().setItem(0, stack);
		});
		// Before that, the client would still be a spectator, who has another menu on these keys.
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		lookAt(target);
		context.waitTicks(10);
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	/** Like someone who moves the mouse. */
	private void turnTo(Vec3 target, int ticks, String clip) {
		float[] before = context.computeOnClient(client -> new float[] {client.player.getYRot(), client.player.getXRot()});
		float[] after = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
		});

		for (int i = 1; i <= ticks; i++) {
			float share = Mth.smoothstep((float) i / ticks);
			context.getInput().lookAt(Mth.rotLerp(share, before[0], after[0]), Mth.lerp(share, before[1], after[1]));
			roll(clip, 1);
		}
	}

	/** What is in the pan in the hand. */
	private Map<Metal, Integer> found() {
		return onServer(level -> PanningTest.metal(player().getMainHandItem()));
	}

	private static List<Deposit.Find> gold(int nuggets) {
		return List.of(new Deposit.Find(Metal.GOLD_NUGGET, nuggets));
	}

	private static List<Deposit.Find> iron(int nuggets) {
		return List.of(new Deposit.Find(Metal.IRON_NUGGET, nuggets));
	}

	@SafeVarargs
	private void find(List<Deposit.Find>... scoops) {
		server(level -> PanningLuck.findInTurn(scoops));
	}

	private static @Nullable RiverStretch stretch(ServerLevel level, Spot spot) {
		return level.getChunkAt(spot.river()).getAttached(RiverStretch.ATTACHMENT);
	}

	/** How many scoops are missing. */
	private int taken(Spot spot) {
		return onServer(level -> taken(level, spot));
	}

	private static int taken(ServerLevel level, Spot spot) {
		RiverStretch stretch = stretch(level, spot);
		return stretch == null ? 0 : stretch.taken();
	}

	/** In the part of the river where someone stands, and in all others that they can see. */
	private void take(Spot spot, int here, int around) {
		server(level -> ChunkPos.rangeClosed(ChunkPos.containing(spot.river()), 3).forEach(pos -> {
			int taken = pos.equals(ChunkPos.containing(spot.river())) ? here : around;
			level.getChunk(pos.x(), pos.z()).setAttached(RiverStretch.ATTACHMENT, taken == 0 ? null : new RiverStretch(taken, taken == RiverStretch.SCOOPS, level.getDefaultClockTime(), level.getGameTime()));
		}));
	}

	// Gold and iron

	/** How far down the hand is. It goes down and up again when there is something new in it. */
	private float handHeight() {
		return context.computeOnClient(client -> {
			FirstPersonHandsAndItemsRenderState state = new FirstPersonHandsAndItemsRenderState();
			client.player.firstPersonHandsAndItems().extractRenderState(client.player, 1.0F, state);
			return Math.min(state.mainHandHeight, state.oldMainHandHeight);
		});
	}

	private boolean isPanning() {
		return context.computeOnClient(client -> client.player.isUsingItem() && Scoop.of(client.player) != null);
	}

	/** In front of the water, and with everything in it again. */
	private void visit(Spot spot, Vec3 target, ItemStack stack) {
		check(spot != null, "There is no good place for this");
		goTo(Level.OVERWORLD, spot.feet().x, spot.feet().y + 4.0, spot.feet().z);
		noon();
		take(spot, 0, 0);
		stand(spot.feet(), target, stack);
		ActionBar.text = "";
	}

	/** Goes on until there is one scoop less in the river. */
	private void scoop(Spot spot, String clip, float height) {
		RiverStretch before = onServer(level -> stretch(level, spot));

		for (int ticks = 0; Objects.equals(onServer(level -> stretch(level, spot)), before); ticks++) {
			check(ticks < Scoop.TICKS + 10, "They don't pan");
			roll(clip, 1);
			check(ticks < 3 || isPanning(), "The client stopped after " + ticks + " ticks");
			check(handHeight() == height, "The hand went from " + height + " to " + handHeight() + " after " + ticks + " ticks");
		}
	}

	/** Takes one scoop after the other, with this in them, and never lets go. What was found has to lie in the pan in the end, and the river must not change. */
	@SafeVarargs
	private void pan(Land land, Spot spot, String clip, List<Deposit.Find>... finds) {
		check(spot != null, "There is no good place for this in a " + land.name);
		// Groves are far away and high up.
		Vec3 view = spot.feet().add(0.0, land == this.grove ? 6.0 : 2.2, 0.0).relative(spot.ahead, 20.0);
		visit(spot, view, new ItemStack(Coffee.PAN));

		if (land == this.grove) {
			setRenderDistance(7);
			context.waitTicks(300);
			noon();
		}

		find(finds);
		float height = handHeight();
		Map<Metal, Integer> expected = new EnumMap<>(Metal.class);
		this.frames = 0;
		roll(clip, 14);
		turnTo(spot.water, 10, clip);
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < finds.length; i++) {
			scoop(spot, clip, height);
			finds[i].forEach(find -> expected.merge(find.metal(), find.count(), Integer::sum));
			roll(clip, 3);
			check(found().equals(expected), "In the pan there is " + found() + " and not " + expected);
			check(context.computeOnClient(client -> PanningTest.metal(client.player.getMainHandItem())).equals(expected), "The client shows something else");
			check(handHeight() == height, "The hand went down when something was found");

			if (i == 0) {
				photographWithHud(clip + "-found");
			}
		}

		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 6);
		turnTo(view, 10, clip);
		roll(clip, 16);
		check(onServer(level -> level.getBlockState(spot.river()).is(Blocks.WATER) && level.getEntitiesOfClass(ItemEntity.class, player().getBoundingBox().inflate(8.0)).isEmpty()), "The water is gone, or something is on the ground");
		photographWithHud(clip + "-afterwards");
		setRenderDistance(5);
	}

	/** Two scoops are left. Later on there is something again. */
	private void runOut(Spot spot) {
		String clip = "river-running-empty";
		visit(spot, spot.water, new ItemStack(Coffee.PAN));
		command("time set 2000");
		take(spot, RiverStretch.SCOOPS - 2, RiverStretch.SCOOPS);
		find(gold(1), List.of());
		Vec3 view = spot.feet().add(0.0, 0.9, 0.0).relative(spot.ahead, 8.0);
		lookAt(view);
		context.waitTicks(20);
		float height = handHeight();
		this.frames = 0;
		roll(clip, 16);
		turnTo(spot.water, 8, clip);
		context.getInput().holdKey(options -> options.keyUse);
		scoop(spot, clip, height);
		scoop(spot, clip, height);
		roll(clip, 12);
		check(ActionBar.text.equals("This part of the river is empty. Try further along or come back later"), "It says " + ActionBar.text);

		for (int i = 0; i < 24; i++) {
			roll(clip, 1);
			check(!isPanning() && handHeight() == height, "The pan still moves");
		}

		photographWithHud(clip + "-message");
		context.getInput().releaseKey(options -> options.keyUse);
		turnTo(view, 8, clip);
		roll(clip, 20);
		command("time add 6000");
		find(gold(2));
		clip = "river-full-again";
		this.frames = 0;
		roll(clip, 40);
		turnTo(spot.water, 8, clip);
		context.getInput().holdKey(options -> options.keyUse);
		scoop(spot, clip, height);
		roll(clip, 6);
		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 10);
		check(found().equals(Map.of(Metal.GOLD_NUGGET, 3)), "In the pan there is " + found());
		take(spot, 0, 0);
	}

	private void panWithTheLeftHand() {
		Spot spot = this.desert.dry;
		visit(spot, spot.water, new ItemStack(Coffee.PAN));
		setMainHand(HumanoidArm.LEFT);
		find(List.of(new Deposit.Find(Metal.GOLD_INGOT, 1)));
		float height = handHeight();
		String clip = "river-panning-with-the-left-hand";
		this.frames = 0;
		roll(clip, 6);

		try {
			context.getInput().holdKey(options -> options.keyUse);
			scoop(spot, clip, height);
			roll(clip, 6);
			context.getInput().releaseKey(options -> options.keyUse);
			roll(clip, 8);
			check(found().equals(Map.of(Metal.GOLD_INGOT, 1)), "In the pan there is " + found());
		} finally {
			setMainHand(HumanoidArm.RIGHT);
		}
	}

	private void setMainHand(HumanoidArm arm) {
		context.runOnClient(client -> {
			client.options.mainHand().set(arm);
			client.options.broadcastOptions();
		});
		context.waitTicks(10);
	}

	/** With something in the main hand that does nothing at a river. */
	private void panWithTheOtherHand() {
		Spot spot = this.mesa.shallow;
		visit(spot, spot.water, new ItemStack(Items.STICK));
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Coffee.PAN)));
		context.waitTicks(10);
		find(gold(1));
		String clip = "river-panning-with-the-other-hand";
		this.frames = 0;
		roll(clip, 4);
		context.getInput().holdKey(options -> options.keyUse);
		scoop(spot, clip, handHeight());
		roll(clip, 6);
		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 8);
		check(onServer(level -> PanningTest.metal(player().getOffhandItem())).equals(Map.of(Metal.GOLD_NUGGET, 1)), "There is nothing in the pan");
	}

	/** The others go into the inventory, and the hand stays up when that happens. */
	private void panWithStack(Spot spot) {
		visit(spot, spot.water, new ItemStack(Coffee.PAN, 5));
		find(gold(2));
		this.frames = 0;
		context.getInput().holdKey(options -> options.keyUse);
		scoop(spot, "river-panning-with-five-pans", handHeight());
		roll("river-panning-with-five-pans", 10);
		context.getInput().releaseKey(options -> options.keyUse);
		check(found().equals(Map.of(Metal.GOLD_NUGGET, 2)) && onServer(level -> player().getMainHandItem().getCount() == 1 && player().getInventory().countItem(Coffee.PAN.asItem()) == 5), "In the pan there is " + found() + ", and in the hand " + onServer(level -> player().getMainHandItem().getCount()));
	}

	/** At the surface, where nobody stands still. */
	private void swim(Spot spot) {
		check(spot != null, "No river is deep enough");
		visit(spot, spot.water, new ItemStack(Coffee.PAN));
		server(level -> player().teleportTo(spot.feet().x, spot.water.y - 0.8, spot.feet().z));
		find(gold(1));
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(30);
		this.frames = 0;
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 75; i++) {
			lookAt(spot.water);
			roll("river-panning-while-swimming", 1);
		}

		context.getInput().releaseKey(options -> options.keyUse);
		context.getInput().releaseKey(options -> options.keyJump);
		check(taken(spot) == 1 && found().equals(Map.of(Metal.GOLD_NUGGET, 1)), "They took " + taken(spot) + " scoops, and in the pan there is " + found());
	}

	/** Standing in water that is a little too deep. */
	private void dive(Spot spot) {
		check(spot != null, "No river is two blocks deep");
		visit(spot, spot.water, new ItemStack(Coffee.PAN));
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 20; i++) {
			context.waitTick();
			check(!isPanning(), "They pan below the surface");
		}

		check(ActionBar.text.equals("Your head has to be above the water to pan"), "It says " + ActionBar.text);
		photographWithHud("river-head-below-the-surface");
		context.getInput().releaseKey(options -> options.keyUse);
		check(onServer(level -> player().getMainHandItem().is(Coffee.PAN.asItem()) && taken(level, spot) == 0), "The pan is in the water");
	}

	/** What others see of someone who stands at the edge of the shore. */
	private void filmSomeoneElse(Land land, HumanoidArm arm, String clip, int scoops) {
		Spot spot = land.dry;
		check(spot != null, "There is no good shore in a " + land.name);
		Vec3 feet = spot.feet().relative(spot.ahead, 0.35);
		Vec3 camera = feet.relative(spot.ahead, 1.9).relative(spot.ahead.getClockWise(), 1.9).add(0.0, 1.4, 0.0);
		goTo(Level.OVERWORLD, camera.x, camera.y, camera.z);
		take(spot, 0, 0);
		server(level -> player().teleportTo(camera.x, camera.y - 1.62, camera.z));
		context.waitTicks(5);
		lookAt(feet.relative(spot.ahead, 0.55).add(0.0, 0.6, 0.0));
		ServerPlayer other = onServer(level -> {
			ServerPlayer player = CoffeeTest.join(level);
			player.setMainArm(arm);
			Vec3 way = spot.water.subtract(feet.add(0.0, player.getEyeHeight(), 0.0));
			player.snapTo(feet, spot.ahead.toYRot(), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
			player.setYHeadRot(player.getYRot());
			player.setItemInHand(InteractionHand.MAIN_HAND, pan(Map.of(Metal.GOLD_NUGGET, 2)));
			// Or the client would still see them stand like when they joined.
			level.getChunkSource().removeEntity(player);
			level.getChunkSource().addEntity(player);
			return player;
		});
		world.getConnection().waitForChunksRender();
		noon();
		find(gold(2), List.of());
		int fov = context.computeOnClient(client -> client.options.fov().get());
		context.runOnClient(client -> client.options.fov().set(50));
		context.getInput().pressKey(InputConstants.KEY_F1);

		try {
			context.waitTicks(10);
			server(level -> other.gameMode.useItem(other, level, other.getMainHandItem(), InteractionHand.MAIN_HAND));
			AtomicInteger ticks = new AtomicInteger();
			film(clip, scoops * Scoop.TICKS + 20, 1, level -> {
				if (ticks.incrementAndGet() == scoops * Scoop.TICKS) {
					other.releaseUsingItem();
				}

				other.doTick();
				return false;
			});
			check(taken(spot) == scoops && onServer(level -> PanningTest.metal(other.getMainHandItem())).equals(Map.of(Metal.GOLD_NUGGET, 4)), "They took " + taken(spot) + " scoops and found something else");
		} finally {
			context.getInput().pressKey(InputConstants.KEY_F1);
			context.runOnClient(client -> client.options.fov().set(fov));
			server(level -> CoffeeTest.leave(other));
		}
	}

	/** Gold on the water of a mesa. */
	private void sparkle() {
		Spot spot = this.mesa.dry;
		visit(spot, spot.feet().add(0.0, 0.7, 0.0).relative(spot.ahead, 8.0), new ItemStack(Coffee.PAN));
		context.waitTicks(20);
		this.frames = 0;
		roll("river-glints", 60);

		for (int i = 1; i <= 4; i++) {
			photographWithHud("river-glints-" + i);
			context.waitTicks(7);
		}
	}

	/** Holding the button only says that there is nothing. */
	private void findNothing(Spot spot) {
		visit(spot, spot.water, new ItemStack(Coffee.PAN));
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 60; i++) {
			context.waitTick();
			check(!isPanning(), "They pan where there is nothing");
		}

		check(ActionBar.text.equals("There is no gold or iron in this river"), "It says " + ActionBar.text);
		photographWithHud("river-without-gold");
		context.getInput().releaseKey(options -> options.keyUse);
		check(onServer(level -> level.getBlockState(spot.river()).is(Blocks.WATER) && player().getMainHandItem().is(Coffee.PAN.asItem()) && taken(spot) == 0), "The pan is in the water");
	}

	/** Water in a desert that is no river: of a well, in the ground far away from any river, and poured above the edge of one. */
	private void panInWells() {
		Spot edge = this.desert.edge;
		check(edge != null, "No river in a desert has an edge");
		goTo(Level.OVERWORLD, edge.feet().x, edge.feet().y + 4.0, edge.feet().z);
		noon();
		int surface = edge.river().getY();
		List<BlockPos> sand = onServer(level -> StreamSupport.stream(BlockPos.spiralAround(edge.ground, 64, Direction.EAST, Direction.SOUTH).spliterator(), false).map(pos -> bed(level, pos.immutable()))
				.filter(pos -> pos.getY() >= surface && pos.getY() <= surface + 1 && level.getBlockState(pos).is(Blocks.SAND) && level.getBiome(pos).is(Biomes.DESERT) && Deposit.at(level, pos.atY(surface)) == null).toList());
		check(!sand.isEmpty(), "There is no desert away from the river");
		BlockPos pool = sand.getFirst().atY(surface);
		placeInPool("a pool", pool, null);
		// Where the biomes meet, the one above the water can be another one.
		BlockPos poured = onServer(level -> BlockPos.betweenClosedStream(edge.river().offset(-3, 1, -3), edge.river().offset(3, 1, 3)).filter(pos -> level.getBiome(pos).is(Biomes.DESERT) && Deposit.at(level, pos.below()) != null)
				.map(BlockPos::immutable).findFirst().orElseThrow());
		placeInPool("poured water", poured, null);
		BlockPos ground = sand.stream().filter(pos -> !pos.closerThan(pool, 12.0)).findFirst().orElseThrow();
		command("place feature minecraft:desert_well %d %d %d".formatted(ground.getX(), ground.getY() + 1, ground.getZ()));
		// The water of a well is a cross of five blocks.
		BlockPos well = onServer(level -> BlockPos.betweenClosedStream(ground.offset(-4, -4, -4), ground.offset(4, 4, 4)).map(BlockPos::immutable)
				.filter(pos -> isWater(level, pos) && Direction.Plane.HORIZONTAL.stream().allMatch(side -> isWater(level, pos.relative(side)) && !isWater(level, pos.relative(side).relative(side.getClockWise())))).findFirst().orElse(null));
		check(well != null, "There is no water in the well at " + ground.toShortString() + ", from below " + onServer(level -> IntStream.rangeClosed(-4, 5).mapToObj(up -> level.getBlockState(ground.above(up))).toList()));
		placeIn("a well", well, "river-pan-in-a-desert-well");
	}

	private static boolean isWater(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER);
	}

	/** Digs a hole of one block with water in it and room around it. */
	private void placeInPool(String what, BlockPos pos, @Nullable String picture) {
		server(level -> {
			BlockPos.betweenClosed(pos.offset(-3, 0, -3), pos.offset(3, 4, 3)).forEach(near -> level.setBlock(near, (near.getY() == pos.getY() ? Blocks.SANDSTONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS));
			level.setBlockAndUpdate(pos.below(), Blocks.SANDSTONE.defaultBlockState());
			level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
		});
		placeIn(what, pos, picture);
	}

	/** The pan goes down there like any other block, and there is no message. */
	private void placeIn(String what, BlockPos pos, @Nullable String picture) {
		check(onServer(level -> level.getBiome(pos).is(Biomes.DESERT) && level.getFluidState(pos).isSource()), what + " is not in the desert, or has no water");
		stand(Vec3.atBottomCenterOf(pos.above()).add(0.0, 0.5, 2.0), Vec3.atCenterOf(pos).add(0.0, 0.2, 0.1), new ItemStack(Coffee.PAN));
		ActionBar.text = "";
		context.getInput().pressKey(options -> options.keyUse);

		for (int i = 0; i < 5; i++) {
			context.waitTick();
			check(!isPanning(), "They pan in " + what);
		}

		if (picture != null) {
			photographWithHud(picture);
		}

		check(ActionBar.text.isEmpty(), "For " + what + " it says " + ActionBar.text);
		check(onServer(level -> level.getBlockState(pos).is(Coffee.PAN) && player().getMainHandItem().isEmpty()), "The pan is not in " + what);
	}

	/** Sneaking places it. */
	private void place(Spot spot) {
		check(spot != null, "There is no good place for this");
		BlockPos bed = onServer(level -> bed(level, spot.river()));
		visit(spot, spot.water, pan(Map.of(Metal.GOLD_NUGGET, 3)));
		sneakAndPlace(Vec3.atBottomCenterOf(bed.above()), null);
		context.waitTicks(5);
		photographWithHud("river-pan-placed");
		// It can be on ground that is nearer.
		BlockPos placed = onServer(level -> BlockPos.betweenClosedStream(bed.offset(-4, -2, -4), bed.offset(4, 4, 4)).filter(pos -> level.getBlockState(pos).is(Coffee.PAN)).map(BlockPos::immutable).findFirst().orElse(null));
		check(placed != null, "Sneaking does not place it");
		check(onServer(level -> level.getFluidState(placed).is(FluidTags.WATER) && ((PanBlockEntity) level.getBlockEntity(placed)).getMetal().pieces().equals(Map.of(Metal.GOLD_NUGGET, 3))), "It is not in the water, or empty");
		server(level -> level.setBlockAndUpdate(placed, Blocks.WATER.defaultBlockState()));
	}

	private void sneakAndPlace(Vec3 target, @Nullable String clip) {
		context.getInput().holdKey(options -> options.keyShift);

		for (int i = 0; i < 8; i++) {
			lookAt(target);

			if (i == 5) {
				context.getInput().pressKey(options -> options.keyUse);
			}

			if (clip == null) {
				context.waitTick();
			} else {
				roll(clip, 1);
			}
		}

		context.getInput().releaseKey(options -> options.keyShift);
	}

	/** Flat dry ground near a river, where the camera sees it well. */
	private BlockPos flatGround(Land land) {
		check(land.dry != null || land.shallow != null, "There is no good shore near a " + land.name);
		BlockPos middle = (land.dry != null ? land.dry : land.shallow).ground;
		goTo(Level.OVERWORLD, middle.getX() + 0.5, middle.getY() + 6.0, middle.getZ() + 0.5);
		BlockPos found = onServer(level -> StreamSupport.stream(BlockPos.spiralAround(middle, 40, Direction.EAST, Direction.SOUTH).spliterator(), false).map(pos -> bed(level, pos.immutable()))
				.filter(pos -> level.canSeeSky(pos.above(3)) && BlockPos.betweenClosedStream(pos.offset(-1, 0, -2), pos.offset(1, 0, 2))
						.allMatch(near -> bed(level, near).getY() == pos.getY() && depth(level, near.immutable()) == 0)).findFirst().orElse(null));
		check(found != null, "There is no flat ground near a " + land.name);
		server(level -> BlockPos.betweenClosed(found.offset(-3, 1, -3), found.offset(3, 3, 3)).forEach(pos -> {
			if (!level.getBlockState(pos).isAir() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}));
		noon();
		return found;
	}

	/** Puts a pan down on the ground and takes out what is in it. */
	private void takeOut(Land land, String clip, Map<Metal, Integer> metal) {
		BlockPos ground = flatGround(land);
		Vec3 top = Vec3.atBottomCenterOf(ground.above());
		int fov = context.computeOnClient(client -> client.options.fov().get());
		context.runOnClient(client -> client.options.fov().set(45));
		stand(top.add(0.0, 0.0, -1.25), top.add(0.0, 0.9, 3.0), pan(metal));
		this.frames = 0;
		roll(clip, 14);
		turnTo(top, 8, clip);
		sneakAndPlace(top, clip);
		roll(clip, 6);
		turnTo(top.add(0.0, 0.12, 0.0), 2, clip);
		roll(clip, 20);
		check(onServer(level -> player().getMainHandItem().isEmpty() && level.getBlockEntity(ground.above()) instanceof PanBlockEntity pan && pan.getMetal().pieces().equals(metal)), "It is not in the placed pan");
		photographWithHud(clip + "-in-the-pan");
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 30);
		context.runOnClient(client -> client.options.fov().set(fov));
		check(onServer(level -> metal.entrySet().stream().allMatch(entry -> player().getInventory().countItem(entry.getKey().item) == entry.getValue())
				&& level.getBlockEntity(ground.above()) instanceof PanBlockEntity pan && pan.getMetal() == null), "It did not come out");
		server(level -> level.setBlockAndUpdate(ground.above(), Blocks.AIR.defaultBlockState()));
	}

	// How it looks

	private static final List<Map<Metal, Integer>> PANS = List.of(
			Map.of(), Map.of(Metal.GOLD_NUGGET, 1), Map.of(Metal.GOLD_NUGGET, 5), Map.of(Metal.GOLD_NUGGET, 40), Map.of(Metal.GOLD_INGOT, 1, Metal.GOLD_NUGGET, 12),
			Map.of(Metal.IRON_NUGGET, 1), Map.of(Metal.IRON_NUGGET, 5), Map.of(Metal.IRON_INGOT, 1, Metal.IRON_NUGGET, 4, Metal.FERRITE_DUST, 3), Map.of(Metal.FERRITE_DUST, 9),
			Map.of(Metal.GOLD_INGOT, 2, Metal.IRON_INGOT, 1, Metal.GOLD_NUGGET, 3, Metal.IRON_NUGGET, 2, Metal.FERRITE_DUST, 1));

	private void photographPans() {
		BlockPos ground = flatGround(this.desert);
		Vec3 top = Vec3.atBottomCenterOf(ground.above());
		stand(top.add(0.0, 0.0, -1.2), top.add(0.0, 1.3, 4.0), pan(PANS.get(2)));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < PANS.size(); i++) {
				container.setItem(i < 5 ? i + 2 : i + 6, pan(PANS.get(i)));
			}

			container.setItem(18 + 2, new ItemStack(Metal.FERRITE_DUST.item, 2));
			container.setItem(18 + 3, new ItemStack(Items.IRON_NUGGET, 4));
			container.setItem(18 + 4, new ItemStack(Items.IRON_INGOT));
			container.setItem(18 + 5, new ItemStack(Items.GOLD_NUGGET, 5));
			container.setItem(18 + 6, new ItemStack(Items.GOLD_INGOT));
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Pans")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("river-pans-in-a-chest");
		double[] last = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + 8 + 6 * 18 + 8) * scale, ((client.getWindow().getGuiScaledHeight() - 168) / 2 + 18 + 18 + 8) * scale};
		});
		context.getInput().setCursorPos(last[0], last[1]);
		context.waitTicks(3);
		photographWithHud("river-pan-tooltip");
		context.setScreen(() -> null);
		server(level -> player().closeContainer());
		context.waitTicks(5);
		photographWithHud("river-pan-in-the-hand");
		server(level -> player().getInventory().setItem(0, pan(PANS.getLast())));
		context.waitTicks(10);
		photographWithHud("river-full-pan-in-the-hand");
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(5);
		photographWithHud("river-pan-in-the-hand-from-the-front");
		context.getInput().pressKey(options -> options.keyTogglePerspective);

		// Lying on the ground, in item frames and placed, in this order from left to right.
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);

			for (int i = 0; i < 5; i++) {
				BlockPos block = ground.offset(2 - i, 1, 2);
				Map<Metal, Integer> metal = PANS.get(List.of(2, 4, 6, 7, 9).get(i));
				level.setBlockAndUpdate(block, Blocks.SMOOTH_SANDSTONE.defaultBlockState());
				level.setBlockAndUpdate(block.above(), Coffee.PAN.defaultBlockState());
				level.getBlockEntity(block.above()).applyComponentsFromItemStack(pan(metal));
				level.sendBlockUpdated(block.above(), level.getBlockState(block.above()), level.getBlockState(block.above()), Block.UPDATE_CLIENTS);
				ItemFrame frame = new ItemFrame(level, block.north(), Direction.NORTH);
				frame.setItem(pan(metal));
				level.addFreshEntity(frame);
				ItemEntity drop = new ItemEntity(level, block.getX() + 0.5, block.getY() + 0.1, block.getZ() - 1.3, pan(metal), 0.0, 0.0, 0.0);
				drop.setNeverPickUp();
				level.addFreshEntity(drop);
			}

			player().teleportTo(top.x, top.y + 0.9, top.z - 1.6);
		});
		context.waitTicks(5);
		lookAt(top.add(0.0, 0.7, 2.0));
		photograph("river-pans-everywhere");
		server(level -> player().teleportTo(top.x, top.y + 1.0, top.z + 0.6));
		context.waitTicks(3);
		lookAt(top.add(0.0, 1.0, 2.0));
		photograph("river-pans-from-above");
		noon();
		server(level -> BlockPos.betweenClosed(ground.offset(-2, 1, 2), ground.offset(2, 2, 2)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())));
		noon();
	}

	// Small view distance

	/** Somebody who sees only two chunks can't know that there is a grove further away, and doesn't have to. */
	private void seeLittle() {
		for (Spot spot : List.of(this.grove.shallow, this.grove.far)) {
			visit(spot, spot.water, new ItemStack(Coffee.PAN));
			System.out.println("PLAYTHROUGH measured: with a view distance of 2 the server finds " + onServer(level -> Deposit.at(level, spot.river())) + " and the client " + context.computeOnClient(client -> Deposit.at(client.level, spot.river()))
					+ " at " + spot.river().toShortString() + ", where the grove is " + onServer(level -> distance(level, this.grove, spot.river())) + " blocks away");
			find(iron(2));
			float height = handHeight();
			context.getInput().holdKey(options -> options.keyUse);

			for (int i = 0; i < Scoop.TICKS; i++) {
				context.waitTick();
				check(i < 3 || isPanning() && handHeight() == height, "The client does something else after " + i + " ticks");
			}

			context.getInput().releaseKey(options -> options.keyUse);
			context.waitTicks(3);
			check(found().equals(Map.of(Metal.IRON_NUGGET, 2)) && !isPanning(), "In the pan there is " + found());
		}
	}

	private void withRenderDistance(int chunks, Runnable test) {
		int before = context.computeOnClient(client -> client.options.renderDistance().get());
		setRenderDistance(chunks);

		try {
			test.run();
		} finally {
			context.getInput().releaseKey(options -> options.keyUse);
			setRenderDistance(before);
		}
	}

	private void setRenderDistance(int chunks) {
		context.runOnClient(client -> {
			client.options.renderDistance().set(chunks);
			// Or the server would never send more land than before.
			client.options.broadcastOptions();
		});
		context.waitTicks(20);
	}

	// After a restart

	/** What was taken out of a river is still missing, and the clock goes on. */
	private void comeBack(Spot spot) {
		RiverStretch before = this.left;
		RiverStretch after = onServer(level -> stretch(level, spot));
		lookAt(spot.water);
		check(before.equals(after), "Before it was " + before + " and now it is " + after);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(20);
		check(ActionBar.text.equals("This part of the river is empty. Try further along or come back later") && !isPanning(), "It says " + ActionBar.text);
		context.getInput().releaseKey(options -> options.keyUse);
		command("time add 6000");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(Scoop.TICKS + 5);
		context.getInput().releaseKey(options -> options.keyUse);
		check(taken(spot) == RiverStretch.SCOOPS - RiverStretch.ENOUGH + 1, "After five minutes and a scoop there are " + taken(spot) + " missing");
	}
}
