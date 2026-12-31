package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ThorsHammerItem;

/** The hammer pulls its owner up. Players in these tests don't move by themselves, so how high they really get is part of the playthrough. */
public class HammerLeapTest {
	private static final Vec3 PLACE = new Vec3(3.5, 1.0, 3.5);

	private static ServerPlayer leaper(GameTestHelper helper, int charges) {
		ThorsHammerTest.ground(helper);
		return ThorsHammerTest.player(helper, PLACE, ThorsHammerTest.hammer(charges));
	}

	private static int charges(ServerPlayer player) {
		return ThorsHammerItem.slamsIn(player.getInventory().getItem(3));
	}

	/** How much health a fall from this high above down to this spot costs. */
	private static float fall(ServerPlayer player, double from, double to) {
		float before = player.getHealth();
		player.setPos(player.getX(), to, player.getZ());
		player.causeFallDamage(from - to, 1.0F, player.damageSources().fall());
		float lost = before - player.getHealth();
		player.setHealth(player.getMaxHealth());
		player.damageCooldownTime = 0;
		return lost;
	}

	@GameTest
	public void leapIsAsHighAsItSays(GameTestHelper helper) {
		double height = 0.0;
		int ticks = 0;

		for (double speed = HammerLeap.SPEED; speed > 0.0; speed = (speed - 0.08) * 0.98) {
			height += speed;
			ticks++;
		}

		helper.assertTrue(Math.abs(height - HammerLeap.HEIGHT) < 0.3 && ticks == HammerLeap.RISE_TICKS, "It is " + height + " blocks in " + ticks + " ticks");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void pullsUp(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 3);
		double ground = player.getY();
		helper.assertTrue(HammerLeap.tryToLeap(player), "It should work");
		helper.assertTrue(player.getDeltaMovement().y == HammerLeap.SPEED && player.hasAttached(HammerLeap.LEAPING), "The player moves by " + player.getDeltaMovement());
		helper.assertTrue(charges(player) == 2 && player.getMainHandItem().getDamageValue() == 1, "The hammer has " + player.getMainHandItem().getComponentsPatch());
		helper.assertTrue(helper.getEntities(Lightning.HAMMER_BOLT).size() == 1, "There should be lightning");
		helper.assertFalse(HammerLeap.tryToLeap(player) || GroundSlam.tryToSlam(player) || HammerBolt.startCharging(player), "It should need a pause");

		helper.startSequence().thenIdle(HammerLeap.RISE_TICKS + 5).thenExecute(() -> {
			helper.assertFalse(player.hasAttached(HammerLeap.LEAPING), "The player should be at the top");
			helper.assertFalse(ThorsHammerItem.rests(player), "The pause should be over before the player lands");
			// The way back does not hurt, but whatever is below that does.
			helper.assertTrue(player.isIgnoringFallDamageFromCurrentImpulse(), "The game forgot about the leap");
			float lost = fall(player, ground + HammerLeap.HEIGHT, ground);
			helper.assertTrue(lost == 0.0F, "The fall cost " + lost);
		}).thenExecute(() -> {
			helper.assertTrue(HammerLeap.tryToLeap(player) && charges(player) == 1, "The second time did not work");
			float lost = fall(player, ground + HammerLeap.HEIGHT, ground - 10.0);
			helper.assertTrue(lost >= 6.0F && lost <= 8.0F, "The fall into a hole cost " + lost);
			player.discard();
		}).thenSucceed();
	}

	/** Three times, one after the other, each time from the top. */
	@GameTest(maxTicks = 100)
	public void leapsAgainInTheAir(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 3);
		double ground = player.getY();
		var sequence = helper.startSequence();

		for (int i = 0; i < 3; i++) {
			int before = i;
			sequence = sequence.thenExecute(() -> {
				player.setOnGround(before == 0);
				player.setPos(player.getX(), ground + 2.0 * before, player.getZ());
				helper.assertTrue(HammerLeap.tryToLeap(player), "It did not work in the air");
			}).thenIdle(24);
		}

