package qualityoflife.test;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.effects.AddValue;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.shroom.Shrooms;

/** Thor's Hammer and the Spore Chestplate never disappear, and are broken until somebody repairs them. */
public class BrokenItemsTest {
	private static final Vec3 PLACE = new Vec3(3.5, 1.0, 3.5);
	private static final BlockPos TARGET = new BlockPos(5, 1, 5);
	/** Harder than anything in the game. */
	private static final int HUGE = 100_000;

	/** Both items, and where they are when they are used. */
	private static final Map<Item, EquipmentSlot> SLOTS = Map.of(Lightning.THORS_HAMMER.asItem(), EquipmentSlot.MAINHAND, Shrooms.SPORE_CHESTPLATE, EquipmentSlot.CHEST);

	// Helpers

	/** One that can be hit this many times until it is broken. */
	private static ItemStack worn(Item item, int hits) {
		ItemStack stack = new ItemStack(item);
		stack.setDamageValue(stack.getMaxDamage() - 1 - hits);
		return stack;
	}

	private static ServerPlayer player(GameTestHelper helper, ItemStack inHand) {
		return ThorsHammerTest.player(helper, PLACE, inHand);
	}

	private static ServerPlayer wearer(GameTestHelper helper, ItemStack chestplate) {
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		player.setItemSlot(EquipmentSlot.CHEST, chestplate);
		return player;
	}

	private static void leave(GameTestHelper helper, ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static void assertBroken(GameTestHelper helper, ItemStack stack, String when) {
		helper.assertTrue(SLOTS.containsKey(stack.getItem()) && stack.getCount() == 1, when + " there is " + stack);
		helper.assertTrue(BrokenItems.isBroken(stack) && stack.getDamageValue() == stack.getMaxDamage() - 1, when + " " + stack + " has a damage of " + stack.getDamageValue());
	}

	/** How often the game told everybody around that such an item of theirs broke. */
	private static int breaks(ServerPlayer player, Item item) {
		return player.getStats().getValue(Stats.ITEM_BROKEN, item);
	}

	private static void assertBrokeOnce(GameTestHelper helper, ServerPlayer player, Item item) {
		helper.assertTrue(breaks(player, item) == 1, item + " broke " + breaks(player, item) + " times");
	}

	/** Real damage that armor helps against. A quarter of it goes to each piece. */
	private static void hurt(ServerPlayer player, float amount) {
		player.setHealth(player.getMaxHealth());
		player.damageCooldownTime = 0;
		player.hurtServer(player.level(), player.damageSources().cactus(), amount);
	}

	private static void assertArmor(GameTestHelper helper, LivingEntity wearer, double armor, double toughness, String when) {
		double isArmor = wearer.getAttributeValue(Attributes.ARMOR);
		double isToughness = wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		helper.assertTrue(isArmor == armor && isToughness == toughness, when + " there are " + isArmor + " armor and " + isToughness + " toughness instead of " + armor + " and " + toughness);
	}

	private static void assertStrength(GameTestHelper helper, ServerPlayer player, double damage, double speed, String when) {
		double isDamage = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double isSpeed = player.getAttributeValue(Attributes.ATTACK_SPEED);
		helper.assertTrue(Math.abs(isDamage - damage) < 0.001 && Math.abs(isSpeed - speed) < 0.001, when + " the damage is " + isDamage + " and the speed " + isSpeed + " instead of " + damage + " and " + speed);
	}

	private static int modifiers(ItemStack stack) {
		int[] count = {0};
		stack.forEachModifier(SLOTS.get(stack.getItem()), (attribute, modifier) -> count[0]++);
		stack.forEachModifier(EquipmentSlotGroup.ANY, (attribute, modifier, display) -> count[0]++);

		for (EquipmentSlotGroup group : List.of(EquipmentSlotGroup.MAINHAND, EquipmentSlotGroup.CHEST)) {
			stack.forEachModifier(group, (attribute, modifier, display) -> count[0]++);
		}

		return count[0];
	}

	// They stay

	/** In all the ways that the game has to damage an item. */
	@GameTest
	public void oneHugeHitLeavesTheLastDurability(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, TARGET);
		Consumer<ItemStack> nothing = broken -> {
		};

		SLOTS.forEach((item, slot) -> {
			List<Consumer<ItemStack>> ways = List.of(
					stack -> stack.hurtAndBreak(HUGE, player, slot),
					stack -> stack.hurtAndBreak(Integer.MAX_VALUE, husk, slot),
					stack -> stack.hurtAndBreak(HUGE, level, player, nothing),
					// A dispenser, or something that was thrown.
					stack -> stack.hurtAndBreak(HUGE, level, null, nothing),
					stack -> stack.hurtWithoutBreaking(HUGE, player),
					stack -> helper.assertTrue(stack.hurtAndConvertOnBreak(HUGE, Items.STICK, player, slot) == stack, "It turned into something else"));

			for (int i = 0; i < ways.size(); i++) {
				for (int hits : new int[] {1, 2, new ItemStack(item).getMaxDamage() - 1}) {
					ItemStack stack = worn(item, hits);
					helper.assertFalse(BrokenItems.isBroken(stack), "It is broken already");
					ways.get(i).accept(stack);
					assertBroken(helper, stack, "After one hit of kind " + i);
					ways.get(i).accept(stack);
					assertBroken(helper, stack, "After another hit of kind " + i);
				}
			}
		});
		leave(helper, player);
		helper.succeed();
	}

