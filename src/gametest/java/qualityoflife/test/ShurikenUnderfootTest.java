package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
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
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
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
		golem.damageCooldownTime = 0;
		helper.assertTrue(step(shuriken, golem, 0.1) == 0.0F, "It hurts again at once");
		helper.assertTrue(golem.getLastHurtByMob() == null && golem.getTarget() == null, "It blames somebody");
		helper.assertTrue(golem.getDeltaMovement().horizontalDistance() < 0.01, "It was pushed");
		helper.runAfterDelay(21, () -> {
			golem.damageCooldownTime = 0;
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
		// It would hit the low back of a dog on its way down.
		ObsidianShuriken below = lying(helper, thrower);
		Wolf dog = stand(helper, EntityTypes.WOLF, SPOT);
		dog.tame(thrower);
		helper.assertTrue(step(below, dog, 0.1) == 0.0F, "It hurts pets");
		dog.discard();
		Wolf stranger = stand(helper, EntityTypes.WOLF, SPOT);
		helper.assertTrue(step(below, stranger, 0.1) > 1.0F, "It does not hurt a wolf that belongs to nobody");
		stranger.discard();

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

		// They walk over it, stand on it, sneak beside it, climb beside it, or can't be hurt.
		for (int i = 0; i < 5; i++) {
			player.getInventory().clearContent();
			player.setHealth(player.getMaxHealth());
			player.damageCooldownTime = 0;
			ObsidianShuriken shuriken = lying(helper, player);
			player.setGameMode(i == 4 ? GameType.CREATIVE : GameType.SURVIVAL);
			player.setShiftKeyDown(i == 2);
			player.setPos(helper.absoluteVec(SPOT.add(i >= 2 ? 0.9 : 0.0, 0.0, 0.0)));
			helper.setBlock(BlockPos.containing(SPOT.add(0.9, 0.0, 0.0)), i == 3 ? Blocks.LADDER : Blocks.AIR);
			// The game remembers which block someone is in until they get to another one.
			player.setPos(helper.absoluteVec(SPOT.add(-1.0, 0.0, 0.0)));
			player.setPos(helper.absoluteVec(SPOT.add(i >= 2 ? 0.9 : 0.0, 0.0, 0.0)));
			player.setOnGround(i != 3);
			player.setKnownMovement(new Vec3(i == 1 ? 0.0 : 0.1, 0.0, 0.0));
			shuriken.playerTouch(player);
			float lost = player.getMaxHealth() - player.getHealth();
			helper.assertTrue(lost == (i == 0 ? ObsidianShuriken.STEP_DAMAGE : 0.0F) && shuriken.isRemoved(), "Try " + i + " cost " + lost + " health, and it is " + (shuriken.isRemoved() ? "gone" : "still there"));
			helper.assertTrue(i == 4 || player.getInventory().countItem(Obsidian.SHURIKEN) == 1, "Try " + i + ": there are " + player.getInventory().countItem(Obsidian.SHURIKEN));
		}

		helper.setBlock(BlockPos.containing(SPOT.add(0.9, 0.0, 0.0)), Blocks.AIR);
		player.setPos(helper.absoluteVec(SPOT.add(-1.0, 0.0, 0.0)));
		player.setPos(helper.absoluteVec(SPOT.add(0.9, 0.0, 0.0)));
		// Beside it nothing happens to those who walk.
		player.setGameMode(GameType.SURVIVAL);
		ObsidianShuriken shuriken = lying(helper, player);
		player.setHealth(player.getMaxHealth());
		helper.assertTrue(step(shuriken, player, 0.1) == 0.0F && !shuriken.isRemoved(), "They step on it from the side");
		// Nor to those who jump past it or right over it.
		player.setOnGround(false);
		shuriken.playerTouch(player);
		player.setPos(helper.absoluteVec(SPOT.add(0.9, 0.4, 0.0)));
		shuriken.playerTouch(player);
		helper.assertTrue(!shuriken.isRemoved() && player.getHealth() == player.getMaxHealth(), "They get it in the air");
		shuriken.discard();
		// One step further up they are not on it yet.
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE_SLAB);
		player.setPos(helper.absoluteVec(SPOT));
		ObsidianShuriken stairs = lying(helper, player, new Vec3(4.3, 3.0, 3.5), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(step(stairs, player, 0.1) == 0.0F && !stairs.isRemoved(), "They take it from the step below");
		player.setPos(helper.absoluteVec(new Vec3(4.3, 1.5, 3.5)));
		helper.assertTrue(step(stairs, player, 0.1) == ObsidianShuriken.STEP_DAMAGE && stairs.isRemoved(), "It should hurt on stairs");
		player.setHealth(player.getMaxHealth());
		player.damageCooldownTime = 0;
		// On a ledge beside them they can't step on it, so they take it.
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
		player.getInventory().clearContent();
		player.setPos(helper.absoluteVec(SPOT));
		ObsidianShuriken above = lying(helper, player, new Vec3(4.3, 3.0, 3.5), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(step(above, player, 0.1) == 0.0F && above.isRemoved(), "They can't take it from a ledge");
		// Nor can they reach a higher one without jumping.
		helper.setBlock(new BlockPos(4, 2, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 3, 3), Blocks.STONE);
		ObsidianShuriken high = lying(helper, player, new Vec3(4.3, 5.0, 3.5), new Vec3(0.0, -1.0, 0.0));
		player.setPos(helper.absoluteVec(SPOT.add(0.0, 1.0, 0.0)));
		player.setOnGround(false);
		high.playerTouch(player);
		helper.assertTrue(high.isRemoved() && player.getHealth() == player.getMaxHealth(), "They can't take it from a high ledge");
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
		player.damageCooldownTime = 0;
		helper.assertTrue(step(shuriken, player, 0.1) == 0.0F && !shuriken.isRemoved(), "It hurts twice at once");
		shuriken.discard();
		player.discard();
		helper.succeed();
	}

	/** Nobody gets those from creative mode in survival, but they can be cleared away. */
	@GameTest
	public void creativeOnesCanBeClearedAway(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = AngryMushlingTest.player(helper, SPOT);

		for (boolean sneaks : new boolean[] {false, true}) {
			player.setHealth(player.getMaxHealth());
			player.damageCooldownTime = 0;
			player.setShiftKeyDown(sneaks);
			ObsidianShuriken shuriken = lying(helper, player);
			shuriken.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
			helper.assertTrue(step(shuriken, player, 0.1) == (sneaks ? 0.0F : ObsidianShuriken.STEP_DAMAGE) && shuriken.isRemoved(), "It is still there");
			helper.assertTrue(player.getInventory().countItem(Obsidian.SHURIKEN) == 0, "They got it");
		}

		player.discard();
		helper.succeed();
	}

	/** Whoever dies of it doesn't take it along. */
	@GameTest
	public void itStaysWhereSomeoneDied(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = AngryMushlingTest.player(helper, SPOT);
		ObsidianShuriken shuriken = lying(helper, player);
		player.setHealth(1.0F);
		step(shuriken, player, 0.1);
		helper.assertTrue(!player.isAlive() && !shuriken.isRemoved() && player.getInventory().countItem(Obsidian.SHURIKEN) == 0, "It is gone, or the player still lives");
		shuriken.discard();
		player.discard();
		helper.succeed();
	}

	/** Also one that was saved before they hurt anybody. */
	@GameTest
	public void itStillHurtsAfterLoading(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();

		for (boolean old : new boolean[] {false, true}) {
			ObsidianShuriken saved = lying(helper, null);
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			saved.saveWithoutId(output);
			CompoundTag tag = output.buildResult();
			helper.assertTrue(tag.contains("lies_on_top"), "It is not saved");
			saved.discard();

			if (old) {
				tag.remove("lies_on_top");
			}

			ObsidianShuriken loaded = new ObsidianShuriken(Obsidian.THROWN_SHURIKEN, level);
			loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			loaded.setUUID(java.util.UUID.randomUUID());
			level.addFreshEntity(loaded);
			Mob husk = stand(helper, EntityTypes.HUSK, SPOT);
			helper.assertTrue(step(loaded, husk, 0.1) > 1.0F, "It does not hurt any more" + (old ? ", and it is an old one" : ""));
			husk.discard();
			loaded.discard();
		}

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
