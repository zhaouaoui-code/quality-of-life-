package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SideChainPart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.CoffeeTree;
import qualityoflife.coffee.CoffeeWood;
import qualityoflife.coffee.Roast;

/** Flies past coffee trees in savannas and jungles, grows and fells one, builds a house of their wood, and rows its boats. */
public class CoffeeTreePlaythroughTest extends Playthrough {
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);

	/** The ground of the site where everything is built. */
	private BlockPos place;
	private int frames;

	private record Tree(BlockPos base, int trunk, int leaves) {
		private Vec3 middle() {
			return Vec3.atCenterOf(this.base.above());
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("coffee tree")) {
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
			// Or the game would tell about new recipes in every film.
			command("recipe give @p *");
			context.waitTicks(150);
			step("trees in a savanna", this::visitSavanna);
			step("the site", this::prepareSite);
			step("a sapling grows", this::grow);
			step("a field grows", this::growField);
			step("felling a tree", this::fell);
			step("all sizes", this::compareSizes);
			step("leaves without holes", this::turnOffCutoutLeaves);
			step("items", this::photographItems);
			step("other woods", this::compareWoods);
			step("shelves with a signal", this::powerShelves);
			step("trapdoors from the side", this::compareTrapdoors);
			step("signs", this::writeSigns);
			step("a house", this::build);
			step("its door", this::openDoor);
			step("boats", this::row);
			step("trees in a jungle", this::visitJungle);
			step("trees in a sparse jungle", () -> visitOtherJungle("sparse jungle", Biomes.SPARSE_JUNGLE));
			step("trees in a bamboo jungle", () -> visitOtherJungle("bamboo jungle", Biomes.BAMBOO_JUNGLE));
		}

		finish();
	}

	// Getting around

	/** The first big one around the middle of the world, or the biggest. */
	private BlockPos find(String name, Predicate<Holder<Biome>> biome) {
		BlockPos pos = onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
			Predicate<BlockPos> isThere = place -> biome.test(biomes.getNoiseBiome(QuartPos.fromBlock(place.getX()), QuartPos.fromBlock(80), QuartPos.fromBlock(place.getZ())));
			BlockPos best = null;
			long most = 0;

			for (BlockPos place : BlockPos.spiralAround(BlockPos.ZERO, 60, Direction.EAST, Direction.SOUTH)) {
				BlockPos middle = place.multiply(128);
				long size = isThere.test(middle) ? BlockPos.betweenClosedStream(-4, 0, -4, 4, 0, 4).filter(offset -> isThere.test(middle.offset(offset.getX() * 24, 0, offset.getZ() * 24))).count() : 0;

				if (size > most) {
					best = middle;
					most = size;
				}

				if (most > 70) {
					break;
				}
			}

			return best;
		});
		check(pos != null, "There is no " + name + " in this world");
		System.out.println("PLAYTHROUGH measured: a " + name + " at " + pos.toShortString());
		goTo(Level.OVERWORLD, pos.getX() + 0.5, 160.0, pos.getZ() + 0.5);
		context.waitTicks(100);
		world.getConnection().waitForChunksRender();
		return pos;
	}

	private void noon() {
		command("time set noon");
		server(level -> level.getEntitiesOfClass(Entity.class, player().getBoundingBox().inflate(80.0), entity -> entity != player()).forEach(Entity::discard));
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
		// Before that, the client would still be a spectator, who has another menu on these keys.
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		lookAt(target);
		context.waitTicks(10);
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

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	private static BlockPos top(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
	}

	// Trees that the world brings along

	/** Its posts are logs, too. */
	private static boolean belongsToCafe(ServerLevel level, BlockPos pos) {
		return level.structureManager().getStructureWithPieceAt(pos, structure -> structure.is(QualityOfLife.id("cafe"))).isValid();
	}

	/** All trees in the loaded chunks around the player, how they are spread, and whether all of them are whole. */
	private List<Tree> countTrees(String name, Predicate<Holder<Biome>> biome) {
		return onServer(level -> {
			List<Tree> trees = new ArrayList<>();
			List<String> broken = new ArrayList<>();
			Map<Integer, Integer> chunks = new TreeMap<>();
			Map<String, Integer> grounds = new TreeMap<>();
			Set<BlockPos> leaves = new HashSet<>();
			ChunkPos middle = player().chunkPosition();

			for (int x = -7; x <= 7; x++) {
				for (int z = -7; z <= 7; z++) {
					BlockPos corner = new ChunkPos(middle.x() + x, middle.z() + z).getWorldPosition();
					boolean belongs = List.of(corner, corner.offset(15, 0, 0), corner.offset(0, 0, 15), corner.offset(15, 0, 15)).stream().allMatch(pos -> biome.test(level.getBiome(top(level, pos))));
					int count = 0;

					for (BlockPos column : BlockPos.betweenClosed(corner, corner.offset(15, 0, 15))) {
						BlockPos.MutableBlockPos pos = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).mutable();

						for (int i = 0; i < 50; i++) {
							BlockState state = level.getBlockState(pos.move(Direction.DOWN));

							if (state.is(CoffeeWood.LEAVES)) {
								leaves.add(pos.immutable());
							} else if (state.is(CoffeeWood.LOG) && !level.getBlockState(pos.below()).is(CoffeeWood.LOG) && !belongsToCafe(level, pos)) {
								Tree tree = look(level, pos.immutable(), broken);
								grounds.merge(level.getBlockState(pos.below()).getBlock().getName().getString(), 1, Integer::sum);

								if (belongs) {
									trees.add(tree);
									count++;
								}
							}
						}
					}

					if (belongs) {
						chunks.merge(count, 1, Integer::sum);
					}
				}
			}

			int all = chunks.values().stream().mapToInt(Integer::intValue).sum();
			int with = all - chunks.getOrDefault(0, 0);
			long alone = leaves.stream().filter(leaf -> BlockPos.betweenClosedStream(leaf.offset(-1, -2, -1), leaf.offset(1, 0, 1)).noneMatch(pos -> level.getBlockState(pos).is(CoffeeWood.LOG))).count();
			System.out.println("PLAYTHROUGH measured: " + trees.size() + " coffee trees in " + all + " chunks of the " + name + ", in " + with + " chunks there are some: " + chunks + ". They stand on " + grounds + ", with "
					+ leaves.size() + " leaves around, " + alone + " of them without a trunk. " + trees.stream().filter(tree -> tree.leaves < 6).count() + " trees have fewer than six. Broken: " + broken);
			check(all >= 30, "Only " + all + " chunks belong to the " + name);
			check(with * 3 >= all && with * 4 <= all * 3, "They are in " + with + " of " + all + " chunks");
			check(alone == 0, alone + " leaves have no trunk");
			check(broken.isEmpty(), "Broken trees: " + broken);
			return trees;
		});
	}

	private static Tree look(ServerLevel level, BlockPos base, List<String> broken) {
		int trunk = 1;

		while (level.getBlockState(base.above(trunk)).is(CoffeeWood.LOG)) {
			trunk++;
		}

		// A bigger tree that grew later may take the room of some of the leaves, as with all trees.
		Predicate<BlockPos> isLeaf = pos -> level.getBlockState(pos).is(BlockTags.LEAVES) || level.getBlockState(pos).is(BlockTags.LOGS);
		int leaves = (int) BlockPos.betweenClosedStream(base.offset(-1, 1, -1), base.offset(1, trunk, 1)).filter(pos -> level.getBlockState(pos).is(CoffeeWood.LEAVES)).count();
		// The chunk beside it may have put a patch of sand there afterwards.
		BlockState ground = level.getBlockState(base.below());
		String problem = trunk < 2 || trunk > 3 ? "a trunk of " + trunk
				: !ground.is(BlockTags.SUBSTRATE_OVERWORLD) && !List.of(Blocks.SAND, Blocks.GRAVEL, Blocks.CLAY).contains(ground.getBlock()) ? "it stands on " + ground
				: !isLeaf.test(base.above(trunk)) ? "no top, but " + level.getBlockState(base.above(trunk))
				: Direction.Plane.HORIZONTAL.stream().anyMatch(side -> !isLeaf.test(base.above().relative(side))) ? "a hole in the crown"
				: !level.getFluidState(base.above()).isEmpty() || Direction.Plane.HORIZONTAL.stream().anyMatch(side -> !level.getFluidState(base.above().relative(side)).isEmpty()) ? "it is in water" : null;

		if (problem != null) {
			broken.add(base.toShortString() + ": " + problem);
		}

		return new Tree(base, trunk, leaves);
	}

	private record View(Vec3 camera, Vec3 target, int trees) {
	}

	private boolean isFree(ServerLevel level, Vec3 camera, Vec3 target, double close) {
		HitResult hit = level.clip(new ClipContext(camera, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player()));
		return hit.getType() == HitResult.Type.MISS || hit.getLocation().closerThan(target, close);
	}

	/** From where most trees can be seen, this far away and this high above them. */
	private View look(List<Tree> trees, double distance, double height) {
		View best = onServer(level -> {
			View view = null;

			for (Tree tree : trees) {
				for (int angle = 0; angle < 360; angle += 30) {
					Vec3 camera = tree.middle().add(new Vec3(0.0, height, distance).yRot((float) Math.toRadians(angle)));

					if (isFree(level, camera, tree.middle(), 1.8) && BlockPos.betweenClosedStream(AABB.ofSize(camera, 2.0, 2.0, 2.0)).allMatch(pos -> level.getBlockState(pos).isAir())) {
						int others = (int) trees.stream().filter(other -> other.base.closerThan(tree.base, 8.0) && isFree(level, camera, other.middle(), 1.8)).count();

						if (view == null || others > view.trees) {
							view = new View(camera, tree.middle(), others);
						}
					}
				}
			}

			return view;
		});
		check(best != null, "Every tree is hidden");
		return best;
	}

	private void photographTrees(String name, List<Tree> trees) {
		noon();

		for (Map.Entry<String, View> view : Map.of("-near", look(trees, 4.5, 1.2), "-eye-to-eye", look(trees, 6.5, 0.4), "-from-above", look(trees, 2.0, 7.0), "-from-far-away", look(trees, 20.0, 8.0)).entrySet()) {
			watch(view.getValue().camera, view.getValue().target);
			photograph(name + view.getKey());
		}
	}

	/** Past as many trees as possible, and through as few other things as possible. */
	private void fly(String name, List<Tree> trees) {
		int length = 36;
		Vec3[] way = onServer(level -> {
			Vec3[] best = null;
			double most = Double.NEGATIVE_INFINITY;

			for (Tree tree : trees) {
				for (int angle = 0; angle < 360; angle += 15) {
					Vec3 ahead = new Vec3(0.0, 0.0, 1.0).yRot((float) Math.toRadians(angle));
					Vec3 side = new Vec3(ahead.z, 0.0, -ahead.x);

					for (double height : new double[] {1.5, 3.0, 5.0}) {
						Vec3 start = tree.middle().add(side.scale(3.5)).add(ahead.scale(-14.0)).add(0.0, height, 0.0);
						double points = 0.0;

						for (int i = 0; i <= length; i++) {
							Vec3 pos = start.add(ahead.scale(i));
							points -= BlockPos.betweenClosedStream(AABB.ofSize(pos, 1.5, 1.5, 1.5)).filter(near -> !level.getBlockState(near).isAir()).count() * 0.6;
						}

						for (Tree other : trees) {
							Vec3 offset = other.middle().subtract(start);
							double far = offset.dot(ahead);
							double aside = Math.abs(offset.dot(side));

							if (far > 6.0 && far < length + 8.0 && aside < 9.0 && aside > 1.5 && Math.abs(offset.y + height) < 8.0 && isFree(level, start.add(ahead.scale(Math.max(0.0, far - 7.0))), other.middle(), 1.8)) {
								points += 4.0;
							}
						}

						if (points > most) {
							most = points;
							best = new Vec3[] {start, start.add(ahead.scale(20.0)).subtract(0.0, 4.0, 0.0)};
						}
					}
				}
			}

			return best;
		});
		watch(way[0], way[1]);
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.getInput().holdKey(options -> options.keyUp);
		film(name + "-flight", 72, 1);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void visitSavanna() {
		BlockPos savanna = find("savanna", biome -> biome.is(Biomes.SAVANNA));
		this.place = onServer(level -> top(level, savanna)).below();
		List<Tree> trees = countTrees("savanna", biome -> biome.is(BiomeTags.IS_SAVANNA));
		photographTrees("coffee-trees-in-a-savanna", trees);
		fly("coffee-trees-in-a-savanna", trees);
	}

	private void visitJungle() {
		find("jungle", biome -> biome.is(Biomes.JUNGLE));
		List<Tree> trees = countTrees("jungle", biome -> biome.is(Biomes.JUNGLE));
		photographTrees("coffee-trees-in-a-jungle", trees);
		fly("coffee-trees-in-a-jungle", trees);
	}

	private void visitOtherJungle(String name, ResourceKey<Biome> key) {
		find(name, biome -> biome.is(key));
		photographTrees("coffee-trees-in-a-" + name.replace(' ', '-'), countTrees(name, biome -> biome.is(key)));
	}

	// A flat site

	/** On top of the ground of the site. */
	private Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(this.place.above()).add(x, y, z);
	}

	private void prepareSite() {
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, this.place.getY() + 20.0, this.place.getZ() + 0.5);
		server(level -> {
			for (BlockPos pos : BlockPos.betweenClosed(this.place.offset(-32, -3, -32), this.place.offset(32, 24, 32))) {
				int y = pos.getY() - this.place.getY();
				level.setBlock(pos, (y > 0 ? Blocks.AIR : y == 0 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		});
		context.waitTicks(40);
		noon();
	}

	private void clear() {
		server(level -> {
			player().closeContainer();
			BlockPos.betweenClosed(this.place.offset(-4, 1, -4), this.place.offset(4, 8, 4)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
			BlockPos.betweenClosed(this.place.offset(-16, 0, -16), this.place.offset(16, 0, 16)).forEach(pos -> level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS));
		});
		context.setScreen(() -> null);
		noon();
	}

	private void plant(BlockPos pos, int seed) {
		server(level -> level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(CoffeeTree.KEY).value().place(level, level.getChunkSource().getGenerator(), RandomSource.create(seed), pos));
	}

	private boolean isThere(BlockPos pos, Block block) {
		return onServer(level -> level.getBlockState(pos).is(block));
	}

	private void grow() {
		clear();
		stand(at(0.0, 0.0, -3.3), at(0.0, 0.0, 0.0), new ItemStack(CoffeeWood.SAPLING), new ItemStack(Items.BONE_MEAL, 64));
		this.frames = 0;
		String clip = "coffee-tree-grows";
		BlockPos sapling = this.place.above();
		roll(clip, 8);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 10);
		check(isThere(sapling, CoffeeWood.SAPLING), "The sapling is not there");
		photographWithHud("coffee-sapling-in-the-ground");
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		roll(clip, 4);

		for (int i = 0; i < 64 && isThere(sapling, CoffeeWood.SAPLING); i++) {
			context.getInput().pressKey(options -> options.keyUse);
			roll(clip, 5);
		}

		check(isThere(sapling, CoffeeWood.LOG), "It did not grow");
		lookAt(at(0.0, 1.8, 0.0));
		context.getInput().holdKey(options -> options.keyDown);
		roll(clip, 14);
		context.getInput().releaseKey(options -> options.keyDown);
		roll(clip, 20);
	}

	/** Saplings with one free block between them all become trees. Each one gets a random tick in every third tick, or it would take half an hour. */
	private void growField() {
		clear();
		List<BlockPos> field = BlockPos.betweenClosedStream(0, 0, 0, 4, 0, 2).map(pos -> this.place.offset(pos.getX() * 2 - 4, 1, pos.getZ() * 2)).toList();
		server(level -> field.forEach(pos -> level.setBlockAndUpdate(pos, CoffeeWood.SAPLING.defaultBlockState())));
		watch(at(0.0, 4.6, -5.4), at(0.0, 0.8, 1.0));
		photograph("coffee-saplings-in-a-field");
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;
		String clip = "coffee-trees-growing-in-a-field";
		roll(clip, 10);

		for (int i = 0; i < 100 && field.stream().anyMatch(pos -> isThere(pos, CoffeeWood.SAPLING)); i++) {
			server(level -> field.stream().filter(pos -> level.getBlockState(pos).is(CoffeeWood.SAPLING)).forEach(pos -> level.getBlockState(pos).randomTick(level, pos, level.getRandom())));
			roll(clip, 3);
		}

		roll(clip, 20);
		context.getInput().pressKey(InputConstants.KEY_F1);
		photograph("coffee-trees-in-a-field");
		check(field.stream().allMatch(pos -> isThere(pos, CoffeeWood.LOG)), "These did not grow: " + field.stream().filter(pos -> !isThere(pos, CoffeeWood.LOG)).toList());
		server(level -> BlockPos.betweenClosed(this.place.offset(-7, 1, -3), this.place.offset(7, 6, 7)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)));
	}

	/** Until it is gone. */
	private void mine(String clip, BlockPos pos) {
		lookAt(Vec3.atCenterOf(pos));
		roll(clip, 2);
		context.getInput().holdKey(options -> options.keyAttack);

		for (int i = 0; i < 80 && onServer(level -> !level.getBlockState(pos).isAir()); i++) {
			roll(clip, 1);
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		roll(clip, 4);
		check(isThere(pos, Blocks.AIR), "It could not be mined");
	}

	private void fell() {
		clear();
		BlockPos base = this.place.above();

		// One with a trunk of two, whose upper log can be reached through one hole.
		for (int seed = 0; !isThere(base.above(), CoffeeWood.LOG) || isThere(base.above(2), CoffeeWood.LOG); seed++) {
			clear();
			plant(base, seed);
		}

		int leaves = onServer(level -> (int) BlockPos.betweenClosedStream(base.offset(-2, 0, -2), base.offset(2, 4, 2)).filter(pos -> level.getBlockState(pos).is(CoffeeWood.LEAVES)).count());
		stand(at(0.0, 0.0, -3.2), at(0.0, 1.5, -1.0), ItemStack.EMPTY, new ItemStack(Items.IRON_AXE));
		this.frames = 0;
		String clip = "coffee-tree-felling";
		// Until the sparks of the bone meal are gone.
		context.waitTicks(40);
		roll(clip, 8);
		mine(clip, base.above().north());
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		roll(clip, 4);
		mine(clip, base.above());
		mine(clip, base);
		lookAt(at(0.0, 1.2, 0.0));
		// Within three seconds instead of a minute.
		command("gamerule random_tick_speed 400");

		for (int i = 0; i < 60 && onServer(level -> BlockPos.betweenClosedStream(base.offset(-2, 0, -2), base.offset(2, 4, 2)).anyMatch(pos -> !level.getBlockState(pos).isAir())); i++) {
			roll(clip, 1);
		}

		command("gamerule random_tick_speed 3");
		context.getInput().holdKey(options -> options.keyUp);
		roll(clip, 16);
		context.getInput().releaseKey(options -> options.keyUp);
		roll(clip, 6);
		context.waitTicks(40);
		check(onServer(level -> BlockPos.betweenClosedStream(base.offset(-2, 0, -2), base.offset(2, 4, 2)).allMatch(pos -> level.getBlockState(pos).isAir())), "Leaves are left");
		Map<String, Integer> found = onServer(level -> {
			Map<String, Integer> items = new HashMap<>();
			level.getEntitiesOfClass(ItemEntity.class, player().getBoundingBox().inflate(12.0)).forEach(item -> items.merge(item.getItem().getItem().toString(), item.getItem().getCount(), Integer::sum));
			player().getInventory().forEach(stack -> items.merge(stack.getItem().toString(), stack.getCount(), Integer::sum));
			return items;
		});
		System.out.println("PLAYTHROUGH measured: a tree with " + leaves + " leaves left " + found);
		check(found.getOrDefault(BERRIES.toString(), 0) >= leaves && found.getOrDefault(CoffeeWood.LOG.asItem().toString(), 0) == 2, "It left " + found);
	}

	private void compareSizes() {
		clear();

		for (int i = 0; i < 8; i++) {
			plant(this.place.offset(i % 4 * 5 - 7, 1, 8 + i / 4 * 6), i * 31 + 5);
		}

		watch(at(0.5, 4.5, -1.0), at(0.5, 1.5, 10.0));
		photograph("coffee-trees-of-all-sizes");
		watch(at(0.5, 14.0, 4.0), at(0.5, 1.5, 11.0));
		photograph("coffee-trees-of-all-sizes-from-above");
		watch(at(0.5, 5.0, -24.0), at(0.5, 2.0, 10.0));
		photograph("coffee-trees-of-all-sizes-from-far-away");

		// Beside the trees and bushes that they could be mistaken for.
		clear();
		server(level -> {
			BlockPos.betweenClosed(this.place.offset(-12, 1, 5), this.place.offset(14, 9, 17)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));

			for (int i = 0; i < 9; i++) {
				level.setBlock(this.place.offset(5 + i % 3, 1 + i / 3, 8), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS);
				level.setBlock(this.place.offset(-3 + i % 3, 1 + i / 3, 8), CoffeeWood.LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS);
				level.setBlock(this.place.offset(1 + i % 3, 1 + i / 3, 8), Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS);
			}

			level.setBlock(this.place.offset(-5, 1, 7), Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3), Block.UPDATE_CLIENTS);
		});
		plant(this.place.offset(-8, 1, 8), 77);
		watch(at(-0.5, 2.6, 1.0), at(-0.5, 1.8, 8.0));
		photograph("coffee-tree-and-other-leaves");
		server(level -> BlockPos.betweenClosed(this.place.offset(-12, 1, 5), this.place.offset(14, 9, 17)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
	}

	/** In the fast graphics preset the game fills the holes of all leaves. */
	private void turnOffCutoutLeaves() {
		clear();
		plant(this.place.offset(-2, 1, 3), 77);
		server(level -> BlockPos.betweenClosed(this.place.offset(2, 1, 3), this.place.offset(3, 2, 4)).forEach(pos -> level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS)));
		watch(at(0.3, 2.6, -2.2), at(0.3, 1.7, 3.0));
		photograph("coffee-tree-with-cutout-leaves");
		context.runOnClient(client -> client.options.cutoutLeaves().set(false));
		context.waitTicks(20);
		photograph("coffee-tree-without-cutout-leaves");
		context.runOnClient(client -> client.options.cutoutLeaves().set(true));
		context.waitTicks(20);
		System.out.println("PLAYTHROUGH measured: holes are filled: oak " + ModelBlockRenderer.forceOpaque(false, Blocks.OAK_LEAVES.defaultBlockState()) + ", coffee " + ModelBlockRenderer.forceOpaque(false, CoffeeWood.LEAVES.defaultBlockState()));
		check(ModelBlockRenderer.forceOpaque(false, Blocks.OAK_LEAVES.defaultBlockState()), "The game does not fill the holes of oak leaves");
		check(!ModelBlockRenderer.forceOpaque(false, CoffeeWood.LEAVES.defaultBlockState()), "The holes of the twigs are filled");
	}

	private static final List<Item> ITEMS = List.of(CoffeeWood.LOG.asItem(), CoffeeWood.WOOD.asItem(), CoffeeWood.STRIPPED_LOG.asItem(), CoffeeWood.STRIPPED_WOOD.asItem(), CoffeeWood.PLANKS.asItem(), CoffeeWood.STAIRS.asItem(),
			CoffeeWood.SLAB.asItem(), CoffeeWood.FENCE.asItem(), CoffeeWood.FENCE_GATE.asItem(), CoffeeWood.DOOR.asItem(), CoffeeWood.TRAPDOOR.asItem(), CoffeeWood.PRESSURE_PLATE.asItem(), CoffeeWood.BUTTON.asItem(), CoffeeWood.SHELF.asItem(),
			CoffeeWood.SIGN.asItem(), CoffeeWood.HANGING_SIGN.asItem(), CoffeeWood.BOAT_ITEM, CoffeeWood.CHEST_BOAT_ITEM, CoffeeWood.LEAVES.asItem(), CoffeeWood.SAPLING.asItem(), BERRIES, Items.OAK_SIGN, Items.OAK_HANGING_SIGN, Items.OAK_BOAT, Items.OAK_CHEST_BOAT,
			Items.OAK_LEAVES, Items.OAK_SAPLING);

	private void photographItems() {
		clear();
		stand(at(0.0, 0.0, 0.0), at(0.0, 1.0, 4.0));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < ITEMS.size(); i++) {
				container.setItem(i, new ItemStack(ITEMS.get(i)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Coffee wood")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("coffee-tree-items");
		context.setScreen(() -> null);
		context.waitTicks(3);

		for (Item item : List.of(CoffeeWood.LOG.asItem(), CoffeeWood.LEAVES.asItem(), CoffeeWood.SAPLING.asItem())) {
			clear();
			stand(at(0.0, 0.0, 0.0), at(0.0, 1.3, 4.0), new ItemStack(item));
			context.waitTicks(10);
			photographWithHud("coffee-tree-holding-" + BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', '-'));
		}
	}

	private void compareWoods() {
		clear();
		server(level -> {
			List<String> woods = List.of("minecraft:acacia", "minecraft:mangrove", "minecraft:jungle", "quality_of_life:coffee", "minecraft:cherry", "minecraft:poplar", "minecraft:oak", "minecraft:spruce", "minecraft:dark_oak");

			for (int i = 0; i < woods.size(); i++) {
				put(level, i - 4, 1, 4, woods.get(i) + "_log");
				put(level, i - 4, 2, 4, woods.get(i) + "_planks");
				put(level, i - 4, 3, 4, woods.get(i) + "_planks");
				put(level, i - 4, 4, 4, woods.get(i).replace(":", ":stripped_") + "_log");
			}

			// Four looks each, in no order.
			for (int i = 0; i < 24; i++) {
				put(level, i % 6 - 10, 1 + i / 6, 7, "coffee_planks");
				put(level, i % 6 + 5, 1 + i / 6, 7, "coffee_log");
			}
		});
		watch(at(0.0, 2.6, -2.5), at(0.0, 1.9, 4.0));
		photograph("coffee-wood-and-other-woods");
		watch(at(-7.5, 2.6, 2.0), at(-7.5, 1.9, 7.0));
		photograph("coffee-planks-as-a-wall");
		watch(at(7.5, 2.6, 2.0), at(7.5, 1.9, 7.0));
		photograph("coffee-logs-as-a-wall");
		server(level -> BlockPos.betweenClosed(this.place.offset(-12, 1, 4), this.place.offset(12, 9, 7)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
	}

	/** One, two and three side by side, of coffee wood and of cherry wood below. */
	private void powerShelves() {
		clear();
		List<Integer> places = List.of(-4, -2, -1, 1, 2, 3);
		server(level -> {
			BlockPos.betweenClosed(-5, 1, 5, 4, 4, 5).forEach(pos -> put(level, pos.getX(), pos.getY(), pos.getZ(), "smooth_stone"));

			for (int x : places) {
				put(level, x, 3, 4, "coffee_shelf[facing=north]");
				put(level, x, 1, 4, "cherry_shelf[facing=north]");
			}

			for (int x : places) {
				put(level, x, 3, 5, "redstone_block");
				put(level, x, 1, 5, "redstone_block");
			}
		});
		context.waitTicks(10);
		List<BlockState> shelves = onServer(level -> places.stream().map(x -> level.getBlockState(this.place.offset(x, 3, 4))).toList());
		check(shelves.stream().allMatch(shelf -> shelf.getValue(ShelfBlock.POWERED)) && shelves.get(4).getValue(ShelfBlock.SIDE_CHAIN_PART) == SideChainPart.CENTER, "They are " + shelves);
		watch(at(-0.5, 2.6, -1.5), at(-0.5, 2.5, 4.0));
		photograph("coffee-shelves-with-a-signal");
		watch(at(2.0, 3.6, 1.6), at(2.0, 3.5, 4.0));
		photograph("coffee-shelves-with-a-signal-near");
		server(level -> BlockPos.betweenClosed(this.place.offset(-5, 1, 4), this.place.offset(4, 4, 5)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)));
	}

	/** Closed below, closed above, and open. In front those of coffee wood, behind them those of cherry wood. */
	private void compareTrapdoors() {
		clear();
		server(level -> {
			for (int i = 0; i < 2; i++) {
				String wood = i == 0 ? "coffee" : "cherry";
				put(level, -3, 1 + i * 2, 2 + i, wood + "_trapdoor[facing=north,half=bottom]");
				put(level, -1, 1 + i * 2, 2 + i, wood + "_trapdoor[facing=north,half=top]");
				put(level, 1, 1 + i * 2, 2 + i, wood + "_trapdoor[facing=north,open=true]");
				put(level, 3, 1 + i * 2, 2 + i, wood + "_trapdoor[facing=east,open=true]");
			}
		});
		watch(at(0.0, 2.4, -1.5), at(0.0, 2.1, 2.0));
		photograph("coffee-trapdoors");
		watch(at(-4.6, 2.2, 0.2), at(-2.0, 1.5, 2.3));
		photograph("coffee-trapdoors-closed-near");
		watch(at(2.6, 2.1, 0.4), at(1.9, 1.5, 2.2));
		photograph("coffee-trapdoors-open-near");
	}

	// Building

	private void put(ServerLevel level, int x, int y, int z, String state) {
		try {
			String id = state.contains(":") ? state : (state.matches("(stripped_|potted_)?coffee.*") ? "quality_of_life:" : "minecraft:") + state;
			level.setBlockAndUpdate(this.place.offset(x, y, z), BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, id, false).blockState());
		} catch (CommandSyntaxException problem) {
			throw new AssertionError(state, problem);
		}
	}

	/** Signs as a player puts them up: with the keys, and with the screen for the text. */
	private void writeSigns() {
		clear();
		server(level -> {
			put(level, 1, 1, 2, "coffee_planks");
			put(level, 1, 2, 2, "coffee_planks");
			put(level, 1, 3, 2, "coffee_planks");
			put(level, 0, 3, 2, "coffee_planks");
			put(level, -1, 3, 2, "coffee_planks");
		});
		stand(at(-0.3, 0.0, -1.2), at(-1.0, 0.0, 1.0), new ItemStack(CoffeeWood.SIGN), new ItemStack(CoffeeWood.HANGING_SIGN));
		write("coffee-sign", "Coffee trees", "this way");
		check(isThere(this.place.offset(-1, 1, 1), CoffeeWood.SIGN), "There is no sign");
		lookAt(at(-0.4, 1.99, 2.0));
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.waitTicks(3);
		write("coffee-hanging-sign", "Coffee", "house");
		check(onServer(level -> BlockPos.betweenClosedStream(this.place.offset(-2, 1, 0), this.place.offset(2, 3, 3)).anyMatch(pos -> level.getBlockState(pos).is(CoffeeWood.HANGING_SIGN))), "There is no hanging sign");
		photograph("coffee-signs-of-a-player");
		clear();
	}

	private void write(String picture, String... lines) {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitFor(client -> client.gui.screen() instanceof AbstractSignEditScreen);

		for (String line : lines) {
			context.getInput().typeChars(line);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
		}

		context.waitTicks(5);
		photographWithHud(picture + "-edit-screen");
		context.setScreen(() -> null);
		context.waitTicks(10);
	}

	private void text(ServerLevel level, int x, int y, int z, String... lines) {
		List<Component> text = new ArrayList<>();

		for (int i = 0; i < SignText.LINES; i++) {
			text.add(Component.literal(i < lines.length ? lines[i] : ""));
		}

		((SignBlockEntity) level.getBlockEntity(this.place.offset(x, y, z))).setText(new SignText(text, text, DyeColor.BLACK, false), SignTextSlot.FRONT);
	}

	/** Small, with every block of the set. Its front looks north. */
	private void build() {
		clear();
		server(level -> {
			for (int x = 0; x <= 6; x++) {
				for (int z = 0; z <= 5; z++) {
					boolean corner = (x == 0 || x == 6) && (z == 0 || z == 5);
					boolean wall = x == 0 || x == 6 || z == 0 || z == 5;
					put(level, x, 0, z, "coffee_planks");

					for (int y = 1; y <= 3; y++) {
						put(level, x, y, z, corner ? "coffee_log" : wall ? "coffee_planks" : "air");
					}

					if (wall) {
						put(level, x, 4, z, x == 0 || x == 6 ? "stripped_coffee_log[axis=z]" : "stripped_coffee_log[axis=x]");
					}
				}
			}

			for (int x = -1; x <= 7; x++) {
				for (int i = 0; i < 3; i++) {
					put(level, x, 4 + i, -1 + i, "coffee_stairs[facing=south]");
					put(level, x, 4 + i, 6 - i, "coffee_stairs[facing=north]");
				}

				put(level, x, 7, 2, "coffee_slab");
				put(level, x, 7, 3, "coffee_slab");
			}

			for (int x : new int[] {0, 6}) {
				for (int z = 1; z <= 4; z++) {
					put(level, x, 5, z, "coffee_wood");
				}

				put(level, x, 6, 2, "stripped_coffee_wood");
				put(level, x, 6, 3, "stripped_coffee_wood");
			}

			for (int x : new int[] {1, 5}) {
				put(level, x, 2, 0, "glass_pane[east=true,west=true]");
				put(level, x, 2, 5, "glass_pane[east=true,west=true]");
			}

			for (int z : new int[] {2, 3}) {
				put(level, 0, 2, z, "glass_pane[north=true,south=true]");
				put(level, 6, 2, z, "glass_pane[north=true,south=true]");
			}

			put(level, 3, 1, 0, "coffee_door[facing=south,half=lower,hinge=left]");
			put(level, 3, 2, 0, "coffee_door[facing=south,half=upper,hinge=left]");
			put(level, 3, 1, -1, "coffee_pressure_plate");
			put(level, 4, 2, -1, "coffee_button[face=wall,facing=north]");
			put(level, 2, 2, -1, "coffee_wall_sign[facing=north]");
			text(level, 2, 2, -1, "Coffee", "house");
			put(level, 0, 2, -1, "coffee_trapdoor[facing=north,open=true,half=bottom]");
			put(level, 6, 2, -1, "coffee_trapdoor[facing=north,open=true,half=bottom]");
			put(level, 5, 1, -1, "coffee_slab[type=top]");
			put(level, 5, 2, -1, "potted_coffee_sapling");
			put(level, 1, 1, -1, "coffee_trapdoor[facing=north,half=top]");

			// The garden
			for (int x = -2; x <= 8; x++) {
				put(level, x, 1, -6, x == 3 ? "coffee_fence_gate[facing=south]" : "coffee_fence");
			}

			for (int z = -5; z <= 0; z++) {
				put(level, -2, 1, z, "coffee_fence");
				put(level, 8, 1, z, "coffee_fence");
			}

			put(level, 5, 1, -7, "coffee_sign[rotation=7]");
			text(level, 5, 1, -7, "Fresh coffee", "every day");
			put(level, 1, 2, -6, "coffee_fence");
			put(level, 1, 3, -6, "coffee_fence");
			put(level, 0, 3, -6, "coffee_fence");
			put(level, 0, 2, -6, "coffee_hanging_sign[rotation=8,attached=true]");
			text(level, 0, 2, -6, "Open");
			put(level, 7, 3, 1, "coffee_wall_hanging_sign[facing=north]");
			text(level, 7, 3, 1, "Firewood");
			put(level, 9, 1, 3, "coffee_log[axis=z]");
			put(level, 9, 1, 4, "coffee_log[axis=z]");
			put(level, 8, 1, 3, "coffee_log[axis=z]");
			put(level, 8, 1, 4, "coffee_log[axis=z]");
			put(level, 8, 2, 3, "stripped_coffee_log[axis=z]");

			// Inside
			for (int x = 2; x <= 4; x++) {
				put(level, x, 2, 4, "coffee_shelf[facing=north]");
			}

			put(level, 1, 1, 4, "barrel[facing=up]");
			put(level, 5, 1, 4, "crafting_table");
			put(level, 3, 3, 2, "lantern[hanging=true]");
			put(level, 3, 4, 2, "coffee_fence");
			put(level, 3, 5, 2, "coffee_fence");
			put(level, 1, 1, 1, "coffee_stairs[facing=west]");
			put(level, 1, 1, 2, "coffee_fence");
			put(level, 1, 2, 2, "coffee_pressure_plate");
			BlockPos.betweenClosed(this.place.offset(-2, 1, -7), this.place.offset(9, 7, 6)).forEach(pos -> {
				BlockState state = level.getBlockState(pos);
				level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			});

			List<Item> things = List.of(Coffee.PAN.asItem(), BERRIES, Coffee.BEANS.get(Roast.DARK), Coffee.DRINKS.get(Roast.LIGHT), Coffee.DRINKS.get(Roast.DARK), CoffeeWood.SAPLING.asItem(), CoffeeWood.LOG.asItem(), Items.CLOCK, CoffeeWood.BOAT_ITEM);

			for (int i = 0; i < 9; i++) {
				((ShelfBlockEntity) level.getBlockEntity(this.place.offset(2 + i / 3, 2, 4))).setItem(i % 3, new ItemStack(things.get(i)));
			}
		});
		plant(this.place.offset(-4, 1, 2), 12);
		plant(this.place.offset(12, 1, -2), 40);
		noon();
		watch(at(3.0, 2.6, -12.0), at(3.0, 2.4, 0.0));
		photograph("coffee-house-front");
		watch(at(13.0, 5.5, -11.0), at(3.0, 2.0, 1.0));
		photograph("coffee-house-from-the-right");
		watch(at(-7.0, 6.5, -10.0), at(3.0, 2.0, 1.0));
		photograph("coffee-house-from-the-left");
		watch(at(3.0, 2.0, -4.0), at(3.0, 1.9, 0.0));
		photograph("coffee-house-door");
		watch(at(2.2, 2.3, -9.3), at(2.2, 2.0, -6.0));
		photograph("coffee-house-signs");
		watch(at(9.5, 2.9, -2.2), at(7.5, 2.0, 2.0));
		photograph("coffee-house-sign-on-the-wall");
		watch(at(1.6, 1.8, 1.3), at(3.6, 1.6, 4.0));
		photograph("coffee-house-inside");
		watch(at(3.0, 1.9, 2.6), at(3.0, 1.9, 4.0));
		photograph("coffee-house-shelves");
		watch(at(3.0, 12.0, -6.0), at(3.0, 5.0, 2.0));
		photograph("coffee-house-roof");
	}

	private boolean isOpen(int x, int y, int z) {
		return onServer(level -> {
			BlockState state = level.getBlockState(this.place.offset(x, y, z));
			return state.hasProperty(DoorBlock.OPEN) ? state.getValue(DoorBlock.OPEN) : state.getValue(TrapDoorBlock.OPEN);
		});
	}

	private void openDoor() {
		noon();
		stand(at(2.7, 0.0, -3.2), at(3.0, 1.2, -0.3));
		this.frames = 0;
		String clip = "coffee-house-opening-door-and-trapdoor";
		roll(clip, 8);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);
		check(isOpen(3, 1, 0), "The door is shut");
		lookAt(at(3.43, 1.2, 0.0));
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);
		check(!isOpen(3, 1, 0), "The door is open");
		lookAt(at(1.0, 0.95, -1.2));
		roll(clip, 6);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);
		check(isOpen(1, 1, -1), "The trapdoor is shut");
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);

		// Over the pressure plate, which opens the door, and in.
		lookAt(at(3.0, 1.2, 2.0));
		context.getInput().holdKey(options -> options.keyUp);
		roll(clip, 26);
		context.getInput().releaseKey(options -> options.keyUp);
		roll(clip, 8);
		check(onServer(level -> player().getZ() > this.place.getZ() + 1.0), "They did not get in");
	}

	private void row() {
		server(level -> {
			for (BlockPos pos : BlockPos.betweenClosed(this.place.offset(-18, -1, 10), this.place.offset(18, 0, 24))) {
				level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		});
		context.waitTicks(20);
		noon();
		stand(at(0.0, 0.0, 9.2), at(-1.1, -0.1, 11.2), new ItemStack(CoffeeWood.BOAT_ITEM), new ItemStack(CoffeeWood.CHEST_BOAT_ITEM));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		lookAt(at(1.1, -0.1, 11.2));
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(20);
		List<AbstractBoat> boats = onServer(level -> level.getEntitiesOfClass(AbstractBoat.class, player().getBoundingBox().inflate(10.0)));
		check(boats.size() == 2, "There are " + boats);
		watch(at(0.2, 2.0, 7.8), at(0.0, 0.0, 11.2));
		photograph("coffee-boats-on-water");
		watch(at(-4.5, 1.2, 12.0), at(0.0, 0.0, 11.2));
		photograph("coffee-boats-from-the-side");
		watch(at(0.0, 4.5, 10.7), at(0.0, 0.0, 11.2));
		photograph("coffee-boats-from-above");

		stand(at(-0.6, 0.0, 9.2), at(-1.1, 0.2, 11.2));
		context.getInput().pressKey(options -> options.keyHotbarSlots[4]);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		check(onServer(level -> player().getVehicle() instanceof AbstractBoat), "They are not in the boat");
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		film("coffee-boat-rowing", 50, 1);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		server(level -> player().stopRiding());
		context.waitTicks(5);
	}
}
