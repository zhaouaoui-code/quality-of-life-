package qualityoflife.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;

import qualityoflife.QualityOfLife;

/** Coffee wood has to have everything that the newest wood of the game has, which is poplar. */
public class CoffeeWoodGapTest {
	/** Parts of the names of files that poplar has and coffee doesn't need. */
	private static final Map<String, String> NOT_NEEDED = new LinkedHashMap<>(Map.of(
			"(red|orange|yellow)_poplar_leaves", "coffee has one kind of leaves, with its own model, and berries in its loot",
			"textures/particle/", "the leaves that fall are those of the trees of the game, in the color of coffee",
			"worldgen/", "coffee trees are a feature of their own, and have their own tests",
			"required_for_poplar_leaf_ambience", "only poplar forests have sounds of their own"));

	private final List<String> gaps = new ArrayList<>();

	private static Identifier twin(Identifier poplar) {
		return QualityOfLife.id(poplar.getPath().replaceAll("(red|orange|yellow)_poplar", "coffee").replace("poplar", "coffee"));
	}

	private static String twin(String text) {
		return text.replaceAll("(red|orange|yellow)_poplar_leaves", "poplar_leaves").replaceAll("minecraft:([a-z_/]*)poplar", "quality_of_life:$1coffee").replace("poplar", "coffee");
	}

	private void expect(boolean condition, String gap) {
		if (!condition) {
			this.gaps.add(gap);
		}
	}

	private void finish(GameTestHelper helper) {
		String found = String.join("\n", this.gaps);
		this.gaps.clear();
		helper.assertTrue(found.isEmpty(), "Coffee wood differs from poplar:\n" + found);
		helper.succeed();
	}

	/** Models, pictures, recipes, loot tables and so on. They have to be the same, apart from the name of the wood. */
	@GameTest
	public void hasEveryFile(GameTestHelper helper) throws IOException {
		ModContainer mod = FabricLoader.getInstance().getModContainer(QualityOfLife.MOD_ID).orElseThrow();
		int compared = 0;

		for (Path root : FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getRootPaths()) {
			for (String folder : List.of("assets", "data")) {
				if (!Files.exists(root.resolve(folder + "/minecraft"))) {
					continue;
				}

				try (Stream<Path> files = Files.walk(root.resolve(folder + "/minecraft"))) {
					for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
						String name = root.relativize(file).toString();

						if (!name.contains("poplar") || NOT_NEEDED.keySet().stream().anyMatch(part -> name.matches(".*" + part + ".*"))) {
							continue;
						}

						String ours = name.replace(folder + "/minecraft/", folder + "/quality_of_life/").replace("poplar", "coffee");
						Path twin = mod.findPath(ours).orElse(null);

						if (twin == null) {
							this.gaps.add("there is no " + ours + (name.endsWith(".png") ? ", " + size(file) : ", which would be " + shorten(twin(Files.readString(file)))));
						} else if (name.endsWith(".png")) {
							expect(size(file).equals(size(twin)), ours + " is " + size(twin) + " instead of " + size(file));
						} else {
							compare(ours, JsonParser.parseString(twin(Files.readString(file))), JsonParser.parseString(Files.readString(twin)));
						}

						compared++;
					}
				}
			}
		}

