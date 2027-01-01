package qualityoflife.test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.loot.v3.FabricLootTableBuilder;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableSource;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.apple.PurestIronApples;
import qualityoflife.apple.SilverHunger;
import qualityoflife.katana.Dash;
import qualityoflife.katana.ExpectedStep;
import qualityoflife.katana.Katanas;
import qualityoflife.shroom.Shrooms;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.measured;

/** Purest iron apples beside golden ones: what they are, who takes them, where they are found, and what eating them does. Their silver hunger is in {@link SilverHungerTest}. */
public class PurestIronAppleTest {
	private static final Item APPLE = PurestIronApples.APPLE;
	private static final Item ENCHANTED = PurestIronApples.ENCHANTED_APPLE;
	/** The golden one and ours. */
	private static final Map<Item, Item> PAIRS = Map.of(Items.GOLDEN_APPLE, APPLE, Items.ENCHANTED_GOLDEN_APPLE, ENCHANTED);
	private static final int OPENED = 10_000;
	/** What has golden apples in it besides loot tables and tags. Ours have a recipe, an unlock, a banner pattern and a place in that chest too, and the rest stays with the golden ones. */
	private static final Set<String> KNOWN = Set.of("minecraft/recipe/golden_apple.json", "minecraft/recipe/mojang_banner_pattern.json", "quality_of_life/recipe/leaping_emerald.json",
			"minecraft/advancement/recipes/food/golden_apple.json", "minecraft/advancement/recipes/misc/mojang_banner_pattern.json", "quality_of_life/advancement/recipes/leaping_emerald.json",
			"minecraft/advancement/husbandry/balanced_diet.json", "minecraft/advancement/story/cure_zombie_villager.json",
			"minecraft/structure/ancient_city/city_center/city_center_2.nbt");

	private static ItemStack apple() {
		return new ItemStack(APPLE);
	}

	private static Set<String> tags(Item item) {
		return item.builtInRegistryHolder().tags().map(tag -> tag.location().toString()).collect(Collectors.toCollection(TreeSet::new));
	}

	// What they are

