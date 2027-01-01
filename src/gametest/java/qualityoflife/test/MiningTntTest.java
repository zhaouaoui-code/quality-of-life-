package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.ThrownDynamite;
import qualityoflife.ferrite.FerriteBlocks;

/** Explosives for mining break more stone than others, and leave ores in the wall. */
public class MiningTntTest {
	private static final BlockPos PLACE = new BlockPos(3, 3, 3);
	private static final Vec3 DOWN = new Vec3(0.0, -1.0, 0.0);

	private static void fill(GameTestHelper helper, int height, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), pos.getY() < height ? block : Blocks.AIR));
	}

	/** So that nothing gets out to the other tests. */
	private static void room(GameTestHelper helper, Block inside) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.BEDROCK : inside);
		});
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	private static <T extends net.minecraft.world.entity.Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(PLACE)).inflate(4.5));
	}

	private static int lying(GameTestHelper helper, Item item) {
		return all(helper, ItemEntity.class).stream().filter(entity -> entity.getItem().is(item)).mapToInt(entity -> entity.getItem().getCount()).sum();
	}

	/** Lets one go off at once. */
	private static void explode(GameTestHelper helper, Block kind) {
		ServerLevel level = helper.getLevel();
		Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(PLACE));
		PrimedTnt tnt = new PrimedTnt(level, spot.x, spot.y, spot.z, null);
		tnt.setBlockState(kind.defaultBlockState());
		tnt.setDeltaMovement(Vec3.ZERO);
		tnt.setFuse(1);
		tnt.tick();
		helper.assertTrue(tnt.isRemoved(), "It did not go off");
	}

	private static void land(GameTestHelper helper, Item kind, LivingEntity owner, Vec3 from) {
		ServerLevel level = helper.getLevel();
		Vec3 start = helper.absoluteVec(from);
		ItemStack stack = new ItemStack(kind);
		ThrownDynamite stick = owner == null ? new ThrownDynamite(level, start.x, start.y, start.z, stack) : new ThrownDynamite(level, owner, stack);
		stick.setPos(start);
		stick.shoot(DOWN.x, DOWN.y, DOWN.z, 0.8F, 0.0F);
		level.addFreshEntity(stick);

		for (int i = 0; i < 60 && !stick.isRemoved(); i++) {
			stick.tick();
		}

		helper.assertTrue(stick.isRemoved(), "It never landed");
	}

	/** How many blocks a few of them break, each with this block all around it. */
	private static int broken(GameTestHelper helper, Block kind, Block around, int times) {
		int broken = 0;

		for (int i = 0; i < times; i++) {
			fill(helper, 8, around);
			helper.setBlock(PLACE, Blocks.AIR);
			explode(helper, kind);
			broken += 8 * 8 * 8 - 1 - count(helper, around);
			all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		}

		return broken;
	}

	private static ItemStack craft(GameTestHelper helper, int size, Item... items) {
		CraftingInput input = CraftingInput.of(size, size, List.of(items).stream().map(item -> item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item)).toList());
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void recipes(GameTestHelper helper) {
		Item none = Items.AIR;
		Item iron = Items.IRON_INGOT;
		ItemStack tnt = craft(helper, 3, none, iron, none, iron, Items.TNT, iron, none, iron, none);
		helper.assertTrue(tnt.is(Dynamite.MINING_TNT.asItem()) && tnt.getCount() == 1, "TNT and four iron ingots make " + tnt);
		ItemStack sticks = craft(helper, 1, Dynamite.MINING_TNT.asItem());
		helper.assertTrue(sticks.is(Dynamite.MINING_DYNAMITE) && sticks.getCount() == 4, "Mining TNT makes " + sticks);
		ItemStack plain = craft(helper, 1, Items.TNT);
		helper.assertTrue(plain.is(Dynamite.DYNAMITE), "TNT alone makes " + plain);
		helper.succeed();
	}

	@GameTest
	public void breaksMoreStone(GameTestHelper helper) {
		for (Block stone : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.COBBLESTONE)) {
			int usual = broken(helper, Blocks.TNT, stone, 3);
			int mining = broken(helper, Dynamite.MINING_TNT, stone, 3);
			System.out.println("MINING TNT broke " + mining / 3 + " blocks of " + stone + ", and TNT " + usual / 3);
			helper.assertTrue(mining > 2 * usual && mining < 5 * usual, "It broke " + mining / 3 + " blocks of " + stone + ", and TNT " + usual / 3);
		}

		fill(helper, 0, Blocks.AIR);
		helper.succeed();
	}

	/** Houses are not in more danger than with other TNT. */
	@GameTest
	public void breaksOtherBlocksLikeTnt(GameTestHelper helper) {
		for (Block block : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, FerriteBlocks.BRICKS, Blocks.OBSIDIAN)) {
			int usual = broken(helper, Blocks.TNT, block, 4);
			int mining = broken(helper, Dynamite.MINING_TNT, block, 4);
			System.out.println("MINING TNT broke " + mining / 4 + " blocks of " + block + ", and TNT " + usual / 4);
			helper.assertTrue(mining <= usual * 1.4 && mining >= usual * 0.7, "It broke " + mining / 4 + " blocks of " + block + ", and TNT " + usual / 4);
		}

		fill(helper, 0, Blocks.AIR);
		helper.succeed();
	}

	/** Every third block is an ore. The stone between them breaks and drops, also behind an ore, and the next blast leaves the drops alone. */
	@GameTest
	public void leavesOresInTheWall(GameTestHelper helper) {
		List<Block> ores = List.of(Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.EMERALD_ORE, Blocks.COPPER_ORE,
				Blocks.LAPIS_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.RAW_IRON_BLOCK, Blocks.BUDDING_AMETHYST, Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_GOLD_ORE);
		fill(helper, 8, Blocks.STONE);
		Map<BlockPos, BlockState> before = new HashMap<>();
		int next = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 7, 7)) {
			if ((pos.getX() + pos.getY() + pos.getZ()) % 3 == 1) {
				helper.setBlock(pos.immutable(), ores.get(next++ % ores.size()));
				before.put(pos.immutable(), helper.getBlockState(pos));
			}
		}

		helper.setBlock(PLACE, Blocks.AIR);
		int stone = count(helper, Blocks.STONE);
		List<Integer> broken = new ArrayList<>();

		for (int i = 0; i < 2; i++) {
			explode(helper, Dynamite.MINING_TNT);
			int gone = stone - count(helper, Blocks.STONE);
			broken.add(gone);
			before.forEach((pos, state) -> helper.assertTrue(helper.getBlockState(pos).is(state.getBlock()), "It broke " + state));
			helper.assertTrue(lying(helper, Items.COBBLESTONE) == gone, gone + " blocks of stone dropped " + lying(helper, Items.COBBLESTONE) + " cobblestone");
			helper.assertTrue(all(helper, ItemEntity.class).stream().allMatch(item -> item.getItem().is(Items.COBBLESTONE)), "Something else dropped: " + all(helper, ItemEntity.class));
		}

		System.out.println("MINING TNT broke " + broken + " blocks of stone between " + before.size() + " ores");
		helper.assertTrue(broken.getFirst() >= 35, "They only broke " + broken);

		// To be sure that they could break at all.
		explode(helper, Blocks.TNT);
		helper.assertTrue(before.entrySet().stream().anyMatch(entry -> !helper.getBlockState(entry.getKey()).is(entry.getValue().getBlock())), "Even TNT left the ores");
		all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		fill(helper, 0, Blocks.AIR);
		helper.succeed();
	}

	/** Even debris, which no other explosion gets through. */
	@GameTest
	public void digsBehindOres(GameTestHelper helper) {
		int[] broken = new int[2];

		for (int i = 0; i < 2; i++) {
			fill(helper, 2, Blocks.STONE);
			BlockPos.betweenClosed(0, 2, 0, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.ANCIENT_DEBRIS));
			explode(helper, i == 0 ? Blocks.TNT : Dynamite.MINING_TNT);
			broken[i] = 8 * 8 * 2 - count(helper, Blocks.STONE);
			helper.assertTrue(count(helper, Blocks.ANCIENT_DEBRIS) == 64, "It broke debris");
			all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		}

		System.out.println("MINING TNT broke " + broken[1] + " blocks of stone behind debris, and TNT " + broken[0]);
		helper.assertTrue(broken[0] == 0 && broken[1] >= 5, "Behind debris they broke " + broken[0] + " and " + broken[1]);
		fill(helper, 0, Blocks.AIR);
		helper.succeed();
	}

	/** Also those that the game or other mods add later. */
	@GameTest
	public void knowsAllOres(GameTestHelper helper) {
		List<Block> ores = BuiltInRegistries.BLOCK.stream().filter(block -> BuiltInRegistries.BLOCK.getKey(block).getPath().endsWith("_ore")).toList();
		List<Block> missing = ores.stream().filter(block -> !block.defaultBlockState().is(Dynamite.MINING_SPARES)).toList();
		List<Block> both = BuiltInRegistries.BLOCK.stream().filter(block -> block.defaultBlockState().is(Dynamite.MINING_SPARES) && block.defaultBlockState().is(Dynamite.MINING_DIGS_THROUGH)).toList();
		helper.assertTrue(ores.size() >= 18 && missing.isEmpty(), "It would break " + missing + " of " + ores.size());
		helper.assertTrue(both.isEmpty(), "Stone and ore at the same time: " + both);
		helper.assertTrue(Blocks.ANCIENT_DEBRIS.defaultBlockState().is(Dynamite.MINING_SPARES) && Blocks.AMETHYST_CLUSTER.defaultBlockState().is(Dynamite.MINING_SPARES), "Debris or crystals are missing");
		helper.succeed();
	}

	/** Four sticks, on a floor of stone with ores in it. */
	@GameTest
	public void sticksDoTheSame(GameTestHelper helper) {
		Map<Item, Integer> broken = new HashMap<>();

		for (Item kind : List.of(Dynamite.DYNAMITE, Dynamite.MINING_DYNAMITE)) {
			fill(helper, 4, Blocks.STONE);
			BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OBSIDIAN));
			List<BlockPos> ores = List.of(new BlockPos(2, 3, 2), new BlockPos(4, 3, 3), new BlockPos(3, 2, 4), new BlockPos(3, 3, 3), new BlockPos(5, 3, 5));
			ores.forEach(pos -> helper.setBlock(pos, Blocks.DIAMOND_ORE));
			int before = count(helper, Blocks.STONE);

			for (int i = 0; i < 4; i++) {
				land(helper, kind, null, new Vec3(3.2 + (i % 2) * 1.5, 6.5, 3.2 + i / 2 * 1.5));
			}

			broken.put(kind, before - count(helper, Blocks.STONE));

			if (kind == Dynamite.MINING_DYNAMITE) {
				helper.assertTrue(count(helper, Blocks.DIAMOND_ORE) == ores.size(), "Only " + count(helper, Blocks.DIAMOND_ORE) + " ores are left");
				helper.assertTrue(lying(helper, Items.COBBLESTONE) == broken.get(kind), broken + " dropped " + lying(helper, Items.COBBLESTONE) + " cobblestone");
			}

			all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		}

		System.out.println("MINING DYNAMITE, four sticks each, broke " + broken + " blocks of stone");
		helper.assertTrue(broken.get(Dynamite.MINING_DYNAMITE) > broken.get(Dynamite.DYNAMITE) * 1.6, "They broke " + broken);
		fill(helper, 0, Blocks.AIR);
		helper.succeed();
	}

	/** Crystals can stand in water, and water stops every explosion. */
	@GameTest
	public void breaksNothingUnderWater(GameTestHelper helper) {
		fill(helper, 3, Blocks.STONE);
		BlockPos.betweenClosed(0, 3, 0, 7, 6, 7).forEach(pos -> helper.setBlock(pos.immutable(),
				pos.getX() % 7 == 0 || pos.getZ() % 7 == 0 ? Blocks.GLASS : Blocks.WATER));
		int before = count(helper, Blocks.STONE);
		explode(helper, Dynamite.MINING_TNT);
		land(helper, Dynamite.MINING_DYNAMITE, null, new Vec3(4.5, 5.5, 4.5));
		helper.assertTrue(count(helper, Blocks.STONE) == before, "It broke blocks under water");
		BlockPos.betweenClosed(0, 3, 0, 7, 6, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		fill(helper, 2, Blocks.STONE);
		before = count(helper, Blocks.STONE);
		BlockState crystal = Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
		BlockPos.betweenClosed(0, 2, 0, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), crystal));
		explode(helper, Dynamite.MINING_TNT);
		int left = count(helper, Blocks.STONE);
		// Before the stone, or they would fall off and leave the water.
		BlockPos.betweenClosed(0, 2, 0, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		fill(helper, 0, Blocks.AIR);
		helper.assertTrue(left == before, "It broke " + (before - left) + " blocks behind crystals in water");
		helper.succeed();
	}

	@GameTest
	public void hurtsLikeTnt(GameTestHelper helper) {
		Map<Block, Float> taken = new HashMap<>();

		for (Block kind : List.of(Blocks.TNT, Dynamite.MINING_TNT)) {
			room(helper, Blocks.AIR);
			// It survives, so that all of the damage counts.
			Mob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new Vec3(3.5, 1.0, 5.8));
			golem.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 5.8)));
			float before = golem.getHealth();
			explode(helper, kind);
			taken.put(kind, before - golem.getHealth());
			helper.assertTrue(golem.isAlive(), "The golem should survive this");
			golem.discard();
		}

		System.out.println("MINING TNT and TNT took health from an iron golem: " + taken);
		helper.assertTrue(taken.get(Blocks.TNT) > 2.0F, "TNT did not hurt it");
		helper.assertTrue(Math.abs(taken.get(Blocks.TNT) - taken.get(Dynamite.MINING_TNT)) < 1.0F, "They took " + taken);
		room(helper, Blocks.AIR);
		helper.succeed();
	}

	/** Redstone, other explosions and gunpowder light it, and it stays what it is. It drops when it is mined. */
	@GameTest
	public void lightsLikeTnt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		Map<String, Runnable> ways = Map.of(
				"Redstone", () -> helper.setBlock(PLACE.east(), Blocks.REDSTONE_BLOCK),
				"Another explosion", () -> level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 1.5F, Level.ExplosionInteraction.TNT),
				"Mining dynamite", () -> land(helper, Dynamite.MINING_DYNAMITE, null, new Vec3(3.5, 6.0, 3.5)),
				"What burning gunpowder does", () -> TntBlock.prime(level, pos));

		ways.forEach((how, light) -> {
			room(helper, Blocks.AIR);
			helper.setBlock(PLACE, Dynamite.MINING_TNT);
			light.run();
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			helper.assertTrue(lit.size() == 1 && lit.getFirst().getBlockState().is(Dynamite.MINING_TNT), how + " lit " + lit.stream().map(PrimedTnt::getBlockState).toList());
			lit.forEach(PrimedTnt::discard);
			level.removeBlock(pos, false);
		});

		room(helper, Blocks.AIR);
		helper.setBlock(PLACE, Dynamite.MINING_TNT);
		level.destroyBlock(pos, true);
		helper.assertTrue(lying(helper, Dynamite.MINING_TNT.asItem()) == 1 && all(helper, PrimedTnt.class).isEmpty(), "It dropped " + all(helper, ItemEntity.class));
		all(helper, ItemEntity.class).forEach(ItemEntity::discard);

		// Until it goes off by itself.
		helper.setBlock(PLACE.below(), Blocks.STONE);
		helper.assertTrue(Dynamite.MINING_TNT.light(level, pos, GameEvent.PRIME_FUSE), "It was not lit");
		PrimedTnt lit = all(helper, PrimedTnt.class).getFirst();

		for (int i = 0; i < 100 && !lit.isRemoved(); i++) {
			lit.tick();
		}

		helper.assertTrue(lit.isRemoved() && helper.getBlockState(PLACE.below()).isAir(), "It did not go off");
		all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		room(helper, Blocks.AIR);
		helper.succeed();
	}

	/** One lights the TNT in front of it, and the other throws a stick at the wall. */
	@GameTest(maxTicks = 60)
	public void dispensersUseThem(GameTestHelper helper) {
		room(helper, Blocks.AIR);
		Map<BlockPos, Item> places = Map.of(new BlockPos(1, 1, 2), Dynamite.MINING_TNT.asItem(), new BlockPos(1, 4, 5), Dynamite.MINING_DYNAMITE);
		places.forEach((place, kind) -> {
			helper.setBlock(place, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
			helper.getBlockEntity(place, DispenserBlockEntity.class).setItem(0, new ItemStack(kind, 2));
		});
		BlockPos.betweenClosed(6, 1, 4, 6, 6, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		int wall = count(helper, Blocks.STONE);
		places.keySet().forEach(place -> helper.setBlock(place.above(), Blocks.REDSTONE_BLOCK));
		helper.succeedWhen(() -> {
			places.keySet().forEach(place -> helper.assertTrue(helper.getBlockEntity(place, DispenserBlockEntity.class).getItem(0).getCount() == 1, "It should use one"));
			helper.assertTrue(count(helper, Blocks.STONE) < wall, "The stick broke nothing");
			List<PrimedTnt> lit = all(helper, PrimedTnt.class);
			helper.assertTrue(lit.size() == 1 && lit.getFirst().getBlockState().is(Dynamite.MINING_TNT), "Lit: " + lit);
			lit.forEach(PrimedTnt::discard);
			all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		});
	}

	/** Outside of the world border nobody may break anything, and at the spawn of a server only operators may. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void sparesWhatTheThrowerMayNotBreak(GameTestHelper helper) {
		fill(helper, 3, Blocks.STONE);
		int before = count(helper, Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(0.5, 3.0, 0.5)));
		WorldBorder border = helper.getLevel().getWorldBorder();
		double x = border.getCenterX();
		double z = border.getCenterZ();
		double size = border.getSize();
		Vec3 corner = helper.absoluteVec(new Vec3(-20.0, 0.0, -20.0));
		border.setCenter(corner.x, corner.z);
		border.setSize(4.0);

		try {
			land(helper, Dynamite.MINING_DYNAMITE, player, new Vec3(4.5, 5.5, 4.5));
		} finally {
			border.setCenter(x, z);
			border.setSize(size);
		}

		helper.assertTrue(count(helper, Blocks.STONE) == before, "It broke what the thrower may not break");
		land(helper, Dynamite.MINING_DYNAMITE, player, new Vec3(4.5, 5.5, 4.5));
		helper.assertTrue(count(helper, Blocks.STONE) < before, "It should break blocks again");
		all(helper, ItemEntity.class).forEach(ItemEntity::discard);
		helper.succeed();
	}
}
