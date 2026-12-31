package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.FilledTntBlock;
import qualityoflife.dynamite.ThrownDynamite;

/** TNT and dynamite that leave patches of fire or soul fire behind. */
public class FireTntTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final Map<FilledTntBlock, Block> FIRES = Map.of(Dynamite.FIRE_TNT, Blocks.FIRE, Dynamite.SOUL_FIRE_TNT, Dynamite.FADING_SOUL_FIRE);

	/** A closed room, or the blast would reach the other tests. Not of obsidian, because the fire would make it a portal to the Nether. */
	private static void room(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.BEDROCK : Blocks.AIR);
		});
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(-1, 0, -1, 8, 8, 8).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	private static <T extends net.minecraft.world.entity.Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(4.5));
	}

	/** Checks that this kind was lit, and takes it away before it explodes. */
	private static void assertLit(GameTestHelper helper, Block kind, String how) {
		List<PrimedTnt> lit = all(helper, PrimedTnt.class);
		helper.assertTrue(lit.size() == 1 && lit.getFirst().getBlockState().is(kind), how + " lit " + lit.stream().map(PrimedTnt::getBlockState).toList());
		helper.assertBlockPresent(Blocks.AIR, PLACE);
		lit.forEach(PrimedTnt::discard);
	}

	private static ItemStack craft(GameTestHelper helper, int size, Item... items) {
		CraftingInput input = CraftingInput.of(size, size, List.of(items).stream().map(item -> item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item)).toList());
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void recipes(GameTestHelper helper) {
		Item none = Items.AIR;
		Item tnt = Items.TNT;
		Item powder = Items.GUNPOWDER;

		for (FilledTntBlock kind : FIRES.keySet()) {
			boolean soul = kind == Dynamite.SOUL_FIRE_TNT;
			Item four = soul ? Items.SOUL_SAND : Items.BLAZE_POWDER;
			// One is made from the other.
			Item inside = soul ? Dynamite.FIRE_TNT.asItem() : tnt;
			ItemStack around = craft(helper, 3, none, four, none, four, inside, four, none, four, none);
			helper.assertTrue(around.is(kind.asItem()) && around.getCount() == 1, "Four " + four + " around " + inside + " make " + around);
			ItemStack mixed = craft(helper, 3, powder, four, powder, four, powder, four, powder, four, powder);
			helper.assertTrue(mixed.isEmpty(), "It takes real TNT, but four " + four + " and gunpowder make " + mixed);
			ItemStack sticks = craft(helper, 1, kind.asItem());
			helper.assertTrue(sticks.is(soul ? Dynamite.SOUL_FIRE_DYNAMITE : Dynamite.FIRE_DYNAMITE) && sticks.getCount() == 4, kind + " makes " + sticks);
		}

		ItemStack skipped = craft(helper, 3, none, Items.SOUL_SAND, none, Items.SOUL_SAND, tnt, Items.SOUL_SAND, none, Items.SOUL_SAND, none);
		helper.assertTrue(skipped.isEmpty(), "Soul fire TNT takes fire TNT, but normal TNT makes " + skipped);
		helper.assertTrue(craft(helper, 3, powder, Items.SAND, powder, Items.SAND, powder, Items.SAND, powder, Items.SAND, powder).is(tnt), "Normal tnt can't be made any more");
		helper.succeed();
	}

	/** Patches here and there, only of the right fire, and nothing behind the walls. */
	@GameTest
	public void leavesPatchesOfFire(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (FilledTntBlock kind : FIRES.keySet()) {
			List<Integer> patches = new ArrayList<>();
			int burning = 0;

			// In a room this small, all patches of a blast could lie behind the walls.
			for (int i = 0; i < 8; i++) {
				room(helper);
				kind.light(level, helper.absolutePos(PLACE), GameEvent.PRIME_FUSE);
				List<PrimedTnt> lit = all(helper, PrimedTnt.class);
				helper.assertTrue(lit.size() == 1, "Lit: " + lit);
				lit.getFirst().setFuse(1);
				lit.getFirst().tick();
				int fires = count(helper, FIRES.get(kind));
				patches.add(fires);
				burning += fires;
				helper.assertTrue(count(helper, kind == Dynamite.FIRE_TNT ? Dynamite.FADING_SOUL_FIRE : Blocks.FIRE) == 0, "There is the wrong fire");
				BlockPos.betweenClosed(-1, 0, -1, 8, 8, 8).forEach(pos -> {
					boolean inside = pos.getX() > 0 && pos.getX() < 7 && pos.getY() > 0 && pos.getY() < 7 && pos.getZ() > 0 && pos.getZ() < 7;
					helper.assertTrue(inside || !helper.getBlockState(pos).is(FIRES.get(kind)), "Fire went through the wall");
				});
			}

			System.out.println("FIRE TNT " + kind + " left " + patches + " blocks of fire on 36 blocks of floor");
			helper.assertTrue(burning >= 8, "There is hardly any fire: " + patches);
			helper.assertTrue(patches.stream().allMatch(fires -> fires < 30), "There should be gaps: " + patches);
		}

		room(helper);
		helper.succeed();
	}

	@GameTest
	public void dynamiteLeavesFireToo(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Item, Block> kinds = Map.of(Dynamite.FIRE_DYNAMITE, Blocks.FIRE, Dynamite.SOUL_FIRE_DYNAMITE, Dynamite.FADING_SOUL_FIRE);

		for (Item kind : List.of(Dynamite.DYNAMITE, Dynamite.FIRE_DYNAMITE, Dynamite.SOUL_FIRE_DYNAMITE)) {
			int burning = 0;

			for (int i = 0; i < 4; i++) {
				room(helper);
				Vec3 start = helper.absoluteVec(new Vec3(4.0, 4.0, 4.0));
				ThrownDynamite dynamite = new ThrownDynamite(level, start.x, start.y, start.z, new ItemStack(kind));
				dynamite.shoot(0.0, -1.0, 0.0, 0.8F, 0.0F);
				level.addFreshEntity(dynamite);

				for (int tick = 0; tick < 40 && !dynamite.isRemoved(); tick++) {
					dynamite.tick();
				}

				burning += count(helper, Blocks.FIRE) + count(helper, Dynamite.FADING_SOUL_FIRE);
				helper.assertTrue(!kinds.containsKey(kind) || count(helper, kinds.get(kind)) == count(helper, Blocks.FIRE) + count(helper, Dynamite.FADING_SOUL_FIRE), kind + " left the wrong fire");
			}

			System.out.println("FIRE TNT four " + kind + " left " + burning + " blocks of fire");
			helper.assertTrue(kinds.containsKey(kind) ? burning >= 8 && burning < 100 : burning == 0, kind + " left " + burning + " blocks of fire");
		}

		room(helper);
		helper.succeed();
	}

	/** Water makes them harmless, also when it is so shallow that the flames could jump out. */
	@GameTest
	public void waterKeepsTheFireIn(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		room(helper);
		BlockPos.betweenClosed(1, 1, 1, 6, 1, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		helper.setBlock(PLACE, Blocks.WATER);

		for (int i = 0; i < 5; i++) {
			Dynamite.FIRE_TNT.light(level, helper.absolutePos(PLACE), GameEvent.PRIME_FUSE);
			PrimedTnt lit = all(helper, PrimedTnt.class).getFirst();
			lit.setFuse(1);
			lit.tick();
			Vec3 start = helper.absoluteVec(new Vec3(3.5, 4.0, 3.5));
			ThrownDynamite dynamite = new ThrownDynamite(level, start.x, start.y, start.z, new ItemStack(Dynamite.SOUL_FIRE_DYNAMITE));
			dynamite.shoot(0.0, -1.0, 0.0, 0.8F, 0.0F);
			level.addFreshEntity(dynamite);

			for (int tick = 0; tick < 100 && !dynamite.isRemoved(); tick++) {
				dynamite.tick();
			}

			helper.assertTrue(lit.isRemoved() && dynamite.isRemoved(), "They did not explode");
			helper.assertTrue(count(helper, Blocks.STONE) == 35, "They broke something from the water");
			helper.assertTrue(count(helper, Blocks.FIRE) + count(helper, Dynamite.FADING_SOUL_FIRE) == 0, "The fire jumped out of the water");
		}

		room(helper);
		helper.succeed();
	}

	/** Redstone, flint and steel, burning arrows, other explosions and fire light it, and it stays what it is. */
	@GameTest
	public void lightsLikeTnt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)));

		for (FilledTntBlock kind : FIRES.keySet()) {
			room(helper);
			helper.setBlock(PLACE, kind);
			helper.setBlock(PLACE.east(), Blocks.REDSTONE_BLOCK);
			assertLit(helper, kind, "Redstone");
			helper.setBlock(PLACE.east(), Blocks.AIR);

			helper.setBlock(PLACE, kind);
			ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
			player.setItemInHand(InteractionHand.MAIN_HAND, flint);
			player.gameMode.useItemOn(player, level, flint, InteractionHand.MAIN_HAND, hit);
			helper.assertTrue(all(helper, PrimedTnt.class).stream().allMatch(tnt -> tnt.getOwner() == player), "The player should own it");
			helper.assertTrue(flint.getDamageValue() == 1, "Flint and steel should wear off");
			assertLit(helper, kind, "Flint and steel");

			helper.setBlock(PLACE, kind);
			Arrow arrow = helper.spawn(EntityTypes.ARROW, new Vec3(3.5, 3.5, 3.5));
			arrow.igniteForSeconds(5.0F);
			BlockState state = level.getBlockState(pos);
			state.onProjectileHit(level, state, hit, arrow);
			arrow.discard();
			assertLit(helper, kind, "A burning arrow");

			helper.setBlock(PLACE, kind);
			level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 1.5F, Level.ExplosionInteraction.TNT);
			assertLit(helper, kind, "Another explosion");
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "It should not drop as well");

			helper.setBlock(PLACE, kind);
			helper.setBlock(PLACE.west(), Blocks.FIRE);
			BlockPos beside = pos.west();

			for (int i = 0; i < 200 && all(helper, PrimedTnt.class).isEmpty(); i++) {
				Blocks.FIRE.defaultBlockState().tick(level, beside, level.getRandom());
			}

			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			helper.assertTrue(lit.size() == 1 && lit.getFirst().getBlockState().is(kind), "Fire lit " + lit.stream().map(PrimedTnt::getBlockState).toList());
			lit.forEach(PrimedTnt::discard);
		}

		// Normal TNT is not changed by any of this.
		room(helper);
		helper.setBlock(PLACE, Blocks.TNT);
		helper.setBlock(PLACE.east(), Blocks.REDSTONE_BLOCK);
		assertLit(helper, Blocks.TNT, "Redstone");
		room(helper);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void dispenserLightsIt(GameTestHelper helper) {
		room(helper);
		BlockPos place = new BlockPos(1, 1, 3);
		helper.setBlock(place, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
		helper.getBlockEntity(place, DispenserBlockEntity.class).setItem(0, new ItemStack(Dynamite.SOUL_FIRE_TNT, 2));
		helper.setBlock(place.above(), Blocks.REDSTONE_BLOCK);
		helper.succeedWhen(() -> {
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			helper.assertTrue(lit.size() == 1 && lit.getFirst().getBlockState().is(Dynamite.SOUL_FIRE_TNT), "Lit: " + lit);
			helper.assertTrue(helper.getBlockEntity(place, DispenserBlockEntity.class).getItem(0).getCount() == 1, "It should use one");
			lit.forEach(PrimedTnt::discard);
		});
	}

	@GameTest
	public void dropsWhenMined(GameTestHelper helper) {
		room(helper);

		for (FilledTntBlock kind : FIRES.keySet()) {
			helper.setBlock(PLACE, kind);
			helper.getLevel().destroyBlock(helper.absolutePos(PLACE), true);
			List<ItemEntity> items = all(helper, ItemEntity.class);
			helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(kind.asItem()), kind + " dropped " + items);
			helper.assertTrue(all(helper, PrimedTnt.class).isEmpty(), "It should not be lit");
			items.forEach(ItemEntity::discard);
		}

		helper.succeed();
	}

	/** Unlike the soul fire of the game, it burns on every ground, and goes out by itself. */
	@GameTest(maxTicks = 600)
	public void soulFireGoesOut(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(2, 0, 2), Blocks.SOUL_SAND);
		helper.setBlock(new BlockPos(5, 1, 5), Blocks.DIRT);
		List<BlockPos> places = List.of(new BlockPos(2, 1, 2), new BlockPos(3, 1, 4), new BlockPos(5, 2, 5));
		places.forEach(pos -> helper.setBlock(pos, Dynamite.FADING_SOUL_FIRE));
		helper.runAfterDelay(5, () -> {
			helper.setBlock(new BlockPos(5, 1, 5), Blocks.AIR);
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 2, 5));
		});
		helper.runAfterDelay(250, () -> places.subList(0, 2).forEach(pos -> helper.assertBlockPresent(Dynamite.FADING_SOUL_FIRE, pos)));
		helper.runAfterDelay(520, () -> {
			places.forEach(pos -> helper.assertBlockPresent(Blocks.AIR, pos));
			helper.succeed();
		});
	}

	/** The rule is for the whole world, so it is only off for a moment. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void obeysTheRuleForTnt(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		Dynamite.FIRE_TNT.light(level, helper.absolutePos(PLACE), GameEvent.PRIME_FUSE);
		PrimedTnt lit = all(helper, PrimedTnt.class).getFirst();
		level.getGameRules().set(GameRules.TNT_EXPLODES, false, level.getServer());

		try {
			helper.setBlock(PLACE, Dynamite.FIRE_TNT);
			helper.setBlock(PLACE.east(), Blocks.REDSTONE_BLOCK);
			helper.assertBlockPresent(Dynamite.FIRE_TNT, PLACE);
			lit.setFuse(1);
			lit.tick();
		} finally {
			level.getGameRules().set(GameRules.TNT_EXPLODES, true, level.getServer());
		}

		helper.assertTrue(lit.isRemoved() && count(helper, Blocks.FIRE) == 0, "It left fire without exploding");
		helper.assertBlockPresent(Dynamite.FIRE_TNT, PLACE);
		room(helper);
		helper.succeed();
	}
}