	/** It is heard and seen when it breaks, and not again with every further hit. */
	@GameTest
	public void manySmallHitsBreakItOnce(GameTestHelper helper) {
		SLOTS.forEach((item, slot) -> {
			ServerPlayer player = player(helper, ItemStack.EMPTY);
			ItemStack stack = worn(item, 4);
			player.setItemSlot(slot, stack);

			for (int hit = 1; hit <= 20; hit++) {
				stack.hurtAndBreak(1, player, slot);
				int expected = Math.max(4 - hit, 0);
				helper.assertTrue(stack.getMaxDamage() - 1 - stack.getDamageValue() == expected, "After " + hit + " hits " + item + " has a damage of " + stack.getDamageValue());
				helper.assertTrue(BrokenItems.isBroken(stack) == (hit >= 4) && breaks(player, item) == (hit >= 4 ? 1 : 0), "After " + hit + " hits " + item + " broke " + breaks(player, item) + " times");
			}

			assertBroken(helper, player.getItemBySlot(slot), "After all hits");
			// Repaired, it breaks like the first time.
			stack.setDamageValue(0);
			stack.hurtAndBreak(HUGE, player, slot);
			helper.assertTrue(BrokenItems.isBroken(stack) && breaks(player, item) == 2, "The second time " + item + " broke " + breaks(player, item) + " times");
			leave(helper, player);
		});
		helper.succeed();
	}

	/** An enchantment or another mod can make every hit harder, and that comes after we looked how hard it is. */
	@GameTest
	public void staysWhenSomethingMakesHitsHarder(GameTestHelper helper) {
		for (Item item : SLOTS.keySet()) {
			ItemStack stack = worn(item, 10);
			Enchantment fragile = Enchantment.enchantment(Enchantment.definition(HolderSet.direct(stack.typeHolder()), 1, 1, Enchantment.constantCost(1), Enchantment.constantCost(1), 1, EquipmentSlotGroup.ANY))
					.withEffect(EnchantmentEffectComponents.ITEM_DAMAGE, new AddValue(LevelBasedValue.constant(HUGE))).build(QualityOfLife.id("fragile"));
			stack.enchant(Holder.direct(fragile), 1);
			int[] breaks = {0};

			for (int hit = 0; hit < 3; hit++) {
				stack.hurtAndBreak(1, helper.getLevel(), null, broken -> breaks[0]++);
				assertBroken(helper, stack, "After a hit that got harder");
			}

			helper.assertTrue(breaks[0] == 1 && stack.isEnchanted(), item + " broke " + breaks[0] + " times");
		}

		helper.succeed();
	}

