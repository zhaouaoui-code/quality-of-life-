package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.WorkAtPoi;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.FrenchPressBlock;
import qualityoflife.coffee.FrenchPressBlock.Liquid;
import qualityoflife.coffee.Roast;

/** Villagers who work at a French press. */
public class BaristaTest {
	/** Villagers leave a workstation to others of that job within 16 blocks who have none, even if those can't get there. */
	private static final int FAR_APART = 16;
	private static final BlockPos MIDDLE = new BlockPos(3, 1, 3);
	private static final BlockPos PRESS = new BlockPos(5, 1, 5);
	/** Behind the counter of a café, and the press on it. */
	private static final BlockPos POST = new BlockPos(3, 1, 2);
	private static final BlockPos PRESS_ON_COUNTER = new BlockPos(3, 2, 4);
	/** What they buy and sell on each level. */
	private static final Map<Integer, Set<String>> TRADES = Map.of(
			1, Set.of("12 coffee_berries -> 1 emerald", "2 emerald -> 1 light_roast_coffee"),
			2, Set.of("6 light_roast_beans -> 1 emerald", "4 emerald -> 1 mid_roast_coffee"),
			3, Set.of("4 mid_roast_beans -> 1 emerald", "6 emerald -> 1 dark_roast_coffee", "3 emerald -> 1 coffee_sapling"),
			4, Set.of("3 dark_roast_beans -> 1 emerald", "4 emerald -> 1 pan", "8 emerald -> 1 french_press"),
			5, Set.of("7 emerald -> 4 dark_roast_beans"));

	/** So that they don't walk away to the blocks of other tests. */
	private static void pen(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);

