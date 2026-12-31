package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.obsidian.Obsidian;
import qualityoflife.obsidian.ObsidianShuriken;

/** What happens to those who walk over a shuriken that lies on the ground. */
public class ShurikenUnderfootTest {
	private static final Vec3 SPOT = new Vec3(3.5, 1.0, 3.5);

	private static void floor(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
	}

	/** One that lies on the ground. A quarter of them shatters, so this throws until one doesn't. */
	private static ObsidianShuriken lying(GameTestHelper helper, @Nullable LivingEntity owner, Vec3 from, Vec3 way) {
		for (int i = 0; i < 60; i++) {
			ObsidianShuriken shuriken = new ObsidianShuriken(Obsidian.THROWN_SHURIKEN, helper.getLevel());

			if (owner != null) {
				shuriken.setOwner(owner);
			}

			shuriken.pickup = AbstractArrow.Pickup.ALLOWED;
			shuriken.snapTo(helper.absoluteVec(from));
			shuriken.shoot(way.x, way.y, way.z, 1.0F, 0.0F);
			helper.getLevel().addFreshEntity(shuriken);

			for (int tick = 0; tick < 30 && !shuriken.isRemoved(); tick++) {
				shuriken.tick();
			}

			if (!shuriken.isRemoved()) {
				helper.assertTrue(shuriken.isStuck() && shuriken.shakeTime <= 0, "It still flies");
				return shuriken;
			}
		}

		throw new AssertionError("All of them broke");
	}

	private static ObsidianShuriken lying(GameTestHelper helper, @Nullable LivingEntity owner) {
		return lying(helper, owner, SPOT.add(0.0, 1.0, 0.0), new Vec3(0.0, -1.0, 0.0));
	}

	private static <T extends Mob> T stand(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = helper.spawnWithNoFreeWill(type, BlockPos.containing(pos));
		mob.snapTo(helper.absoluteVec(pos));
		mob.setOnGround(true);
		mob.setOldPosAndRot();
		return mob;
	}

	/** As if it had just made a step, and the shuriken noticed. */
	private static float step(ObsidianShuriken shuriken, LivingEntity walker, double distance) {
		float before = walker.getHealth();
		Vec3 pos = walker.position();
		walker.setOnGround(true);

		if (walker instanceof ServerPlayer player) {
			player.setKnownMovement(new Vec3(distance, 0.0, 0.0));
			shuriken.playerTouch(player);
		} else {
			walker.setOldPosAndRot();
			walker.setPos(pos.add(distance, 0.0, 0.0));
			shuriken.tick();
			walker.setPos(pos);
		}

		return before - walker.getHealth();
	}

