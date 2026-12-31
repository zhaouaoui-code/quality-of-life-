package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.BatteryBlockEntity;
import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningBall;
import qualityoflife.lightning.LightningCharge;
import qualityoflife.lightning.LightningNetwork;
import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.QualityOfLife;
import qualityoflife.lightning.ReturningHammers;
import qualityoflife.lightning.ThorsHammerBlock;
import qualityoflife.lightning.ThorsHammerBlockEntity;
import qualityoflife.lightning.ThorsHammerItem;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.shroom.Shrooms;

public class ThorsHammerTest {
	private static final Block ROD = Blocks.LIGHTNING_ROD.weathering().unaffected();
	/** Where the hammer stands in most tests. */
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	/** Where the thrower stands. */
	private static final Vec3 THROWER = new Vec3(1.5, 1.0, 1.5);

	// Helpers

	static void ground(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}
	}

	static ItemStack hammer(int slams) {
		ItemStack hammer = new ItemStack(Lightning.THORS_HAMMER);

		if (slams > 0) {
			hammer.set(Lightning.CHARGE, new LightningCharge(slams, ThorsHammerItem.MOST_SLAMS));
		}

		return hammer;
	}

	private static boolean isHammer(ItemStack stack) {
		return stack.is(Lightning.THORS_HAMMER.asItem());
	}

	/** In survival mode, with this in the fourth slot, which is in the hand. */
	static ServerPlayer player(GameTestHelper helper, Vec3 pos, ItemStack stack) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(pos));
		player.setOnGround(true);
		player.getInventory().setSelectedSlot(3);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		// Or nothing could hurt them for the first seconds.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		// Nobody is at the other end of the connection to keep them going.
		helper.onEachTick(() -> {
			if (!player.isRemoved() && player.isAlive()) {
				player.getCooldowns().tick();
			}
		});
		return player;
	}

	private static void throwAt(ServerPlayer player, Vec3 target, InteractionHand hand) {
		player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		player.gameMode.useItem(player, player.level(), player.getItemInHand(hand), hand);
	}

	static void throwAt(ServerPlayer player, LivingEntity target) {
		throwAt(player, target.getBoundingBox().getCenter(), InteractionHand.MAIN_HAND);
	}

	private static List<ThrownHammer> inTheAir(GameTestHelper helper) {
		return helper.getEntities(Lightning.THROWN_HAMMER);
	}

	private static boolean isHurt(LivingEntity entity) {
		return entity.getHealth() < entity.getMaxHealth();
	}

	private static List<ItemEntity> hammersOnTheGround(GameTestHelper helper) {
		return helper.getEntities(EntityTypes.ITEM).stream().filter(item -> isHammer(item.getItem())).toList();
	}

	/** It is back in this slot, and there is only one of it. */
	private static void assertBack(GameTestHelper helper, ServerPlayer player, int slot) {
		helper.assertTrue(inTheAir(helper).isEmpty(), "It is still in the air");
		helper.assertTrue(isHammer(player.getInventory().getItem(slot)), "There is " + player.getInventory().getItem(slot) + " in its slot");
		helper.assertTrue(player.getInventory().countItem(Lightning.THORS_HAMMER.asItem()) == 1, "There are several of them");
		helper.assertTrue(hammersOnTheGround(helper).isEmpty(), "Another one lies on the ground");
	}

	private static void put(GameTestHelper helper, ItemStack stack, BlockPos pos) {
		if (BrokenItems.isBroken(stack)) {
			layBroken(helper, stack, pos);
			return;
		}

		Block block = Block.byItem(stack.getItem());
		BlockPos below = helper.absolutePos(pos.below());
		BlockHitResult hit = new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false);
		// Without a player hammers are placed too.
		stack.useOn(new UseOnContext(helper.getLevel(), null, InteractionHand.MAIN_HAND, stack, hit));
		helper.assertBlockPresent(block, pos);
	}

	/** Nobody can put a broken one down, but one from before version 1.8.0 may still stand somewhere. */
	private static void layBroken(GameTestHelper helper, ItemStack hammer, BlockPos pos) {
		put(helper, new ItemStack(Lightning.THORS_HAMMER), pos);
		helper.getBlockEntity(pos, ThorsHammerBlockEntity.class).applyComponentsFromItemStack(hammer);
		helper.setBlock(pos, helper.getBlockState(pos).setValue(ThorsHammerBlock.BROKEN, true));
	}

	private static void put(GameTestHelper helper, Block block, int x, int y, int z) {
		put(helper, new ItemStack(block), new BlockPos(x, y, z));
	}

	private static void putBattery(GameTestHelper helper, int charge, int x, int y, int z) {
		ItemStack battery = new ItemStack(Lightning.BATTERY);
		BlockPos pos = new BlockPos(x, y, z);
		put(helper, battery, pos);
		BlockPos where = helper.absolutePos(pos);
		var server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
				"data merge block %d %d %d {charge:%d}".formatted(where.getX(), where.getY(), where.getZ(), charge));
		helper.assertTrue(charge(helper, x, y, z) == charge, "The battery has " + charge(helper, x, y, z));
	}

	private static int charge(GameTestHelper helper, int x, int y, int z) {
		return helper.getBlockEntity(new BlockPos(x, y, z), BatteryBlockEntity.class).getCharge();
	}

	private static void strike(GameTestHelper helper, BlockPos pos) {
		LightningNetwork.strike(helper.getLevel(), helper.absolutePos(pos));
	}

	private static void assertSlams(GameTestHelper helper, BlockPos pos, int slams) {
		int found = ThorsHammerItem.slamsIn(helper.getBlockEntity(pos, ThorsHammerBlockEntity.class).getHammer());
		helper.assertTrue(found == slams, "The hammer at " + pos.toShortString() + " has " + found + " ground slams instead of " + slams);
		helper.assertBlockProperty(pos, ThorsHammerBlock.LIT, slams > 0);
	}

	// The item

	private static ItemStack trident(GameTestHelper helper, Map<ResourceKey<Enchantment>, Integer> enchantments) {
		ItemStack trident = new ItemStack(Items.TRIDENT);
		enchantments.forEach((enchantment, power) -> trident.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), power));
		return trident;
	}

	/** The usual recipe, but with these three things instead of the usual ones. */
	private static ItemStack craftHammer(GameTestHelper helper, Item metal, Item rod, ItemStack trident) {
		ItemStack iron = new ItemStack(Items.IRON_BLOCK);
		ItemStack wind = new ItemStack(Items.WIND_CHARGE);
		List<ItemStack> grid = List.of(iron, new ItemStack(metal), iron, wind, new ItemStack(rod), wind, ItemStack.EMPTY, trident, ItemStack.EMPTY);
		CraftingInput input = CraftingInput.of(3, 3, grid);
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void craftsHammer(GameTestHelper helper) {
		ItemStack loyal = trident(helper, Map.of(Enchantments.LOYALTY, 1));
		ItemStack used = trident(helper, Map.of(Enchantments.LOYALTY, 3, Enchantments.CHANNELING, 1));
		used.setDamageValue(100);

		for (ItemStack trident : List.of(loyal, used)) {
			ItemStack hammer = craftHammer(helper, Items.NETHERITE_INGOT, Items.BREEZE_ROD, trident);
			helper.assertTrue(isHammer(hammer) && hammer.getCount() == 1, "Gave " + hammer);
			helper.assertTrue(ItemStack.isSameItemSameComponents(hammer, new ItemStack(Lightning.THORS_HAMMER)), "It should be new and empty: " + hammer.getComponentsPatch());
		}

		ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		book.set(DataComponents.STORED_ENCHANTMENTS, loyal.get(DataComponents.ENCHANTMENTS));
		helper.assertTrue(craftHammer(helper, Items.NETHERITE_INGOT, Items.BLAZE_ROD, loyal).isEmpty(), "With a blaze rod");
		helper.assertTrue(craftHammer(helper, Items.IRON_INGOT, Items.BREEZE_ROD, loyal).isEmpty(), "Without netherite");
		helper.assertTrue(craftHammer(helper, Items.NETHERITE_INGOT, Items.BREEZE_ROD, book).isEmpty(), "With a book instead of a trident");
		helper.assertTrue(craftHammer(helper, Items.NETHERITE_INGOT, Items.BREEZE_ROD, new ItemStack(Items.TRIDENT)).isEmpty(), "Without an enchantment");
		helper.assertTrue(craftHammer(helper, Items.NETHERITE_INGOT, Items.BREEZE_ROD, trident(helper, Map.of(Enchantments.RIPTIDE, 3))).isEmpty(), "With another enchantment");
		helper.succeed();
	}

	/** The recipe book never uses enchanted things, but here there is no other way. It leaves tridents without loyalty and those with a name alone. */
	@GameTest
	public void recipeBookFindsTheLoyalTrident(GameTestHelper helper) {
		ServerPlayer player = player(helper, THROWER, ItemStack.EMPTY);
		var recipe = helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("thors_hammer"))).orElseThrow();
		Inventory inventory = player.getInventory();
		ItemStack named = trident(helper, Map.of(Enchantments.LOYALTY, 3));
		named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
		List<ItemStack> wrong = List.of(new ItemStack(Items.TRIDENT), trident(helper, Map.of(Enchantments.IMPALING, 2)), named);

		for (boolean loyal : new boolean[] {true, false}) {
			inventory.clearContent();
			int slot = 0;
			// A click must not take the best one that they have.
			ItemStack best = trident(helper, Map.of(Enchantments.LOYALTY, 3, Enchantments.IMPALING, 5));

			if (loyal) {
				inventory.setItem(20, best);
			}

			for (ItemStack stack : wrong) {
				inventory.setItem(slot++, stack.copy());
			}

			for (Item item : List.of(Items.IRON_BLOCK, Items.IRON_BLOCK, Items.WIND_CHARGE, Items.WIND_CHARGE, Items.NETHERITE_INGOT, Items.BREEZE_ROD)) {
				inventory.setItem(slot++, new ItemStack(item));
			}

			if (loyal) {
				ItemStack right = trident(helper, Map.of(Enchantments.LOYALTY, 2));
				right.setDamageValue(50);
				inventory.setItem(25, right);
			}

			CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1))));
			RecipeBookMenu.PostPlaceAction action = menu.handlePlacement(false, false, recipe, helper.getLevel(), inventory);
			ItemStack made = menu.getResultSlot().getItem();
			helper.assertTrue((action == RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE) == !loyal, (loyal ? "With" : "Without") + " a loyal trident: " + action);
			helper.assertTrue(!loyal || ItemStack.isSameItemSameComponents(inventory.getItem(20), best) && inventory.getItem(25).isEmpty(), "It took the wrong trident");
			helper.assertTrue(isHammer(made) == loyal, "The table offers " + made + " from " + menu.getInputGridSlots().stream().map(Slot::getItem).toList());

			for (int i = 0; i < wrong.size(); i++) {
				helper.assertTrue(ItemStack.isSameItemSameComponents(inventory.getItem(i), wrong.get(i)), wrong.get(i).getComponentsPatch() + " was used");
			}
		}

		player.discard();
		helper.succeed();
	}

	@GameTest
	public void hitsAsHardAsTrident(GameTestHelper helper) {
		ground(helper);
		ItemStack hammer = new ItemStack(Lightning.THORS_HAMMER);
		ItemStack trident = new ItemStack(Items.TRIDENT);
		helper.assertTrue(trident.get(DataComponents.ATTRIBUTE_MODIFIERS).equals(hammer.get(DataComponents.ATTRIBUTE_MODIFIERS)), "They should be equally strong and fast");
		helper.assertTrue(hammer.getMaxStackSize() == 1 && hammer.isDamageableItem(), "It should be a tool");

		List<Float> lost = new ArrayList<>();

		for (ItemStack weapon : List.of(trident, hammer)) {
			ServerPlayer player = player(helper, THROWER, weapon);
			Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
			throwAt(player, husk.getEyePosition(), InteractionHand.OFF_HAND);
			player.attack(husk);
			lost.add(husk.getMaxHealth() - husk.getHealth());
			husk.discard();
		}

		helper.assertTrue(lost.get(0) > 0.0F && lost.get(0).equals(lost.get(1)), "The trident and the hammer took " + lost);
		helper.assertTrue(hammer.getDamageValue() == 1, "A blow should wear it by one, not " + hammer.getDamageValue());
		helper.assertTrue(ThorsHammerItem.slamsIn(hammer) == 0, "It should not get a charge from a blow");
		helper.succeed();
	}

	/** Blows don't cost anything of the charge, and don't stun: it is for the ground. */
	@GameTest
	public void blowsDoNotUseTheCharge(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		player.attack(husk);
		helper.assertTrue(isHurt(husk) && !husk.hasEffect(Lightning.SHOCKED), "It should only hurt");
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "It has " + ThorsHammerItem.slamsIn(player.getMainHandItem()) + " slams left");
		helper.succeed();
	}

	// Throwing

	@GameTest(maxTicks = 100)
	public void hitsThreeMobsAndComesBack(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		player.getMainHandItem().setDamageValue(10);
		List<Mob> husks = new ArrayList<>();

		for (BlockPos pos : List.of(new BlockPos(5, 1, 1), new BlockPos(6, 1, 4), new BlockPos(4, 1, 6), new BlockPos(1, 1, 6))) {
			husks.add(helper.spawnWithNoFreeWill(EntityTypes.HUSK, pos));
		}

		int[] seen = {0, 0};
		float[] wobble = {0.0F};
		helper.onEachTick(() -> inTheAir(helper).forEach(hammer -> {
			if (hammer.getDeltaMovement().lengthSqr() > 0.01 && hammer.tickCount > 0) {
				Vec3 way = hammer.getDeltaMovement().normalize();
				helper.assertTrue(hammer.getHeading(1.0F).dot(way) > 0.99, "It flies to " + way + " with its head pointing to " + hammer.getHeading(1.0F));
				seen[hammer.isReturning() ? 1 : 0]++;
				wobble[0] = Math.max(wobble[0], Math.abs(hammer.getWobble(0.0F)));
			}
		}));

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					throwAt(player, husks.getFirst());
					helper.assertTrue(player.getMainHandItem().isEmpty(), "It should leave the hand");
					helper.assertTrue(inTheAir(helper).size() == 1, "It should be in the air");
					helper.assertTrue(ThorsHammerItem.rests(player), "There should be a pause");
				}).thenIdle(60)
				.thenExecute(() -> {
					helper.assertTrue(isHurt(husks.getFirst()), "It missed the first one");
					long hurt = husks.stream().filter(ThorsHammerTest::isHurt).count();
					helper.assertTrue(hurt == ThrownHammer.MOST_HITS, "It hit " + hurt + " mobs");
					helper.assertTrue(husks.stream().filter(ThorsHammerTest::isHurt).map(Mob::getHealth).distinct().count() == 1, "It hit some of them twice");
					helper.assertTrue(husks.getFirst().getLastHurtByMob() == player, "They should know who threw it");
					helper.assertTrue(seen[0] > 0 && seen[1] > 0, "It was seen for " + seen[0] + " ticks on its way, and " + seen[1] + " on its way back");
					helper.assertTrue(wobble[0] > 10.0F && wobble[0] <= ThrownHammer.MOST_WOBBLE, "It should only wobble a little, not by " + wobble[0]);
					assertBack(helper, player, 3);
					ItemStack hammer = player.getMainHandItem();
					helper.assertTrue(hammer.getDamageValue() == 11 && ThorsHammerItem.slamsIn(hammer) == 2, "It came back with " + hammer.getComponentsPatch());
				}).thenSucceed();
	}

	/** The pause starts when it is back in the hand, because while it is away nobody can throw it anyway. */
	@GameTest(maxTicks = 150)
	public void restsForASecondWhenItIsBack(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		Vec3 spot = helper.absoluteVec(new Vec3(5.5, 1.0, 5.5));
		throwAt(player, spot, InteractionHand.MAIN_HAND);
		helper.assertTrue(player.getMainHandItem().isEmpty(), "It was not thrown");
		int[] rested = {0};
		boolean[] again = {false};
		helper.onEachTick(() -> {
			if (!isHammer(player.getMainHandItem())) {
				return;
			}

			if (again[0]) {
				assertBack(helper, player, 3);
				helper.assertTrue(player.getMainHandItem().getDamageValue() == 2, "Two throws should wear it by two, not " + player.getMainHandItem().getDamageValue());
				helper.succeed();
				return;
			}

			// Someone who clicks again and again.
			throwAt(player, spot, InteractionHand.MAIN_HAND);

			if (isHammer(player.getMainHandItem())) {
				rested[0]++;
			} else {
				helper.assertTrue(rested[0] >= 18 && rested[0] <= 21, "It could be thrown again after " + rested[0] + " ticks");
				again[0] = true;
			}
		});
	}

	/** Four throws cost as much as half a drumstick, or first as much saturation. */
	@GameTest
	public void throwingMakesHungry(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		player.getFoodData().setSaturation(5.0F);

		for (int thrown = 1; thrown <= 5; thrown++) {
			throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.getMainHandItem().isEmpty(), "It was not thrown");
			inTheAir(helper).forEach(ThrownHammer::discard);
			player.setItemInHand(InteractionHand.MAIN_HAND, hammer(0));
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(player.getMainHandItem()));
			// The game only looks at it once in a while.
			player.getFoodData().tick(player);
			float left = player.getFoodData().getSaturationLevel();
			helper.assertTrue(left == (thrown > 4 ? 4.0F : 5.0F), "After " + thrown + " throws there is " + left + " left");
		}

		helper.succeed();
	}

	/** A thrown one does as much as a thrown trident. */
	@GameTest(maxTicks = 100)
	public void throwsHurtAsMuchAsTridents(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		// They wear nothing and have no armor of their own.
		Mob horse = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(5, 1, 4));
		horse.damageCooldownTime = 0;
		throwAt(player, horse);
		helper.runAfterDelay(50, () -> {
			float lost = horse.getMaxHealth() - horse.getHealth();
			helper.assertTrue(lost == ThrownHammer.DAMAGE, "It took " + lost);
			assertBack(helper, player, 3);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void comesBackWithoutHittingAnyone(GameTestHelper helper) {
		ground(helper);
		ServerPlayer survival = player(helper, THROWER, hammer(0));
		ServerPlayer creative = player(helper, new Vec3(6.5, 1.0, 1.5), hammer(0));
		creative.setGameMode(GameType.CREATIVE);

		// One at the ground, the other at the wall around the test.
		throwAt(survival, helper.absoluteVec(new Vec3(1.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		throwAt(creative, creative.getEyePosition().add(0.0, 0.3, 5.0), InteractionHand.MAIN_HAND);
		helper.assertTrue(creative.getMainHandItem().isEmpty(), "In creative mode it leaves the hand too, or there would be two");
		helper.runAfterDelay(50, () -> {
			assertBack(helper, survival, 3);
			assertBack(helper, creative, 3);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void goesBackIntoTheOtherHand(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, new ItemStack(Items.IRON_SWORD));
		player.setItemInHand(InteractionHand.OFF_HAND, hammer(0));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.OFF_HAND);
		helper.assertTrue(player.getOffhandItem().isEmpty(), "It should leave the hand");
		helper.runAfterDelay(50, () -> {
			assertBack(helper, player, Inventory.SLOT_OFFHAND);
			helper.assertTrue(player.getMainHandItem().is(Items.IRON_SWORD), "The sword should stay where it is");
			helper.succeed();
		});
	}

	/** What the mobs dropped got into the slot of the hammer while it was away. */
	@GameTest(maxTicks = 100)
	public void lootMakesRoomForIt(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		player.getInventory().setItem(3, new ItemStack(Items.ROTTEN_FLESH, 5));
		helper.runAfterDelay(50, () -> {
			assertBack(helper, player, 3);
			helper.assertTrue(player.getInventory().countItem(Items.ROTTEN_FLESH) == 5, "The loot is gone");
			helper.succeed();
		});
	}

	/** Another weapon in its slot stays there, or it would be in the hand all of a sudden in the middle of a fight. */
	@GameTest(maxTicks = 100)
	public void weaponStaysInItsSlot(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		player.getInventory().setItem(3, new ItemStack(Items.IRON_SWORD));
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(player.getMainHandItem().is(Items.IRON_SWORD), "The sword should stay in the hand");
			assertBack(helper, player, 0);
			helper.succeed();
		});
	}

	/** A chestplate that breaks while the hammer flies goes into the first empty slot, and that often is the one of the hammer. */
	@GameTest(maxTicks = 100)
	public void aBrokenChestplateMakesRoom(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(1));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);

		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			player.getInventory().setItem(slot, new ItemStack(Items.IRON_SWORD));
		}

		ItemStack torn = new ItemStack(Shrooms.SPORE_CHESTPLATE);
		torn.hurtAndBreak(1000000, player, EquipmentSlot.CHEST);
		helper.assertTrue(BrokenItems.isBroken(torn), "It should be broken");
		player.getInventory().setItem(3, torn);
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(player.getMainHandItem().is(Lightning.THORS_HAMMER.asItem()), "In the hand is " + player.getMainHandItem());
			helper.assertTrue(hammersOnTheGround(helper).isEmpty(), "The hammer lies on the ground");
			List<ItemEntity> items = helper.getEntities(EntityTypes.ITEM);
			helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(Shrooms.SPORE_CHESTPLATE), "There lies " + items);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void fallsToTheGroundIfThereIsNoRoom(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(1));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);

		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			player.getInventory().setItem(slot, new ItemStack(Items.IRON_SWORD));
		}

		helper.runAfterDelay(50, () -> {
			helper.assertTrue(inTheAir(helper).isEmpty(), "It is still in the air");
			List<ItemEntity> items = hammersOnTheGround(helper);
			helper.assertTrue(items.size() == 1, items.size() + " hammers lie on the ground");
			helper.assertTrue(ThorsHammerItem.slamsIn(items.getFirst().getItem()) == 1, "It lost its charge");
			helper.assertTrue(items.getFirst().distanceTo(player) < 3.0, "It should be near its owner");
			helper.assertTrue(player.getInventory().countItem(Items.IRON_SWORD) == Inventory.INVENTORY_SIZE, "Something is missing");
			helper.succeed();
		});
	}

	@GameTest
	public void isNotLostWhenItsOwnerLeaves(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(player.getMainHandItem().isEmpty() && inTheAir(helper).size() == 1, "It should still be in the air");
			helper.getLevel().getServer().getPlayerList().remove(player);
			assertBack(helper, player, 3);
			helper.succeed();
		});
	}

	/** Runs what happens after each tick right now, so that nobody else notices what was changed for it. */
	private static void endTick(GameTestHelper helper) {
		ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(helper.getLevel().getServer());
	}

	@GameTest
	public void isNotLostWhenItsOwnerIsFarAway(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		ServerLevel level = helper.getLevel();
		List<Runnable> ways = List.of(
				() -> player.snapTo(player.position().add(0.0, 100.0, 0.0)),
				() -> player.setServerLevel(level.getServer().getLevel(Level.NETHER)));

		for (Runnable way : ways) {
			player.setServerLevel(level);
			player.snapTo(helper.absoluteVec(THROWER));
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(new ItemStack(Lightning.THORS_HAMMER)));
			throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.getMainHandItem().isEmpty() && inTheAir(helper).size() == 1, "It should be in the air");
			// It is only known once it moved.
			inTheAir(helper).getFirst().tick();
			endTick(helper);
			helper.assertTrue(inTheAir(helper).size() == 1, "It should fly on while its owner is there");
			way.run();
			endTick(helper);
			assertBack(helper, player, 3);
		}

		player.setServerLevel(level);
		helper.succeed();
	}

	/** The first time someone leaves the End through the fountain, they are nowhere while they see the credits. */
	@GameTest
	public void isNotLostAtTheEndOfTheGame(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(inTheAir(helper).size() == 1, "It should still be in the air");
			player.showEndCredits();
			helper.assertTrue(player.isRemoved() && !player.isDeadOrDying(), "The player should be gone for a while");
			endTick(helper);
			assertBack(helper, player, 3);
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	@GameTest
	public void isNotLostWhenEntitiesAreCleared(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		ThrownHammer thrown = inTheAir(helper).getFirst();
		// A second time must not give a second one.
		thrown.kill(helper.getLevel());
		thrown.kill(helper.getLevel());
		assertBack(helper, player, 3);
		helper.succeed();
	}

	/** What should charge it does not destroy it when it lies there as an item. */
	@GameTest
	public void isNotLostInLightning(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		Vec3 pos = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		ItemEntity item = new ItemEntity(level, pos.x, pos.y, pos.z, hammer(1));
		level.addFreshEntity(item);
		var bolt = EntityTypes.LIGHTNING_BOLT.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		bolt.snapTo(pos);

		for (int i = 0; i < 3; i++) {
			item.thunderHit(level, bolt);
		}

		helper.assertTrue(item.isAlive(), "Lightning destroyed it");
		item.hurtServer(level, level.damageSources().lava(), 4.0F);
		item.hurtServer(level, level.damageSources().lava(), 4.0F);
		helper.assertTrue(item.isAlive(), "Lava destroyed it");
		helper.assertTrue(Lightning.THORS_HAMMER.defaultBlockState().is(net.minecraft.tags.BlockTags.DRAGON_IMMUNE), "The dragon would destroy it");
		item.discard();
		helper.succeed();
	}

	/** In creative mode it stays in the hand when it is put down. */
	@GameTest(maxTicks = 60)
	public void staysTheOnlyOneInCreativeMode(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(1));
		player.setGameMode(GameType.CREATIVE);
		player.setShiftKeyDown(true);
		clickGround(helper, player, PLACE);
		player.setShiftKeyDown(false);
		helper.assertBlockPresent(Lightning.THORS_HAMMER, PLACE);
		helper.assertTrue(isHammer(player.getMainHandItem()), "It should stay in the hand");
		helper.runAfterDelay(15, () -> {
			helper.useBlock(PLACE, player);
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			assertBack(helper, player, 3);
			// With it in the hand nobody can break blocks in creative mode, like with a trident.
			player.getInventory().setSelectedSlot(0);
			put(helper, hammer(1), PLACE);
			player.gameMode.destroyBlock(helper.absolutePos(PLACE));
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			assertBack(helper, player, 3);
			// This one has more charge than the other.
			put(helper, hammer(2), PLACE);
			player.gameMode.destroyBlock(helper.absolutePos(PLACE));
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			List<ItemEntity> items = hammersOnTheGround(helper);
			helper.assertTrue(items.size() == 1, "Another one should not be lost, but there are " + items.size() + " beside " + player.getInventory().getItem(3).getComponentsPatch());
			helper.succeed();
		});
	}

	/** With the game rule it is already there. */
	@GameTest
	public void staysWithTheInventoryOfTheDead(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, THROWER, hammer(2));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		inTheAir(helper).getFirst().tick();
		boolean before = level.getGameRules().get(GameRules.KEEP_INVENTORY);
		level.getGameRules().set(GameRules.KEEP_INVENTORY, true, level.getServer());

		try {
			player.setHealth(0.0F);
			endTick(helper);
		} finally {
			level.getGameRules().set(GameRules.KEEP_INVENTORY, before, level.getServer());
			player.setHealth(20.0F);
		}

		assertBack(helper, player, 3);
		helper.assertFalse(ReturningHammers.isWaiting(player), "There should not be another one");
		helper.succeed();
	}

	/** The same as when someone really dies. */
	private static void dropEverything(ServerPlayer player) {
		try {
			var dropEquipment = Player.class.getDeclaredMethod("dropEquipment", ServerLevel.class);
			dropEquipment.setAccessible(true);
			dropEquipment.invoke(player, player.level());
		} catch (ReflectiveOperationException problem) {
			throw new IllegalStateException(problem);
		}
	}

	/** Whoever dies while they repair it does not lose it either. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void isNotLostInAnAnvil(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		boolean before = level.getGameRules().get(GameRules.KEEP_INVENTORY);

		for (boolean keep : new boolean[] {true, false}) {
			ServerPlayer player = player(helper, THROWER, new ItemStack(Items.STICK));
			AnvilMenu menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(level, helper.absolutePos(PLACE)));
			player.containerMenu = menu;
			ItemStack worn = hammer(2);
			worn.setDamageValue(500);
			menu.getSlot(AnvilMenu.INPUT_SLOT).set(worn);
			menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.IRON_BLOCK, 3));
			level.getGameRules().set(GameRules.KEEP_INVENTORY, keep, level.getServer());

			try {
				player.setHealth(0.0F);
				dropEverything(player);
			} finally {
				level.getGameRules().set(GameRules.KEEP_INVENTORY, before, level.getServer());
				player.setHealth(20.0F);
			}

			int found = player.getInventory().countItem(Lightning.THORS_HAMMER.asItem());
			helper.assertTrue(player.containerMenu == player.inventoryMenu && hammersOnTheGround(helper).isEmpty(), "It should not lie around");
			helper.assertTrue(found == (keep ? 1 : 0) && ReturningHammers.isWaiting(player) == !keep, "With the game rule " + keep + " there are " + found);
			boolean iron = helper.getEntities(EntityTypes.ITEM).stream().anyMatch(item -> item.getItem().is(Items.IRON_BLOCK));
			helper.assertTrue(iron == !keep, "The iron should be where everything else is");
			helper.getEntities(EntityTypes.ITEM).forEach(ItemEntity::discard);
			player.discard();
		}

		helper.succeed();
	}

	/** All hammers that belong to them, also far outside of the test. */
	private static List<ThrownHammer> onTheirWay(ServerPlayer player) {
		return player.level().getEntitiesOfClass(ThrownHammer.class, player.getBoundingBox().inflate(50.0), hammer -> hammer.getOwner() == player);
	}

	/**
	 * Everything else drops. Two seconds after they are back they get all hammers: those that they carried, the one at the mouse
	 * pointer, the one in the crafting grid, and the one in the air.
	 */
	@GameTest(maxTicks = 160)
	public void fliesBackToThoseWhoDied(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(3));
		Inventory inventory = player.getInventory();
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		inTheAir(helper).getFirst().tick();
		inventory.setItem(20, hammer(2));
		inventory.setItem(Inventory.SLOT_OFFHAND, hammer(1));
		inventory.setItem(5, new ItemStack(Items.DIAMOND, 7));
		player.inventoryMenu.setCarried(hammer(0));
		player.inventoryMenu.getInputGridSlots().getFirst().set(hammer(0));

		player.setHealth(0.0F);
		dropEverything(player);
		endTick(helper);
		endTick(helper);
		helper.assertTrue(inventory.isEmpty() && player.inventoryMenu.getCarried().isEmpty() && inTheAir(helper).isEmpty(), "Someone dead should have nothing");
		helper.assertTrue(hammersOnTheGround(helper).isEmpty(), "Hammers should not drop");
		helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().anyMatch(item -> item.getItem().is(Items.DIAMOND)), "The diamonds should drop");
		helper.assertTrue(ReturningHammers.isWaiting(player), "They should be kept");

		// The player who comes back is another one for the game, and gets the hammers from the one who died. Here it is the same one.
		player.setHealth(20.0F);
		player.setLastDeathLocation(Optional.of(GlobalPos.of(helper.getLevel().dimension(), player.blockPosition().offset(0, -3, 300))));
		long back = helper.getLevel().getGameTime();
		boolean[] seen = {false};
		helper.onEachTick(() -> {
			List<ThrownHammer> hammers = onTheirWay(player);

			if (!seen[0] && !hammers.isEmpty()) {
				seen[0] = true;
				// Other tests let time pass faster for all players now and then.
				long waited = helper.getLevel().getGameTime() - back;
				helper.assertTrue(waited >= ReturningHammers.PAUSE / 2 && waited <= ReturningHammers.PAUSE + 3, "They came after " + waited + " ticks");
				helper.assertTrue(hammers.size() == 5, "There are " + hammers.size() + " in the air");

				for (ThrownHammer hammer : hammers) {
					Vec3 way = hammer.position().subtract(player.position());
					helper.assertTrue(hammer.isReturning() && way.z > 2.0 && way.z > Math.abs(way.x), "One comes from " + way);
				}
			}
		});
		helper.startSequence().thenIdle(ReturningHammers.PAUSE + 60).thenExecute(() -> {
			helper.assertTrue(seen[0], "Nobody could see them");
			helper.assertTrue(onTheirWay(player).isEmpty() && !ReturningHammers.isWaiting(player), "Some are still missing");
			helper.assertTrue(inventory.countItem(Lightning.THORS_HAMMER.asItem()) == 5, "There are " + inventory.countItem(Lightning.THORS_HAMMER.asItem()) + " hammers");
			helper.assertTrue(ThorsHammerItem.slamsIn(inventory.getItem(20)) == 2 && ThorsHammerItem.slamsIn(inventory.getItem(Inventory.SLOT_OFFHAND)) == 1, "They should be in their places");
			helper.assertTrue(inventory.getNonEquipmentItems().stream().anyMatch(stack -> ThorsHammerItem.slamsIn(stack) == 3), "The one in the air lost its charge");
			helper.assertTrue(hammersOnTheGround(helper).isEmpty(), "Some lie on the ground");
			player.discard();
		}).thenSucceed();
	}

	/** Leaving while one is dead, or right after coming back, does not cost the hammer. */
	@GameTest(maxTicks = 160)
	public void isSavedWithThoseWhoDied(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		player.setHealth(0.0F);
		dropEverything(player);
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		player.saveWithoutId(saved);
		player.setHealth(20.0F);
		player.getInventory().clearContent();
		helper.getLevel().getServer().getPlayerList().remove(player);

		ServerPlayer later = player(helper, THROWER, ItemStack.EMPTY);
		UUID id = later.getUUID();
		later.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved.buildResult()));
		later.setUUID(id);
		later.setHealth(20.0F);
		helper.assertTrue(ReturningHammers.isWaiting(later), "It was not saved");
		helper.startSequence().thenIdle(ReturningHammers.PAUSE + 60).thenExecute(() -> {
			helper.assertTrue(ThorsHammerItem.slamsIn(later.getInventory().getItem(3)) == 2, "It did not come back: " + later.getInventory().getItem(3));
			later.discard();
		}).thenSucceed();
	}

	/** After a throw at a monster it leaves everyone else alone. */
	@GameTest(maxTicks = 100)
	public void onlySeeksMonsters(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		Mob first = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		List<Mob> others = new ArrayList<>();
		int place = 0;

		for (EntityType<? extends Mob> type : List.of(EntityTypes.VILLAGER, EntityTypes.PIG, EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.PIGLIN, EntityTypes.IRON_GOLEM, EntityTypes.ENDERMAN)) {
			Mob mob = helper.spawnWithNoFreeWill(type, new BlockPos(place < 4 ? 6 : 1 + 2 * (place - 4), 1, place < 4 ? 1 + 2 * place - place / 3 : 6));
			others.add(mob);
			place++;
		}

		// It could turn into a zombified one.
		others.get(3).setNoAi(true);
		// Someone has given it a name.
		Mob named = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		named.setCustomName(Component.literal("Dusty"));
		others.add(named);
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> throwAt(player, first))
				.thenIdle(50)
				.thenExecute(() -> {
					helper.assertTrue(isHurt(first), "It missed");
					others.forEach(mob -> helper.assertFalse(isHurt(mob), "It hit the " + mob.getType()));
					assertBack(helper, player, 3);
				}).thenSucceed();
	}

	/** The second one stands so close to the first that the hammer is inside of it already. */
	@GameTest(maxTicks = 100)
	public void hitsThoseWhoStandCloseTogether(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		List<Mob> husks = new ArrayList<>();

		for (double shift : new double[] {0.0, 0.3, 0.15}) {
			Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(5.5 + shift, 1.0, 5.5 - shift));
			husk.setNoAi(true);
			husks.add(husk);
		}

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> throwAt(player, husks.getFirst().getEyePosition(), InteractionHand.MAIN_HAND))
				.thenIdle(30)
				.thenExecute(() -> {
					helper.assertTrue(husks.stream().allMatch(ThorsHammerTest::isHurt), "It hit " + husks.stream().filter(ThorsHammerTest::isHurt).count() + " of them");
					assertBack(helper, player, 3);
				}).thenSucceed();
	}

	/** Whoever throws it at a pig wants more bacon, but not from someone's pet. */
	@GameTest(maxTicks = 100)
	public void seeksMoreOfTheSameKind(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		// Each of them survives one hit of eight.
		Consumer<Mob> strong = mob -> {
			mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40.0);
			mob.setHealth(40.0F);
		};
		TamableAnimal first = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(4, 1, 1));
		TamableAnimal wild = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(6, 1, 6));
		TamableAnimal tame = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(6, 1, 1));
		TamableAnimal named = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(6, 1, 3));
		tame.tame(player);
		named.setCustomName(Component.literal("Rex"));
		List.of(first, wild, tame, named).forEach(strong);
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> throwAt(player, first))
				.thenIdle(50)
				.thenExecute(() -> {
					helper.assertTrue(isHurt(first), "It missed");
					helper.assertTrue(isHurt(wild), "It should go for the other wolf");
					helper.assertFalse(isHurt(tame) || isHurt(named), "It should leave pets alone");
					assertBack(helper, player, 3);
				}).thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void doesNotSeekThroughWalls(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		Mob seen = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 1));
		Mob hidden = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 6));

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 4, 7, 5, 4)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> throwAt(player, seen))
				.thenIdle(50)
				.thenExecute(() -> {
					helper.assertTrue(isHurt(seen) && !isHurt(hidden), "It should only hit the one it can see");
					assertBack(helper, player, 3);
				}).thenSucceed();
	}

	/** The next throw would break it. */
	@GameTest
	public void wornOutHammerIsNotThrown(GameTestHelper helper) {
		ground(helper);
		ItemStack hammer = hammer(0);
		hammer.setDamageValue(hammer.getMaxDamage() - 1);
		ServerPlayer player = player(helper, THROWER, hammer);
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		helper.assertTrue(inTheAir(helper).isEmpty() && isHammer(player.getMainHandItem()), "It was thrown");
		helper.succeed();
	}

	private static ItemStack repair(GameTestHelper helper, AnvilMenu anvil, ItemStack worn, ItemStack material) {
		anvil.getSlot(AnvilMenu.INPUT_SLOT).set(worn);
		anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(material);
		ItemStack repaired = anvil.getSlot(AnvilMenu.RESULT_SLOT).getItem();
		helper.assertTrue(isHammer(repaired) && worn.get(Lightning.CHARGE).equals(repaired.get(Lightning.CHARGE)), material + " makes it " + repaired);
		return repaired;
	}

	private static ItemStack worn(int damage) {
		ItemStack hammer = hammer(2);
		hammer.setDamageValue(damage);
		return hammer;
	}

	/** Each end rod repairs an eighth of it for one level, and no more of them are used up than it takes. */
	@GameTest
	public void isRepairedInAnAnvil(GameTestHelper helper) {
		ServerPlayer player = player(helper, THROWER, ItemStack.EMPTY);
		player.setExperienceLevels(30);
		AnvilMenu anvil = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
		int most = worn(0).getMaxDamage();

		for (int rods = 1; rods <= 10; rods++) {
			int left = repair(helper, anvil, worn(most - 1), new ItemStack(Items.END_ROD, rods)).getDamageValue();
			int expected = Math.max(most - 1 - rods * (most / 8), 0);
			helper.assertTrue(left == expected && anvil.getCost() == Math.min(rods, 8),
					rods + " end rods leave a damage of " + left + " instead of " + expected + " for " + anvil.getCost() + " levels");
		}

		int left = repair(helper, anvil, worn(1), new ItemStack(Items.END_ROD)).getDamageValue();
		helper.assertTrue(left == 0 && anvil.getCost() == 1, "An end rod leaves a damage of " + left + " of 1 for " + anvil.getCost() + " levels");

		// Taking it out uses up just as many as it takes.
		repair(helper, anvil, worn(300), new ItemStack(Items.END_ROD, 5));
		anvil.clicked(AnvilMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
		int rods = anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().getCount();
		helper.assertTrue(isHammer(anvil.getCarried()) && anvil.getCarried().getDamageValue() == 0 && rods == 2 && player.experienceLevel == 27,
				"There is " + anvil.getCarried() + " in the hand, and there are " + rods + " end rods and " + player.experienceLevel + " levels left");

		// Two worn ones still make a better one.
		int both = repair(helper, anvil, worn(900), worn(900)).getDamageValue();
		helper.assertTrue(both < 900, "Two hammers leave a damage of " + both);

		// Other things are not repaired by end rods, and a hammer is not by these.
		ItemStack trident = new ItemStack(Items.TRIDENT);
		trident.setDamageValue(100);
		anvil.getSlot(AnvilMenu.INPUT_SLOT).set(trident);
		anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(new ItemStack(Items.END_ROD));
		helper.assertTrue(anvil.getSlot(AnvilMenu.RESULT_SLOT).getItem().isEmpty(), "An end rod repairs a trident");
		anvil.getSlot(AnvilMenu.INPUT_SLOT).set(worn(900));

		for (Item item : List.of(Items.POPPED_CHORUS_FRUIT, Items.IRON_BLOCK)) {
			anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(new ItemStack(item));
			helper.assertTrue(anvil.getSlot(AnvilMenu.RESULT_SLOT).getItem().isEmpty(), item + " repairs it");
		}

		helper.succeed();
	}

	// Putting it down

	private static InteractionResult clickGround(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		BlockPos below = helper.absolutePos(pos.below());
		return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false));
	}

	@GameTest(maxTicks = 60)
	public void onlySneakingPutsItDown(GameTestHelper helper) {
		ground(helper);
		ItemStack hammer = hammer(1);
		hammer.setDamageValue(123);
		hammer.set(DataComponents.CUSTOM_NAME, Component.literal("Crusher"));
		ItemStack before = hammer.copy();
		ServerPlayer player = player(helper, THROWER, hammer);
		helper.assertFalse(clickGround(helper, player, PLACE).consumesAction(), "Without sneaking it should be thrown instead");
		helper.assertBlockPresent(Blocks.AIR, PLACE);
		player.setShiftKeyDown(true);
		clickGround(helper, player, PLACE);
		helper.assertBlockPresent(Lightning.THORS_HAMMER, PLACE);
		helper.assertTrue(player.getMainHandItem().isEmpty(), "It should not be in the hand any more");
		assertSlams(helper, PLACE, 1);
		player.setShiftKeyDown(false);
		helper.useBlock(PLACE, player);
		helper.assertBlockPresent(Lightning.THORS_HAMMER, PLACE);
		helper.runAfterDelay(15, () -> {
			helper.useBlock(PLACE, player);
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), before), "It came back as " + player.getMainHandItem().getComponentsPatch());
			helper.assertTrue(hammersOnTheGround(helper).isEmpty(), "There are two of them now");
			helper.succeed();
		});
	}

	@GameTest
	public void doesNotForgetAnythingWhenItIsBroken(GameTestHelper helper) {
		ground(helper);
		ItemStack hammer = hammer(1);
		hammer.setDamageValue(77);

		for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
			ServerPlayer player = player(helper, THROWER, ItemStack.EMPTY);
			player.setGameMode(mode);

			for (ItemStack stack : List.of(hammer, hammer(0))) {
				put(helper, stack.copy(), PLACE);
				player.gameMode.destroyBlock(helper.absolutePos(PLACE));
				helper.assertBlockPresent(Blocks.AIR, PLACE);
				List<ItemEntity> items = hammersOnTheGround(helper);
				int expected = mode == GameType.CREATIVE && stack != hammer ? 0 : 1;
				helper.assertTrue(items.size() == expected, mode + " dropped " + items.size() + " hammers");
				items.forEach(item -> {
					helper.assertTrue(ItemStack.isSameItemSameComponents(item.getItem(), stack), "It dropped with " + item.getItem().getComponentsPatch());
					item.discard();
				});
			}
		}

		put(helper, hammer.copy(), PLACE);
		Vec3 beside = helper.absoluteVec(new Vec3(3.5, 1.5, 5.0));
		helper.getLevel().explode(null, beside.x, beside.y, beside.z, 3.0F, Level.ExplosionInteraction.TNT);
		helper.assertBlockPresent(Lightning.THORS_HAMMER, PLACE);
		assertSlams(helper, PLACE, 1);

		BlockEntity entity = helper.getBlockEntity(PLACE, ThorsHammerBlockEntity.class);
		var registries = helper.getLevel().registryAccess();
		BlockEntity loaded = BlockEntity.loadStatic(entity.getBlockPos(), entity.getBlockState(), entity.saveWithFullMetadata(registries), registries);
		helper.assertTrue(loaded instanceof ThorsHammerBlockEntity other && ItemStack.isSameItemSameComponents(other.getHammer(), hammer), "It was loaded as " + loaded);
		helper.succeed();
	}

	// Charging

	/** Six ground slams for a strike, and never more than that. The rod stands beside it. */
	@GameTest(maxTicks = 100)
	public void rodBesideItChargesIt(GameTestHelper helper) {
		ground(helper);
		put(helper, hammer(0), PLACE);
		put(helper, ROD, 4, 1, 3);
		assertSlams(helper, PLACE, 0);

		for (int strikes = 1; strikes <= 3; strikes++) {
			helper.runAfterDelay(10L * strikes, () -> strike(helper, new BlockPos(4, 1, 3)));
			helper.runAfterDelay(10L * strikes + 8, () -> assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS));
		}

		helper.runAfterDelay(45, helper::succeed);
	}

	private static void assertSays(GameTestHelper helper, ItemStack hammer, int left, int full) {
		List<Object> numbers = List.of(((TranslatableContents) ChargedWeapons.describe(hammer).getContents()).getArgs());
		helper.assertTrue(numbers.equals(List.of(left, full)), "It says " + numbers + " instead of " + left + " / " + full);
	}

	/** One that is not empty gets full again, also one from when a full hammer had only two or three charges. */
	@GameTest(maxTicks = 60)
	public void strikeFillsItUp(GameTestHelper helper) {
		ground(helper);
		List<BlockPos> places = List.of(PLACE, new BlockPos(1, 1, 1), new BlockPos(6, 1, 6));

		for (int i = 0; i < places.size(); i++) {
			ItemStack old = hammer(1);

			if (i > 0) {
				old.set(Lightning.CHARGE, new LightningCharge(i + 1, i + 1));
			}

			assertSays(helper, old, i + 1, 6);
			put(helper, old, places.get(i));
			strike(helper, places.get(i));
		}

		helper.runAfterDelay(8, () -> {
			for (BlockPos place : places) {
				assertSlams(helper, place, 6);
				assertSays(helper, helper.getBlockEntity(place, ThorsHammerBlockEntity.class).getHammer(), 6, 6);
			}

			helper.succeed();
		});
	}

	/** Real lightning from the sky, into a rod on a block above it. */
	@GameTest(maxTicks = 60)
	public void lightningFromTheSkyChargesIt(GameTestHelper helper) {
		ground(helper);
		put(helper, hammer(0), PLACE);
		helper.setBlock(PLACE.above(), ROD.defaultBlockState());
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		bolt.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(PLACE.above(2))));
		helper.getLevel().addFreshEntity(bolt);
		helper.runAfterDelay(30, () -> {
			assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void wireChargesIt(GameTestHelper helper) {
		ground(helper);
		put(helper, ROD, 0, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 1, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, hammer(0), PLACE);
		strike(helper, new BlockPos(0, 1, 3));
		helper.runAfterDelay(20, () -> {
			assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void lightningBallChargesIt(GameTestHelper helper) {
		ground(helper);
		put(helper, hammer(0), PLACE);
		LightningBall ball = new LightningBall(Lightning.THROWN_LIGHTNING_BALL, helper.getLevel());
		ball.setPos(helper.absoluteVec(new Vec3(3.5, 4.0, 3.5)));
		ball.shoot(0.0, -1.0, 0.0, 1.0F, 0.0F);
		helper.getLevel().addFreshEntity(ball);
		helper.runAfterDelay(30, () -> {
			assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
			helper.succeed();
		});
	}

	/** Neither beside it, nor through wires, nor held against it. */
	@GameTest(maxTicks = 100)
	public void batteryDoesNotChargeIt(GameTestHelper helper) {
		ground(helper);
		putBattery(helper, BatteryBlockEntity.FULL, 1, 1, 1);
		put(helper, hammer(0), new BlockPos(2, 1, 1));
		putBattery(helper, BatteryBlockEntity.FULL, 1, 1, 6);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 6);
		put(helper, hammer(0), new BlockPos(3, 1, 6));
		BlockPos pos = new BlockPos(3, 1, 3);
		putBattery(helper, BatteryBlockEntity.FULL, 3, 1, 3);
		boolean on = helper.getBlockState(pos).getValue(BatteryBlock.ON);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		clickOn(helper, player, pos);
		helper.assertTrue(isHammer(player.getMainHandItem()) && ThorsHammerItem.slamsIn(player.getMainHandItem()) == 0 && inTheAir(helper).isEmpty(), "It should stay in the hand as it is");
		helper.assertBlockProperty(pos, BatteryBlock.ON, on);
		helper.runAfterDelay(80, () -> {
			assertSlams(helper, new BlockPos(2, 1, 1), 0);
			assertSlams(helper, new BlockPos(3, 1, 6), 0);

			for (BlockPos battery : List.of(new BlockPos(1, 1, 1), new BlockPos(1, 1, 6), pos)) {
				helper.assertTrue(charge(helper, battery.getX(), 1, battery.getZ()) == BatteryBlockEntity.FULL, "The battery at " + battery.toShortString() + " lost charge");
			}

			helper.succeed();
		});
	}

	/** From a battery into a coil, and from there into the hammer: side by side, and with wires in between. */
	@GameTest(maxTicks = 180)
	public void batteryChargesItThroughCoil(GameTestHelper helper) {
		ground(helper);
		int little = 500;
		// Enough to charge the coil again after that.
		putBattery(helper, BatteryBlockEntity.FULL, 0, 1, 1);
		put(helper, Lightning.TESLA_COIL, 1, 1, 1);
		put(helper, hammer(0), new BlockPos(2, 1, 1));
		putBattery(helper, BatteryBlockEntity.STRIKE + little, 0, 1, 6);
		put(helper, Lightning.COPPER_WIRE, 1, 1, 6);
		put(helper, Lightning.TESLA_COIL, 2, 1, 6);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 6);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 6);
		put(helper, hammer(0), new BlockPos(5, 1, 6));
		putBattery(helper, BatteryBlockEntity.FULL, 6, 1, 1);
		put(helper, Lightning.TESLA_COIL, 6, 1, 2);
		put(helper, hammer(0), new BlockPos(6, 1, 3));
		BlockPos off = new BlockPos(6, 1, 1);
		helper.setBlock(off, helper.getBlockState(off).setValue(BatteryBlock.ON, false));
		helper.runAfterDelay(150, () -> {
			assertSlams(helper, new BlockPos(2, 1, 1), ThorsHammerItem.MOST_SLAMS);
			helper.assertBlockProperty(new BlockPos(1, 1, 1), TeslaCoilBlock.LIT, true);
			helper.assertTrue(charge(helper, 0, 1, 1) == 0, "The first battery has " + charge(helper, 0, 1, 1) + " left");
			assertSlams(helper, new BlockPos(5, 1, 6), ThorsHammerItem.MOST_SLAMS);
			helper.assertBlockProperty(new BlockPos(2, 1, 6), TeslaCoilBlock.LIT, false);
			helper.assertTrue(charge(helper, 0, 1, 6) == little, "The battery at the wire has " + charge(helper, 0, 1, 6) + " left");
			assertSlams(helper, new BlockPos(6, 1, 3), 0);
			helper.assertBlockProperty(new BlockPos(6, 1, 2), TeslaCoilBlock.LIT, false);
			helper.assertTrue(charge(helper, 6, 1, 1) == BatteryBlockEntity.FULL, "The battery that is off has " + charge(helper, 6, 1, 1) + " left");
			helper.succeed();
		});
	}

	private static void clickOn(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		BlockPos block = helper.absolutePos(pos);
		player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(block).add(0.0, 0.0, -0.5), Direction.NORTH, block, false));
	}

	@GameTest
	public void coilChargesIt(GameTestHelper helper) {
		ground(helper);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, PLACE);
		ServerPlayer player = player(helper, THROWER, hammer(ThorsHammerItem.MOST_SLAMS));
		clickOn(helper, player, PLACE);
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, true);
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(0));
		clickOn(helper, player, PLACE);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == ThorsHammerItem.MOST_SLAMS, "It has " + ThorsHammerItem.slamsIn(player.getMainHandItem()) + " slams");
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, false);
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(0));
		clickOn(helper, player, PLACE);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 0, "An empty coil has nothing to give");
		// A click also fills up one that is not empty.
		strike(helper, PLACE);
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(1));
		clickOn(helper, player, PLACE);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == ThorsHammerItem.MOST_SLAMS, "It was not filled up");
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, false);
		helper.succeed();
	}

	/** What the key does while someone looks at a coil. */
	@GameTest
	public void keyTakesChargeFromCoil(GameTestHelper helper) {
		ground(helper);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		BlockPos coil = helper.absolutePos(PLACE);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "An empty coil has nothing to give");
		strike(helper, PLACE);

		// Another charge would be wasted on it.
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(1));
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "The hammer is not empty");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "It only works with a hammer");
		ItemStack enchanted = hammer(0);
		enchanted.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 1);
		player.setItemInHand(InteractionHand.MAIN_HAND, enchanted);
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "It is enchanted");

		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(0));
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil.below()), "This is only a stone");
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 11.5)));
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "It is too far away");
		player.snapTo(helper.absoluteVec(THROWER));
		ChargedWeapons.shock(helper.getLevel(), player);
		helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "The player is stunned");
		player.removeAllEffects();
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, true);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 0, "It should still be empty");

		// Also while sneaking, which would put it down with a click, and in the other hand.
		player.setShiftKeyDown(true);
		helper.assertTrue(TeslaCoilBlock.chargeHammer(player, coil), "It should work");
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == ThorsHammerItem.MOST_SLAMS, "It has " + ThorsHammerItem.slamsIn(player.getMainHandItem()) + " slams");
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, false);
		strike(helper, PLACE);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		player.setItemInHand(InteractionHand.OFF_HAND, hammer(0));
		helper.assertTrue(TeslaCoilBlock.chargeHammer(player, coil) && ThorsHammerItem.slamsIn(player.getOffhandItem()) == ThorsHammerItem.MOST_SLAMS, "It should work with the other hand");
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, false);
		strike(helper, PLACE);
		player.setItemInHand(InteractionHand.MAIN_HAND, enchanted);
		player.setItemInHand(InteractionHand.OFF_HAND, hammer(0));
		helper.assertTrue(TeslaCoilBlock.chargeHammer(player, coil) && ThorsHammerItem.slamsIn(player.getOffhandItem()) == ThorsHammerItem.MOST_SLAMS, "The other hammer should get it if this one is enchanted");
		helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, false);
		helper.succeed();
	}

	/** Put down beside a coil, before or after lightning got there. A full one leaves the coil alone. */
	@GameTest(maxTicks = 130)
	public void coilBesideItChargesIt(GameTestHelper helper) {
		ground(helper);
		BlockPos coil = PLACE.east();
		put(helper, Lightning.TESLA_COIL, 4, 1, 3);
		strike(helper, coil);
		put(helper, hammer(0), PLACE);
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
					helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, false);
					strike(helper, coil);
				}).thenIdle(25)
				.thenExecute(() -> {
					assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
					helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, true);
					helper.setBlock(PLACE, Blocks.AIR);
					helper.setBlock(coil, Blocks.AIR);
					put(helper, Lightning.TESLA_COIL, 4, 1, 3);
					put(helper, hammer(0), PLACE);
				}).thenIdle(25)
				.thenExecute(() -> {
					assertSlams(helper, PLACE, 0);
					strike(helper, coil);
				}).thenIdle(25)
				.thenExecute(() -> {
					assertSlams(helper, PLACE, ThorsHammerItem.MOST_SLAMS);
					helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, false);
				}).thenSucceed();
	}

	/** Lightning gets to the coil long before it gets to the hammer, and both should have their charge in the end. */
	@GameTest(maxTicks = 80)
	public void coilWaitsForLightningOnItsWay(GameTestHelper helper) {
		ground(helper);
		put(helper, ROD, 0, 1, 2);

		for (int x = 1; x <= 6; x++) {
			put(helper, Lightning.COPPER_WIRE, x, 1, 2);
		}

		for (int z = 3; z <= 5; z++) {
			put(helper, Lightning.COPPER_WIRE, 6, 1, z);
		}

		for (int x = 5; x >= 1; x--) {
			put(helper, Lightning.COPPER_WIRE, x, 1, 5);
		}

		put(helper, Lightning.TESLA_COIL, 1, 1, 1);
		put(helper, hammer(0), new BlockPos(0, 1, 5));
		strike(helper, new BlockPos(0, 1, 2));
		helper.runAfterDelay(60, () -> {
			assertSlams(helper, new BlockPos(0, 1, 5), ThorsHammerItem.MOST_SLAMS);
			helper.assertBlockProperty(new BlockPos(1, 1, 1), TeslaCoilBlock.LIT, true);
			helper.succeed();
		});
	}

	/** Like all other weapons. */
	@GameTest(maxTicks = 40)
	public void enchantedHammerHoldsNoLightning(GameTestHelper helper) {
		ground(helper);
		var unbreaking = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING);
		ItemStack hammer = hammer(0);
		hammer.enchant(unbreaking, 1);
		put(helper, hammer.copy(), PLACE);
		strike(helper, PLACE);
		assertSlams(helper, PLACE, 0);
		helper.assertFalse(ChargedWeapons.charge(hammer), "It got a charge");
		ItemStack charged = hammer(2);
		charged.enchant(unbreaking, 1);
		ServerPlayer player = player(helper, THROWER, charged);
		helper.assertFalse(GroundSlam.tryToSlam(player), "Its lightning should sleep");
		helper.succeed();
	}

	// The ground slam

	@GameTest(maxTicks = 80)
	public void slamHurtsEveryoneAround(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, new Vec3(3.5, 1.0, 1.5), hammer(2));
		ServerPlayer friend = player(helper, new Vec3(2.5, 1.0, 1.5), ItemStack.EMPTY);
		friend.setGameMode(GameType.CREATIVE);
		Mob near = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(5.0, 1.0, 1.5));
		Mob far = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 1.0, 5.9));
		Mob outside = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(7.4, 1.0, 7.4));
		Mob above = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(1.5, 5.0, 3.5));
		helper.setBlock(new BlockPos(1, 4, 3), Blocks.GLASS);
		TamableAnimal pet = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(1.5, 1.0, 2.5));
		pet.tame(player);
		Vec3 nearBefore = near.position();
		Vec3 farBefore = far.position();
		double[] highest = {0.0};
		helper.onEachTick(() -> highest[0] = Math.max(highest[0], near.getY() - nearBefore.y));

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					// Right after a blow with it, when the arm is still moving.
					player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), true);
					helper.assertTrue(GroundSlam.tryToSlam(player), "It should work");
					helper.assertTrue(player.getCurrentSwing() != null && player.getCurrentSwing().animation().equals(GroundSlam.SMASH), "The arm does " + player.getCurrentSwing());
					helper.assertFalse(GroundSlam.tryToSlam(player), "One at a time");
				}).thenIdle(GroundSlam.WINDUP - 2)
				.thenExecute(() -> {
					helper.assertFalse(isHurt(near) || isHurt(far), "The hammer is still in the air");
					helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "It should lose its charge when it hits");
				}).thenIdle(3)
				.thenExecute(() -> {
					float mostLost = near.getMaxHealth() - near.getHealth();
					float leastLost = far.getMaxHealth() - far.getHealth();
					// The skin of a husk is worth a little armor.
					helper.assertTrue(leastLost > 9.5F && mostLost == leastLost && mostLost <= 10.0F, "Those near and far away lost " + mostLost + " and " + leastLost);
					helper.assertFalse(isHurt(outside) || isHurt(above), "Those too far away should not be hurt");
					helper.assertFalse(isHurt(player) || isHurt(friend) || isHurt(pet), "The player and friends should not be hurt");
					ItemStack hammer = player.getMainHandItem();
					helper.assertTrue(ThorsHammerItem.slamsIn(hammer) == 1 && hammer.getDamageValue() == 2, "The hammer has " + hammer.getComponentsPatch());
					helper.assertTrue(helper.getEntities(Lightning.GROUND_SLAM).size() == 1, "There should be lightning on the ground");
					helper.assertTrue(helper.getEntities(Lightning.SHOCK_ARCS).size() == 2, "There should be lightning on both");
					helper.assertFalse(GroundSlam.tryToSlam(player), "It should need a pause");
				}).thenIdle(20)
				.thenExecute(() -> {
					helper.assertTrue(near.getX() > nearBefore.x + 0.8, "The near one was only pushed " + near.position().subtract(nearBefore));
					helper.assertTrue(far.getZ() > farBefore.z + 0.4, "The far one was only pushed " + far.position().subtract(farBefore));
					helper.assertTrue(highest[0] > 0.4, "It should be thrown up into the air, not " + highest[0]);
					helper.assertTrue(helper.getEntities(Lightning.GROUND_SLAM).isEmpty(), "The lightning should be gone");
				}).thenIdle(15)
				.thenExecute(() -> helper.assertTrue(GroundSlam.tryToSlam(player), "It should work again"))
				.thenIdle(GroundSlam.WINDUP + 1)
				.thenExecute(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 0, "The second slam did not come"))
				.thenSucceed();
	}

	/** A blow and then the slam, which is what everyone will do. */
	@GameTest(maxTicks = 60)
	public void slamHurtsThoseWhoWereJustHit(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, new Vec3(3.5, 1.0, 1.5), hammer(2));
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 1.0, 5.0));
		Vec3 before = husk.position();
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> helper.assertTrue(GroundSlam.tryToSlam(player), "It should work"))
				.thenIdle(GroundSlam.WINDUP - 2)
				.thenExecute(() -> {
					husk.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 9.0F);
					helper.assertTrue(husk.getHealth() == husk.getMaxHealth() - 9.0F, "The first blow left " + husk.getHealth());
				}).thenIdle(3)
				.thenExecute(() -> helper.assertTrue(husk.getHealth() < husk.getMaxHealth() - 18.5F, "It still has " + husk.getHealth()))
				.thenIdle(15)
				.thenExecute(() -> helper.assertTrue(husk.getZ() > before.z + 0.4, "It was only pushed " + husk.position().subtract(before)))
				.thenSucceed();
	}

	@GameTest
	public void slamDoesNotGoThroughWalls(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		Mob hidden = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(1, 1, 4));
		Mob behindCarpet = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 1));

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 3, 7, 5, 3)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		helper.setBlock(new BlockPos(2, 1, 1), Blocks.MOSS_CARPET);
		helper.assertTrue(GroundSlam.tryToSlam(player), "It should work");
		helper.startSequence().thenIdle(GroundSlam.WINDUP + 1)
				.thenExecute(() -> helper.assertTrue(isHurt(behindCarpet) && !isHurt(hidden), "Only those it can see should be hurt"))
				.thenSucceed();
	}

	/** Whoever puts the hammer away, or is stunned, before it hits keeps the charge. */
	@GameTest(maxTicks = 100)
	public void slamCanBeInterrupted(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		Runnable nothingHappened = () -> {
			helper.assertTrue(helper.getEntities(Lightning.GROUND_SLAM).isEmpty() && !isHurt(husk), "It went on");
			helper.assertTrue(ThorsHammerItem.slamsIn(player.getInventory().getItem(3)) == 2, "It lost some of its charge");
		};
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> helper.assertTrue(GroundSlam.tryToSlam(player), "It should work"))
				.thenIdle(2)
				.thenExecute(() -> player.getInventory().setSelectedSlot(4))
				.thenIdle(1)
				// Too late to go on.
				.thenExecute(() -> player.getInventory().setSelectedSlot(3))
				.thenIdle(10)
				.thenExecute(nothingHappened)
				.thenIdle(25)
				.thenExecute(() -> helper.assertTrue(GroundSlam.tryToSlam(player), "It should work after a pause"))
				.thenIdle(2)
				.thenExecute(() -> player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 30)))
				.thenIdle(10)
				.thenExecute(nothingHappened)
				.thenSucceed();
	}

	/** Each time the charge stays in the hammer. */
	@GameTest
	public void slamNeedsChargeAndGround(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(0));
		helper.assertFalse(GroundSlam.tryToSlam(player), "Without a charge");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TRIDENT));
		helper.assertFalse(GroundSlam.tryToSlam(player), "Without a hammer");
		player.setItemInHand(InteractionHand.MAIN_HAND, hammer(2));
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 5.5, 1.5)));
		player.setOnGround(false);
		helper.assertFalse(GroundSlam.tryToSlam(player), "High up in the air");
		player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 30));
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2.2, 1.5)));
		helper.assertFalse(GroundSlam.tryToSlam(player), "While stunned");
		player.removeEffect(Lightning.SHOCKED);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "It lost some of its charge");
		// From a jump, with the hammer in the other hand and something else in this one.
		player.setItemInHand(InteractionHand.OFF_HAND, player.getMainHandItem());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		helper.assertTrue(GroundSlam.tryToSlam(player), "From a jump");
		helper.startSequence().thenIdle(GroundSlam.WINDUP + 1)
				.thenExecute(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getOffhandItem()) == 1 && player.getDeltaMovement().y < -1.0,
						"It should pull the player down, not " + player.getDeltaMovement()))
				.thenSucceed();
	}

	/** Whoever jumps off an edge with it isn't pulled into the depth. */
	@GameTest(skyAccess = true)
	public void slamDoesNotPullIntoGaps(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2.5, 1.5)));
		player.setOnGround(false);
		helper.assertTrue(GroundSlam.tryToSlam(player), "Right above the ground");
		// As if the ground had ended there. Without skyAccess, there would be a roof of barriers in between.
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 10.5, 1.5)));
		helper.startSequence().thenExecuteFor(GroundSlam.WINDUP + 1, () -> helper.assertTrue(player.getDeltaMovement().y > -1.0, "It should not pull the player down"))
				.thenExecute(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "It lost some of its charge"))
				.thenSucceed();
	}

	/** Whoever lands on the other side in time gets their slam there. */
	@GameTest(skyAccess = true)
	public void slamWorksAcrossGaps(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2.5, 1.5)));
		player.setOnGround(false);
		helper.assertTrue(GroundSlam.tryToSlam(player), "Right above the ground");
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 10.5, 1.5)));
		helper.startSequence().thenExecuteFor(GroundSlam.WINDUP - 2, () -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "Too early"))
				.thenExecute(() -> player.snapTo(helper.absoluteVec(new Vec3(5.5, 1.5, 5.5))))
				.thenWaitUntil(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 1, "It should hit on the other side"))
				.thenSucceed();
	}

	/** From a ledge that isn't too high, it still works. */
	@GameTest
	public void slamWorksFromLedges(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 3.5, 1.5)));
		player.setOnGround(false);
		helper.assertTrue(GroundSlam.tryToSlam(player), "Close enough to the ground");
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 6.0, 1.5)));
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(player.getDeltaMovement().y < -1.0, "It should pull the player down"))
				.thenExecute(() -> player.snapTo(helper.absoluteVec(new Vec3(1.5, 3.0, 1.5))))
				.thenWaitUntil(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 1, "It should hit"))
				.thenSucceed();
	}

	/** When the last one is used, it is an ordinary hammer again. */
	@GameTest
	public void lastSlamEmptiesIt(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(1));
		helper.assertTrue(GroundSlam.tryToSlam(player), "It should work");
		BlockState placed = Lightning.THORS_HAMMER.defaultBlockState();
		helper.assertTrue(placed.getLightEmission() == 0 && placed.setValue(ThorsHammerBlock.LIT, true).getLightEmission() > 0, "Only a charged one should glow");
		helper.startSequence().thenIdle(GroundSlam.WINDUP + 1)
				.thenExecute(() -> helper.assertFalse(player.getMainHandItem().has(Lightning.CHARGE), "The charge should be gone"))
				.thenSucceed();
	}

	// Broken

	/** It has these charges, but can't use them. */
	private static ItemStack broken(int slams) {
		ItemStack hammer = hammer(slams);
		hammer.setDamageValue(hammer.getMaxDamage() - 1);
		return hammer;
	}

	private static void assertSame(GameTestHelper helper, ItemStack hammer, ItemStack before, String when) {
		helper.assertTrue(ItemStack.isSameItemSameComponents(hammer, before), when + " it is " + hammer + " with " + hammer.getComponentsPatch() + " instead of " + before.getComponentsPatch());
	}

	/** One that stands here like before, broken and without any light. */
	private static void assertLiesBroken(GameTestHelper helper, BlockPos pos, ItemStack before) {
		assertSame(helper, helper.getBlockEntity(pos, ThorsHammerBlockEntity.class).getHammer(), before, "At " + pos.toShortString());
		helper.assertBlockProperty(pos, ThorsHammerBlock.BROKEN, true);
		helper.assertBlockProperty(pos, ThorsHammerBlock.LIT, false);
		helper.assertTrue(helper.getBlockState(pos).getLightEmission() == 0, "It glows at " + pos.toShortString());
	}

	/** It keeps its charge, but nothing works with it until it is repaired. Then all is as before. */
	@GameTest(maxTicks = 60)
	public void brokenHammerCanDoNothing(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, broken(2));
		helper.assertFalse(GroundSlam.tryToSlam(player), "It slams the ground");
		helper.assertFalse(HammerBolt.startCharging(player), "It gathers lightning");
		helper.assertFalse(HammerLeap.tryToLeap(player), "It leaps");
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		helper.assertTrue(inTheAir(helper).isEmpty(), "It was thrown");
		assertSame(helper, player.getMainHandItem(), broken(2), "After all that");
		helper.assertTrue(ThorsHammerItem.findHammer(player) == InteractionHand.MAIN_HAND, "It is still a hammer");
		player.setItemInHand(InteractionHand.OFF_HAND, hammer(1));
		helper.assertTrue(ThorsHammerItem.findHammer(player) == InteractionHand.OFF_HAND, "The one that is not broken is better");
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);

		AnvilMenu anvil = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
		player.setItemInHand(InteractionHand.MAIN_HAND, repair(helper, anvil, broken(2), new ItemStack(Items.END_ROD)).copy());
		anvil.getSlot(AnvilMenu.INPUT_SLOT).set(ItemStack.EMPTY);
		anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(ItemStack.EMPTY);
		helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 2, "The repaired one has " + ThorsHammerItem.slamsIn(player.getMainHandItem()) + " slams");
		helper.assertTrue(GroundSlam.tryToSlam(player), "The repaired one should slam the ground");
		helper.startSequence().thenIdle(GroundSlam.WINDUP + 5)
				.thenExecute(() -> helper.assertTrue(ThorsHammerItem.slamsIn(player.getMainHandItem()) == 1, "After that it has " + ThorsHammerItem.slamsIn(player.getMainHandItem()) + " slams"))
				.thenSucceed();
	}

	/** If something breaks it after it was lifted for a slam, or while it gathers lightning, that is over and costs nothing. */
	@GameTest(maxTicks = 100)
	public void breakingEndsWhatItDoes(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		Runnable breakIt = () -> player.getMainHandItem().hurtAndBreak(5000, player, InteractionHand.MAIN_HAND);
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> helper.assertTrue(GroundSlam.tryToSlam(player), "It should work"))
				.thenIdle(2)
				.thenExecute(breakIt)
				.thenIdle(GroundSlam.WINDUP + 5)
				.thenExecute(() -> {
					helper.assertTrue(helper.getEntities(Lightning.GROUND_SLAM).isEmpty(), "It hit the ground");
					assertSame(helper, player.getMainHandItem(), broken(2), "After the slam");
					player.setItemInHand(InteractionHand.MAIN_HAND, hammer(2));
					player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(new ItemStack(Lightning.THORS_HAMMER)));
					helper.assertTrue(HammerBolt.startCharging(player), "It should gather lightning");
				}).thenIdle(5)
				.thenExecute(() -> {
					breakIt.run();
					HammerBolt.release(player);
				}).thenIdle(HammerBolt.CHARGE_TICKS)
				.thenExecute(() -> {
					helper.assertTrue(!player.hasAttached(HammerBolt.CHARGING) && helper.getEntities(Lightning.HAMMER_BOLT).isEmpty(), "It went on");
					assertSame(helper, player.getMainHandItem(), broken(2), "After the bolt");
				}).thenSucceed();
	}

	/** Neither when it is hit itself, nor from a wire, nor from a coil beside it, which keeps its charge for others. */
	@GameTest(maxTicks = 80)
	public void lightningDoesNotChargeBrokenHammer(GameTestHelper helper) {
		ground(helper);
		put(helper, broken(1), PLACE);
		put(helper, ROD, 0, 1, 6);
		put(helper, Lightning.COPPER_WIRE, 1, 1, 6);
		BlockPos atWire = new BlockPos(2, 1, 6);
		put(helper, broken(0), atWire);
		BlockPos coil = new BlockPos(6, 1, 5);
		put(helper, Lightning.TESLA_COIL, 6, 1, 5);
		BlockPos atCoil = new BlockPos(6, 1, 6);
		put(helper, broken(2), atCoil);
		strike(helper, PLACE);
		strike(helper, new BlockPos(0, 1, 6));
		strike(helper, coil);
		helper.assertFalse(ChargedWeapons.charge(broken(1)), "It got a charge");
		helper.runAfterDelay(50, () -> {
			assertLiesBroken(helper, PLACE, broken(1));
			assertLiesBroken(helper, atWire, broken(0));
			assertLiesBroken(helper, atCoil, broken(2));
			helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, true);
			helper.succeed();
		});
	}

	/** With a click and with the key. If there is another hammer in the other hand, the key charges that one. */
	@GameTest
	public void coilDoesNotChargeBrokenHammer(GameTestHelper helper) {
		ground(helper);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, PLACE);
		BlockPos coil = helper.absolutePos(PLACE);

		for (int slams = 0; slams < ThorsHammerItem.MOST_SLAMS; slams++) {
			ServerPlayer player = player(helper, THROWER, broken(slams));
			clickOn(helper, player, PLACE);
			assertSame(helper, player.getMainHandItem(), broken(slams), "After a click");
			helper.assertFalse(TeslaCoilBlock.chargeHammer(player, coil), "The key charges one with " + slams);
			assertSame(helper, player.getMainHandItem(), broken(slams), "After the key");
			helper.assertBlockProperty(PLACE, TeslaCoilBlock.LIT, true);
			player.discard();
		}

		ServerPlayer player = player(helper, THROWER, broken(1));
		player.setItemInHand(InteractionHand.OFF_HAND, hammer(0));
		helper.assertTrue(TeslaCoilBlock.chargeHammer(player, coil) && ThorsHammerItem.slamsIn(player.getOffhandItem()) == ThorsHammerItem.MOST_SLAMS, "The other one should get it");
		assertSame(helper, player.getMainHandItem(), broken(1), "Beside the other one");
		helper.succeed();
	}

	/** Neither by someone who sneaks, nor in creative mode, nor by something that is no player. */
	@GameTest
	public void nobodyPutsABrokenHammerDown(GameTestHelper helper) {
		ground(helper);

		for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
			for (InteractionHand hand : InteractionHand.values()) {
				ServerPlayer player = player(helper, THROWER, ItemStack.EMPTY);
				player.setGameMode(mode);
				player.setItemInHand(hand, broken(2));
				player.setShiftKeyDown(true);
				BlockPos below = helper.absolutePos(PLACE.below());
				BlockHitResult hit = new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false);
				InteractionResult result = player.gameMode.useItemOn(player, player.level(), player.getItemInHand(hand), hand, hit);
				helper.assertFalse(result.consumesAction(), "Something happened: " + result);
				helper.assertBlockPresent(Blocks.AIR, PLACE);
				assertSame(helper, player.getItemInHand(hand), broken(2), "After the click");
				helper.assertFalse(ThorsHammerItem.rests(player), "It should not need a pause");
				player.discard();
			}
		}

		ItemStack hammer = broken(2);
		BlockPos below = helper.absolutePos(PLACE.below());
		hammer.useOn(new UseOnContext(helper.getLevel(), null, InteractionHand.MAIN_HAND, hammer, new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false)));
		helper.assertBlockPresent(Blocks.AIR, PLACE);
		assertSame(helper, hammer, broken(2), "Without a player");
		helper.succeed();
	}

	/** One that has been standing there since before version 1.8.0 can be picked up, and does not forget anything. */
	@GameTest(maxTicks = 60)
	public void brokenHammerOnTheGroundIsNotLost(GameTestHelper helper) {
		ground(helper);
		ItemStack hammer = broken(2);
		hammer.set(DataComponents.CUSTOM_NAME, Component.literal("Crusher"));
		ItemStack before = hammer.copy();
		ServerPlayer player = player(helper, THROWER, ItemStack.EMPTY);
		put(helper, hammer, PLACE);
		assertLiesBroken(helper, PLACE, before);

		BlockEntity entity = helper.getBlockEntity(PLACE, ThorsHammerBlockEntity.class);
		var registries = helper.getLevel().registryAccess();
		BlockEntity loaded = BlockEntity.loadStatic(entity.getBlockPos(), entity.getBlockState(), entity.saveWithFullMetadata(registries), registries);
		assertSame(helper, ((ThorsHammerBlockEntity) loaded).getHammer(), before, "Loaded again");

		helper.runAfterDelay(15, () -> {
			player.setShiftKeyDown(false);
			helper.useBlock(PLACE, player);
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			assertSame(helper, player.getMainHandItem(), before, "Picked up");

			// As soon as it is repaired, it glows there again.
			ItemStack repaired = before.copy();
			repaired.setDamageValue(500);
			put(helper, repaired, PLACE);
			helper.assertBlockProperty(PLACE, ThorsHammerBlock.BROKEN, false);
			assertSlams(helper, PLACE, 2);
			helper.assertTrue(helper.getBlockState(PLACE).getLightEmission() > 0, "It should glow");
			helper.succeed();
		});
	}

	/** Before version 1.8.0 worn out ones went on glowing, and their block did not say that they are worn out. */
	@GameTest(maxTicks = 40)
	public void oldHammerOnTheGroundIsBrokenToo(GameTestHelper helper) {
		ground(helper);
		var level = helper.getLevel();

		for (ItemStack hammer : List.of(broken(2), hammer(2))) {
			BlockPos pos = BrokenItems.isBroken(hammer) ? PLACE : PLACE.east(2);
			put(helper, hammer.copy(), pos);
			BlockState old = helper.getBlockState(pos).setValue(ThorsHammerBlock.BROKEN, false).setValue(ThorsHammerBlock.LIT, true);
			var saved = helper.getBlockEntity(pos, ThorsHammerBlockEntity.class).saveWithFullMetadata(level.registryAccess());
			helper.setBlock(pos, Blocks.AIR);
			helper.setBlock(pos, old);
			level.setBlockEntity(BlockEntity.loadStatic(helper.absolutePos(pos), old, saved, level.registryAccess()));
		}

		// Nobody touches it, and no lightning hits it.
		helper.runAfterDelay(5, () -> {
			assertLiesBroken(helper, PLACE, broken(2));
			assertSlams(helper, PLACE.east(2), 2);
			helper.assertBlockProperty(PLACE.east(2), ThorsHammerBlock.BROKEN, false);
			helper.succeed();
		});
	}

	/** Whatever breaks it on its flight, everyone sees it, and it comes back. */
	@GameTest(maxTicks = 100)
	public void breaksOnItsFlight(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, hammer(2));
		throwAt(player, helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)), InteractionHand.MAIN_HAND);
		ThrownHammer thrown = inTheAir(helper).getFirst();
		thrown.tick();
		helper.assertFalse(BrokenItems.isBroken(thrown.getHammer()), "It should be whole until then");
		thrown.getWeaponItem().hurtAndBreak(5000, helper.getLevel(), player, whole -> {
		});
		thrown.tick();
		assertSame(helper, thrown.getHammer(), broken(2), "In the air");
		helper.runAfterDelay(80, () -> {
			assertBack(helper, player, 3);
			assertSame(helper, player.getMainHandItem(), broken(2), "Back in the hand");
			helper.succeed();
		});
	}

	/** Those who died get broken ones back too, just as they were. */
	@GameTest(maxTicks = 160)
	public void brokenHammerFliesBackToThoseWhoDied(GameTestHelper helper) {
		ground(helper);
		ServerPlayer player = player(helper, THROWER, broken(2));
		player.setHealth(0.0F);
		dropEverything(player);
		helper.assertTrue(player.getInventory().isEmpty() && hammersOnTheGround(helper).isEmpty() && ReturningHammers.isWaiting(player), "It should be kept");
		player.setHealth(20.0F);
		boolean[] seen = {false};
		helper.onEachTick(() -> onTheirWay(player).forEach(thrown -> {
			seen[0] = true;
			assertSame(helper, thrown.getHammer(), broken(2), "On its way");
		}));
		helper.startSequence().thenIdle(ReturningHammers.PAUSE + 60).thenExecute(() -> {
			helper.assertTrue(seen[0], "Nobody could see it");
			assertSame(helper, player.getInventory().getItem(3), broken(2), "Back again");
			player.discard();
		}).thenSucceed();
	}
}
