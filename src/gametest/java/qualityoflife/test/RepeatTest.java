package qualityoflife.test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Only for a single run: the tests that fail now and then, many times. */
public class RepeatTest {
	private static void begin(GameTestHelper helper, String name) {
		System.out.println("REPEAT " + name + " begins at " + helper.getLevel().getDefaultClockTime() + " with " + helper.getLevel().getDifficulty() + " at " + helper.absolutePos(BlockPos.ZERO).toShortString());
	}

	/** Which of its chunks don't go on, and since when. */
	private static void watch(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(60);
		List<ChunkPos> chunks = ChunkPos.rangeClosed(ChunkPos.containing(corner), ChunkPos.containing(corner.offset(40, 12, 12))).toList();
		String[] last = {""};
		helper.onEachTick(() -> {
			Set<String> lacks = new TreeSet<>();

			for (ChunkPos chunk : chunks) {
				if (!level.getForceLoadedChunks().contains(chunk.pack())) {
					lacks.add((chunk.x() - chunks.getFirst().x()) + "/" + (chunk.z() - chunks.getFirst().z()) + " not forced");
				}

				if (!level.isPositionTickingWithEntitiesLoaded(chunk.pack())) {
					lacks.add((chunk.x() - chunks.getFirst().x()) + "/" + (chunk.z() - chunks.getFirst().z()) + " no scheduled ticks, entities loaded " + level.areEntitiesLoaded(chunk.pack()));
				}

				if (!level.shouldTickBlocksAt(chunk.pack())) {
					lacks.add((chunk.x() - chunks.getFirst().x()) + "/" + (chunk.z() - chunks.getFirst().z()) + " stands still");
				}
			}

			if (!lacks.toString().equals(last[0])) {
				last[0] = lacks.toString();
				System.out.println("REPEAT thermite at " + corner.toShortString() + " on tick " + helper.getTick() + ": " + lacks);
			}
		});
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night0")
	public void staysAtItsPressAtNightNight00(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight00");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night1")
	public void staysAtItsPressAtNightNight01(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight01");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night2")
	public void staysAtItsPressAtNightNight02(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight02");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night3")
	public void staysAtItsPressAtNightNight03(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight03");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night4")
	public void staysAtItsPressAtNightNight04(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight04");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night5")
	public void staysAtItsPressAtNightNight05(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNightnight05");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day0")
	public void aCafeIsNoVillageDay00(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday00");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day1")
	public void aCafeIsNoVillageDay01(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday01");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day2")
	public void aCafeIsNoVillageDay02(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday02");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day3")
	public void aCafeIsNoVillageDay03(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday03");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day4")
	public void aCafeIsNoVillageDay04(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday04");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day5")
	public void aCafeIsNoVillageDay05(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillageday05");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking00(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking00");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking01(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking01");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking02(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking02");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking03(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking03");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking04(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking04");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking05(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking05");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking06(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking06");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking07(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking07");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking08(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking08");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking09(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking09");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void comesInThroughTheDoor00(GameTestHelper helper) {
		begin(helper, "comesInThroughTheDoor00");
		new BaristaPlacesTest().comesInThroughTheDoor(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void comesInThroughTheDoor01(GameTestHelper helper) {
		begin(helper, "comesInThroughTheDoor01");
		new BaristaPlacesTest().comesInThroughTheDoor(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void comesInThroughTheDoor02(GameTestHelper helper) {
		begin(helper, "comesInThroughTheDoor02");
		new BaristaPlacesTest().comesInThroughTheDoor(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void noOtherJobThroughTheWall00(GameTestHelper helper) {
		begin(helper, "noOtherJobThroughTheWall00");
		new BaristaPlacesTest().noOtherJobThroughTheWall(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void noOtherJobThroughTheWall01(GameTestHelper helper) {
		begin(helper, "noOtherJobThroughTheWall01");
		new BaristaPlacesTest().noOtherJobThroughTheWall(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void noOtherJobThroughTheWall02(GameTestHelper helper) {
		begin(helper, "noOtherJobThroughTheWall02");
		new BaristaPlacesTest().noOtherJobThroughTheWall(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersBecomeBaristasAtAPress00(GameTestHelper helper) {
		begin(helper, "villagersBecomeBaristasAtAPress00");
		new BaristaTest().villagersBecomeBaristasAtAPress(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersBecomeBaristasAtAPress01(GameTestHelper helper) {
		begin(helper, "villagersBecomeBaristasAtAPress01");
		new BaristaTest().villagersBecomeBaristasAtAPress(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersBecomeBaristasAtAPress02(GameTestHelper helper) {
		begin(helper, "villagersBecomeBaristasAtAPress02");
		new BaristaTest().villagersBecomeBaristasAtAPress(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersFindAPressOnACounter00(GameTestHelper helper) {
		begin(helper, "villagersFindAPressOnACounter00");
		new BaristaTest().villagersFindAPressOnACounter(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersFindAPressOnACounter01(GameTestHelper helper) {
		begin(helper, "villagersFindAPressOnACounter01");
		new BaristaTest().villagersFindAPressOnACounter(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void villagersFindAPressOnACounter02(GameTestHelper helper) {
		begin(helper, "villagersFindAPressOnACounter02");
		new BaristaTest().villagersFindAPressOnACounter(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void thePressStaysAWorkstationWhileItBrews00(GameTestHelper helper) {
		begin(helper, "thePressStaysAWorkstationWhileItBrews00");
		new BaristaTest().thePressStaysAWorkstationWhileItBrews(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void thePressStaysAWorkstationWhileItBrews01(GameTestHelper helper) {
		begin(helper, "thePressStaysAWorkstationWhileItBrews01");
		new BaristaTest().thePressStaysAWorkstationWhileItBrews(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void thePressStaysAWorkstationWhileItBrews02(GameTestHelper helper) {
		begin(helper, "thePressStaysAWorkstationWhileItBrews02");
		new BaristaTest().thePressStaysAWorkstationWhileItBrews(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void newBaristaFindsItsPress00(GameTestHelper helper) {
		begin(helper, "newBaristaFindsItsPress00");
		new BaristaTest().newBaristaFindsItsPress(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void newBaristaFindsItsPress01(GameTestHelper helper) {
		begin(helper, "newBaristaFindsItsPress01");
		new BaristaTest().newBaristaFindsItsPress(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void newBaristaFindsItsPress02(GameTestHelper helper) {
		begin(helper, "newBaristaFindsItsPress02");
		new BaristaTest().newBaristaFindsItsPress(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day")
	public void withoutAPressOnlyThoseWhoTradedStay00(GameTestHelper helper) {
		begin(helper, "withoutAPressOnlyThoseWhoTradedStay00");
		new BaristaTest().withoutAPressOnlyThoseWhoTradedStay(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day")
	public void withoutAPressOnlyThoseWhoTradedStay01(GameTestHelper helper) {
		begin(helper, "withoutAPressOnlyThoseWhoTradedStay01");
		new BaristaTest().withoutAPressOnlyThoseWhoTradedStay(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day")
	public void withoutAPressOnlyThoseWhoTradedStay02(GameTestHelper helper) {
		begin(helper, "withoutAPressOnlyThoseWhoTradedStay02");
		new BaristaTest().withoutAPressOnlyThoseWhoTradedStay(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void savedAndLoadedItIsTheSame00(GameTestHelper helper) {
		begin(helper, "savedAndLoadedItIsTheSame00");
		new BaristaTest().savedAndLoadedItIsTheSame(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void savedAndLoadedItIsTheSame01(GameTestHelper helper) {
		begin(helper, "savedAndLoadedItIsTheSame01");
		new BaristaTest().savedAndLoadedItIsTheSame(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void savedAndLoadedItIsTheSame02(GameTestHelper helper) {
		begin(helper, "savedAndLoadedItIsTheSame02");
		new BaristaTest().savedAndLoadedItIsTheSame(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves00(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves00");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves01(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves01");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves02(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves02");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves03(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves03");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves04(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves04");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves05(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves05");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves06(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves06");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves07(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves07");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves08(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves08");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void saplingsGrowByThemselves09(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves09");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess00(GameTestHelper helper) {
		begin(helper, "bossesLoseLess00");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess01(GameTestHelper helper) {
		begin(helper, "bossesLoseLess01");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess02(GameTestHelper helper) {
		begin(helper, "bossesLoseLess02");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess03(GameTestHelper helper) {
		begin(helper, "bossesLoseLess03");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess04(GameTestHelper helper) {
		begin(helper, "bossesLoseLess04");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess05(GameTestHelper helper) {
		begin(helper, "bossesLoseLess05");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess06(GameTestHelper helper) {
		begin(helper, "bossesLoseLess06");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess07(GameTestHelper helper) {
		begin(helper, "bossesLoseLess07");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess08(GameTestHelper helper) {
		begin(helper, "bossesLoseLess08");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess09(GameTestHelper helper) {
		begin(helper, "bossesLoseLess09");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess10(GameTestHelper helper) {
		begin(helper, "bossesLoseLess10");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess11(GameTestHelper helper) {
		begin(helper, "bossesLoseLess11");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess12(GameTestHelper helper) {
		begin(helper, "bossesLoseLess12");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess13(GameTestHelper helper) {
		begin(helper, "bossesLoseLess13");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess14(GameTestHelper helper) {
		begin(helper, "bossesLoseLess14");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess15(GameTestHelper helper) {
		begin(helper, "bossesLoseLess15");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess16(GameTestHelper helper) {
		begin(helper, "bossesLoseLess16");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess17(GameTestHelper helper) {
		begin(helper, "bossesLoseLess17");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess18(GameTestHelper helper) {
		begin(helper, "bossesLoseLess18");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess19(GameTestHelper helper) {
		begin(helper, "bossesLoseLess19");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess20(GameTestHelper helper) {
		begin(helper, "bossesLoseLess20");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess21(GameTestHelper helper) {
		begin(helper, "bossesLoseLess21");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess22(GameTestHelper helper) {
		begin(helper, "bossesLoseLess22");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess23(GameTestHelper helper) {
		begin(helper, "bossesLoseLess23");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess24(GameTestHelper helper) {
		begin(helper, "bossesLoseLess24");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess25(GameTestHelper helper) {
		begin(helper, "bossesLoseLess25");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess26(GameTestHelper helper) {
		begin(helper, "bossesLoseLess26");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess27(GameTestHelper helper) {
		begin(helper, "bossesLoseLess27");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess28(GameTestHelper helper) {
		begin(helper, "bossesLoseLess28");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess29(GameTestHelper helper) {
		begin(helper, "bossesLoseLess29");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess30(GameTestHelper helper) {
		begin(helper, "bossesLoseLess30");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess31(GameTestHelper helper) {
		begin(helper, "bossesLoseLess31");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess32(GameTestHelper helper) {
		begin(helper, "bossesLoseLess32");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess33(GameTestHelper helper) {
		begin(helper, "bossesLoseLess33");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess34(GameTestHelper helper) {
		begin(helper, "bossesLoseLess34");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess35(GameTestHelper helper) {
		begin(helper, "bossesLoseLess35");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess36(GameTestHelper helper) {
		begin(helper, "bossesLoseLess36");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess37(GameTestHelper helper) {
		begin(helper, "bossesLoseLess37");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess38(GameTestHelper helper) {
		begin(helper, "bossesLoseLess38");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300)
	public void bossesLoseLess39(GameTestHelper helper) {
		begin(helper, "bossesLoseLess39");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300, environment = "quality_of_life_test:boss0")
	public void bossesLoseLessBoss00(GameTestHelper helper) {
		begin(helper, "bossesLoseLessboss00");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300, environment = "quality_of_life_test:boss1")
	public void bossesLoseLessBoss01(GameTestHelper helper) {
		begin(helper, "bossesLoseLessboss01");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300, environment = "quality_of_life_test:boss2")
	public void bossesLoseLessBoss02(GameTestHelper helper) {
		begin(helper, "bossesLoseLessboss02");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300, environment = "quality_of_life_test:boss3")
	public void bossesLoseLessBoss03(GameTestHelper helper) {
		begin(helper, "bossesLoseLessboss03");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 300, environment = "quality_of_life_test:boss4")
	public void bossesLoseLessBoss04(GameTestHelper helper) {
		begin(helper, "bossesLoseLessboss04");
		new HammerBoltTest().bossesLoseLess(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:thermite0")
	public void aThousandAtOnceThermite00(GameTestHelper helper) {
		begin(helper, "aThousandAtOncethermite00");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:thermite1")
	public void aThousandAtOnceThermite01(GameTestHelper helper) {
		begin(helper, "aThousandAtOncethermite01");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:thermite2")
	public void aThousandAtOnceThermite02(GameTestHelper helper) {
		begin(helper, "aThousandAtOncethermite02");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:thermite3")
	public void aThousandAtOnceThermite03(GameTestHelper helper) {
		begin(helper, "aThousandAtOncethermite03");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	/** Leaves the clock at night, and whoever comes next says whether that lasts. */
	@GameTest(environment = "quality_of_life_test:left")
	public void leavesTheNight(GameTestHelper helper) {
		begin(helper, "leavesTheNight");
		ServerLevel level = helper.getLevel();
		level.getServer().clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 18000L);
		helper.runAfterDelay(10, () -> helper.fail("This one always fails"));
	}
}
