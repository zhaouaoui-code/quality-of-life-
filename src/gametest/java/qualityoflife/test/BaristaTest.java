package qualityoflife.test;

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
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Coffee;

/** Villagers who work at a French press. */
public class BaristaTest {
	private static final BlockPos MIDDLE = new BlockPos(3, 1, 3);
	private static final BlockPos PRESS = new BlockPos(5, 1, 5);
	/** What they buy and sell on each level. */
	private static final Map<Integer, Set<String>> TRADES = Map.of(
			1, Set.of("12 coffee_berries -> 1 emerald", "2 emerald -> 1 light_roast_coffee"),
			2, Set.of("6 light_roast_beans -> 1 emerald", "4 emerald -> 1 mid_roast_coffee"),
			3, Set.of("4 mid_roast_beans -> 1 emerald", "6 emerald -> 1 dark_roast_coffee", "3 emerald -> 1 coffee_sapling"),
			4, Set.of("3 dark_roast_beans -> 1 emerald", "4 emerald -> 1 pan", "8 emerald -> 1 french_press"),
			5, Set.of("7 emerald -> 4 dark_roast_beans"));

	/** So that they don't walk away to the blocks of other tests. */
	static void pen(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);

				for (int y = 1; y < 4 && (x == 0 || x == 7 || z == 0 || z == 7); y++) {
					helper.setBlock(x, y, z, Blocks.GLASS);
				}
			}
		}
	}

	private static boolean isBarista(Villager villager) {
		return villager.getVillagerData().profession().is(Barista.PROFESSION);
	}

	private static boolean worksAt(GameTestHelper helper, Villager villager, BlockPos press) {
		return isBarista(villager) && villager.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(press)));
	}

	private static String name(ItemStack stack) {
		return stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static Set<String> trades(List<MerchantOffer> offers) {
		return offers.stream().map(offer -> name(offer.getBaseCostA()) + offer.getItemCostB().map(cost -> " and " + name(cost.itemStack())).orElse("") + " -> " + name(offer.getResult()))
				.collect(Collectors.toSet());
	}

	@GameTest(maxTicks = 1200)
	public void villagersBecomeBaristasAtAPress(GameTestHelper helper) {
		pen(helper);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, MIDDLE);
		helper.assertTrue(villager.getVillagerData().profession().is(VillagerProfession.NONE), "It has a job already");
		helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		helper.succeedWhen(() -> helper.assertTrue(worksAt(helper, villager, PRESS), "It is still " + villager.getVillagerData()));
	}

	@GameTest
	public void tradesOfEachLevel(GameTestHelper helper) {
		TRADES.forEach((level, trades) -> {
			for (int i = 0; i < 5; i++) {
				Villager villager = Barista.create(helper.getLevel(), helper.absolutePos(MIDDLE), Direction.SOUTH);
				villager.setVillagerData(villager.getVillagerData().withLevel(level));
				helper.assertTrue(trades(villager.getOffers()).equals(trades) && villager.getOffers().size() == trades.size(), "On level " + level + " it trades " + trades(villager.getOffers()));
			}
		});
		helper.succeed();
	}

	/** The one of a café. */
	@GameTest(maxTicks = 1200)
	public void newBaristaFindsItsPress(GameTestHelper helper) {
		pen(helper);
		Villager barista = Barista.create(helper.getLevel(), helper.absolutePos(MIDDLE), Direction.EAST);
		helper.getLevel().addFreshEntityWithPassengers(barista);
		helper.assertTrue(isBarista(barista) && barista.getVillagerData().type().is(VillagerType.SAVANNA) && barista.getVillagerData().level() == 1, "It is " + barista.getVillagerData());
		helper.assertTrue(barista.isPersistenceRequired() && barista.position().equals(Vec3.atBottomCenterOf(helper.absolutePos(MIDDLE))), "It is at " + barista.position());
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(isBarista(barista), "It forgot its job");
			helper.setBlock(PRESS, Coffee.FRENCH_PRESS);
		});
		helper.runAfterDelay(210, () -> helper.succeedWhen(() -> helper.assertTrue(worksAt(helper, barista, PRESS), "It doesn't find the press")));
	}
}