	/** Everything else is as it always was. */
	@GameTest
	public void otherItemsStillDisappear(GameTestHelper helper) {
		for (Item item : List.of(Items.TRIDENT, Items.DIAMOND_SWORD, Items.NETHERITE_CHESTPLATE, Items.ELYTRA)) {
			ItemStack stack = worn(item, 3);
			int[] breaks = {0};

			for (int hit = 0; hit < 3; hit++) {
				stack.hurtAndBreak(1, helper.getLevel(), null, broken -> breaks[0]++);
			}

			helper.assertTrue(stack.nextDamageWillBreak() && !BrokenItems.isBroken(stack) && breaks[0] == 0, item + " is not one of ours");
			stack.hurtAndBreak(1, helper.getLevel(), null, broken -> breaks[0]++);
			helper.assertTrue(stack.isEmpty() && breaks[0] == 1, "There is still " + stack + ", and it broke " + breaks[0] + " times");
		}

		ServerPlayer player = wearer(helper, worn(Items.IRON_CHESTPLATE, 0));
		player.doTick();
		assertArmor(helper, player, 6.0, 0.0, "With iron that is almost worn out");
		hurt(player, 4.0F);
		player.doTick();
		assertArmor(helper, player, 0.0, 0.0, "Without iron");
		helper.assertTrue(player.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "There is still " + player.getItemBySlot(EquipmentSlot.CHEST));
		assertBrokeOnce(helper, player, Items.IRON_CHESTPLATE);
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void creativeModeCostsNothing(GameTestHelper helper) {
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		player.setGameMode(GameType.CREATIVE);

		SLOTS.forEach((item, slot) -> {
			ItemStack stack = worn(item, 5);
			stack.hurtAndBreak(HUGE, player, slot);
			helper.assertTrue(stack.getDamageValue() == stack.getMaxDamage() - 6 && breaks(player, item) == 0, item + " has a damage of " + stack.getDamageValue());
		});
		leave(helper, player);
		helper.succeed();
	}

	// The hammer

	@GameTest
	public void hittingAndMiningBreakTheHammerOnce(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		Item item = Lightning.THORS_HAMMER.asItem();
		ServerPlayer hitter = player(helper, worn(item, 3));

		for (int hit = 1; hit <= 6; hit++) {
			Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, TARGET);
			hitter.attack(husk);
			ItemStack hammer = hitter.getMainHandItem();
			helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "Hit " + hit + " did nothing");
			helper.assertTrue(hammer.getMaxDamage() - 1 - hammer.getDamageValue() == Math.max(3 - hit, 0), "After " + hit + " hits there is " + hammer + " with a damage of " + hammer.getDamageValue());
			husk.discard();
		}

		assertBroken(helper, hitter.getMainHandItem(), "After six hits");
		assertBrokeOnce(helper, hitter, item);
		leave(helper, hitter);

		ServerPlayer miner = player(helper, worn(item, 3));

		for (int x = 0; x < 6; x++) {
			BlockPos pos = new BlockPos(x, 1, 6);
			helper.setBlock(pos, Blocks.DIRT);
			miner.gameMode.destroyBlock(helper.absolutePos(pos));
			helper.assertBlockPresent(Blocks.AIR, pos);
		}