		helper.assertTrue(compared > 150, "Only " + compared + " files of poplar were found");
		finish(helper);
	}

	private static String shorten(String text) {
		String flat = text.replaceAll("\\s+", "");
		return flat.substring(0, Math.min(flat.length(), 200));
	}

	private static BufferedImage read(Path file) throws IOException {
		try (InputStream stream = Files.newInputStream(file)) {
			return ImageIO.read(stream);
		}
	}

	private static String size(Path file) throws IOException {
		BufferedImage image = read(file);
		return image.getWidth() + " by " + image.getHeight();
	}

	private static BufferedImage picture(String block) throws IOException {
		return read(FabricLoader.getInstance().getModContainer(QualityOfLife.MOD_ID).orElseThrow().findPath("assets/quality_of_life/textures/block/" + block + ".png").orElseThrow());
	}

	/** A trapdoor has holes, but the models of the game take its narrow sides from the same picture. */
	@GameTest
	public void trapdoorsHaveNoHolesInTheirSides(GameTestHelper helper) throws IOException {
		BufferedImage picture = picture("coffee_trapdoor");
		int sides = 0;

		for (Path root : FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getRootPaths()) {
			for (String kind : List.of("bottom", "top", "open")) {
				Path model = root.resolve("assets/minecraft/models/block/template_orientable_trapdoor_" + kind + ".json");

				if (!Files.exists(model)) {
					continue;
				}

				for (JsonElement element : JsonParser.parseString(Files.readString(model)).getAsJsonObject().getAsJsonArray("elements")) {
					for (Map.Entry<String, JsonElement> face : element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
						int[] uv = face.getValue().getAsJsonObject().getAsJsonArray("uv").asList().stream().mapToInt(JsonElement::getAsInt).toArray();
						int left = Math.min(uv[0], uv[2]);
						int right = Math.max(uv[0], uv[2]);
						int top = Math.min(uv[1], uv[3]);
						int bottom = Math.max(uv[1], uv[3]);

						if (right - left == 16 && bottom - top == 16) {
							continue;
						}

						sides++;

						for (int x = left; x < right; x++) {
							for (int y = top; y < bottom; y++) {
								expect(picture.getRGB(x, y) >>> 24 == 255, "the side " + face.getKey() + " of a trapdoor (" + kind + ") has a hole at " + x + ", " + y);
							}
						}
					}
				}
			}
		}

		helper.assertTrue(sides == 12, "There are " + sides + " narrow sides");
		finish(helper);
	}

	/** Three shelves with a redstone signal are one long compartment. The two halves of the picture are its ends, and the part at the lower left is its middle. */
	@GameTest
	public void poweredShelvesHaveNoWallsBetweenThem(GameTestHelper helper) throws IOException {
		BufferedImage picture = picture("coffee_shelf");
		int[] light = new int[48];

		for (int x = 0; x < light.length; x++) {
			for (int y = 17; y < 23; y++) {
				int color = x < 16 ? picture.getRGB(x, y) : x < 32 ? picture.getRGB(x - 16, y + 8) : picture.getRGB(x - 16, y);
				light[x] += ((color >> 16 & 255) + (color >> 8 & 255) + (color & 255)) / 18;
			}
		}

		for (int x = 3; x < 46; x++) {
			expect(Math.abs(light[x] - light[x - 1]) < 20, "there is a wall at " + x + " in " + Arrays.toString(light));
		}

		expect(light[0] > light[1] + 40 && light[47] > light[46] + 40, "the shelf has no frame: " + Arrays.toString(light));
		finish(helper);
	}

	private void compare(String where, JsonElement expected, JsonElement found) {
		if (expected instanceof JsonObject && found instanceof JsonArray looks) {
			// Some blocks have four looks.
			expect(looks.size() == 4, where + " has " + looks.size() + " looks");

			for (int i = 0; i < looks.size(); i++) {
				JsonObject look = looks.get(i).getAsJsonObject().deepCopy();
				look.addProperty("model", look.get("model").getAsString().replaceFirst("_" + i + "$", ""));
				compare(where, expected, look);
			}

			return;
		}

		if (expected instanceof JsonObject object && found instanceof JsonObject other) {
			TreeSet<String> keys = new TreeSet<>(object.keySet());
			keys.addAll(other.keySet());
			keys.forEach(key -> {
				if (!object.has(key) || !other.has(key)) {
					this.gaps.add(where + ": " + key + " should be " + shorten(String.valueOf(object.get(key))) + " and is " + shorten(String.valueOf(other.get(key))));
				} else {
					compare(where + "/" + key, object.get(key), other.get(key));
				}
			});
		} else if (expected instanceof JsonArray array && found instanceof JsonArray other && array.size() == other.size()) {
			for (int i = 0; i < array.size(); i++) {
				compare(where + "/" + i, array.get(i), other.get(i));
			}
		} else {
			expect(expected.equals(found), where + " should be " + shorten(expected.toString()) + " and is " + shorten(found.toString()));
		}
	}

	/** In all registries: where poplar has a tag, coffee has it too. */
	@GameTest
	public void hasEveryTag(GameTestHelper helper) {
		helper.getLevel().registryAccess().registries().forEach(entry -> checkTags(entry.value()));
		finish(helper);
	}

	private <T> void checkTags(Registry<T> registry) {
		registry.getTags().forEach(tag -> {
			for (Holder<T> holder : (HolderSet.Named<T>) tag) {
				Identifier id = holder.unwrapKey().orElseThrow().identifier();

				if (!id.getNamespace().equals("minecraft") || !id.getPath().contains("poplar") || tag.key().location().getPath().contains("poplar") || registry.get(twin(id)).filter(tag::contains).isPresent()) {
					continue;
				}

				this.gaps.add(twin(id) + " is not in " + registry.key().identifier() + " #" + tag.key().location());
			}
		});
	}

	/** Everything else that the game knows about its blocks and items. */
	@GameTest
	public void behavesTheSame(GameTestHelper helper) {
		for (Block poplar : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(poplar);

			if (!id.getNamespace().equals("minecraft") || !id.getPath().contains("poplar") || id.getPath().endsWith("_leaves")) {
				continue;
			}

			Block coffee = BuiltInRegistries.BLOCK.getValue(twin(id));
			expect(coffee.getClass() == poplar.getClass(), id + " is a " + poplar.getClass().getSimpleName() + ", and coffee a " + coffee.getClass().getSimpleName());

			if (coffee.getStateDefinition().getPossibleStates().size() != poplar.getStateDefinition().getPossibleStates().size()) {
				this.gaps.add(twin(id) + " has other states");
				continue;
			}

			for (int i = 0; i < poplar.getStateDefinition().getPossibleStates().size(); i++) {
				expect(describe(helper, poplar.getStateDefinition().getPossibleStates().get(i)).equals(describe(helper, coffee.getStateDefinition().getPossibleStates().get(i))),
						coffee.getStateDefinition().getPossibleStates().get(i) + " is " + describe(helper, coffee.getStateDefinition().getPossibleStates().get(i)) + " instead of " + describe(helper, poplar.getStateDefinition().getPossibleStates().get(i)));
			}
		}

		for (Item poplar : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(poplar);

			if (!id.getNamespace().equals("minecraft") || !id.getPath().contains("poplar")) {
				continue;
			}

			Item coffee = BuiltInRegistries.ITEM.getValue(twin(id));
			expect(coffee.getClass() == poplar.getClass(), id + " is a " + poplar.getClass().getSimpleName() + ", and coffee a " + coffee.getClass().getSimpleName());

			for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
				if (type != DataComponents.ITEM_NAME && type != DataComponents.ITEM_MODEL) {
					expect(Objects.equals(new ItemStack(poplar).get(type), new ItemStack(coffee).get(type)),
							twin(id) + " has " + type + " " + new ItemStack(coffee).get(type) + " instead of " + new ItemStack(poplar).get(type));
				}
			}
		}

		finish(helper);
	}

	private static String describe(GameTestHelper helper, BlockState state) {
		FlammableBlockRegistry.Entry fire = FlammableBlockRegistry.getDefaultInstance().get(state.getBlock());
		return "hardness " + state.getDestroySpeed(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)) + ", resistance " + state.getBlock().getExplosionResistance()
				+ ", sound " + state.getSoundType().getBreakSound().location() + " " + state.getSoundType().getPitch() + ", fire " + fire.getIgniteOdds() + " " + fire.getBurnOdds() + ", pushed " + state.getPistonPushReaction()
				+ ", lava " + state.ignitedByLava() + ", tool " + state.requiresCorrectToolForDrops() + ", light " + state.getLightEmission() + " " + state.getLightDampening()
				+ ", solid " + state.isSolidRender() + " " + state.isSolid() + ", instrument " + state.instrument() + ", speed " + state.getBlock().getFriction() + ", random " + state.isRandomlyTicking()
				+ ", walk " + state.isPathfindable(PathComputationType.LAND) + ", vanilla " + state.getBlock().isEnabled(FeatureFlags.VANILLA_SET) + ", states " + state.getValues().toList();
	}

	/** In the creative tabs coffee follows after the woods of the game. */
	@GameTest
	public void isInEveryCreativeTab(GameTestHelper helper) {
		CreativeModeTabs.tryRebuildTabContents(helper.getLevel().enabledFeatures(), false, helper.getLevel().registryAccess());

		for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
			List<Identifier> items = tab.getDisplayItems().stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())).toList();

			for (Identifier id : items) {
				if (id.getNamespace().equals("minecraft") && id.getPath().contains("poplar")) {
					expect(items.indexOf(twin(id)) > items.indexOf(id), twin(id) + " is not behind poplar in the tab " + tab.getDisplayName().getString());
				}
			}
		}

		finish(helper);
	}
}
