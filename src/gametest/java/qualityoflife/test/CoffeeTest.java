package qualityoflife.test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.Roast;

public class CoffeeTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final int DAY = 24000;
	private static final int DAYTIME = 12000;
	/** After this long a click is not a button that is still held. */
	private static final int PAUSE = 8;

	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	private static final Item LIGHT = Coffee.BEANS.get(Roast.LIGHT);
	private static final Item MID = Coffee.BEANS.get(Roast.MID);
	private static final Item DARK = Coffee.BEANS.get(Roast.DARK);

	/** Someone who remembers what was written above their hotbar. */
	static class Reader extends ServerPlayer {
		String message;

		Reader(ServerLevel level, GameProfile profile, ClientInformation information) {
			super(level.getServer(), level, profile, information);
		}

		@Override
		public void sendOverlayMessage(Component message) {
			this.message = message.getString();
			super.sendOverlayMessage(message);
		}
	}

	static Reader player(GameTestHelper helper, ItemStack stack) {
		Reader player = join(helper.getLevel());
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)), 0.0F, 40.0F);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player;
	}

	static Reader join(ServerLevel level) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "barista"), false);
		Reader player = new Reader(level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	static void leave(ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
	}

	static void ground(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	static void setBiome(GameTestHelper helper, ResourceKey<Biome> biome) {
		BlockPos from = helper.absolutePos(BlockPos.ZERO);
		BlockPos to = helper.absolutePos(new BlockPos(7, 7, 7));
		command(helper, "fillbiome %d %d %d %d %d %d %s".formatted(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(), biome.identifier()));
		helper.assertTrue(helper.getLevel().getBiome(helper.absolutePos(PLACE)).is(biome), "The test has the wrong biome");
	}

	static void command(GameTestHelper helper, String command) {
		helper.getLevel().getServer().getCommands().performPrefixedCommand(helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput(), command);
	}

	static InteractionResult click(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		BlockPos real = helper.absolutePos(pos);
		return player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atBottomCenterOf(real).add(0.0, 0.25, 0.0), Direction.UP, real, false));
	}

	private static PanBlockEntity pan(GameTestHelper helper) {
		return helper.getBlockEntity(PLACE, PanBlockEntity.class);
	}

	/** An empty one on stone. */
	private static PanBlockEntity place(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		helper.setBlock(PLACE, Coffee.PAN);
		return pan(helper);
	}

	/** Puts these in, one after the other. */
	private static void fill(GameTestHelper helper, ServerPlayer player, Item... beans) {
		ItemStack held = player.getMainHandItem();

		for (Item bean : beans) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bean));
			click(helper, player, PLACE);
			helper.assertTrue(player.getMainHandItem().isEmpty(), "The " + bean + " did not go in");
		}

		player.setItemInHand(InteractionHand.MAIN_HAND, held);
	}

	private static List<Roast> beans(PanBlockEntity pan) {
		return IntStream.range(0, PanBlockEntity.PLACES).mapToObj(pan::get).filter(Objects::nonNull).toList();
	}

	private static void assertBeans(GameTestHelper helper, String when, Roast... beans) {
		List<Roast> found = beans(pan(helper));
		helper.assertTrue(found.equals(List.of(beans)), when + " there is " + found + " instead of " + Arrays.toString(beans));
	}

	/** What lies around, by its name. */
	static Map<Item, Integer> items(GameTestHelper helper) {
		Map<Item, Integer> items = new HashMap<>();
		helper.getEntities(EntityTypes.ITEM).forEach(item -> items.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum));
		return items;
	}

	static void clearItems(GameTestHelper helper) {
		helper.killAllEntitiesOfClass(ItemEntity.class);
	}

	private static void setClock(GameTestHelper helper, long ticks) {
		ServerLevel level = helper.getLevel();
		Holder<WorldClock> clock = level.dimensionType().defaultClock().orElseThrow();
		level.getServer().clockManager().setTotalTicks(clock, ticks);
		helper.assertTrue(level.getDefaultClockTime() == ticks, "The clock shows " + level.getDefaultClockTime());
	}

	/** Other tests must not notice that the clock changes, so everything happens within one tick. */
	private static void withClock(GameTestHelper helper, Runnable test) {
		long before = helper.getLevel().getDefaultClockTime();

		try {
			test.run();
		} finally {
			setClock(helper, before);
		}
	}

	private static void lookAt(GameTestHelper helper, long ticks) {
		setClock(helper, ticks);
		pan(helper).look(helper.getLevel());
	}

	/** As if the pan had last been looked at some ticks ago, and the clock had shown this. */
	private static void pretend(GameTestHelper helper, long ticksAgo, long clock) {
		ServerLevel level = helper.getLevel();
		CompoundTag tag = pan(helper).saveCustomOnly(level.registryAccess());
		tag.putLong("time", level.getGameTime() - ticksAgo);
		tag.putLong("clock", clock);
		pan(helper).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
	}

	/** For how many ticks the beans were in the sun. */
	private static List<Integer> sun(GameTestHelper helper) {
		return Arrays.stream(pan(helper).saveCustomOnly(helper.getLevel().registryAccess()).getIntArray("beans").orElseThrow()).filter(bean -> bean >= 0).boxed().toList();
	}

	private static void assertSun(GameTestHelper helper, String when, int sun) {
		helper.assertTrue(sun(helper).equals(List.of(sun)), when + " it had " + sun(helper) + " ticks of sun instead of " + sun);
	}

	// The bush

	private static ItemStack enchanted(GameTestHelper helper, Item item, ResourceKey<Enchantment> enchantment, int level) {
		ItemStack stack = new ItemStack(item);
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level);
		return stack;
	}

	/** How often how many berries drop in 400 tries. */
	private static Map<Integer, Integer> berries(GameTestHelper helper, ItemStack tool) {
		Map<Integer, Integer> counts = new TreeMap<>();

		for (int i = 0; i < 400; i++) {
			List<ItemStack> drops = Block.getDrops(Coffee.COFFEE_BUSH.defaultBlockState(), helper.getLevel(), helper.absolutePos(PLACE), null, null, tool);
			helper.assertTrue(drops.stream().allMatch(stack -> stack.is(BERRIES)), tool + " gave " + drops);
			counts.merge(drops.stream().mapToInt(ItemStack::getCount).sum(), 1, Integer::sum);
		}

		return counts;
	}

	@GameTest
	public void bushDropsBerriesOrItself(GameTestHelper helper) {
		Map<Integer, Integer> bare = berries(helper, ItemStack.EMPTY);
		Map<Integer, Integer> lucky = berries(helper, enchanted(helper, Items.IRON_HOE, Enchantments.FORTUNE, 3));
		System.out.println("COFFEE bushes drop " + bare + " berries, and with Fortune III " + lucky);
		helper.assertTrue(bare.keySet().equals(Set.of(2, 3)), "By hand: " + bare);
		helper.assertTrue(lucky.keySet().equals(Set.of(2, 3, 4, 5, 6)), "With Fortune III: " + lucky);

		for (ItemStack tool : List.of(new ItemStack(Items.SHEARS), enchanted(helper, Items.IRON_HOE, Enchantments.SILK_TOUCH, 1))) {
			List<ItemStack> drops = Block.getDrops(Coffee.COFFEE_BUSH.defaultBlockState(), helper.getLevel(), helper.absolutePos(PLACE), null, null, tool);
			helper.assertTrue(drops.size() == 1 && drops.getFirst().is(Coffee.COFFEE_BUSH.asItem()) && drops.getFirst().getCount() == 1, tool + " gave " + drops);
		}

		helper.succeed();
	}

	@GameTest
	public void bushGrowsWhereOtherBushesDo(GameTestHelper helper) {
		Reader player = player(helper, new ItemStack(Coffee.COFFEE_BUSH, 64));

		for (Block block : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.MUD, Blocks.STONE, Blocks.SAND, Blocks.OAK_PLANKS)) {
			ground(helper, block);
			helper.setBlock(PLACE, Blocks.AIR);
			click(helper, player, PLACE.below());
			boolean grows = block != Blocks.STONE && block != Blocks.SAND && block != Blocks.OAK_PLANKS;
			helper.assertTrue(helper.getBlockState(PLACE).is(Coffee.COFFEE_BUSH) == grows, "On " + block);
		}

		leave(player);
		helper.succeed();
	}

	@GameTest
	public void bushIsSoft(GameTestHelper helper) {
		ground(helper, Blocks.GRASS_BLOCK);
		helper.setBlock(PLACE, Coffee.COFFEE_BUSH);
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		BlockState bush = level.getBlockState(pos);
		helper.assertTrue(bush.getCollisionShape(level, pos).isEmpty() && bush.isPathfindable(PathComputationType.LAND), "Nobody can walk through it");
		helper.assertTrue(bush.getDestroySpeed(level, pos) == 0.0F, "It does not break at once");
		helper.assertTrue(FlammableBlockRegistry.getDefaultInstance().get(Coffee.COFFEE_BUSH).getBurnOdds() > 0, "It does not burn");

		Reader player = player(helper, new ItemStack(Items.STONE, 2));
		player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(pos).add(0.0, 0.9, 0.0), Direction.UP, pos, false));
		helper.assertTrue(level.getBlockState(pos) == bush, "A block replaced it");
		player.gameMode.destroyBlock(pos);
		leave(player);
		helper.assertTrue(level.getBlockState(pos).isAir(), "It is still there");
		helper.assertTrue(items(helper).getOrDefault(BERRIES, 0) >= 2, "It left " + items(helper));
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void waterAndExplosionsBreakIt(GameTestHelper helper) {
		ground(helper, Blocks.GRASS_BLOCK);
		BlockPos second = new BlockPos(6, 1, 6);
		BlockPos third = new BlockPos(0, 1, 7);
		helper.setBlock(PLACE, Coffee.COFFEE_BUSH);
		helper.setBlock(second, Coffee.COFFEE_BUSH);
		helper.setBlock(third, Coffee.COFFEE_BUSH);
		helper.startSequence().thenExecute(() -> {
			Vec3 middle = helper.absoluteVec(new Vec3(6.5, 2.5, 6.5));
			helper.getLevel().explode(null, middle.x, middle.y, middle.z, 1.5F, Level.ExplosionInteraction.TNT);
			helper.assertBlockPresent(Blocks.AIR, second);
			helper.assertTrue(items(helper).getOrDefault(BERRIES, 0) >= 2, "The explosion left " + items(helper));
			clearItems(helper);
			helper.setBlock(third.below(), Blocks.AIR);
			helper.assertBlockPresent(Blocks.AIR, third);
			clearItems(helper);
			helper.setBlock(PLACE.west(), Blocks.WATER);
		}).thenExecuteAfter(30, () -> {
			helper.assertTrue(helper.getBlockState(PLACE).is(Blocks.WATER), "The water stopped");
			helper.assertTrue(items(helper).getOrDefault(BERRIES, 0) >= 2, "The water left " + items(helper));
		}).thenSucceed();
	}

	@GameTest
	public void everythingOfItRots(GameTestHelper helper) {
		for (Item item : List.of(BERRIES, LIGHT, MID, DARK, Coffee.COFFEE_BUSH.asItem())) {
			helper.setBlock(PLACE, Blocks.COMPOSTER);
			ItemStack stack = new ItemStack(item, 64);

			for (int i = 0; i < 64; i++) {
				ComposterBlock.insertItem(null, helper.getBlockState(PLACE), helper.getLevel(), stack, helper.absolutePos(PLACE));
			}

			helper.assertTrue(helper.getBlockState(PLACE).getValue(ComposterBlock.LEVEL) >= ComposterBlock.MAX_LEVEL - 1, item + " does not rot");
			helper.assertTrue(!new ItemStack(item).has(DataComponents.FOOD) && !new ItemStack(item).has(DataComponents.CONSUMABLE), item + " can be eaten");
		}

		helper.succeed();
	}

	// The pan

	@GameTest
	public void panHoldsNine(GameTestHelper helper) {
		PanBlockEntity pan = place(helper);
		Reader player = player(helper, new ItemStack(BERRIES, 12));

		// Holding the button goes on.
		for (int i = 1; i <= 12; i++) {
			click(helper, player, PLACE);
			helper.assertTrue(beans(pan).size() == Math.min(i, 9), "After " + i + " clicks there are " + beans(pan));
			helper.assertTrue(player.getMainHandItem().getCount() == 12 - Math.min(i, 9), "After " + i + " clicks there are " + player.getMainHandItem() + " left");
		}

		leave(player);
		helper.assertTrue(player.message == null, "It said " + player.message);
		helper.succeed();
	}

	@GameTest
	public void onlyWhatCanDryGoesIn(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);

		for (Item item : List.of(DARK, Items.COCOA_BEANS, Items.SWEET_BERRIES, Items.STICK)) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
			click(helper, player, PLACE);
			helper.assertTrue(player.getMainHandItem().is(item), item + " went in");
		}

		assertBeans(helper, "With the wrong things");
		player.setGameMode(GameType.CREATIVE);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MID));
		click(helper, player, PLACE);
		leave(player);
		assertBeans(helper, "In creative mode", Roast.MID);
		helper.assertTrue(player.getMainHandItem().is(MID), "Creative mode lost the bean");
		helper.succeed();
	}

	/** It is light after the third day in the sun, mid after the sixth, and dark after the ninth. */
	@GameTest(skyAccess = true)
	public void driesDayAfterDay(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 0);
			fill(helper, player, BERRIES);

			for (int day = 1; day <= 12; day++) {
				Roast before = day > 9 ? Roast.DARK : Roast.after((day - 1) * DAYTIME);
				lookAt(helper, (day - 1) * DAY + DAYTIME - 1);
				assertBeans(helper, "Before the evening of day " + day, before);
				lookAt(helper, (day - 1) * DAY + DAYTIME);
				Roast roast = day < 3 ? Roast.BERRY : day < 6 ? Roast.LIGHT : day < 9 ? Roast.MID : Roast.DARK;
				assertBeans(helper, "On the evening of day " + day, roast);
				lookAt(helper, day * DAY);
				assertSun(helper, "After the night of day " + day, Math.min(day, 9) * DAYTIME);
			}
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	/** And in one leap as well, as with a command or while nobody is there. */
	@GameTest(skyAccess = true)
	public void everyBeanDriesOnItsOwn(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 6000);
			fill(helper, player, BERRIES);
			setClock(helper, 6000 + 3 * DAY);
			fill(helper, player, BERRIES, LIGHT, MID);
			assertBeans(helper, "After three days", Roast.LIGHT, Roast.BERRY, Roast.LIGHT, Roast.MID);
			setClock(helper, 6000 + 6 * DAY);
			fill(helper, player, BERRIES);
			assertBeans(helper, "After six days", Roast.MID, Roast.LIGHT, Roast.MID, Roast.DARK, Roast.BERRY);
			lookAt(helper, 6000 + 9 * DAY);
			assertBeans(helper, "After nine days", Roast.DARK, Roast.MID, Roast.DARK, Roast.DARK, Roast.LIGHT);
			lookAt(helper, 6000 + 1000 * DAY);
			assertBeans(helper, "After very many days", Roast.DARK, Roast.DARK, Roast.DARK, Roast.DARK, Roast.DARK);
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest(skyAccess = true)
	public void nightAndClocksThatGoBackAddNothing(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 10 * DAY + DAYTIME + 500);
			fill(helper, player, BERRIES);
			lookAt(helper, 11 * DAY - 1);
			assertSun(helper, "In the night", 0);
			lookAt(helper, 11 * DAY + 700);
			assertSun(helper, "In the morning", 700);
			lookAt(helper, 2 * DAY);
			assertSun(helper, "With the clock set back", 700);
			lookAt(helper, 2 * DAY + 300);
			assertSun(helper, "After that", 1000);
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest(skyAccess = true)
	public void stoppedClocksCountRealTicks(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 6000);
			fill(helper, player, BERRIES);
			pretend(helper, 30, 6000);
			lookAt(helper, 6000);
			assertSun(helper, "After 30 ticks", 30);
			pretend(helper, 5000, 6000);
			lookAt(helper, 6000);
			assertSun(helper, "After 5000 more", 5030);
			pretend(helper, 5000, 15000);
			lookAt(helper, 15000);
			assertSun(helper, "In a night that does not end", 5030);
			setClock(helper, 6000);
			pan(helper).look(helper.getLevel());
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	/** Without any help of the test. */
	@GameTest(skyAccess = true, maxTicks = 200, environment = QualityOfLifeTests.ALONE)
	public void looksByItself(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		long before = helper.getLevel().getDefaultClockTime();
		int[] start = new int[1];
		helper.startSequence().thenExecuteAfter(5, () -> {
			setClock(helper, 1000);
			fill(helper, player, BERRIES);
			start[0] = (int) helper.getLevel().getGameTime();
		}).thenExecuteAfter(110, () -> {
			int passed = (int) helper.getLevel().getGameTime() - start[0];
			int sun = sun(helper).getFirst();
			System.out.println("COFFEE after " + passed + " ticks in the sun the pan knows about " + sun);
			setClock(helper, before);
			leave(player);
			helper.assertTrue(sun > passed - 25 && sun <= passed, "After " + passed + " ticks it had " + sun + " of sun");
		}).thenSucceed();
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void needsOpenSky(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> {
			BlockPos.betweenClosed(0, 4, 0, 7, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.GLASS));
		}).thenExecuteAfter(20, () -> withClock(helper, () -> {
			setClock(helper, 0);
			fill(helper, player, BERRIES);
			lookAt(helper, 1000);
			assertSun(helper, "Under glass", 1000);
		})).thenExecute(() -> {
			BlockPos.betweenClosed(0, 4, 0, 7, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OAK_PLANKS));
		}).thenExecuteAfter(20, () -> withClock(helper, () -> {
			lookAt(helper, 0);
			int before = sun(helper).getFirst();
			lookAt(helper, 9 * DAY);
			assertSun(helper, "Under a roof", before);
			assertSays(helper, player, "It needs open sky above it");
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	private static void assertSays(GameTestHelper helper, Reader player, String message) {
		player.message = null;
		click(helper, player, PLACE);
		helper.assertTrue(message.equals(player.message), "It said " + player.message + " instead of " + message);
	}

	/** In a desert it never rains. */
	@GameTest(skyAccess = true, environment = QualityOfLifeTests.ALONE)
	public void rainAndSnowStopIt(GameTestHelper helper) {
		place(helper);
		ServerLevel level = helper.getLevel();
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			float rain = level.getRainLevel(1.0F);

			try {
				setClock(helper, 0);
				fill(helper, player, BERRIES);

				for (ResourceKey<Biome> biome : List.of(Biomes.PLAINS, Biomes.SNOWY_PLAINS)) {
					setBiome(helper, biome);
					lookAt(helper, 0);
					int before = sun(helper).getFirst();
					level.setRainLevel(1.0F);
					lookAt(helper, 1000);
					assertSun(helper, "When it starts to fall in " + biome.identifier(), before);
					lookAt(helper, 2000);
					assertSun(helper, "While it falls in " + biome.identifier(), before);
					level.setRainLevel(0.0F);
					lookAt(helper, 2020);
					assertSun(helper, "When it has just stopped in " + biome.identifier(), before);
					lookAt(helper, 2100);
					assertSun(helper, "After it stopped in " + biome.identifier(), before + 80);
				}

				int before = sun(helper).getFirst();
				setBiome(helper, Biomes.DESERT);
				level.setRainLevel(1.0F);
				lookAt(helper, 2200);
				assertSun(helper, "In the desert", before + 100);
				// Nobody was there to see whether it rained all the time.
				setBiome(helper, Biomes.PLAINS);
				pretend(helper, 50000, 2200);
				lookAt(helper, 3200);
				assertSun(helper, "When someone comes back in the rain", before + 1100);
			} finally {
				level.setRainLevel(rain);
				setBiome(helper, Biomes.PLAINS);
			}
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	/** Saving and loading keep everything, and it dries while it is not loaded. */
	@GameTest(skyAccess = true)
	public void driesWhileNobodyIsThere(GameTestHelper helper) {
		place(helper);
		ServerLevel level = helper.getLevel();
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 3000);
			fill(helper, player, BERRIES, LIGHT);
			lookAt(helper, 4000);
			CompoundTag saved = pan(helper).saveWithFullMetadata(level.registryAccess());
			saved.putLong("time", level.getGameTime() - 5 * DAY);
			helper.setBlock(PLACE, Blocks.AIR);
			clearItems(helper);
			helper.setBlock(PLACE, Coffee.PAN);
			pan(helper).loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
			assertBeans(helper, "After loading", Roast.BERRY, Roast.LIGHT);
			helper.assertTrue(sun(helper).equals(List.of(1000, 3 * DAYTIME + 1000)), "After loading they had " + sun(helper));
			lookAt(helper, 4000 + 5 * DAY);
			helper.assertTrue(sun(helper).equals(List.of(5 * DAYTIME + 1000, 8 * DAYTIME + 1000)), "After five days they had " + sun(helper));
			assertBeans(helper, "After five days", Roast.LIGHT, Roast.MID);
		})).thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest(skyAccess = true, maxTicks = 100)
	public void saysHowLongItTakes(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		List<String> messages = List.of("Needs 3 more days of sun for a light roast", "Needs 3 more days of sun for a light roast", "Needs 2 more days of sun for a light roast",
				"Needs 1 more day of sun for a light roast", "Needs less than a day of sun for a light roast");
		List<Integer> times = List.of(0, 1, DAY, 2 * DAY, 2 * DAY + 1);
		var sequence = helper.startSequence().thenExecuteAfter(5, () -> withClock(helper, () -> {
			setClock(helper, 0);
			fill(helper, player, BERRIES);
		}));

		for (int i = 0; i < times.size(); i++) {
			int time = times.get(i);
			String message = messages.get(i);
			sequence = sequence.thenExecuteAfter(PAUSE, () -> withClock(helper, () -> {
				// Meanwhile it was noon for a moment.
				pretend(helper, 0, 0);
				CompoundTag tag = pan(helper).saveCustomOnly(helper.getLevel().registryAccess());
				tag.putIntArray("beans", new int[] {0});
				pan(helper).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
				setClock(helper, time);
				assertSays(helper, player, message);
				assertBeans(helper, "After asking", Roast.BERRY);
			}));
		}

		sequence.thenExecute(() -> leave(player)).thenSucceed();
	}

	/** They are known by what they are like, so worlds of other mods work as well. */
	@GameTest
	public void onlySomeWorldsHaveASun(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Reader player = player(helper, ItemStack.EMPTY);
		helper.assertTrue(PanBlockEntity.hasSun(level), "There is no sun here");

		for (ResourceKey<Level> key : List.of(Level.NETHER, Level.END)) {
			ServerLevel other = level.getServer().getLevel(key);
			BlockPos pos = new BlockPos(0, 100, 0);
			helper.assertTrue(!PanBlockEntity.hasSun(other), "There is a sun in " + key.identifier());
			other.setBlockAndUpdate(pos, Coffee.PAN.defaultBlockState());
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BERRIES));
			other.getBlockState(pos).useItemOn(player.getMainHandItem(), other, player, InteractionHand.MAIN_HAND, hit);
			player.message = null;
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			// As if that had been a while ago.
			CompoundTag tag = other.getBlockEntity(pos).saveCustomOnly(other.registryAccess());
			other.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			other.setBlockAndUpdate(pos, Coffee.PAN.defaultBlockState());
			other.getBlockEntity(pos).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, other.registryAccess(), tag));
			other.getBlockState(pos).useWithoutItem(other, player, hit);
			other.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			helper.assertTrue("There is no sun here".equals(player.message), "In " + key.identifier() + " it said " + player.message);
		}

		leave(player);
		helper.succeed();
	}

	static int carries(ServerPlayer player, Item item) {
		return player.getInventory().countItem(item);
	}

	@GameTest(maxTicks = 200)
	public void theStrongestComeOutFirst(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecute(() -> fill(helper, player, LIGHT, BERRIES, MID, LIGHT, MID))
				.thenExecuteAfter(PAUSE, () -> {
					click(helper, player, PLACE);
					helper.assertTrue(carries(player, MID) == 2 && carries(player, LIGHT) == 0, "First came " + player.getInventory().getItem(0));
					assertBeans(helper, "After the mid ones", Roast.LIGHT, Roast.BERRY, Roast.LIGHT);
					// Still held.
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					click(helper, player, PLACE);
					assertBeans(helper, "With the button held", Roast.LIGHT, Roast.BERRY, Roast.LIGHT);
				}).thenExecuteAfter(PAUSE, () -> {
					// Something else in the hand doesn't matter.
					player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
					click(helper, player, PLACE);
					helper.assertTrue(carries(player, LIGHT) == 2 && player.getMainHandItem().is(Items.STICK), "Then came nothing");
					assertBeans(helper, "After the light ones", Roast.BERRY);
				}).thenExecuteAfter(PAUSE, () -> {
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					click(helper, player, PLACE);
					helper.assertTrue(carries(player, BERRIES) == 0 && player.message != null, "The berry came out");
					assertBeans(helper, "In the end", Roast.BERRY);
					helper.assertTrue(items(helper).isEmpty(), "On the ground are " + items(helper));
				}).thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void sneakingTakesOutEverything(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecute(() -> {
			fill(helper, player, LIGHT, BERRIES, MID, BERRIES);
			player.setShiftKeyDown(true);
		}).thenExecuteAfter(PAUSE, () -> {
			click(helper, player, PLACE);
			helper.assertTrue(carries(player, LIGHT) == 1 && carries(player, BERRIES) == 2 && carries(player, MID) == 1, "Something is missing");
			assertBeans(helper, "After sneaking");
		}).thenExecuteAfter(PAUSE, () -> {
			// The game treats it in another way if there is something in the other hand.
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
			player.setShiftKeyDown(false);
			fill(helper, player, BERRIES, BERRIES);
			player.setShiftKeyDown(true);
		}).thenExecuteAfter(PAUSE, () -> {
			click(helper, player, PLACE);
			helper.assertTrue(carries(player, BERRIES) == 2, "With a torch in the other hand nothing came out");
			assertBeans(helper, "After sneaking with a torch");
		}).thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest
	public void whatDoesNotFitFallsDown(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecute(() -> {
			fill(helper, player, LIGHT, LIGHT, LIGHT);

			for (int i = 0; i < player.getInventory().getNonEquipmentItems().size(); i++) {
				player.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
			}
		}).thenExecuteAfter(PAUSE, () -> {
			click(helper, player, PLACE);
			helper.assertTrue(items(helper).equals(Map.of(LIGHT, 3)), "On the ground are " + items(helper));
			assertBeans(helper, "With full pockets");
		}).thenExecute(() -> leave(player)).thenSucceed();
	}

	/** Blocks go on top of it, and eggs hatch. */
	@GameTest
	public void itemsKeepTheirOwnUse(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		helper.startSequence().thenExecute(() -> fill(helper, player, LIGHT)).thenExecuteAfter(PAUSE, () -> {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 2));
			click(helper, player, PLACE);
			helper.assertBlockPresent(Blocks.STONE, PLACE.above());
			helper.assertTrue(player.getMainHandItem().getCount() == 1, "It took " + player.getMainHandItem());
			helper.setBlock(PLACE.above(), Blocks.AIR);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHICKEN_SPAWN_EGG, 2));
			click(helper, player, PLACE);
			helper.assertEntitiesPresent(EntityTypes.CHICKEN, 1);
			helper.assertTrue(player.getMainHandItem().getCount() == 1, "It took " + player.getMainHandItem());
			helper.killAllEntitiesOfClass(Chicken.class);
			assertBeans(helper, "After that", Roast.LIGHT);
		}).thenExecute(() -> leave(player)).thenSucceed();
	}

	/** However it goes, nothing of it is lost and nothing is there twice. */
	@GameTest
	public void nothingIsLostOrDoubled(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		Reader player = player(helper, ItemStack.EMPTY);
		Map<Item, Integer> all = Map.of(Coffee.PAN.asItem(), 1, BERRIES, 4, LIGHT, 3, MID, 2);
		Map<String, Runnable> ways = Map.of(
				"a player", () -> player.gameMode.destroyBlock(pos),
				"setblock destroy", () -> command(helper, "setblock %d %d %d stone destroy".formatted(pos.getX(), pos.getY(), pos.getZ())),
				"an explosion", () -> level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 1.0F, Level.ExplosionInteraction.TNT));

		ways.forEach((name, way) -> {
			helper.setBlock(PLACE, Blocks.AIR);
			place(helper);
			fill(helper, player, LIGHT, BERRIES, LIGHT, MID, BERRIES, BERRIES, BERRIES, MID, LIGHT);
			helper.assertTrue(beans(pan(helper)).size() == 9, "It is not full");
			clearItems(helper);
			way.run();
			helper.assertTrue(!helper.getBlockState(PLACE).is(Coffee.PAN), "It is still there after " + name);
			helper.assertTrue(items(helper).equals(all), "After " + name + " there are " + items(helper));
			clearItems(helper);
		});

		place(helper);
		fill(helper, player, LIGHT, BERRIES);
		clearItems(helper);
		command(helper, "setblock %d %d %d stone".formatted(pos.getX(), pos.getY(), pos.getZ()));
		System.out.println("COFFEE setblock without destroy left " + items(helper));
		helper.assertTrue(!items(helper).containsKey(Coffee.PAN.asItem()) && items(helper).values().stream().mapToInt(Integer::intValue).sum() <= 2, "Setblock doubled something");
		clearItems(helper);

		// Creative mode drops what was in it, like a chest.
		place(helper);
		fill(helper, player, LIGHT, BERRIES);
		clearItems(helper);
		player.setGameMode(GameType.CREATIVE);
		player.gameMode.destroyBlock(pos);
		helper.assertTrue(items(helper).equals(Map.of(LIGHT, 1, BERRIES, 1)), "Creative mode left " + items(helper));
		leave(player);
		helper.succeed();
	}

	@GameTest
	public void copiesAreEmpty(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		fill(helper, player, LIGHT, BERRIES);
		leave(player);
		BlockEntity pan = pan(helper);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		pan.saveCustomOnly(output);
		helper.assertTrue(!output.isEmpty(), "It saves nothing");
		pan.removeComponentsFromTag(output);
		helper.assertTrue(output.isEmpty() && pan.collectComponents().isEmpty(), "A copy would have " + output.buildResult());
		helper.succeed();
	}

	/** The game cannot move blocks that keep something. */
	@GameTest
	public void pistonsLeaveItAlone(GameTestHelper helper) {
		place(helper);
		Reader player = player(helper, ItemStack.EMPTY);
		fill(helper, player, LIGHT, BERRIES);
		leave(player);
		helper.setBlock(PLACE.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
		helper.setBlock(PLACE.west(2), Blocks.REDSTONE_BLOCK);
		helper.startSequence().thenExecuteAfter(10, () -> {
			helper.assertBlockPresent(Coffee.PAN, PLACE);
			assertBeans(helper, "Beside a piston", Roast.LIGHT, Roast.BERRY);
		}).thenSucceed();
	}

	@GameTest
	public void standsAnywhere(GameTestHelper helper) {
		ground(helper, Blocks.SAND);
		System.out.println("COFFEE the tests are in " + helper.getLevel().getBiome(helper.absolutePos(PLACE)).getRegisteredName());
		setBiome(helper, Biomes.PLAINS);
		Reader player = player(helper, new ItemStack(Coffee.PAN));
		click(helper, player, PLACE.below());
		helper.assertBlockPresent(Coffee.PAN, PLACE);
		helper.assertTrue(player.getMainHandItem().isEmpty(), "It took none");
		leave(player);
		helper.setBlock(PLACE.below(), Blocks.AIR);
		helper.assertBlockPresent(Coffee.PAN, PLACE);
		ServerLevel level = helper.getLevel();
		double height = helper.getBlockState(PLACE).getCollisionShape(level, helper.absolutePos(PLACE)).max(Direction.Axis.Y);
		helper.assertTrue(height == 0.25, "It is " + height + " blocks high");
		helper.assertTrue(new ItemStack(Coffee.PAN).getMaxStackSize() == 64, "It does not stack");
		helper.succeed();
	}

	// Recipes

	static ItemStack craft(GameTestHelper helper, int width, int height, ItemStack... grid) {
		CraftingInput input = CraftingInput.of(width, height, List.of(grid));
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	static ItemStack water() {
		return PotionContents.createItemStack(Items.POTION, Potions.WATER);
	}

	@GameTest
	public void craftsThePan(GameTestHelper helper) {
		ItemStack[] grid = new ItemStack[9];
		Arrays.setAll(grid, i -> new ItemStack(i == 4 ? Items.STRING : Items.STICK));
		ItemStack made = craft(helper, 3, 3, grid);
		helper.assertTrue(made.is(Coffee.PAN.asItem()) && made.getCount() == 1, "It made " + made);
		grid[0] = ItemStack.EMPTY;
		helper.assertTrue(craft(helper, 3, 3, grid).isEmpty(), "Seven sticks are enough");
		helper.succeed();
	}

	/** The weaker beans decide. */
	@GameTest
	public void craftsCoffee(GameTestHelper helper) {
		for (Roast one : Roast.values()) {
			for (Roast other : Roast.values()) {
				Roast weaker = one.compareTo(other) < 0 ? one : other;
				ItemStack first = new ItemStack(Coffee.BEANS.get(one));
				ItemStack second = new ItemStack(Coffee.BEANS.get(other));

				for (ItemStack made : List.of(craft(helper, 3, 1, water(), first, second), craft(helper, 2, 2, first, ItemStack.EMPTY, second, water()))) {
					helper.assertTrue(weaker == Roast.BERRY ? made.isEmpty() : made.is(Coffee.DRINKS.get(weaker)) && made.getCount() == 1, one + " and " + other + " made " + made);
				}
			}
		}

		ItemStack light = new ItemStack(LIGHT);

		for (ItemStack wrong : List.of(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION),
				PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER), new ItemStack(Items.POTION), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.WATER_BUCKET))) {
			helper.assertTrue(craft(helper, 3, 1, wrong, light, light).isEmpty(), "It works with " + wrong);
		}

		helper.assertTrue(craft(helper, 2, 1, water(), light).isEmpty(), "One bean is enough");
		helper.assertTrue(craft(helper, 2, 2, water(), light, light, light).isEmpty(), "It takes three beans");
		// The bottle is used up, not given back.
		CraftingInput input = CraftingInput.of(3, 1, List.of(water(), light, light));
		var left = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).orElseThrow().value().getRemainingItems(input);
		helper.assertTrue(left.stream().allMatch(ItemStack::isEmpty), "In the grid stays " + left);
		helper.succeed();
	}

	/** A click on the recipe in the recipe book takes the water and not another potion, and never wastes stronger beans. */
	@GameTest
	public void recipeBookFindsTheWater(GameTestHelper helper) {
		Reader player = player(helper, ItemStack.EMPTY);
		Inventory inventory = player.getInventory();
		inventory.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
		inventory.setItem(1, PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION));
		inventory.setItem(2, water());
		inventory.setItem(3, new ItemStack(DARK, 5));
		inventory.setItem(4, new ItemStack(MID, 2));
		var recipe = helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("mid_roast_coffee"))).orElseThrow();
		CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(PLACE)));
		menu.handlePlacement(false, false, recipe, helper.getLevel(), inventory);
		ItemStack made = menu.getResultSlot().getItem();
		leave(player);
		helper.assertTrue(made.is(Coffee.DRINKS.get(Roast.MID)), "The table offers " + made + " from " + menu.getInputGridSlots().stream().map(Slot::getItem).toList());
		helper.assertTrue(inventory.getItem(0).is(Items.POTION) && inventory.getItem(1).is(Items.POTION), "It took another potion");
		helper.assertTrue(inventory.getItem(3).getCount() == 5 && inventory.getItem(4).isEmpty(), "It left " + inventory.getItem(3) + " and " + inventory.getItem(4));
		helper.succeed();
	}

	@GameTest
	public void recipesUnlock(GameTestHelper helper) {
		Map<Item, Set<String>> recipes = Map.of(BERRIES, Set.of("pan"), Items.STRING, Set.of("pan"), Items.STICK, Set.of(), LIGHT, Set.of("light_roast_coffee", "mid_roast_coffee", "dark_roast_coffee"));

		recipes.forEach((item, unlocked) -> {
			Reader player = player(helper, ItemStack.EMPTY);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();

			for (String name : List.of("pan", "light_roast_coffee", "mid_roast_coffee", "dark_roast_coffee")) {
				boolean known = player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(name)));
				helper.assertTrue(known == unlocked.contains(name), "With " + item + " they " + (known ? "" : "don't ") + "know " + name);
			}

			leave(player);
		});
		helper.succeed();
	}

	// Coffee

	private static List<String> tooltip(GameTestHelper helper, Item item) {
		return new ItemStack(item).getTooltipLines(Item.TooltipContext.of(helper.getLevel()), null, TooltipFlag.NORMAL).stream().map(Component::getString).toList();
	}

	@GameTest
	public void tooltipsExplain(GameTestHelper helper) {
		Map<Item, List<String>> tooltips = Map.of(
				Coffee.PAN.asItem(), List.of("Pan", "Dries coffee berries in the sun", "Hold on sand or gravel in deserts and mesas to pan for gold"),
				Coffee.DRINKS.get(Roast.LIGHT), List.of("Light Roast Coffee", "Coffee Rush (03:00)", "Sprinting costs no hunger"),
				Coffee.DRINKS.get(Roast.MID), List.of("Mid Roast Coffee", "Coffee Rush (06:00)", "Sprinting costs no hunger"),
				Coffee.DRINKS.get(Roast.DARK), List.of("Dark Roast Coffee", "Coffee Rush (09:00)", "Sprinting costs no hunger"),
				BERRIES, List.of("Coffee Berries"), DARK, List.of("Dark Roast Coffee Beans"));
		tooltips.forEach((item, lines) -> helper.assertTrue(tooltip(helper, item).equals(lines), item + " says " + tooltip(helper, item)));
		helper.succeed();
	}

	/** Also with a full stomach. */
	@GameTest
	public void drinking(GameTestHelper helper) {
		for (Roast roast : List.of(Roast.LIGHT, Roast.MID, Roast.DARK)) {
			Reader player = player(helper, new ItemStack(Coffee.DRINKS.get(roast), 2));
			player.getFoodData().setFoodLevel(20);
			helper.assertTrue(player.getMainHandItem().getMaxStackSize() == 16, "It stacks to " + player.getMainHandItem().getMaxStackSize());
			player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.isUsingItem(), "They can't drink it");
			int ticks = 0;

			while (player.isUsingItem() && ticks < 100) {
				player.doTick();
				ticks++;
			}

			MobEffectInstance effect = player.getEffect(Coffee.COFFEE_RUSH);
			helper.assertTrue(effect != null && Math.abs(effect.getDuration() - roast.days * 1200) < 5, roast + " gave " + effect);
			helper.assertTrue(ticks >= 30 && ticks <= 34, "It took " + ticks + " ticks");
			helper.assertTrue(player.getMainHandItem().getCount() == 1 && carries(player, Items.GLASS_BOTTLE) == 1, "They have " + player.getMainHandItem() + " and " + carries(player, Items.GLASS_BOTTLE) + " bottles");

			// The last one turns into the bottle.
			player.setItemInHand(InteractionHand.MAIN_HAND, player.getMainHandItem().finishUsingItem(helper.getLevel(), player));
			helper.assertTrue(carries(player, Items.GLASS_BOTTLE) == 2 && carries(player, Coffee.DRINKS.get(roast)) == 0, "The last one left " + player.getMainHandItem());

			new ItemStack(Items.MILK_BUCKET).finishUsingItem(helper.getLevel(), player);
			helper.assertTrue(!player.hasEffect(Coffee.COFFEE_RUSH), "Milk does not help");
			leave(player);
		}

		helper.succeed();
	}

	/** And it ends when someone dies. */
	@GameTest
	public void strongCoffeeLastsLonger(GameTestHelper helper) {
		Reader player = player(helper, ItemStack.EMPTY);

		for (Roast roast : List.of(Roast.MID, Roast.LIGHT, Roast.DARK, Roast.MID, Roast.LIGHT)) {
			int before = player.hasEffect(Coffee.COFFEE_RUSH) ? player.getEffect(Coffee.COFFEE_RUSH).getDuration() : 0;
			new ItemStack(Coffee.DRINKS.get(roast)).finishUsingItem(helper.getLevel(), player);
			int now = player.getEffect(Coffee.COFFEE_RUSH).getDuration();
			helper.assertTrue(now == Math.max(before, roast.days * 1200), "After " + roast + " it went from " + before + " to " + now);
		}

		player.kill(helper.getLevel());
		ServerPlayer again = player.level().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
		boolean still = again.hasEffect(Coffee.COFFEE_RUSH);
		leave(again);
		helper.assertTrue(!still, "It is still there after death");
		helper.succeed();
	}

	/** How hungry something makes. 4 are half a drumstick. */
	private static float exhaustion(Player player) {
		TagValueOutput output = TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
		player.getFoodData().addAdditionalSaveData(output);
		return output.buildResult().getFloatOr("foodExhaustionLevel", -1.0F);
	}

	private static float cost(ServerPlayer player, Runnable action) {
		float before = exhaustion(player);
		action.run();
		return exhaustion(player) - before;
	}

	@GameTest
	public void sprintingIsFree(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos.betweenClosed(5, 1, 0, 7, 3, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		Reader player = player(helper, ItemStack.EMPTY);
		Vec3 land = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		Vec3 water = helper.absoluteVec(new Vec3(6.5, 1.5, 3.5));
		Runnable move = () -> player.checkMovementStatistics(5.0, 0.0, 0.0);

		for (boolean rush : List.of(false, true)) {
			if (rush) {
				player.addEffect(new MobEffectInstance(Coffee.COFFEE_RUSH, 600));
			}

			player.snapTo(land);
			player.setOnGround(true);
			player.setSprinting(true);
			float run = cost(player, move);
			float jump = cost(player, player::jumpFromGround);
			player.setSprinting(false);
			float stand = cost(player, player::jumpFromGround);
			player.snapTo(water);
			player.baseTick();
			player.setSprinting(true);
			float wade = cost(player, move);
			player.setSwimming(true);
			float swim = cost(player, move);
			player.setSwimming(false);
			player.setSprinting(false);
			float drift = cost(player, move);
			float hit = cost(player, () -> player.causeFoodExhaustion(0.1F));
			System.out.println("COFFEE " + (rush ? "with" : "without") + " it: sprinting 5 blocks costs " + run + ", a sprint jump " + jump + ", a jump " + stand + ", wading " + wade + ", sprint swimming " + swim + ", drifting " + drift);
			helper.assertTrue(rush ? run == 0.0F && jump == 0.0F && wade == 0.0F && swim == 0.0F : run > 0.4F && jump > 0.1F && wade > 0.0F && swim > 0.0F, "Sprinting costs " + run + ", " + jump + ", " + wade + ", " + swim);
			helper.assertTrue(stand > 0.04F && drift > 0.0F && hit > 0.09F, "The rest costs " + stand + ", " + drift + ", " + hit);
		}

		leave(player);
		helper.succeed();
	}

	@GameTest
	public void hungryPeopleCanSprint(GameTestHelper helper) throws ReflectiveOperationException {
		Reader player = player(helper, ItemStack.EMPTY);
		var canSprint = Player.class.getDeclaredMethod("hasEnoughFoodToDoExhaustiveManoeuvres");
		canSprint.setAccessible(true);

		for (int food = 0; food <= 7; food++) {
			player.getFoodData().setFoodLevel(food);
			player.removeAllEffects();
			helper.assertTrue((boolean) canSprint.invoke(player) == (food > 6), "Without coffee and with " + food + " food");
			player.addEffect(new MobEffectInstance(Coffee.COFFEE_RUSH, 600));
			helper.assertTrue((boolean) canSprint.invoke(player), "With coffee and " + food + " food");
		}

		leave(player);
		helper.succeed();
	}
}
