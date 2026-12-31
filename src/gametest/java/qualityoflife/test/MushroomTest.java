package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.sapling.GrowingPlant;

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

	/** They can't be fed, bred or led around with beetroot, which stays in the hand. */
	@GameTest
	public void beetrootDoesNothing(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 6.5)));
		ItemStack beetroot = new ItemStack(Items.BEETROOT, 8);
		player.setItemInHand(InteractionHand.MAIN_HAND, beetroot);

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			Mushling other = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER.east());
			mushling.mobInteract(player, InteractionHand.MAIN_HAND);
			helper.assertTrue(!mushling.isInLove() && !mushling.isFood(beetroot) && beetroot.getCount() == 8, type + " ate beetroot");
			// Two that were fed just before the update.
			List.of(mushling, other).forEach(one -> one.setInLove(null));
			helper.assertFalse(mushling.canMate(other), type + " should not breed");
			mushling.discard();
			other.discard();
		}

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
	public void aboutOneInTenDropsAWearableCapOrTissue(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (MushroomType type : MushroomType.values()) {
			int caps = 0;
			int tissue = 0;

			for (int i = 0; i < 200; i++) {
				helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER).kill(helper.getLevel());

				for (ItemEntity item : helper.getEntities(EntityTypes.ITEM)) {
					caps += item.getItem().is(Mushrooms.CAPS.get(type)) ? 1 : 0;
					tissue += item.getItem().is(Mushrooms.TISSUE) ? 1 : 0;
					item.discard();
				}
			}

			helper.assertTrue(caps >= 4 && caps <= 45, caps + " caps from 200 mushlings of " + type);
			helper.assertTrue(tissue >= 4 && tissue <= 45, tissue + " pieces of tissue from 200 mushlings of " + type);
			helper.assertTrue(player.getEquipmentSlotForItem(new ItemStack(Mushrooms.CAPS.get(type))) == EquipmentSlot.HEAD, "Caps should go on the head");
		}

		helper.succeed();
	}

	/** Whether there is a cap says nothing about the tissue, so one in a hundred drops both. Nobody has to kill them for that. */
	@GameTest
	public void tissueIsAsRareAsCaps(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int rolls = 10000;

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			LootTable table = level.getServer().reloadableRegistries().getLootTable(mushling.getType().getDefaultLootTable().orElseThrow());
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mushling).withParameter(LootContextParams.ORIGIN, mushling.position())
					.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().fall()).create(LootContextParamSets.ENTITY);
			RandomSource random = RandomSource.create(type.ordinal());
			int caps = 0;
			int tissue = 0;
			int both = 0;

			for (int i = 0; i < rolls; i++) {
				List<ItemStack> drops = table.getRandomItems(params, random);
				boolean hasCap = drops.stream().anyMatch(stack -> stack.is(Mushrooms.CAPS.get(type)));
				boolean hasTissue = drops.stream().anyMatch(stack -> stack.is(Mushrooms.TISSUE));
				helper.assertTrue(drops.stream().allMatch(stack -> stack.getCount() == 1) && drops.size() == 1 + (hasCap ? 1 : 0) + (hasTissue ? 1 : 0), type + " drops " + drops);
				caps += hasCap ? 1 : 0;
				tissue += hasTissue ? 1 : 0;
				both += hasCap && hasTissue ? 1 : 0;
			}

			String counts = type + " dropped " + caps + " caps, " + tissue + " pieces of tissue, and " + both + " times both, of " + rolls;
			helper.assertTrue(Math.abs(caps - rolls / 10) < 150 && Math.abs(tissue - rolls / 10) < 150 && Math.abs(both - rolls / 100) < 50, counts);
			mushling.discard();
		}

		helper.assertTrue(new ItemStack(Mushrooms.TISSUE).getMaxStackSize() == 64, "It should stack");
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

	/** Trees can stand on four blocks, and all of them turn to dirt. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void treesLeaveBuiltFloorsAlone(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// Far above all other tests, because the trees get big.
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		List<BlockPos> built = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(8, 0, 8))) {
			boolean isNatural = (pos.getX() - corner.getX()) % 2 == 0;
			level.setBlockAndUpdate(pos, (isNatural ? Blocks.STONE : pos.getZ() % 2 == 0 ? Blocks.OAK_PLANKS : Blocks.BARREL).defaultBlockState());

			if (!isNatural) {
				built.add(pos.immutable());

				if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
					barrel.setItem(0, new ItemStack(Items.DIAMOND, 7));
				}
			}
		}

		// Something that hides an item.
		BlockPos hidden = corner.offset(4, 0, 4);
		int trees = 0;

		for (int i = 0; i < 40; i++) {
			level.setBlockAndUpdate(hidden, Blocks.SUSPICIOUS_SAND.defaultBlockState());
			SporeEffects.burst(MushroomType.RED, level, Vec3.atBottomCenterOf(corner.offset(4, 1, 4)), corner.offset(4, 1, 4), null);
			GrowingPlant.finishAll();
			helper.assertTrue(level.getBlockState(hidden).is(Blocks.SUSPICIOUS_SAND), "The suspicious sand became " + level.getBlockState(hidden));

			for (BlockPos pos : built) {
				BlockState state = level.getBlockState(pos);
				helper.assertTrue(state.is(Blocks.OAK_PLANKS) || state.is(Blocks.BARREL), "Burst " + i + " made " + state + " out of a built floor");
				helper.assertTrue(!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) || barrel.getItem(0).getCount() == 7, "Burst " + i + " emptied a barrel");
			}

			trees += (int) BlockPos.betweenClosedStream(corner.above(), corner.offset(8, 1, 8)).filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).count();
			clearAbove(level, corner);

			for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(8, 0, 8))) {
				if ((pos.getX() - corner.getX()) % 2 == 0) {
					level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
				}
			}
		}

		BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.removeBlock(pos, false));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0)).forEach(Entity::discard);
		helper.assertTrue(trees > 20, "Only " + trees + " trees grew");
		helper.succeed();
	}

	/** On open ground a red ball still makes giant spruces now and then. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void giantTreesStillGrow(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		int giants = 0;
		int trees = 0;

		for (int i = 0; i < 40; i++) {
			BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
			SporeEffects.burst(MushroomType.RED, level, Vec3.atBottomCenterOf(corner.offset(4, 1, 4)), corner.offset(4, 1, 4), null);
			GrowingPlant.finishAll();

			for (BlockPos pos : BlockPos.betweenClosed(corner.above(), corner.offset(8, 1, 8))) {
				if (level.getBlockState(pos).is(BlockTags.LOGS)) {
					trees++;
					giants += level.getBlockState(pos).is(Blocks.SPRUCE_LOG) && level.getBlockState(pos.east()).is(Blocks.SPRUCE_LOG)
							&& level.getBlockState(pos.south()).is(Blocks.SPRUCE_LOG) && level.getBlockState(pos.east().south()).is(Blocks.SPRUCE_LOG) ? 1 : 0;
				}
			}

			helper.assertTrue(BlockPos.betweenClosedStream(corner.above(), corner.offset(8, 1, 8)).noneMatch(pos -> level.getBlockState(pos).is(BlockTags.SAPLINGS)), "A sapling stayed behind");
			clearAbove(level, corner);
		}

		BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.removeBlock(pos, false));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0)).forEach(Entity::discard);
		System.out.println("MEASURED " + giants + " giant spruces, and " + trees + " logs on the ground from 40 red balls");
		helper.assertTrue(giants > 0 && trees > 40, "Only " + giants + " giants and " + trees + " logs");
		helper.succeed();
	}

	private static void clearAbove(ServerLevel level, BlockPos corner) {
		for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-10, 1, -10), corner.offset(18, 45, 18))) {
			if (!level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
	}

	@GameTest
	public void warpedSporesLeaveRidersAlone(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 spot = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		player.setPos(spot);
		Pig mount = helper.spawnWithNoFreeWill(EntityTypes.PIG, CENTER);
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, CENTER.east());
		helper.assertTrue(player.startRiding(mount), "The player can't ride the pig");
		Vec3 before = player.position();
		Vec3 zombieBefore = zombie.position();
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), spot, helper.absolutePos(CENTER), player);
		helper.assertTrue(player.getVehicle() == mount && player.position().distanceTo(before) < 0.1, "The rider was moved from " + before + " to " + player.position());
		helper.assertTrue(zombie.position().distanceTo(zombieBefore) > 1.0, "The zombie stayed");
		player.stopRiding();
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), spot, helper.absolutePos(CENTER), player);
		helper.assertTrue(mount.position().distanceTo(spot) > 1.0, "Without a rider the pig should be moved");
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void waterWashesRootsAway(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		helper.setBlock(CENTER, Mushrooms.SLOWING_ROOTS);
		helper.setBlock(CENTER.west(), Blocks.WATER);
		helper.runAfterDelay(20, () -> {
			helper.assertBlockPresent(Blocks.WATER, CENTER);
			helper.setBlock(CENTER.west(), Blocks.AIR);
			helper.succeed();
		});
	}

	/** Mods that protect land are often loaded later than this one, and have to be asked first anyway. */
	@GameTest
	public void protectedMushroomsStay(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(CENTER.below(), Blocks.DIRT);
		BlockPos pos = helper.absolutePos(CENTER);
		int[] asked = {0};
		PlayerBlockBreakEvents.BEFORE.register((world, breaker, there, state, blockEntity) -> {
			if (world != level || !there.equals(pos)) {
				return true;
			}

			asked[0]++;
			return false;
		});
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		helper.setBlock(CENTER, Blocks.RED_MUSHROOM);

		for (int i = 1; i <= 200; i++) {
			boolean allowed = PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, level.getBlockState(pos), null);
			helper.assertTrue(!allowed && asked[0] == i && level.getBlockState(pos).is(Blocks.RED_MUSHROOM), "The mushroom turned into a mushling before attempt " + i + " was refused");
		}

		player.discard();
		helper.succeed();
	}
}
