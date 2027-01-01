package qualityoflife.test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** Only for a single run: tests at the edge of fifty others that keep the server busy. */
public class RepeatTest {
	private static void begin(GameTestHelper helper, String name) {
		System.out.println("REPEAT " + name + " begins at " + helper.absolutePos(BlockPos.ZERO).toShortString());
	}

	private static void work(GameTestHelper helper) {
		helper.onEachTick(() -> {
			long end = System.nanoTime() + 30000;

			while (System.nanoTime() < end) {
				helper.setBlock(3, 2, 3, Blocks.STONE);
				helper.setBlock(3, 2, 3, Blocks.AIR);
			}
		});
		helper.runAfterDelay(1250, helper::succeed);
	}

	/** Which of its chunks don't go on, and since when. */
	private static void watch(GameTestHelper helper, String name) {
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
				System.out.println("REPEAT " + name + " on tick " + helper.getTick() + ": " + lacks);
			}
		});
	}

	@GameTest(maxTicks = 1300)
	public void work00x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite00(GameTestHelper helper) {
		begin(helper, "thermite00");
		watch(helper, "thermite00");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work00x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon00x42(GameTestHelper helper) {
		begin(helper, "dragon00x42");
		new HammerBoltTest().bossesBeside(helper, "dragon00x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x43(GameTestHelper helper) {
		begin(helper, "dragon00x43");
		new HammerBoltTest().bossesBeside(helper, "dragon00x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x44(GameTestHelper helper) {
		begin(helper, "dragon00x44");
		new HammerBoltTest().bossesBeside(helper, "dragon00x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x45(GameTestHelper helper) {
		begin(helper, "dragon00x45");
		new HammerBoltTest().bossesBeside(helper, "dragon00x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x46(GameTestHelper helper) {
		begin(helper, "dragon00x46");
		new HammerBoltTest().bossesBeside(helper, "dragon00x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x47(GameTestHelper helper) {
		begin(helper, "dragon00x47");
		new HammerBoltTest().bossesBeside(helper, "dragon00x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x48(GameTestHelper helper) {
		begin(helper, "dragon00x48");
		new HammerBoltTest().bossesBeside(helper, "dragon00x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon00x49(GameTestHelper helper) {
		begin(helper, "dragon00x49");
		new HammerBoltTest().bossesBeside(helper, "dragon00x49");
	}

	@GameTest(maxTicks = 1300)
	public void work01x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite01(GameTestHelper helper) {
		begin(helper, "thermite01");
		watch(helper, "thermite01");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work01x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon01x42(GameTestHelper helper) {
		begin(helper, "dragon01x42");
		new HammerBoltTest().bossesBeside(helper, "dragon01x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x43(GameTestHelper helper) {
		begin(helper, "dragon01x43");
		new HammerBoltTest().bossesBeside(helper, "dragon01x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x44(GameTestHelper helper) {
		begin(helper, "dragon01x44");
		new HammerBoltTest().bossesBeside(helper, "dragon01x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x45(GameTestHelper helper) {
		begin(helper, "dragon01x45");
		new HammerBoltTest().bossesBeside(helper, "dragon01x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x46(GameTestHelper helper) {
		begin(helper, "dragon01x46");
		new HammerBoltTest().bossesBeside(helper, "dragon01x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x47(GameTestHelper helper) {
		begin(helper, "dragon01x47");
		new HammerBoltTest().bossesBeside(helper, "dragon01x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x48(GameTestHelper helper) {
		begin(helper, "dragon01x48");
		new HammerBoltTest().bossesBeside(helper, "dragon01x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon01x49(GameTestHelper helper) {
		begin(helper, "dragon01x49");
		new HammerBoltTest().bossesBeside(helper, "dragon01x49");
	}

	@GameTest(maxTicks = 1300)
	public void work02x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite02(GameTestHelper helper) {
		begin(helper, "thermite02");
		watch(helper, "thermite02");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work02x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon02x42(GameTestHelper helper) {
		begin(helper, "dragon02x42");
		new HammerBoltTest().bossesBeside(helper, "dragon02x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x43(GameTestHelper helper) {
		begin(helper, "dragon02x43");
		new HammerBoltTest().bossesBeside(helper, "dragon02x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x44(GameTestHelper helper) {
		begin(helper, "dragon02x44");
		new HammerBoltTest().bossesBeside(helper, "dragon02x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x45(GameTestHelper helper) {
		begin(helper, "dragon02x45");
		new HammerBoltTest().bossesBeside(helper, "dragon02x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x46(GameTestHelper helper) {
		begin(helper, "dragon02x46");
		new HammerBoltTest().bossesBeside(helper, "dragon02x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x47(GameTestHelper helper) {
		begin(helper, "dragon02x47");
		new HammerBoltTest().bossesBeside(helper, "dragon02x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x48(GameTestHelper helper) {
		begin(helper, "dragon02x48");
		new HammerBoltTest().bossesBeside(helper, "dragon02x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon02x49(GameTestHelper helper) {
		begin(helper, "dragon02x49");
		new HammerBoltTest().bossesBeside(helper, "dragon02x49");
	}

	@GameTest(maxTicks = 1300)
	public void work03x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite03(GameTestHelper helper) {
		begin(helper, "thermite03");
		watch(helper, "thermite03");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work03x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon03x42(GameTestHelper helper) {
		begin(helper, "dragon03x42");
		new HammerBoltTest().bossesBeside(helper, "dragon03x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x43(GameTestHelper helper) {
		begin(helper, "dragon03x43");
		new HammerBoltTest().bossesBeside(helper, "dragon03x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x44(GameTestHelper helper) {
		begin(helper, "dragon03x44");
		new HammerBoltTest().bossesBeside(helper, "dragon03x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x45(GameTestHelper helper) {
		begin(helper, "dragon03x45");
		new HammerBoltTest().bossesBeside(helper, "dragon03x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x46(GameTestHelper helper) {
		begin(helper, "dragon03x46");
		new HammerBoltTest().bossesBeside(helper, "dragon03x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x47(GameTestHelper helper) {
		begin(helper, "dragon03x47");
		new HammerBoltTest().bossesBeside(helper, "dragon03x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x48(GameTestHelper helper) {
		begin(helper, "dragon03x48");
		new HammerBoltTest().bossesBeside(helper, "dragon03x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon03x49(GameTestHelper helper) {
		begin(helper, "dragon03x49");
		new HammerBoltTest().bossesBeside(helper, "dragon03x49");
	}

	@GameTest(maxTicks = 1300)
	public void work04x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite04(GameTestHelper helper) {
		begin(helper, "thermite04");
		watch(helper, "thermite04");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work04x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon04x42(GameTestHelper helper) {
		begin(helper, "dragon04x42");
		new HammerBoltTest().bossesBeside(helper, "dragon04x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x43(GameTestHelper helper) {
		begin(helper, "dragon04x43");
		new HammerBoltTest().bossesBeside(helper, "dragon04x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x44(GameTestHelper helper) {
		begin(helper, "dragon04x44");
		new HammerBoltTest().bossesBeside(helper, "dragon04x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x45(GameTestHelper helper) {
		begin(helper, "dragon04x45");
		new HammerBoltTest().bossesBeside(helper, "dragon04x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x46(GameTestHelper helper) {
		begin(helper, "dragon04x46");
		new HammerBoltTest().bossesBeside(helper, "dragon04x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x47(GameTestHelper helper) {
		begin(helper, "dragon04x47");
		new HammerBoltTest().bossesBeside(helper, "dragon04x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x48(GameTestHelper helper) {
		begin(helper, "dragon04x48");
		new HammerBoltTest().bossesBeside(helper, "dragon04x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon04x49(GameTestHelper helper) {
		begin(helper, "dragon04x49");
		new HammerBoltTest().bossesBeside(helper, "dragon04x49");
	}

	@GameTest(maxTicks = 1300)
	public void work05x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite05(GameTestHelper helper) {
		begin(helper, "thermite05");
		watch(helper, "thermite05");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work05x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon05x42(GameTestHelper helper) {
		begin(helper, "dragon05x42");
		new HammerBoltTest().bossesBeside(helper, "dragon05x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x43(GameTestHelper helper) {
		begin(helper, "dragon05x43");
		new HammerBoltTest().bossesBeside(helper, "dragon05x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x44(GameTestHelper helper) {
		begin(helper, "dragon05x44");
		new HammerBoltTest().bossesBeside(helper, "dragon05x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x45(GameTestHelper helper) {
		begin(helper, "dragon05x45");
		new HammerBoltTest().bossesBeside(helper, "dragon05x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x46(GameTestHelper helper) {
		begin(helper, "dragon05x46");
		new HammerBoltTest().bossesBeside(helper, "dragon05x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x47(GameTestHelper helper) {
		begin(helper, "dragon05x47");
		new HammerBoltTest().bossesBeside(helper, "dragon05x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x48(GameTestHelper helper) {
		begin(helper, "dragon05x48");
		new HammerBoltTest().bossesBeside(helper, "dragon05x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon05x49(GameTestHelper helper) {
		begin(helper, "dragon05x49");
		new HammerBoltTest().bossesBeside(helper, "dragon05x49");
	}

	@GameTest(maxTicks = 1300)
	public void work06x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite06(GameTestHelper helper) {
		begin(helper, "thermite06");
		watch(helper, "thermite06");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work06x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon06x42(GameTestHelper helper) {
		begin(helper, "dragon06x42");
		new HammerBoltTest().bossesBeside(helper, "dragon06x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x43(GameTestHelper helper) {
		begin(helper, "dragon06x43");
		new HammerBoltTest().bossesBeside(helper, "dragon06x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x44(GameTestHelper helper) {
		begin(helper, "dragon06x44");
		new HammerBoltTest().bossesBeside(helper, "dragon06x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x45(GameTestHelper helper) {
		begin(helper, "dragon06x45");
		new HammerBoltTest().bossesBeside(helper, "dragon06x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x46(GameTestHelper helper) {
		begin(helper, "dragon06x46");
		new HammerBoltTest().bossesBeside(helper, "dragon06x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x47(GameTestHelper helper) {
		begin(helper, "dragon06x47");
		new HammerBoltTest().bossesBeside(helper, "dragon06x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x48(GameTestHelper helper) {
		begin(helper, "dragon06x48");
		new HammerBoltTest().bossesBeside(helper, "dragon06x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon06x49(GameTestHelper helper) {
		begin(helper, "dragon06x49");
		new HammerBoltTest().bossesBeside(helper, "dragon06x49");
	}

	@GameTest(maxTicks = 1300)
	public void work07x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite07(GameTestHelper helper) {
		begin(helper, "thermite07");
		watch(helper, "thermite07");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work07x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon07x42(GameTestHelper helper) {
		begin(helper, "dragon07x42");
		new HammerBoltTest().bossesBeside(helper, "dragon07x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x43(GameTestHelper helper) {
		begin(helper, "dragon07x43");
		new HammerBoltTest().bossesBeside(helper, "dragon07x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x44(GameTestHelper helper) {
		begin(helper, "dragon07x44");
		new HammerBoltTest().bossesBeside(helper, "dragon07x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x45(GameTestHelper helper) {
		begin(helper, "dragon07x45");
		new HammerBoltTest().bossesBeside(helper, "dragon07x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x46(GameTestHelper helper) {
		begin(helper, "dragon07x46");
		new HammerBoltTest().bossesBeside(helper, "dragon07x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x47(GameTestHelper helper) {
		begin(helper, "dragon07x47");
		new HammerBoltTest().bossesBeside(helper, "dragon07x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x48(GameTestHelper helper) {
		begin(helper, "dragon07x48");
		new HammerBoltTest().bossesBeside(helper, "dragon07x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon07x49(GameTestHelper helper) {
		begin(helper, "dragon07x49");
		new HammerBoltTest().bossesBeside(helper, "dragon07x49");
	}

	@GameTest(maxTicks = 1300)
	public void work08x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite08(GameTestHelper helper) {
		begin(helper, "thermite08");
		watch(helper, "thermite08");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work08x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon08x42(GameTestHelper helper) {
		begin(helper, "dragon08x42");
		new HammerBoltTest().bossesBeside(helper, "dragon08x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x43(GameTestHelper helper) {
		begin(helper, "dragon08x43");
		new HammerBoltTest().bossesBeside(helper, "dragon08x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x44(GameTestHelper helper) {
		begin(helper, "dragon08x44");
		new HammerBoltTest().bossesBeside(helper, "dragon08x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x45(GameTestHelper helper) {
		begin(helper, "dragon08x45");
		new HammerBoltTest().bossesBeside(helper, "dragon08x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x46(GameTestHelper helper) {
		begin(helper, "dragon08x46");
		new HammerBoltTest().bossesBeside(helper, "dragon08x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x47(GameTestHelper helper) {
		begin(helper, "dragon08x47");
		new HammerBoltTest().bossesBeside(helper, "dragon08x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x48(GameTestHelper helper) {
		begin(helper, "dragon08x48");
		new HammerBoltTest().bossesBeside(helper, "dragon08x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon08x49(GameTestHelper helper) {
		begin(helper, "dragon08x49");
		new HammerBoltTest().bossesBeside(helper, "dragon08x49");
	}

	@GameTest(maxTicks = 1300)
	public void work09x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite09(GameTestHelper helper) {
		begin(helper, "thermite09");
		watch(helper, "thermite09");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work09x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon09x42(GameTestHelper helper) {
		begin(helper, "dragon09x42");
		new HammerBoltTest().bossesBeside(helper, "dragon09x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x43(GameTestHelper helper) {
		begin(helper, "dragon09x43");
		new HammerBoltTest().bossesBeside(helper, "dragon09x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x44(GameTestHelper helper) {
		begin(helper, "dragon09x44");
		new HammerBoltTest().bossesBeside(helper, "dragon09x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x45(GameTestHelper helper) {
		begin(helper, "dragon09x45");
		new HammerBoltTest().bossesBeside(helper, "dragon09x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x46(GameTestHelper helper) {
		begin(helper, "dragon09x46");
		new HammerBoltTest().bossesBeside(helper, "dragon09x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x47(GameTestHelper helper) {
		begin(helper, "dragon09x47");
		new HammerBoltTest().bossesBeside(helper, "dragon09x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x48(GameTestHelper helper) {
		begin(helper, "dragon09x48");
		new HammerBoltTest().bossesBeside(helper, "dragon09x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon09x49(GameTestHelper helper) {
		begin(helper, "dragon09x49");
		new HammerBoltTest().bossesBeside(helper, "dragon09x49");
	}

	@GameTest(maxTicks = 1300)
	public void work10x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite10(GameTestHelper helper) {
		begin(helper, "thermite10");
		watch(helper, "thermite10");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work10x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon10x42(GameTestHelper helper) {
		begin(helper, "dragon10x42");
		new HammerBoltTest().bossesBeside(helper, "dragon10x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x43(GameTestHelper helper) {
		begin(helper, "dragon10x43");
		new HammerBoltTest().bossesBeside(helper, "dragon10x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x44(GameTestHelper helper) {
		begin(helper, "dragon10x44");
		new HammerBoltTest().bossesBeside(helper, "dragon10x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x45(GameTestHelper helper) {
		begin(helper, "dragon10x45");
		new HammerBoltTest().bossesBeside(helper, "dragon10x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x46(GameTestHelper helper) {
		begin(helper, "dragon10x46");
		new HammerBoltTest().bossesBeside(helper, "dragon10x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x47(GameTestHelper helper) {
		begin(helper, "dragon10x47");
		new HammerBoltTest().bossesBeside(helper, "dragon10x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x48(GameTestHelper helper) {
		begin(helper, "dragon10x48");
		new HammerBoltTest().bossesBeside(helper, "dragon10x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon10x49(GameTestHelper helper) {
		begin(helper, "dragon10x49");
		new HammerBoltTest().bossesBeside(helper, "dragon10x49");
	}

	@GameTest(maxTicks = 1300)
	public void work11x00(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x01(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x02(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x03(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x04(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x05(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x06(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1200)
	public void thermite11(GameTestHelper helper) {
		begin(helper, "thermite11");
		watch(helper, "thermite11");
		new ThermiteTest().aThousandAtOnce(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x08(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x09(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x10(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x11(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x12(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x13(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x14(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x15(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x16(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x17(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x18(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x19(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x20(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x21(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x22(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x23(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x24(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x25(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x26(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x27(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x28(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x29(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x30(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x31(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x32(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x33(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x34(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x35(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x36(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x37(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x38(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x39(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x40(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 1300)
	public void work11x41(GameTestHelper helper) {
		work(helper);
	}

	@GameTest(maxTicks = 300)
	public void dragon11x42(GameTestHelper helper) {
		begin(helper, "dragon11x42");
		new HammerBoltTest().bossesBeside(helper, "dragon11x42");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x43(GameTestHelper helper) {
		begin(helper, "dragon11x43");
		new HammerBoltTest().bossesBeside(helper, "dragon11x43");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x44(GameTestHelper helper) {
		begin(helper, "dragon11x44");
		new HammerBoltTest().bossesBeside(helper, "dragon11x44");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x45(GameTestHelper helper) {
		begin(helper, "dragon11x45");
		new HammerBoltTest().bossesBeside(helper, "dragon11x45");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x46(GameTestHelper helper) {
		begin(helper, "dragon11x46");
		new HammerBoltTest().bossesBeside(helper, "dragon11x46");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x47(GameTestHelper helper) {
		begin(helper, "dragon11x47");
		new HammerBoltTest().bossesBeside(helper, "dragon11x47");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x48(GameTestHelper helper) {
		begin(helper, "dragon11x48");
		new HammerBoltTest().bossesBeside(helper, "dragon11x48");
	}

	@GameTest(maxTicks = 300)
	public void dragon11x49(GameTestHelper helper) {
		begin(helper, "dragon11x49");
		new HammerBoltTest().bossesBeside(helper, "dragon11x49");
	}
}