	@GameTest
	public void sameAsGoldenOnes(GameTestHelper helper) {
		PAIRS.forEach((golden, ours) -> {
			Set<DataComponentType<?>> types = new HashSet<>(golden.components().keySet());
			types.addAll(ours.components().keySet());
			List<String> differences = new ArrayList<>();

			for (DataComponentType<?> type : types) {
				if (!Objects.equals(golden.components().get(type), ours.components().get(type))) {
					differences.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).getPath());
				}
			}

			differences.sort(null);
			System.out.println("APPLE " + ours + " has " + types.size() + " components and differs in " + differences);
			helper.assertTrue(differences.equals(List.of("consumable", "item_model", "item_name")), ours + " differs in " + differences + ": " + golden.components() + " and " + ours.components());
			Consumable theirs = golden.components().get(DataComponents.CONSUMABLE);
			Consumable mine = ours.components().get(DataComponents.CONSUMABLE);
			helper.assertTrue(theirs.consumeSeconds() == mine.consumeSeconds() && theirs.animation() == mine.animation() && theirs.sound().equals(mine.sound()) && theirs.hasConsumeParticles() == mine.hasConsumeParticles(), "They are eaten in another way: " + mine);
			ItemStack one = new ItemStack(golden);
			ItemStack other = new ItemStack(ours);
			helper.assertTrue(one.getMaxStackSize() == other.getMaxStackSize() && one.getRarity() == other.getRarity() && one.hasFoil() == other.hasFoil() && one.getUseDuration(helper.makeMockPlayer(GameType.SURVIVAL)) == other.getUseDuration(helper.makeMockPlayer(GameType.SURVIVAL)), "They look or stack in another way");
			helper.assertTrue(Objects.equals(one.getHoverName().getStyle(), other.getHoverName().getStyle()) && golden.canFitInsideContainerItems() == ours.canFitInsideContainerItems(), "The name or the bundle is different");
		});
		helper.assertTrue(apple().getHoverName().getString().equals("Purest Iron Apple") && new ItemStack(ENCHANTED).getHoverName().getString().equals("Enchanted Purest Iron Apple"), "They are called " + apple().getHoverName().getString());
		helper.succeed();
	}

	/** Except those that are about gold. */
	@GameTest
	public void sameTags(GameTestHelper helper) {
		PAIRS.forEach((golden, ours) -> {
			Set<String> missing = tags(golden);
			missing.removeAll(tags(ours));
			Set<String> more = tags(ours);
			more.removeAll(tags(golden));
			System.out.println("APPLE " + golden + " is in " + tags(golden) + ", and " + ours + " is not in " + missing);
			helper.assertTrue(more.isEmpty(), ours + " is also in " + more);
			helper.assertTrue(missing.stream().allMatch(tag -> tag.equals("minecraft:piglin_loved") || tag.contains("gold")), ours + " is not in " + missing);
		});
		helper.succeed();
	}

	@GameTest
	public void rightBehindThemInCreative(GameTestHelper helper) {
		CreativeModeTabs.tryRebuildTabContents(helper.getLevel().enabledFeatures(), false, helper.getLevel().registryAccess());
		CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.FOOD_AND_DRINKS);
		List<Item> items = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
		int place = items.indexOf(Items.GOLDEN_APPLE);
		helper.assertTrue(items.subList(place, place + 4).equals(List.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, APPLE, ENCHANTED)), "There is " + items.subList(place, place + 4));
		helper.succeed();
	}

	private static String read(Path file) throws IOException {
		byte[] bytes = Files.readAllBytes(file);

		// Structures are packed.
		if (file.toString().endsWith(".nbt")) {
			bytes = new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes();
		}

		return new String(bytes, StandardCharsets.ISO_8859_1);
	}

	/**
	 * Every file in the data of the game, of Fabric and of this mod that names a golden apple. The other tests compare loot tables and tags,
	 * whichever there are. Anything else that is new fails here until somebody has decided whether it needs to know ours too.
	 */
	@GameTest
	public void whoAsksForGoldenApples(GameTestHelper helper) throws IOException {
		Map<String, Set<String>> found = new TreeMap<>();
		Map<String, Integer> looked = new TreeMap<>();

		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			for (Path root : mod.getRootPaths()) {
				if (!Files.isDirectory(root.resolve("data"))) {
					continue;
				}

				try (Stream<Path> files = Files.walk(root.resolve("data"))) {
					for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
						String path = file.toString().replace('\\', '/');
						// The packs that the game brings along have data of their own.
						String name = path.substring(path.lastIndexOf("/data/") + "/data/".length());
						String folder = name.replaceFirst("^[^/]*/", "").replaceFirst("/.*", "");
						looked.merge(folder, 1, Integer::sum);

						if (read(file).contains("golden_apple")) {
							found.computeIfAbsent(folder, key -> new TreeSet<>()).add(name);
						}
					}
				}
			}
		}

		System.out.println("APPLE looked at so many files in each folder: " + looked);
		found.forEach((folder, files) -> System.out.println("APPLE golden ones in " + folder + ": " + files));
		Set<String> others = found.entrySet().stream().filter(entry -> !Set.of("loot_table", "tags").contains(entry.getKey())).flatMap(entry -> entry.getValue().stream()).collect(Collectors.toCollection(TreeSet::new));
		Set<String> gone = new TreeSet<>(KNOWN);
		gone.removeAll(others);
		others.removeAll(KNOWN);
		helper.assertTrue(others.isEmpty(), "There are golden apples in these too, do they need ours? " + others);
		helper.assertTrue(gone.isEmpty(), "There are no golden apples in these any more: " + gone);
		helper.succeed();
	}

	// Who takes them

	/** What happens when someone uses this on a mob. Both kinds of apples are only called apples in it. */
	private static String outcome(ServerPlayer player, EntityType<?> type, Item item, String state) {
		if (!(type.create(player.level(), EntitySpawnReason.COMMAND) instanceof Mob mob)) {
			return "";
		}

		mob.snapTo(player.position());
		mob.getRandom().setSeed(7);

		if (state.equals("baby")) {
			mob.setBaby(true);
		} else if (state.equals("weak")) {
			mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000));
		} else if (state.equals("tame") || state.equals("tame and hurt")) {
			if (mob instanceof AbstractHorse horse) {
				horse.setTamed(true);
			} else if (mob instanceof TamableAnimal animal) {
				animal.tame(player);
			}
		}

		if (!state.equals("tame")) {
			mob.setHealth(1.0F);
		}

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 3));
		InteractionResult result = player.interactOn(mob, InteractionHand.MAIN_HAND, Vec3.ZERO);
		player.stopRiding();
		player.closeContainer();
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.registryAccess());
		mob.saveWithoutId(saved);
		String outcome = result.getClass().getSimpleName() + " " + result.consumesAction() + ", " + player.getMainHandItem().getCount() + " left, health " + mob.getHealth()
				+ ", converts in " + saved.buildResult().getIntOr("ConversionTime", -1);

		if (mob instanceof AgeableMob ageable) {
			outcome += ", age " + ageable.getAge();
		}

		if (mob instanceof Animal animal) {
			outcome += ", food " + animal.isFood(new ItemStack(item)) + ", love " + animal.getInLoveTime();
		}

		if (mob instanceof AbstractHorse horse) {
			outcome += ", temper " + horse.getTemper() + ", eats " + saved.buildResult().getBooleanOr("EatingHaystack", false);
		}

		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack worn = mob.getItemBySlot(slot);

			if (worn.is(item)) {
				outcome += ", holds " + worn.getCount() + " apples";
			}
		}

		mob.discard();
		return outcome;
	}

	@GameTest
	public void animalsTakeThemLikeGoldenOnes(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Map<String, Set<String>> takers = new TreeMap<>();
		List<String> differences = new ArrayList<>();

		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			for (String state : List.of("grown up", "baby", "weak", "tame", "tame and hurt")) {
				PAIRS.forEach((golden, ours) -> {
					String theirs = outcome(player, type, golden, state);
					String mine = outcome(player, type, ours, state);
					String nothing = outcome(player, type, Items.STICK, state);

					if (!theirs.equals(mine)) {
						differences.add(type.toShortString() + " (" + state + "): " + golden + " " + theirs + ", " + ours + " " + mine);
					}

					if (!theirs.equals(nothing)) {
						takers.computeIfAbsent(type.toShortString(), key -> new TreeSet<>()).add(golden + " " + state);
						System.out.println("APPLE " + type.toShortString() + " (" + state + ") with " + golden + ": " + theirs);
					}
				});
			}
		}

		CoffeeTest.leave(player);
		System.out.println("APPLE takers: " + takers.keySet());
		// Piglins only love gold.
		helper.assertTrue(differences.stream().allMatch(difference -> difference.startsWith("piglin ")), "They take them differently: " + differences);
		helper.assertTrue(takers.keySet().containsAll(Set.of("horse", "donkey", "mule", "zombie_villager")), "Only " + takers.keySet() + " take golden apples");
		helper.succeed();
	}

	/** And what the villager thinks of whoever did it. */
	@GameTest(maxTicks = 120, environment = QualityOfLifeTests.NIGHT)
	public void curesVillagers(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.STONE);
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		List<ZombieVillager> zombies = new ArrayList<>();
		int place = 1;

		for (Item item : List.of(Items.GOLDEN_APPLE, APPLE, ENCHANTED)) {
			ZombieVillager zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE_VILLAGER, new Vec3(place, 1.0, 5.5));
			place += 2;
			zombies.add(zombie);

			for (InteractionHand hand : InteractionHand.values()) {
				player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				player.setItemInHand(hand, new ItemStack(item, 2));
				player.interactOn(zombie, hand, Vec3.ZERO);
				helper.assertTrue(!zombie.isConverting() && player.getItemInHand(hand).getCount() == 2, item + " cures one that is not weak");
			}

			zombie.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000));
			player.interactOn(zombie, InteractionHand.OFF_HAND, Vec3.ZERO);
			helper.assertTrue(zombie.isConverting() == (item != ENCHANTED) && player.getOffhandItem().getCount() == (item == ENCHANTED ? 2 : 1), item + ": " + zombie.isConverting() + " and " + player.getOffhandItem());
			player.interactOn(zombie, InteractionHand.OFF_HAND, Vec3.ZERO);
			helper.assertTrue(player.getOffhandItem().getCount() == (item == ENCHANTED ? 2 : 1), "It takes another one");
		}

		// So that nobody has to wait.
		zombies.get(0).setVillagerConversionTime(20);
		zombies.get(1).setVillagerConversionTime(20);
		helper.startSequence().thenExecuteAfter(100, () -> {
			List<Villager> cured = helper.getEntities(EntityTypes.VILLAGER);
			helper.assertTrue(cured.size() == 2 && !zombies.get(2).isRemoved(), cured.size() + " are cured");
			List<Integer> thanks = cured.stream().map(villager -> villager.getGossips().getReputation(player.getUUID(), type -> type == GossipType.MAJOR_POSITIVE || type == GossipType.MINOR_POSITIVE)).toList();
			helper.assertTrue(thanks.get(0) > 0 && thanks.get(0).equals(thanks.get(1)), "They think " + thanks);
			CoffeeTest.leave(player);
		}).thenSucceed();
	}

	// Recipes

	private static ItemStack[] around(Item middle, Item others) {
		ItemStack[] grid = new ItemStack[9];
		Arrays.setAll(grid, i -> new ItemStack(i == 4 ? middle : others));
		return grid;
	}

	@GameTest
	public void craftedLikeGoldenOnes(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ItemStack golden = CoffeeTest.craft(helper, 3, 3, around(Items.APPLE, Items.GOLD_INGOT));
		ItemStack made = CoffeeTest.craft(helper, 3, 3, around(Items.APPLE, Katanas.PUREST_IRON_INGOT));
		helper.assertTrue(golden.is(Items.GOLDEN_APPLE) && made.is(APPLE) && golden.getCount() == made.getCount(), "It makes " + made);
		helper.assertTrue(CoffeeTest.craft(helper, 3, 3, around(Items.APPLE, Items.IRON_INGOT)).isEmpty() && CoffeeTest.craft(helper, 3, 3, around(Items.GOLDEN_APPLE, Katanas.PUREST_IRON_INGOT)).isEmpty(), "Something else makes one too");
		ItemStack[] grid = around(Items.APPLE, Katanas.PUREST_IRON_INGOT);
		helper.assertTrue(CrafterBlock.getPotentialResults(level, CraftingInput.of(3, 3, List.of(grid))).orElseThrow().value().assemble(CraftingInput.of(3, 3, List.of(grid))).is(APPLE), "A crafter can't make it");

		for (int place = 0; place < 9; place++) {
			ItemStack[] broken = around(Items.APPLE, Katanas.PUREST_IRON_INGOT);
			broken[place] = ItemStack.EMPTY;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, broken).isEmpty(), "It works without place " + place);
			broken[place] = new ItemStack(Items.GOLD_INGOT);
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, broken).isEmpty(), "It works with gold at place " + place);
		}

		// Both are recipes of the same kind, in the same part of the recipe book.
		CraftingRecipe theirs = (CraftingRecipe) recipe(helper, "minecraft:golden_apple").value();
		CraftingRecipe mine = (CraftingRecipe) recipe(helper, "quality_of_life:purest_iron_apple").value();
		helper.assertTrue(theirs.category() == mine.category() && theirs.group().equals(mine.group()) && theirs.showNotification() == mine.showNotification(), "The golden one is in " + theirs.category() + " " + theirs.group());
		helper.succeed();
	}

	private static RecipeHolder<?> recipe(GameTestHelper helper, String name) {
		return helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, Identifier.parse(name))).orElseThrow();
	}

	/** Nobody can make an enchanted one: no recipe of any kind, no anvil, grindstone or enchanting table. */
	@GameTest
	public void enchantedOnesAreOnlyFound(GameTestHelper helper) throws IOException {
		ServerLevel level = helper.getLevel();
		Map<String, Set<String>> uses = new TreeMap<>();

		for (RecipeHolder<?> recipe : level.recipeAccess().getRecipes()) {
			for (Ingredient ingredient : recipe.value().placementInfo().ingredients()) {
				PAIRS.forEach((golden, ours) -> Stream.of(golden, ours).filter(item -> ingredient.test(new ItemStack(item))).forEach(item -> uses.computeIfAbsent(item.toString(), key -> new TreeSet<>()).add(recipe.id().identifier().toString())));
			}
		}

		System.out.println("APPLE recipes: " + uses);

		for (var file : level.getServer().getResourceManager().listResources("recipe", file -> file.getPath().endsWith(".json")).entrySet()) {
			JsonElement result = JsonParser.parseString(file.getValue().readAllAsString()).getAsJsonObject().get("result");
			helper.assertTrue(result == null || !result.toString().contains("enchanted_purest_iron_apple"), file.getKey() + " makes " + result);
		}

		helper.assertTrue(CoffeeTest.craft(helper, 3, 3, around(Items.APPLE, Katanas.PUREST_IRON_INGOT)).is(APPLE) && CoffeeTest.craft(helper, 3, 3, around(APPLE, Katanas.PUREST_IRON_INGOT)).isEmpty() && CoffeeTest.craft(helper, 3, 3, around(Items.ENCHANTED_GOLDEN_APPLE, Katanas.PUREST_IRON_INGOT)).isEmpty(), "There is a way");
		// The thing for banners is the only recipe of the golden one.
		ItemStack pattern = CoffeeTest.craft(helper, 2, 1, new ItemStack(ENCHANTED), new ItemStack(Items.PAPER));
		helper.assertTrue(pattern.is(Items.MOJANG_BANNER_PATTERN) && ItemStack.isSameItemSameComponents(pattern, CoffeeTest.craft(helper, 2, 1, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE), new ItemStack(Items.PAPER))), "With paper it makes " + pattern);
		helper.assertTrue(CoffeeTest.craft(helper, 2, 1, apple(), new ItemStack(Items.PAPER)).isEmpty(), "The regular one makes it too");
		helper.assertTrue(uses.get(Items.GOLDEN_APPLE.toString()).equals(Set.of("quality_of_life:leaping_emerald")) && uses.get(Items.ENCHANTED_GOLDEN_APPLE.toString()).equals(Set.of("minecraft:mojang_banner_pattern")) && uses.get(ENCHANTED.toString()).equals(Set.of("quality_of_life:mojang_banner_pattern")) && !uses.containsKey(APPLE.toString()), "They are used for " + uses);
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (Item item : List.of(Items.ENCHANTED_GOLDEN_APPLE, ENCHANTED, Items.GOLDEN_APPLE, APPLE)) {
			GrindstoneMenu grindstone = new GrindstoneMenu(1, player.getInventory());
			grindstone.getSlot(GrindstoneMenu.INPUT_SLOT).container.setItem(0, new ItemStack(item));
			grindstone.slotsChanged(grindstone.getSlot(GrindstoneMenu.INPUT_SLOT).container);
			helper.assertTrue(grindstone.getSlot(GrindstoneMenu.RESULT_SLOT).getItem().isEmpty() && !grindstone.getSlot(GrindstoneMenu.INPUT_SLOT).mayPlace(new ItemStack(item)) && !new ItemStack(item).isEnchantable(), "Something can be done with " + item);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void recipeUnlocks(GameTestHelper helper) {
		Map<Item, Set<String>> known = Map.of(Katanas.PUREST_IRON_INGOT, Set.of("purest_iron_apple"), Items.APPLE, Set.of(), ENCHANTED, Set.of("mojang_banner_pattern"), APPLE, Set.of());
		known.forEach((item, recipes) -> {
			CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();

			for (String recipe : List.of("purest_iron_apple", "mojang_banner_pattern")) {
				helper.assertTrue(player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(recipe))) == recipes.contains(recipe), "With " + item + " they know the wrong things about " + recipe);
			}

			CoffeeTest.leave(player);
		});
		helper.succeed();
	}

	// Loot

	private static LootParams params(GameTestHelper helper, ContextKeySet set, ServerPlayer player) {
		LootParams.Builder builder = new LootParams.Builder(helper.getLevel());

		if (set.allowed().contains(LootContextParams.ORIGIN)) {
			builder.withParameter(LootContextParams.ORIGIN, player.position());
		}

		if (set.allowed().contains(LootContextParams.THIS_ENTITY)) {
			builder.withParameter(LootContextParams.THIS_ENTITY, player);
		}

		if (set.allowed().contains(LootContextParams.TOOL)) {
			builder.withParameter(LootContextParams.TOOL, ItemStack.EMPTY);
		}

		return builder.create(set);
	}

	/** How many of each apple there are in all of them together, and in how many there is at least one. */
	private static Map<Item, int[]> open(LootTable table, LootParams params, int times) {
		Map<Item, int[]> found = new HashMap<>();
		PAIRS.forEach((golden, ours) -> {
			found.put(golden, new int[2]);
			found.put(ours, new int[2]);
		});

		for (int i = 1; i <= times; i++) {
			Set<Item> here = new HashSet<>();
			table.getRandomItems(params, 31L * i).forEach(stack -> {
				int[] amounts = found.get(stack.getItem());

				if (amounts != null) {
					amounts[0] += stack.getCount();
					amounts[1] += here.add(stack.getItem()) ? 1 : 0;
				}
			});
		}

		return found;
	}

	/** Within what chance does when both are as frequent. The numbers are the same in each run. */
	private static boolean alike(int one, int other) {
		return Math.abs(one - other) <= 4.0 * Math.sqrt(one + other + 1);
	}

	private static JsonElement json(MinecraftServer server, LootTable table) {
		return LootTable.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, server.reloadableRegistries().lookup()), table).getOrThrow();
	}

	/** Each table of the game and of this mod that has golden apples, and that those without them have none of ours either. */
	@GameTest(maxTicks = 200)
	public void foundWhereGoldenOnesAre(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Map<Identifier, JsonElement> raw = new TreeMap<>();
		server.getResourceManager().listResources("loot_table", file -> file.getPath().endsWith(".json")).forEach((file, resource) -> {
			try {
				raw.put(file.withPath(path -> path.substring("loot_table/".length(), path.length() - ".json".length())), JsonParser.parseString(resource.readAllAsString()));
			} catch (IOException exception) {
				throw new RuntimeException(exception);
			}
		});
		// Those with the apples themselves, and then those that open one of these.
		Set<Identifier> direct = raw.entrySet().stream().filter(entry -> entry.getValue().toString().contains("golden_apple\"")).map(Map.Entry::getKey).collect(Collectors.toCollection(TreeSet::new));
		Set<Identifier> all = new TreeSet<>(direct);

		while (raw.entrySet().stream().filter(entry -> all.stream().anyMatch(name -> entry.getValue().toString().contains("\"" + name + "\""))).map(Map.Entry::getKey).filter(all::add).count() > 0) {
			System.out.println("APPLE tables so far: " + all.size());
		}

		System.out.println("APPLE of " + raw.size() + " tables " + direct.size() + " have golden apples and " + (all.size() - direct.size()) + " open one of these: " + all);
		List<String> problems = new ArrayList<>();

		for (Identifier name : raw.keySet()) {
			LootTable table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, name));
			String loaded = json(server, table).toString();

			if (loaded.contains("purest_iron_apple\"") != direct.contains(name)) {
				problems.add(name + " has the wrong apples: " + loaded);
			}

			if (all.contains(name)) {
				Map<Item, int[]> found = open(table, params(helper, table.getParamSet(), player), OPENED);
				PAIRS.forEach((golden, ours) -> {
					int[] theirs = found.get(golden);
					int[] mine = found.get(ours);

					if (theirs[0] + mine[0] > 0) {
						System.out.println("APPLE loot %s: %s in %.2f %% (%d), %s in %.2f %% (%d)".formatted(name, golden, 100.0 * theirs[1] / OPENED, theirs[0], ours, 100.0 * mine[1] / OPENED, mine[0]));
					}

					if (!alike(theirs[0], mine[0]) || !alike(theirs[1], mine[1])) {
						problems.add(name + ": " + Arrays.toString(theirs) + " " + golden + " and " + Arrays.toString(mine) + " " + ours);
					}
				});
			}
		}

		CoffeeTest.leave(player);
		helper.assertTrue(problems.isEmpty(), "In loot: " + problems);
		helper.assertTrue(direct.contains(QualityOfLife.id("chests/mushroom_hut")) && direct.size() > 5, "Too few tables: " + direct);
		helper.succeed();
	}

	/** What comes out of a table when a data pack or a mod has made it. */
	private static LootTable changed(GameTestHelper helper, String name, String pool) {
		HolderLookup.Provider registries = helper.getLevel().getServer().reloadableRegistries().lookup();
		LootTable table = LootTable.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), JsonParser.parseString("{\"type\": \"minecraft:chest\", \"pools\": [" + pool + "]}")).getOrThrow();
		LootTable.Builder builder = FabricLootTableBuilder.copyOf(table);
		LootTableEvents.MODIFY.invoker().modifyLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(name)), builder, LootTableSource.DATA_PACK, registries);
		return builder.build();
	}

	/** Nothing else becomes rarer, and everything that decides over the golden one decides over ours. */
	@GameTest
	public void dataPacksCanChangeLoot(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Map<String, String> pools = Map.of(
				"always five", """
						{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:golden_apple", "modifier": {"type": "minecraft:set_count", "count": 5}}]}""",
				"several rolls, weights and chances", """
						{"rolls": {"type": "minecraft:uniform", "min": 1, "max": 4}, "condition": {"type": "minecraft:random_chance", "chance": 0.5}, "entries": [
							{"type": "minecraft:item", "name": "minecraft:stick", "weight": 6}, {"type": "minecraft:item", "name": "minecraft:enchanted_golden_apple", "weight": 2},
							{"type": "minecraft:item", "name": "minecraft:golden_apple", "weight": 5, "condition": {"type": "minecraft:random_chance", "chance": 0.3}}]}""",
				"the first that fits", """
						{"rolls": 2, "entries": [{"type": "minecraft:alternatives", "children": [
							{"type": "minecraft:item", "name": "minecraft:stick", "condition": {"type": "minecraft:random_chance", "chance": 0.4}}, {"type": "minecraft:item", "name": "minecraft:golden_apple"}]}]}""",
				"a group", """
						{"rolls": 1, "entries": [{"type": "minecraft:group", "children": [{"type": "minecraft:item", "name": "minecraft:golden_apple"}, {"type": "minecraft:item", "name": "minecraft:stick", "weight": 3}]}]}""");

		pools.forEach((name, pool) -> {
			Map<Item, int[]> found = open(changed(helper, "pack:chests/changed", pool), params(helper, LootContextParamSets.CHEST, player), OPENED);
			PAIRS.forEach((golden, ours) -> {
				measured("a changed table with " + name + ": " + Arrays.toString(found.get(golden)) + " " + golden + ", " + Arrays.toString(found.get(ours)) + " " + ours);
				helper.assertTrue(alike(found.get(golden)[0], found.get(ours)[0]) && alike(found.get(golden)[1], found.get(ours)[1]), name + ": " + Arrays.toString(found.get(golden)) + " and " + Arrays.toString(found.get(ours)));
			});
			helper.assertTrue(found.get(Items.GOLDEN_APPLE)[0] > 1000, name + " has too few of them");
		});

		// Without golden apples there are none, and a block that is one gives back only itself.
		LootTable without = changed(helper, "pack:chests/without", "{\"rolls\": 1, \"entries\": [{\"type\": \"minecraft:item\", \"name\": \"minecraft:apple\"}]}");
		LootTable block = changed(helper, "pack:blocks/placed_apple", "{\"rolls\": 1, \"entries\": [{\"type\": \"minecraft:item\", \"name\": \"minecraft:golden_apple\"}]}");
		helper.assertTrue(open(without, params(helper, LootContextParamSets.CHEST, player), 200).get(APPLE)[0] == 0 && open(block, params(helper, LootContextParamSets.CHEST, player), 200).get(APPLE)[0] == 0, "They are where they shouldn't be");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	private static Map<Integer, String> contents(GameTestHelper helper, int x, int z) {
		BaseContainerBlockEntity container = helper.getBlockEntity(new BlockPos(x, 1, z), BaseContainerBlockEntity.class);
		Map<Integer, String> contents = new TreeMap<>();

		for (int i = 0; i < container.getContainerSize(); i++) {
			if (!container.getItem(i).isEmpty()) {
				contents.put(i, container.getItem(i).getCount() + " " + container.getItem(i).getItem());
			}
		}

		return contents;
	}

	/** In the middle of some ancient cities is a chest with a golden apple that has no loot table. */
	@GameTest
	public void besideTheOneInAncientCities(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		StructureTemplate middle = level.getStructureTemplateManager().get(Identifier.withDefaultNamespace("ancient_city/city_center/city_center_2")).orElseThrow();
		BlockPos chest = middle.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.CHEST, false).stream().filter(block -> block.nbt().toString().contains("golden_apple")).findFirst().orElseThrow().pos();
		BlockPos place = helper.absolutePos(new BlockPos(3, 1, 3));
		// Nothing but the chest, or the rest would stand in other tests.
		StructurePlaceSettings settings = new StructurePlaceSettings().setBoundingBox(new BoundingBox(place));
		middle.placeInWorld(level, place.subtract(chest), place.subtract(chest), settings, level.getRandom(), Block.UPDATE_ALL);
		Map<Integer, String> contents = contents(helper, 3, 3);
		System.out.println("APPLE in the chest of an ancient city is " + contents);
		helper.assertTrue(contents.equals(Map.of(13, "1 " + Items.GOLDEN_APPLE, 14, "1 " + APPLE)), "There is " + contents);
		helper.succeed();
	}

	/** Mods and data packs can have such chests too. Nothing in them is replaced, and what somebody saved in their own world stays as it is. */
	@GameTest
	public void chestsInStructures(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Integer, Block> blocks = new TreeMap<>(Map.of(0, Blocks.CHEST, 2, Blocks.DISPENSER, 4, Blocks.BARREL, 6, Blocks.CHEST));
		Map<Integer, Map<Integer, ItemStack>> filled = Map.of(
				0, Map.of(0, new ItemStack(Items.STICK), 26, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 3)),
				2, Map.of(4, new ItemStack(Items.GOLDEN_APPLE, 2), 5, new ItemStack(Items.ARROW)),
				4, IntStream.range(0, 27).boxed().collect(Collectors.toMap(i -> i, i -> new ItemStack(Items.GOLDEN_APPLE))),
				6, Map.of(0, new ItemStack(Items.GOLDEN_APPLE), 1, new ItemStack(Items.GOLDEN_APPLE), 9, new ItemStack(Items.APPLE)));
		blocks.forEach((x, block) -> {
			helper.setBlock(new BlockPos(x, 1, 1), block);
			BaseContainerBlockEntity container = helper.getBlockEntity(new BlockPos(x, 1, 1), BaseContainerBlockEntity.class);
			filled.get(x).forEach(container::setItem);
		});
		BlockPos start = helper.absolutePos(new BlockPos(0, 1, 1));
		Vec3i size = new Vec3i(7, 1, 1);
		StructureTemplate structure = new StructureTemplate();
		structure.fillFromWorld(level, start, size, false, List.of());
		PurestIronApples.addToChests(structure);
		BlockPos place = helper.absolutePos(new BlockPos(0, 1, 3));
		structure.placeInWorld(level, place, place, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);

		StructureTemplateManager structures = level.getStructureTemplateManager();
		Identifier name = QualityOfLife.id("saved_by_somebody");
		structures.getOrCreate(name).fillFromWorld(level, start, size, false, List.of());
		helper.assertTrue(structures.save(name), "It can't be saved");
		structures.remove(name);
		place = helper.absolutePos(new BlockPos(0, 1, 5));
		structures.get(name).orElseThrow().placeInWorld(level, place, place, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);

		Map<Integer, Map<Integer, String>> added = Map.of(0, Map.of(1, "3 " + ENCHANTED), 2, Map.of(6, "2 " + APPLE), 4, Map.of(), 6, Map.of(2, "1 " + APPLE, 3, "1 " + APPLE));

		for (int x : blocks.keySet()) {
			Map<Integer, String> expected = contents(helper, x, 1);
			helper.assertTrue(contents(helper, x, 5).equals(expected), "In the saved one is " + contents(helper, x, 5) + " instead of " + expected);
			expected.putAll(added.get(x));
			helper.assertTrue(contents(helper, x, 3).equals(expected), "There is " + contents(helper, x, 3) + " instead of " + expected);
		}

		helper.succeed();
	}

	// Eating

	/** The effects without the time that has gone by since. */
	private static Map<String, String> effects(ServerPlayer player) {
		Map<String, String> effects = new TreeMap<>();
		player.getActiveEffects().forEach(effect -> effects.put(BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value()).getPath(), (effect.getAmplifier() + 1) + " for " + (effect.getDuration() + 19) / 20));
		return effects;
	}

	/** Holds the button until it is eaten. Returns how long that took. */
	private static int eat(ServerPlayer player) {
		player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
		int ticks = 0;

		while (player.isUsingItem() && ticks < 100) {
			player.doTick();
			ticks++;
		}

		return ticks;
	}

	private static final Map<String, String> REGULAR = Map.of("strength", "1 for 120", "speed", "1 for 120", "silver_hunger", "1 for 120");
	private static final Map<String, String> STRONG = Map.of("strength", "2 for 120", "speed", "2 for 120", "silver_hunger", "4 for 120", "haste", "1 for 300", "jump_boost", "1 for 300");

	@GameTest
	public void eatenLikeGoldenOnes(GameTestHelper helper) {
		for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
			for (int food : List.of(5, 20)) {
				PAIRS.forEach((golden, ours) -> {
					List<String> results = new ArrayList<>();

					for (Item item : List.of(golden, ours)) {
						CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(item, 3));
						player.setGameMode(mode);
						player.getFoodData().setFoodLevel(food);
						player.getFoodData().setSaturation(0.0F);
						int ticks = eat(player);
						results.add(ticks + " ticks, " + player.getMainHandItem().getCount() + " left, " + player.getFoodData().getFoodLevel() + " food and " + player.getFoodData().getSaturationLevel() + " saturation");

						if (item == ours) {
							helper.assertTrue(effects(player).equals(ours == APPLE ? REGULAR : STRONG), ours + " gives " + effects(player));
							helper.assertTrue(SilverHunger.left(player) == (ours == APPLE ? 4 : 16), ours + " gives " + SilverHunger.left(player) + " silver");
							helper.assertTrue(player.getAbsorptionAmount() == 0.0F, "It gives yellow hearts");
						} else {
							helper.assertTrue(SilverHunger.left(player) == 0, "The golden one gives silver");
						}

						CoffeeTest.leave(player);
					}

					measured(mode.getName() + " with " + food + " food, " + ours + ": " + results.get(1));
					helper.assertTrue(results.get(0).equals(results.get(1)), "The golden one: " + results.get(0) + ", ours: " + results.get(1));
				});
			}
		}

		helper.succeed();
	}

	@GameTest
	public void interrupted(GameTestHelper helper) {
		for (String way : List.of("letting go", "another slot", "throwing it away")) {
			CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(ENCHANTED, 2));
			player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);

			for (int i = 0; i < 30; i++) {
				player.doTick();
			}

			helper.assertTrue(player.isUsingItem() && effects(player).isEmpty(), "It went too fast");

			switch (way) {
				case "letting go" -> player.releaseUsingItem();
				case "another slot" -> player.getInventory().setSelectedSlot(5);
				default -> player.drop(true);
			}

			for (int i = 0; i < 10; i++) {
				player.doTick();
			}

			int left = player.getInventory().getNonEquipmentItems().stream().mapToInt(ItemStack::getCount).sum() + CoffeeTest.items(helper).getOrDefault(ENCHANTED, 0);
			helper.assertTrue(!player.isUsingItem() && effects(player).isEmpty() && SilverHunger.left(player) == 0 && left == 2, way + " leaves " + effects(player) + " and " + left + " apples");
			CoffeeTest.clearItems(helper);
			CoffeeTest.leave(player);
		}

		helper.succeed();
	}

	private static void finish(ServerPlayer player, Item item) {
		new ItemStack(item).finishUsingItem(player.level(), player);
	}

	/** Golden and purest iron ones, potions and beacons: what is stronger stays, and nothing ends because of an apple. */
	@GameTest(maxTicks = 80)
	public void effectsTogether(GameTestHelper helper) {
		for (List<Item> order : List.of(List.of(Items.ENCHANTED_GOLDEN_APPLE, ENCHANTED), List.of(ENCHANTED, Items.ENCHANTED_GOLDEN_APPLE))) {
			CoffeeTest.Reader both = CoffeeTest.player(helper, ItemStack.EMPTY);
			order.forEach(item -> finish(both, item));
			Map<String, String> expected = new TreeMap<>(STRONG);
			CoffeeTest.Reader golden = CoffeeTest.player(helper, ItemStack.EMPTY);
			finish(golden, Items.ENCHANTED_GOLDEN_APPLE);
			expected.putAll(effects(golden));
			helper.assertTrue(effects(both).equals(expected) && expected.size() == 9 && both.getAbsorptionAmount() == golden.getAbsorptionAmount(), "Both together give " + effects(both) + " and " + both.getAbsorptionAmount());
			CoffeeTest.leave(golden);
			CoffeeTest.leave(both);
		}

		// The enchanted one and then the regular one: nothing gets weaker. The other way round everything gets stronger.
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		finish(player, ENCHANTED);
		finish(player, APPLE);
		helper.assertTrue(effects(player).equals(STRONG) && SilverHunger.left(player) == 16, "After a regular one they have " + effects(player));
		player.removeAllEffects();
		helper.assertTrue(SilverHunger.left(player) == 0, "Milk leaves the silver");
		finish(player, APPLE);
		finish(player, ENCHANTED);
		helper.assertTrue(effects(player).equals(STRONG) && SilverHunger.left(player) == 16, "After an enchanted one they have " + effects(player));
		CoffeeTest.leave(player);

		// A strong potion for a second, then what the apple gives. A long one of the same strength is not cut short, and neither is a beacon.
		CoffeeTest.Reader potion = CoffeeTest.player(helper, ItemStack.EMPTY);
		potion.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		potion.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20, 2));
		potion.addEffect(new MobEffectInstance(MobEffects.SPEED, 9600));
		potion.addEffect(new MobEffectInstance(MobEffects.HASTE, 340, 1, true, true));
		finish(potion, ENCHANTED);
		helper.assertTrue(effects(potion).get("strength").equals("3 for 1") && effects(potion).get("speed").equals("2 for 120") && effects(potion).get("haste").equals("2 for 17"), "With potions they have " + effects(potion));
		KatanaTest.keepGoing(helper, potion);
		helper.startSequence().thenExecuteAfter(30, () -> {
			helper.assertTrue(effects(potion).get("strength").equals("2 for 119") && potion.getEffect(MobEffects.STRENGTH).getAmplifier() == 1, "After the potion they have " + effects(potion));
			potion.removeEffect(MobEffects.STRENGTH);
			potion.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 9600));
			finish(potion, APPLE);
			helper.assertTrue(potion.getEffect(MobEffects.STRENGTH).getDuration() == 9600, "The apple cuts a potion short");
			CoffeeTest.leave(potion);
		}).thenSucceed();
	}

	/** Milk and death end all of it, like with golden ones. */
	@GameTest
	public void milkAndDeath(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		finish(player, ENCHANTED);
		finish(player, Items.MILK_BUCKET);
		helper.assertTrue(effects(player).isEmpty() && SilverHunger.left(player) == 0, "After milk they have " + effects(player));
		finish(player, ENCHANTED);
		player.kill(helper.getLevel());
		ServerPlayer again = player.level().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
		boolean clean = effects(again).isEmpty() && SilverHunger.left(again) == 0;
		// An old amount must not come back with the next effect.
		again.addEffect(new MobEffectInstance(SilverHunger.EFFECT, 100));
		int next = SilverHunger.left(again);
		leave(again);
		helper.assertTrue(clean && next == SilverHunger.POINTS, "After death they have " + next);
		helper.succeed();
	}

	// Fighting

	/**
	 * Goes four times through the pattern of two katanas, without an apple and with what both of them give. Every click comes as soon as it is
	 * at full strength again, and with Haste that is sooner. Armor stays as it is.
	 */
	private static void fullSpeed(GameTestHelper helper, EntityType<? extends Mob> type, double[] expected) {
		KatanaTest.ground(helper);
		GameTestSequence sequence = helper.startSequence();
		List<Float> all = new ArrayList<>();
		List<Long> ticks = new ArrayList<>();

		for (int strength = 0; strength < 3; strength++) {
			int level = strength;
			Fighter[] player = {null};
			Mob[] target = {null};
			long[] start = {0L};
			sequence.thenExecute(() -> {
				player[0] = KatanaTest.fighter(helper, 1.5, 3.5, KatanaTest.katana(), KatanaTest.katana());
				// A wither shoots all the same.
				player[0].setPermanentlyInvulnerable(true);
				target[0] = helper.spawnWithNoFreeWill(type, new Vec3(3.5, 1.0, 3.5));
				target[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(KatanaTest.HUGE);
				target[0].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
				target[0].setHealth((float) KatanaTest.HUGE);

				if (level > 0) {
					finish(player[0], level == 1 ? APPLE : ENCHANTED);
				}
			}).thenIdle(KatanaTest.READY).thenExecute(() -> start[0] = helper.getTick());

			for (int i = 0; i < 12; i++) {
				sequence.thenExecute(() -> KatanaTest.click(player[0], target[0])).thenWaitUntil(() -> helper.assertTrue(player[0].getAttackStrengthScale(0.5F) >= 1.0F, "The katanas don't get ready"));
			}

			sequence.thenExecute(() -> {
				all.add(KatanaTest.lost(target[0]));
				ticks.add(helper.getTick() - start[0]);
				leave(player[0]);
				target[0].discard();
			}).thenIdle(2);
		}

		sequence.thenExecute(() -> {
			List<Long> minute = IntStream.range(0, 3).mapToObj(i -> Math.round(all.get(i) * 1200.0 / ticks.get(i))).toList();
			measured("12 clicks of two katanas at a " + type.toShortString() + " without an apple, with a regular and with an enchanted one: " + all + " in " + ticks + " ticks, so " + minute + " in a minute");
			// 20 / 2.0 ticks for each click, and with Haste 20 / 2.2, which is 9 for somebody who clicks in whole ticks.
			helper.assertTrue(ticks.equals(List.of(120L, 120L, 108L)), "It took " + ticks);

			for (int i = 0; i < 3 && expected != null; i++) {
				helper.assertTrue(Math.abs(all.get(i) - expected[i]) < 0.01, "It lost " + all);
			}
		}).thenSucceed();
	}

	/** 24 cuts of 6, 9 and 12. */
	@GameTest(maxTicks = 500)
	public void strongerCuts(GameTestHelper helper) {
		fullSpeed(helper, EntityTypes.COW, new double[] {144.0, 216.0, 288.0});
	}

	@GameTest(maxTicks = 500)
	public void strongerCutsForShroomlord(GameTestHelper helper) {
		fullSpeed(helper, Shrooms.SHROOMLORD, null);
	}

	@GameTest(maxTicks = 500)
	public void strongerCutsForWither(GameTestHelper helper) {
		fullSpeed(helper, EntityTypes.WITHER, null);
	}

	/** With Haste their clicks are 9 ticks apart. Some lose a tick or two on their way to the server, and no cut is lost because of that. */
	@GameTest(maxTicks = 200)
	public void fasterClicksThatComeUnevenly(GameTestHelper helper) {
		KatanaTest.ground(helper);
		Fighter player = KatanaTest.twoKatanas(helper);
		Mob cow = KatanaTest.cow(helper);
		ExpectedStep client = new ExpectedStep();
		finish(player, ENCHANTED);
		GameTestSequence sequence = helper.startSequence().thenIdle(KatanaTest.READY);

		for (int pause : new int[] {8, 10, 9, 8, 10, 7, 11, 8, 9, 10}) {
			sequence.thenExecute(() -> KatanaTest.tellAndClick(player, cow, client, 9)).thenIdle(pause);
		}

		sequence.thenExecute(() -> {
			KatanaTest.assertLost(helper, cow, 228.0, "After 10 clicks");
			leave(player);
		}).thenSucceed();
	}

	/** Strength makes a dash stronger by as much as a hit. */
	@GameTest(structure = DashTest.LONG_ROOM)
	public void dashing(GameTestHelper helper) {
		DashTest.floor(helper);
		List<Float> all = new ArrayList<>();

		for (Item apple : List.of(Items.APPLE, APPLE, ENCHANTED)) {
			Fighter player = KatanaTest.fighter(helper, 2.5, 5.5, DashTest.dashKatana(), DashTest.dashKatana());
			Mob hoglin = KatanaTest.target(helper, EntityTypes.HOGLIN, 5.0, 5.5);
			finish(player, apple);
			DashTest.Client client = new DashTest.Client(player);
			helper.assertTrue(client.press(), "They don't dash");

			for (int i = 0; i < 60; i++) {
				client.tick();
			}

			all.add(KatanaTest.lost(hoglin));
			leave(player);
			hoglin.discard();
		}

		measured("the cut of a dash without an apple, with a regular and with an enchanted one: " + all);
		helper.assertTrue(all.equals(List.of(Dash.DAMAGE, Dash.DAMAGE + 3.0F, Dash.DAMAGE + 6.0F)), "It does " + all);
		helper.succeed();
	}
}
