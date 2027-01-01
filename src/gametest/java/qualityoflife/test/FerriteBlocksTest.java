package qualityoflife.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteBlocks;
import qualityoflife.ferrite.FerriteBlocks.Shapes;
import qualityoflife.katana.Katanas;

/** The ferrite blocks for building have to do everything that the stones of the game do. */
public class FerriteBlocksTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final List<Shapes> SHAPES = List.of(FerriteBlocks.SHAPES, FerriteBlocks.POLISHED_SHAPES, FerriteBlocks.BRICK_SHAPES, FerriteBlocks.TILE_SHAPES);
	private static final List<Block> CUBES = List.of(FerriteBlocks.POLISHED, FerriteBlocks.BRICKS, FerriteBlocks.CRACKED_BRICKS, FerriteBlocks.TILES, FerriteBlocks.CHISELED, FerriteBlocks.PILLAR, FerriteBlocks.IRONBOUND);
	static final List<Block> ALL = Stream.of(CUBES.stream(), SHAPES.stream().flatMap(shapes -> Stream.of(shapes.stairs(), shapes.slab(), shapes.wall())), Stream.of(FerriteBlocks.PRESSURE_PLATE, FerriteBlocks.BUTTON)).flatMap(blocks -> blocks).toList();
	/** Names of blocks of the game with the same kinds of files, in the order in which they are looked for. */
	private static final Map<String, String> NAMES = new TreeMap<>(Map.ofEntries(
			Map.entry("1 cracked_deepslate_bricks", "cracked_ferrite_bricks"),
			Map.entry("2 chiseled_deepslate", "chiseled_ferrite"),
			Map.entry("3 deepslate_tile", "ferrite_tile"),
			Map.entry("4 polished_blackstone", "polished_ferrite"),
			Map.entry("5 quartz_pillar", "ferrite_pillar"),
			Map.entry("6 tuff", "ferrite")));

	private static String id(Block block) {
		return BuiltInRegistries.BLOCK.getKey(block).getPath();
	}

	/** In the words of this mod. */
	private static String translate(String text) {
		for (Map.Entry<String, String> name : NAMES.entrySet()) {
			text = text.replace(name.getKey().substring(2), name.getValue());
		}

		return text.replace("ferrite_pillar_side", "ferrite_pillar").replaceAll("minecraft:([a-z_/]*ferrite)", "quality_of_life:$1");
	}

	/** The block of the game that does the same. */
	private static Block twin(Block block) {
		return block instanceof StairBlock ? Blocks.TUFF_STAIRS : block instanceof SlabBlock ? Blocks.TUFF_SLAB : block instanceof WallBlock ? Blocks.TUFF_WALL
				: block == FerriteBlocks.PILLAR ? Blocks.QUARTZ_PILLAR : block == FerriteBlocks.BUTTON ? Blocks.POLISHED_BLACKSTONE_BUTTON
				: block == FerriteBlocks.PRESSURE_PLATE ? Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE : Blocks.TUFF;
	}

	private static void finish(GameTestHelper helper, Collection<String> problems) {
		helper.assertTrue(problems.isEmpty(), String.join("\n", problems));
		helper.succeed();
	}

	private static void clear(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		CoffeeTest.clearItems(helper);
	}

	// Files

	/** Models, block states, items and loot tables are those of the same blocks of the game, with other pictures. */
	@GameTest
	public void hasEveryFile(GameTestHelper helper) throws IOException {
		List<String> problems = new ArrayList<>();
		int compared = 0;

		for (Block block : ALL) {
			for (String file : List.of("assets/%s/blockstates/%s.json", "assets/%s/items/%s.json", "data/%s/loot_table/blocks/%s.json")) {
				if (find(file.formatted(QualityOfLife.MOD_ID, id(block))) == null) {
					problems.add("There is no " + file.formatted(QualityOfLife.MOD_ID, id(block)));
				}
			}
		}

		for (Path root : FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getRootPaths()) {
			for (String folder : List.of("assets/%s/blockstates", "assets/%s/items", "assets/%s/models/block", "data/%s/loot_table/blocks")) {
				if (!Files.exists(root.resolve(folder.formatted("minecraft")))) {
					continue;
				}

				try (Stream<Path> files = Files.list(root.resolve(folder.formatted("minecraft")))) {
					for (Path file : (Iterable<Path>) files::iterator) {
						String name = translate(file.getFileName().toString());
						Path ours = find(folder.formatted(QualityOfLife.MOD_ID) + "/" + name);

						// Chiseled tuff has another picture on top, chiseled ferrite is like chiseled deepslate.
						if (!name.contains("ferrite") || name.equals("ferrite.json") || file.getFileName().toString().startsWith("chiseled_tuff")) {
							continue;
						}

						if (ours == null) {
							// Of all these the mod has something else, or nothing on purpose.
							if (!name.matches(".*(chiseled_ferrite_bricks|ferrite_bricks?_from|cracked_ferrite_tiles|polished_ferrite_bricks?|chiseled_polished_ferrite).*")) {
								problems.add("There is no " + folder.formatted(QualityOfLife.MOD_ID) + "/" + name);
							}

							continue;
						}

						compare(name, JsonParser.parseString(translate(Files.readString(file))), straighten(name, JsonParser.parseString(Files.readString(ours))), problems);
						compared++;
					}
				}
			}
		}

		System.out.println("FERRITE compared " + compared + " files with those of the game");
		helper.assertTrue(compared > 100, "Only " + compared + " files of the game were found");
		finish(helper, problems);
	}

	private static Path find(String file) {
		return FabricLoader.getInstance().getModContainer(QualityOfLife.MOD_ID).orElseThrow().findPath(file).orElse(null);
	}

	/** What is different on purpose: the tops of stairs of tiles turn with the stairs, and double slabs of plain ferrite have the four looks of ferrite. */
	private static JsonElement straighten(String name, JsonElement json) {
		if (name.equals("ferrite_tile_stairs.json") && json.getAsJsonObject().has("variants")) {
			json.getAsJsonObject().getAsJsonObject("variants").entrySet().forEach(variant -> {
				JsonObject look = variant.getValue().getAsJsonObject();

				if (variant.getKey().contains("half=bottom")) {
					if (look.has("y")) {
						look.addProperty("uvlock", true);
					}
				} else {
					look.addProperty("model", look.get("model").getAsString().replace("_upside_down", ""));
				}
			});
		} else if (name.startsWith("ferrite_tile_stairs") && json.getAsJsonObject().has("textures")) {
			json.getAsJsonObject().getAsJsonObject("textures").addProperty("top", "quality_of_life:block/ferrite_tiles");
		} else if (name.equals("ferrite_slab.json") && json.getAsJsonObject().has("variants")) {
			JsonObject variants = json.getAsJsonObject().getAsJsonObject("variants");
			variants.add("type=double", variants.getAsJsonArray("type=double").get(0));
		}

		return json;
	}

	private static void compare(String where, JsonElement expected, JsonElement found, List<String> problems) {
		if (expected instanceof JsonObject object && found instanceof JsonObject other) {
			TreeSet<String> keys = new TreeSet<>(object.keySet());
			keys.addAll(other.keySet());
			keys.forEach(key -> {
				if (!object.has(key) || !other.has(key)) {
					problems.add(where + ": " + key + " should be " + object.get(key) + " and is " + other.get(key));
				} else {
					compare(where + "/" + key, object.get(key), other.get(key), problems);
				}
			});
		} else if (expected instanceof JsonArray array && found instanceof JsonArray other && array.size() == other.size()) {
			for (int i = 0; i < array.size(); i++) {
				compare(where + "/" + i, array.get(i), other.get(i), problems);
			}
		} else if (!expected.equals(found)) {
			problems.add(where + " should be " + expected + " and is " + found);
		}
	}

	/** Every picture that a model names is there, every model that a block names, and nothing lies around that nobody uses. */
	@GameTest
	public void hasEveryPicture(GameTestHelper helper) throws IOException {
		List<String> problems = new ArrayList<>();
		Set<String> models = new TreeSet<>();
		Set<String> pictures = new TreeSet<>();

		for (Block block : ALL) {
			for (String file : List.of("blockstates/", "items/")) {
				collect(JsonParser.parseString(Files.readString(find("assets/quality_of_life/" + file + id(block) + ".json"))), "model", models);
			}
		}

		for (String model : models) {
			Path file = find("assets/quality_of_life/models/" + model + ".json");

			if (file == null) {
				problems.add("There is no model " + model);
			} else {
				JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("textures").entrySet().forEach(texture -> pictures.add(texture.getValue().getAsString().replace("quality_of_life:", "")));
			}
		}

		pictures.stream().filter(picture -> find("assets/quality_of_life/textures/" + picture + ".png") == null).forEach(picture -> problems.add("There is no picture " + picture));

		for (Map.Entry<String, Set<String>> kind : Map.of("models/block", models, "textures/block", pictures).entrySet()) {
			try (Stream<Path> files = Files.list(find("assets/quality_of_life/" + kind.getKey()))) {
				files.map(file -> "block/" + file.getFileName().toString().replaceAll("\\..*", "")).filter(name -> name.contains("ferrite") && !name.matches("block/(ferrite|ferrite_mirrored|iron_ferrite|pan_.*)") && !kind.getValue().contains(name))
						.forEach(name -> problems.add("Nobody uses " + kind.getKey() + " " + name));
			}
		}

		System.out.println("FERRITE has " + models.size() + " models and " + pictures.size() + " pictures");
		finish(helper, problems);
	}

	private static void collect(JsonElement json, String key, Set<String> found) {
		if (json instanceof JsonObject object) {
			object.entrySet().forEach(entry -> {
				if (entry.getKey().equals(key) && entry.getValue().isJsonPrimitive()) {
					found.add(entry.getValue().getAsString().replace("quality_of_life:", ""));
				} else {
					collect(entry.getValue(), key, found);
				}
			});
		} else if (json instanceof JsonArray array) {
			array.forEach(element -> collect(element, key, found));
		}
	}

	// Kinds and tags

	/** Strength, tool, sound and light are those of ferrite, and everything that depends on the shape is as in the game. */
	@GameTest
	public void behavesLikeTheGame(GameTestHelper helper) {
		List<String> problems = new ArrayList<>();

		for (Block block : ALL) {
			Block twin = twin(block);
			boolean small = block == FerriteBlocks.BUTTON || block == FerriteBlocks.PRESSURE_PLATE;
			List<BlockState> states = block.getStateDefinition().getPossibleStates();
			helper.assertTrue(states.size() == twin.getStateDefinition().getPossibleStates().size(), block + " has " + states.size() + " states");

			for (int i = 0; i < states.size(); i++) {
				BlockState state = states.get(i);
				BlockState other = twin.getStateDefinition().getPossibleStates().get(i);
				Block rock = small ? twin : Ferrite.FERRITE;
				String strength = strength(helper, state);

				if (!strength.equals(strength(helper, rock.defaultBlockState())) || state.getSoundType() != Ferrite.FERRITE.defaultBlockState().getSoundType()) {
					problems.add(state + " is " + strength + " with the sound " + state.getSoundType().getBreakSound().location());
				}

				if (!shape(helper, state).equals(shape(helper, other))) {
					problems.add(state + " is " + shape(helper, state) + " instead of " + shape(helper, other));
				}
			}

			String name = block.getName().getString();

			if (name.contains("quality_of_life") || !name.toLowerCase().replace(' ', '_').equals(id(block))) {
				problems.add(block + " is called " + name);
			}
		}

		finish(helper, problems);
	}

	private static String strength(GameTestHelper helper, BlockState state) {
		return "hardness " + state.getDestroySpeed(helper.getLevel(), helper.absolutePos(PLACE)) + ", resistance " + state.getBlock().getExplosionResistance() + ", tool " + state.requiresCorrectToolForDrops()
				+ ", lava " + state.ignitedByLava() + ", instrument " + state.instrument() + ", friction " + state.getBlock().getFriction() + ", light " + state.getLightEmission();
	}

	private static String shape(GameTestHelper helper, BlockState state) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		return "class " + state.getBlock().getClass().getSimpleName() + ", outline " + state.getShape(level, pos).toAabbs() + ", collision " + state.getCollisionShape(level, pos).toAabbs() + ", solid " + state.isSolidRender() + " " + state.isSolid()
				+ " " + state.canOcclude() + ", dampening " + state.getLightDampening() + ", pushed " + state.getPistonPushReaction() + ", walk " + state.isPathfindable(PathComputationType.LAND) + ", fluid " + state.getFluidState().getType()
				+ ", conductor " + state.isRedstoneConductor(level, pos) + ", spawn " + state.isValidSpawn(level, pos, EntityTypes.ZOMBIE) + ", states " + state.getValues().toList();
	}

	/** In the same tags as the blocks of the game, except where a tag asks for rock of the land or for structures. */
	@GameTest
	public void hasEveryTag(GameTestHelper helper) {
		List<String> problems = new ArrayList<>();
		checkTags(BuiltInRegistries.BLOCK, ALL.stream().collect(Collectors.toMap(block -> block, FerriteBlocksTest::tagTwin)), problems);
		checkTags(BuiltInRegistries.ITEM, ALL.stream().collect(Collectors.toMap(Block::asItem, block -> tagTwin(block).asItem())), problems);
		finish(helper, problems);
	}

	/** Blocks that the tags of the game treat like these. */
	private static Block tagTwin(Block block) {
		Block twin = twin(block);
		return twin == Blocks.TUFF ? Blocks.POLISHED_TUFF : twin == Blocks.QUARTZ_PILLAR ? Blocks.POLISHED_TUFF : twin;
	}

	private static <T> void checkTags(Registry<T> registry, Map<T, T> twins, List<String> problems) {
		registry.getTags().forEach(tag -> {
			Identifier name = tag.key().location();
			Set<T> members = ((HolderSet.Named<T>) tag).stream().map(Holder::value).collect(Collectors.toSet());
			twins.forEach((ours, twin) -> {
				boolean expected = members.contains(twin) && !name.equals(QualityOfLife.id("structure_gremlins_spawn_on"));

				if (members.contains(ours) != expected) {
					problems.add(registry.getKey(ours) + (expected ? " is not in #" : " is in #") + name);
				}
			});
		});
	}

	/** Behind ferrite, which comes after the tuff of the game, in one row. */
	@GameTest
	public void isInTheCreativeTab(GameTestHelper helper) {
		CreativeModeTabs.tryRebuildTabContents(helper.getLevel().enabledFeatures(), false, helper.getLevel().registryAccess());
		CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.BUILDING_BLOCKS);
		List<Item> items = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
		int start = items.indexOf(Ferrite.FERRITE.asItem());
		helper.assertTrue(start > 0 && items.get(start - 1) == Items.CHISELED_TUFF_BRICKS, "Ferrite is at " + start);
		Set<Item> expected = ALL.stream().map(Block::asItem).collect(Collectors.toSet());
		helper.assertTrue(Set.copyOf(items.subList(start + 1, start + 1 + ALL.size())).equals(expected), "Behind ferrite are " + items.subList(start + 1, start + 1 + ALL.size()));
		helper.assertTrue(items.stream().filter(expected::contains).count() == ALL.size(), "Some are there twice");
		helper.succeed();
	}

	// Placing

	private static String values(BlockState state) {
		return state == null ? "nothing" : state.getValues().toList().toString();
	}

	/** Against every side, at several places of it, from every direction, in air and in water, beside nothing and beside other blocks: always as with the same block of the game. */
	@GameTest
	public void placesInEveryDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
		BlockPos spot = PLACE.above();
		Map<Block, Set<BlockState>> seen = new HashMap<>();
		List<String> problems = new ArrayList<>();
		int tries = 0;

		for (Block neighbor : List.of(Blocks.AIR, Blocks.STONE, Blocks.TUFF_STAIRS, Blocks.COBBLESTONE_WALL)) {
			for (Direction side : Direction.values()) {
				helper.setBlock(spot.relative(side), Blocks.STONE);
			}

			helper.setBlock(spot.north(), neighbor);
			helper.setBlock(spot.west(), neighbor);

			for (Block space : List.of(Blocks.AIR, Blocks.WATER)) {
				helper.setBlock(spot, space);

				for (float yaw = 0.0F; yaw < 360.0F; yaw += 90.0F) {
					for (float pitch : new float[] {-80.0F, 10.0F, 80.0F}) {
						player.setYRot(yaw);
						player.setYHeadRot(yaw);
						player.setXRot(pitch);

						for (Direction face : Direction.values()) {
							for (double height : new double[] {0.2, 0.8}) {
								BlockPos against = helper.absolutePos(spot).relative(face.getOpposite());
								Vec3 hit = Vec3.atCenterOf(against).relative(face, 0.5).add(0.0, face.getAxis().isHorizontal() ? height - 0.5 : 0.0, 0.0);

								for (Block block : ALL) {
									BlockState ours = block.getStateForPlacement(new BlockPlaceContext(level, player, InteractionHand.MAIN_HAND, new ItemStack(block), new BlockHitResult(hit, face, against, false)));
									BlockState theirs = twin(block).getStateForPlacement(new BlockPlaceContext(level, player, InteractionHand.MAIN_HAND, new ItemStack(twin(block)), new BlockHitResult(hit, face, against, false)));
									tries++;

									if (!values(ours).equals(values(theirs))) {
										problems.add(block + " becomes " + values(ours) + " instead of " + values(theirs));
									}

									if (ours != null) {
										seen.computeIfAbsent(block, key -> new HashSet<>()).add(ours);
									}
								}
							}
						}
					}
				}
			}
		}

		CoffeeTest.leave(player);
		clear(helper);
		System.out.println("FERRITE was placed in " + tries + " ways as " + seen.values().stream().mapToInt(Set::size).sum() + " different states");

		for (Block block : ALL) {
			// Stairs in 4 directions, both ways up, in air and in water
			int least = block instanceof StairBlock ? 16 : block instanceof SlabBlock ? 4 : block instanceof WallBlock ? 4 : block == FerriteBlocks.PILLAR ? 3 : block == FerriteBlocks.BUTTON ? 12 : 1;
			helper.assertTrue(seen.getOrDefault(block, Set.of()).size() >= least, block + " was only placed as " + seen.get(block));
		}

		finish(helper, problems.stream().distinct().limit(20).toList());
	}

	/** With a click of a player, in water, and two halves of a slab on top of each other. */
	@GameTest
	public void playersPlaceIt(GameTestHelper helper) {
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (Block block : ALL) {
			for (boolean water : new boolean[] {false, true}) {
				clear(helper);
				CoffeeTest.ground(helper, Blocks.STONE);

				if (water) {
					helper.setBlock(PLACE, Blocks.WATER);
				}

				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block, 3));
				CoffeeTest.click(helper, player, PLACE.below());
				BlockState state = helper.getBlockState(PLACE);
				helper.assertTrue(state.is(block) && player.getMainHandItem().getCount() == 2, "A click made " + state + " and left " + player.getMainHandItem());
				boolean holds = state.hasProperty(BlockStateProperties.WATERLOGGED);
				helper.assertTrue(holds == (twin(block).defaultBlockState().hasProperty(BlockStateProperties.WATERLOGGED)) && (!holds || state.getValue(BlockStateProperties.WATERLOGGED) == water), "In water it is " + state);
				helper.assertTrue(state.getFluidState().is(Fluids.WATER) == (holds && water), "There is " + state.getFluidState() + " in " + state);

				if (block instanceof SlabBlock) {
					CoffeeTest.click(helper, player, PLACE);
					helper.assertBlockProperty(PLACE, SlabBlock.TYPE, SlabType.DOUBLE);
					helper.assertTrue(player.getMainHandItem().getCount() == 1 && helper.getBlockState(PLACE).getFluidState().isEmpty(), "Two halves are " + helper.getBlockState(PLACE));
				}
			}
		}

		CoffeeTest.leave(player);
		clear(helper);
		helper.succeed();
	}

	/** Corners of stairs, and walls with low and high sides and with or without a post: whatever stands beside what, they join as the blocks of the game do, also with those. */
	@GameTest
	public void joinsLikeTheGame(GameTestHelper helper) {
		Map<String, Integer> shapes = new TreeMap<>();
		List<String> problems = new ArrayList<>();

		for (int seed = 0; seed < 60; seed++) {
			List<String> theirs = build(helper, seed, false, null);
			List<String> ours = build(helper, seed, true, shapes);

			for (int i = 0; i < ours.size(); i++) {
				if (!ours.get(i).equals(theirs.get(i))) {
					problems.add("In house " + seed + " there is " + ours.get(i) + " instead of " + theirs.get(i));
				}
			}
		}

		clear(helper);
		System.out.println("FERRITE joined as " + shapes);
		helper.assertTrue(shapes.keySet().stream().filter(name -> name.matches("(straight|inner_left|inner_right|outer_left|outer_right|low|tall|without a post)")).count() == 8, "There are only " + shapes);
		finish(helper, problems.stream().limit(20).toList());
	}

	/** The same random mess of stairs, walls and other blocks for the same seed, out of the blocks of this mod between some of the game, or only out of the latter. */
	private static List<String> build(GameTestHelper helper, int seed, boolean ferrite, Map<String, Integer> shapes) {
		ServerLevel level = helper.getLevel();
		RandomSource random = RandomSource.create(seed);
		clear(helper);
		List<BlockPos> places = BlockPos.betweenClosedStream(0, 1, 0, 7, 3, 7).map(BlockPos::immutable).toList();

		for (BlockPos pos : places) {
			Shapes kind = SHAPES.get(random.nextInt(SHAPES.size()));
			boolean game = !ferrite || random.nextInt(4) == 0;
			random.nextInt(4);
			RandomSource look = RandomSource.create(seed * 1000L + pos.asLong());
			Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(look);
			Half half = look.nextBoolean() ? Half.TOP : Half.BOTTOM;
			int what = look.nextInt(10);
			BlockState state = what < 4 ? (game ? Blocks.TUFF_STAIRS : kind.stairs()).defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half)
					: what < 8 ? (game ? Blocks.TUFF_WALL : kind.wall()).defaultBlockState() : what == 8 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
			BlockPos real = helper.absolutePos(pos);
			level.setBlockAndUpdate(real, state);
			level.setBlockAndUpdate(real, Block.updateFromNeighbourShapes(level.getBlockState(real), level, real));
		}

		// Once more, now that everything is there.
		places.stream().map(helper::absolutePos).forEach(pos -> level.setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(level.getBlockState(pos), level, pos)));

		if (shapes != null) {
			places.stream().map(helper::getBlockState).filter(state -> ALL.contains(state.getBlock())).forEach(state -> {
				if (state.hasProperty(StairBlock.SHAPE)) {
					shapes.merge(state.getValue(StairBlock.SHAPE).getSerializedName(), 1, Integer::sum);
				} else {
					WallBlock.PROPERTY_BY_DIRECTION.values().forEach(side -> shapes.merge(state.getValue(side).getSerializedName(), 1, Integer::sum));
					shapes.merge(state.getValue(WallBlock.UP) ? "with a post" : "without a post", 1, Integer::sum);
				}
			});
		}

		return places.stream().map(pos -> pos.toShortString() + " " + values(helper.getBlockState(pos))).toList();
	}

	// Breaking

	private static String mine(GameTestHelper helper, ServerPlayer player, BlockState state, ItemStack tool) {
		CoffeeTest.clearItems(helper);
		helper.setBlock(PLACE, state);
		player.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
		player.gameMode.destroyBlock(helper.absolutePos(PLACE));
		helper.assertBlockPresent(Blocks.AIR, PLACE);
		return CoffeeTest.items(helper).entrySet().stream().map(item -> item.getValue() + " " + item.getKey()).collect(Collectors.joining(", "));
	}

	private static ItemStack enchanted(GameTestHelper helper, Item item, ResourceKey<Enchantment> enchantment, int strength) {
		ItemStack stack = new ItemStack(item);
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), strength);
		return stack;
	}

	/** With any pickaxe they drop themselves, double slabs two, and never more. Without one they are gone, like stone, but button and plate never are, as in the game. */
	@GameTest
	public void dropsItself(GameTestHelper helper) {
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
		CoffeeTest.ground(helper, Blocks.STONE);

		for (Block block : ALL) {
			BlockState state = block == FerriteBlocks.BUTTON ? block.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR) : block.defaultBlockState();
			String itself = "1 " + block.asItem();
			boolean small = block == FerriteBlocks.BUTTON || block == FerriteBlocks.PRESSURE_PLATE;

			for (ItemStack tool : List.of(new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.NETHERITE_PICKAXE), enchanted(helper, Items.DIAMOND_PICKAXE, Enchantments.FORTUNE, 3), enchanted(helper, Items.DIAMOND_PICKAXE, Enchantments.SILK_TOUCH, 1))) {
				String drops = mine(helper, player, state, tool);
				helper.assertTrue(drops.equals(itself), "With " + tool + " " + block + " drops " + drops);
				helper.assertTrue(tool.getDestroySpeed(state) == tool.getDestroySpeed(Blocks.TUFF.defaultBlockState()), tool + " is slow with " + block);
			}

			for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_SHOVEL))) {
				String drops = mine(helper, player, state, tool);
				helper.assertTrue(drops.equals(small ? itself : ""), "With " + tool + " " + block + " drops " + drops);
			}

			if (block instanceof SlabBlock) {
				String drops = mine(helper, player, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE), new ItemStack(Items.STONE_PICKAXE));
				helper.assertTrue(drops.equals("2 " + block.asItem()), "A double " + block + " drops " + drops);
			}
		}

		CoffeeTest.leave(player);
		clear(helper);
		helper.succeed();
	}

	/** Water runs over them and around them, like around every rock. */
	@GameTest(maxTicks = 100)
	public void waterDoesNotWashItAway(GameTestHelper helper) {
		List<Block> rocks = Stream.concat(CUBES.stream(), Stream.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Ferrite.THERMITE)).toList();
		List<Block> shapes = ALL.stream().filter(block -> !CUBES.contains(block) && block != FerriteBlocks.BUTTON).toList();
		Map<BlockPos, Block> places = new HashMap<>();
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> places.put(pos.immutable(), rocks.get((pos.getX() * 3 + pos.getZ()) % rocks.size())));

		for (int i = 0; i < shapes.size(); i++) {
			places.put(new BlockPos(i % 4 * 2, 1, i / 4 * 2), shapes.get(i));
		}

		places.forEach(helper::setBlock);
		BlockPos.betweenClosed(0, 3, 0, 7, 3, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		helper.runAfterDelay(60, () -> {
			places.forEach((pos, block) -> helper.assertBlockPresent(block, pos));
			BlockPos below = new BlockPos(1, 1, 1);
			helper.assertTrue(helper.getBlockState(below).getFluidState().is(FluidTags.WATER), "No water came to them");
			clear(helper);
			helper.succeed();
		});
	}

	// Redstone

	@GameTest(maxTicks = 100)
	public void buttonsAndPlatesGiveASignal(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.STONE);
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
		BlockPos button = new BlockPos(1, 1, 5);
		BlockPos plate = new BlockPos(5, 1, 5);
		BlockPos items = new BlockPos(5, 1, 2);
		helper.setBlock(button, FerriteBlocks.BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
		List.of(plate, items).forEach(pos -> helper.setBlock(pos, FerriteBlocks.PRESSURE_PLATE));
		List.of(button, plate, items).forEach(pos -> helper.setBlock(pos.west(), Blocks.REDSTONE_LAMP));
		Map<String, Supplier<Boolean>> lights = Map.of("button", () -> isLit(helper, button), "plate", () -> isLit(helper, plate), "items", () -> isLit(helper, items));
		Map<String, List<Long>> times = new HashMap<>();
		long start = helper.getTick();
		helper.onEachTick(() -> lights.forEach((name, light) -> {
			if (light.get()) {
				times.computeIfAbsent(name, key -> new ArrayList<>()).add(helper.getTick() - start);
			}
		}));
		helper.assertTrue(lights.values().stream().noneMatch(Supplier::get), "A lamp is on from the beginning");
		CoffeeTest.click(helper, player, button);
		Pig pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, plate);
		helper.spawnItem(Items.STONE, Vec3.atBottomCenterOf(items).add(0.0, 0.3, 0.0));
		helper.runAfterDelay(15, pig::discard);
		helper.runAfterDelay(60, () -> {
			CoffeeTest.leave(player);
			System.out.println("FERRITE gave a signal: " + times);
			int pressed = times.getOrDefault("button", List.of()).size();
			// A lamp stays on for four ticks after its signal.
			helper.assertTrue(pressed >= 20 && pressed <= 26 && times.getOrDefault("plate", List.of()).size() >= 12, "The lamps were on at " + times);
			helper.assertTrue(!times.containsKey("items"), "An item pressed the plate");
			helper.assertTrue(lights.values().stream().noneMatch(Supplier::get), "A lamp stays on");
			helper.succeed();
		});
	}

	private static boolean isLit(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos.west()).getValue(RedstoneLampBlock.LIT);
	}

	/** Each has a piston of its own. Button and plate break off, as on every other block. */
	@GameTest(maxTicks = 40)
	public void pistonsPushIt(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.STONE);
		Map<BlockPos, Block> places = new HashMap<>();

		for (int i = 0; i < ALL.size(); i++) {
			Block block = ALL.get(ALL.size() - 1 - i);
			BlockPos pos = new BlockPos(2, 1 + i / 8 * 2, i % 8);
			helper.setBlock(pos, block == FerriteBlocks.BUTTON ? block.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR) : block.defaultBlockState());
			helper.setBlock(pos.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
			places.put(pos, block);
		}

		places.keySet().forEach(pos -> helper.setBlock(pos.west(2), Blocks.REDSTONE_BLOCK));
		helper.runAfterDelay(20, () -> {
			places.forEach((pos, block) -> {
				boolean small = block == FerriteBlocks.BUTTON || block == FerriteBlocks.PRESSURE_PLATE;
				helper.assertBlockPresent(Blocks.PISTON_HEAD, pos);
				helper.assertTrue(helper.getBlockState(pos.east()).is(small ? Blocks.AIR : block), "In front of the piston of " + block + " is " + helper.getBlockState(pos.east()));
			});
			Map<Item, Integer> items = CoffeeTest.items(helper);
			helper.assertTrue(items.equals(Map.of(FerriteBlocks.BUTTON.asItem(), 1, FerriteBlocks.PRESSURE_PLATE.asItem(), 1)), "These lie around: " + items);
			helper.succeed();
		});
	}

	/** The blast of TNT breaks as many of them as of ferrite. */
	@GameTest
	public void explosionsBreakItLikeFerrite(GameTestHelper helper) {
		Map<Block, Integer> broken = new HashMap<>();

		for (Block block : Stream.concat(Stream.of(Ferrite.FERRITE), CUBES.stream()).toList()) {
			for (int i = 0; i < 4; i++) {
				BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
				helper.setBlock(PLACE.above(2), Blocks.AIR);
				Vec3 spot = helper.absoluteVec(Vec3.atCenterOf(PLACE.above(2)));
				helper.getLevel().explode(null, spot.x, spot.y, spot.z, 4.0F, Level.ExplosionInteraction.TNT);
				broken.merge(block, (int) BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).filter(pos -> helper.getBlockState(pos).isAir()).count() - 1, Integer::sum);
				helper.killAllEntitiesOfClass(ItemEntity.class);
			}
		}

		clear(helper);
		int usual = broken.get(Ferrite.FERRITE);
		System.out.println("FERRITE was broken by explosions: " + broken);
		helper.assertTrue(usual > 20 && broken.values().stream().allMatch(count -> count > usual * 0.7 && count < usual * 1.4), "They broke " + broken);
		helper.succeed();
	}

	// Recipes

	private static String name(ItemStack stack) {
		return stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	/** What all recipes of the crafting table that fit make of this. Two that fit would get in each other's way. */
	private static List<String> craft(GameTestHelper helper, int width, Object... grid) {
		List<ItemStack> stacks = Stream.of(grid).map(item -> item == null ? ItemStack.EMPTY : new ItemStack(item instanceof Block block ? block.asItem() : (Item) item)).toList();
		CraftingInput input = CraftingInput.of(width, grid.length / width, stacks);
		return helper.getLevel().recipeAccess().getRecipes().stream().filter(recipe -> recipe.value() instanceof CraftingRecipe crafting && crafting.matches(input, helper.getLevel()))
				.map(recipe -> name(((CraftingRecipe) recipe.value()).assemble(input))).toList();
	}

	@GameTest
	public void crafting(GameTestHelper helper) {
		Block rock = Ferrite.FERRITE;
		Block polished = FerriteBlocks.POLISHED;
		Block bricks = FerriteBlocks.BRICKS;
		Item iron = Katanas.PUREST_IRON_NUGGET;
		Map<String, List<String>> made = new TreeMap<>();
		made.put("4 polished_ferrite", craft(helper, 2, rock, rock, rock, rock));
		made.put("4 ferrite_bricks", craft(helper, 2, polished, polished, polished, polished));
		made.put("4 ferrite_tiles", craft(helper, 2, bricks, bricks, bricks, bricks));
		made.put("1 chiseled_ferrite", craft(helper, 1, FerriteBlocks.BRICK_SHAPES.slab(), FerriteBlocks.BRICK_SHAPES.slab()));
		made.put("2 ferrite_pillar", craft(helper, 1, polished, polished));
		made.put("5 ironbound_ferrite", craft(helper, 3, iron, polished, iron, polished, polished, polished, iron, polished, iron));
		made.put("1 polished_ferrite_button", craft(helper, 1, polished));
		made.put("1 polished_ferrite_pressure_plate", craft(helper, 2, polished, polished));

		for (Map.Entry<Block, Shapes> shape : Map.of(rock, FerriteBlocks.SHAPES, polished, FerriteBlocks.POLISHED_SHAPES, bricks, FerriteBlocks.BRICK_SHAPES, FerriteBlocks.TILES, FerriteBlocks.TILE_SHAPES).entrySet()) {
			Block block = shape.getKey();
			made.put("4 " + id(shape.getValue().stairs()), craft(helper, 3, block, null, null, block, block, null, block, block, block));
			made.put("6 " + id(shape.getValue().slab()), craft(helper, 3, block, block, block));
			made.put("6 " + id(shape.getValue().wall()), craft(helper, 3, block, block, block, block, block, block));
		}

		made.forEach((expected, found) -> helper.assertTrue(found.equals(List.of(expected)), "Instead of " + expected + " they make " + found));
		helper.assertTrue(made.size() == ALL.size() - 1, "There are recipes for " + made.keySet());
		// Ferrite is no cobblestone.
		helper.assertTrue(craft(helper, 3, rock, rock, rock, rock, null, rock, rock, rock, rock).isEmpty() && craft(helper, 3, rock, rock, rock, null, Items.STICK, null, null, Items.STICK, null).isEmpty(), "It makes furnaces or tools");
		helper.succeed();
	}

	/** From every block to everything that comes after it, and never more than it was worth. */
	@GameTest
	public void stonecutter(GameTestHelper helper) {
		Set<String> ofRock = Set.of("1 ferrite_stairs", "2 ferrite_slab", "1 ferrite_wall");
		Set<String> ofPolished = Set.of("1 polished_ferrite_stairs", "2 polished_ferrite_slab", "1 polished_ferrite_wall");
		Set<String> ofBricks = Set.of("1 ferrite_brick_stairs", "2 ferrite_brick_slab", "1 ferrite_brick_wall");
		Set<String> ofTiles = Set.of("1 ferrite_tile_stairs", "2 ferrite_tile_slab", "1 ferrite_tile_wall");
		Map<Block, Set<String>> expected = new HashMap<>();
		ALL.forEach(block -> expected.put(block, Set.of()));
		expected.put(Ferrite.FERRITE, join(ofRock, ofPolished, ofBricks, ofTiles, Set.of("1 polished_ferrite", "1 ferrite_bricks", "1 ferrite_tiles", "1 chiseled_ferrite", "1 ferrite_pillar")));
		expected.put(FerriteBlocks.POLISHED, join(ofPolished, ofBricks, ofTiles, Set.of("1 ferrite_bricks", "1 ferrite_tiles", "1 chiseled_ferrite", "1 ferrite_pillar")));
		expected.put(FerriteBlocks.BRICKS, join(ofBricks, ofTiles, Set.of("1 ferrite_tiles", "1 chiseled_ferrite")));
		expected.put(FerriteBlocks.TILES, ofTiles);
		expected.forEach((block, results) -> {
			SingleRecipeInput input = new SingleRecipeInput(new ItemStack(block));
			List<String> found = helper.getLevel().recipeAccess().getRecipes().stream().filter(recipe -> recipe.value() instanceof StonecutterRecipe cutting && cutting.matches(input, helper.getLevel()))
					.map(recipe -> name(((StonecutterRecipe) recipe.value()).assemble(input))).sorted().toList();
			helper.assertTrue(found.equals(results.stream().sorted().toList()), "The stonecutter makes " + found + " of " + block);
		});
		helper.succeed();
	}

	@SafeVarargs
	private static Set<String> join(Set<String>... sets) {
		return Stream.of(sets).flatMap(Set::stream).collect(Collectors.toSet());
	}

	/** Only bricks can be smelted, and only to cracked ones. No recipe of the game takes any of the blocks or ferrite. */
	@GameTest
	public void smeltingAndOtherRecipes(GameTestHelper helper) {
		List<String> smelted = new ArrayList<>();
		Set<String> strange = new TreeSet<>();

		for (RecipeHolder<?> recipe : helper.getLevel().recipeAccess().getRecipes()) {
			for (Block block : Stream.concat(ALL.stream(), Stream.of(Ferrite.FERRITE)).toList()) {
				ItemStack stack = new ItemStack(block);

				if (recipe.value() instanceof AbstractCookingRecipe cooking && cooking.matches(new SingleRecipeInput(stack), helper.getLevel())) {
					smelted.add(block.asItem() + " to " + name(cooking.assemble(new SingleRecipeInput(stack))) + " in " + cooking.cookingTime() + " ticks with " + cooking.getType());
				}

				if (!recipe.id().identifier().getNamespace().equals(QualityOfLife.MOD_ID) && recipe.value().placementInfo().ingredients().stream().anyMatch(ingredient -> ingredient.test(stack))) {
					strange.add(block + " in " + recipe.id().identifier());
				}
			}
		}

		helper.assertTrue(smelted.equals(List.of("quality_of_life:ferrite_bricks to 1 cracked_ferrite_bricks in 200 ticks with smelting")), "These can be smelted: " + smelted);
		helper.assertTrue(strange.isEmpty(), "These recipes take it: " + strange);
		helper.succeed();
	}

	/** Who has one of the four blocks knows everything that can be made of it. */
	@GameTest
	public void recipesUnlock(GameTestHelper helper) {
		List<Block> materials = List.of(Ferrite.FERRITE, FerriteBlocks.POLISHED, FerriteBlocks.BRICKS, FerriteBlocks.TILES);
		Set<Identifier> known = new TreeSet<>();
		List<RecipeHolder<?>> all = helper.getLevel().recipeAccess().getRecipes().stream().filter(recipe -> recipe.id().identifier().getNamespace().equals(QualityOfLife.MOD_ID)
				&& materials.stream().anyMatch(material -> recipe.value().placementInfo().ingredients().stream().anyMatch(ingredient -> ingredient.test(new ItemStack(material))))).toList();

		for (Block material : materials) {
			ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
			all.forEach(recipe -> helper.assertTrue(!player.getRecipeBook().contains(recipe.id()), "They know " + recipe.id().identifier() + " from the beginning"));
			player.getInventory().setItem(3, new ItemStack(material));
			player.inventoryMenu.broadcastChanges();

			for (RecipeHolder<?> recipe : all) {
				boolean fits = recipe.value().placementInfo().ingredients().stream().anyMatch(ingredient -> ingredient.test(new ItemStack(material)));
				helper.assertTrue(player.getRecipeBook().contains(recipe.id()) == fits, "With " + material + " they " + (fits ? "don't know " : "know ") + recipe.id().identifier());

				if (fits) {
					known.add(recipe.id().identifier());
				}
			}

			helper.assertTrue(player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("chiseled_ferrite"))) == (material == FerriteBlocks.BRICKS), "Chiseled ferrite is unlocked by something else than bricks");
			CoffeeTest.leave(player);
		}

		System.out.println("FERRITE has " + known.size() + " recipes that are unlocked by its blocks");
		// All but the one for chiseled ferrite, which takes slabs.
		helper.assertTrue(known.size() == 61, "There are " + known.size() + " recipes: " + known);
		helper.succeed();
	}

	// Rock of the land

	/** Ferrite itself is natural rock. What is made of it never is. */
	@GameTest
	public void isNoNaturalRock(GameTestHelper helper) {
		List<String> problems = new ArrayList<>();
		BuiltInRegistries.BLOCK.getTags().filter(tag -> tag.key().location().getNamespace().equals(QualityOfLife.MOD_ID)).forEach(tag -> ALL.forEach(block -> {
			if (block.defaultBlockState().is(tag.key())) {
				problems.add(block + " is in #" + tag.key().location());
			}
		}));
		finish(helper, problems);
	}

	/** Lies, stands and turns with the face that it is put on. */
	@GameTest
	public void pillarsTurn(GameTestHelper helper) {
		ServerPlayer player = CoffeeTest.player(helper, new ItemStack(FerriteBlocks.PILLAR, 64));
		helper.setBlock(PLACE.above(2), Blocks.STONE);

		for (Direction face : Direction.values()) {
			BlockPos against = helper.absolutePos(PLACE.above(2));
			player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(against).relative(face, 0.5), face, against, false));
			helper.assertBlockProperty(PLACE.above(2).relative(face), RotatedPillarBlock.AXIS, face.getAxis());
		}

		CoffeeTest.leave(player);
		clear(helper);
		helper.succeed();
	}
}
