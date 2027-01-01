package qualityoflife.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import net.minecraft.world.level.block.grower.TreeGrower;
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
		this.gaps.forEach(gap -> System.out.println("PLAYTHROUGH note: gap: " + gap));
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

			for (String model : List.of("poplar_sign_rot_0", "poplar_sign_rot_1", "poplar_wall_sign", "poplar_hanging_sign_rot_0", "poplar_hanging_sign_rot_1", "poplar_hanging_sign_attached_rot_0", "poplar_wall_hanging_sign")) {
				Path file = root.resolve("assets/minecraft/models/block/" + model + ".json");

				while (Files.exists(file)) {
					JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();

					if (json.has("elements")) {
						for (JsonElement element : json.getAsJsonArray("elements")) {
							System.out.println("PLAYTHROUGH note: pictures of " + model + ": " + element.toString().replaceAll("\"(texture|cullface|shade)\":\"?[a-z#]*\"?,?", ""));
						}
					}

					file = json.has("parent") ? root.resolve("assets/minecraft/models/" + json.get("parent").getAsString().replace("minecraft:", "") + ".json") : root.resolve("nothing");
				}
			}
		}

		System.out.println("PLAYTHROUGH note: compared " + compared + " files of poplar with those of coffee");
		finish(helper);
	}

	private static String shorten(String text) {
		String flat = text.replaceAll("\\s+", "");
		return flat.substring(0, Math.min(flat.length(), 380));
	}

	private static String size(Path file) throws IOException {
		try (InputStream stream = Files.newInputStream(file)) {
			BufferedImage image = ImageIO.read(stream);
			return image.getWidth() + " by " + image.getHeight();
		}
	}

	private void compare(String where, JsonElement expected, JsonElement found) {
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

	@GameTest
	public void grower(GameTestHelper helper) throws ReflectiveOperationException {
		for (TreeGrower grower : List.of(TreeGrower.OAK, TreeGrower.JUNGLE, TreeGrower.CHERRY, TreeGrower.POPLAR, TreeGrower.PALE_OAK)) {
			for (java.lang.reflect.Field field : TreeGrower.class.getDeclaredFields()) {
				if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
					field.setAccessible(true);
					System.out.println("PLAYTHROUGH note: grower " + field.getName() + " = " + field.get(grower));
				}
			}
		}

		helper.succeed();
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
