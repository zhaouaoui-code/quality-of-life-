package qualityoflife.test;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.obsidian.ObsidianShuriken;
import qualityoflife.obsidian.ShurikenPouchItem;

public class ShurikenPouchTest {
	private static final Set<ResourceKey<Enchantment>> ALLOWED = Set.of(Enchantments.POWER, Enchantments.PUNCH, Enchantments.FLAME);

	/** The bundle, then four iron ingots, and then the spores of all four kinds. */
	private static List<ItemStack> ingredients(ItemStack bundle) {
		List<ItemStack> grid = new ArrayList<>(Collections.nCopies(5, new ItemStack(Items.IRON_INGOT)));
		grid.set(0, bundle);

		for (MushroomType type : MushroomType.values()) {
			grid.add(new ItemStack(Mushrooms.SPORES.get(type)));
		}

		return grid;
	}

	private static ItemStack craft(GameTestHelper helper, ItemStack bundle) {
		return craft(helper, ingredients(bundle));
	}

	private static ItemStack craft(GameTestHelper helper, List<ItemStack> grid) {
		CraftingInput input = CraftingInput.of(3, 3, grid);
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	private static ItemStack pouch(int shuriken) {
		ItemStack pouch = new ItemStack(Obsidian.SHURIKEN_POUCH);
		pouch.set(Obsidian.POUCH_SHURIKEN, shuriken);
		return pouch;
	}

	private static Holder<Enchantment> enchantment(GameTestHelper helper, ResourceKey<Enchantment> key) {
		return helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
	}

	@GameTest
	public void isCraftedFromAnyEmptyBundle(GameTestHelper helper) {
		int bundles = 0;

		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack bundle = new ItemStack(item);

			if (bundle.is(ItemTags.BUNDLES)) {
				bundles++;
				ItemStack made = craft(helper, bundle);
				helper.assertTrue(made.is(Obsidian.SHURIKEN_POUCH) && made.getCount() == 1 && ShurikenPouchItem.getCount(made) == 0, item + " should make a pouch");
				BundleContents contents = BundleContents.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE),
						JsonParser.parseString("[{\"id\": \"minecraft:diamond\"}]")).getOrThrow();
				helper.assertFalse(contents.isEmpty(), "The bundle should have a diamond in it");
				bundle.set(DataComponents.BUNDLE_CONTENTS, contents);
				helper.assertTrue(craft(helper, bundle).isEmpty(), "A filled " + item + " would lose what is in it");
			}
		}

		helper.assertTrue(bundles == 17, bundles + " bundles");
		helper.assertTrue(craft(helper, new ItemStack(Items.LEATHER)).isEmpty(), "Leather is no bundle");
		helper.succeed();
	}

	/** Nobody has to remember where which spores go. */
	@GameTest
	public void isCraftedInAnyOrder(GameTestHelper helper) {
		List<ItemStack> grid = ingredients(new ItemStack(Items.BUNDLE));
		java.util.Random random = new java.util.Random(7);

		for (int i = 0; i < 200; i++) {
			Collections.shuffle(grid, random);
			helper.assertTrue(craft(helper, grid).is(Obsidian.SHURIKEN_POUCH), "It is not made of " + grid);
		}

		helper.succeed();
	}

	/** Each of the nine is needed. */
	@GameTest
	public void needsFourIngotsAndAllFourSpores(GameTestHelper helper) {
		ItemStack bundle = new ItemStack(Items.BUNDLE);

		for (int slot = 0; slot < 9; slot++) {
			List<ItemStack> grid = ingredients(bundle);
			grid.set(slot, ItemStack.EMPTY);
			helper.assertTrue(craft(helper, grid).isEmpty(), "It works without " + ingredients(bundle).get(slot));
			grid.set(slot, new ItemStack(Items.IRON_NUGGET));
			helper.assertTrue(craft(helper, grid).isEmpty(), "A nugget replaces " + ingredients(bundle).get(slot));
		}

		for (int missing = 5; missing < 9; missing++) {
			for (int twice = 5; twice < 9; twice++) {
				if (missing != twice) {
					List<ItemStack> grid = ingredients(bundle);
					grid.set(missing, grid.get(twice).copy());
					helper.assertTrue(craft(helper, grid).isEmpty(), "It works with twice " + grid.get(twice));
				}
			}
		}

		List<ItemStack> old = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
		old.set(4, bundle);
		List.of(1, 3, 5, 7).forEach(slot -> old.set(slot, new ItemStack(Items.IRON_INGOT)));
		helper.assertTrue(craft(helper, old).isEmpty(), "It works without any spores");
		helper.succeed();
	}

	@GameTest
	public void holdsSixteenShurikenAndNothingElse(GameTestHelper helper) {
		helper.assertTrue(new ItemStack(Obsidian.SHURIKEN).getMaxStackSize() == 3, "Three shuriken a stack");
		ItemStack pouch = new ItemStack(Obsidian.SHURIKEN_POUCH);
		helper.assertTrue(pouch.getMaxStackSize() == 1, "Pouches should not stack");

		for (int i = 1; i <= 5; i++) {
			ItemStack shuriken = new ItemStack(Obsidian.SHURIKEN, 3);
			helper.assertTrue(ShurikenPouchItem.putIn(pouch, shuriken) && shuriken.isEmpty() && ShurikenPouchItem.getCount(pouch) == i * 3, "Stack " + i);
		}

		ItemStack last = new ItemStack(Obsidian.SHURIKEN, 3);
		helper.assertTrue(ShurikenPouchItem.putIn(pouch, last) && last.getCount() == 2 && ShurikenPouchItem.getCount(pouch) == 16, "Only one more fits");
		helper.assertFalse(ShurikenPouchItem.putIn(pouch, last), "It is full");
		helper.assertTrue(last.getCount() == 2 && ShurikenPouchItem.getCount(pouch) == 16, "Nothing should be lost");
		helper.succeed();
	}

	/** On an enchanting table and on an anvil. */
	@GameTest
	public void takesPowerPunchAndFlameOnly(GameTestHelper helper) {
		var enchantments = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		ItemStack pouch = pouch(5);

		enchantments.listElements().forEach(enchantment -> {
			boolean allowed = ALLOWED.contains(enchantment.key());

			for (EnchantingContext context : EnchantingContext.values()) {
				helper.assertTrue(pouch.canBeEnchantedWith(enchantment, context) == allowed, enchantment.key() + " " + context);
			}
		});

		Set<ResourceKey<Enchantment>> offered = new HashSet<>();

		for (int power = 1; power <= 50; power++) {
			for (EnchantmentInstance instance : EnchantmentHelper.getAvailableEnchantmentResults(power, pouch, enchantments.getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE).stream())) {
				offered.add(instance.enchantment().unwrapKey().orElseThrow());
			}
		}

		helper.assertTrue(offered.equals(ALLOWED), "The enchanting table offers " + offered);
		helper.succeed();
	}

	@GameTest
	public void takesBooksOnAnAnvil(GameTestHelper helper) {
		BlockPos anvil = new BlockPos(1, 1, 1);
		helper.setBlock(anvil, Blocks.ANVIL);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// In creative mode every enchantment goes on everything.
		player.setGameMode(GameType.SURVIVAL);
		player.giveExperienceLevels(50);
		AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(anvil)));

		for (ResourceKey<Enchantment> key : ALLOWED) {
			Holder<Enchantment> enchantment = enchantment(helper, key);
			int level = enchantment.value().getMaxLevel();
			menu.getSlot(0).set(pouch(9));
			menu.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(enchantment, level)));
			ItemStack result = menu.getSlot(2).getItem();
			helper.assertTrue(result.is(Obsidian.SHURIKEN_POUCH) && ShurikenPouchItem.getCount(result) == 9, key + " should keep the pouch and what is in it");
			helper.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(enchantment, result) == level && result.hasFoil(), key + " should be on it");
			helper.assertTrue(menu.getCost() > 0 && menu.getCost() < 40, key + " costs " + menu.getCost());
		}

		for (ResourceKey<Enchantment> key : List.of(Enchantments.INFINITY, Enchantments.UNBREAKING, Enchantments.MENDING, Enchantments.SHARPNESS)) {
			menu.getSlot(0).set(pouch(9));
			menu.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(enchantment(helper, key), 1)));
			helper.assertTrue(menu.getSlot(2).getItem().isEmpty(), key + " does not belong on a pouch");
		}

		// Joining two pouches would lose the shuriken in the second one.
		menu.getSlot(0).set(pouch(9));
		menu.getSlot(1).set(pouch(16));
		helper.assertTrue(menu.getSlot(2).getItem().isEmpty(), "Two pouches can't be joined");
		menu.getSlot(0).set(ItemStack.EMPTY);
		menu.getSlot(1).set(ItemStack.EMPTY);
		helper.succeed();
	}

	@GameTest
	public void dropsWhatIsInItWhenDestroyed(GameTestHelper helper) {
		helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
		Vec3 pos = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		ItemEntity dropped = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, pouch(16));
		helper.getLevel().addFreshEntity(dropped);
		dropped.hurtServer(helper.getLevel(), helper.getLevel().damageSources().cactus(), 100.0F);
		helper.assertTrue(dropped.isRemoved(), "The pouch should be gone");
		int count = helper.getEntities(EntityTypes.ITEM).stream().map(ItemEntity::getItem).filter(stack -> stack.is(Obsidian.SHURIKEN)).mapToInt(ItemStack::getCount).sum();
		helper.assertTrue(count == 16, count + " shuriken dropped");
		helper.succeed();
	}

	/** Thrown from an enchanted pouch, it shimmers, also after the world was saved. */
	@GameTest
	public void enchantedPouchMakesShurikenGleam(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LivingEntity thrower = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 1));
		ItemStack enchanted = pouch(4);
		enchanted.enchant(enchantment(helper, Enchantments.PUNCH), 1);
		ItemStack shuriken = new ItemStack(Obsidian.SHURIKEN);
		helper.assertFalse(new ObsidianShuriken(level, thrower, shuriken, null).gleams(), "By hand");
		helper.assertFalse(new ObsidianShuriken(level, thrower, shuriken, pouch(4)).gleams(), "From a plain pouch");
		ObsidianShuriken thrown = new ObsidianShuriken(level, thrower, shuriken, enchanted);
		helper.assertTrue(thrown.gleams(), "From an enchanted pouch");
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		thrown.saveWithoutId(output);
		ObsidianShuriken loaded = new ObsidianShuriken(Obsidian.THROWN_SHURIKEN, level);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
		helper.assertTrue(loaded.gleams(), "After loading");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void oneInFourBreaksOnBlocks(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 7, 0)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		breaks(helper, false);
	}

	@GameTest(maxTicks = 60)
	public void oneInFourBreaksOnMobs(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(3, 1, 2));
		breaks(helper, true);
	}

	private static void breaks(GameTestHelper helper, boolean mob) {
		int amount = 400;
		LivingEntity thrower = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(6, 1, 6));
		List<ObsidianShuriken> thrown = new ArrayList<>();

		for (int i = 0; i < amount; i++) {
			ObsidianShuriken shuriken = new ObsidianShuriken(helper.getLevel(), thrower, new ItemStack(Obsidian.SHURIKEN), null);
			shuriken.setPos(helper.absoluteVec(new Vec3(3.5, 2.5, 4.5)));
			Vec3 way = helper.absoluteVec(new Vec3(3.5, 2.5, 0.0)).subtract(helper.absoluteVec(new Vec3(3.5, 2.5, 4.5)));
			shuriken.shoot(way.x, way.y, way.z, 2.0F, 0.0F);
			helper.getLevel().addFreshEntity(shuriken);
			thrown.add(shuriken);
		}

		helper.runAfterDelay(30, () -> {
			long left = thrown.stream().filter(shuriken -> !shuriken.isRemoved()).count();
			thrown.forEach(ObsidianShuriken::discard);
			// Three quarters are 300, and chance alone stays within 40 of that.
			helper.assertTrue(left > 260 && left < 340, left + " of " + amount + " are left after hitting a " + (mob ? "mob" : "wall"));

			if (mob) {
				LivingEntity golem = helper.findOneEntity(EntityTypes.IRON_GOLEM);
				helper.assertTrue(golem.getHealth() < golem.getMaxHealth() && golem.getArrowCount() == 0, "It should be hurt, with nothing stuck in it");
			}

			helper.succeed();
		});
	}
}
