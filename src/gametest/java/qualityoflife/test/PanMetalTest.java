package qualityoflife.test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Deposit;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.PanItem;
import qualityoflife.coffee.PanMetal;
import qualityoflife.coffee.Roast;

/** What someone found stays in the pan until they put it down and take it out, and never gets lost or doubled. */
public class PanMetalTest {
	private static final BlockPos BLOCK = PanningTest.BLOCK;
	private static final BlockPos PLACE = BLOCK.above();
	private static final Item PAN = Coffee.PAN.asItem();
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	private static final Map<Metal, Integer> SOME = Map.of(Metal.GOLD_INGOT, 1, Metal.GOLD_NUGGET, 7, Metal.IRON_NUGGET, 3, Metal.FERRITE_DUST, 2);

	private static ItemStack pans(int count, Map<Metal, Integer> metal) {
		ItemStack stack = new ItemStack(PAN, count);
		stack.set(Coffee.PAN_METAL, new PanMetal(metal));
		return stack;
	}

	/** In a mesa on a block of red sand, with this in the main hand. */
	private static CoffeeTest.Reader start(GameTestHelper helper, ItemStack stack) {
		CoffeeTest.Reader player = PanningTest.start(helper, Biomes.BADLANDS, Blocks.RED_SAND);
		helper.setBlock(PLACE, Blocks.AIR);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		PanningLuck.find(helper.getLevel(), Deposit.MESA, new Deposit.Find(Metal.GOLD_NUGGET, 2));
		return player;
	}

