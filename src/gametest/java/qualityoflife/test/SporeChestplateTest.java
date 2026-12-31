package qualityoflife.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;
import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.Shrooms;
import qualityoflife.shroom.SporeChestplate;
import qualityoflife.shroom.SporeChestplate.Help;

/** Tests of the spore chestplate on a server. */
public class SporeChestplateTest {
	private static final Vec3 PLACE = new Vec3(3.5, 2.0, 3.5);

	// Helpers

	private static ItemStack chestplate() {
		return new ItemStack(Shrooms.SPORE_CHESTPLATE);
	}

	/** With only its last durability. */
	private static ItemStack broken() {
		ItemStack stack = chestplate();
		stack.setDamageValue(stack.getMaxDamage() - 1);
		return stack;
	}

	/** Nothing in the game goes on for them by itself: their effects don't run out, and they don't heal. */
	private static ServerPlayer wearer(GameTestHelper helper, float health) {
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		player.setItemSlot(EquipmentSlot.CHEST, chestplate());
		player.setHealth(health);
		return player;
	}

	/** How often it helped someone who had this health before. Instant health leaves no effect, but it heals. */
	private static int helps(LivingEntity player, float before) {
		return player.getActiveEffects().size() + (player.getHealth() > before ? 1 : 0);
	}

	private static void assertHelps(GameTestHelper helper, ServerPlayer player, float before, int expected, String when) {
		int helps = helps(player, before);
		helper.assertTrue(helps == expected, when + " it helped " + helps + " times instead of " + expected + ": " + player.getActiveEffects() + ", health " + player.getHealth());
	}

	/** Sets the health, and tells how often it helps because of that. */
	private static void assertHelpsAt(GameTestHelper helper, ServerPlayer player, float health, int expected, String when) {
		player.removeAllEffects();
		player.setHealth(health);
		// More than one tick, so that it would be noticed if it went on.
		SporeChestplate.update(player);
		SporeChestplate.update(player);
		assertHelps(helper, player, health, expected, when);
	}

