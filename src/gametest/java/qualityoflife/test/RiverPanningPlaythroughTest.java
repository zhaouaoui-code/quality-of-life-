package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanItem;

/** Finds rivers in the deserts and mesas of a new world, counts what their beds are made of, and pans for gold in them. */
public class RiverPanningPlaythroughTest extends Playthrough {
	/** How many rivers to look at for each of the two. */
	private static final int RIVERS = 6;
	/** How much of each river. */
	private static final int RADIUS = 32;
	private static final int DEEP = 3;

	/** Where someone stands who looks that way, the blocks to sift from there, and how good the view is. */
	private record Spot(BlockPos ground, Direction ahead, List<BlockPos> blocks, int view) {
		Vec3 feet() {
			return Vec3.atBottomCenterOf(this.ground.above());
		}

		static Spot better(@Nullable Spot one, @Nullable Spot other) {
			return one == null || other != null && other.view > one.view ? other : one;
		}
	}

	/** What the rivers of a desert or a mesa are like. */
	private static class Land {
		final String name;
		final int odds;
		final Predicate<Holder<Biome>> biome;
		final Map<String, Integer> bed = new TreeMap<>();
		final Map<String, Integer> shore = new TreeMap<>();
		int depth;
		int underPlants;
		Spot shallow;
		Spot deep;
		Spot dry;

		Land(String name, int odds, Predicate<Holder<Biome>> biome) {
			this.name = name;
			this.odds = odds;
			this.biome = biome;
		}
	}