		assertBroken(helper, miner.getMainHandItem(), "After six blocks");
		assertBrokeOnce(helper, miner, item);
		leave(helper, miner);
		helper.succeed();
	}

	@GameTest
	public void mobsBreakTheHammerButKeepIt(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, TARGET);
		husk.setItemInHand(InteractionHand.MAIN_HAND, worn(Lightning.THORS_HAMMER.asItem(), 2));

		for (int hit = 0; hit < 5; hit++) {
			Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 1, 5));
			husk.doHurtTarget(helper.getLevel(), pig);
			// The game wears down the weapons of players only.
			husk.getMainHandItem().hurtAndBreak(1, husk, InteractionHand.MAIN_HAND);
			pig.discard();
		}

		assertBroken(helper, husk.getMainHandItem(), "After five hits of a mob");
		helper.succeed();
	}

	/** Two hits are left on it. */
	private static ServerPlayer lastLightning(GameTestHelper helper) {
		ItemStack hammer = ThorsHammerTest.hammer(3);
		hammer.setDamageValue(hammer.getMaxDamage() - 2);
		return player(helper, hammer);
	}

	private static void assertLightningBrokeIt(GameTestHelper helper, ServerPlayer player, String when) {
		ItemStack hammer = player.getMainHandItem();
		assertBroken(helper, hammer, when);
		helper.assertTrue(hammer.get(Lightning.CHARGE).left() == 2, when + " it has " + hammer.get(Lightning.CHARGE));
		assertBrokeOnce(helper, player, hammer.getItem());
		leave(helper, player);
	}

	/** The ground slam and the bolt cost two, and only one can be taken. They still work, and then it is broken. It keeps the other charges. */
	@GameTest(maxTicks = 100)
	public void lightningBreaksTheHammerOnce(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		// One after the other, or they would hit each other.
		ServerPlayer leaper = lastLightning(helper);
		helper.assertTrue(HammerLeap.tryToLeap(leaper), "The leap should work");
		assertLightningBrokeIt(helper, leaper, "After the leap");

		ServerPlayer shooter = lastLightning(helper);
		shooter.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)));
		helper.assertTrue(HammerBolt.startCharging(shooter), "The bolt should begin");
		HammerBolt.release(shooter);

		helper.runAfterDelay(HammerBolt.CHARGE_TICKS + 5, () -> {
			assertLightningBrokeIt(helper, shooter, "After the bolt");
			ServerPlayer slammer = lastLightning(helper);
			GroundSlam.continueSlam(slammer, InteractionHand.MAIN_HAND, 0);
			assertLightningBrokeIt(helper, slammer, "After the ground slam");
			helper.succeed();
		});
	}

	/** The last throw. It still comes back, and then it stays in the hand. */
	@GameTest(maxTicks = 160)
	public void breaksWhenItIsThrown(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		Item item = Lightning.THORS_HAMMER.asItem();
		ServerPlayer player = player(helper, worn(item, 1));
		Runnable click = () -> {
			player.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)));
			player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
		};
		click.run();
		List<ThrownHammer> thrown = helper.getEntities(Lightning.THROWN_HAMMER);
		helper.assertTrue(thrown.size() == 1 && player.getMainHandItem().isEmpty(), "It was not thrown");
		assertBroken(helper, thrown.getFirst().getHammer(), "In the air");
		assertBrokeOnce(helper, player, item);

		helper.runAfterDelay(120, () -> {
			assertBroken(helper, player.getMainHandItem(), "Back in the hand");
			click.run();
			helper.assertTrue(helper.getEntities(Lightning.THROWN_HAMMER).isEmpty(), "It was thrown again");
			assertBroken(helper, player.getMainHandItem(), "After another click");
			assertBrokeOnce(helper, player, item);
			leave(helper, player);
			helper.succeed();
		});
	}

	@GameTest
	public void aBrokenHammerIsNoWeapon(GameTestHelper helper) {
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		player.doTick();
		assertStrength(helper, player, 1.0, 4.0, "With a bare hand");
		ItemStack hammer = worn(Lightning.THORS_HAMMER.asItem(), 1);
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer);
		player.doTick();
		assertStrength(helper, player, 9.0, 1.1, "With the hammer");
		hammer.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		player.doTick();
		assertStrength(helper, player, 1.0, 4.0, "With the broken hammer");
		hammer.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		player.doTick();
		assertStrength(helper, player, 1.0, 4.0, "After another hit");
		hammer.setDamageValue(500);
		player.doTick();
		assertStrength(helper, player, 9.0, 1.1, "With the repaired hammer");
		leave(helper, player);
		helper.succeed();
	}

	// The chestplate

	@GameTest
	public void hitsOnAPlayerBreakTheChestplateOnce(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, worn(Shrooms.SPORE_CHESTPLATE, 3));
		player.doTick();
		assertArmor(helper, player, 7.0, 1.0, "Before it breaks");

		for (int hit = 1; hit <= 6; hit++) {
			hurt(player, 4.0F);
			ItemStack chestplate = player.getItemBySlot(EquipmentSlot.CHEST);
			helper.assertTrue(chestplate.getMaxDamage() - 1 - chestplate.getDamageValue() == Math.max(3 - hit, 0), "After " + hit + " hits there is " + chestplate + " with a damage of " + chestplate.getDamageValue());
			player.doTick();
			assertArmor(helper, player, hit >= 3 ? 0.0 : 7.0, hit >= 3 ? 0.0 : 1.0, "After " + hit + " hits");
		}

		assertBroken(helper, player.getItemBySlot(EquipmentSlot.CHEST), "After six hits");
		assertBrokeOnce(helper, player, Shrooms.SPORE_CHESTPLATE);
		leave(helper, player);
		helper.succeed();
	}

	/** Harder than anybody could survive. The effect saves the player, and armor is asked first. */
	@GameTest
	public void oneHugeHitOnAPlayerLeavesTheChestplate(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, new ItemStack(Shrooms.SPORE_CHESTPLATE));
		player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 200, 4));

		for (int hit = 0; hit < 3; hit++) {
			hurt(player, HUGE);
			assertBroken(helper, player.getItemBySlot(EquipmentSlot.CHEST), "After a huge hit");
			helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "The helmet should be gone");
		}

		assertBrokeOnce(helper, player, Shrooms.SPORE_CHESTPLATE);
		assertBrokeOnce(helper, player, Items.NETHERITE_HELMET);
		leave(helper, player);
		helper.succeed();
	}

	/** While it is worn, without taking it off. The other piece goes on protecting. */
	@GameTest
	public void givesNoArmorUntilItIsRepaired(GameTestHelper helper) {
		ServerPlayer player = wearer(helper, new ItemStack(Shrooms.SPORE_CHESTPLATE));
		player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
		ItemStack chestplate = player.getItemBySlot(EquipmentSlot.CHEST);

		for (int round = 0; round < 3; round++) {
			player.doTick();
			assertArmor(helper, player, 12.0, 1.0, "With both");
			chestplate.hurtAndBreak(HUGE, player, EquipmentSlot.CHEST);
			player.doTick();
			player.doTick();
			assertArmor(helper, player, 5.0, 0.0, "With a broken chestplate");
			// A command or another mod can do that without an anvil.
			chestplate.setDamageValue(chestplate.getMaxDamage() - 2);
		}

		player.doTick();
		assertArmor(helper, player, 12.0, 1.0, "With one more durability");
		// One that is broken when it is put on.
		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.doTick();
		player.setItemSlot(EquipmentSlot.CHEST, worn(Shrooms.SPORE_CHESTPLATE, 0));
		player.doTick();
		assertArmor(helper, player, 5.0, 0.0, "With one that was broken before");
		leave(helper, player);
		helper.succeed();
	}

	/** The game itself notices what they wear, once in each tick. */
	@GameTest(maxTicks = 40)
	public void mobsLoseTheArmorAndGetItBack(GameTestHelper helper) {
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, TARGET);
		double bare = husk.getAttributeValue(Attributes.ARMOR);
		husk.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Shrooms.SPORE_CHESTPLATE));

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					assertArmor(helper, husk, bare + 7.0, 1.0, "Before it breaks");
					husk.getItemBySlot(EquipmentSlot.CHEST).hurtAndBreak(HUGE, husk, EquipmentSlot.CHEST);
				}).thenIdle(3)
				.thenExecute(() -> {
					assertBroken(helper, husk.getItemBySlot(EquipmentSlot.CHEST), "On a mob");
					assertArmor(helper, husk, bare, 0.0, "When it is broken");
					husk.getItemBySlot(EquipmentSlot.CHEST).setDamageValue(100);
				}).thenIdle(3)
				.thenExecute(() -> assertArmor(helper, husk, bare + 7.0, 1.0, "When it is repaired"))
				.thenSucceed();
	}

	// Repairing them

	private static AnvilMenu anvil(GameTestHelper helper, ServerPlayer player) {
		player.setExperienceLevels(30);
		return new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
	}

	private static Holder<Item> firstRepairItem(ItemStack stack) {
		return stack.get(DataComponents.REPAIRABLE).items().get(0);
	}

	/** With what the tooltip names. Everything is as it was: the charges, the name, the trim, and what it does for whoever uses it. */
	@GameTest
	public void isAsGoodAsBeforeAfterTheAnvil(GameTestHelper helper) {
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		AnvilMenu anvil = anvil(helper, player);
		var materials = helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL);
		var patterns = helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_PATTERN);

		SLOTS.forEach((item, slot) -> {
			ItemStack whole = item == Shrooms.SPORE_CHESTPLATE ? new ItemStack(item) : ThorsHammerTest.hammer(2);
			whole.set(DataComponents.CUSTOM_NAME, Component.literal("Crusher"));

			if (item == Shrooms.SPORE_CHESTPLATE) {
				whole.set(DataComponents.TRIM, new ArmorTrim(materials.listElements().findFirst().orElseThrow(), patterns.listElements().findFirst().orElseThrow()));
			}

			ItemStack broken = whole.copy();
			broken.hurtAndBreak(HUGE, player, slot);
			assertBroken(helper, broken, "Before");
			helper.assertTrue(modifiers(broken) == 0 && modifiers(whole) > 0, "Broken it changes " + modifiers(broken) + " attributes, and whole " + modifiers(whole));

			anvil.getSlot(AnvilMenu.INPUT_SLOT).set(broken);
			anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(new ItemStack(firstRepairItem(broken)));
			anvil.setItemName("Crusher");
			ItemStack repaired = anvil.getSlot(AnvilMenu.RESULT_SLOT).getItem().copy();
			helper.assertTrue(repaired.is(item) && !BrokenItems.isBroken(repaired) && repaired.getDamageValue() < broken.getDamageValue(), "The anvil makes " + repaired + " with a damage of " + repaired.getDamageValue());
			helper.assertTrue(modifiers(repaired) == modifiers(whole), "Repaired it changes " + modifiers(repaired) + " attributes");

			player.setItemSlot(slot, repaired.copy());
			player.doTick();

			if (item == Shrooms.SPORE_CHESTPLATE) {
				assertArmor(helper, player, 7.0, 1.0, "After the anvil");
			} else {
				assertStrength(helper, player, 9.0, 1.1, "After the anvil");
			}

			// Apart from these two nothing is different.
			repaired.set(DataComponents.DAMAGE, whole.get(DataComponents.DAMAGE));
			repaired.set(DataComponents.REPAIR_COST, whole.get(DataComponents.REPAIR_COST));
			helper.assertTrue(ItemStack.isSameItemSameComponents(repaired, whole), "It was " + whole.getComponentsPatch() + ", and now it is " + repaired.getComponentsPatch());
			anvil.getSlot(AnvilMenu.INPUT_SLOT).set(ItemStack.EMPTY);
			anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(ItemStack.EMPTY);
		});
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void twoBrokenOnesMakeAWholeOne(GameTestHelper helper) {
		ServerPlayer player = player(helper, ItemStack.EMPTY);
		AnvilMenu anvil = anvil(helper, player);

		for (Item item : SLOTS.keySet()) {
			anvil.getSlot(AnvilMenu.INPUT_SLOT).set(worn(item, 0));
			anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(worn(item, 0));
			ItemStack result = anvil.getSlot(AnvilMenu.RESULT_SLOT).getItem();
			// What both have left together, and an eighth of a new one, or a little less.
			helper.assertTrue(result.is(item) && !BrokenItems.isBroken(result) && result.getDamageValue() < result.getMaxDamage() * 0.9, "Two make " + result + " with a damage of " + result.getDamageValue());
			helper.assertTrue(modifiers(result) == modifiers(new ItemStack(item)), "It changes " + modifiers(result) + " attributes");
		}

		anvil.getSlot(AnvilMenu.INPUT_SLOT).set(ItemStack.EMPTY);
		anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(ItemStack.EMPTY);
		leave(helper, player);
		helper.succeed();
	}

	// The tooltip

	private static List<TranslatableContents> tooltip(GameTestHelper helper, ItemStack stack) {
		return stack.getTooltipLines(Item.TooltipContext.of(helper.getLevel()), null, TooltipFlag.NORMAL).stream()
				.map(Component::getContents).filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast).toList();
	}

	@GameTest
	public void theTooltipSaysWhatRepairsIt(GameTestHelper helper) {
		for (Item item : SLOTS.keySet()) {
			for (int hits = 0; hits <= 1; hits++) {
				ItemStack stack = worn(item, hits);
				List<TranslatableContents> lines = tooltip(helper, stack);
				List<TranslatableContents> broken = lines.stream().filter(line -> line.getKey().startsWith("tooltip.quality_of_life.broken")).toList();
				helper.assertTrue(broken.size() == 1 - hits, "With " + hits + " hits left it says " + lines);
				helper.assertTrue(lines.stream().anyMatch(line -> line.getKey().startsWith("item.modifiers.")) == (hits == 1), "Its attributes with " + hits + " hits left: " + lines);

				if (hits == 0) {
					Component repairs = new ItemStack(firstRepairItem(stack)).getHoverName();
					helper.assertTrue(broken.getFirst().getKey().equals("tooltip.quality_of_life.broken.repair") && broken.getFirst().getArgs()[0].equals(repairs), "It says " + broken);
				}
			}
		}

		// Someone may have taken that away with a command.
		ItemStack hopeless = worn(Shrooms.SPORE_CHESTPLATE, 0);
		hopeless.remove(DataComponents.REPAIRABLE);
		helper.assertTrue(tooltip(helper, hopeless).stream().anyMatch(line -> line.getKey().equals("tooltip.quality_of_life.broken")), "It says " + tooltip(helper, hopeless));
		helper.succeed();
	}
}