	private static void leave(GameTestHelper helper, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			helper.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	private static ItemStack smith(GameTestHelper helper, Item template, ItemStack base, Item addition) {
		SmithingRecipeInput input = new SmithingRecipeInput(new ItemStack(template), base, new ItemStack(addition));
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.SMITHING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	private static List<Item> items(String ending) {
		return BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getPath().endsWith(ending)).toList();
	}

	// The item

	/** As durable as netherite, and it protects better than iron, but worse than diamond. */
	@GameTest
	public void isBetweenIronAndDiamond(GameTestHelper helper) {
		ItemStack stack = chestplate();
		helper.assertTrue(stack.getMaxDamage() == new ItemStack(Items.NETHERITE_CHESTPLATE).getMaxDamage() && stack.getMaxDamage() == 592, "Durability " + stack.getMaxDamage());
		helper.assertTrue(value(stack, true) == 7.0 && value(stack, false) == 1.0, "Armor " + value(stack, true) + ", toughness " + value(stack, false));

		for (boolean armor : new boolean[] {true, false}) {
			double iron = value(new ItemStack(Items.IRON_CHESTPLATE), armor);
			double diamond = value(new ItemStack(Items.DIAMOND_CHESTPLATE), armor);
			helper.assertTrue(iron < value(stack, armor) && value(stack, armor) < diamond, "It should be between " + iron + " and " + diamond);
		}

		helper.assertTrue(stack.get(DataComponents.DAMAGE_RESISTANT).isResistantTo(helper.getLevel().damageSources().lava()), "It burns");
		helper.assertTrue(stack.getMaxStackSize() == 1, "It stacks");
		helper.assertTrue(stack.get(DataComponents.EQUIPPABLE).slot() == EquipmentSlot.CHEST, "It is worn in the wrong place");
		helper.succeed();
	}

	private static double value(ItemStack stack, boolean armor) {
		return stack.get(DataComponents.ATTRIBUTE_MODIFIERS).compute(armor ? Attributes.ARMOR : Attributes.ARMOR_TOUGHNESS, 0.0, EquipmentSlot.CHEST);
	}

	/** The game enchants whatever is in its tag for chestplates, so this one is only in the one for trims. */
	@GameTest
	public void isInNoTagOfEnchantments(GameTestHelper helper) {
		helper.assertTrue(chestplate().is(ItemTags.TRIMMABLE_ARMOR), "It can not be trimmed");
		helper.assertFalse(chestplate().is(ItemTags.CHEST_ARMOR), "It is among the ordinary chestplates");
		List<String> tags = chestplate().tags().map(tag -> tag.location().getPath()).filter(tag -> tag.contains("enchantable")).toList();
		helper.assertTrue(tags.isEmpty(), "It is in " + tags);
		helper.assertTrue(new ItemStack(Items.NETHERITE_CHESTPLATE).tags().anyMatch(tag -> tag.location().getPath().startsWith("enchantable/")), "The tags of the game have other names");
		helper.succeed();
	}

	@GameTest
	public void takesEveryTrim(GameTestHelper helper) {
		List<Item> templates = items("_armor_trim_smithing_template");
		List<Item> materials = BuiltInRegistries.ITEM.stream().filter(item -> new ItemStack(item).is(ItemTags.TRIM_MATERIALS)).toList();
		helper.assertTrue(templates.size() >= 18 && materials.size() >= 11, templates.size() + " templates and " + materials.size() + " materials");
		Set<ArmorTrim> trims = new HashSet<>();

		for (Item template : templates) {
			for (Item material : materials) {
				ItemStack trimmed = smith(helper, template, chestplate(), material);
				ArmorTrim trim = trimmed.get(DataComponents.TRIM);
				helper.assertTrue(trimmed.is(Shrooms.SPORE_CHESTPLATE) && trim != null, template + " with " + material + " makes " + trimmed);
				trims.add(trim);
			}
		}

		helper.assertTrue(trims.size() == templates.size() * materials.size(), "Only " + trims.size() + " different trims");
		helper.succeed();
	}

	/** Or nobody would want netherite any more. Not one of all the enchantments that there are fits, and no curse either. */
	@GameTest
	public void takesNoEnchantment(GameTestHelper helper) {
		ItemStack stack = chestplate();
		var enchantments = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		helper.assertFalse(stack.has(DataComponents.ENCHANTABLE) || stack.isEnchantable(), "It is enchantable");
		helper.assertTrue(enchantments.listElements().count() > 30, "There are too few enchantments");
		enchantments.listElements().forEach(enchantment -> {
			helper.assertFalse(enchantment.value().isSupportedItem(stack) || enchantment.value().isPrimaryItem(stack) || enchantment.value().canEnchant(stack), enchantment.key() + " fits");

			for (EnchantingContext context : EnchantingContext.values()) {
				helper.assertFalse(stack.canBeEnchantedWith(enchantment, context), enchantment.key() + " fits: " + context);
			}
		});

		for (int power = 1; power <= 50; power++) {
			List<EnchantmentInstance> offered = EnchantmentHelper.getAvailableEnchantmentResults(power, stack, enchantments.listElements().map(enchantment -> enchantment));
			helper.assertTrue(offered.isEmpty(), "With power " + power + " there is " + offered);
		}

		helper.succeed();
	}

	@GameTest
	public void anEnchantingTableOffersNothing(GameTestHelper helper) {
		BlockPos table = new BlockPos(2, 1, 2);
		helper.setBlock(table, Blocks.ENCHANTING_TABLE);
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		EnchantmentMenu menu = new EnchantmentMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(table)));
		menu.getSlot(0).set(new ItemStack(Items.NETHERITE_CHESTPLATE));
		helper.assertTrue(menu.costs[0] > 0, "It offers nothing for netherite either");
		menu.getSlot(0).set(chestplate());
		helper.assertTrue(Arrays.stream(menu.costs).allMatch(cost -> cost == 0), "It offers something for " + Arrays.toString(menu.costs) + " levels");
		menu.getSlot(0).set(ItemStack.EMPTY);
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void isRepairedInAnAnvilButTakesNoBooks(GameTestHelper helper) {
		BlockPos anvil = new BlockPos(2, 1, 2);
		helper.setBlock(anvil, Blocks.ANVIL);
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		// In creative mode every enchantment goes on everything.
		player.setGameMode(GameType.SURVIVAL);
		player.giveExperienceLevels(50);
		AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(anvil)));
		ItemStack damaged = chestplate();
		damaged.setDamageValue(400);

		menu.getSlot(0).set(damaged.copy());
		menu.getSlot(1).set(new ItemStack(Mushrooms.TISSUE));
		helper.assertTrue(menu.getSlot(2).getItem().is(Shrooms.SPORE_CHESTPLATE), "Tissue does not repair it");
		List<Item> others = new ArrayList<>(List.of(Items.RED_MUSHROOM_BLOCK, Items.BROWN_MUSHROOM_BLOCK, Items.RED_MUSHROOM, Items.BROWN_MUSHROOM, Items.MUSHROOM_STEM,
				Items.NETHERITE_INGOT, Items.DIAMOND, Items.IRON_INGOT, Items.LEATHER));
		others.addAll(Mushrooms.SPORES.values());
		others.addAll(Mushrooms.CAPS.values());

		for (Item item : others) {
			menu.getSlot(0).set(damaged.copy());
			menu.getSlot(1).set(new ItemStack(item));
			helper.assertTrue(menu.getSlot(2).getItem().isEmpty(), item + " should not repair it");
		}

		helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(enchantment -> {
			menu.getSlot(0).set(chestplate());
			menu.getSlot(1).set(EnchantmentHelper.createBook(new EnchantmentInstance(enchantment, enchantment.value().getMaxLevel())));
			helper.assertTrue(menu.getSlot(2).getItem().isEmpty(), "A book with " + enchantment.key() + " makes " + menu.getSlot(2).getItem());

			// Or this test would say nothing.
			if (enchantment.is(Enchantments.PROTECTION) || enchantment.is(Enchantments.MENDING) || enchantment.is(Enchantments.UNBREAKING)
					|| enchantment.is(Enchantments.BINDING_CURSE) || enchantment.is(Enchantments.VANISHING_CURSE)) {
				menu.getSlot(0).set(new ItemStack(Items.NETHERITE_CHESTPLATE));
				helper.assertFalse(menu.getSlot(2).getItem().isEmpty(), "A book with " + enchantment.key() + " does nothing to netherite either");
			}
		});
		menu.getSlot(0).set(ItemStack.EMPTY);
		menu.getSlot(1).set(ItemStack.EMPTY);
		leave(helper, player);
		helper.succeed();
	}

	/** Like with iron and its ingots, each piece gives back a quarter of what it has when new, and costs a level. */
	@GameTest
	public void eachPieceOfTissueRepairsAQuarter(GameTestHelper helper) {
		BlockPos anvil = new BlockPos(2, 1, 2);
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		player.giveExperienceLevels(50);

		for (int pieces = 1; pieces <= 6; pieces++) {
			// Each time a new one, because they wear out.
			helper.setBlock(anvil, Blocks.ANVIL);
			AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(anvil)));
			ItemStack damaged = chestplate();
			damaged.setDamageValue(590);
			menu.getSlot(0).set(damaged);
			menu.getSlot(1).set(new ItemStack(Mushrooms.TISSUE, pieces));
			// Four are enough, and the others stay in the anvil.
			int used = Math.min(pieces, 4);
			int damage = Math.max(590 - used * 148, 0);
			ItemStack result = menu.getSlot(2).getItem();
			helper.assertTrue(result.is(Shrooms.SPORE_CHESTPLATE) && result.getDamageValue() == damage, pieces + " pieces make " + result + " with damage " + result.getDamageValue() + " instead of " + damage);
			helper.assertTrue(menu.getCost() == used, pieces + " pieces cost " + menu.getCost() + " levels");
			int levels = player.experienceLevel;
			menu.clicked(2, 0, ContainerInput.PICKUP, player);
			helper.assertTrue(menu.getCarried().is(Shrooms.SPORE_CHESTPLATE) && menu.getCarried().getDamageValue() == damage, "It gave " + menu.getCarried());
			helper.assertTrue(menu.getSlot(0).getItem().isEmpty() && menu.getSlot(1).getItem().getCount() == pieces - used, menu.getSlot(1).getItem() + " is left of " + pieces);
			helper.assertTrue(player.experienceLevel == levels - used, "It took " + (levels - player.experienceLevel) + " levels");
			menu.getSlot(1).set(ItemStack.EMPTY);
			menu.setCarried(ItemStack.EMPTY);
		}

		leave(helper, player);
		helper.succeed();
	}

	/** As with all armor: two worn ones make a better one. */
	@GameTest
	public void twoWornOnesMakeOneInAnAnvil(GameTestHelper helper) {
		BlockPos anvil = new BlockPos(2, 1, 2);
		helper.setBlock(anvil, Blocks.ANVIL);
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		player.giveExperienceLevels(50);
		AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(anvil)));

		for (int slot = 0; slot < 2; slot++) {
			ItemStack damaged = chestplate();
			damaged.setDamageValue(400);
			menu.getSlot(slot).set(damaged);
		}

		ItemStack result = menu.getSlot(2).getItem();
		// What both have left together, and a little more.
		helper.assertTrue(result.is(Shrooms.SPORE_CHESTPLATE) && result.getDamageValue() < 400 - (592 - 400), "Two make " + result + " with damage " + result.getDamageValue());
		menu.getSlot(0).set(ItemStack.EMPTY);
		menu.getSlot(1).set(ItemStack.EMPTY);
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void takesNoAlloy(GameTestHelper helper) {
		for (Item alloy : List.of(Metallurgy.FIREPROOF_NETHERITE_INGOT, Metallurgy.LEAPING_EMERALD, Metallurgy.SEA_STONE)) {
			CraftingInput input = CraftingInput.of(2, 1, List.of(chestplate(), new ItemStack(alloy)));
			helper.assertTrue(helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).isEmpty(), "It can be crafted together with " + alloy);
		}

		helper.succeed();
	}

	/** They only care about gold. */
	@GameTest
	public void doesNotCalmPiglins(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		helper.assertFalse(PiglinAi.isWearingSafeArmor(player), "Piglins like it");
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.GOLDEN_CHESTPLATE));
		helper.assertTrue(PiglinAi.isWearingSafeArmor(player), "Piglins should like gold");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void isDroppedByTheShroomlord(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, QualityOfLife.id("entities/shroomlord")));
		// He doesn't look at whose loot it is, so anybody will do. No player had to do it.
		LivingEntity somebody = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 1));
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, somebody).withParameter(LootContextParams.ORIGIN, somebody.position())
				.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().fall()).create(LootContextParamSets.ENTITY);
		RandomSource random = RandomSource.create(1L);

		for (int i = 0; i < 100; i++) {
			Map<String, Integer> drops = new HashMap<>();
			table.getRandomItems(params, random).forEach(stack -> drops.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum));
			helper.assertTrue(drops.size() == 7 && drops.getOrDefault("quality_of_life:spore_chestplate", 0) == 1, "He drops " + drops);

			for (String kind : List.of("brown", "red", "warped", "crimson")) {
				int spores = drops.getOrDefault("quality_of_life:" + kind + "_spores", 0);
				helper.assertTrue(spores >= 2 && spores <= 5, "He drops " + drops);
			}

			for (String kind : List.of("brown", "red")) {
				int mushrooms = drops.getOrDefault("minecraft:" + kind + "_mushroom", 0);
				helper.assertTrue(mushrooms >= 3 && mushrooms <= 6, "He drops " + drops);
			}
		}

		helper.succeed();
	}

	// When it helps

	@GameTest
	public void helpsOnceBelowTwoHeartsAndOnceBelowOne(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		assertHelpsAt(helper, player, 20.0F, 0, "With full health");
		assertHelpsAt(helper, player, 4.5F, 0, "Above two hearts");
		assertHelpsAt(helper, player, 4.0F, 0, "At exactly two hearts");
		assertHelpsAt(helper, player, 3.0F, 1, "Below two hearts");
		assertHelpsAt(helper, player, 2.5F, 0, "A bit further down");
		assertHelpsAt(helper, player, 2.0F, 0, "At exactly one heart");
		assertHelpsAt(helper, player, 1.0F, 1, "Below one heart");
		assertHelpsAt(helper, player, 0.5F, 0, "Almost dead");
		leave(helper, player);
		helper.succeed();
	}

	/** Real damage, and nobody calls anything: the game has to notice it in the next tick. */
	@GameTest(maxTicks = 40)
	public void helpsAfterDamage(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		// Magic doesn't care about armor.
		player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 17.0F);
		helper.assertTrue(player.getHealth() == 3.0F, "The health is " + player.getHealth());
		helper.runAfterDelay(3, () -> {
			assertHelps(helper, player, 3.0F, 1, "After damage");
			leave(helper, player);
			helper.succeed();
		});
	}

	/** With every one of many players, because what they get is random. */
	@GameTest
	public void helpsTwiceInDifferentWaysAfterOneHardHit(GameTestHelper helper) {
		for (int i = 0; i < 12; i++) {
			ServerPlayer player = wearer(helper, 1.0F);
			SporeChestplate.update(player);
			assertHelps(helper, player, 1.0F, 2, "After a hard hit");
			SporeChestplate.update(player);
			assertHelps(helper, player, 1.0F, 2, "A tick later");
			leave(helper, player);
		}

		helper.succeed();
	}

	/** The second one is never the same as the first, although the first one is over. */
	@GameTest
	public void remembersWhatTheOtherOneWas(GameTestHelper helper) {
		for (int i = 0; i < 12; i++) {
			ServerPlayer player = wearer(helper, 3.0F);
			SporeChestplate.update(player);
			List<?> first = player.getActiveEffects().stream().map(MobEffectInstance::getEffect).toList();
			player.removeAllEffects();
			player.setHealth(1.0F);
			SporeChestplate.update(player);
			assertHelps(helper, player, 1.0F, 1, "The second time");
			helper.assertTrue(player.getActiveEffects().stream().map(MobEffectInstance::getEffect).noneMatch(first::contains), "It gave " + first + " twice");
			leave(helper, player);
		}

		helper.succeed();
	}

	@GameTest
	public void helpsWhoPutsItOnWhenHurt(GameTestHelper helper) {
		ServerPlayer player = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		player.setHealth(3.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 0, "Without a chestplate");
		// Neither in the hands nor in the bag.
		player.setItemSlot(EquipmentSlot.MAINHAND, chestplate());
		player.setItemSlot(EquipmentSlot.OFFHAND, chestplate());
		player.getInventory().setItem(20, chestplate());
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 0, "When another chestplate is worn");
		player.setItemSlot(EquipmentSlot.CHEST, chestplate());
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 1, "When it is worn");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void doesNothingInCreativeMode(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 1.0F);
		player.setGameMode(GameType.CREATIVE);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 0, "In creative mode");
		player.setGameMode(GameType.SPECTATOR);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 0, "In spectator mode");
		player.setGameMode(GameType.ADVENTURE);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "In adventure mode");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void helpsNoMonsters(GameTestHelper helper) {
		LivingEntity husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		husk.setItemSlot(EquipmentSlot.CHEST, chestplate());
		husk.setHealth(1.0F);
		helper.runAfterDelay(5, () -> {
			assertNoHelp(helper, husk);
			helper.succeed();
		});
	}

	private static void assertNoHelp(GameTestHelper helper, LivingEntity entity) {
		helper.assertTrue(helps(entity, 1.0F) == 0, "It helped " + entity.getType() + ": " + entity.getActiveEffects());
	}

	@GameTest
	public void costsNoDurability(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 1.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "After a hard hit");
		helper.assertTrue(player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 0, "It is damaged");
		leave(helper, player);
		helper.succeed();
	}

	// Nobody can go up and down and never die

	/** Going up and down within a minute does nothing, and after that it helps once more. */
	@GameTest(maxTicks = 1300)
	public void helpsAgainAfterAMinute(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 3.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 1, "Below two hearts");

		for (int delay : new int[] {20, 200, 620, SporeChestplate.RECOVERY_TICKS - 20}) {
			helper.runAfterDelay(delay, () -> {
				assertHelpsAt(helper, player, 20.0F, 0, "Healed after " + delay + " ticks");
				assertHelpsAt(helper, player, 3.0F, 0, "Hurt again after " + delay + " ticks");
			});
		}

		helper.runAfterDelay(SporeChestplate.RECOVERY_TICKS - 10, () -> player.setHealth(20.0F));
		helper.runAfterDelay(SporeChestplate.RECOVERY_TICKS + 10, () -> {
			assertHelpsAt(helper, player, 3.0F, 1, "A minute later");
			assertHelpsAt(helper, player, 20.0F, 0, "Healed");
			assertHelpsAt(helper, player, 3.0F, 0, "Right after that");
			// This one had not been needed until now.
			assertHelpsAt(helper, player, 1.0F, 1, "Below one heart for the first time");
			leave(helper, player);
			helper.succeed();
		});
	}

	/** Who stays down gets nothing more, however long it takes. */
	@GameTest(maxTicks = 1400)
	public void helpsAgainOnlyAfterGettingBetter(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 1.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "After a hard hit");
		player.removeAllEffects();
		player.setHealth(1.0F);

		helper.runAfterDelay(SporeChestplate.RECOVERY_TICKS + 60, () -> {
			assertHelpsAt(helper, player, 1.0F, 0, "Still down");
			// Above one heart, but not above two.
			assertHelpsAt(helper, player, 3.0F, 0, "A bit better");
			assertHelpsAt(helper, player, 1.0F, 1, "Only the second step recovered, so");
			assertHelpsAt(helper, player, 20.0F, 0, "Healed");
			assertHelpsAt(helper, player, 3.0F, 1, "Now the first step recovered too, so");
			leave(helper, player);
			helper.succeed();
		});
	}

	/** It is the wearer who has to recover, and not the chestplate. */
	@GameTest
	public void anotherOneDoesNotHelpEither(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 3.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 1, "Below two hearts");
		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		assertHelpsAt(helper, player, 20.0F, 0, "Taken off");
		player.setItemSlot(EquipmentSlot.CHEST, chestplate());
		assertHelpsAt(helper, player, 3.0F, 0, "With another one");
		leave(helper, player);
		helper.succeed();
	}

	/** Leaving the game and coming back, or coming home from the End, changes nothing. Whoever died starts fresh. */
	@GameTest
	public void isRememberedUntilDeath(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 1.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "After a hard hit");
		player.setHealth(1.0F);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		player.saveWithoutId(output);
		ServerPlayer loaded = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		helper.assertTrue(loaded.getItemBySlot(EquipmentSlot.CHEST).is(Shrooms.SPORE_CHESTPLATE), "It is not worn after loading");
		assertHelpsAt(helper, loaded, 1.0F, 0, "After loading");

		ServerPlayer fromTheEnd = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		fromTheEnd.restoreFrom(player, true);
		// What was attached to a player moves on when they are back, not together with their things.
		ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(player, fromTheEnd, true);
		fromTheEnd.setItemSlot(EquipmentSlot.CHEST, chestplate());
		assertHelpsAt(helper, fromTheEnd, 1.0F, 0, "After the End");

		ServerPlayer afterDeath = ThorsHammerTest.player(helper, PLACE, ItemStack.EMPTY);
		afterDeath.restoreFrom(player, false);
		ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(player, afterDeath, false);
		afterDeath.setItemSlot(EquipmentSlot.CHEST, chestplate());
		assertHelpsAt(helper, afterDeath, 1.0F, 2, "After dying");
		List.of(player, loaded, fromTheEnd, afterDeath).forEach(ServerPlayer::discard);
		helper.succeed();
	}

	// When it is broken

	/** Neither of the two steps is used up by that. As soon as it is a bit better, it helps. */
	@GameTest
	public void doesNotHelpWhenItIsBroken(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		player.setItemSlot(EquipmentSlot.CHEST, broken());

		for (float health : new float[] {20.0F, 3.0F, 1.0F, 20.0F, 1.0F}) {
			assertHelpsAt(helper, player, health, 0, "Broken, with " + health + " health");
		}

		ItemStack stack = player.getItemBySlot(EquipmentSlot.CHEST);
		stack.setDamageValue(stack.getMaxDamage() - 2);
		assertHelpsAt(helper, player, 3.0F, 1, "With one more durability, below two hearts");
		stack.setDamageValue(stack.getMaxDamage() - 1);
		assertHelpsAt(helper, player, 1.0F, 0, "Broken again, below one heart");
		stack.setDamageValue(0);
		assertHelpsAt(helper, player, 1.0F, 1, "As good as new, below one heart");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void whatItGaveGoesOnWhenItBreaks(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 1.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "After a hard hit");
		Set<MobEffectInstance> effects = new HashSet<>();
		player.getActiveEffects().forEach(effect -> effects.add(new MobEffectInstance(effect)));
		float absorption = player.getAbsorptionAmount();
		ItemStack stack = player.getItemBySlot(EquipmentSlot.CHEST);
		stack.hurtAndBreak(100_000, player, EquipmentSlot.CHEST);
		helper.assertTrue(BrokenItems.isBroken(stack), "It is not broken");

		for (int i = 0; i < 5; i++) {
			SporeChestplate.update(player);
		}

		helper.assertTrue(effects.equals(new HashSet<>(player.getActiveEffects())) && player.getAbsorptionAmount() == absorption, "It gave " + effects + ", and now there is " + player.getActiveEffects());
		// Both steps were used, and breaking and repairing it does not change that.
		stack.setDamageValue(0);
		assertHelpsAt(helper, player, 1.0F, 0, "Repaired");
		leave(helper, player);
		helper.succeed();
	}

	/** The game wears the armor down first, so at the end of the tick there is nothing left that could help. */
	@GameTest(maxTicks = 40)
	public void theHitThatBreaksItGetsNoHelp(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		ItemStack stack = player.getItemBySlot(EquipmentSlot.CHEST);
		stack.setDamageValue(stack.getMaxDamage() - 3);
		player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().cactus(), 18.0F);
		float left = player.getHealth();
		helper.assertTrue(left > 0.0F && left < 4.0F && BrokenItems.isBroken(stack), "The hit left " + left + " health and a damage of " + stack.getDamageValue());

		helper.startSequence().thenIdle(5)
				.thenExecute(() -> {
					assertHelps(helper, player, left, 0, "After the hit that broke it");
					helper.assertTrue(player.getItemBySlot(EquipmentSlot.CHEST).is(Shrooms.SPORE_CHESTPLATE), "It is gone");
					player.setHealth(3.0F);
					player.getItemBySlot(EquipmentSlot.CHEST).setDamageValue(0);
				}).thenIdle(5)
				.thenExecute(() -> {
					assertHelps(helper, player, 3.0F, 1, "Repaired while it is worn");
					leave(helper, player);
				}).thenSucceed();
	}

	/** It is the wearer who recovers, so it does not matter what the chestplate looks like meanwhile. */
	@GameTest(maxTicks = 1300)
	public void itsWearerRecoversWhileItIsBroken(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 3.0F);
		SporeChestplate.update(player);
		assertHelps(helper, player, 3.0F, 1, "Below two hearts");
		player.setItemSlot(EquipmentSlot.CHEST, broken());
		assertHelpsAt(helper, player, 20.0F, 0, "Healed");

		helper.runAfterDelay(SporeChestplate.RECOVERY_TICKS + 10, () -> {
			assertHelpsAt(helper, player, 3.0F, 0, "Still broken after a minute");
			player.getItemBySlot(EquipmentSlot.CHEST).setDamageValue(100);
			assertHelpsAt(helper, player, 3.0F, 1, "Repaired after a minute");
			leave(helper, player);
			helper.succeed();
		});
	}

	/** One piece is enough, and it stays trimmed. */
	@GameTest
	public void tissueMakesABrokenOneHelpAgain(GameTestHelper helper) {
		BlockPos anvil = new BlockPos(2, 1, 2);
		helper.setBlock(anvil, Blocks.ANVIL);
		ServerPlayer player = wearer(helper, 1.0F);
		player.giveExperienceLevels(50);
		ItemStack stack = broken();
		stack.set(DataComponents.TRIM, new ArmorTrim(helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL).listElements().findFirst().orElseThrow(),
				helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_PATTERN).listElements().findFirst().orElseThrow()));
		player.setItemSlot(EquipmentSlot.CHEST, stack.copy());
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 0, "Before it is repaired");

		AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(anvil)));
		menu.getSlot(AnvilMenu.INPUT_SLOT).set(stack.copy());
		menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(new ItemStack(Mushrooms.TISSUE));
		menu.clicked(AnvilMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
		ItemStack repaired = menu.getCarried().copy();
		menu.setCarried(ItemStack.EMPTY);
		helper.assertTrue(repaired.is(Shrooms.SPORE_CHESTPLATE) && repaired.getDamageValue() == 591 - 148 && !BrokenItems.isBroken(repaired), "It gave " + repaired + " with a damage of " + repaired.getDamageValue());
		helper.assertTrue(stack.get(DataComponents.TRIM).equals(repaired.get(DataComponents.TRIM)), "The trim is " + repaired.get(DataComponents.TRIM));

		player.setItemSlot(EquipmentSlot.CHEST, repaired);
		SporeChestplate.update(player);
		assertHelps(helper, player, 1.0F, 2, "After it is repaired");
		leave(helper, player);
		helper.succeed();
	}

	/** Whoever reads the tooltip of a broken one must not rely on it. */
	@GameTest
	public void promisesItsHelpOnlyWhenItIsNotBroken(GameTestHelper helper) {
		ItemStack stack = broken();

		for (int hitsLeft = 0; hitsLeft <= 1; hitsLeft++) {
			stack.setDamageValue(stack.getMaxDamage() - 1 - hitsLeft);
			List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(helper.getLevel()), null, TooltipFlag.NORMAL);
			boolean promises = lines.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents text && text.getKey().equals("item.quality_of_life.spore_chestplate.help"));
			helper.assertTrue(promises == (hitsLeft == 1), "With " + hitsLeft + " hits left it says " + lines);
		}

		helper.succeed();
	}

	/** Or there would be a black and purple thing in the inventory, or a whole one that is broken. */
	@GameTest
	public void hasABrokenLookWithEveryTrim(GameTestHelper helper) {
		JsonObject model = json(helper, "items/spore_chestplate").getAsJsonObject("model");
		helper.assertTrue(model.get("property").getAsString().equals("minecraft:broken"), "It looks at " + model.get("property"));
		Set<String> materials = new HashSet<>();
		helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL).listElements().forEach(material -> materials.add(material.key().identifier().toString()));

		for (String look : List.of("on_true", "on_false")) {
			String picture = "quality_of_life:item/spore_chestplate" + (look.equals("on_true") ? "_broken" : "");
			JsonObject choice = model.getAsJsonObject(look);
			Set<String> cases = new HashSet<>();
			List<JsonObject> models = new ArrayList<>(List.of(choice.getAsJsonObject("fallback")));

			for (JsonElement trim : choice.getAsJsonArray("cases")) {
				cases.add(trim.getAsJsonObject().get("when").getAsString());
				models.add(trim.getAsJsonObject().getAsJsonObject("model"));
			}

			helper.assertTrue(cases.equals(materials), look + " knows " + cases + " instead of " + materials);

			for (JsonObject one : models) {
				String name = one.get("model").getAsString();
				String shown = json(helper, "models/" + name.substring(name.indexOf(':') + 1)).getAsJsonObject("textures").get("layer0").getAsString();
				helper.assertTrue(shown.equals(picture), name + " shows " + shown);
			}
		}

		helper.assertTrue(json(helper, "equipment/spore_broken").getAsJsonObject("layers").keySet().equals(json(helper, "equipment/spore").getAsJsonObject("layers").keySet()), "Somebody can not wear a broken one");

		for (String picture : List.of("item/spore_chestplate_broken", "entity/spore_chestplate_broken", "entity/equipment/humanoid/spore_broken")) {
			helper.assertTrue(SporeChestplateTest.class.getResource("/assets/quality_of_life/textures/" + picture + ".png") != null, "There is no picture " + picture);
		}

		helper.succeed();
	}

	private static JsonObject json(GameTestHelper helper, String name) {
		try (InputStream file = SporeChestplateTest.class.getResourceAsStream("/assets/quality_of_life/" + name + ".json")) {
			helper.assertTrue(file != null, "There is no " + name);
			return JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	// How it helps

	/** Good for a moment, but never strong. */
	@GameTest
	public void effectsAreShortAndWeak(GameTestHelper helper) {
		Set<Help> seen = new HashSet<>();

		// So many that each of them turns up. Only the rarest one may be missing.
		for (int i = 0; i < 60; i++) {
			ServerPlayer player = wearer(helper, 1.0F);
			SporeChestplate.update(player);

			for (MobEffectInstance effect : player.getActiveEffects()) {
				Help help = Arrays.stream(Help.values()).filter(candidate -> candidate.effect.equals(effect.getEffect())).findFirst()
						.orElseThrow(() -> helper.assertionException("It gives " + effect));
				int seconds = switch (help) {
					case SPEED -> 6;
					case REGENERATION, STRENGTH -> 5;
					case RESISTANCE -> 4;
					case ABSORPTION -> 8;
					case INSTANT_HEALTH -> throw helper.assertionException("Instant health should be over at once");
				};
				helper.assertTrue(effect.getAmplifier() == 0 && effect.getDuration() == seconds * 20, "It gives " + effect);
				helper.assertTrue(effect.isVisible() && effect.showIcon(), effect + " has no icon");
				seen.add(help);
			}

			// Two hearts at most, by instant health.
			helper.assertTrue(player.getHealth() == 1.0F || player.getHealth() == 5.0F, "The health is " + player.getHealth());
			leave(helper, player);
		}

		helper.assertTrue(seen.size() == Help.values().length - 1, "Only " + seen + " turned up");
		helper.succeed();
	}

	/** Two of a hundred, no matter what else there is to choose from. */
	@GameTest
	public void instantHealthIsVeryRare(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		RandomSource random = RandomSource.create(5L);
		int rolls = 20000;

		for (boolean hasEverything : new boolean[] {false, true}) {
			if (hasEverything) {
				for (Help help : Help.values()) {
					if (help != Help.INSTANT_HEALTH) {
						player.addEffect(new MobEffectInstance(help.effect, 10000, 3));
					}
				}
			}

			for (Help other : Help.values()) {
				Map<Help, Integer> counts = new EnumMap<>(Help.class);

				for (int i = 0; i < rolls; i++) {
					counts.merge(SporeChestplate.choose(player, other, random), 1, Integer::sum);
				}

				helper.assertFalse(counts.containsKey(other), "It gives the same as before: " + other + ", " + counts);
				double percent = 100.0 * counts.getOrDefault(Help.INSTANT_HEALTH, 0) / rolls;
				helper.assertTrue(other == Help.INSTANT_HEALTH || percent > 1.4 && percent < 2.6, "Instant health in " + percent + " percent: " + counts);
				helper.assertTrue(counts.size() == Help.values().length - 1, "Something is missing: " + counts);
			}
		}

		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void isSpeedOrRegenerationMoreThanHalfOfTheTime(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		RandomSource random = RandomSource.create(6L);
		Map<Help, Integer> counts = new EnumMap<>(Help.class);

		for (int i = 0; i < 20000; i++) {
			counts.merge(SporeChestplate.choose(player, null, random), 1, Integer::sum);
		}

		Map<Help, Integer> expected = Map.of(Help.SPEED, 28, Help.REGENERATION, 27, Help.RESISTANCE, 20, Help.STRENGTH, 14, Help.ABSORPTION, 9, Help.INSTANT_HEALTH, 2);
		expected.forEach((help, percent) -> helper.assertTrue(Math.abs(counts.getOrDefault(help, 0) / 200.0 - percent) < 1.5, help + " should be " + percent + " percent: " + counts));
		leave(helper, player);
		helper.succeed();
	}

	/** What someone already has would not help. If it is almost over, it does. */
	@GameTest
	public void choosesWhatIsMissing(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, 20.0F);
		RandomSource random = RandomSource.create(7L);
		// As long as that of the chestplate, longer and stronger, and shorter.
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 6 * 20));
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 1000, 2));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40));
		Set<Help> chosen = choices(player, random);
		helper.assertTrue(chosen.equals(Set.of(Help.RESISTANCE, Help.STRENGTH, Help.ABSORPTION, Help.INSTANT_HEALTH)), "It chose " + chosen);
		player.removeEffect(MobEffects.SPEED);
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 5 * 20, 1));
		helper.assertTrue(choices(player, random).contains(Help.SPEED), "It should choose a longer speed");
		leave(helper, player);
		helper.succeed();
	}

	private static Set<Help> choices(ServerPlayer player, RandomSource random) {
		Set<Help> chosen = new HashSet<>();

		for (int i = 0; i < 2000; i++) {
			chosen.add(SporeChestplate.choose(player, null, random));
		}

		return chosen;
	}
}
