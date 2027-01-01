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
	public void staysAtItsPressAtNight00(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight00");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night1")
	public void staysAtItsPressAtNight01(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight01");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night2")
	public void staysAtItsPressAtNight02(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight02");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night3")
	public void staysAtItsPressAtNight03(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight03");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night4")
	public void staysAtItsPressAtNight04(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight04");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night5")
	public void staysAtItsPressAtNight05(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight05");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night6")
	public void staysAtItsPressAtNight06(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight06");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 5000, environment = "quality_of_life_test:night7")
	public void staysAtItsPressAtNight07(GameTestHelper helper) {
		begin(helper, "staysAtItsPressAtNight07");
		new BaristaPlacesTest().staysAtItsPressAtNight(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone0")
	public void aCafeIsNoVillage00(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage00");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone1")
	public void aCafeIsNoVillage01(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage01");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone2")
	public void aCafeIsNoVillage02(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage02");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone3")
	public void aCafeIsNoVillage03(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage03");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone4")
	public void aCafeIsNoVillage04(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage04");
		new BaristaPlacesTest().aCafeIsNoVillage(helper);
	}

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:alone5")
	public void aCafeIsNoVillage05(GameTestHelper helper) {
		begin(helper, "aCafeIsNoVillage05");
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

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking10(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking10");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking11(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking11");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking12(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking12");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking13(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking13");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking14(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking14");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking15(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking15");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking16(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking16");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking17(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking17");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking18(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking18");
		new BaristaPlacesTest().noPressThroughTheWallWhileWalking(helper);
	}

	@GameTest(maxTicks = 1200)
	public void noPressThroughTheWallWhileWalking19(GameTestHelper helper) {
		begin(helper, "noPressThroughTheWallWhileWalking19");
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
	public void villagersBecomeBaristasAtAPress03(GameTestHelper helper) {
		begin(helper, "villagersBecomeBaristasAtAPress03");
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
	public void villagersFindAPressOnACounter03(GameTestHelper helper) {
		begin(helper, "villagersFindAPressOnACounter03");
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
	public void thePressStaysAWorkstationWhileItBrews03(GameTestHelper helper) {
		begin(helper, "thePressStaysAWorkstationWhileItBrews03");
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

	@GameTest(maxTicks = 1200, environment = "quality_of_life_test:day")
	public void newBaristaFindsItsPress03(GameTestHelper helper) {
		begin(helper, "newBaristaFindsItsPress03");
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

	@GameTest(maxTicks = 2400, environment = "quality_of_life_test:day")
	public void withoutAPressOnlyThoseWhoTradedStay03(GameTestHelper helper) {
		begin(helper, "withoutAPressOnlyThoseWhoTradedStay03");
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
	public void savedAndLoadedItIsTheSame03(GameTestHelper helper) {
		begin(helper, "savedAndLoadedItIsTheSame03");
		new BaristaTest().savedAndLoadedItIsTheSame(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace00(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace00");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace01(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace01");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace02(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace02");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace03(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace03");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace04(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace04");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace05(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace05");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace06(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace06");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace07(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace07");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace08(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace08");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 60, environment = "quality_of_life_test:alone")
	public void theyDoNotLikePeace09(GameTestHelper helper) {
		begin(helper, "theyDoNotLikePeace09");
		new AngryMushlingTest().theyDoNotLikePeace(helper);
	}

	@GameTest(maxTicks = 100, environment = "quality_of_life_test:peaceful")
	public void bulletsWorkInPeacefulWorlds00(GameTestHelper helper) {
		begin(helper, "bulletsWorkInPeacefulWorlds00");
		new ShulkerBulletTest().bulletsWorkInPeacefulWorlds(helper);
	}

	@GameTest(maxTicks = 100, environment = "quality_of_life_test:peaceful")
	public void bulletsWorkInPeacefulWorlds01(GameTestHelper helper) {
		begin(helper, "bulletsWorkInPeacefulWorlds01");
		new ShulkerBulletTest().bulletsWorkInPeacefulWorlds(helper);
	}

	@GameTest(maxTicks = 100, environment = "quality_of_life_test:peaceful")
	public void bulletsWorkInPeacefulWorlds02(GameTestHelper helper) {
		begin(helper, "bulletsWorkInPeacefulWorlds02");
		new ShulkerBulletTest().bulletsWorkInPeacefulWorlds(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap00(GameTestHelper helper) {
		begin(helper, "theyAreCheap00");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap01(GameTestHelper helper) {
		begin(helper, "theyAreCheap01");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap02(GameTestHelper helper) {
		begin(helper, "theyAreCheap02");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap03(GameTestHelper helper) {
		begin(helper, "theyAreCheap03");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap04(GameTestHelper helper) {
		begin(helper, "theyAreCheap04");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap05(GameTestHelper helper) {
		begin(helper, "theyAreCheap05");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap06(GameTestHelper helper) {
		begin(helper, "theyAreCheap06");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap07(GameTestHelper helper) {
		begin(helper, "theyAreCheap07");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap08(GameTestHelper helper) {
		begin(helper, "theyAreCheap08");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20, environment = "quality_of_life_test:alone")
	public void theyAreCheap09(GameTestHelper helper) {
		begin(helper, "theyAreCheap09");
		new GasTest().theyAreCheap(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump00(GameTestHelper helper) {
		begin(helper, "whoCanNotJump00");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump01(GameTestHelper helper) {
		begin(helper, "whoCanNotJump01");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump02(GameTestHelper helper) {
		begin(helper, "whoCanNotJump02");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump03(GameTestHelper helper) {
		begin(helper, "whoCanNotJump03");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump04(GameTestHelper helper) {
		begin(helper, "whoCanNotJump04");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump05(GameTestHelper helper) {
		begin(helper, "whoCanNotJump05");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump06(GameTestHelper helper) {
		begin(helper, "whoCanNotJump06");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump07(GameTestHelper helper) {
		begin(helper, "whoCanNotJump07");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump08(GameTestHelper helper) {
		begin(helper, "whoCanNotJump08");
		new PurestIronBootsTest().whoCanNotJump(helper);
	}

	@GameTest(maxTicks = 20)
	public void whoCanNotJump09(GameTestHelper helper) {
		begin(helper, "whoCanNotJump09");
		new PurestIronBootsTest().whoCanNotJump(helper);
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

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves00(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves00");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves01(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves01");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves02(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves02");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves03(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves03");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves04(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves04");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves05(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves05");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves06(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves06");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves07(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves07");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves08(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves08");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 200)
	public void saplingsGrowByThemselves09(GameTestHelper helper) {
		begin(helper, "saplingsGrowByThemselves09");
		new CoffeeTreeTest().saplingsGrowByThemselves(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce00(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce00");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce01(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce01");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce02(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce02");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce03(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce03");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce04(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce04");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce05(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce05");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce06(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce06");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce07(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce07");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce08(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce08");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce09(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce09");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce10(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce10");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce11(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce11");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce12(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce12");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce13(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce13");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce14(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce14");
		watch(helper);
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce15(GameTestHelper helper) {
		begin(helper, "aThousandAtOnce15");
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
