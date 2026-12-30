package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.ThrownDynamite;

public class DynamiteTest {
	private static final Vec3 DOWN = new Vec3(0.0, -1.0, 0.0);

	/** Three blocks deep, so that nothing breaks through. */
	private static void ground(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	private static <T extends net.minecraft.world.entity.Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(7.0));
	}

	/** Lets one fly until it has landed, all at once. */
	private static void land(GameTestHelper helper, LivingEntity owner, Vec3 from, Vec3 way) {
		land(helper, Dynamite.DYNAMITE, owner, from, way);
	}

	private static void land(GameTestHelper helper, Item kind, LivingEntity owner, Vec3 from, Vec3 way) {
		ServerLevel level = helper.getLevel();
		Vec3 start = helper.absoluteVec(from);
		ItemStack stack = new ItemStack(kind, 5);
		ThrownDynamite dynamite = owner == null ? new ThrownDynamite(level, start.x, start.y, start.z, stack) : new ThrownDynamite(level, owner, stack);
		dynamite.setPos(start);
		dynamite.shoot(way.x, way.y, way.z, 0.8F, 0.0F);
		level.addFreshEntity(dynamite);

		for (int i = 0; i < 60 && !dynamite.isRemoved(); i++) {
			dynamite.tick();
		}

		helper.assertTrue(dynamite.isRemoved(), "It never landed");
	}

	private static ServerPlayer player(GameTestHelper helper, GameType mode, ItemStack stack) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(mode);
		player.snapTo(helper.absoluteVec(new Vec3(0.5, 3.0, 0.5)), -45.0F, -20.0F);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player;
	}

	private static void use(GameTestHelper helper, ServerPlayer player) {
		player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
	}

	@GameTest
	public void tntMakesFour(GameTestHelper helper) {
		CraftingInput input = CraftingInput.of(1, 1, List.of(new ItemStack(Items.TNT)));
		ItemStack made = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
		helper.assertTrue(made.is(Dynamite.DYNAMITE) && made.getCount() == 4, "It made " + made);
		helper.succeed();
	}

	/** Every broken block drops, and another stick does not destroy that. */
	@GameTest
	public void breaksBlocksThatDrop(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OBSIDIAN));
		int before = count(helper, Blocks.STONE);
		List<Integer> broken = new ArrayList<>();

		for (int i = 0; i < 4; i++) {
			int full = count(helper, Blocks.STONE);
			land(helper, null, new Vec3(3.5 + (i % 2), 5.5, 3.5 + i / 2), DOWN);
			broken.add(full - count(helper, Blocks.STONE));
		}

		int gone = before - count(helper, Blocks.STONE);
		int dropped = all(helper, ItemEntity.class).stream().filter(item -> item.getItem().is(Items.COBBLESTONE)).mapToInt(item -> item.getItem().getCount()).sum();
		System.out.println("DYNAMITE broke " + broken + " blocks of stone, and " + dropped + " cobblestone dropped");
		helper.assertTrue(broken.getFirst() >= 1 && gone >= 8 && gone <= 40, "They broke " + broken);
		helper.assertTrue(dropped == gone, gone + " blocks dropped " + dropped + " cobblestone");
		helper.assertTrue(count(helper, Blocks.OBSIDIAN) == 64, "It should not break obsidian");
		helper.succeed();
	}

	/** The game treats these like full blocks, so the stick must not explode inside of one. */
	@GameTest
	public void breaksSlabsToo(GameTestHelper helper) {
		ground(helper, Blocks.OBSIDIAN);
		BlockPos.betweenClosed(0, 3, 0, 7, 3, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OAK_SLAB));
		land(helper, null, new Vec3(3.5, 6.0, 3.5), DOWN);
		int broken = 64 - count(helper, Blocks.OAK_SLAB);
		System.out.println("DYNAMITE broke " + broken + " oak slabs");
		helper.assertTrue(broken >= 3, "It only broke " + broken + " slabs");
		helper.succeed();
	}

	/** Outside of the world border nobody may break anything, and at the spawn of a server only operators may. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void sparesWhatTheThrowerMayNotBreak(GameTestHelper helper) {
		ground(helper, Blocks.DIRT);
		int before = count(helper, Blocks.DIRT);
		ServerPlayer player = player(helper, GameType.SURVIVAL, ItemStack.EMPTY);
		WorldBorder border = helper.getLevel().getWorldBorder();
		double x = border.getCenterX();
		double z = border.getCenterZ();
		double size = border.getSize();
		Vec3 corner = helper.absoluteVec(new Vec3(-20.0, 0.0, -20.0));
		border.setCenter(corner.x, corner.z);
		border.setSize(4.0);

		try {
			land(helper, Dynamite.FIRE_DYNAMITE, player, new Vec3(3.5, 5.5, 3.5), DOWN);
		} finally {
			border.setCenter(x, z);
			border.setSize(size);
		}

		helper.assertTrue(count(helper, Blocks.DIRT) == before, "It broke what the thrower may not break");
		helper.assertTrue(count(helper, Blocks.FIRE) == 0, "It set fire to what the thrower may not change");
		land(helper, player, new Vec3(3.5, 5.5, 3.5), DOWN);
		helper.assertTrue(count(helper, Blocks.DIRT) < before, "It should break blocks again");
		helper.succeed();
	}

	/** Otherwise players could throw it at the protected spawn, and quickly leave the server. */
	@GameTest
	public void doesNotExplodeWithoutItsThrower(GameTestHelper helper) {
		ground(helper, Blocks.DIRT);
		int before = count(helper, Blocks.DIRT);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, GameType.SURVIVAL, ItemStack.EMPTY);
		ThrownDynamite dynamite = new ThrownDynamite(level, player, new ItemStack(Dynamite.DYNAMITE));
		dynamite.setPos(helper.absoluteVec(new Vec3(3.5, 5.5, 3.5)));
		dynamite.shoot(0.0, -1.0, 0.0, 0.8F, 0.0F);
		level.addFreshEntity(dynamite);
		level.getServer().getPlayerList().remove(player);

		for (int i = 0; i < 60 && !dynamite.isRemoved(); i++) {
			dynamite.tick();
		}

		List<ItemEntity> items = all(helper, ItemEntity.class);
		helper.assertTrue(count(helper, Blocks.DIRT) == before, "It exploded");
		helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(Dynamite.DYNAMITE), "It should lie there: " + items);
		items.forEach(ItemEntity::discard);
		helper.succeed();
	}

	/** A carpet does not protect the floor under it. */
	@GameTest
	public void breaksWhatIsUnderCarpets(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		int before = count(helper, Blocks.STONE);
		BlockPos.betweenClosed(2, 3, 2, 4, 3, 4).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.MOSS_CARPET));
		land(helper, null, new Vec3(3.5, 5.5, 3.5), DOWN);
		int broken = before - count(helper, Blocks.STONE);
		System.out.println("DYNAMITE on a carpet broke " + broken + " stone");
		helper.assertTrue(broken >= 1, "It broke nothing under the carpet");
		all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		helper.succeed();
	}

	/** Like every explosion, it lights TNT, which then belongs to whoever threw it. */
	@GameTest
	public void lightsTnt(GameTestHelper helper) {
		ground(helper, Blocks.OBSIDIAN);
		helper.setBlock(new BlockPos(3, 3, 3), Blocks.TNT);
		ServerPlayer player = player(helper, GameType.SURVIVAL, ItemStack.EMPTY);
		land(helper, player, new Vec3(3.5, 6.0, 3.5), DOWN);
		List<PrimedTnt> lit = all(helper, PrimedTnt.class);
		helper.assertTrue(lit.size() == 1 && lit.getFirst().getOwner() == player, "Lit TNT: " + lit);
		lit.forEach(PrimedTnt::discard);
		helper.succeed();
	}

	/** One alone is not deadly. */
	@GameTest
	public void hurtsButDoesNotKill(GameTestHelper helper) {
		ground(helper, Blocks.OBSIDIAN);
		ServerPlayer player = player(helper, GameType.CREATIVE, ItemStack.EMPTY);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 3.0, 3.5));
		husk.setPos(helper.absoluteVec(new Vec3(3.5, 3.0, 3.5)));
		land(helper, player, new Vec3(3.5, 4.2, 1.0), new Vec3(0.0, 0.1, 1.0));
		float direct = husk.getMaxHealth() - husk.getHealth();
		System.out.println("DYNAMITE took " + direct + " of the 20 health of a husk it hit");
		helper.assertTrue(direct > 3.0F && direct < 17.0F, "A direct hit took " + direct);
		helper.assertTrue(husk.getLastHurtByPlayer() == player, "The thrower should get the credit, not " + husk.getLastHurtByPlayer());
		helper.succeed();
	}

	@GameTest
	public void breaksNothingUnderWater(GameTestHelper helper) {
		ground(helper, Blocks.DIRT);
		BlockPos.betweenClosed(0, 3, 0, 7, 6, 7).forEach(pos -> helper.setBlock(pos.immutable(),
				pos.getX() % 7 == 0 || pos.getZ() % 7 == 0 ? Blocks.GLASS : Blocks.WATER));
		int before = count(helper, Blocks.DIRT);
		land(helper, null, new Vec3(3.5, 5.5, 3.5), DOWN);
		helper.assertTrue(count(helper, Blocks.DIRT) == before, "It broke blocks under water");
		helper.succeed();
	}

	/** One for each click, and not twice within half a second. */
	@GameTest
	public void throwsOneAtATime(GameTestHelper helper) {
		ServerPlayer player = player(helper, GameType.SURVIVAL, new ItemStack(Dynamite.DYNAMITE, 5));
		use(helper, player);
		use(helper, player);
		List<ThrownDynamite> thrown = all(helper, ThrownDynamite.class);
		helper.assertTrue(thrown.size() == 1 && thrown.getFirst().getOwner() == player && thrown.getFirst().getItem().getCount() == 1, "Thrown: " + thrown);
		helper.assertTrue(player.getMainHandItem().getCount() == 4, player.getMainHandItem().getCount() + " are left");
		thrown.forEach(ThrownDynamite::discard);

		ServerPlayer visitor = player(helper, GameType.ADVENTURE, new ItemStack(Dynamite.DYNAMITE, 5));
		use(helper, visitor);
		helper.assertTrue(all(helper, ThrownDynamite.class).isEmpty() && visitor.getMainHandItem().getCount() == 5, "Nobody may break blocks in adventure mode");
		helper.succeed();
	}

	/** The rule is for the whole world, so it is only off for a moment in which nothing else happens. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void obeysTheRuleForTnt(GameTestHelper helper) {
		ground(helper, Blocks.DIRT);
		int before = count(helper, Blocks.DIRT);
		GameRules rules = helper.getLevel().getGameRules();
		ServerPlayer player = player(helper, GameType.SURVIVAL, new ItemStack(Dynamite.DYNAMITE, 5));
		rules.set(GameRules.TNT_EXPLODES, false, helper.getLevel().getServer());

		try {
			use(helper, player);
			land(helper, null, new Vec3(3.5, 5.5, 3.5), DOWN);
		} finally {
			rules.set(GameRules.TNT_EXPLODES, true, helper.getLevel().getServer());
		}

		helper.assertTrue(all(helper, ThrownDynamite.class).isEmpty() && player.getMainHandItem().getCount() == 5, "It was thrown");
		helper.assertTrue(count(helper, Blocks.DIRT) == before, "It broke blocks");
		List<ItemEntity> items = all(helper, ItemEntity.class);
		helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(Dynamite.DYNAMITE) && items.getFirst().getItem().getCount() == 1, "One that was already flying should be left over, not " + items);
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void dispenserThrowsIt(GameTestHelper helper) {
		ground(helper, Blocks.OBSIDIAN);
		BlockPos.betweenClosed(6, 3, 0, 7, 6, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.DIRT));
		BlockPos place = new BlockPos(0, 4, 3);
		helper.setBlock(place, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
		helper.getBlockEntity(place, DispenserBlockEntity.class).setItem(0, new ItemStack(Dynamite.DYNAMITE, 2));
		int before = count(helper, Blocks.DIRT);
		helper.setBlock(place.below(), Blocks.REDSTONE_BLOCK);
		helper.succeedWhen(() -> {
			helper.assertTrue(count(helper, Blocks.DIRT) < before, "Nothing broke");
			helper.assertTrue(helper.getBlockEntity(place, DispenserBlockEntity.class).getItem(0).getCount() == 1, "It should throw one");
			helper.assertBlockPresent(Blocks.DISPENSER, place);
		});
	}
}