		sequence.thenExecute(() -> {
			helper.assertTrue(charges(player) == 0 && !HammerLeap.tryToLeap(player), "Without a charge it should not work");
			float lost = fall(player, ground + 30.0, ground);
			helper.assertTrue(lost == 0.0F, "The fall cost " + lost);
			player.discard();
		}).thenSucceed();
	}

	/** The leap that breaks the hammer is as high as any other, and its way back does not hurt either. */
	@GameTest(maxTicks = 60)
	public void lastLeapGoesAllTheWay(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 3);
		double ground = player.getY();
		ItemStack hammer = player.getMainHandItem();
		hammer.setDamageValue(hammer.getMaxDamage() - 2);
		helper.assertTrue(HammerLeap.tryToLeap(player), "It should work");
		helper.assertTrue(BrokenItems.isBroken(hammer) && hammer.get(Lightning.CHARGE).left() == 2, "The hammer has " + hammer.getComponentsPatch());

		helper.startSequence().thenIdle(HammerLeap.RISE_TICKS - 7)
				.thenExecute(() -> helper.assertTrue(player.hasAttached(HammerLeap.LEAPING), "The leap ended too early"))
				.thenIdle(12).thenExecute(() -> {
					helper.assertFalse(player.hasAttached(HammerLeap.LEAPING), "The player should be at the top");
					float lost = fall(player, ground + HammerLeap.HEIGHT, ground);
					helper.assertTrue(lost == 0.0F, "The fall cost " + lost);
					helper.assertFalse(HammerLeap.tryToLeap(player), "It leaps although it is broken");
					player.discard();
				}).thenSucceed();
	}

	/** The first tap already lifts the hammer for a ground slam. That must not happen any more, nor cost anything. */
	@GameTest(maxTicks = 60)
	public void secondTapReplacesTheSlam(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 3);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		helper.assertTrue(GroundSlam.tryToSlam(player), "The slam should begin");
		helper.startSequence().thenIdle(3).thenExecute(() -> helper.assertTrue(HammerLeap.tryToLeap(player), "The leap should work"))
				.thenIdle(GroundSlam.WINDUP + 5).thenExecute(() -> {
					helper.assertTrue(charges(player) == 2, "Both together cost " + (3 - charges(player)) + " charges");
					helper.assertTrue(husk.getHealth() == husk.getMaxHealth() && helper.getEntities(Lightning.GROUND_SLAM).isEmpty(), "The hammer hit the ground");
					player.discard();
				}).thenSucceed();
	}

	@GameTest(maxTicks = 40)
	public void staysOnTheGround(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 0);
		helper.assertFalse(HammerLeap.tryToLeap(player), "Without a charge");
		player.getInventory().setItem(3, new ItemStack(Items.TRIDENT));
		helper.assertFalse(HammerLeap.tryToLeap(player), "Without a hammer");
		player.getInventory().setItem(3, ThorsHammerTest.hammer(2));
		BlockPos above = new BlockPos(3, 3, 3);
		helper.setBlock(above, Blocks.STONE);
		helper.assertFalse(HammerLeap.tryToLeap(player), "Right below a ceiling");
		helper.setBlock(above, Blocks.AIR);

		for (Block sticky : List.of(Blocks.COBWEB, Blocks.SWEET_BERRY_BUSH, Blocks.POWDER_SNOW)) {
			helper.setBlock(new BlockPos(3, 1, 3), sticky);
			helper.assertFalse(HammerLeap.tryToLeap(player), "In " + sticky);
		}

		helper.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
		player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 10));
		helper.assertFalse(HammerLeap.tryToLeap(player), "While they are stunned");
		player.removeAllEffects();
		helper.assertTrue(charges(player) == 2 && !player.hasAttached(HammerLeap.LEAPING), "It should not have cost anything");
		helper.assertTrue(HammerLeap.tryToLeap(player), "Now it should work");
		player.discard();
		helper.succeed();
	}

	/** In a low cave the second tap does nothing, and the first one still slams the ground. */
	@GameTest(maxTicks = 60)
	public void slamsBelowALowCeiling(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 3);
		helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		helper.assertTrue(GroundSlam.tryToSlam(player), "The slam should begin");
		helper.startSequence().thenIdle(3).thenExecute(() -> helper.assertFalse(HammerLeap.tryToLeap(player), "There is no room"))
				.thenIdle(GroundSlam.WINDUP + 5).thenExecute(() -> {
					helper.assertTrue(charges(player) == 2, "Both together cost " + (3 - charges(player)) + " charges");
					helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "The hammer did not hit the ground");
					player.discard();
				}).thenSucceed();
	}

	/** The boat of the server is never exactly where the one of the client is, on which they stand. That is not in the way. */
	@GameTest
	public void leapsFromABoat(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 1);
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, PLACE);
		player.setPos(player.getX(), boat.getBoundingBox().maxY - 0.002, player.getZ());
		helper.assertTrue(HammerLeap.tryToLeap(player), "The boat is not above the player");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void getsOffTheHorse(GameTestHelper helper) {
		ServerPlayer player = leaper(helper, 1);
		Mob horse = helper.spawnWithNoFreeWill(EntityTypes.HORSE, new BlockPos(3, 1, 3));
		helper.assertTrue(player.startRiding(horse) && player.isPassenger(), "The player should ride");
		helper.assertTrue(HammerLeap.tryToLeap(player) && !player.isPassenger() && player.getDeltaMovement().y == HammerLeap.SPEED, "The player should leap without the horse");
		player.discard();
		helper.succeed();
	}
}