	private final Land desert = new Land("desert", 8, biome -> biome.is(Biomes.DESERT));
	private final Land mesa = new Land("mesa", 4, biome -> biome.is(BiomeTags.IS_BADLANDS));
	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("river")) {
			return;
		}

		this.context = context;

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
			step("rivers in mesas", () -> explore(this.mesa));
			step("rivers in deserts", () -> explore(this.desert));
			step("placing the pan in a river", () -> place(this.desert.shallow));
			step("gold in a river of a mesa", () -> pan(this.mesa, this.mesa.shallow, "river-panning-in-a-mesa"));
			step("gold in a river of a desert", () -> pan(this.desert, this.desert.shallow, "river-panning-in-a-desert"));
			step("gold at the bottom of a river", () -> pan(this.mesa, this.mesa.deep, "river-panning-under-water"));
			step("panning while swimming", () -> swim(this.desert.deep));
			step("gold from the shore", () -> filmSomeoneElse(this.mesa));
		}

		finish();
	}

	// The rivers of the world

	/** Places in rivers with this land on at least half of all sides. */
	private List<BlockPos> findRivers(Land land) {
		return onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
			List<BlockPos> rivers = new ArrayList<>();

			for (BlockPos place : BlockPos.spiralAround(BlockPos.ZERO, 250, Direction.EAST, Direction.SOUTH)) {
				BlockPos pos = place.multiply(32).atY(level.getSeaLevel());

				if (biomeAt(biomes, pos).is(BiomeTags.IS_RIVER) && rivers.stream().noneMatch(river -> river.closerThan(pos, 300.0))
						&& Stream.of(Direction.values()).filter(side -> side.getAxis().isHorizontal()).flatMap(side -> Stream.of(pos.relative(side, 28), pos.relative(side, 20).relative(side.getClockWise(), 20)))
						.filter(near -> land.biome.test(biomeAt(biomes, near))).count() >= 4) {
					rivers.add(pos);

					if (rivers.size() == RIVERS) {
						break;
					}
				}
			}

			return rivers;
		});
	}

	private static Holder<Biome> biomeAt(BiomeResolver biomes, BlockPos pos) {
		return biomes.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
	}

	private void explore(Land land) {
		List<BlockPos> rivers = findRivers(land);
		System.out.println("PLAYTHROUGH measured: rivers in a " + land.name + " at " + rivers.stream().map(BlockPos::toShortString).collect(Collectors.joining("; ")));
		check(!rivers.isEmpty(), "No river flows through a " + land.name);

		for (BlockPos river : rivers) {
			server(level -> explore(level, land, river));
			context.waitTick();
		}

		int blocks = land.bed.values().stream().mapToInt(Integer::intValue).sum();
		int canBePanned = Stream.of("sand", "red_sand", "gravel").mapToInt(block -> land.bed.getOrDefault(block, 0)).sum();
		System.out.println("PLAYTHROUGH measured: the beds of " + rivers.size() + " rivers in a " + land.name + ", " + blocks + " blocks, on average " + land.depth / Math.max(blocks, 1)
				+ " deep: " + shares(land.bed));
		System.out.println("PLAYTHROUGH measured: of the beds in a " + land.name + " " + canBePanned * 100 / Math.max(blocks, 1) + " percent can be panned, " + land.underPlants + " of these blocks are below plants");
		System.out.println("PLAYTHROUGH measured: the dry ground of rivers in a " + land.name + ": " + shares(land.shore));
		System.out.println("PLAYTHROUGH measured: in a " + land.name + " shallow " + land.shallow + ", deep " + land.deep + ", dry " + land.dry);
	}

	private static String shares(Map<String, Integer> blocks) {
		int all = blocks.values().stream().mapToInt(Integer::intValue).sum();
		return blocks.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
				.map(entry -> "%s %d (%.1f%%)".formatted(entry.getKey(), entry.getValue(), entry.getValue() * 100.0 / all)).collect(Collectors.joining(", "));
	}

	private static void explore(ServerLevel level, Land land, BlockPos river) {
		int chunks = SectionPos.blockToSectionCoord(RADIUS + 40);

		for (int x = -chunks; x <= chunks; x++) {
			for (int z = -chunks; z <= chunks; z++) {
				level.getChunk(SectionPos.blockToSectionCoord(river.getX()) + x, SectionPos.blockToSectionCoord(river.getZ()) + z);
			}
		}

		for (int x = -RADIUS; x <= RADIUS; x++) {
			for (int z = -RADIUS; z <= RADIUS; z++) {
				BlockPos ground = bed(level, river.offset(x, 0, z));
				int depth = depth(level, ground);

				if (level.getBiome(ground).is(BiomeTags.IS_RIVER) && PanItem.goldOdds(level, ground) == land.odds) {
					(depth > 0 ? land.bed : land.shore).merge(level.getBlockState(ground).getBlock().builtInRegistryHolder().key().identifier().getPath(), 1, Integer::sum);
					land.depth += depth;

					if (depth > 0 && isSandOrGravel(level.getBlockState(ground)) && !level.getBlockState(ground.above()).is(Blocks.WATER)) {
						land.underPlants++;
					}
				}

				// Under open sky.
				if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, ground.getX(), ground.getZ()) != ground.getY() + depth + 1) {
					continue;
				}

				for (Direction ahead : Direction.Plane.HORIZONTAL) {
					if (depth == 0) {
						land.dry = Spot.better(land.dry, onTheShore(level, land, ground, ahead));
					} else if (depth == 1) {
						land.shallow = Spot.better(land.shallow, inTheWater(level, land, ground, depth, ahead));
					} else if (depth == DEEP) {
						land.deep = Spot.better(land.deep, inTheWater(level, land, ground, depth, ahead));
					}
				}
			}
		}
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

	private static boolean isSandOrGravel(BlockState state) {
		return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL);
	}

	private static boolean hasGold(ServerLevel level, Land land, BlockPos pos) {
		return isSandOrGravel(level.getBlockState(pos)) && level.getBlockState(pos.above()).is(Blocks.WATER) && PanItem.goldOdds(level, pos) == land.odds;
	}

	private static @Nullable Spot inTheWater(ServerLevel level, Land land, BlockPos ground, int depth, Direction ahead) {
		List<BlockPos> blocks = new ArrayList<>();

		for (int distance = 2; distance <= 3; distance++) {
			for (int side : new int[] {0, 1, -1}) {
				BlockPos block = bed(level, ground.relative(ahead, distance).relative(ahead.getClockWise(), side));

				if (Math.abs(block.getY() - ground.getY()) <= 1 && hasGold(level, land, block)) {
					blocks.add(block);
				} else if (blocks.isEmpty()) {
					return null;
				}
			}
		}

		int view = blocks.size() < 2 ? 0 : view(level, land, ground.above(depth), ahead);
		return view == 0 ? null : new Spot(ground, ahead, List.copyOf(blocks), view);
	}

	private static @Nullable Spot onTheShore(ServerLevel level, Land land, BlockPos ground, Direction ahead) {
		BlockPos near = bed(level, ground.relative(ahead));
		BlockPos block = bed(level, ground.relative(ahead, 2));
		BlockPos camera = ground.relative(ahead, 5).relative(ahead.getClockWise(), 2);

		if (ground.getY() - block.getY() > 2 || near.getY() > block.getY() || depth(level, near) == 0 || !hasGold(level, land, block) || depth(level, bed(level, camera)) == 0) {
			return null;
		}

		int view = view(level, land, camera, ahead.getOpposite());
		return view == 0 ? null : new Spot(ground, ahead, List.of(block), view);
	}

	/** How much water and how much of the land behind it is to be seen from above this block. */
	private static int view(ServerLevel level, Land land, BlockPos from, Direction ahead) {
		int water = 0;
		int dry = 0;

		for (int distance = 2; distance <= 32; distance += 2) {
			for (int side = -distance * 2 / 3; side <= distance * 2 / 3; side += 2) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, from.relative(ahead, distance).relative(ahead.getClockWise(), side)).below();

				if (distance <= 12 && top.getY() > from.getY() + 2 + distance / 3) {
					return 0;
				}

				if (level.getFluidState(top).is(FluidTags.WATER)) {
					water++;
				} else if (level.getBlockState(top).is(BlockTags.LEAVES)) {
					dry -= 5;
				} else if (land.biome.test(level.getBiome(top))) {
					dry += 1 + Mth.clamp((top.getY() - from.getY()) / 4, 0, 3);
				}
			}
		}

		return Math.min(water, 40) * Math.max(dry, 0);
	}

	// Getting there

	private void noon() {
		command("time set noon");
		server(level -> level.getEntitiesOfClass(Entity.class, player().getBoundingBox().inflate(60.0), entity -> !(entity instanceof Player)).forEach(Entity::discard));
	}

	/** In survival mode, with a pan in the hand, and looking there. */
	private void stand(Vec3 pos, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().setDeltaMovement(Vec3.ZERO);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().setAirSupply(player().getMaxAirSupply());
			player().getFoodData().setFoodLevel(20);
			player().getInventory().setItem(0, new ItemStack(Coffee.PAN));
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

	private static Vec3 topOf(BlockPos block) {
		return Vec3.atBottomCenterOf(block).add(0.0, 0.95, 0.0);
	}

	private void fill(Map<BlockPos, BlockState> blocks) {
		server(level -> blocks.forEach(level::setBlockAndUpdate));
	}

	private Map<BlockPos, BlockState> states(List<BlockPos> blocks) {
		return onServer(level -> blocks.stream().collect(Collectors.toMap(pos -> pos, level::getBlockState)));
	}

	private int nuggets(ServerLevel level) {
		return player().getInventory().countItem(Items.GOLD_NUGGET) + gold(level).stream().mapToInt(item -> item.getItem().getCount()).sum();
	}

	private List<ItemEntity> gold(ServerLevel level) {
		return level.getEntitiesOfClass(ItemEntity.class, player().getBoundingBox().inflate(8.0), item -> item.getItem().is(Items.GOLD_NUGGET));
	}

	// Gold

	/** The client decides too whether someone starts to sift, so both have to find the same. */
	private void compareSides(Spot spot) {
		List<BlockPos> places = onServer(level -> BlockPos.betweenClosedStream(spot.ground.offset(-24, 0, -24), spot.ground.offset(24, 0, 24)).map(pos -> bed(level, pos)).toList());
		List<Integer> server = onServer(level -> places.stream().map(pos -> PanItem.goldOdds(level, pos)).toList());
		long time = System.nanoTime();
		List<Integer> client = context.computeOnClient(game -> places.stream().map(pos -> PanItem.goldOdds(game.level, pos)).toList());
		time = System.nanoTime() - time;
		Map<Integer, Long> counts = server.stream().collect(Collectors.groupingBy(odds -> odds, TreeMap::new, Collectors.counting()));
		System.out.println("PLAYTHROUGH measured: odds and how many places around " + spot.ground.toShortString() + " have them: " + counts + ", the client needs " + time / places.size() + " ns for each");
		check(server.equals(client), "The client finds something else in " + Stream.iterate(0, i -> i < places.size(), i -> i + 1).filter(i -> !server.get(i).equals(client.get(i))).count() + " places");
	}

	/** Sifts two blocks. If there is no gold in them, they come back and everything starts again, so that the film is short and ends with gold. */
	private void pan(Land land, Spot spot, String clip) {
		check(spot != null, "There is no good place for this in a " + land.name);
		Vec3 feet = spot.feet();
		goTo(Level.OVERWORLD, feet.x, feet.y + 4.0, feet.z);
		compareSides(spot);
		Vec3 view = feet.add(0.0, 1.0, 0.0).relative(spot.ahead, 20.0);
		Map<BlockPos, BlockState> river = states(spot.blocks);
		int sifted = 0;

		while (sifted < 100 && onServer(this::nuggets) == 0) {
			noon();
			fill(river);
			stand(feet, view);
			this.frames = 0;
			roll(clip, 14);

			for (BlockPos block : spot.blocks.subList(0, 2)) {
				if (onServer(this::nuggets) > 0) {
					break;
				}

				turnTo(topOf(block), 8, clip);
				context.getInput().holdKey(options -> options.keyUse);

				for (int i = 0; i < 60 && onServer(level -> level.getBlockState(block) == river.get(block)); i++) {
					roll(clip, 1);
				}

				check(onServer(level -> level.getBlockState(block)) != river.get(block), "The block is still there");
				sifted++;
			}

			context.getInput().releaseKey(options -> options.keyUse);
		}

		System.out.println("PLAYTHROUGH measured: " + onServer(this::nuggets) + " nuggets in " + sifted + " blocks of a river in a " + land.name);
		check(onServer(this::nuggets) > 0, "There is no gold here");
		pickUp(clip);
		turnTo(view, 12, clip);
		// At least as long as what was filmed before.
		roll(clip, Math.max(25, 150 - this.frames));
		photographWithHud(clip + "-afterwards");
	}

	/** Watches the nugget for a moment and walks there. */
	private void pickUp(String clip) {
		turnTo(onServer(level -> gold(level).getFirst().position()), 6, clip);

		for (int i = 0; i < 160 && !onServer(level -> gold(level).isEmpty()); i++) {
			Vec3 nugget = onServer(level -> gold(level).stream().findAny().map(ItemEntity::position).orElse(null));

			if (i == 20) {
				context.getInput().holdKey(options -> options.keyUp);
			}

			if (nugget != null) {
				lookAt(nugget);
			}

			roll(clip, 1);
		}

		context.getInput().releaseKey(options -> options.keyUp);
		check(onServer(level -> player().getInventory().countItem(Items.GOLD_NUGGET)) > 0, "They did not get the nugget");
	}

	/** At the surface, where nobody stands still. */
	private void swim(Spot spot) {
		check(spot != null, "No river is deep enough");
		Vec3 feet = spot.feet();
		goTo(Level.OVERWORLD, feet.x, feet.y + 6.0, feet.z);
		noon();
		BlockPos block = spot.blocks.getFirst();
		BlockState before = states(spot.blocks).get(block);
		stand(feet.add(0.0, 1.5, 0.0), topOf(block));
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(30);
		this.frames = 0;

		for (int i = 0; i < 70; i++) {
			lookAt(topOf(block));

			if (i == 5) {
				context.getInput().holdKey(options -> options.keyUse);
			}

			roll("river-panning-while-swimming", 1);
		}

		context.getInput().releaseKey(options -> options.keyUse);
		context.getInput().releaseKey(options -> options.keyJump);
		check(onServer(level -> level.getBlockState(block)) != before, "They sifted nothing");
	}

	/** What others see of someone who stands on the shore. */
	private void filmSomeoneElse(Land land) {
		Spot spot = land.dry;
		check(spot != null, "There is no good shore in a " + land.name);
		Vec3 feet = spot.feet();
		Vec3 camera = feet.relative(spot.ahead, 4.2).relative(spot.ahead.getClockWise(), 2.2).add(0.0, 1.5, 0.0);
		goTo(Level.OVERWORLD, camera.x, camera.y, camera.z);
		server(level -> player().teleportTo(camera.x, camera.y - 1.62, camera.z));
		context.waitTicks(5);
		lookAt(feet.relative(spot.ahead, 0.7).add(0.0, 0.5, 0.0));
		Map<BlockPos, BlockState> river = states(spot.blocks);
		BlockPos block = spot.blocks.getFirst();
		ServerPlayer other = onServer(level -> {
			ServerPlayer player = CoffeeTest.join(level);
			Vec3 way = topOf(block).subtract(feet.add(0.0, player.getEyeHeight(), 0.0));
			player.snapTo(feet, spot.ahead.toYRot(), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.PAN));
			return player;
		});
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		int sifted = 0;

		try {
			while (sifted < 60 && onServer(this::nuggets) == 0) {
				noon();
				fill(river);
				context.waitTicks(10);
				server(level -> other.gameMode.useItemOn(other, level, other.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(topOf(block), Direction.UP, block, false)));
				film("river-panning-seen-by-others", 90, 1, level -> {
					other.doTick();
					return false;
				});
				server(level -> other.releaseUsingItem());
				check(onServer(level -> level.getBlockState(block)) != river.get(block), "They did not sift anything");
				sifted++;
			}
		} finally {
			context.getInput().pressKey(InputConstants.KEY_F1);
			server(level -> CoffeeTest.leave(other));
		}

		System.out.println("PLAYTHROUGH measured: someone else found " + onServer(this::nuggets) + " nuggets in " + sifted + " blocks from the shore");
		check(onServer(this::nuggets) > 0, "There is no gold here");
	}

	/** Sneaking places it. */
	private void place(Spot spot) {
		check(spot != null, "There is no good place for this");
		Vec3 feet = spot.feet();
		BlockPos block = spot.blocks.getFirst();
		goTo(Level.OVERWORLD, feet.x, feet.y + 4.0, feet.z);
		noon();
		stand(feet, topOf(block));
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		lookAt(topOf(block));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		check(onServer(level -> level.getBlockState(block.above()).is(Coffee.PAN)), "Sneaking does not place it");
		context.waitTicks(5);
		photographWithHud("river-pan-placed");
		fill(Map.of(block.above(), Blocks.WATER.defaultBlockState()));
	}
}
