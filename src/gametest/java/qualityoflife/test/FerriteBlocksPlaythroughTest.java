package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.StonecutterScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteBlocks;

/** Builds a house out of ferrite between cherry trees and walks around it, and looks at every shape of every block from near. */
public class FerriteBlocksPlaythroughTest extends Playthrough {
	/** So many pictures of a clip on one sheet, or the computer that puts them together has too little memory. */
	private static final int PART = 120;
	/** How far the ground is flat, and how far it takes to become the land as it was. */
	private static final int FLAT = 19;
	private static final int EDGE = 34;
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

	/** The ground of the site where everything is built. */
	private BlockPos place;
	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("ferrite blocks")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("42");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("gamerule advance_time false");
			command("gamerule random_tick_speed 0");
			command("weather clear");
			command("time set noon");
			// Or the game would tell about new recipes in every film.
			command("recipe give @p *");
			context.waitTicks(100);
			step("every state has a model", this::checkModels);
			step("the site", this::prepareSite);
			step("a house", this::build);
			step("around the house", this::walkAround);
			step("all blocks side by side", this::showAll);
			step("corners of a roof", this::showCorners);
			step("slabs and stairs", this::showSlabs);
			step("walls", this::showWalls);
			step("pillars", this::showPillars);
			step("items", this::photographItems);
			step("the stonecutter", this::cut);
			step("placing", this::placeCorner);
			step("button and pressure plate", this::openDoor);
			step("no animals in the films", this::checkAnimals);
		}

		finish();
	}

	private void checkModels() {
		List<String> missing = context.computeOnClient(client -> {
			ModelManager models = client.getModelManager();
			BlockStateModelSet states = models.getBlockStateModelSet();
			List<String> found = new ArrayList<>();

			for (Block block : FerriteBlocksTest.ALL) {
				block.getStateDefinition().getPossibleStates().stream().filter(state -> states.get(state) == states.missingModel()).forEach(state -> found.add(state.toString()));

				if (models.getItemModel(BuiltInRegistries.BLOCK.getKey(block)) == models.getItemModel(QualityOfLife.id("nothing"))) {
					found.add("the item " + block);
				}
			}

			return found;
		});
		check(missing.isEmpty(), "These have no model: " + missing);
	}

	// Getting around

	/** On top of the ground of the site. */
	private Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(this.place.above()).add(x, y, z);
	}

	private void watch(Vec3 camera, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(camera.x, camera.y - 1.62, camera.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(5);
	}

	private void photograph(String name, Vec3 camera, Vec3 target) {
		watch(camera, target);
		photograph(name);
	}

	/** One picture, and then the next tick. */
	private void roll(String name) {
		filmOne(name + "-" + (char) ('a' + this.frames / PART), this.frames % PART);
		this.frames++;
		context.waitTick();
	}

	/** Without stopping. */
	private void glide(Vec3 camera, Vec3 target) {
		context.runOnClient(client -> {
			client.player.getAbilities().flying = true;
			client.player.setDeltaMovement(Vec3.ZERO);
			client.player.setPos(camera.subtract(0.0, 1.62, 0.0));
		});
		lookAt(target);
	}

	/** In survival mode, with these in the first places of the hotbar, and looking there. */
	private void stand(Vec3 pos, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().getInventory().clearContent();

			for (int i = 0; i < hotbar.length; i++) {
				player().getInventory().setItem(i, hotbar[i]);
			}
		});
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		lookAt(target);
		context.waitTicks(10);
		clearToasts();
	}

	// The site

	/** The flattest place of a cherry grove, made a little flatter. */
	private void prepareSite() {
		BlockPos grove = onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());

			BlockPos best = null;
			long most = 0;

			for (BlockPos spot : BlockPos.spiralAround(BlockPos.ZERO, 60, Direction.EAST, Direction.SOUTH)) {
				BlockPos middle = spot.multiply(64);
				long cherries = BlockPos.betweenClosedStream(-3, 0, -3, 3, 0, 3).filter(offset -> biomes.getNoiseBiome(QuartPos.fromBlock(middle.getX() + offset.getX() * 20), QuartPos.fromBlock(120), QuartPos.fromBlock(middle.getZ() + offset.getZ() * 20)).is(Biomes.CHERRY_GROVE)).count();

				if (cherries > most) {
					most = cherries;
					best = middle;
				}
			}

			System.out.println("PLAYTHROUGH measured: the biggest cherry grove has " + most + " of 49 places around " + best);
			return best;
		});
		check(grove != null, "There is no cherry grove in this world");
		goTo(Level.OVERWORLD, grove.getX() + 0.5, 200.0, grove.getZ() + 0.5);
		context.waitTicks(100);
		world.getConnection().waitForChunksRender();
		this.place = onServer(level -> {
			BlockPos best = null;
			int least = Integer.MAX_VALUE;

			for (BlockPos middle : BlockPos.betweenClosed(grove.offset(-40, 0, -40), grove.offset(40, 0, 40))) {
				if (middle.getX() % 4 != 0 || middle.getZ() % 4 != 0) {
					continue;
				}

				int lowest = Integer.MAX_VALUE;
				int highest = Integer.MIN_VALUE;

				for (int x = -3; x <= 3; x++) {
					for (int z = -3; z <= 3; z++) {
						int y = ground(level, middle.offset(x * 7, 0, z * 7));
						lowest = Math.min(lowest, y);
						highest = Math.max(highest, y);
					}
				}

				if (highest - lowest < least) {
					least = highest - lowest;
					best = middle.atY((lowest + highest) / 2);
				}
			}

			System.out.println("PLAYTHROUGH measured: the flattest place of the cherry grove is at " + best.toShortString() + " with " + least + " blocks of difference");
			return best;
		});
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, this.place.getY() + 20.0, this.place.getZ() + 0.5);
		server(level -> {
			Set<BlockPos> around = treesAround(level);

			for (int x = -EDGE - 12; x <= EDGE + 12; x++) {
				for (int z = -EDGE - 12; z <= EDGE + 12; z++) {
					double far = Math.sqrt(x * x + z * z);
					BlockPos column = this.place.offset(x, 0, z);
					int natural = ground(level, column);
					float change = Mth.clamp((float) (far - FLAT) / (EDGE - FLAT), 0.0F, 1.0F);
					int y = Math.round(Mth.lerp(change * change * (3.0F - 2.0F * change), this.place.getY(), natural));

					for (int height = Math.min(y, natural) - 3; height <= Math.max(y, natural) + 24; height++) {
						BlockPos pos = column.atY(height);

						boolean isTree = isTree(level, pos);

						if (isTree ? !around.contains(pos) : far < EDGE) {
							level.setBlock(pos, (height > y || far >= EDGE ? Blocks.AIR : height == y ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), QUIET);
						}
					}
				}
			}
		});
		// Around the house, and out of the way of the camera.
		List<Vec3> trees = List.of(new Vec3(-17, 0, -8), new Vec3(17, 0, -10), new Vec3(5, 0, -21), new Vec3(-7, 0, -20), new Vec3(-19, 0, 5), new Vec3(20, 0, 6), new Vec3(10, 0, 19), new Vec3(-10, 0, 19), new Vec3(-26, 0, -18), new Vec3(27, 0, -19),
				new Vec3(-28, 0, 15), new Vec3(28, 0, 18), new Vec3(0, 0, -31), new Vec3(-30, 0, -2), new Vec3(31, 0, -3));
		server(level -> {
			for (int i = 0; i < trees.size(); i++) {
				BlockPos column = this.place.offset((int) trees.get(i).x, 0, (int) trees.get(i).z);
				level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(TreeFeatures.CHERRY).value().place(level, level.getChunkSource().getGenerator(), RandomSource.create(i * 977L + 3), column.atY(ground(level, column) + 1));
			}
		});
		petals();
		clearAnimals();
		context.waitTicks(40);
	}

	/** Or bees would come out of their nests all the time and fly in front of the camera. */
	private void clearAnimals() {
		server(level -> {
			List<BlockPos> nests = ChunkPos.rangeClosed(ChunkPos.containing(this.place), 6).flatMap(chunk -> level.getChunk(chunk.x(), chunk.z()).getBlockEntitiesPos().stream()).filter(pos -> level.getBlockState(pos).is(BlockTags.BEEHIVES)).toList();
			nests.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET));
			level.getEntitiesOfClass(Mob.class, new AABB(this.place).inflate(112.0)).forEach(Mob::discard);
		});
	}

	private void checkAnimals() {
		List<Mob> animals = onServer(level -> level.getEntitiesOfClass(Mob.class, new AABB(this.place).inflate(40.0)));
		check(animals.isEmpty(), "These were in the way of the films: " + animals);
	}

	private static boolean isTree(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
	}

	/** Where trees are that stand outside of the site. They stay whole, while those on it are felled. */
	private Set<BlockPos> treesAround(ServerLevel level) {
		Set<BlockPos> room = new HashSet<>();

		for (BlockPos column : BlockPos.betweenClosed(this.place.offset(-EDGE - 20, 0, -EDGE - 20), this.place.offset(EDGE + 20, 0, EDGE + 20))) {
			BlockPos trunk = column.atY(ground(level, column) + 1);

			if (!level.getBlockState(trunk).is(BlockTags.LOGS) || column.distSqr(this.place) < EDGE * EDGE) {
				continue;
			}

			Set<BlockPos> logs = new HashSet<>(Set.of(trunk));
			Deque<BlockPos> next = new ArrayDeque<>(logs);

			while (!next.isEmpty()) {
				BlockPos.betweenClosedStream(new BoundingBox(next.poll()).inflatedBy(1)).filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).map(BlockPos::immutable).filter(logs::add).forEach(next::add);
			}

			logs.forEach(log -> BlockPos.betweenClosedStream(new BoundingBox(log).inflatedBy(5)).forEach(pos -> room.add(pos.immutable())));
		}

		return room;
	}

	/** The highest block that is no plant. */
	private static int ground(ServerLevel level, BlockPos column) {
		BlockPos.MutableBlockPos pos = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).mutable();

		while (!level.getBlockState(pos).is(BlockTags.SUBSTRATE_OVERWORLD) && !level.getBlockState(pos).is(BlockTags.BASE_STONE_OVERWORLD) && pos.getY() > 60) {
			pos.move(Direction.DOWN);
		}

		return pos.getY();
	}

	private void petals() {
		server(level -> {
			RandomSource random = RandomSource.create(5);

			for (BlockPos column : BlockPos.betweenClosed(this.place.offset(-EDGE, 0, -EDGE), this.place.offset(EDGE, 0, EDGE))) {
				BlockPos pos = column.atY(ground(level, column) + 1);

				if (random.nextInt(7) == 0 && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)) {
					level.setBlock(pos, parse("pink_petals[flower_amount=" + (1 + random.nextInt(4)) + ",facing=" + Direction.Plane.HORIZONTAL.getRandomDirection(random).getSerializedName() + "]"), Block.UPDATE_CLIENTS);
				}
			}
		});
	}

	private void clear() {
		command("kill @e[type=text_display]");
		command("kill @e[type=item]");
		server(level -> {
			player().closeContainer();

			for (BlockPos pos : BlockPos.betweenClosed(this.place.offset(-12, 0, -12), this.place.offset(12, 14, 12))) {
				level.setBlock(pos, (pos.getY() == this.place.getY() ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), QUIET);
			}
		});
		context.setScreen(() -> null);
	}

	// Building

	private static BlockState parse(String state) {
		try {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, (state.contains("ferrite") ? "quality_of_life:" : "minecraft:") + state, false).blockState();
		} catch (CommandSyntaxException problem) {
			throw new AssertionError(state, problem);
		}
	}

	private void put(ServerLevel level, int x, int y, int z, String state) {
		level.setBlock(this.place.offset(x, y, z), parse(state), Block.UPDATE_CLIENTS);
	}

	/** Lets stairs, walls and panes look at their neighbors. */
	private void join(ServerLevel level) {
		for (int i = 0; i < 2; i++) {
			BlockPos.betweenClosed(this.place.offset(-12, 1, -12), this.place.offset(12, 14, 12)).forEach(pos -> {
				BlockState state = level.getBlockState(pos);

				if (!state.isAir()) {
					level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			});
		}
	}

	/** Like the one in the first drawing of these blocks. Its front looks south. */
	private void build() {
		clear();
		server(level -> {
			for (int x = -3; x <= 3; x++) {
				for (int z = -4; z <= 0; z++) {
					boolean corner = Math.abs(x) == 3 && (z == 0 || z == -4);
					boolean wall = Math.abs(x) == 3 || z == 0 || z == -4;
					put(level, x, 1, z, wall ? "polished_ferrite" : "ferrite_tiles");

					for (int y = 2; y <= 5 && wall; y++) {
						put(level, x, y, z, corner || z == 0 && Math.abs(x) == 1 ? "ferrite_pillar" : (x * 7 + y * 5 + z * 3) % 11 == 0 ? "cracked_ferrite_bricks" : "ferrite_bricks");
					}

					if (wall) {
						put(level, x, 6, z, corner || x == 0 ? "ironbound_ferrite" : "polished_ferrite");
					}
				}
			}

			for (int x = -4; x <= 4; x++) {
				for (int i = 0; i < 3; i++) {
					put(level, x, 7 + i, 1 - i, "ferrite_tile_stairs[facing=north]");
					put(level, x, 7 + i, -5 + i, "ferrite_tile_stairs[facing=south]");
				}

				put(level, x, 9, -2, "ferrite_tiles");
				put(level, x, 10, -2, "polished_ferrite_slab");
			}

			for (int x : new int[] {-3, 3}) {
				for (int z = -4; z <= 0; z++) {
					for (int y = 7; y <= 8 - Math.abs(z + 2) + (z == -2 ? 0 : 1); y++) {
						put(level, x, y, z, y == 8 && z == -2 ? "chiseled_ferrite" : "ferrite_bricks");
					}
				}

				put(level, x, 3, -2, "glass_pane");
				put(level, x, 4, -2, "glass_pane");
			}

			for (int x = -2; x <= 2; x++) {
				put(level, x, 7, 0, "ferrite_bricks");
				put(level, x, 7, -4, "ferrite_bricks");
			}

			for (int x : new int[] {-2, 2}) {
				put(level, x, 3, 0, "glass_pane");
				put(level, x, 4, 0, "glass_pane");
				put(level, x, 3, -4, "glass_pane");
				put(level, x, 4, -4, "glass_pane");
				put(level, x, 6, 1, "lantern[hanging=true]");
				// The posts at the gate
				put(level, x, 1, 6, "polished_ferrite_wall");
				put(level, x, 2, 6, "ferrite_tile_slab");
			}

			for (int y = 2; y <= 4; y++) {
				put(level, 0, y, 0, "air");
			}

			put(level, 0, 5, 0, "chiseled_ferrite");
			put(level, 0, 8, -2, "lantern[hanging=true]");
			put(level, -2, 2, -3, "stonecutter[facing=south]");
			put(level, 2, 2, -3, "barrel[facing=up]");

			for (int x = -1; x <= 1; x++) {
				put(level, x, 1, 1, "polished_ferrite_stairs[facing=north]");

				for (int z = 2; z <= 10; z++) {
					put(level, x, 0, z, (x + z) % 2 == 0 ? "polished_ferrite" : "ferrite");
				}
			}

			for (int x = 3; x <= 7; x++) {
				put(level, x, 1, 6, "ferrite_brick_wall");
				put(level, -x, 1, 6, "ferrite_brick_wall");
			}

			for (int z = -1; z <= 5; z++) {
				put(level, 7, 1, z, "ferrite_brick_wall");
				put(level, -7, 1, z, "ferrite_brick_wall");
			}

			put(level, 7, 2, -1, "ferrite_brick_slab");
			put(level, -7, 2, -1, "ferrite_brick_slab");
			join(level);
		});
		petals();
		photograph("ferrite-house", at(5.5, 4.2, 9.5), at(-0.3, 3.9, -1.5));
		photograph("ferrite-house-front", at(0.0, 2.6, 11.0), at(0.0, 4.2, 0.0));
		photograph("ferrite-house-roof", at(1.5, 9.6, 5.2), at(-0.6, 7.2, -1.0));
		photograph("ferrite-house-gable", at(9.5, 6.4, -1.0), at(3.0, 5.4, -2.0));
		photograph("ferrite-house-eaves", at(1.5, 2.2, 4.0), at(-1.0, 5.6, 0.5));
		photograph("ferrite-house-inside", at(1.8, 3.6, -0.9), at(-2.0, 2.3, -3.6));
		command("time set midnight");
		photograph("ferrite-house-at-night", at(5.5, 3.6, 10.5), at(-0.3, 3.6, -1.5));
		command("time set noon");
	}

	/** Once around, slowly: first as high as the eyes of a player, later above the roof. */
	private void walkAround() {
		command("time set 4000");
		int length = 3 * PART;
		Vec3 middle = at(0.0, 0.0, -2.0);
		watch(middle.add(0.0, 2.4, 12.0), middle.add(0.0, 4.4, 0.0));
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;

		for (int i = 0; i < length; i++) {
			double turn = 2.0 * Math.PI * i / (length - 1);
			double high = 0.5 - 0.5 * Math.cos(turn);
			double distance = 12.0 - 2.0 * high;
			glide(middle.add(Math.sin(turn) * distance, 2.4 + 6.0 * high * high, Math.cos(turn) * distance), middle.add(0.0, 4.4 + 0.9 * high, 0.0));
			roll("ferrite-house");
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		command("time set noon");
	}

	// Every block from near

	private static final List<List<String>> ROWS = List.of(
			List.of("ferrite", "ferrite_stairs[facing=north]", "ferrite_slab", "ferrite_wall", "polished_ferrite", "polished_ferrite_stairs[facing=north]", "polished_ferrite_slab", "polished_ferrite_wall"),
			List.of("ferrite_bricks", "ferrite_brick_stairs[facing=north]", "ferrite_brick_slab", "ferrite_brick_wall", "ferrite_tiles", "ferrite_tile_stairs[facing=north]", "ferrite_tile_slab", "ferrite_tile_wall"),
			List.of("cracked_ferrite_bricks", "chiseled_ferrite", "ironbound_ferrite", "ferrite_pillar", "ferrite_pillar[axis=x]", "ferrite_tile_stairs[facing=north,shape=outer_left]", "polished_ferrite_button[face=floor]", "polished_ferrite_pressure_plate"));

	/** On white steps, with their names below them. */
	private void showAll() {
		clear();
		server(level -> {
			for (int row = 0; row <= ROWS.size(); row++) {
				for (int x = -8; x <= 8; x++) {
					for (int y = 1; y <= 2 * row + (row == ROWS.size() ? 2 : 1); y++) {
						put(level, x, y, -row, "smooth_quartz");
					}
				}
			}

			for (int row = 0; row < ROWS.size(); row++) {
				for (int i = 0; i < ROWS.get(row).size(); i++) {
					put(level, 2 * i - 7, 2 * row + 2, -row, ROWS.get(row).get(i));
				}
			}
		});

		for (int row = 0; row < ROWS.size(); row++) {
			for (int i = 0; i < ROWS.get(row).size(); i++) {
				String name = parse(ROWS.get(row).get(i)).getBlock().getName().getString();
				Vec3 pos = at(2 * i - 7, 2 * row + 0.35, -row + 0.53);
				command("summon text_display " + pos.x + " " + pos.y + " " + pos.z + " {text:{text:\"" + name + "\",color:\"#26282c\"},background:0,line_width:90,"
						+ "transformation:{scale:[0.85f,0.85f,0.85f],translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}");
			}
		}

		photograph("ferrite-blocks-all", at(0.0, 6.2, 5.3), at(0.0, 3.6, -0.6));

		for (int row = 0; row < ROWS.size(); row++) {
			for (int side : new int[] {-1, 1}) {
				Vec3 middle = at(4 * side, 2 * row + 1.35, -row);
				photograph("ferrite-blocks-row-" + (row + 1) + (side < 0 ? "-left" : "-right"), middle.add(0.0, 1.6, 3.4), middle);
			}
		}

		// Along each row, and up to the next one at its end
		List<Vec3> way = List.of(at(-6.0, 0.0, 0.0), at(6.0, 0.0, 0.0), at(6.0, 2.0, -1.0), at(-6.0, 2.0, -1.0), at(-6.0, 4.0, -2.0), at(6.0, 4.0, -2.0));
		Vec3 camera = new Vec3(0.0, 3.1, 3.8);
		Vec3 target = new Vec3(0.0, 1.2, 0.0);
		watch(way.getFirst().add(camera), way.getFirst().add(target));
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;

		for (int i = 1; i < way.size(); i++) {
			int length = i % 2 == 1 ? 60 : 15;

			for (int j = 0; j < length; j++) {
				double time = (double) j / length;
				Vec3 pos = way.get(i - 1).lerp(way.get(i), time * time * (3.0 - 2.0 * time));
				glide(pos.add(camera), pos.add(target));
				roll("ferrite-blocks-all");
			}
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** A roof with four sides, whose tiles meet at outer corners, and two sides that meet in a valley. */
	private void showCorners() {
		clear();
		server(level -> {
			for (int i = 0; i < 3; i++) {
				int far = 3 - i;

				for (int along = -far; along <= far; along++) {
					put(level, along - 5, 4 + i, far - 2, "ferrite_tile_stairs[facing=north]");
					put(level, along - 5, 4 + i, -far - 2, "ferrite_tile_stairs[facing=south]");

					if (Math.abs(along) < far) {
						put(level, far - 5, 4 + i, along - 2, "ferrite_tile_stairs[facing=west]");
						put(level, -far - 5, 4 + i, along - 2, "ferrite_tile_stairs[facing=east]");
					}
				}
			}

			put(level, -5, 6, -2, "ferrite_tiles");
			put(level, -5, 7, -2, "polished_ferrite_wall");

			for (int x : new int[] {-7, -3}) {
				for (int z : new int[] {-4, 0}) {
					for (int y = 1; y <= 3; y++) {
						put(level, x, y, z, "ferrite_pillar");
					}

					put(level, x, 4, z, "ironbound_ferrite");
				}
			}

			// The valley is open to the south and to the west.
			for (int i = 0; i < 4; i++) {
				for (int along = 0; along <= 4; along++) {
					put(level, 2 + i - along, 1 + i, -i, "ferrite_tile_stairs[facing=north]");
					put(level, 2 + i, 1 + i, along + 1 - i, "ferrite_tile_stairs[facing=east]");
				}
			}

			join(level);
		});
		photograph("ferrite-roof-corners", at(-9.6, 8.6, 4.2), at(-5.2, 4.6, -1.8));
		photograph("ferrite-roof-corner-near", at(-9.2, 6.6, 2.4), at(-7.0, 4.8, 0.2));
		photograph("ferrite-roof-from-below", at(-5.0, 1.8, 2.2), at(-5.2, 4.4, -2.4));
		photograph("ferrite-roof-valley", at(-0.6, 6.0, 5.0), at(3.0, 1.9, -0.6));
	}

	/** Slabs on top of each other and below a ceiling, and stairs upside down. */
	private void showSlabs() {
		clear();
		List<String> kinds = List.of("ferrite", "polished_ferrite", "ferrite_brick", "ferrite_tile");
		server(level -> {
			for (int i = 0; i < kinds.size(); i++) {
				String kind = kinds.get(i);
				int x = 3 * i - 6;
				put(level, x, 1, 0, kind + "_slab[type=double]");
				put(level, x, 2, 0, kind + "_slab[type=bottom]");
				put(level, x + 1, 1, 0, kind + "_slab[type=bottom]");
				put(level, x + 1, 2, 0, kind + "_slab[type=top]");
				put(level, x, 3, -2, kind + "_stairs[facing=north,half=top]");
				put(level, x + 1, 3, -2, kind + "_stairs[facing=north,half=top]");
				put(level, x + 2, 3, -2, kind + "_stairs[facing=west,half=top]");
				put(level, x + 2, 3, -1, kind + "_stairs[facing=west,half=top]");
				put(level, x, 1, -2, kind + "_stairs[facing=east]");
				put(level, x + 1, 1, -2, kind + "_stairs[facing=west]");

				for (int dx = 0; dx <= 2; dx++) {
					put(level, x + dx, 4, -2, kind + "_slab[type=top]");
				}
			}
		});
		photograph("ferrite-slabs-and-stairs", at(-0.5, 3.4, 5.2), at(-0.5, 1.9, -1.0));
		photograph("ferrite-slabs-and-stairs-left", at(-4.0, 2.9, 3.0), at(-4.3, 1.8, -1.2));
		photograph("ferrite-slabs-and-stairs-right", at(2.4, 2.9, 3.0), at(2.6, 1.8, -1.2));
	}

	/** Each kind in a row: a single post, low and high sides, a corner, a wall of the game at one end and a block at the other. */
	private void showWalls() {
		clear();
		List<String> kinds = List.of("ferrite_wall", "polished_ferrite_wall", "ferrite_brick_wall", "ferrite_tile_wall");
		server(level -> {
			for (int i = 0; i < kinds.size(); i++) {
				String wall = kinds.get(i);
				int z = 2 - 3 * i;
				put(level, -7, 1, z, wall);

				for (int x = -5; x <= 4; x++) {
					put(level, x, 1, z, wall);
				}

				for (int x = -3; x <= 0; x++) {
					put(level, x, 2, z, wall);
				}

				put(level, 2, 1, z - 1, wall);
				put(level, 5, 1, z, "cobblestone_wall");
				put(level, 6, 1, z, "cobblestone_wall");
				put(level, -6, 1, z, "stone_bricks");
				put(level, 3, 2, z, "ferrite_brick_slab");
			}

			join(level);
		});
		photograph("ferrite-walls", at(-1.0, 5.2, 7.4), at(-1.0, 1.0, -1.6));
		photograph("ferrite-walls-near", at(-3.4, 3.0, 5.0), at(-2.0, 1.5, 0.0));
		photograph("ferrite-walls-joined", at(5.6, 2.9, 4.6), at(3.4, 1.0, 0.0));
		photograph("ferrite-tile-walls", at(-1.2, 2.6, -3.8), at(-1.4, 1.5, -7.0));
	}

	private void showPillars() {
		clear();
		server(level -> {
			for (int i = 0; i < 3; i++) {
				put(level, -4, 1 + i, 0, "ferrite_pillar");
				put(level, -2 + i, 1, 0, "ferrite_pillar[axis=x]");
				put(level, 2, 1, -i, "ferrite_pillar[axis=z]");
				put(level, 4, 1 + i, 0, i == 1 ? "ferrite_pillar" : "chiseled_ferrite");
				put(level, 6, 1 + i, 0, i == 1 ? "ironbound_ferrite" : "polished_ferrite");
				put(level, 7, 1 + i, 0, i == 1 ? "ferrite_bricks" : "cracked_ferrite_bricks");
				put(level, -6, 1 + i, 0, "ferrite_tiles");
				put(level, -7, 1 + i, 0, "ferrite_tiles");
			}
		});
		photograph("ferrite-pillars", at(0.4, 3.3, 5.4), at(0.2, 1.4, -0.4));
		photograph("ferrite-pillars-from-above", at(1.0, 4.0, 2.6), at(1.0, 1.0, -0.8));
		photograph("ferrite-chiseled-near", at(5.0, 2.4, 2.8), at(5.4, 1.5, 0.0));
	}

	// In the hands of a player

	private void photographItems() {
		clear();
		stand(at(0.0, 0.0, 0.0), at(0.0, 1.0, -4.0));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			container.setItem(0, new ItemStack(Ferrite.FERRITE));

			for (int i = 0; i < FerriteBlocksTest.ALL.size(); i++) {
				container.setItem(i + 1, new ItemStack(FerriteBlocksTest.ALL.get(i)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Ferrite blocks")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("ferrite-blocks-items");
		server(level -> player().closeContainer());
		context.waitTicks(5);

		for (Block block : List.of(FerriteBlocks.TILE_SHAPES.stairs(), FerriteBlocks.BRICK_SHAPES.wall(), FerriteBlocks.CHISELED, FerriteBlocks.BUTTON)) {
			stand(at(0.0, 0.0, 0.0), at(0.0, 1.3, -4.0), new ItemStack(block));
			context.waitTicks(10);
			photographWithHud("ferrite-holding-" + BuiltInRegistries.BLOCK.getKey(block).getPath().replace('_', '-'));
		}
	}

	private void cut() {
		clear();
		server(level -> put(level, 0, 1, -2, "stonecutter[facing=south]"));
		stand(at(0.0, 0.0, 0.0), at(0.0, 0.4, -2.0), new ItemStack(Ferrite.FERRITE, 64));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(StonecutterScreen.class);
		server(level -> {
			player().containerMenu.getSlot(0).set(new ItemStack(Ferrite.FERRITE, 64));
			player().containerMenu.broadcastChanges();
		});
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(10);
		clearToasts();
		photographWithHud("ferrite-stonecutter");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private BlockState state(int x, int y, int z) {
		return onServer(level -> level.getBlockState(this.place.offset(x, y, z)));
	}

	private void click(String clip, Vec3 target, Runnable check) {
		lookAt(target);

		for (int i = 0; i < 5; i++) {
			roll(clip);
		}

		context.getInput().pressKey(options -> options.keyUse);

		for (int i = 0; i < 5; i++) {
			roll(clip);
		}

		check.run();
	}

	/** Two rows of tile stairs that meet, one click after the other. The one between them turns into a corner by itself. */
	private void placeCorner() {
		clear();
		server(level -> {
			for (int x = -3; x <= 3; x++) {
				for (int z = -4; z <= 0; z++) {
					put(level, x, 0, z, "polished_ferrite");
				}
			}
		});
		stand(at(0.0, 0.0, 0.0), at(-2.0, -0.05, -3.0), new ItemStack(FerriteBlocks.TILE_SHAPES.stairs(), 16), new ItemStack(FerriteBlocks.BRICK_SHAPES.slab(), 16));
		context.waitTicks(20);
		String clip = "ferrite-placing-blocks";
		this.frames = 0;

		for (int x = -1; x <= 1; x++) {
			int column = x;
			click(clip, at(x, -0.05, -3.0), () -> check(state(column, 1, -3).is(FerriteBlocks.TILE_SHAPES.stairs()) && state(column, 1, -3).getValue(StairBlock.FACING) == Direction.NORTH, "At " + column + " is " + state(column, 1, -3)));
		}

		click(clip, at(2.0, -0.05, -2.9), () -> check(state(2, 1, -3).is(FerriteBlocks.TILE_SHAPES.stairs()) && state(2, 1, -3).getValue(StairBlock.SHAPE) == StairsShape.STRAIGHT, "Before it is a corner it is " + state(2, 1, -3)));
		click(clip, at(2.0, -0.05, -1.7), () -> check(state(2, 1, -2).is(FerriteBlocks.TILE_SHAPES.stairs()) && state(2, 1, -2).getValue(StairBlock.FACING) == Direction.EAST, "On the right is " + state(2, 1, -2)));
		check(state(2, 1, -3).getValue(StairBlock.SHAPE) == StairsShape.INNER_RIGHT, "The corner is " + state(2, 1, -3));
		click(clip, at(2.0, -0.05, -0.9), () -> check(state(2, 1, -1).is(FerriteBlocks.TILE_SHAPES.stairs()), "On the right is " + state(2, 1, -1)));
		click(clip, at(2.0, -0.05, 0.0), () -> check(state(2, 1, 0).is(FerriteBlocks.TILE_SHAPES.stairs()), "On the right is " + state(2, 1, 0)));
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		click(clip, at(-2.0, -0.05, -1.1), () -> check(state(-2, 1, -1).is(FerriteBlocks.BRICK_SHAPES.slab()), "There is no slab"));
		click(clip, at(-2.0, 0.45, -1.1), () -> check(state(-2, 1, -1).getValue(SlabBlock.TYPE) == SlabType.DOUBLE, "The slab is " + state(-2, 1, -1)));
		photographWithHud("ferrite-placed-corner");
	}

	/** An iron door that opens for both, and shuts again. */
	private void openDoor() {
		clear();
		server(level -> {
			for (int x = -3; x <= 3; x++) {
				for (int y = 1; y <= 4; y++) {
					// White around the door, so that one sees the button.
					put(level, x, y, -3, Math.abs(x) == 2 ? "ferrite_pillar" : y == 4 ? "ferrite_tiles" : y == 3 ? "ferrite_bricks" : Math.abs(x) == 1 ? "smooth_quartz" : "polished_ferrite");
				}

				for (int z = -2; z <= 2; z++) {
					put(level, x, 0, z, "smooth_quartz");
				}
			}

			put(level, 0, 1, -3, "iron_door[facing=north,half=lower]");
			put(level, 0, 2, -3, "iron_door[facing=north,half=upper]");
			put(level, 1, 2, -2, "polished_ferrite_button[face=wall,facing=south]");
			put(level, 0, 1, -2, "polished_ferrite_pressure_plate");
		});
		stand(at(0.3, 0.0, 1.0), at(1.0, 1.5, -2.45));
		String clip = "ferrite-button-and-pressure-plate";
		this.frames = 0;
		click(clip, at(1.0, 1.5, -2.45), () -> check(state(0, 1, -3).toString().contains("open=true"), "The button does not open the door"));

		for (int i = 0; i < 24; i++) {
			roll(clip);
		}

		check(state(0, 1, -3).toString().contains("open=false"), "The door stays open after the button");
		lookAt(at(0.0, 0.3, -5.0));
		context.getInput().holdKey(options -> options.keyUp);

		for (int i = 0; i < 30; i++) {
			roll(clip);
		}

		context.getInput().releaseKey(options -> options.keyUp);

		for (int i = 0; i < 4; i++) {
			roll(clip);
		}

		check(onServer(level -> player().getZ() < this.place.getZ() - 2.5), "The pressure plate does not open the door");
	}
}
