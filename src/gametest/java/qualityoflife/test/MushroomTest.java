package qualityoflife.test;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;

public class MushroomTest {
	private static final BlockPos CENTER = new BlockPos(3, 1, 3);

	@GameTest
	public void craftsEverySporeBall(GameTestHelper helper) {
		Map.of(
				MushroomType.WARPED, Items.COPPER_INGOT,
				MushroomType.CRIMSON, Items.GUNPOWDER,
				MushroomType.RED, Items.APPLE,
				MushroomType.BROWN, Items.APPLE
		).forEach((type, other) -> {
			ItemStack result = craft(helper, new ItemStack(Mushrooms.SPORES.get(type)), new ItemStack(other));
			helper.assertTrue(result.is(Mushrooms.SPORE_BALLS.get(type)), "Wrong ball for " + type + ": " + result);
		});
		helper.succeed();
	}

	private static ItemStack craft(GameTestHelper helper, ItemStack... stacks) {
		CraftingInput input = CraftingInput.of(stacks.length, 1, List.of(stacks));
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void aboutOneInTenMushroomsBecomesMushling(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		BlockPos pos = helper.absolutePos(CENTER);
		player.setPos(Vec3.atBottomCenterOf(pos.offset(0, 0, 1)));
		helper.setBlock(CENTER.below(), Blocks.MYCELIUM);

		for (MushroomType type : MushroomType.values()) {
			int mushlings = 0;

			for (int i = 0; i < 300; i++) {
				helper.setBlock(CENTER, type.block);
				player.gameMode.destroyBlock(pos);
				helper.assertBlockPresent(Blocks.AIR, CENTER);
				List<Mushling> found = helper.getEntities(Mushrooms.MUSHLINGS.get(type));
				int items = helper.getEntities(EntityTypes.ITEM).size();
				helper.assertTrue(found.size() + items == 1, type + " gave " + found.size() + " mushlings and " + items + " items");
				mushlings += found.size();
				found.forEach(Mushling::discard);
				helper.getEntities(EntityTypes.ITEM).forEach(net.minecraft.world.entity.Entity::discard);
			}

			helper.assertTrue(mushlings >= 8 && mushlings <= 65, mushlings + " of 300 became mushlings for " + type);
		}

		helper.succeed();
	}

	@GameTest
	public void mushlingsMatchChickensAndDropTheirSpores(GameTestHelper helper) {
		Chicken chicken = helper.spawnWithNoFreeWill(EntityTypes.CHICKEN, new BlockPos(6, 1, 6));

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			helper.assertTrue(mushling.getMaxHealth() == chicken.getMaxHealth(), "Health differs from a chicken");
			helper.assertTrue(mushling.getAttributeValue(Attributes.MOVEMENT_SPEED) == chicken.getAttributeValue(Attributes.MOVEMENT_SPEED), "Speed differs from a chicken");
			mushling.kill(helper.getLevel());
			helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(Mushrooms.SPORES.get(type))).count() == 1, "Should drop its spores");
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 300)
	public void beetrootBreedsTwoOfTheSameMushling(GameTestHelper helper) {
		fillFloor(helper, Blocks.MYCELIUM);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 6.5)));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BEETROOT, 8));

		for (int i = 0; i < 2; i++) {
			Mushling mushling = helper.spawn(Mushrooms.MUSHLINGS.get(MushroomType.RED), new BlockPos(2 + i * 2, 1, 3));
			mushling.mobInteract(player, InteractionHand.MAIN_HAND);
			helper.assertTrue(mushling.isInLove(), "Beetroot should make mushlings breed");
		}

		helper.succeedWhen(() -> helper.assertTrue(
				helper.getEntities(Mushrooms.MUSHLINGS.get(MushroomType.RED)).stream().anyMatch(Mushling::isBaby), "No baby yet"));
	}

	@GameTest
	public void differentMushlingsDoNotBreed(GameTestHelper helper) {
		Mushling red = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(MushroomType.RED), new BlockPos(2, 1, 3));
		Mushling brown = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(MushroomType.BROWN), new BlockPos(4, 1, 3));
		Mushling otherRed = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(MushroomType.RED), new BlockPos(5, 1, 3));
		List.of(red, brown, otherRed).forEach(mushling -> mushling.setInLove(null));
		helper.assertFalse(red.canMate(brown), "Red and brown should not breed");
		helper.assertTrue(red.canMate(otherRed), "Two reds should breed");
		helper.assertTrue(!red.isFood(new ItemStack(Items.WHEAT_SEEDS)), "Only beetroot should work");
		helper.succeed();
	}

	@GameTest
	public void warpMovesMobsSixBlocksAwayButNotTheThrower(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Vec3 start = helper.absoluteVec(new Vec3(0.5, 1.0, 3.5));
		player.setPos(start);
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(1, 1, 3));
		Vec3 before = zombie.position();
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), before, zombie.blockPosition(), player);
		double moved = zombie.position().subtract(before).horizontalDistance();
		helper.assertTrue(Math.abs(moved - 6.0) < 0.1, "Zombie moved " + moved);
		helper.assertTrue(zombie.distanceTo(player) > 6.5F, "Zombie should move away from the thrower");
		helper.assertTrue(player.position().equals(start), "The thrower should not move");
		helper.succeed();
	}

	@GameTest
	public void warpLeavesBossesAlone(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.WARDEN, EntityTypes.ELDER_GUARDIAN, EntityTypes.RAVAGER, EntityTypes.WITHER, EntityTypes.BREEZE)) {
			Mob boss = helper.spawnWithNoFreeWill(type, CENTER);
			Vec3 before = boss.position();
			SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), before, boss.blockPosition(), null);
			helper.assertTrue(boss.position().equals(before), type + " should not be teleported");
			boss.discard();
		}

		helper.assertTrue(EntityTypes.ENDER_DRAGON.builtInRegistryHolder().is(SporeEffects.WARP_IMMUNE), "The dragon should be immune");
		helper.succeed();
	}

	@GameTest
	public void aboutOneInTenDropsAWearableCap(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (MushroomType type : MushroomType.values()) {
			int caps = 0;

			for (int i = 0; i < 200; i++) {
				helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER).kill(helper.getLevel());

				for (ItemEntity item : helper.getEntities(EntityTypes.ITEM)) {
					caps += item.getItem().is(Mushrooms.CAPS.get(type)) ? 1 : 0;
					item.discard();
				}
			}

			helper.assertTrue(caps >= 4 && caps <= 45, caps + " caps from 200 mushlings of " + type);
			helper.assertTrue(player.getEquipmentSlotForItem(new ItemStack(Mushrooms.CAPS.get(type))) == EquipmentSlot.HEAD, "Caps should go on the head");
		}

		helper.succeed();
	}

	@GameTest
	public void warpStopsAtWalls(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (int z = 0; z < 8; z++) {
			for (int y = 1; y < 8; y++) {
				for (int x = 5; x < 8; x++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 3.5)));
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(1, 1, 3));
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), zombie.position(), zombie.blockPosition(), player);
		helper.assertTrue(helper.getLevel().noCollision(zombie), "Zombie should not end up in a wall");
		helper.assertTrue(zombie.distanceTo(player) > 3.0F, "Zombie should still move as far as it can");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void rootsSlowMobs(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (int z = 0; z < 8; z++) {
			helper.setBlock(new BlockPos(2, 1, z), Mushrooms.SLOWING_ROOTS);
		}

		Zombie rooted = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(2, 1, 0));
		Zombie free = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 0));
		Vec3 rootedStart = rooted.position();
		Vec3 freeStart = free.position();
		helper.onEachTick(() -> List.of(rooted, free).forEach(zombie ->
				zombie.move(net.minecraft.world.entity.MoverType.SELF, helper.absoluteVec(new Vec3(0, 0, 0.1)).subtract(helper.absoluteVec(Vec3.ZERO)))));
		helper.runAfterDelay(30, () -> {
			double slow = rooted.position().distanceTo(rootedStart);
			double fast = free.position().distanceTo(freeStart);
			helper.assertTrue(slow < fast * 0.7, "Roots moved " + slow + ", open ground " + fast);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 640)
	public void rootsWitherAfterAWhile(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 1, 3), Mushrooms.SLOWING_ROOTS);
		}

		helper.runAfterDelay(395, () -> {
			for (int x = 0; x < 8; x++) {
				helper.assertBlockPresent(Mushrooms.SLOWING_ROOTS, new BlockPos(x, 1, 3));
			}
		});
		helper.runAfterDelay(610, () -> {
			for (int x = 0; x < 8; x++) {
				helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 3));
			}

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void rootsBreakWithoutGround(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		helper.setBlock(CENTER, Mushrooms.SLOWING_ROOTS);
		helper.assertBlockPresent(Mushrooms.SLOWING_ROOTS, CENTER);
		helper.setBlock(CENTER.below(), Blocks.AIR);
		helper.succeedWhen(() -> helper.assertBlockPresent(Blocks.AIR, CENTER));
	}

	private static void fillFloor(GameTestHelper helper, Block block) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), block);
			}
		}
	}
}
