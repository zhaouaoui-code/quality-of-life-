package qualityoflife.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class HoglinRepellentTest {
	@GameTest(maxTicks = 100)
	public void fungusInOffhandRepels(GameTestHelper helper) {
		Hoglin hoglin = setUp(helper, InteractionHand.OFF_HAND, Items.WARPED_FUNGUS);
		helper.succeedWhen(() -> {
			helper.assertTrue(senses(hoglin), "Hoglin should sense the held fungus");
			helper.assertTrue(hoglin.getBrain().hasMemoryValue(MemoryModuleType.PACIFIED), "Hoglin should be pacified");
		});
	}

	@GameTest(maxTicks = 100)
	public void fungusInMainHandDoesNotRepel(GameTestHelper helper) {
		assertNeverRepelled(helper, setUp(helper, InteractionHand.MAIN_HAND, Items.WARPED_FUNGUS));
	}

	@GameTest(maxTicks = 100)
	public void crimsonFungusDoesNotRepel(GameTestHelper helper) {
		assertNeverRepelled(helper, setUp(helper, InteractionHand.OFF_HAND, Items.CRIMSON_FUNGUS));
	}

	private static Hoglin setUp(GameTestHelper helper, InteractionHand hand, Item item) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		player.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		player.setItemInHand(hand, new ItemStack(item));

		Hoglin hoglin = helper.spawn(EntityTypes.HOGLIN, new BlockPos(4, 1, 4));
		hoglin.setImmuneToZombification(true);
		return hoglin;
	}

	private static void assertNeverRepelled(GameTestHelper helper, Hoglin hoglin) {
		helper.onEachTick(() -> helper.assertFalse(senses(hoglin), "Hoglin should not be repelled"));
		helper.runAfterDelay(80, helper::succeed);
	}

	private static boolean senses(Hoglin hoglin) {
		return hoglin.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_REPELLENT);
	}
}