	/** Once per second and shuriken, and only while they walk. Nobody gets angry about it. */
	@GameTest(maxTicks = 60)
	public void itHurtsWhoeverWalksOverIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer thrower = AngryMushlingTest.player(helper, new Vec3(0.5, 1.0, 0.5));
		ObsidianShuriken shuriken = lying(helper, thrower);
		Mob golem = stand(helper, EntityTypes.IRON_GOLEM, SPOT);
		helper.assertTrue(step(shuriken, golem, 0.0) == 0.0F, "It hurts who only stands there");
		helper.assertTrue(step(shuriken, golem, 0.1) == ObsidianShuriken.STEP_DAMAGE, "It lost " + (golem.getMaxHealth() - golem.getHealth()));
		golem.setInvulnerableTime(0);
		helper.assertTrue(step(shuriken, golem, 0.1) == 0.0F, "It hurts again at once");
		helper.assertTrue(golem.getLastHurtByMob() == null && golem.getTarget() == null, "It blames somebody");
		helper.assertTrue(golem.getDeltaMovement().horizontalDistance() < 0.01, "It was pushed");
		helper.runAfterDelay(21, () -> {
			golem.setInvulnerableTime(0);
			helper.assertTrue(step(shuriken, golem, 0.1) == ObsidianShuriken.STEP_DAMAGE, "It should hurt again after a second");
			golem.discard();
			// Beside it, above it, and in the air.
			Mob husk = stand(helper, EntityTypes.HUSK, SPOT.add(1.0, 0.0, 0.0));
			ObsidianShuriken fresh = lying(helper, thrower);
			helper.assertTrue(step(fresh, husk, 0.1) == 0.0F, "It hurts from the side");
			husk.setPos(helper.absoluteVec(SPOT.add(0.0, 1.0, 0.0)));
			helper.assertTrue(step(fresh, husk, 0.1) == 0.0F, "It hurts from above");
			shuriken.discard();
			fresh.discard();
			husk.discard();
			thrower.discard();
			helper.succeed();
		});
	}

	/** Friends, pets and bosses are safe, and without the thrower everyone but monsters is. */
	@GameTest
	public void someAreSafe(GameTestHelper helper) {
		floor(helper);
		ServerPlayer thrower = AngryMushlingTest.player(helper, new Vec3(0.5, 1.0, 0.5));
		Wolf dog = stand(helper, EntityTypes.WOLF, SPOT);
		dog.tame(thrower);
		helper.assertTrue(step(lying(helper, thrower), dog, 0.1) == 0.0F, "It hurts pets");
		dog.discard();

		for (EntityType<? extends Mob> type : List.of(EntityTypes.RAVAGER, EntityTypes.WARDEN)) {
			Mob boss = stand(helper, type, SPOT);
			helper.assertTrue(step(lying(helper, thrower), boss, 0.1) == 0.0F, "It hurts " + type);
			boss.discard();
		}

		Mob cow = stand(helper, EntityTypes.COW, SPOT);
		helper.assertTrue(step(lying(helper, null), cow, 0.1) == 0.0F, "It hurts a cow, and nobody threw it");
		cow.discard();
		Mob husk = stand(helper, EntityTypes.HUSK, SPOT);
		helper.assertTrue(step(lying(helper, null), husk, 0.1) > 1.0F, "It does not hurt a husk");
		husk.discard();
		helper.getEntities(Obsidian.THROWN_SHURIKEN).forEach(Entity::discard);
		thrower.discard();
		helper.succeed();
	}

	/** A player who walks gets hurt and has it then, and one who sneaks only gets it. */
	@GameTest
	public void playersPickItUp(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = AngryMushlingTest.player(helper, SPOT);

		// They walk over it, stand on it, sneak beside it, jump beside it, or can't be hurt.
		for (int i = 0; i < 5; i++) {
			player.getInventory().clearContent();
			player.setHealth(player.getMaxHealth());
			player.setInvulnerableTime(0);
			ObsidianShuriken shuriken = lying(helper, player);
			player.setGameMode(i == 4 ? GameType.CREATIVE : GameType.SURVIVAL);
			player.setShiftKeyDown(i == 2);
			player.setPos(helper.absoluteVec(SPOT.add(i >= 2 ? 0.9 : 0.0, 0.0, 0.0)));
			player.setOnGround(i != 3);
			player.setKnownMovement(new Vec3(i == 1 ? 0.0 : 0.1, 0.0, 0.0));
			shuriken.playerTouch(player);
			float lost = player.getMaxHealth() - player.getHealth();
			helper.assertTrue(lost == (i == 0 ? ObsidianShuriken.STEP_DAMAGE : 0.0F) && shuriken.isRemoved(), "Try " + i + " cost " + lost + " health, and it is " + (shuriken.isRemoved() ? "gone" : "still there"));
			helper.assertTrue(i == 4 || player.getInventory().countItem(Obsidian.SHURIKEN) == 1, "Try " + i + ": there are " + player.getInventory().countItem(Obsidian.SHURIKEN));
		}

		// Beside it nothing happens to those who walk.
		player.setGameMode(GameType.SURVIVAL);
		ObsidianShuriken shuriken = lying(helper, player);
		player.setHealth(player.getMaxHealth());
		helper.assertTrue(step(shuriken, player, 0.1) == 0.0F && !shuriken.isRemoved(), "They step on it from the side");
		shuriken.discard();
		// On a ledge beside them they can't step on it, so they take it.
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
		player.getInventory().clearContent();
		player.setPos(helper.absoluteVec(SPOT));
		ObsidianShuriken above = lying(helper, player, new Vec3(4.3, 3.0, 3.5), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(step(above, player, 0.1) == 0.0F && above.isRemoved(), "They can't take it from a ledge");
		player.discard();
		helper.succeed();
	}

	/** Without room for it they step on it again and again, but not more than once per second. */
	@GameTest
	public void fullPocketsLeaveItThere(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = AngryMushlingTest.player(helper, SPOT);

		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			player.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
		}

		ObsidianShuriken shuriken = lying(helper, player);
		player.setHealth(player.getMaxHealth());
		helper.assertTrue(step(shuriken, player, 0.1) == ObsidianShuriken.STEP_DAMAGE && !shuriken.isRemoved(), "It should stay");
		player.setInvulnerableTime(0);
		helper.assertTrue(step(shuriken, player, 0.1) == 0.0F && !shuriken.isRemoved(), "It hurts twice at once");
		shuriken.discard();
		player.discard();
		helper.succeed();
	}

	/** Nobody steps on one that sticks in a wall, and it can be picked up as always. */
	@GameTest
	public void wallsAreNotUnderfoot(GameTestHelper helper) {
		floor(helper);
		helper.setBlock(new BlockPos(3, 1, 4), Blocks.STONE);
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(3.5, 1.0, 3.6));
		ObsidianShuriken shuriken = lying(helper, player, new Vec3(3.5, 1.2, 1.5), new Vec3(0.0, 0.0, 1.0));
		player.setHealth(player.getMaxHealth());
		helper.assertTrue(step(shuriken, player, 0.1) == 0.0F && shuriken.isRemoved(), "It hurt, or was not picked up");
		player.discard();
		helper.succeed();
	}
}
