package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.GunpowderFuseBlock;
import qualityoflife.ferrite.BurningThermiteBlock;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.ThermiteBlock;

/** What lights thermite and what doesn't, how the fire goes on, and what becomes of it. */
public class ThermiteTest {
	private static final int STEP = BurningThermiteBlock.STEP;
	private static final int DURATION = BurningThermiteBlock.DURATION;
	/** What the last burning gunpowder needs until it has lit what is beside it. */
	private static final int FUSE = GunpowderFuseBlock.STEP;
	private static final BlockPos MIDDLE = new BlockPos(3, 2, 3);

	/** With walls, so that no lava gets out to the other tests. */
	private static void room(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.STONE : Blocks.AIR);
		});
	}

	/** Empties the room, or the lava would still flow while other tests run. */
	private static void end(GameTestHelper helper) {
		room(helper);
		everybody(helper, Entity.class).stream().filter(entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
		helper.succeed();
	}

	private static <T extends Entity> List<T> everybody(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(4.5));
	}

	private static void pour(GameTestHelper helper, BlockPos place) {
		BlockPos pos = helper.absolutePos(place);
		helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(Dynamite.GUNPOWDER_FUSE.defaultBlockState(), helper.getLevel(), pos));
	}

	private static void ignite(GameTestHelper helper, BlockPos pos) {
		helper.assertTrue(GunpowderFuseBlock.ignite(helper.getLevel(), helper.absolutePos(pos)), "The gunpowder can't be lit at " + pos);
	}

	private static boolean burns(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos).is(Ferrite.BURNING_THERMITE);
	}

	private static boolean isSource(GameTestHelper helper, BlockPos pos) {
		BlockState state = helper.getBlockState(pos);
		return state.is(Blocks.LAVA) && state.getValue(LiquidBlock.LEVEL) == 0;
	}

	private static InteractionResult click(GameTestHelper helper, ServerPlayer player, BlockPos pos, Direction side) {
		BlockPos real = helper.absolutePos(pos);
		return player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(real).relative(side, 0.5), side, real, false));
	}

	// What lights it

	/** Beside it, above it and below it. Each room burns only once. */
	private static void gunpowder(GameTestHelper helper, BlockPos powder) {
		room(helper);
		helper.setBlock(powder.below(), powder.below().equals(MIDDLE) ? Ferrite.THERMITE : Blocks.STONE);
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		pour(helper, powder);
		ignite(helper, powder);
		helper.runAfterDelay(1, () -> helper.assertTrue(!burns(helper, MIDDLE), "It burns before the gunpowder has burned to it"));
		helper.runAfterDelay(FUSE + 1, () -> {
			helper.assertTrue(burns(helper, MIDDLE) && helper.getBlockState(MIDDLE).getLightEmission() == 15, "It is " + helper.getBlockState(MIDDLE));
			helper.assertTrue(helper.getBlockState(powder).is(Dynamite.GUNPOWDER_FUSE), "The gunpowder is gone at once");
		});
		helper.runAfterDelay(FUSE + DURATION - 1, () -> helper.assertTrue(burns(helper, MIDDLE), "After " + (DURATION - 1) + " ticks it is " + helper.getBlockState(MIDDLE)));
		helper.runAfterDelay(FUSE + DURATION + 1, () -> {
			helper.assertTrue(isSource(helper, MIDDLE), "In the end it is " + helper.getBlockState(MIDDLE));
			helper.assertTrue(!helper.getBlockState(powder).is(Dynamite.GUNPOWDER_FUSE), "There is still gunpowder");
			end(helper);
		});
	}

	@GameTest(maxTicks = 80)
	public void gunpowderBesideIt(GameTestHelper helper) {
		gunpowder(helper, MIDDLE.west());
	}

	@GameTest(maxTicks = 80)
	public void gunpowderOnIt(GameTestHelper helper) {
		gunpowder(helper, MIDDLE.above());
	}

	@GameTest(maxTicks = 80)
	public void gunpowderBelowIt(GameTestHelper helper) {
		gunpowder(helper, MIDDLE.below());
	}

	/** One block after the other, from both ends of a row at once. */
	@GameTest(maxTicks = 120)
	public void theFireGoesOn(GameTestHelper helper) {
		room(helper);
		List<BlockPos> row = IntStream.rangeClosed(1, 6).mapToObj(x -> new BlockPos(x, 1, 3)).toList();
		row.forEach(pos -> helper.setBlock(pos, Ferrite.THERMITE));
		BlockPos corner = new BlockPos(1, 2, 4);
		helper.setBlock(corner, Ferrite.THERMITE);
		pour(helper, new BlockPos(1, 1, 2));
		pour(helper, new BlockPos(6, 1, 2));
		ignite(helper, new BlockPos(1, 1, 2));
		ignite(helper, new BlockPos(6, 1, 2));

		for (int i = 0; i < 3; i++) {
			int place = i;
			helper.runAfterDelay(FUSE + STEP * i + 1, () -> {
				helper.assertTrue(burns(helper, row.get(place)) && burns(helper, row.get(5 - place)), "It should burn " + place + " blocks away from the ends");
				helper.assertTrue(place == 2 || !burns(helper, row.get(place + 1)) && !burns(helper, row.get(4 - place)), "The fire is too fast");
			});
			helper.runAfterDelay(FUSE + STEP * i + DURATION + 1, () -> helper.assertTrue(isSource(helper, row.get(place)) && isSource(helper, row.get(5 - place)), "There should be lava " + place + " blocks away from the ends"));
		}

		helper.runAfterDelay(FUSE + 2 * STEP + DURATION + 2, () -> {
			// Only the lava that flows there may have lit it, and not the fire next to its edge.
			helper.assertTrue(!isSource(helper, corner), "The fire went around a corner");
			end(helper);
		});
	}

	@GameTest(maxTicks = 80)
	public void lavaLightsIt(GameTestHelper helper) {
		room(helper);
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		helper.setBlock(MIDDLE.west(), Blocks.LAVA);
		helper.assertTrue(burns(helper, MIDDLE), "Lava beside it does not light it at once");
		helper.setBlock(MIDDLE.above(3), Blocks.LAVA);
		helper.setBlock(MIDDLE.above(2), Ferrite.THERMITE);
		helper.assertTrue(burns(helper, MIDDLE.above(2)), "It can be put below lava");
		helper.runAfterDelay(DURATION + 1, () -> {
			helper.assertTrue(isSource(helper, MIDDLE) && isSource(helper, MIDDLE.above(2)), "It is no lava");
			end(helper);
		});
	}

	@GameTest(maxTicks = 160)
	public void flowingLavaLightsIt(GameTestHelper helper) {
		room(helper);
		// It has to run three blocks.
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.LAVA);
		BlockPos place = new BlockPos(5, 1, 1);
		BlockPos.betweenClosed(1, 1, 2, 6, 2, 2).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		helper.setBlock(place, Ferrite.THERMITE);
		helper.assertTrue(!burns(helper, place), "It burns already");
		helper.succeedWhen(() -> {
			helper.assertTrue(burns(helper, place) && !isSource(helper, place.west()) && helper.getBlockState(place.west()).is(Blocks.LAVA), "Before it there is " + helper.getBlockState(place.west()) + ", and it is " + helper.getBlockState(place));
			room(helper);
		});
	}

	/** The lava that it becomes lights what the fire has not reached. */
	@GameTest(maxTicks = 200)
	public void itsOwnLavaLightsMore(GameTestHelper helper) {
		room(helper);
		BlockPos below = new BlockPos(5, 1, 3);
		helper.setBlock(below, Ferrite.THERMITE);
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		helper.assertTrue(ThermiteBlock.light(helper.getLevel(), helper.absolutePos(MIDDLE)), "It can't be lit");
		helper.assertTrue(!ThermiteBlock.light(helper.getLevel(), helper.absolutePos(MIDDLE)), "It was lit twice");
		helper.runAfterDelay(DURATION - 1, () -> helper.assertTrue(helper.getBlockState(below).is(Ferrite.THERMITE), "Something else lit it"));
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(isSource(helper, below), "It is " + helper.getBlockState(below))).thenExecute(() -> end(helper));
	}

	@GameTest(maxTicks = 80)
	public void bucketsAndDispensersLightIt(GameTestHelper helper) {
		room(helper);
		BlockPos first = new BlockPos(2, 1, 2);
		BlockPos second = new BlockPos(5, 1, 5);
		helper.setBlock(first, Ferrite.THERMITE);
		helper.setBlock(second, Ferrite.THERMITE);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 4.5), new ItemStack(Items.LAVA_BUCKET));
		player.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(2.5, 1.0, 3.3)));
		player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
		helper.assertTrue(player.getMainHandItem().is(Items.BUCKET) && burns(helper, first), "The player holds " + player.getMainHandItem() + ", and it is " + helper.getBlockState(first));
		player.discard();

		BlockPos dispenser = new BlockPos(5, 1, 2);
		helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH));
		helper.setBlock(new BlockPos(5, 1, 4), Ferrite.THERMITE);
		helper.getBlockEntity(dispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.LAVA_BUCKET));
		helper.setBlock(dispenser.above(), Blocks.REDSTONE_BLOCK);
		helper.runAfterDelay(8, () -> helper.assertTrue(burns(helper, new BlockPos(5, 1, 4)), "The dispenser did not light it"));
		helper.runAfterDelay(8 + STEP, () -> {
			helper.assertTrue(burns(helper, second), "The next one does not burn");
			end(helper);
		});
	}

	// What doesn't

	@GameTest(maxTicks = 60)
	public void nothingElseLightsIt(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		helper.setBlock(MIDDLE.below(), Blocks.NETHERRACK);
		helper.setBlock(MIDDLE.west().below(), Blocks.NETHERRACK);
		helper.setBlock(MIDDLE.west(), Blocks.FIRE);
		helper.setBlock(MIDDLE.east(), Blocks.MAGMA_BLOCK);
		helper.setBlock(MIDDLE.north(), Blocks.CAMPFIRE);
		helper.setBlock(MIDDLE.south(), Blocks.TORCH);

		for (Item item : List.of(Items.FLINT_AND_STEEL, Items.FIRE_CHARGE)) {
			ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, 3.0, 3.5), new ItemStack(item));
			InteractionResult result = click(helper, player, MIDDLE, Direction.UP);
			helper.assertTrue(result.consumesAction() && helper.getBlockState(MIDDLE.above()).isAir(), "With " + item + " it was " + result + ", and above it is " + helper.getBlockState(MIDDLE.above()));
			helper.assertTrue(player.getMainHandItem().getCount() == 1 && player.getMainHandItem().getDamageValue() == 0, "It used up " + player.getMainHandItem());
			player.discard();
		}

		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.COMMAND);
		bolt.snapTo(helper.absoluteVec(new Vec3(3.5, 3.0, 3.5)));
		level.addFreshEntity(bolt);
		Arrow arrow = new Arrow(level, helper.absoluteVec(new Vec3(3.5, 5.0, 3.5)).x, helper.absoluteVec(new Vec3(3.5, 5.0, 3.5)).y, helper.absoluteVec(new Vec3(3.5, 5.0, 3.5)).z, new ItemStack(Items.ARROW), null);
		arrow.igniteForSeconds(10.0F);
		arrow.setDeltaMovement(0.0, -1.0, 0.0);
		level.addFreshEntity(arrow);
		helper.runAfterDelay(40, () -> {
			helper.assertBlockPresent(Ferrite.THERMITE, MIDDLE);
			end(helper);
		});
	}

	/** It breaks like stone. */
	@GameTest(maxTicks = 40)
	public void explosionsDoNotLightIt(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			if (helper.getBlockState(pos).is(Blocks.STONE)) {
				helper.setBlock(pos.immutable(), Blocks.BEDROCK);
			}
		});
		BlockPos.betweenClosed(1, 1, 1, 6, 1, 6).forEach(pos -> helper.setBlock(pos.immutable(), Ferrite.THERMITE));
		Vec3 spot = helper.absoluteVec(new Vec3(3.5, 2.5, 3.5));
		helper.getLevel().explode(null, spot.x, spot.y, spot.z, 4.0F, true, Level.ExplosionInteraction.TNT);
		helper.runAfterDelay(20, () -> {
			long left = BlockPos.betweenClosedStream(1, 1, 1, 6, 1, 6).filter(pos -> helper.getBlockState(pos).is(Ferrite.THERMITE)).count();
			long burning = BlockPos.betweenClosedStream(1, 1, 1, 6, 6, 6).filter(pos -> burns(helper, pos) || helper.getBlockState(pos).is(Blocks.LAVA)).count();
			helper.assertTrue(left < 36 && burning == 0, left + " of 36 are left, and " + burning + " burn");
			helper.assertTrue(everybody(helper, ItemEntity.class).stream().allMatch(item -> item.getItem().is(Ferrite.THERMITE.asItem())), "It dropped " + everybody(helper, ItemEntity.class));
			end(helper);
		});
	}

	// While it burns

	@GameTest(maxTicks = 80)
	public void nobodyStopsIt(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		BlockPos piston = MIDDLE.north();
		helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.SOUTH));
		ThermiteBlock.light(level, helper.absolutePos(MIDDLE));
		helper.setBlock(piston.above(), Blocks.REDSTONE_BLOCK);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 3.5), new ItemStack(Items.NETHERITE_PICKAXE));
		BlockState burning = helper.getBlockState(MIDDLE);
		helper.assertTrue(burning.getDestroyProgress(player, level, helper.absolutePos(MIDDLE)) == 0.0F, "It can be mined");
		helper.assertTrue(Block.getDrops(burning, level, helper.absolutePos(MIDDLE), null, player, player.getMainHandItem()).isEmpty(), "It drops something");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
		click(helper, player, MIDDLE, Direction.UP);
		helper.assertTrue(burns(helper, MIDDLE), "Water put it out");
		helper.setBlock(MIDDLE.above(), Blocks.AIR);
		player.discard();
		Vec3 spot = helper.absoluteVec(new Vec3(4.9, 2.5, 3.5));
		level.explode(null, spot.x, spot.y, spot.z, 3.0F, false, Level.ExplosionInteraction.TNT);
		helper.runAfterDelay(6, () -> helper.assertTrue(burns(helper, MIDDLE), "It is " + helper.getBlockState(MIDDLE)));
		helper.runAfterDelay(DURATION + 1, () -> {
			helper.assertTrue(helper.getBlockState(MIDDLE).is(Blocks.LAVA) || helper.getBlockState(MIDDLE).is(Blocks.OBSIDIAN), "In the end it is " + helper.getBlockState(MIDDLE));
			end(helper);
		});
	}

	/** Water makes obsidian of the lava, as always. */
	@GameTest(maxTicks = 120)
	public void underWater(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(1, 1, 1, 6, 4, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		List<BlockPos> row = IntStream.rangeClosed(2, 5).mapToObj(x -> new BlockPos(x, 2, 3)).toList();
		row.forEach(pos -> helper.setBlock(pos, Ferrite.THERMITE));
		ThermiteBlock.light(helper.getLevel(), helper.absolutePos(row.getFirst()));
		helper.runAfterDelay(3 * STEP + 1, () -> helper.assertTrue(row.stream().allMatch(pos -> burns(helper, pos)), "It does not burn under water"));
		helper.runAfterDelay(3 * STEP + DURATION + 5, () -> {
			helper.assertTrue(row.stream().allMatch(pos -> helper.getBlockState(pos).is(Blocks.OBSIDIAN)), "It became " + row.stream().map(helper::getBlockState).toList());
			end(helper);
		});
	}

	@GameTest(maxTicks = 60)
	public void itHurts(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(1, 1, 1, 6, 1, 6).forEach(pos -> helper.setBlock(pos.immutable(), Ferrite.THERMITE));
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, 2.0, 3.5), ItemStack.EMPTY);
		Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(2, 2, 2));
		Mob blaze = helper.spawnWithNoFreeWill(EntityTypes.BLAZE, new BlockPos(5, 2, 5));
		ItemEntity item = new ItemEntity(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 2.1, 5.5)).x, helper.absoluteVec(Vec3.ZERO.add(0.0, 2.1, 0.0)).y, helper.absoluteVec(new Vec3(2.5, 2.1, 5.5)).z, new ItemStack(Items.IRON_INGOT));
		item.setDeltaMovement(Vec3.ZERO);
		helper.getLevel().addFreshEntity(item);
		float[] health = {player.getHealth(), pig.getHealth(), blaze.getHealth()};
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(player.getHealth() == health[0] && pig.getHealth() == health[1] && !pig.isOnFire(), "It hurts before it burns");
			BlockPos.betweenClosed(1, 1, 1, 6, 1, 6).forEach(pos -> ThermiteBlock.light(helper.getLevel(), helper.absolutePos(pos.immutable())));
		});
		helper.runAfterDelay(13, () -> {
			// Nobody moves this player, so the block is told that they stand on it.
			BlockPos below = helper.absolutePos(new BlockPos(3, 1, 3));
			Ferrite.BURNING_THERMITE.stepOn(helper.getLevel(), below, helper.getLevel().getBlockState(below), player);
			helper.assertTrue(health[0] - player.getHealth() == 2.0F && player.getRemainingFireTicks() > 40 && player.getRemainingFireTicks() <= 60, "The player lost " + (health[0] - player.getHealth()) + " and burns for " + player.getRemainingFireTicks());
			helper.assertTrue(health[1] - pig.getHealth() == 2.0F && pig.isOnFire(), "The pig lost " + (health[1] - pig.getHealth()));
			helper.assertTrue(blaze.getHealth() == health[2], "The blaze lost " + (health[2] - blaze.getHealth()));
			helper.assertTrue(item.isAlive(), "The item is gone");
			player.discard();
			pig.discard();
			blaze.discard();
			item.discard();
			end(helper);
		});
	}

	/** Only what touches it is hurt, also from the side. */
	@GameTest(maxTicks = 40)
	public void itHurtsFromTheSide(GameTestHelper helper) {
		room(helper);
		Mob near = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(2, 1, 3));
		near.snapTo(helper.absoluteVec(new Vec3(2.56, 1.0, 3.5)));
		Mob far = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 1, 5));
		helper.setBlock(new BlockPos(3, 1, 3), Ferrite.THERMITE);
		ThermiteBlock.light(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)));
		helper.runAfterDelay(15, () -> {
			helper.assertTrue(near.getHealth() < near.getMaxHealth() && far.getHealth() == far.getMaxHealth(), "The near one has " + near.getHealth() + " and the far one " + far.getHealth());
			near.discard();
			far.discard();
			end(helper);
		});
	}

	@GameTest(maxTicks = 80)
	public void tntBesideIt(GameTestHelper helper) {
		room(helper);
		helper.setBlock(MIDDLE, Ferrite.THERMITE);
		helper.setBlock(MIDDLE.below(), Blocks.TNT);
		helper.setBlock(MIDDLE.east(2), Blocks.TNT);
		pour(helper, MIDDLE.above());
		ignite(helper, MIDDLE.above());
		helper.runAfterDelay(FUSE + DURATION, () -> {
			helper.assertTrue(everybody(helper, PrimedTnt.class).isEmpty() && helper.getBlockState(MIDDLE.below()).is(Blocks.TNT), "It lit the TNT");
			helper.assertTrue(isSource(helper, MIDDLE), "It is " + helper.getBlockState(MIDDLE));
			end(helper);
		});
	}

	/** Without anybody who lit it, and both blocks. */
	@GameTest(maxTicks = 120)
	public void commands(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		var source = level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
		BlockPos one = helper.absolutePos(new BlockPos(2, 1, 2));
		BlockPos other = helper.absolutePos(new BlockPos(5, 1, 5));
		level.getServer().getCommands().performPrefixedCommand(source, "setblock " + one.getX() + " " + one.getY() + " " + one.getZ() + " quality_of_life:burning_thermite");
		level.getServer().getCommands().performPrefixedCommand(source, "fill " + other.getX() + " " + other.getY() + " " + other.getZ() + " " + other.getX() + " " + (other.getY() + 1) + " " + other.getZ() + " quality_of_life:thermite");
		helper.assertTrue(burns(helper, new BlockPos(2, 1, 2)) && helper.getBlockState(new BlockPos(5, 2, 5)).is(Ferrite.THERMITE), "The commands did nothing");
		helper.runAfterDelay(DURATION + 1, () -> {
			helper.assertTrue(isSource(helper, new BlockPos(2, 1, 2)), "It is " + helper.getBlockState(new BlockPos(2, 1, 2)));
			end(helper);
		});
	}

	// Everywhere

	@GameTest(maxTicks = 120)
	public void inEveryDimension(GameTestHelper helper) {
		List<ServerLevel> levels = new ArrayList<>();
		helper.getLevel().getServer().getAllLevels().forEach(levels::add);
		BlockPos place = new BlockPos(8, 100, 8);
		levels.forEach(level -> {
			level.setChunkForced(0, 0, true);
			level.getChunk(place);
			BlockPos.betweenClosed(place.offset(-2, -1, -2), place.offset(4, 3, 2)).forEach(pos -> level.setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS));
			IntStream.range(0, 3).forEach(x -> level.setBlockAndUpdate(place.offset(x, 0, 0), Ferrite.THERMITE.defaultBlockState()));
			level.setBlockAndUpdate(place.above(), Dynamite.GUNPOWDER_FUSE.defaultBlockState());
			helper.assertTrue(GunpowderFuseBlock.ignite(level, place.above()), "No fire in " + level.dimension());
		});
		helper.startSequence().thenWaitUntil(() -> levels.forEach(level -> IntStream.range(0, 3).forEach(x -> helper.assertTrue(level.getBlockState(place.offset(x, 0, 0)).is(Blocks.LAVA),
				"In " + level.dimension().identifier() + " it is " + level.getBlockState(place.offset(x, 0, 0)))))).thenExecute(() -> levels.forEach(level -> {
			BlockPos.betweenClosed(place.offset(-2, -1, -2), place.offset(4, 3, 2)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
			level.setChunkForced(0, 0, false);
		})).thenSucceed();
	}

	/** A thousand of them, far above the other tests: a long way with turns through several chunks, and a big heap at its end. */
	@GameTest(maxTicks = 1200)
	public void aThousandAtOnce(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(60);
		BlockPos end = corner.offset(40, 12, 12);
		// It reaches further than the land around a test that the game keeps going.
		List<ChunkPos> chunks = ChunkPos.rangeClosed(ChunkPos.containing(corner), ChunkPos.containing(end)).toList();
		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		List<BlockPos> thermite = new ArrayList<>();
		BlockPos.betweenClosed(corner, end).forEach(pos -> {
			boolean isHeap = pos.getX() - corner.getX() >= 30 && pos.getX() < end.getX() && pos.getY() > corner.getY() && pos.getY() < end.getY() && pos.getZ() > corner.getZ() && pos.getZ() < end.getZ();
			boolean isRow = pos.getX() > corner.getX() && pos.getX() < corner.getX() + 30 && pos.getY() == corner.getY() + 5 && pos.getZ() == corner.getZ() + 5;
			level.setBlock(pos, (isHeap || isRow ? Ferrite.THERMITE : Blocks.BARRIER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

			if (isHeap || isRow) {
				thermite.add(pos.immutable());
			}
		});
		BlockPos first = corner.offset(1, 5, 5);
		helper.assertTrue(thermite.size() > 1000 && thermite.contains(first), "There are only " + thermite.size());
		ThermiteBlock.light(level, first);
		long start = level.getGameTime();
		long[] worst = {0, System.nanoTime(), 0};
		helper.onEachTick(() -> {
			long now = System.nanoTime();
			worst[0] = Math.max(worst[0], now - worst[1]);
			worst[1] = now;
			worst[2] = Math.max(worst[2], thermite.stream().filter(pos -> level.getBlockState(pos).is(Ferrite.BURNING_THERMITE)).count());
		});
		helper.startSequence().thenWaitUntil(() -> {
			long left = thermite.stream().filter(pos -> !level.getFluidState(pos).isSource()).count();
			helper.assertTrue(left == 0, left + " are left");
		}).thenExecute(() -> {
			System.out.println("PLAYTHROUGH measured: " + thermite.size() + " blocks of thermite were lava after " + (level.getGameTime() - start) + " ticks, up to " + worst[2] + " burned at once, and the longest tick of all tests took "
					+ worst[0] / 1000000 + " ms");
			BlockPos.betweenClosed(corner, end).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
			chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
		}).thenSucceed();
	}
}