				for (int y = 1; y < 4 && (x == 0 || x == 7 || z == 0 || z == 7); y++) {
					helper.setBlock(x, y, z, Blocks.GLASS);
				}
			}
		}
	}

	/** The corner of a café: two blocks wide, with a counter to the right and a window in front, and beams above so that nobody climbs over them. */
	private static void counter(GameTestHelper helper) {
		pen(helper);

		for (int y = 1; y < 4; y++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(1, y, z, Blocks.OAK_PLANKS);
			}
		}

		for (int z = 1; z < 4; z++) {
			helper.setBlock(4, 1, z, Blocks.OAK_PLANKS);
			helper.setBlock(4, 3, z, Blocks.OAK_PLANKS);
		}

		for (int x = 2; x < 4; x++) {
			helper.setBlock(x, 1, 4, Blocks.OAK_PLANKS);
			helper.setBlock(x, 3, 4, Blocks.OAK_PLANKS);
		}

		helper.setBlock(2, 1, 1, Blocks.CHEST);
		helper.setBlock(PRESS_ON_COUNTER, Coffee.FRENCH_PRESS);
	}

	private static Villager barista(GameTestHelper helper, BlockPos pos) {
		Villager barista = Barista.create(helper.getLevel(), helper.absolutePos(pos), Direction.SOUTH);
		helper.getLevel().addFreshEntityWithPassengers(barista);
		return barista;
	}

	private static boolean isBarista(Villager villager) {
		return villager.getVillagerData().profession().is(Barista.PROFESSION);
	}

	private static boolean worksAt(GameTestHelper helper, Villager villager, BlockPos press) {
		return isBarista(villager) && villager.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(press)));
	}

	/** What villagers do is packed in groups, which only tell it as a text. */
	static boolean isWorking(Villager villager) {
		return villager.getBrain().getRunningBehaviors().stream().anyMatch(behavior -> behavior.debugString().contains(WorkAtPoi.class.getSimpleName()));
	}

	private static boolean isTaken(GameTestHelper helper, BlockPos press) {
		BlockPos pos = helper.absolutePos(press);
		return helper.getLevel().getPoiManager().getInRange(poi -> poi.is(Barista.WORKSTATION), pos, 1, PoiManager.Occupancy.IS_OCCUPIED).anyMatch(poi -> poi.getPos().equals(pos));
	}

	private static GameTestSequence whenItWorksAt(GameTestHelper helper, Villager villager, BlockPos press) {
		return helper.startSequence().thenWaitUntil(() -> helper.assertTrue(worksAt(helper, villager, press),
				"It is a " + villager.getVillagerData().profession().getRegisteredName() + " at " + helper.relativeVec(villager.position()) + " with a job at "
						+ villager.getBrain().getMemory(MemoryModuleType.JOB_SITE) + " and perhaps one at " + villager.getBrain().getMemory(MemoryModuleType.POTENTIAL_JOB_SITE)));
	}

	/** For the messages of tests that fail. */
	private static String describe(Villager villager) {
		return villager.getVillagerData() + " with " + villager.getVillagerXp() + " experience at " + villager.position() + ", " + villager.getBrain().getActiveActivities() + ", job at "
				+ villager.getBrain().getMemory(MemoryModuleType.JOB_SITE) + ", trades "
				+ villager.getOffers().stream().map(offer -> name(offer.getResult()) + " " + offer.getUses() + "/" + offer.getMaxUses()).toList();
	}

	private static String name(ItemStack stack) {
		return stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static Set<String> trades(List<MerchantOffer> offers) {
		return offers.stream().map(offer -> name(offer.getBaseCostA()) + offer.getItemCostB().map(cost -> " and " + name(cost.itemStack())).orElse("") + " -> " + name(offer.getResult()))
				.collect(Collectors.toSet());
	}

	/** With the trades of this level alone. */
	private static MerchantOffers offers(GameTestHelper helper, int level) {
		Villager barista = Barista.create(helper.getLevel(), helper.absolutePos(MIDDLE), Direction.SOUTH);
		barista.setVillagerData(barista.getVillagerData().withLevel(level));
		return barista.getOffers();
	}

	/** Everything about a villager, except where it stands. */
	private static CompoundTag save(Villager villager) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, villager.registryAccess());
		villager.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		List.of("Pos", "Rotation", "Motion", "OnGround", "fall_distance").forEach(tag::remove);
		return tag;
	}

	// The job

	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void villagersBecomeBaristasAtAPress(GameTestHelper helper) {
		pen(helper);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, MIDDLE);
		helper.assertTrue(villager.getVillagerData().profession().is(VillagerProfession.NONE), "It has a job already");
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		whenItWorksAt(helper, villager, PRESS).thenExecute(() -> {
			helper.assertTrue(isTaken(helper, PRESS), "Others could work there too");
			helper.assertTrue(trades(villager.getOffers()).equals(TRADES.get(1)), "It trades " + trades(villager.getOffers()));
		}).thenSucceed();
	}

	/** Also on a counter, where players like to put it. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void villagersFindAPressOnACounter(GameTestHelper helper) {
		counter(helper);
		whenItWorksAt(helper, helper.spawn(EntityTypes.VILLAGER, POST), PRESS_ON_COUNTER).thenSucceed();
	}

	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void thePressStaysAWorkstationWhileItBrews(GameTestHelper helper) {
		for (BlockState state : Coffee.FRENCH_PRESS.getStateDefinition().getPossibleStates()) {
			helper.assertTrue(PoiTypes.forState(state).filter(poi -> poi.is(Barista.WORKSTATION)).isPresent(), state + " is no workstation");
		}

		pen(helper);
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, MIDDLE);
		GameTestSequence sequence = whenItWorksAt(helper, villager, PRESS);

		for (Liquid liquid : Liquid.values()) {
			sequence = sequence.thenExecute(() -> helper.setBlock(PRESS, helper.getBlockState(PRESS).setValue(FrenchPressBlock.LIQUID, liquid))).thenExecuteAfter(20,
					() -> helper.assertTrue(worksAt(helper, villager, PRESS) && isTaken(helper, PRESS), "It lost its job when the press had " + liquid + " in it"));
		}

		sequence.thenSucceed();
	}

	/** It looks for the press by itself, and waits if there is none. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void newBaristaFindsItsPress(GameTestHelper helper) {
		pen(helper);
		Villager barista = barista(helper, MIDDLE);
		helper.assertTrue(isBarista(barista) && barista.getVillagerData().type().is(VillagerType.SAVANNA) && barista.getVillagerData().level() == 1, "It is " + barista.getVillagerData());
		helper.assertTrue(barista.isPersistenceRequired() && barista.position().equals(Vec3.atBottomCenterOf(helper.absolutePos(MIDDLE))), "It is at " + barista.position());
		helper.startSequence().thenExecuteAfter(200, () -> {
			helper.assertTrue(isBarista(barista), "It forgot its job");
			helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		}).thenWaitUntil(() -> helper.assertTrue(worksAt(helper, barista, PRESS), "It doesn't find the press")).thenSucceed();
	}

	@GameTest(maxTicks = 2400, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void withoutAPressOnlyThoseWhoTradedStay(GameTestHelper helper) {
		pen(helper);
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, MIDDLE);
		whenItWorksAt(helper, villager, PRESS).thenExecute(() -> {
			helper.assertTrue(villager.getVillagerXp() == 0, "It has experience already");
			helper.setBlock(PRESS, Blocks.AIR);
		}).thenWaitUntil(() -> helper.assertTrue(villager.getVillagerData().profession().is(VillagerProfession.NONE), "It is still a barista")).thenExecute(() -> {
			helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		}).thenWaitUntil(() -> helper.assertTrue(worksAt(helper, villager, PRESS), "It doesn't come back")).thenExecute(() -> {
			villager.setVillagerXp(2);
			helper.setBlock(PRESS, Blocks.AIR);
		}).thenWaitUntil(() -> helper.assertFalse(villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), "It doesn't notice that the press is gone")).thenExecuteAfter(200, () -> {
			helper.assertTrue(isBarista(villager), "It forgot its job");
		}).thenSucceed();
	}

	/** In a game they work from the morning to the afternoon. */
	private static void restock(GameTestHelper helper, Villager barista, BlockPos press) {
		helper.onEachTick(() -> barista.getBrain().setActiveActivityIfPossible(Activity.WORK));
		whenItWorksAt(helper, barista, press).thenExecute(() -> barista.getOffers().forEach(MerchantOffer::setToOutOfStock))
				.thenWaitUntil(() -> helper.assertTrue(barista.getOffers().stream().noneMatch(MerchantOffer::isOutOfStock), "There is nothing new to buy: " + describe(barista)))
				.thenExecute(() -> helper.assertTrue(isWorking(barista), "It restocked without working")).thenSucceed();
	}

	@GameTest(maxTicks = 8000, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void restocksAtThePress(GameTestHelper helper) {
		pen(helper);
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		restock(helper, barista(helper, MIDDLE), PRESS);
	}

	@GameTest(maxTicks = 8000, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void worksOverTheCounterAndStaysBehindIt(GameTestHelper helper) {
		counter(helper);
		Villager barista = barista(helper, POST);
		Vec3 corner = helper.absoluteVec(new Vec3(2.0, 1.0, 1.0));
		AABB behind = new AABB(corner, helper.absoluteVec(new Vec3(4.0, 3.0, 4.0)));
		helper.onEachTick(() -> helper.assertTrue(behind.contains(barista.position()), "It got out to " + barista.position().subtract(corner)));
		restock(helper, barista, PRESS_ON_COUNTER);
	}

	/** As far away as they stop in front of a counter, and as near as they get behind a wall. They stand a bit lower on soul sand, and higher on a slab. */
	@GameTest
	public void reachesOverACounterButNotThroughAWall(GameTestHelper helper) {
		helper.setBlock(PRESS_ON_COUNTER.below(), Blocks.OAK_PLANKS);
		helper.setBlock(PRESS_ON_COUNTER, Coffee.FRENCH_PRESS);
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, MIDDLE);
		villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(PRESS_ON_COUNTER)));
		helper.startSequence().thenExecuteAfter(1, () -> {
			for (double floor : new double[] {0.875, 1.0, 1.5}) {
				helper.assertTrue(reaches(helper, villager, new Vec3(3.05, floor, 3.05)) && reaches(helper, villager, new Vec3(3.95, floor, 3.05)), "It doesn't reach over the counter from " + floor);
				helper.assertFalse(reaches(helper, villager, new Vec3(3.5, floor, 2.7)), "It reaches through a wall from " + floor);
			}

			helper.assertFalse(reaches(helper, villager, new Vec3(3.5, 0.0, 3.5)), "It reaches a press above its head");
			helper.assertTrue(reaches(helper, villager, new Vec3(3.5, 1.0, 3.5)), "It doesn't reach the press right in front of it");
			helper.setBlock(PRESS_ON_COUNTER, Blocks.LECTERN);
		}).thenExecuteAfter(1, () -> helper.assertFalse(reaches(helper, villager, new Vec3(3.5, 1.0, 3.5)), "It reaches a press that is gone")).thenSucceed();
	}

	private static boolean reaches(GameTestHelper helper, Villager villager, Vec3 pos) {
		villager.snapTo(helper.absoluteVec(pos));
		return Barista.reachesPress(helper.getLevel(), villager, MemoryModuleType.JOB_SITE);
	}

	// Trading

	@GameTest
	public void tradesOfEachLevel(GameTestHelper helper) {
		TRADES.forEach((level, trades) -> {
			for (int i = 0; i < 5; i++) {
				MerchantOffers offers = offers(helper, level);
				helper.assertTrue(trades(offers).equals(trades) && offers.size() == trades.size(), "On level " + level + " it trades " + trades(offers));
			}
		});
		helper.succeed();
	}

	private static MerchantMenu open(GameTestHelper helper, ServerPlayer player, Villager barista) {
		player.interactOn(barista, InteractionHand.MAIN_HAND, Vec3.ZERO);
		helper.assertTrue(player.containerMenu instanceof MerchantMenu && barista.getTradingPlayer() == player, "The trades did not open");
		return (MerchantMenu) player.containerMenu;
	}

	/** Like a player who puts exactly the price into the window and takes what comes out. */
	private static void trade(GameTestHelper helper, ServerPlayer player, Villager barista, Item result, int times) {
		MerchantMenu menu = open(helper, player, barista);

		for (int i = 0; i < menu.getOffers().size(); i++) {
			MerchantOffer offer = menu.getOffers().get(i);

			if (offer.getResult().is(result) && !offer.isOutOfStock()) {
				int before = player.getInventory().countItem(result);

				for (int time = 0; time < times; time++) {
					menu.setSelectionHint(i);
					menu.getSlot(0).set(offer.getCostA().copy());
					menu.clicked(2, 0, ContainerInput.QUICK_MOVE, player);
				}

				int got = player.getInventory().countItem(result) - before;
				helper.assertTrue(got == times * offer.getResult().getCount() && menu.getSlot(0).getItem().isEmpty(), "For " + times + " times the price there were " + got + " " + result);
				player.closeContainer();
				return;
			}
		}

		helper.fail("It doesn't sell " + result + ": " + describe(barista));
	}

	@GameTest(maxTicks = 1200)
	public void tradingMakesAMaster(GameTestHelper helper) {
		pen(helper);
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		Villager barista = barista(helper, MIDDLE);
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Set<String> expected = new HashSet<>(TRADES.get(1));
		// What it sells on each level, and how often it has to be paid in berries or beans until it knows more.
		List<Item> sold = List.of(Coffee.DRINKS.get(Roast.LIGHT), Coffee.DRINKS.get(Roast.MID), Coffee.DRINKS.get(Roast.DARK), Coffee.FRENCH_PRESS.asItem());
		List<Integer> sales = List.of(5, 6, 4, 4);
		GameTestSequence sequence = helper.startSequence();

		for (int level = 1; level < 5; level++) {
			int now = level;
			sequence = sequence.thenExecute(() -> {
				helper.assertTrue(trades(barista.getOffers()).equals(expected), "On level " + now + " it trades " + trades(barista.getOffers()));
				// So that it learns from the new trades.
				barista.getOffers().stream().filter(offer -> !TRADES.get(now).containsAll(trades(List.of(offer)))).forEach(MerchantOffer::setToOutOfStock);
				trade(helper, player, barista, sold.get(now - 1), 1);
				trade(helper, player, barista, Items.EMERALD, sales.get(now - 1));
			}).thenExecuteAfter(60, () -> {
				helper.assertTrue(barista.getVillagerData().level() == now + 1, "It is still on level " + barista.getVillagerData().level() + " with " + barista.getVillagerXp() + " experience");
				expected.addAll(TRADES.get(now + 1));
			});
		}

		sequence.thenExecute(() -> {
			helper.assertTrue(trades(barista.getOffers()).equals(expected) && barista.getOffers().size() == 11, "A master trades " + trades(barista.getOffers()));
			trade(helper, player, barista, Coffee.BEANS.get(Roast.DARK), 1);
			CoffeeTest.leave(player);
		}).thenSucceed();
	}

	/** Not even for a hero of the village whom it loves as much as it can, because they cured it again and again. */
	@GameTest
	public void nobodyGetsRichByBuyingAndSelling(GameTestHelper helper) {
		pen(helper);
		Villager barista = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, MIDDLE);
		offerAll(helper, barista);
		ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (boolean loved : new boolean[] {false, true}) {
			if (loved) {
				List.of(GossipType.MAJOR_POSITIVE, GossipType.MINOR_POSITIVE, GossipType.TRADING).forEach(gossip -> barista.getGossips().add(player.getUUID(), gossip, gossip.max));
			}

			for (boolean hero : new boolean[] {false, true}) {
				player.removeAllEffects();

				if (hero) {
					player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 1000, 4));
				}

				open(helper, player, barista);
				List<MerchantOffer> bought = barista.getOffers().stream().filter(offer -> offer.getResult().is(Items.EMERALD)).toList();
				List<MerchantOffer> sold = barista.getOffers().stream().filter(offer -> offer.getCostA().is(Items.EMERALD)).toList();
				helper.assertTrue(bought.size() == 4 && sold.size() == 7, "It buys " + bought.size() + " things and sells " + sold.size());
				int pairs = 0;

				for (MerchantOffer sale : sold) {
					for (MerchantOffer purchase : bought) {
						if (purchase.getCostA().is(sale.getResult().getItem())) {
							pairs++;
							helper.assertTrue(sale.getResult().getCount() < sale.getCostA().getCount() * purchase.getCostA().getCount(),
									name(sale.getCostA()) + " for " + name(sale.getResult()) + ", and " + name(purchase.getCostA()) + " for an emerald" + (loved ? ", loved" : "") + (hero ? ", hero" : ""));
						}
					}
				}

				helper.assertTrue(pairs == 1, "There are " + pairs + " things that it buys and sells");
				helper.assertTrue(loved || hero || barista.getOffers().stream().allMatch(offer -> offer.getSpecialPriceDiff() == 0), "A stranger has other prices");
				helper.assertTrue(!loved && !hero || sold.stream().anyMatch(offer -> offer.getCostA().getCount() < offer.getBaseCostA().getCount()), "A friend pays as much as others");
				player.closeContainer();
			}
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** Gives it the trades of all levels at once. */
	private static void offerAll(GameTestHelper helper, Villager barista) {
		MerchantOffers all = new MerchantOffers();
		TRADES.keySet().forEach(level -> all.addAll(offers(helper, level)));
		// A new job makes it forget its trades, so they come afterwards.
		barista.setVillagerData(barista.getVillagerData().withType(helper.getLevel().registryAccess(), VillagerType.SAVANNA)
				.withProfession(helper.getLevel().registryAccess(), Barista.PROFESSION).withLevel(5));
		barista.setOffers(all);
	}

	// What can happen to it

	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY, padding = FAR_APART)
	public void savedAndLoadedItIsTheSame(GameTestHelper helper) {
		pen(helper);
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		Villager barista = barista(helper, MIDDLE);
		List<Villager> loaded = new ArrayList<>();
		whenItWorksAt(helper, barista, PRESS).thenExecute(() -> {
			offerAll(helper, barista);
			barista.setVillagerXp(260);
			barista.getOffers().getFirst().increaseUses();
			CompoundTag before = save(barista);
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
			barista.saveWithoutId(output);
			barista.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			Villager after = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.LOAD);
			after.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
			helper.assertTrue(before.equals(save(after)), "It changed from " + before + " to " + save(after));
			helper.getLevel().addFreshEntity(after);
			loaded.add(after);
		}).thenExecuteAfter(100, () -> {
			helper.assertTrue(worksAt(helper, loaded.getFirst(), PRESS) && isTaken(helper, PRESS), "It doesn't know its press any more");
			helper.assertTrue(loaded.getFirst().getVillagerData().level() == 5 && loaded.getFirst().getOffers().size() == 11, "It is " + loaded.getFirst().getVillagerData());
		}).thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void zombiesAndGoldenApplesChangeNothing(GameTestHelper helper) {
		pen(helper);
		Villager barista = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, MIDDLE);
		offerAll(helper, barista);
		barista.setVillagerXp(260);
		ServerPlayer player = CoffeeTest.player(helper, new ItemStack(Items.GOLDEN_APPLE));
		helper.assertTrue(helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MIDDLE.east()).convertVillagerToZombieVillager(helper.getLevel(), barista), "It did not turn into a zombie");
		ZombieVillager zombie = helper.getEntities(EntityTypes.ZOMBIE_VILLAGER).getFirst();
		helper.assertTrue(zombie.getVillagerData().equals(barista.getVillagerData()), "The zombie is " + zombie.getVillagerData());
		helper.getEntities(EntityTypes.ZOMBIE).forEach(Entity::discard);
		zombie.removeFreeWill();
		zombie.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000));
		player.interactOn(zombie, InteractionHand.MAIN_HAND, Vec3.ZERO);
		helper.assertTrue(zombie.isConverting() && player.getMainHandItem().isEmpty(), "The apple does not help");
		// It would take a few minutes.
		zombie.setVillagerConversionTime(20);
		helper.startSequence().thenWaitUntil(() -> helper.assertEntityPresent(EntityTypes.VILLAGER)).thenExecute(() -> {
			Villager cured = helper.getEntities(EntityTypes.VILLAGER).getFirst();
			helper.assertTrue(cured.getVillagerData().equals(barista.getVillagerData()) && cured.getVillagerXp() == 260, "It is " + cured.getVillagerData() + " with " + cured.getVillagerXp());
			helper.assertTrue(trades(cured.getOffers()).equals(trades(barista.getOffers())) && cured.getOffers().size() == 11, "It trades " + trades(cured.getOffers()));
			open(helper, player, cured);
			helper.assertTrue(cured.getOffers().stream().anyMatch(offer -> offer.getSpecialPriceDiff() < 0), "It is not thankful");
			player.closeContainer();
			CoffeeTest.leave(player);
		}).thenSucceed();
	}
}