	private static void end(GameTestHelper helper, ServerPlayer player) {
		PanningLuck.end(helper.getLevel());
		level(helper).getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(12.0)).forEach(ItemEntity::discard);
		PanningTest.end(helper, player);
		PanningTest.empty(helper);
	}

	private static ServerLevel level(GameTestHelper helper) {
		return helper.getLevel();
	}

	/** Sifts one block, or a part of it. */
	private static void sift(GameTestHelper helper, CoffeeTest.Reader player, int ticks) {
		if (!player.isUsingItem()) {
			CoffeeTest.click(helper, player, BLOCK);
			helper.assertTrue(player.isUsingItem(), "They don't sift");
		}

		PanningTest.hold(player, ticks);
	}

	private static void siftAll(GameTestHelper helper, CoffeeTest.Reader player) {
		sift(helper, player, PanItem.SIFT_TICKS + 1);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
	}

	private static void act(ServerPlayer player, ServerboundPlayerActionPacket.Action action) {
		player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.DOWN));
	}

	private static void count(Map<Item, Integer> all, ItemStack stack) {
		if (!stack.isEmpty()) {
			all.merge(stack.getItem(), stack.getCount(), Integer::sum);
			PanningTest.metal(stack).forEach((metal, pieces) -> all.merge(metal.item, pieces * stack.getCount(), Integer::sum));
		}
	}

	/** Everything that someone carries, that lies on the ground, and that is in the pans that stand here. */
	private static Map<Item, Integer> all(GameTestHelper helper, ServerPlayer player) {
		Map<Item, Integer> all = new HashMap<>();
		IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem).forEach(stack -> count(all, stack));
		level(helper).getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(12.0)).forEach(item -> count(all, item.getItem()));
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> {
			if (helper.getBlockState(pos).is(Coffee.PAN)) {
				PanMetal metal = helper.getBlockEntity(pos.immutable(), PanBlockEntity.class).getMetal();
				all.merge(PAN, 1, Integer::sum);

				if (metal != null) {
					metal.pieces().forEach((piece, count) -> all.merge(piece.item, count, Integer::sum));
				}
			}
		});
		return all;
	}

	private static Map<Item, Integer> with(int pans, Map<Metal, Integer> metal) {
		Map<Item, Integer> all = new HashMap<>(Map.of(PAN, pans));
		metal.forEach((piece, count) -> all.put(piece.item, count));
		return all;
	}

	private static void assertAll(GameTestHelper helper, ServerPlayer player, String when, Map<Item, Integer> expected) {
		helper.assertTrue(all(helper, player).equals(expected), when + " there is " + all(helper, player) + " and not " + expected);
	}

	private static void assertMetal(GameTestHelper helper, ItemStack stack, int pans, Map<Metal, Integer> metal) {
		helper.assertTrue(stack.is(PAN) && stack.getCount() == pans && PanningTest.metal(stack).equals(metal), "There is " + stack + " with " + PanningTest.metal(stack) + " and not " + pans + " with " + metal);
	}

	private static void fillInventory(ServerPlayer player) {
		for (int slot = 1; slot < Inventory.INVENTORY_SIZE; slot++) {
			player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
		}
	}

	private static PanMetal placed(GameTestHelper helper) {
		return helper.getBlockEntity(PLACE, PanBlockEntity.class).getMetal();
	}

	/** Puts it down where they panned. */
	private static void place(GameTestHelper helper, CoffeeTest.Reader player) {
		player.setShiftKeyDown(true);
		CoffeeTest.click(helper, player, BLOCK);
		player.setShiftKeyDown(false);
		helper.assertBlockPresent(Coffee.PAN, PLACE);
	}

	// While panning

	/** One pan stays in the hand with the metal in it, and the others go where there is room. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void onePanOfAStackGetsIt(GameTestHelper helper) {
		for (int count : new int[] {1, 2, 64}) {
			for (boolean full : new boolean[] {false, true}) {
				CoffeeTest.Reader player = start(helper, new ItemStack(PAN, count));

				if (full) {
					fillInventory(player);
				}

				siftAll(helper, player);
				assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 2));
				helper.assertTrue(player.isUsingItem(), "It stopped");
				Map<Item, Integer> expected = with(count, Map.of(Metal.GOLD_NUGGET, 2));

				if (full) {
					expected.put(Items.DIRT, 35 * 64);
				}

				assertAll(helper, player, "With " + count + " pans", expected);
				helper.assertTrue(CoffeeTest.items(helper).getOrDefault(PAN, 0) == (full ? count - 1 : 0), "On the ground there are " + CoffeeTest.items(helper));
				// And the next one goes into the same.
				helper.setBlock(BLOCK, Blocks.RED_SAND);
				siftAll(helper, player);
				assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 4));
				expected.put(Items.GOLD_NUGGET, 4);
				assertAll(helper, player, "After another block", expected);
				end(helper, player);
			}
		}

		// Pans with the same in them can be a stack too.
		CoffeeTest.Reader player = start(helper, pans(3, Map.of(Metal.GOLD_NUGGET, 5)));
		siftAll(helper, player);
		assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 7));
		assertAll(helper, player, "With full pans", with(3, Map.of(Metal.GOLD_NUGGET, 17)));
		end(helper, player);
		helper.succeed();
	}

	/** More than 64 of a kind don't fit. What is too much falls down. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void holds64OfEach(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, pans(2, Map.of(Metal.GOLD_NUGGET, 63, Metal.IRON_INGOT, 64)));
		siftAll(helper, player);
		assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 64, Metal.IRON_INGOT, 64));
		helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Items.GOLD_NUGGET, 1)), "On the ground there are " + CoffeeTest.items(helper));
		helper.assertTrue(player.message.equals("Found 2 gold nuggets"), "It says " + player.message);
		helper.setBlock(BLOCK, Blocks.RED_SAND);
		siftAll(helper, player);
		assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 64, Metal.IRON_INGOT, 64));
		assertAll(helper, player, "With full pans", with(2, Map.of(Metal.GOLD_NUGGET, 63 * 2 + 4, Metal.IRON_INGOT, 128)));
		end(helper, player);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void saysWhatItFound(GameTestHelper helper) {
		Map<List<Deposit.Find>, String> gold = Map.of(
				List.of(), "nothing",
				List.of(new Deposit.Find(Metal.GOLD_NUGGET, 1)), "Found a gold nugget",
				List.of(new Deposit.Find(Metal.GOLD_NUGGET, 2)), "Found 2 gold nuggets",
				List.of(new Deposit.Find(Metal.GOLD_INGOT, 1)), "Found a gold ingot!");
		Deposit.Find dust = new Deposit.Find(Metal.FERRITE_DUST, 1);
		Map<List<Deposit.Find>, String> iron = Map.of(
				List.of(), "nothing",
				List.of(new Deposit.Find(Metal.IRON_NUGGET, 1)), "Found an iron nugget",
				List.of(new Deposit.Find(Metal.IRON_NUGGET, 2)), "Found 2 iron nuggets",
				List.of(new Deposit.Find(Metal.IRON_INGOT, 1)), "Found an iron ingot!",
				List.of(dust), "Found ferrite dust",
				List.of(dust, new Deposit.Find(Metal.IRON_NUGGET, 1)), "Found ferrite dust and an iron nugget",
				List.of(dust, new Deposit.Find(Metal.IRON_NUGGET, 2)), "Found ferrite dust and 2 iron nuggets",
				List.of(dust, new Deposit.Find(Metal.IRON_INGOT, 1)), "Found ferrite dust and an iron ingot!");
		gold.forEach((finds, message) -> assertSays(helper, Deposit.MESA, finds, message));
		PanningTest.inRiver(helper, Map.of(new BlockPos(0, 0, 40), Biomes.CHERRY_GROVE), () -> iron.forEach((finds, message) -> assertSays(helper, Deposit.CHERRY_GROVE, finds, message)));
		helper.succeed();
	}

	private static void assertSays(GameTestHelper helper, Deposit deposit, List<Deposit.Find> finds, String message) {
		CoffeeTest.Reader player = PanningTest.start(helper, deposit == Deposit.MESA ? Biomes.BADLANDS : Biomes.RIVER, Blocks.GRAVEL);
		player.message = "nothing";
		PanningLuck.find(level(helper), deposit, finds.toArray(Deposit.Find[]::new));
		siftAll(helper, player);
		helper.assertTrue(player.message.equals(message), "For " + finds + " it says " + player.message);
		Map<Metal, Integer> metal = new HashMap<>();
		finds.forEach(find -> metal.put(find.metal(), find.count()));
		assertAll(helper, player, "With " + finds, with(2, metal));
		assertMetal(helper, player.getMainHandItem(), finds.isEmpty() ? 2 : 1, metal);
		PanningLuck.end(level(helper));
		PanningTest.end(helper, player);
	}

	/** It goes into the pan that did the work, also if it is in the other hand. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void eitherHand(GameTestHelper helper) {
		for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Items.STICK), new ItemStack(PAN, 3))) {
			CoffeeTest.Reader player = start(helper, other.copy());
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(PAN, 2));
			BlockPos real = helper.absolutePos(BLOCK);
			player.gameMode.useItemOn(player, level(helper), player.getOffhandItem(), InteractionHand.OFF_HAND, new BlockHitResult(Vec3.atBottomCenterOf(real).add(0.0, 1.0, 0.0), Direction.UP, real, false));
			helper.assertTrue(player.getUsedItemHand() == InteractionHand.OFF_HAND, "They use the other hand");
			siftAll(helper, player);
			assertMetal(helper, player.getOffhandItem(), 1, Map.of(Metal.GOLD_NUGGET, 2));
			helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), other) || other.isEmpty() && PanningTest.metal(player.getMainHandItem()).isEmpty(), "In the main hand there is " + player.getMainHandItem());
			Map<Item, Integer> expected = with(2, Map.of(Metal.GOLD_NUGGET, 2));
			count(expected, other);
			assertAll(helper, player, "With " + other + " in the main hand", expected);
			end(helper, player);
		}

		helper.succeed();
	}

	/** Whoever changes the pan while the button is held starts over. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void changingPansStartsOver(GameTestHelper helper) {
		Map<String, Consumer<CoffeeTest.Reader>> ways = Map.of(
				"swapping hands", player -> act(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND),
				"another slot", player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1)),
				"the inventory", player -> {
					ItemStack first = player.getMainHandItem();
					player.setItemInHand(InteractionHand.MAIN_HAND, player.getInventory().getItem(1));
					player.getInventory().setItem(1, first);
				});

		ways.forEach((name, way) -> {
			CoffeeTest.Reader player = start(helper, pans(1, Map.of(Metal.GOLD_INGOT, 1)));
			player.getInventory().setItem(1, pans(1, Map.of(Metal.IRON_INGOT, 1)));
			player.setItemInHand(InteractionHand.OFF_HAND, pans(1, Map.of(Metal.IRON_INGOT, 1)));
			sift(helper, player, 35);
			way.accept(player);
			sift(helper, player, 35);
			helper.assertBlockPresent(Blocks.RED_SAND, BLOCK);
			assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.IRON_INGOT, 1));
			siftAll(helper, player);
			assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.IRON_INGOT, 1, Metal.GOLD_NUGGET, 2));
			assertAll(helper, player, "After " + name, with(3, Map.of(Metal.GOLD_INGOT, 1, Metal.IRON_INGOT, 2, Metal.GOLD_NUGGET, 2)));
			end(helper, player);
		});
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void droppingIt(GameTestHelper helper) {
		// All of it.
		CoffeeTest.Reader player = start(helper, pans(2, SOME));
		sift(helper, player, 35);
		act(player, ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS);
		PanningTest.hold(player, 20);
		helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().isEmpty(), "They still have " + player.getMainHandItem());
		helper.assertBlockPresent(Blocks.RED_SAND, BLOCK);
		assertMetal(helper, level(helper).getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(12.0)).getFirst().getItem(), 2, SOME);
		end(helper, player);

		// One of them, and then it goes on with the other.
		player = start(helper, pans(2, Map.of(Metal.GOLD_NUGGET, 5)));
		sift(helper, player, 35);
		act(player, ServerboundPlayerActionPacket.Action.DROP_ITEM);
		siftAll(helper, player);
		assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 7));
		assertAll(helper, player, "After dropping one", with(2, Map.of(Metal.GOLD_NUGGET, 12)));
		end(helper, player);

		// By dying.
		player = start(helper, new ItemStack(PAN, 3));
		siftAll(helper, player);
		player.die(level(helper).damageSources().generic());
		helper.assertTrue(player.getMainHandItem().isEmpty(), "They kept " + player.getMainHandItem());
		assertAll(helper, player, "After dying", with(3, Map.of(Metal.GOLD_NUGGET, 2)));
		end(helper, player);
		helper.succeed();
	}

	// Taking it out

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 600)
	public void putDownAndTakenOut(GameTestHelper helper) {
		List<ItemStack> hands = List.of(ItemStack.EMPTY, new ItemStack(BERRIES, 3), new ItemStack(Items.STICK), new ItemStack(Items.DIRT, 5), new ItemStack(PAN, 2), new ItemStack(Items.CHICKEN_SPAWN_EGG));
		CoffeeTest.Reader player = start(helper, ItemStack.EMPTY);
		var sequence = helper.startSequence();

		for (ItemStack hand : hands) {
			sequence.thenExecute(() -> {
				player.getInventory().clearContent();
				player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, SOME));
				helper.setBlock(PLACE, Blocks.AIR);
				place(helper, player);
				helper.assertTrue(player.getMainHandItem().isEmpty() && placed(helper).pieces().equals(SOME), "In the placed pan there is " + placed(helper));
				player.setItemInHand(InteractionHand.MAIN_HAND, hand.copy());
				// The button is still held.
				CoffeeTest.click(helper, player, PLACE);
				helper.assertTrue(placed(helper) != null, "It came out at once");
			}).thenIdle(8).thenExecute(() -> {
				CoffeeTest.click(helper, player, PLACE);
				helper.assertTrue(placed(helper) == null, "With " + hand + " it stays in");
				helper.assertBlockPresent(Coffee.PAN, PLACE);
				Map<Item, Integer> expected = with(1, SOME);
				count(expected, hand);
				assertAll(helper, player, "With " + hand + " in the hand", expected);
				helper.assertTrue(CoffeeTest.items(helper).isEmpty() && IntStream.range(0, PanBlockEntity.PLACES).allMatch(i -> helper.getBlockEntity(PLACE, PanBlockEntity.class).get(i) == null), "Something else happened");
			}).thenIdle(8);
		}

		// Now the berries go in.
		sequence.thenExecute(() -> {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BERRIES, 3));
			CoffeeTest.click(helper, player, PLACE);
			helper.assertTrue(helper.getBlockEntity(PLACE, PanBlockEntity.class).get(0) == Roast.BERRY, "No berry goes in any more");
			helper.setBlock(PLACE, Blocks.AIR);
			CoffeeTest.clearItems(helper);
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, SOME));
			place(helper, player);
		}).thenIdle(8).thenExecute(() -> {
			// A full inventory.
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 64));
			fillInventory(player);
			CoffeeTest.click(helper, player, PLACE);
			helper.assertTrue(placed(helper) == null, "It stays in");
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Items.GOLD_INGOT, 1, Items.GOLD_NUGGET, 7, Items.IRON_NUGGET, 3, Metal.FERRITE_DUST.item, 2)), "On the ground there are " + CoffeeTest.items(helper));
			// Sneaking with an empty hand, whatever is in the other one.
			CoffeeTest.clearItems(helper);
			helper.setBlock(PLACE, Blocks.AIR);
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, SOME));
			place(helper, player);
		}).thenIdle(8).thenExecute(() -> {
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
			player.setShiftKeyDown(true);
			CoffeeTest.click(helper, player, PLACE);
			Map<Item, Integer> expected = with(1, SOME);
			expected.put(Items.TORCH, 1);
			helper.assertTrue(placed(helper) == null, "Sneaking leaves it in");
			assertAll(helper, player, "After sneaking", expected);
			end(helper, player);
		}).thenSucceed();
	}

	/** In the same tick, as it can happen on a server. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void twoPlayersAtOnce(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, pans(1, SOME));
		CoffeeTest.Reader other = CoffeeTest.player(helper, pans(1, Map.of(Metal.IRON_INGOT, 9)));
		player.setShiftKeyDown(true);
		other.setShiftKeyDown(true);
		CoffeeTest.click(helper, player, BLOCK);
		CoffeeTest.click(helper, other, BLOCK);
		helper.assertTrue(placed(helper).pieces().equals(SOME), "In the placed pan there is " + placed(helper));
		assertMetal(helper, other.getMainHandItem(), 1, Map.of(Metal.IRON_INGOT, 9));
		player.setShiftKeyDown(false);
		other.setShiftKeyDown(false);
		other.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.startSequence().thenIdle(8).thenExecute(() -> {
			CoffeeTest.click(helper, player, PLACE);
			CoffeeTest.click(helper, other, PLACE);
			assertAll(helper, player, "For the first one", with(1, SOME));
			helper.assertTrue(other.getInventory().isEmpty(), "The second one got something too");
			CoffeeTest.leave(other);
			end(helper, player);
		}).thenSucceed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void creativeModeDoublesNothing(GameTestHelper helper) {
		for (int count : new int[] {1, 3}) {
			CoffeeTest.Reader player = start(helper, pans(count, Map.of(Metal.GOLD_NUGGET, 5)));
			player.setGameMode(GameType.CREATIVE);
			place(helper, player);
			helper.assertTrue(placed(helper).pieces().equals(Map.of(Metal.GOLD_NUGGET, 5)), "In the placed pan there is " + placed(helper));
			// The game gives creative mode as many as there were.
			assertMetal(helper, player.getMainHandItem(), count, Map.of());
			helper.assertTrue(all(helper, player).get(Items.GOLD_NUGGET) == 5 * count, "There is " + all(helper, player));
			// Breaking it gives what was in it, like a chest.
			player.gameMode.destroyBlock(helper.absolutePos(PLACE));
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Items.GOLD_NUGGET, 5)), "Creative mode left " + CoffeeTest.items(helper));
			CoffeeTest.clearItems(helper);
			siftAll(helper, player);
			assertMetal(helper, player.getMainHandItem(), 1, Map.of(Metal.GOLD_NUGGET, 2));
			end(helper, player);
		}

		helper.succeed();
	}

	// The block

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void breakingItGivesAnEmptyPan(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, ItemStack.EMPTY);
		BlockPos pos = helper.absolutePos(PLACE);
		Map<String, Runnable> ways = Map.of(
				"a player", () -> player.gameMode.destroyBlock(pos),
				"setblock destroy", () -> CoffeeTest.command(helper, "setblock %d %d %d stone destroy".formatted(pos.getX(), pos.getY(), pos.getZ())),
				"an explosion", () -> level(helper).explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 1.0F, Level.ExplosionInteraction.TNT));
		ways.forEach((name, way) -> {
			helper.setBlock(BLOCK, Blocks.STONE);
			helper.setBlock(PLACE, Blocks.AIR);
			player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, SOME));
			place(helper, player);
			way.run();
			helper.assertTrue(!helper.getBlockState(PLACE).is(Coffee.PAN), "It is still there after " + name);
			helper.assertTrue(CoffeeTest.items(helper).equals(with(1, SOME)), "After " + name + " there is " + CoffeeTest.items(helper));
			helper.getEntities(EntityTypes.ITEM).forEach(item -> helper.assertTrue(PanningTest.metal(item.getItem()).isEmpty(), "There is metal in the pan too"));
			CoffeeTest.clearItems(helper);
		});
		helper.setBlock(PLACE, Blocks.AIR);
		player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, Map.of(Metal.IRON_NUGGET, 4)));
		place(helper, player);
		CoffeeTest.command(helper, "setblock %d %d %d stone".formatted(pos.getX(), pos.getY(), pos.getZ()));
		System.out.println("COFFEE setblock without destroy left " + CoffeeTest.items(helper) + " of a pan with 4 iron nuggets");
		helper.assertTrue(!CoffeeTest.items(helper).containsKey(PAN) && CoffeeTest.items(helper).getOrDefault(Items.IRON_NUGGET, 0) <= 4, "Setblock doubled something");
		end(helper, player);
		helper.succeed();
	}

	/** In the river where they panned. Flowing water doesn't wash it away. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void standsInWater(GameTestHelper helper) {
		PanningTest.inRiver(helper, Map.of(new BlockPos(0, 0, 16), Biomes.BADLANDS), () -> {
			CoffeeTest.Reader player = PanningTest.startInWater(helper, Blocks.SAND, 2);
			player.setItemInHand(InteractionHand.MAIN_HAND, pans(1, SOME));
			place(helper, player);
			CoffeeTest.leave(player);
			CoffeeTest.clearItems(helper);
		});
		helper.setBlock(PLACE.west(), Blocks.AIR);
		helper.runAfterDelay(20, () -> {
			helper.assertBlockPresent(Coffee.PAN, PLACE);
			helper.assertTrue(placed(helper).pieces().equals(SOME) && helper.getBlockState(PLACE).getFluidState().isSource(), "In the river there is " + placed(helper));
			helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "There is " + CoffeeTest.items(helper));
			PanningTest.empty(helper);
			helper.succeed();
		});
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void savesAndCopies(GameTestHelper helper) {
		ServerLevel level = level(helper);
		CoffeeTest.Reader player = start(helper, pans(1, SOME));
		ItemStack pan = player.getMainHandItem().copy();

		// The item, on the disk and on its way to the clients.
		RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		ItemStack loaded = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, pan).getOrThrow()).getOrThrow();
		helper.assertTrue(ItemStack.matches(loaded, pan) && PanningTest.metal(loaded).equals(SOME), "Loading it gives " + PanningTest.metal(loaded));
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		ItemStack.STREAM_CODEC.encode(buffer, pan);
		ItemStack sent = ItemStack.STREAM_CODEC.decode(buffer);
		helper.assertTrue(ItemStack.matches(sent, pan), "Clients get " + PanningTest.metal(sent));

		// The block.
		place(helper, player);
		BlockState state = helper.getBlockState(PLACE);
		PanBlockEntity placed = helper.getBlockEntity(PLACE, PanBlockEntity.class);
		CompoundTag saved = placed.saveWithFullMetadata(level.registryAccess());
		helper.assertTrue(!placed.getUpdateTag(level.registryAccess()).isEmpty(), "Clients are not told");
		helper.setBlock(PLACE, Blocks.AIR);
		CoffeeTest.clearItems(helper);
		helper.setBlock(PLACE, state);
		helper.assertTrue(placed(helper) == null, "A new pan has " + placed(helper));
		placed = helper.getBlockEntity(PLACE, PanBlockEntity.class);
		placed.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
		helper.assertTrue(placed(helper).pieces().equals(SOME), "Loading it gives " + placed(helper));

		// What someone in creative mode picks is empty.
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		placed.saveCustomOnly(output);
		placed.removeComponentsFromTag(output);
		helper.assertTrue(output.isEmpty() && placed.collectComponents().isEmpty(), "A copy would have " + output.buildResult());
		player.setGameMode(GameType.CREATIVE);
		player.getInventory().clearContent();
		player.connection.handlePickItemFromBlock(new ServerboundPickItemFromBlockPacket(helper.absolutePos(PLACE), true));
		assertMetal(helper, player.getMainHandItem(), 1, Map.of());

		// Old pans know nothing about metal.
		saved.remove("metal");
		placed.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
		helper.assertTrue(placed(helper) == null, "An old pan has " + placed(helper));
		end(helper, player);
		helper.succeed();
	}

	// Other uses

	/** Only empty pans become a French press, in the table, from the recipe book and in a crafter. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void pressTakesOnlyEmptyPans(GameTestHelper helper) {
		ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
		helper.assertTrue(CoffeeTest.craft(helper, 1, 3, bottle, new ItemStack(PAN), bottle.copy()).is(Coffee.FRENCH_PRESS.asItem()), "It doesn't work with an empty pan");
		helper.assertTrue(CoffeeTest.craft(helper, 1, 3, bottle, pans(1, Map.of(Metal.IRON_NUGGET, 1)), bottle.copy()).isEmpty(), "It takes a pan with metal in it");
		CraftingInput input = CraftingInput.of(1, 3, List.of(bottle, pans(1, SOME), bottle.copy()));
		helper.assertTrue(CrafterBlock.getPotentialResults(level(helper), input).isEmpty(), "A crafter takes a pan with metal in it");

		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		var recipe = level(helper).recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("french_press"))).orElseThrow();

		for (int empty = 0; empty <= 1; empty++) {
			Inventory inventory = player.getInventory();
			inventory.clearContent();
			inventory.setItem(0, pans(1, SOME));
			inventory.setItem(1, new ItemStack(Items.GLASS_BOTTLE, 2));
			inventory.setItem(2, new ItemStack(PAN, empty));
			CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(level(helper), helper.absolutePos(PLACE)));
			RecipeBookMenu.PostPlaceAction action = menu.handlePlacement(false, false, recipe, level(helper), inventory);
			helper.assertTrue((action == RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE) == (empty == 0), "With " + empty + " empty pans: " + action);
			helper.assertTrue(menu.getResultSlot().getItem().is(Coffee.FRENCH_PRESS.asItem()) == (empty == 1), "The table offers " + menu.getResultSlot().getItem());
			assertMetal(helper, inventory.getItem(0), 1, SOME);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** Nobody burns or composts their gold by accident, and hoppers carry it along. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void otherBlocksLeaveItAlone(GameTestHelper helper) {
		helper.setBlock(PLACE, Blocks.FURNACE);
		helper.assertTrue(!helper.getBlockEntity(PLACE, FurnaceBlockEntity.class).canPlaceItem(1, pans(1, SOME)), "It burns");
		helper.setBlock(PLACE, Blocks.COMPOSTER);
		ItemStack pan = pans(1, SOME);
		ComposterBlock.insertItem(null, helper.getBlockState(PLACE), level(helper), pan, helper.absolutePos(PLACE));
		assertMetal(helper, pan, 1, SOME);
		helper.setBlock(PLACE, Blocks.CHEST);
		helper.setBlock(PLACE.above(), Blocks.HOPPER);
		HopperBlockEntity hopper = helper.getBlockEntity(PLACE.above(), HopperBlockEntity.class);
		hopper.setItem(0, pans(1, SOME));
		hopper.setItem(1, new ItemStack(PAN));
		hopper.setItem(2, pans(1, SOME));
		helper.startSequence().thenExecuteAfter(40, () -> {
			var chest = helper.getBlockEntity(PLACE, ChestBlockEntity.class);
			helper.assertTrue(hopper.isEmpty(), "The hopper still has something");
			assertMetal(helper, chest.getItem(0), 2, SOME);
			assertMetal(helper, chest.getItem(1), 1, Map.of());
			PanningTest.empty(helper);
		}).thenSucceed();
	}

	@GameTest
	public void tooltipLists(GameTestHelper helper) {
		List<String> lines = pans(1, SOME).getTooltipLines(Item.TooltipContext.of(level(helper)), null, TooltipFlag.NORMAL).stream().map(Component::getString).toList();
		helper.assertTrue(lines.equals(List.of("Pan", "Gold Ingot x1", "Gold Nugget x7", "Iron Nugget x3", "Ferrite Dust x2", "Dries coffee berries in the sun",
				"Hold on sand or gravel to pan for gold or iron", "Deserts, mesas and their rivers, rivers near cherry groves")), "It says " + lines);
		helper.succeed();
	}

	/** Nine places, ingots first, and something of everything. */
	@GameTest
	public void showsWhatIsInIt(GameTestHelper helper) {
		Map<Map<Metal, Integer>, String> pans = Map.of(
				Map.of(Metal.GOLD_NUGGET, 1), "n",
				Map.of(Metal.GOLD_NUGGET, 5), "nnnnn",
				Map.of(Metal.GOLD_NUGGET, 64), "nnnnnnnnn",
				Map.of(Metal.GOLD_INGOT, 1, Metal.GOLD_NUGGET, 20), "Gnnnnnnnn",
				Map.of(Metal.GOLD_INGOT, 64, Metal.IRON_INGOT, 64, Metal.GOLD_NUGGET, 64, Metal.IRON_NUGGET, 64, Metal.FERRITE_DUST, 64), "GGGGGInid",
				Map.of(Metal.IRON_NUGGET, 3, Metal.FERRITE_DUST, 2), "iiidd",
				SOME, "Gnnnnnnid");
		Map<Metal, String> letters = new EnumMap<>(Map.of(Metal.GOLD_INGOT, "G", Metal.IRON_INGOT, "I", Metal.GOLD_NUGGET, "n", Metal.IRON_NUGGET, "i", Metal.FERRITE_DUST, "d"));
		pans.forEach((metal, expected) -> {
			StringBuilder shown = new StringBuilder();

			for (int place : new int[] {4, 0, 8, 2, 6, 3, 5, 1, 7}) {
				shown.append(letters.getOrDefault(new PanMetal(metal).shown(place), ""));
			}

			helper.assertTrue(shown.toString().equals(expected), "For " + metal + " it shows " + shown);
		});
		helper.succeed();
	}
}
