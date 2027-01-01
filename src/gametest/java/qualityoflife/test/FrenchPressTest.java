package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.FrenchPressBlock;
import qualityoflife.coffee.FrenchPressBlock.Liquid;
import qualityoflife.coffee.FrenchPressBlockEntity;
import qualityoflife.coffee.Roast;

/** Coffee out of two beans and a bottle of water. */
public class FrenchPressTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final List<Roast> ROASTS = List.of(Roast.LIGHT, Roast.MID, Roast.DARK);
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	private static final Item LIGHT = Coffee.BEANS.get(Roast.LIGHT);
	private static final Item MID = Coffee.BEANS.get(Roast.MID);
	private static final Item DARK = Coffee.BEANS.get(Roast.DARK);

	private static FrenchPressBlockEntity press(GameTestHelper helper) {
		return helper.getBlockEntity(PLACE, FrenchPressBlockEntity.class);
	}

	/** An empty one on stone, and someone in front of it. */
	private static CoffeeTest.Reader start(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.STONE);
		helper.setBlock(PLACE, Coffee.FRENCH_PRESS);
		return CoffeeTest.player(helper, ItemStack.EMPTY);
	}

	/** Clicks on it with each of these, one after the other, and returns what is left of the last one. */
	private static ItemStack use(GameTestHelper helper, CoffeeTest.Reader player, BlockPos pos, ItemStack... stacks) {
		for (ItemStack stack : stacks) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
			player.message = null;
			helper.assertTrue(CoffeeTest.click(helper, player, pos) instanceof InteractionResult.Success, "A click with " + stack + " does nothing");
		}

		return player.getMainHandItem();
	}

	private static ItemStack[] beans(Item... beans) {
		return List.of(beans).stream().map(ItemStack::new).toArray(ItemStack[]::new);
	}

	/** Lets it brew for this many ticks at once. */
	private static void brew(GameTestHelper helper, int ticks) {
		for (int i = 0; i < ticks; i++) {
			BlockState state = helper.getBlockState(PLACE);
			BlockEntityTicker<FrenchPressBlockEntity> ticker = state.getTicker(helper.getLevel(), Coffee.FRENCH_PRESS_ENTITY);
			helper.assertTrue(ticker != null, "It stopped after " + i + " ticks");
			ticker.tick(helper.getLevel(), helper.absolutePos(PLACE), state, press(helper));
		}
	}

	private static void assertHolds(GameTestHelper helper, String when, Liquid liquid, boolean brewing, Roast... beans) {
		BlockState state = helper.getBlockState(PLACE);
		helper.assertTrue(state.getValue(FrenchPressBlock.LIQUID) == liquid && state.getValue(FrenchPressBlock.BREWING) == brewing && press(helper).getBeans().equals(List.of(beans)),
				when + " there is " + state + " with " + press(helper).getBeans());
	}

	private static void assertSays(GameTestHelper helper, CoffeeTest.Reader player, String message) {
		for (ItemStack stack : List.of(ItemStack.EMPTY, new ItemStack(Items.STICK), new ItemStack(Items.TORCH), new ItemStack(Items.WATER_BUCKET))) {
			helper.assertTrue(ItemStack.matches(use(helper, player, PLACE, stack.copy()), stack), "It took " + stack);
			helper.assertTrue(message.equals(player.message), "With " + stack + " it said " + player.message + " instead of " + message);
		}
	}

	/** All nine at the same time, by themselves. The weaker beans decide, whichever come first, and the water can come at any time. */
	@GameTest(maxTicks = 300)
	public void brewsAllMixtures(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.STONE);
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		List<BlockPos> places = new ArrayList<>();

		for (Roast one : ROASTS) {
			for (Roast other : ROASTS) {
				BlockPos pos = new BlockPos(one.ordinal() * 2, 1, other.ordinal() * 2);
				helper.setBlock(pos, Coffee.FRENCH_PRESS);
				List<ItemStack> stacks = new ArrayList<>(List.of(new ItemStack(Coffee.BEANS.get(one)), new ItemStack(Coffee.BEANS.get(other))));
				stacks.add(places.size() % 3, CoffeeTest.water());

				for (ItemStack stack : stacks) {
					helper.assertTrue(!helper.getBlockState(pos).getValue(FrenchPressBlock.BREWING), "It brews too early");
					boolean water = stack.is(Items.POTION);
					ItemStack left = use(helper, player, pos, stack);
					helper.assertTrue(water ? left.is(Items.GLASS_BOTTLE) && left.getCount() == 1 : left.isEmpty(), "Of the " + stack + " there is left " + left);
				}

				helper.assertTrue(helper.getBlockState(pos).getValue(FrenchPressBlock.BREWING), one + " and " + other + " don't brew");
				places.add(pos);
			}
		}

		helper.startSequence().thenExecuteAfter(FrenchPressBlockEntity.BREW_TICKS - 2, () -> places.forEach(pos ->
				helper.assertTrue(helper.getBlockState(pos).getValue(FrenchPressBlock.BREWING), "It was ready too early"))).thenExecuteAfter(4, () -> {
					for (BlockPos pos : places) {
						Roast weaker = ROASTS.get(Math.min(pos.getX(), pos.getZ()) / 2 - 1);
						BlockState state = helper.getBlockState(pos);
						helper.assertTrue(!state.getValue(FrenchPressBlock.BREWING) && state.getValue(FrenchPressBlock.LIQUID).name().equals(weaker.name()), "At " + pos + " is " + state);
						ItemStack coffee = use(helper, player, pos, new ItemStack(Items.GLASS_BOTTLE));
						helper.assertTrue(coffee.is(Coffee.DRINKS.get(weaker)) && coffee.getCount() == 1, "At " + pos + " they got " + coffee);
						helper.assertTrue(helper.getBlockState(pos) == state.setValue(FrenchPressBlock.LIQUID, Liquid.NONE), "Then there is " + helper.getBlockState(pos));
						helper.assertTrue(helper.getBlockEntity(pos, FrenchPressBlockEntity.class).getBeans().isEmpty(), "The beans are still there");
					}

					CoffeeTest.leave(player);
				}).thenSucceed();
	}

	/** The water gets darker, and then the plunger goes down. Afterwards it is up again, and the press can be used once more. */
	@GameTest
	public void drawsThenPresses(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);

		for (int round = 0; round < 2; round++) {
			use(helper, player, PLACE, CoffeeTest.water(), new ItemStack(DARK), new ItemStack(DARK));
			List<String> liquids = new ArrayList<>();
			float pressed = 0.0F;

			for (int tick = 1; tick <= FrenchPressBlockEntity.BREW_TICKS; tick++) {
				brew(helper, 1);
				String liquid = helper.getBlockState(PLACE).getValue(FrenchPressBlock.LIQUID) + " " + tick;

				if (liquids.isEmpty() || !liquids.getLast().split(" ")[0].equals(liquid.split(" ")[0])) {
					liquids.add(liquid);
				}

				float now = press(helper).pressed(0.0F);
				helper.assertTrue(now >= pressed && now - pressed < 0.25F && (tick > FrenchPressBlockEntity.DRAW_TICKS || now == 0.0F), "After " + tick + " ticks the plunger jumped from " + pressed + " to " + now);
				pressed = now;
			}

			helper.assertTrue(pressed == FrenchPressBlockEntity.STEPS, "The plunger stopped at " + pressed);
			helper.assertTrue(liquids.equals(List.of("WATER 1", "LIGHT 25", "MID 50", "DARK 75")), "It went " + liquids);
			assertHolds(helper, "In the end", Liquid.DARK, false, Roast.DARK, Roast.DARK);
			helper.assertTrue(helper.getBlockState(PLACE).getTicker(helper.getLevel(), Coffee.FRENCH_PRESS_ENTITY) == null, "It still ticks");
			use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE));
			assertHolds(helper, "Afterwards", Liquid.NONE, false);
			helper.assertTrue(press(helper).pressed(0.0F) == 0.0F, "The plunger is still down");
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void saysWhatIsMissing(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		assertSays(helper, player, "Add 2 roasted coffee beans and a water bottle");
		use(helper, player, PLACE, CoffeeTest.water());
		assertSays(helper, player, "Add 2 roasted coffee beans");
		use(helper, player, PLACE, new ItemStack(LIGHT));
		assertSays(helper, player, "Add 1 more roasted coffee bean");
		use(helper, player, PLACE, new ItemStack(LIGHT));
		assertSays(helper, player, "Brewing…");
		brew(helper, FrenchPressBlockEntity.BREW_TICKS);
		assertSays(helper, player, "Take the coffee with a glass bottle");
		use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE));
		use(helper, player, PLACE, beans(MID, DARK));
		assertSays(helper, player, "Add a water bottle");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void refusesEverythingElse(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);

		for (int beans = 0; beans < 2; beans++) {
			helper.assertTrue(use(helper, player, PLACE, new ItemStack(BERRIES)).is(BERRIES), "The berry went in");
			helper.assertTrue("Dry the berries in a Pan first".equals(player.message), "It said " + player.message);

			for (ItemStack wrong : List.of(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION),
					PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER), new ItemStack(Items.POTION), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.COCOA_BEANS))) {
				helper.assertTrue(ItemStack.matches(use(helper, player, PLACE, wrong.copy()), wrong), "It took " + wrong);
				helper.assertTrue(player.message != null, "It said nothing about " + wrong);
			}

			use(helper, player, PLACE, new ItemStack(MID));
		}

		assertHolds(helper, "After two beans", Liquid.NONE, false, Roast.MID, Roast.MID);
		helper.assertTrue(use(helper, player, PLACE, new ItemStack(DARK)).is(DARK), "A third one went in");
		use(helper, player, PLACE, CoffeeTest.water());

		// Nothing goes in or out while it brews or when it is ready.
		for (int ready = 0; ready < 2; ready++) {
			for (ItemStack stack : List.of(new ItemStack(DARK), CoffeeTest.water(), new ItemStack(BERRIES), new ItemStack(ready == 0 ? Items.GLASS_BOTTLE : Items.STICK))) {
				helper.assertTrue(ItemStack.matches(use(helper, player, PLACE, stack.copy()), stack), "It took " + stack);
				helper.assertTrue((ready == 0 ? "Brewing…" : "Take the coffee with a glass bottle").equals(player.message), "With " + stack + " it said " + player.message);
			}

			if (ready == 0) {
				brew(helper, FrenchPressBlockEntity.BREW_TICKS);
			}
		}

		assertHolds(helper, "In the end", Liquid.MID, false, Roast.MID, Roast.MID);
		// A coffee isn't for the press, so that it can be drunk in front of it.
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.DRINKS.get(Roast.MID)));
		helper.assertTrue(CoffeeTest.click(helper, player, PLACE) instanceof InteractionResult.Pass, "Nobody can drink coffee in front of it");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void sneakingTakesTheBeansOut(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);

		// In the other hand as well, which the game treats in another way.
		for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Items.TORCH))) {
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.OFF_HAND, other);
			use(helper, player, PLACE, beans(LIGHT, DARK));
			player.setShiftKeyDown(true);
			use(helper, player, PLACE, ItemStack.EMPTY);
			helper.assertTrue(CoffeeTest.carries(player, LIGHT) == 1 && CoffeeTest.carries(player, DARK) == 1, "With " + other + " in the other hand they have " + player.getInventory().getItem(0));
			assertHolds(helper, "After sneaking", Liquid.NONE, false);
			player.setShiftKeyDown(false);
		}

		// The water stays.
		use(helper, player, PLACE, CoffeeTest.water(), new ItemStack(MID));
		player.getInventory().clearContent();
		player.setShiftKeyDown(true);
		use(helper, player, PLACE, ItemStack.EMPTY);
		helper.assertTrue(CoffeeTest.carries(player, MID) == 1, "The bean is still in the water");
		assertHolds(helper, "With water", Liquid.WATER, false);
		player.setShiftKeyDown(false);

		// And it is too late once it brews.
		use(helper, player, PLACE, beans(MID, MID));
		player.setShiftKeyDown(true);

		for (int i = 0; i < 2; i++) {
			player.getInventory().clearContent();
			use(helper, player, PLACE, ItemStack.EMPTY);
			helper.assertTrue(CoffeeTest.carries(player, MID) == 0 && player.message != null, "The beans came out again");

			if (i == 0) {
				brew(helper, FrenchPressBlockEntity.BREW_TICKS);
			}
		}

		assertHolds(helper, "In the end", Liquid.MID, false, Roast.MID, Roast.MID);
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void handsAndModes(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);

		// With the other hand, while this one is empty.
		for (ItemStack stack : List.of(new ItemStack(DARK, 2), new ItemStack(DARK, 2), CoffeeTest.water())) {
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.setItemInHand(InteractionHand.OFF_HAND, stack);
			InteractionResult first = player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
			helper.assertTrue(!first.consumesAction(), "The empty hand did something");
			helper.assertTrue(player.gameMode.useItemOn(player, level, stack, InteractionHand.OFF_HAND, hit).consumesAction(), "The other hand did nothing");
		}

		assertHolds(helper, "After the other hand", Liquid.WATER, true, Roast.DARK, Roast.DARK);
		helper.assertTrue(player.getOffhandItem().is(Items.GLASS_BOTTLE), "In the other hand is " + player.getOffhandItem());
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		brew(helper, FrenchPressBlockEntity.BREW_TICKS);

		// Of several bottles one is used, and the coffee goes into the pockets, or to the ground if they are full.
		helper.assertTrue(use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE, 3)).getCount() == 2, "It took " + player.getMainHandItem());
		helper.assertTrue(CoffeeTest.carries(player, Coffee.DRINKS.get(Roast.DARK)) == 1, "The coffee is gone");

		player.setGameMode(GameType.ADVENTURE);
		use(helper, player, PLACE, beans(LIGHT, LIGHT));
		use(helper, player, PLACE, CoffeeTest.water());
		brew(helper, FrenchPressBlockEntity.BREW_TICKS);

		for (int i = 0; i < player.getInventory().getNonEquipmentItems().size(); i++) {
			player.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
		}

		CoffeeTest.clearItems(helper);
		use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE, 2));
		helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Coffee.DRINKS.get(Roast.LIGHT), 1)), "With full pockets there is " + CoffeeTest.items(helper));
		CoffeeTest.clearItems(helper);

		// Creative mode keeps everything.
		player.getInventory().clearContent();
		player.setGameMode(GameType.CREATIVE);
		helper.assertTrue(use(helper, player, PLACE, beans(MID, MID)).is(MID), "Creative mode lost the bean");
		helper.assertTrue(use(helper, player, PLACE, CoffeeTest.water()).is(Items.POTION), "Creative mode lost the water");
		brew(helper, FrenchPressBlockEntity.BREW_TICKS);
		use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE));
		helper.assertTrue(CoffeeTest.carries(player, Coffee.DRINKS.get(Roast.MID)) == 1, "Creative mode gets no coffee");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** Whoever places it has the handle on their right. */
	@GameTest
	public void turnsToThePlayer(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.SAND);
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (Direction way : Direction.Plane.HORIZONTAL) {
			helper.setBlock(PLACE, Blocks.AIR);
			player.setYRot(way.toYRot());
			use(helper, player, PLACE.below(), new ItemStack(Coffee.FRENCH_PRESS));
			BlockState state = helper.getBlockState(PLACE);
			helper.assertTrue(state.is(Coffee.FRENCH_PRESS) && state.getValue(FrenchPressBlock.FACING) == way.getOpposite(), "Looking " + way + " there is " + state);
			helper.assertTrue(state.rotate(Rotation.CLOCKWISE_90).getValue(FrenchPressBlock.FACING) == way.getCounterClockWise(), "Structures can't turn it");
			helper.assertTrue(state.mirror(Mirror.LEFT_RIGHT).getValue(FrenchPressBlock.FACING) == (way.getAxis() == Direction.Axis.Z ? way : way.getOpposite()), "Structures can't mirror it");
		}

		CoffeeTest.leave(player);
		helper.setBlock(PLACE.below(), Blocks.AIR);
		helper.assertBlockPresent(Coffee.FRENCH_PRESS, PLACE);
		double height = helper.getBlockState(PLACE).getCollisionShape(helper.getLevel(), helper.absolutePos(PLACE)).max(Direction.Axis.Y);
		helper.assertTrue(height == 0.75, "It is " + height + " blocks high");
		helper.assertTrue(new ItemStack(Coffee.FRENCH_PRESS).getMaxStackSize() == 64, "It does not stack");
		helper.succeed();
	}

	/** Whenever and however it goes, the beans come back once. */
	@GameTest
	public void nothingIsLostOrDoubled(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		CoffeeTest.Reader player = start(helper);
		Map<String, Runnable> ways = Map.of(
				"a player", () -> player.gameMode.destroyBlock(pos),
				"setblock destroy", () -> CoffeeTest.command(helper, "setblock %d %d %d stone destroy".formatted(pos.getX(), pos.getY(), pos.getZ())),
				"an explosion", () -> level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 1.0F, Level.ExplosionInteraction.TNT));
		Map<String, Integer> times = Map.of("before it brews", 0, "when it begins", 1, "while it draws", 60, "while it is pressed", 150, "when it is ready", FrenchPressBlockEntity.BREW_TICKS);

		ways.forEach((name, way) -> times.forEach((time, ticks) -> {
			helper.setBlock(PLACE, Blocks.AIR);
			helper.setBlock(PLACE.below(), Blocks.STONE);
			helper.setBlock(PLACE, Coffee.FRENCH_PRESS);
			use(helper, player, PLACE, beans(LIGHT, DARK));

			if (ticks > 0) {
				use(helper, player, PLACE, CoffeeTest.water());
				brew(helper, ticks);
			}

			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			CoffeeTest.clearItems(helper);
			way.run();
			helper.assertTrue(!helper.getBlockState(PLACE).is(Coffee.FRENCH_PRESS), "It is still there after " + name);
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Coffee.FRENCH_PRESS.asItem(), 1, LIGHT, 1, DARK, 1)), "After " + name + " " + time + " there are " + CoffeeTest.items(helper));
			CoffeeTest.clearItems(helper);
		}));

		// Once the coffee is out, so are the beans.
		helper.setBlock(PLACE, Coffee.FRENCH_PRESS);
		use(helper, player, PLACE, beans(LIGHT, DARK));
		use(helper, player, PLACE, CoffeeTest.water());
		brew(helper, FrenchPressBlockEntity.BREW_TICKS);
		use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE));
		player.gameMode.destroyBlock(pos);
		helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Coffee.FRENCH_PRESS.asItem(), 1)), "An empty one left " + CoffeeTest.items(helper));
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** It goes on where it stopped when its place is loaded again. */
	@GameTest
	public void goesOnAfterLoading(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = start(helper);
		use(helper, player, PLACE, beans(MID, DARK));
		use(helper, player, PLACE, CoffeeTest.water());
		CoffeeTest.leave(player);

		for (int ticks : new int[] {60, 130, FrenchPressBlockEntity.BREW_TICKS}) {
			while (press(helper).saveCustomOnly(level.registryAccess()).getIntOr("brewed", 0) < ticks) {
				brew(helper, 1);
			}

			BlockState state = helper.getBlockState(PLACE);
			float pressed = press(helper).pressed(0.0F);
			CompoundTag saved = press(helper).saveWithFullMetadata(level.registryAccess());
			helper.setBlock(PLACE, Blocks.AIR);
			CoffeeTest.clearItems(helper);
			helper.setBlock(PLACE, state);
			press(helper).loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
			assertHolds(helper, "After loading at " + ticks, state.getValue(FrenchPressBlock.LIQUID), ticks < FrenchPressBlockEntity.BREW_TICKS, Roast.MID, Roast.DARK);
			helper.assertTrue(press(helper).pressed(0.0F) == pressed, "After loading the plunger went from " + pressed + " to " + press(helper).pressed(0.0F));
		}

		assertHolds(helper, "In the end", Liquid.MID, false, Roast.MID, Roast.DARK);
		helper.succeed();
	}

	/** Such states only come from commands. It must not stay stuck in them. */
	@GameTest
	public void commandsDoNotBreakIt(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);

		for (Liquid liquid : Liquid.values()) {
			helper.setBlock(PLACE, Blocks.AIR);
			helper.setBlock(PLACE, Coffee.FRENCH_PRESS.defaultBlockState().setValue(FrenchPressBlock.LIQUID, liquid).setValue(FrenchPressBlock.BREWING, true));
			int ticks = 0;

			while (helper.getBlockState(PLACE).getValue(FrenchPressBlock.BREWING)) {
				brew(helper, 1);
				helper.assertTrue(++ticks <= FrenchPressBlockEntity.BREW_TICKS, "With " + liquid + " it brews forever");
			}

			assertHolds(helper, "Out of nothing", Liquid.WATER, false);
			use(helper, player, PLACE, beans(DARK, DARK));
			assertHolds(helper, "With beans", Liquid.WATER, true, Roast.DARK, Roast.DARK);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** The block stays the same one then, so its beans stay as well. The next water has to brew like the first. */
	@GameTest
	public void commandsOverAFullOneDoNotBreakIt(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		BlockPos pos = helper.absolutePos(PLACE);
		String place = " %d %d %d".formatted(pos.getX(), pos.getY(), pos.getZ());

		for (String command : List.of("setblock" + place, "fill" + place + place)) {
			for (int ticks : new int[] {60, 150, FrenchPressBlockEntity.BREW_TICKS}) {
				for (Liquid liquid : List.of(Liquid.NONE, Liquid.WATER)) {
					String when = "After " + command + " at " + ticks + " with " + liquid;
					helper.setBlock(PLACE, Blocks.AIR);
					helper.setBlock(PLACE, Coffee.FRENCH_PRESS);
					use(helper, player, PLACE, CoffeeTest.water(), new ItemStack(MID), new ItemStack(DARK));
					brew(helper, ticks);
					CoffeeTest.command(helper, command + " quality_of_life:french_press[liquid=" + liquid.getSerializedName() + "]");
					assertHolds(helper, when, liquid, false, Roast.MID, Roast.DARK);
					helper.assertTrue(press(helper).pressed(0.0F) == 0.0F, when + " the plunger is at " + press(helper).pressed(0.0F));
					assertSays(helper, player, "Add a water bottle");
					helper.assertTrue(use(helper, player, PLACE, CoffeeTest.water()).is(Items.GLASS_BOTTLE), when + " it kept the bottle");
					assertHolds(helper, when + " and new water", Liquid.WATER, true, Roast.MID, Roast.DARK);
					brew(helper, FrenchPressBlockEntity.BREW_TICKS);
					assertHolds(helper, when + " and brewing again", Liquid.MID, false, Roast.MID, Roast.DARK);
					helper.assertTrue(use(helper, player, PLACE, new ItemStack(Items.GLASS_BOTTLE)).is(Coffee.DRINKS.get(Roast.MID)), when + " they got " + player.getMainHandItem());
				}
			}
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void copiesAreEmptyAndPistonsLeaveItAlone(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		use(helper, player, PLACE, beans(LIGHT, DARK));
		CoffeeTest.leave(player);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		press(helper).saveCustomOnly(output);
		helper.assertTrue(!output.isEmpty(), "It saves nothing");
		press(helper).removeComponentsFromTag(output);
		helper.assertTrue(output.isEmpty() && press(helper).collectComponents().isEmpty(), "A copy would have " + output.buildResult());
		helper.setBlock(PLACE.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
		helper.setBlock(PLACE.west(2), Blocks.REDSTONE_BLOCK);
		helper.startSequence().thenExecuteAfter(10, () -> assertHolds(helper, "Beside a piston", Liquid.NONE, false, Roast.LIGHT, Roast.DARK)).thenSucceed();
	}

	/** In any column of the table. */
	@GameTest
	public void craftsThePress(GameTestHelper helper) {
		for (int column = 0; column < 3; column++) {
			ItemStack[] grid = new ItemStack[9];

			for (int i = 0; i < 9; i++) {
				grid[i] = i % 3 != column ? ItemStack.EMPTY : new ItemStack(i / 3 == 1 ? Coffee.PAN : Items.GLASS_BOTTLE);
			}

			ItemStack made = CoffeeTest.craft(helper, 3, 3, grid);
			helper.assertTrue(made.is(Coffee.FRENCH_PRESS.asItem()) && made.getCount() == 1, "In column " + column + " it made " + made);
			grid[column] = CoffeeTest.water();
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "It works with water");
			grid[column] = ItemStack.EMPTY;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "One bottle is enough");
		}

		ItemStack beans = new ItemStack(DARK);
		helper.assertTrue(CoffeeTest.craft(helper, 3, 1, CoffeeTest.water(), beans, beans.copy()).isEmpty(), "Nobody needs a press for coffee");
		helper.succeed();
	}

	@GameTest
	public void recipeUnlocks(GameTestHelper helper) {
		for (Item item : List.of(Coffee.PAN.asItem(), LIGHT, MID, DARK, BERRIES, Items.GLASS_BOTTLE)) {
			ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();
			boolean known = player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("french_press")));
			CoffeeTest.leave(player);
			helper.assertTrue(known == !Set.of(BERRIES, Items.GLASS_BOTTLE).contains(item), "With " + item + " they " + (known ? "" : "don't ") + "know it");
		}

		helper.succeed();
	}
}
