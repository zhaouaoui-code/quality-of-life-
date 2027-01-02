package qualityoflife.test;

import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WeatheringCopperCollection;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import qualityoflife.QualityOfLife;
import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.BatteryBlockEntity;
import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.CopperWireBlock;
import qualityoflife.lightning.ElectrifiedFloor;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningBall;
import qualityoflife.lightning.LightningCharge;
import qualityoflife.lightning.LightningNetwork;
import qualityoflife.lightning.ResistorBlock;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.lightning.WireSide;

import static qualityoflife.lightning.WireSide.FAR;
import static qualityoflife.lightning.WireSide.NONE;
import static qualityoflife.lightning.WireSide.SIDE;
import static qualityoflife.lightning.WireSide.UP;

public class LightningTest {
	/** With wax, because one of many blocks can begin to weather within half a minute, and then it conducts no longer. */
	private static final Block COPPER = Blocks.COPPER_BLOCK.waxed().unaffected();
	private static final Block ROD = Blocks.LIGHTNING_ROD.weathering().unaffected();
	private static final List<WeatheringCopperCollection<Block>> FLOORS = List.of(Blocks.COPPER_BLOCK, Blocks.CUT_COPPER, Blocks.CHISELED_COPPER, Blocks.COPPER_GRATE, Blocks.COPPER_BULB);
	private static final List<Block> METALS = List.of(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.NETHERITE_BLOCK, Blocks.RAW_IRON_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.RAW_COPPER_BLOCK);

	/** Where the tests put the resistor, in the middle of their ground. */
	private static final BlockPos RESISTOR = new BlockPos(3, 1, 3);
	private static final Direction.Axis X = Direction.Axis.X;
	private static final Direction.Axis Z = Direction.Axis.Z;

	private static final List<Item> CHARGEABLE = List.of(
			Items.COPPER_SWORD, Items.COPPER_AXE, Items.COPPER_SPEAR, Items.IRON_SWORD, Items.IRON_AXE, Items.IRON_SPEAR,
			Items.GOLDEN_SWORD, Items.GOLDEN_AXE, Items.GOLDEN_SPEAR, Items.NETHERITE_SWORD, Items.NETHERITE_AXE, Items.NETHERITE_SPEAR);
	private static final List<Item> NOT_CHARGEABLE = List.of(
			Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.DIAMOND_SPEAR, Items.STONE_SWORD, Items.STONE_AXE, Items.STONE_SPEAR,
			Items.WOODEN_SWORD, Items.WOODEN_AXE, Items.WOODEN_SPEAR);

	// Recipes and items

	private static ItemStack craft(GameTestHelper helper, int width, int height, Item... items) {
		List<ItemStack> grid = new ArrayList<>();

		for (Item item : items) {
			grid.add(item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
		}

		CraftingInput input = CraftingInput.of(width, height, grid);
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void craftsWireAndResistor(GameTestHelper helper) {
		Item nugget = Items.COPPER_NUGGET;
		Item wire = Lightning.COPPER_WIRE.asItem();
		ItemStack wires = craft(helper, 3, 1, nugget, nugget, nugget);
		helper.assertTrue(wires.is(wire) && wires.getCount() == 3, "Three nuggets in a row gave " + wires);
		helper.assertFalse(craft(helper, 1, 3, nugget, nugget, nugget).is(wire), "Nuggets on top of each other");
		helper.assertFalse(craft(helper, 2, 1, nugget, nugget).is(wire), "Two nuggets");

		// In any order and anywhere in the grid.
		for (ItemStack resistor : List.of(craft(helper, 3, 1, wire, Items.REDSTONE, Items.GOLD_NUGGET), craft(helper, 2, 2, Items.GOLD_NUGGET, Items.AIR, Items.REDSTONE, wire))) {
			helper.assertTrue(resistor.is(Lightning.RESISTOR.asItem()) && resistor.getCount() == 1, "Wire, redstone and gold nugget gave " + resistor);
		}

		helper.assertTrue(craft(helper, 3, 1, wire, Items.REDSTONE, wire).isEmpty(), "Wire, redstone, wire");
		helper.assertTrue(craft(helper, 2, 1, wire, Items.REDSTONE).isEmpty(), "No gold nugget");
		helper.assertTrue(craft(helper, 3, 1, wire, wire, wire).isEmpty(), "Three wires");
		helper.assertTrue(helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("lightning_ball"))).isEmpty(), "The ball is for creative mode only");
		helper.succeed();
	}

	@GameTest
	public void craftsTeslaCoilFromAnyCopperBlock(GameTestHelper helper) {
		Item iron = Items.IRON_INGOT;

		for (Item copper : Items.COPPER_BLOCK.asList()) {
			ItemStack coil = craft(helper, 3, 3, Items.AIR, iron, Items.AIR, iron, Items.DIAMOND, iron, copper, copper, copper);
			helper.assertTrue(coil.is(Lightning.TESLA_COIL.asItem()) && coil.getCount() == 1, copper + " gave " + coil);
		}

		helper.assertTrue(craft(helper, 3, 3, Items.AIR, iron, Items.AIR, iron, Items.EMERALD, iron, Items.IRON_BLOCK, Items.IRON_BLOCK, Items.IRON_BLOCK).isEmpty(), "The wrong things");
		helper.succeed();
	}

	/** The gold and the copper around the hopper can lie either way. */
	@GameTest
	public void craftsBattery(GameTestHelper helper) {
		Item gold = Items.GOLD_INGOT;
		Item copper = Items.COPPER_INGOT;

		for (ItemStack battery : List.of(craft(helper, 3, 3, gold, copper, gold, copper, Items.HOPPER, copper, gold, copper, gold),
				craft(helper, 3, 3, copper, gold, copper, gold, Items.HOPPER, gold, copper, gold, copper))) {
			helper.assertTrue(battery.is(Lightning.BATTERY.asItem()) && battery.getCount() == 1, "Gave " + battery);
		}

		helper.assertTrue(craft(helper, 3, 3, gold, copper, gold, copper, Items.CHEST, copper, gold, copper, gold).isEmpty(), "Without a hopper");
		helper.assertTrue(craft(helper, 3, 3, gold, copper, gold, copper, Items.HOPPER, copper, gold, copper, Items.AIR).isEmpty(), "One ingot is missing");
		helper.succeed();
	}

	@GameTest
	public void everyBlockDropsItself(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos pos = new BlockPos(3, 1, 3);

		for (Block block : List.of(Lightning.COPPER_WIRE, Lightning.TESLA_COIL, Lightning.BATTERY, Lightning.RESISTOR)) {
			BlockState state = block.defaultBlockState();
			helper.assertTrue(block.asItem() != Items.AIR, block + " has no item");
			helper.assertFalse(state.requiresCorrectToolForDrops(), block + " should drop by hand too");
			helper.assertTrue(block == Lightning.COPPER_WIRE || state.is(BlockTags.MINEABLE_WITH_PICKAXE), block + " should be faster to mine with a pickaxe");
			put(helper, block, 3, 1, 3);
			helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
			helper.assertTrue(dropped(helper, block.asItem()) == 1, dropped(helper, block.asItem()) + " items dropped by " + block);
		}

		helper.succeed();
	}

	// Building

	private static void ground(GameTestHelper helper, Block block) {
		fill(helper, block, 0, 0, 7, 7);
	}

	/** Blocks in the ground, from one corner to the other. */
	private static void fill(GameTestHelper helper, Block block, int fromX, int fromZ, int toX, int toZ) {
		for (BlockPos pos : BlockPos.betweenClosed(fromX, 0, fromZ, toX, 0, toZ)) {
			helper.setBlock(pos.immutable(), block);
		}
	}

	/** Puts a block on top of another one the way a player does, so that everything around it connects. */
	private static void put(GameTestHelper helper, Block block, int x, int y, int z) {
		put(helper, new ItemStack(block), new BlockPos(x, y, z));
	}

	private static void put(GameTestHelper helper, ItemStack stack, BlockPos pos) {
		put(helper, helper.makeMockPlayer(GameType.SURVIVAL), stack, pos);
	}

	private static void put(GameTestHelper helper, Player player, ItemStack stack, BlockPos pos) {
		Block block = Block.byItem(stack.getItem());
		BlockPos below = helper.absolutePos(pos.below());
		BlockHitResult hit = new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false);
		stack.useOn(new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, stack, hit));
		helper.assertBlockPresent(block, pos);
	}

	private static void strike(GameTestHelper helper, int x, int y, int z) {
		LightningNetwork.strike(helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
	}

	private static BatteryBlockEntity battery(GameTestHelper helper, int x, int y, int z) {
		return helper.getBlockEntity(new BlockPos(x, y, z), BatteryBlockEntity.class);
	}

	private static boolean isLit(GameTestHelper helper, int x, int y, int z) {
		BlockState state = helper.getBlockState(new BlockPos(x, y, z));
		return state.is(Lightning.TESLA_COIL) ? state.getValue(TeslaCoilBlock.LIT) : state.getValue(CopperWireBlock.LIT);
	}

	// How wires connect

	private static void assertWire(GameTestHelper helper, int x, int y, int z, WireSide north, WireSide east, WireSide south, WireSide west, boolean up) {
		BlockPos pos = new BlockPos(x, y, z);
		BlockState expected = Lightning.COPPER_WIRE.defaultBlockState().setValue(CopperWireBlock.NORTH, north).setValue(CopperWireBlock.EAST, east)
				.setValue(CopperWireBlock.SOUTH, south).setValue(CopperWireBlock.WEST, west).setValue(CopperWireBlock.UP, up);
		BlockState state = helper.getBlockState(pos);
		helper.assertTrue(state == expected, "The wire at " + pos.toShortString() + " is " + state + " instead of " + expected);
	}

	@GameTest
	public void wiresConnectOnFlatGround(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 3);
		assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, false);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		assertWire(helper, 3, 1, 3, NONE, SIDE, NONE, SIDE, false);
		assertWire(helper, 2, 1, 3, NONE, SIDE, NONE, NONE, false);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 4);
		assertWire(helper, 4, 1, 3, NONE, NONE, SIDE, SIDE, false);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 2);
		assertWire(helper, 3, 1, 3, SIDE, SIDE, NONE, SIDE, false);
		// It has nothing to do with redstone.
		put(helper, Blocks.REDSTONE_WIRE, 3, 1, 4);
		assertWire(helper, 3, 1, 3, SIDE, SIDE, NONE, SIDE, false);
		helper.setBlock(new BlockPos(2, 1, 3), Blocks.AIR);
		assertWire(helper, 3, 1, 3, SIDE, SIDE, NONE, NONE, false);
		helper.succeed();
	}

	@GameTest
	public void wiresClimbSteps(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 4, 2, 3);
		assertWire(helper, 3, 1, 3, NONE, UP, NONE, NONE, false);
		assertWire(helper, 4, 2, 3, NONE, NONE, NONE, SIDE, false);
		// A block over the lower one cuts it off, and it connects again without that block.
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
		assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, false);
		assertWire(helper, 4, 2, 3, NONE, NONE, NONE, NONE, false);
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
		assertWire(helper, 3, 1, 3, NONE, UP, NONE, NONE, false);
		assertWire(helper, 4, 2, 3, NONE, NONE, NONE, SIDE, false);
		helper.setBlock(new BlockPos(4, 2, 3), Blocks.AIR);
		assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, false);
		helper.succeed();
	}

	/** Up a wall and onto it. */
	@GameTest(maxTicks = 40)
	public void wiresGoUpWalls(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (int y = 1; y <= 3; y++) {
			helper.setBlock(new BlockPos(4, y, 3), Blocks.STONE);
		}

		put(helper, Lightning.COPPER_WIRE, 4, 4, 3);

		for (int y = 1; y <= 3; y++) {
			put(helper, Lightning.COPPER_WIRE, 3, y, 3);
		}

		assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, true);
		assertWire(helper, 3, 2, 3, NONE, NONE, NONE, NONE, true);
		assertWire(helper, 3, 3, 3, NONE, UP, NONE, NONE, false);
		assertWire(helper, 4, 4, 3, NONE, NONE, NONE, SIDE, false);
		strike(helper, 3, 1, 3);
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(isLit(helper, 4, 4, 3), "Lightning should get up there"))
				.thenIdle(12)
				.thenExecute(() -> {
					helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(3, 1, 3)), true);
					helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 3, 3));
					assertWire(helper, 4, 4, 3, NONE, NONE, NONE, NONE, false);
				})
				.thenSucceed();
	}

	/** One item for each wire that has nothing to stand on any more. */
	@GameTest
	public void wiresDropWithTheLowest(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (int y = 1; y <= 4; y++) {
			put(helper, Lightning.COPPER_WIRE, 3, y, 3);
		}

		helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(3, 1, 3)), true);

		for (int y = 1; y <= 4; y++) {
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, y, 3));
		}

		helper.assertTrue(dropped(helper, Lightning.COPPER_WIRE.asItem()) == 4, dropped(helper, Lightning.COPPER_WIRE.asItem()) + " wires dropped instead of 4");
		helper.succeed();
	}

	private static int dropped(GameTestHelper helper, Item item) {
		return helper.getEntities(EntityTypes.ITEM).stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}

	@GameTest
	public void wiresReachRodsAndLevers(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 3);

		for (Block rod : Blocks.LIGHTNING_ROD.asList()) {
			helper.setBlock(new BlockPos(4, 1, 3), rod);
			assertWire(helper, 3, 1, 3, NONE, FAR, NONE, NONE, false);
		}

		// One that lies on its side fills its block from edge to edge.
		helper.setBlock(new BlockPos(4, 1, 3), ROD.defaultBlockState().setValue(LightningRodBlock.FACING, Direction.WEST));
		assertWire(helper, 3, 1, 3, NONE, SIDE, NONE, NONE, false);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.AIR);
		put(helper, ROD, 3, 2, 3);
		assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, true);
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);

		put(helper, Blocks.LEVER, 4, 1, 3);
		assertWire(helper, 3, 1, 3, NONE, FAR, NONE, NONE, false);
		helper.pullLever(new BlockPos(4, 1, 3));
		assertWire(helper, 3, 1, 3, NONE, FAR, NONE, NONE, false);
		helper.setBlock(new BlockPos(5, 1, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.WEST));
		assertWire(helper, 3, 1, 3, NONE, SIDE, NONE, NONE, false);
		helper.succeed();
	}

	@GameTest
	public void wiresReachOtherBlocks(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 3);

		for (Block block : List.of(Lightning.TESLA_COIL, Lightning.BATTERY, Lightning.RESISTOR)) {
			put(helper, block, 3, 1, 4);
			assertWire(helper, 3, 1, 3, NONE, NONE, SIDE, NONE, false);
			helper.setBlock(new BlockPos(3, 1, 4), Blocks.AIR);
		}

		for (WeatheringCopperCollection<Block> floor : FLOORS) {
			for (WeatheringCopperCollection.ByState<Block> kind : List.of(floor.weathering(), floor.waxed())) {
				helper.setBlock(new BlockPos(3, 1, 4), kind.unaffected());
				assertWire(helper, 3, 1, 3, NONE, NONE, SIDE, NONE, false);

				for (Block old : List.of(kind.exposed(), kind.weathered(), kind.oxidized())) {
					helper.setBlock(new BlockPos(3, 1, 4), old);
					assertWire(helper, 3, 1, 3, NONE, NONE, NONE, NONE, false);
				}
			}
		}

		helper.succeed();
	}

	/** Like redstone wire. */
	@GameTest(maxTicks = 80)
	public void waterWashesWiresAway(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (int x = 0; x <= 7; x++) {
			helper.setBlock(new BlockPos(x, 1, 2), Blocks.GLASS);
			helper.setBlock(new BlockPos(x, 1, 4), Blocks.GLASS);
		}

		helper.setBlock(new BlockPos(0, 1, 3), Blocks.GLASS);
		helper.setBlock(new BlockPos(6, 1, 3), Blocks.GLASS);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		helper.setBlock(new BlockPos(1, 1, 3), Blocks.WATER);
		helper.succeedWhen(() -> {
			helper.assertBlockPresent(Blocks.WATER, new BlockPos(4, 1, 3));
			helper.assertTrue(dropped(helper, Lightning.COPPER_WIRE.asItem()) == 1, "The wire should drop");
		});
	}

	// How lightning gets through wires

	/** A way that winds through layer after layer without touching itself: first the rod, then that many wires, then the coil. */
	private static List<BlockPos> longWay(int wires) {
		List<BlockPos> layer = new ArrayList<>();

		for (int z = 0; z <= 6; z++) {
			boolean there = z % 4 < 2;

			if (z % 2 == 1) {
				layer.add(new BlockPos(there ? 7 : 0, 1, z));
			} else {
				for (int i = 0; i < 8; i++) {
					layer.add(new BlockPos(there ? i : 7 - i, 1, z));
				}
			}
		}

		List<BlockPos> way = new ArrayList<>();

		for (int height = 0; way.size() < wires + 2; height += 2) {
			for (BlockPos pos : layer) {
				way.add(pos.above(height));
			}

			// Up through a hole in the ceiling, and then all the way back.
			way.add(layer.getLast().above(height + 1));
			Collections.reverse(layer);
		}

		return way.subList(0, wires + 2);
	}

	private static void strikeReachesCoil(GameTestHelper helper, int wires, int mostAtOnce) {
		List<BlockPos> way = longWay(wires);
		Set<BlockPos> holes = new HashSet<>(way);

		for (int y = 0; y < way.getLast().getY(); y += 2) {
			for (BlockPos pos : BlockPos.betweenClosed(0, y, 0, 7, y, 7)) {
				helper.setBlock(pos.immutable(), holes.contains(pos) ? Blocks.AIR : Blocks.STONE);
			}
		}

		for (int i = 0; i < way.size(); i++) {
			put(helper, new ItemStack(i == 0 ? ROD : i <= wires ? Lightning.COPPER_WIRE : Lightning.TESLA_COIL), way.get(i));
		}

		BlockPos coil = way.getLast();
		List<BlockPos> wire = way.subList(1, wires + 1);
		int[] most = {0};
		helper.onEachTick(() -> most[0] = Math.max(most[0], countLit(helper, wire)));
		LightningNetwork.strike(helper.getLevel(), helper.absolutePos(way.getFirst()));
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, true))
				.thenExecute(() -> {
					helper.assertTrue(helper.getTick() <= 60, "It took " + helper.getTick() + " ticks");
					helper.assertTrue(most[0] > 0 && most[0] <= mostAtOnce, most[0] + " of " + wires + " wires were lit at the same time");
				})
				.thenIdle(15)
				.thenExecute(() -> {
					helper.assertTrue(countLit(helper, wire) == 0, countLit(helper, wire) + " wires stay lit");
					helper.assertBlockProperty(coil, TeslaCoilBlock.LIT, true);
				})
				.thenSucceed();
	}

	private static int countLit(GameTestHelper helper, List<BlockPos> wire) {
		return (int) wire.stream().filter(pos -> helper.getBlockState(pos).getValue(CopperWireBlock.LIT)).count();
	}

	@GameTest(maxTicks = 100)
	public void lightningReachesCoilBehindThreeWires(GameTestHelper helper) {
		strikeReachesCoil(helper, 3, 3);
	}

	@GameTest(maxTicks = 100)
	public void lightningReachesCoilBehindThirtyWires(GameTestHelper helper) {
		strikeReachesCoil(helper, 30, 15);
	}

	@GameTest(maxTicks = 120, skyAccess = true)
	public void lightningReachesCoilBehindTwoHundredWires(GameTestHelper helper) {
		strikeReachesCoil(helper, 200, 100);
	}

	/** From the sky, through a real rod, to both sides. The battery shows that it only counts once. */
	@GameTest(maxTicks = 60)
	public void boltOnRodChargesCoilAndBattery(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 3, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		put(helper, Lightning.BATTERY, 5, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Lightning.TESLA_COIL, 1, 1, 3);
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		bolt.snapTo(helper.absoluteVec(new Vec3(3.5, 2.0, 3.5)));
		helper.getLevel().addFreshEntity(bolt);
		helper.runAfterDelay(45, () -> {
			helper.assertTrue(isLit(helper, 1, 1, 3), "The coil has no charge");
			helper.assertTrue(battery(helper, 5, 1, 3).getCharge() == BatteryBlockEntity.STRIKE, "The battery got " + battery(helper, 5, 1, 3).getCharge());
			helper.assertFalse(isLit(helper, 4, 1, 3) || isLit(helper, 2, 1, 3), "The wires stay lit");
			helper.succeed();
		});
	}

	/** A rod on a coil or beside it needs no wire, and lightning also finds a wire on top of the block that it hits. */
	@GameTest(maxTicks = 40)
	public void lightningFindsItsWayWithoutRodAndWire(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.TESLA_COIL, 1, 1, 1);
		put(helper, ROD, 1, 2, 1);
		strike(helper, 1, 2, 1);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 4);
		put(helper, Lightning.TESLA_COIL, 5, 1, 4);
		strike(helper, 4, 0, 4);
		put(helper, Lightning.TESLA_COIL, 1, 1, 6);
		strike(helper, 1, 1, 6);
		// Lightning in the grass next to a coil does nothing.
		put(helper, Lightning.TESLA_COIL, 6, 1, 1);
		strike(helper, 5, 0, 1);
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(isLit(helper, 1, 1, 1), "Under a rod");
			helper.assertTrue(isLit(helper, 5, 1, 4), "Beside a wire on the block that was hit");
			helper.assertTrue(isLit(helper, 1, 1, 6), "Hit directly");
			helper.assertFalse(isLit(helper, 6, 1, 1), "Beside the block that was hit");
			helper.succeed();
		});
	}

	/** Rod, wire, the switch, wire and coil in a row. */
	private static void buildSwitch(GameTestHelper helper, Block block) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 1, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, block, 3, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		put(helper, Lightning.TESLA_COIL, 5, 1, 3);
	}

	private static void assertSwitches(GameTestHelper helper, Runnable change) {
		boolean[] lit = {false, false};
		helper.onEachTick(() -> {
			lit[0] |= isLit(helper, 2, 1, 3);
			lit[1] |= isLit(helper, 4, 1, 3);
		});
		strike(helper, 1, 1, 3);
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					helper.assertTrue(lit[0], "Lightning should get as far as the switch");
					helper.assertFalse(lit[1] || isLit(helper, 5, 1, 3), "It should stop there");
					change.run();
					strike(helper, 1, 1, 3);
				}).thenIdle(25)
				.thenExecute(() -> {
					helper.assertTrue(lit[1] && isLit(helper, 5, 1, 3), "It should get through now");
					helper.assertFalse(isLit(helper, 2, 1, 3) || isLit(helper, 4, 1, 3), "The wires stay lit");
				}).thenSucceed();
	}

	@GameTest(maxTicks = 80)
	public void leverStopsLightningWhenOff(GameTestHelper helper) {
		buildSwitch(helper, Blocks.LEVER);
		assertSwitches(helper, () -> helper.pullLever(new BlockPos(3, 1, 3)));
	}

	@GameTest(maxTicks = 80)
	public void resistorStopsLightningWhenClosed(GameTestHelper helper) {
		buildSwitch(helper, Lightning.RESISTOR);
		assertSwitches(helper, () -> {
			helper.setBlock(new BlockPos(3, 1, 4), Blocks.REDSTONE_BLOCK);
			helper.setBlock(new BlockPos(3, 1, 4), Blocks.AIR);
		});
	}

	private static void assertResistor(GameTestHelper helper, boolean open, boolean powered, String when) {
		BlockState state = helper.getBlockState(RESISTOR);
		helper.assertTrue(state.getValue(ResistorBlock.OPEN) == open && state.getValue(ResistorBlock.POWERED) == powered, when + ": " + state);
	}

	@GameTest
	public void resistorChangesWithEachNewSignal(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos signal = new BlockPos(3, 1, 4);
		BlockPos second = new BlockPos(3, 1, 2);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		assertResistor(helper, false, false, "New");
		helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
		assertResistor(helper, true, true, "First signal");
		helper.setBlock(second, Blocks.REDSTONE_BLOCK);
		assertResistor(helper, true, true, "Another one at the same time");
		helper.setBlock(second, Blocks.AIR);
		assertResistor(helper, true, true, "One of two gone");
		helper.setBlock(signal, Blocks.AIR);
		assertResistor(helper, true, false, "Both gone");
		helper.setBlock(second, Blocks.STONE);
		assertResistor(helper, true, false, "Something without a signal");
		helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
		assertResistor(helper, false, true, "Second signal");
		helper.setBlock(signal, Blocks.AIR);
		assertResistor(helper, false, false, "Second signal gone");

		// Placed where there is a signal already.
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
		helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		assertResistor(helper, false, true, "Placed beside a signal");
		helper.setBlock(signal, Blocks.AIR);
		assertResistor(helper, false, false, "Its signal gone");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void resistorWorksWithButtonAndLever(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		put(helper, Blocks.STONE_BUTTON, 3, 1, 4);
		put(helper, Blocks.LEVER, 3, 1, 2);
		helper.pressButton(new BlockPos(3, 1, 4));
		assertResistor(helper, true, true, "Button pressed");
		helper.startSequence().thenIdle(30)
				.thenExecute(() -> {
					assertResistor(helper, true, false, "Button up again");
					helper.pullLever(new BlockPos(3, 1, 2));
					assertResistor(helper, false, true, "Lever on");
					helper.pullLever(new BlockPos(3, 1, 2));
					assertResistor(helper, false, false, "Lever off");
				}).thenSucceed();
	}

	@GameTest(maxTicks = 80)
	public void repeaterSwitchesResistorWithEachPulse(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.setYRot(Direction.NORTH.toYRot());
		put(helper, player, new ItemStack(Blocks.REPEATER), new BlockPos(3, 1, 4));
		BlockPos signal = new BlockPos(3, 1, 5);
		GameTestSequence sequence = helper.startSequence();

		for (int i = 1; i <= 3; i++) {
			String pulse = "Pulse " + i;
			boolean open = i % 2 == 1;
			sequence.thenExecute(() -> helper.setBlock(signal, Blocks.REDSTONE_BLOCK)).thenIdle(6)
					.thenExecute(() -> {
						assertResistor(helper, open, true, pulse);
						helper.setBlock(signal, Blocks.AIR);
					}).thenIdle(6)
					.thenExecute(() -> assertResistor(helper, open, false, pulse + " over"));
		}

		sequence.thenSucceed();
	}

	// Which way the resistor turns

	private static BlockState resistor(Direction.Axis axis) {
		return Lightning.RESISTOR.defaultBlockState().setValue(ResistorBlock.AXIS, axis);
	}

	private static Direction.Axis across(Direction.Axis axis) {
		return axis == X ? Z : X;
	}

	private static void assertAxis(GameTestHelper helper, Direction.Axis axis, String when) {
		BlockState state = helper.getBlockState(RESISTOR);
		helper.assertTrue(state.is(Lightning.RESISTOR) && state.getValue(ResistorBlock.AXIS) == axis, when + ": " + state);
	}

	/** Takes everything away again that stands on the ground. */
	private static void clear(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 2, 7)) {
			helper.setBlock(pos.immutable(), Blocks.AIR);
		}
	}

	@GameTest
	public void resistorFollowsTheLookOfWhoPlacesIt(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		for (Direction look : Direction.Plane.HORIZONTAL) {
			player.setYRot(look.toYRot());
			put(helper, player, new ItemStack(Lightning.RESISTOR), RESISTOR);
			assertAxis(helper, look.getAxis(), "Placed looking " + look);
			helper.setBlock(RESISTOR, Blocks.AIR);
			// What is there already matters more.
			put(helper, Lightning.COPPER_WIRE, 3, 1, 2);
			put(helper, player, new ItemStack(Lightning.RESISTOR), RESISTOR);
			assertAxis(helper, Z, "Placed south of a wire looking " + look);
			clear(helper);
		}

		helper.succeed();
	}

	@GameTest
	public void resistorTurnsToElectricity(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos beside = RESISTOR.relative(side);

			for (Block part : List.of(Lightning.COPPER_WIRE, Lightning.TESLA_COIL, Lightning.BATTERY, ROD, COPPER, Lightning.RESISTOR)) {
				helper.setBlock(RESISTOR, resistor(across(side.getAxis())));
				put(helper, new ItemStack(part), beside);
				assertAxis(helper, side.getAxis(), BuiltInRegistries.BLOCK.getKey(part) + " in the " + side);
				helper.setBlock(RESISTOR, Blocks.AIR);
				helper.setBlock(beside, Blocks.AIR);
			}

			// The wire has to notice when it turns.
			helper.setBlock(RESISTOR, resistor(across(side.getAxis())));
			put(helper, new ItemStack(Lightning.COPPER_WIRE), beside);
			WireSide[] sides = {NONE, NONE, NONE, NONE};
			sides[side.getOpposite().get2DDataValue()] = SIDE;
			assertWire(helper, beside.getX(), beside.getY(), beside.getZ(), sides[Direction.NORTH.get2DDataValue()], sides[Direction.EAST.get2DDataValue()],
					sides[Direction.SOUTH.get2DDataValue()], sides[Direction.WEST.get2DDataValue()], false);
			clear(helper);
		}

		helper.succeed();
	}

	@GameTest
	public void resistorTurnsToRedstone(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos beside = RESISTOR.relative(side);

			for (Block part : List.of(Blocks.REDSTONE_WIRE, Blocks.REPEATER, Blocks.COMPARATOR, Blocks.LEVER, Blocks.STONE_BUTTON, Blocks.REDSTONE_TORCH,
					Blocks.REDSTONE_BLOCK, Blocks.STONE_PRESSURE_PLATE, Blocks.OBSERVER, Blocks.TARGET)) {
				helper.setBlock(RESISTOR, resistor(side.getAxis()));
				put(helper, new ItemStack(part), beside);
				assertAxis(helper, across(side.getAxis()), BuiltInRegistries.BLOCK.getKey(part) + " in the " + side);
				helper.setBlock(RESISTOR, Blocks.AIR);
				helper.setBlock(beside, Blocks.AIR);
			}

			// A wire wins, even with redstone at the other end.
			helper.setBlock(RESISTOR, resistor(side.getAxis()));
			put(helper, new ItemStack(Blocks.REDSTONE_WIRE), beside);
			put(helper, new ItemStack(Lightning.COPPER_WIRE), RESISTOR.relative(side.getOpposite()));
			assertAxis(helper, side.getAxis(), "Wire opposite dust in the " + side);
			helper.setBlock(RESISTOR.relative(side.getOpposite()), Blocks.AIR);
			assertAxis(helper, across(side.getAxis()), "The wire gone again");
			clear(helper);
		}

		helper.succeed();
	}

	@GameTest
	public void resistorKeepsItsDirectionOnTie(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (Direction.Axis axis : List.of(X, Z)) {
			for (Block part : List.of(Lightning.COPPER_WIRE, Blocks.REDSTONE_WIRE)) {
				// The first one must not turn it: a wire at one of its ends, or dust at one of its redstone sides.
				boolean alongX = (axis == X) == (part == Lightning.COPPER_WIRE);
				BlockPos first = alongX ? RESISTOR.east() : RESISTOR.south();
				BlockPos second = alongX ? RESISTOR.south() : RESISTOR.east();
				helper.setBlock(RESISTOR, resistor(axis));
				put(helper, new ItemStack(part), first);
				assertAxis(helper, axis, "One side");
				put(helper, new ItemStack(part), second);
				assertAxis(helper, axis, "The same on both sides");
				helper.setBlock(second.above(), Blocks.STONE);
				helper.setBlock(RESISTOR.north(), Blocks.STONE);
				assertAxis(helper, axis, "Stone around it");
				helper.setBlock(first, Blocks.AIR);
				assertAxis(helper, across(axis), "Only the second one left");
				clear(helper);
			}
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void lightningOnlyUsesTheEndsOfResistor(GameTestHelper helper) {
		buildSwitch(helper, Lightning.RESISTOR);
		// A wire with a coil on each redstone side, a coil below and a rod above.
		put(helper, Lightning.COPPER_WIRE, 3, 1, 2);
		put(helper, Lightning.TESLA_COIL, 3, 1, 1);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 4);
		put(helper, Lightning.TESLA_COIL, 3, 1, 5);
		helper.setBlock(RESISTOR.below(), Lightning.TESLA_COIL);
		helper.setBlock(RESISTOR.above(), ROD);
		assertAxis(helper, X, "Wires on all sides");
		helper.setBlock(RESISTOR, resistor(X).setValue(ResistorBlock.OPEN, true));
		assertWire(helper, 2, 1, 3, NONE, SIDE, NONE, FAR, false);
		assertWire(helper, 4, 1, 3, NONE, SIDE, NONE, SIDE, false);
		assertWire(helper, 3, 1, 2, SIDE, NONE, NONE, NONE, false);
		assertWire(helper, 3, 1, 4, NONE, NONE, SIDE, NONE, false);

		boolean[] lit = {false, false};
		helper.onEachTick(() -> {
			lit[0] |= isLit(helper, 2, 1, 3) || isLit(helper, 4, 1, 3);
			lit[1] |= isLit(helper, 3, 1, 2) || isLit(helper, 3, 1, 4);
		});
		strike(helper, 1, 1, 3);
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					helper.assertTrue(lit[0] && isLit(helper, 5, 1, 3), "Lightning should run straight through");
					helper.assertFalse(lit[1] || isLit(helper, 3, 1, 1) || isLit(helper, 3, 1, 5), "It came out of a redstone side");
					helper.assertFalse(isLit(helper, 3, 0, 3), "It came out at the bottom");
					lit[0] = false;
					strike(helper, 3, 1, 2);
					strike(helper, 3, 1, 4);
					strike(helper, 3, 2, 3);
				}).thenIdle(25)
				.thenExecute(() -> {
					helper.assertTrue(lit[1] && isLit(helper, 3, 1, 1) && isLit(helper, 3, 1, 5), "The wires on the redstone sides should work");
					helper.assertFalse(lit[0], "Lightning got in from a redstone side or from above");
				}).thenSucceed();
	}

	/** Without a wire between them. */
	@GameTest(maxTicks = 60)
	public void lightningPassesResistorsInRow(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 1, 1, 3);
		put(helper, Lightning.RESISTOR, 2, 1, 3);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 4, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 4);

		for (BlockPos pos : List.of(RESISTOR.west(), RESISTOR)) {
			helper.assertBlockProperty(pos, ResistorBlock.AXIS, X);
			helper.setBlock(pos, resistor(X).setValue(ResistorBlock.OPEN, true));
		}

		strike(helper, 1, 1, 3);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(isLit(helper, 4, 1, 3), "The coil at the end");
			helper.assertFalse(isLit(helper, 3, 1, 4), "The coil on the redstone side");
			helper.succeed();
		});
	}

	/** A lever at one of its ends only leads lightning into it, and does not open or close it. */
	@GameTest(maxTicks = 60)
	public void leverLeadsIntoResistor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 1, 1, 3);
		put(helper, Blocks.LEVER, 2, 1, 3);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 4, 1, 3);
		assertAxis(helper, X, "Between a lever and a coil");
		helper.setBlock(RESISTOR, resistor(X).setValue(ResistorBlock.OPEN, true));
		strike(helper, 1, 1, 3);
		helper.startSequence().thenIdle(15)
				.thenExecute(() -> {
					helper.assertFalse(isLit(helper, 4, 1, 3), "The lever is off");
					helper.pullLever(RESISTOR.west());
					assertResistor(helper, true, false, "Lever on at an end");
					strike(helper, 1, 1, 3);
				}).thenIdle(15)
				.thenExecute(() -> helper.assertTrue(isLit(helper, 4, 1, 3), "The lever is on")).thenSucceed();
	}

	@GameTest(maxTicks = 120)
	public void resistorSwitchesFloor(GameTestHelper helper) {
		buildBatteryFloor(helper, Lightning.RESISTOR, COPPER);
		BlockPos signal = new BlockPos(1, 1, 4);
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					assertFloor(helper, 0);
					helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
				}).thenIdle(25)
				.thenExecute(() -> {
					assertFloor(helper, 36);
					helper.setBlock(signal, Blocks.AIR);
					helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
				}).thenIdle(30)
				.thenExecute(() -> assertFloor(helper, 0)).thenSucceed();
	}

	@GameTest
	public void resistorOnlyReadsSignalsFromTheSide(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		helper.setBlock(RESISTOR, resistor(X));
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);

		for (BlockPos pos : List.of(RESISTOR.west(), RESISTOR.above(), RESISTOR.below())) {
			helper.setBlock(pos, Blocks.REDSTONE_BLOCK);
			assertAxis(helper, X, "The wire should hold it");
			assertResistor(helper, false, false, "Signal at " + pos.toShortString());
			helper.setBlock(pos, Blocks.STONE);
		}

		// A lever on a block powers the block.
		for (Direction side : List.of(Direction.WEST, Direction.NORTH, Direction.SOUTH)) {
			BlockPos lever = RESISTOR.relative(side).above();
			boolean open = helper.getBlockState(RESISTOR).getValue(ResistorBlock.OPEN);
			boolean read = side != Direction.WEST;
			helper.setBlock(lever.below(), Blocks.STONE);
			put(helper, new ItemStack(Blocks.LEVER), lever);
			assertResistor(helper, open, false, "Lever off on the block in the " + side);
			helper.pullLever(lever);
			assertResistor(helper, open != read, read, "Lever on on the block in the " + side);
			helper.pullLever(lever);
			assertResistor(helper, open != read, false, "Lever off again on the block in the " + side);
		}

		helper.succeed();
	}

	private static void assertDust(GameTestHelper helper, BlockPos pos, Direction... sides) {
		BlockState state = helper.getBlockState(pos);

		for (Direction side : Direction.Plane.HORIZONTAL) {
			boolean connected = state.getValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side)).isConnected();
			helper.assertTrue(connected == List.of(sides).contains(side), "Dust at " + pos.toShortString() + " to the " + side + ": " + state);
		}
	}

	@GameTest
	public void dustBendsToTheSidesOfResistor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Blocks.REDSTONE_WIRE, 2, 1, 4);
		put(helper, Blocks.REDSTONE_WIRE, 3, 1, 4);
		put(helper, Blocks.REDSTONE_WIRE, 4, 1, 4);
		put(helper, Blocks.REDSTONE_WIRE, 4, 1, 3);
		put(helper, Blocks.REDSTONE_WIRE, 4, 1, 2);
		assertAxis(helper, X, "A wire and dust");
		assertDust(helper, new BlockPos(3, 1, 4), Direction.NORTH, Direction.EAST, Direction.WEST);
		assertDust(helper, new BlockPos(4, 1, 3), Direction.NORTH, Direction.SOUTH);
		put(helper, Blocks.REDSTONE_BLOCK, 1, 1, 4);
		assertResistor(helper, true, true, "Dust with a signal running past");
		helper.setBlock(new BlockPos(1, 1, 4), Blocks.AIR);
		assertResistor(helper, true, false, "The signal gone");

		// The dust has to notice when it turns.
		helper.setBlock(new BlockPos(2, 1, 3), Blocks.AIR);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.AIR);
		assertAxis(helper, X, "Only the dust in the south");
		put(helper, Lightning.COPPER_WIRE, 3, 1, 2);
		assertAxis(helper, Z, "A wire in the north");
		assertDust(helper, new BlockPos(3, 1, 4), Direction.EAST, Direction.WEST);
		helper.succeed();
	}

	@GameTest
	public void redstoneBlockBesideResistorOpensIt(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (Direction.Axis axis : List.of(X, Z)) {
				helper.setBlock(RESISTOR, resistor(axis));
				put(helper, new ItemStack(Blocks.REDSTONE_BLOCK), RESISTOR.relative(side));
				assertAxis(helper, across(side.getAxis()), "Redstone block in the " + side);
				assertResistor(helper, true, true, "Redstone block in the " + side + ", placed along " + axis);
				helper.setBlock(RESISTOR.relative(side), Blocks.AIR);
				assertResistor(helper, true, false, "The block gone");
				clear(helper);
			}
		}

		helper.succeed();
	}

	/** Even if it finds a signal at its new sides, or loses the one it had. */
	@GameTest
	public void turningDoesNotSwitchResistor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos signal = RESISTOR.south();
		put(helper, Blocks.REDSTONE_BLOCK, 3, 1, 4);
		put(helper, Lightning.RESISTOR, 3, 1, 3);
		assertAxis(helper, X, "Beside a redstone block");
		assertResistor(helper, false, true, "Placed beside a signal");
		put(helper, Lightning.COPPER_WIRE, 3, 1, 2);
		assertAxis(helper, Z, "A wire in the north");
		assertResistor(helper, false, false, "Turned away from the signal");
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		assertAxis(helper, X, "Another wire in the east");
		assertResistor(helper, false, true, "Turned back to the signal");
		helper.setBlock(RESISTOR.east(), Blocks.AIR);
		assertAxis(helper, Z, "That one gone");
		assertResistor(helper, false, false, "Turned away again");
		helper.setBlock(RESISTOR.north(), Blocks.AIR);
		assertAxis(helper, X, "Both gone");
		assertResistor(helper, false, true, "Still the same signal");
		helper.setBlock(signal, Blocks.AIR);
		helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
		assertResistor(helper, true, true, "A new signal");

		// Copper that carries a signal turns it, so that the copper is at one of its ends.
		clear(helper);
		put(helper, Blocks.REDSTONE_BLOCK, 3, 1, 0);
		put(helper, Blocks.REDSTONE_WIRE, 3, 1, 1);
		helper.setBlock(RESISTOR, resistor(X));
		put(helper, COPPER, 3, 1, 2);
		assertAxis(helper, Z, "Copper with a signal in the north");
		assertResistor(helper, false, false, "Copper with a signal in the north");
		helper.succeed();
	}

	@GameTest
	public void resistorTurnsWithItsStructure(GameTestHelper helper) {
		for (Direction.Axis axis : List.of(X, Z)) {
			BlockState state = resistor(axis).setValue(ResistorBlock.OPEN, true);

			for (Rotation rotation : Rotation.values()) {
				boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
				BlockState expected = state.setValue(ResistorBlock.AXIS, quarter ? across(axis) : axis);
				helper.assertTrue(state.rotate(rotation) == expected, rotation + " of " + state + " gave " + state.rotate(rotation));
			}

			for (Mirror mirror : Mirror.values()) {
				helper.assertTrue(state.mirror(mirror) == state, mirror + " of " + state + " gave " + state.mirror(mirror));
			}
		}

		helper.succeed();
	}

	/** It turns where it arrives, and stays as open as it was. */
	@GameTest(maxTicks = 40)
	public void pistonMovesResistor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 0);
		put(helper, Blocks.REDSTONE_BLOCK, 2, 1, 6);

		for (int z : new int[] {1, 5}) {
			helper.setBlock(new BlockPos(0, 1, z), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
			helper.setBlock(new BlockPos(1, 1, z), resistor(z == 1 ? X : Z).setValue(ResistorBlock.OPEN, true));
		}

		put(helper, Blocks.REDSTONE_BLOCK, 0, 1, 2);
		put(helper, Blocks.REDSTONE_BLOCK, 0, 1, 4);
		helper.runAfterDelay(10, () -> {
			BlockState besideWire = helper.getBlockState(new BlockPos(2, 1, 1));
			helper.assertTrue(besideWire == resistor(Z).setValue(ResistorBlock.OPEN, true), "Pushed beside a wire: " + besideWire);
			assertWire(helper, 2, 1, 0, NONE, NONE, SIDE, NONE, false);
			BlockState besideSignal = helper.getBlockState(new BlockPos(2, 1, 5));
			helper.assertTrue(besideSignal == resistor(X).setValue(ResistorBlock.OPEN, true).setValue(ResistorBlock.POWERED, true), "Pushed beside a signal: " + besideSignal);
			helper.succeed();
		});
	}

	/** Two that look at each other, and one in a ring of dust. */
	@GameTest(maxTicks = 40)
	public void resistorsComeToRest(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(6, 1, 6), resistor(X));
		helper.setBlock(new BlockPos(6, 1, 7), resistor(X));
		helper.assertBlockProperty(new BlockPos(6, 1, 6), ResistorBlock.AXIS, Z);
		helper.setBlock(RESISTOR, resistor(X));

		for (BlockPos pos : BlockPos.betweenClosed(2, 1, 2, 4, 1, 4)) {
			if (!pos.equals(RESISTOR)) {
				put(helper, new ItemStack(Blocks.REDSTONE_WIRE), pos.immutable());
			}
		}

		put(helper, Blocks.REDSTONE_BLOCK, 1, 1, 2);
		Direction.Axis axis = helper.getBlockState(RESISTOR).getValue(ResistorBlock.AXIS);
		assertResistor(helper, true, true, "Signal in the ring");
		List<BlockState> before = area(helper);
		helper.onEachTick(() -> helper.assertTrue(area(helper).equals(before), "Something goes on changing"));
		helper.runAfterDelay(20, () -> {
			assertAxis(helper, axis, "Dust on all sides");
			helper.succeed();
		});
	}

	private static List<BlockState> area(GameTestHelper helper) {
		return BlockPos.betweenClosedStream(0, 1, 0, 7, 1, 7).map(helper::getBlockState).toList();
	}

	/** By a command for example, or if the game was closed at the wrong moment. */
	@GameTest(maxTicks = 40)
	public void wirePlacedGlowingGoesOut(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(3, 1, 3), Lightning.COPPER_WIRE.defaultBlockState().setValue(CopperWireBlock.LIT, true));
		helper.assertTrue(isLit(helper, 3, 1, 3), "It should glow for a moment");
		helper.runAfterDelay(15, () -> {
			helper.assertFalse(isLit(helper, 3, 1, 3), "It glows forever");
			helper.succeed();
		});
	}

	/** Before a world is saved, lightning that is on its way arrives. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 40)
	public void lightningArrivesBeforeSaving(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (int x = 0; x <= 6; x++) {
			put(helper, Lightning.COPPER_WIRE, x, 1, 3);
		}

		put(helper, Lightning.TESLA_COIL, 7, 1, 3);
		helper.runAfterDelay(5, () -> {
			strike(helper, 0, 1, 3);
			helper.assertTrue(LightningNetwork.isRunning() && !isLit(helper, 7, 1, 3), "It should be on its way");
			LightningNetwork.finishAll();
			helper.assertTrue(!LightningNetwork.isRunning() && isLit(helper, 7, 1, 3), "It should have arrived");
		});
		helper.runAfterDelay(25, () -> {
			for (int x = 0; x <= 6; x++) {
				helper.assertFalse(isLit(helper, x, 1, 3), "The wires stay lit");
			}

			helper.succeed();
		});
	}

	// Batteries

	private static void assertGauge(GameTestHelper helper, int charge, int bars) {
		int found = battery(helper, 3, 1, 3).getCharge();
		helper.assertTrue(found == charge, "The battery has " + found + " instead of " + charge);
		helper.assertBlockProperty(new BlockPos(3, 1, 3), BatteryBlock.CHARGE, bars);
	}

	@GameTest
	public void twoStrikesFillBattery(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.BATTERY, 3, 1, 3);
		assertGauge(helper, 0, 0);
		helper.assertBlockProperty(new BlockPos(3, 1, 3), BatteryBlock.ON, true);
		strike(helper, 3, 1, 3);
		assertGauge(helper, 7 * 24000, 2);
		strike(helper, 3, 1, 3);
		assertGauge(helper, 14 * 24000, 4);
		strike(helper, 3, 1, 3);
		assertGauge(helper, 14 * 24000, 4);
		helper.succeed();
	}

	/** A battery at the west, a wire on a copper floor, and what is between the two. */
	private static void buildBatteryFloor(GameTestHelper helper, Block between, Block floor) {
		ground(helper, Blocks.STONE);
		fill(helper, floor, 2, 1, 7, 6);
		put(helper, Lightning.BATTERY, 0, 1, 3);
		put(helper, between, 1, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		strike(helper, 0, 1, 3);
	}

	private static List<ElectrifiedFloor> floors(GameTestHelper helper) {
		return helper.getEntities(Lightning.ELECTRIFIED_FLOOR);
	}

	private static int countOpen(ElectrifiedFloor floor) {
		int count = 0;

		for (int x = 0; x < ElectrifiedFloor.SIZE; x++) {
			for (int z = 0; z < ElectrifiedFloor.SIZE; z++) {
				count += floor.covers(x, z) ? 1 : 0;
			}
		}

		return count;
	}

	private static void assertFloor(GameTestHelper helper, int blocks) {
		List<ElectrifiedFloor> floors = floors(helper);
		helper.assertTrue(floors.size() == (blocks == 0 ? 0 : 1), floors.size() + " electrified floors");
		helper.assertTrue(blocks == 0 || countOpen(floors.getFirst()) == blocks, floors.isEmpty() ? "" : countOpen(floors.getFirst()) + " blocks instead of " + blocks);
	}

	/** One tick of charge for each tick of power. */
	@GameTest(maxTicks = 250)
	public void batteryOnlyRunsDownWhileItPowersFloor(GameTestHelper helper) {
		buildBatteryFloor(helper, Lightning.COPPER_WIRE, COPPER);
		BatteryBlockEntity battery = battery(helper, 0, 1, 3);
		int[] charge = {0};
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					assertFloor(helper, 36);
					helper.assertTrue(isLit(helper, 1, 1, 3) && isLit(helper, 2, 1, 3), "Wires should glow while power flows");
					charge[0] = battery.getCharge();
				}).thenExecuteFor(99, () -> assertFloor(helper, 36))
				.thenIdle(1)
				.thenExecute(() -> {
					int used = charge[0] - battery.getCharge();
					helper.assertTrue(used >= 90 && used <= 110, "Used " + used + " in 100 ticks");
					// Switched off with an empty hand.
					helper.useBlock(new BlockPos(0, 1, 3), helper.makeMockPlayer(GameType.SURVIVAL));
					helper.assertBlockProperty(new BlockPos(0, 1, 3), BatteryBlock.ON, false);
					charge[0] = battery.getCharge();
				}).thenIdle(30)
				.thenExecute(() -> {
					assertFloor(helper, 0);
					helper.assertFalse(isLit(helper, 1, 1, 3) || isLit(helper, 2, 1, 3), "The wires stay lit");
				}).thenIdle(30)
				.thenExecute(() -> helper.assertTrue(battery.getCharge() == charge[0], "It runs down while it is off")).thenSucceed();
	}

	@GameTest(maxTicks = 80)
	public void batteryKeepsItsChargeWithoutFloor(GameTestHelper helper) {
		buildBatteryFloor(helper, Lightning.COPPER_WIRE, Blocks.COPPER_BLOCK.weathering().oxidized());
		helper.runAfterDelay(60, () -> {
			assertFloor(helper, 0);
			helper.assertTrue(battery(helper, 0, 1, 3).getCharge() == BatteryBlockEntity.STRIKE, "It runs down for nothing");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120)
	public void leverSwitchesFloor(GameTestHelper helper) {
		buildBatteryFloor(helper, Blocks.LEVER, COPPER);
		BlockPos lever = new BlockPos(1, 1, 3);
		helper.startSequence().thenIdle(25)
				.thenExecute(() -> {
					assertFloor(helper, 0);
					helper.assertTrue(battery(helper, 0, 1, 3).getCharge() == BatteryBlockEntity.STRIKE, "It should not lose anything yet");
					helper.pullLever(lever);
				}).thenIdle(25)
				.thenExecute(() -> {
					assertFloor(helper, 36);
					helper.pullLever(lever);
				}).thenIdle(30)
				.thenExecute(() -> assertFloor(helper, 0)).thenSucceed();
	}

	/** Each coil costs a whole strike. One battery after the other: too many coils, half a strike, too little, and one that is off. */
	@GameTest(maxTicks = 120)
	public void batteryChargesCoils(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		int[][] batteries = {{0, 1}, {0, 5}, {6, 1}, {6, 4}};
		int[] charges = {BatteryBlockEntity.FULL, BatteryBlockEntity.STRIKE / 2, BatteryBlockEntity.STRIKE / 2 - 1, BatteryBlockEntity.FULL};

		for (int i = 0; i < charges.length; i++) {
			put(helper, Lightning.BATTERY, batteries[i][0], 1, batteries[i][1]);
			BlockPos pos = helper.absolutePos(new BlockPos(batteries[i][0], 1, batteries[i][1]));
			var server = helper.getLevel().getServer();
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "data merge block %d %d %d {charge:%d}".formatted(pos.getX(), pos.getY(), pos.getZ(), charges[i]));
		}

		BlockPos off = new BlockPos(6, 1, 4);
		helper.setBlock(off, helper.getBlockState(off).setValue(BatteryBlock.ON, false));

		for (int x = 1; x <= 3; x++) {
			put(helper, Lightning.COPPER_WIRE, x, 1, 1);
			put(helper, Lightning.TESLA_COIL, x, 1, 2);
		}

		// Without any wires.
		put(helper, Lightning.TESLA_COIL, 1, 1, 5);
		put(helper, Lightning.TESLA_COIL, 6, 1, 2);
		put(helper, Lightning.TESLA_COIL, 6, 1, 5);
		helper.runAfterDelay(100, () -> {
			int lit = (int) IntStream.rangeClosed(1, 3).filter(x -> isLit(helper, x, 1, 2)).count();
			helper.assertTrue(lit == 2 && battery(helper, 0, 1, 1).getCharge() == 0, "A full battery charged " + lit + " coils and has " + battery(helper, 0, 1, 1).getCharge() + " left");
			helper.assertTrue(isLit(helper, 1, 1, 5) && battery(helper, 0, 1, 5).getCharge() == 0, "Half a strike should be enough for the last coil");
			helper.assertTrue(!isLit(helper, 6, 1, 2) && battery(helper, 6, 1, 1).getCharge() == charges[2], "Less than half a strike is too little");
			helper.assertTrue(!isLit(helper, 6, 1, 5) && battery(helper, 6, 1, 4).getCharge() == charges[3], "It is off");
			helper.assertFalse(isLit(helper, 1, 1, 1) || isLit(helper, 2, 1, 1), "The wires stay lit");
			helper.succeed();
		});
	}

	/** The battery gets its strike first, and looks for coils before the same strike has reached the coil. */
	@GameTest(maxTicks = 120)
	public void batteryWaitsForLightningOnItsWay(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 0, 1, 3);

		for (int x = 1; x <= 6; x++) {
			put(helper, Lightning.COPPER_WIRE, x, 1, 3);
		}

		put(helper, Lightning.BATTERY, 1, 1, 4);
		put(helper, Lightning.TESLA_COIL, 7, 1, 3);
		helper.startSequence().thenIdle(2)
				.thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getGameTime() % 40 == 35, "Not yet"))
				.thenExecute(() -> strike(helper, 0, 1, 3))
				.thenIdle(45)
				.thenExecute(() -> {
					helper.assertTrue(isLit(helper, 7, 1, 3), "The coil should be charged");
					helper.assertTrue(battery(helper, 1, 1, 4).getCharge() == BatteryBlockEntity.STRIKE, "The battery has " + battery(helper, 1, 1, 4).getCharge());
				}).thenSucceed();
	}

	@GameTest(maxTicks = 140)
	public void leverSwitchesCoil(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.BATTERY, 1, 1, 3);
		put(helper, Blocks.LEVER, 2, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, 1, 1, 3);
		helper.startSequence().thenIdle(50)
				.thenExecute(() -> {
					helper.assertTrue(!isLit(helper, 3, 1, 3) && battery(helper, 1, 1, 3).getCharge() == BatteryBlockEntity.STRIKE, "The lever is off");
					helper.pullLever(new BlockPos(2, 1, 3));
				}).thenIdle(50)
				.thenExecute(() -> helper.assertTrue(isLit(helper, 3, 1, 3) && battery(helper, 1, 1, 3).getCharge() == 0, "The lever is on")).thenSucceed();
	}

	/** On two sides of the same floor. */
	@GameTest(maxTicks = 180)
	public void onlyOneOfTwoBatteriesPays(GameTestHelper helper) {
		buildBatteryFloor(helper, Lightning.COPPER_WIRE, COPPER);
		put(helper, Lightning.BATTERY, 4, 1, 0);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 1);
		strike(helper, 4, 1, 0);
		int[] charge = {0};
		helper.runAfterDelay(25, () -> charge[0] = battery(helper, 0, 1, 3).getCharge() + battery(helper, 4, 1, 0).getCharge());
		helper.runAfterDelay(125, () -> {
			assertFloor(helper, 36);
			int used = charge[0] - battery(helper, 0, 1, 3).getCharge() - battery(helper, 4, 1, 0).getCharge();
			helper.assertTrue(used >= 90 && used <= 110, "Both together used " + used + " in 100 ticks");
			helper.succeed();
		});
	}

	/** Batteries and coils can't be carried around with their charge, in survival or in creative mode. */
	@GameTest
	public void chargeIsLostWhenMoved(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos pos = new BlockPos(3, 1, 3);

		for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			player.setGameMode(mode);
			player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)));

			for (Block block : List.of(Lightning.BATTERY, Lightning.TESLA_COIL)) {
				put(helper, block, 3, 1, 3);
				strike(helper, 3, 1, 3);
				helper.assertTrue(block == Lightning.BATTERY ? battery(helper, 3, 1, 3).getCharge() == BatteryBlockEntity.STRIKE : isLit(helper, 3, 1, 3), block + " should be charged");
				player.gameMode.destroyBlock(helper.absolutePos(pos));
				helper.assertBlockPresent(Blocks.AIR, pos);
				List<ItemEntity> items = helper.getEntities(EntityTypes.ITEM);
				helper.assertTrue(items.size() == (mode == GameType.CREATIVE ? 0 : 1), mode + " dropped " + items.size() + " items from " + block);

				for (ItemEntity item : items) {
					ItemStack stack = item.getItem().copy();
					item.discard();
					helper.assertTrue(ItemStack.isSameItemSameComponents(stack, new ItemStack(block)) && stack.getCount() == 1, "It should be like a new one: " + stack + stack.getComponentsPatch());
					put(helper, stack, pos);
					helper.assertTrue(block == Lightning.BATTERY ? battery(helper, 3, 1, 3).getCharge() == 0 : !isLit(helper, 3, 1, 3), block + " should be empty");
					helper.setBlock(pos, Blocks.AIR);
				}
			}
		}

		// What someone in creative mode gets who picks a block with all of its data.
		put(helper, Lightning.BATTERY, 3, 1, 3);
		strike(helper, 3, 1, 3);
		TagValueOutput picked = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		BatteryBlockEntity full = battery(helper, 3, 1, 3);
		full.saveCustomOnly(picked);
		full.removeComponentsFromTag(picked);
		helper.assertTrue(full.getCharge() > 0 && !picked.buildResult().contains("charge"), "It would be carried away as " + picked.buildResult());
		helper.setBlock(pos, Blocks.AIR);

		// Batteries from older versions still have a charge, which does nothing any more.
		ItemStack old = new ItemStack(Lightning.BATTERY);
		old.set(Lightning.BATTERY_CHARGE, BatteryBlockEntity.STRIKE);
		put(helper, old, pos);
		assertGauge(helper, 0, 0);
		helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
		ItemStack dropped = helper.getEntities(EntityTypes.ITEM).getFirst().getItem();
		helper.assertTrue(ItemStack.isSameItemSameComponents(dropped, new ItemStack(Lightning.BATTERY)), "It should be like a new one: " + dropped.getComponentsPatch());
		helper.succeed();
	}

	@GameTest
	public void batteryKeepsItsChargeWhenSaved(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.BATTERY, 3, 1, 3);
		strike(helper, 3, 1, 3);
		BatteryBlockEntity battery = battery(helper, 3, 1, 3);
		var registries = helper.getLevel().registryAccess();
		BlockEntity loaded = BlockEntity.loadStatic(battery.getBlockPos(), battery.getBlockState(), battery.saveWithFullMetadata(registries), registries);
		helper.assertTrue(loaded instanceof BatteryBlockEntity other && other.getCharge() == BatteryBlockEntity.STRIKE, "It was loaded as " + loaded);
		helper.succeed();
	}

	// Metal floors

	@GameTest
	public void onlyShinyCopperIsElectrified(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<BlockPos> contact = List.of(helper.absolutePos(new BlockPos(3, 0, 3)));

		for (WeatheringCopperCollection<Block> floor : FLOORS) {
			for (WeatheringCopperCollection.ByState<Block> kind : List.of(floor.weathering(), floor.waxed())) {
				ground(helper, kind.unaffected());
				helper.assertTrue(ElectrifiedFloor.power(level, contact, 20) == 1, kind.unaffected() + " should work");
				assertFloor(helper, 36);
				floors(helper).forEach(ElectrifiedFloor::discard);

				for (Block old : List.of(kind.exposed(), kind.weathered(), kind.oxidized())) {
					ground(helper, old);
					helper.assertTrue(ElectrifiedFloor.power(level, contact, 20) == 0, old + " should not work");
					assertFloor(helper, 0);
				}
			}
		}

		helper.succeed();
	}

	@GameTest
	public void allMetalsAreElectrified(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<BlockPos> contact = List.of(helper.absolutePos(new BlockPos(3, 0, 3)));
		List<Block> metals = new ArrayList<>(METALS);
		// The tests pretend that this is the steel of another mod.
		metals.add(Blocks.DRIED_KELP_BLOCK);

		for (Block metal : metals) {
			ground(helper, metal);
			helper.assertTrue(ElectrifiedFloor.power(level, contact, 20) == 1, metal + " should work");
			assertFloor(helper, 36);
			floors(helper).forEach(ElectrifiedFloor::discard);
		}

		for (Block other : List.of(Blocks.STONE, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.LAPIS_BLOCK, Blocks.REDSTONE_BLOCK, Blocks.COAL_BLOCK, Blocks.QUARTZ_BLOCK, Blocks.IRON_ORE)) {
			ground(helper, other);
			helper.assertTrue(ElectrifiedFloor.power(level, contact, 20) == 0, other + " should not work");
			assertFloor(helper, 0);
		}

		// Different metals beside each other are one floor.
		ground(helper, Blocks.STONE);

		for (int x = 0; x < 6; x++) {
			fill(helper, metals.get(x), x, 0, x, 5);
		}

		helper.assertTrue(ElectrifiedFloor.power(level, contact, 20) == 1, "A floor of many metals should work");
		assertFloor(helper, 36);
		floors(helper).forEach(ElectrifiedFloor::discard);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void lightningElectrifiesIronFloor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		fill(helper, Blocks.IRON_BLOCK, 2, 1, 7, 6);
		put(helper, ROD, 0, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 1, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		strike(helper, 0, 1, 3);
		helper.runAfterDelay(20, () -> {
			assertFloor(helper, 36);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void batteryElectrifiesGoldFloor(GameTestHelper helper) {
		buildBatteryFloor(helper, Lightning.COPPER_WIRE, Blocks.GOLD_BLOCK);
		helper.runAfterDelay(25, () -> {
			assertFloor(helper, 36);
			helper.assertTrue(battery(helper, 0, 1, 3).getCharge() < BatteryBlockEntity.STRIKE, "It costs nothing");
			helper.succeed();
		});
	}

	/** The battery stands right on it. */
	@GameTest(maxTicks = 60)
	public void batteryElectrifiesNetheriteFloor(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		fill(helper, Blocks.NETHERITE_BLOCK, 1, 1, 6, 6);
		put(helper, Lightning.BATTERY, 3, 1, 3);
		strike(helper, 3, 1, 3);
		helper.runAfterDelay(25, () -> {
			assertFloor(helper, 35);
			helper.succeed();
		});
	}

	/** Always the best place for the square, and nothing that is not connected to it. */
	@GameTest
	public void floorTakesTheBestSquare(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ground(helper, COPPER);

		for (BlockPos contact : List.of(new BlockPos(0, 0, 0), new BlockPos(7, 0, 3), new BlockPos(4, 0, 7), new BlockPos(3, 0, 3))) {
			helper.assertTrue(ElectrifiedFloor.power(level, List.of(helper.absolutePos(contact)), 20) == 1, "One patch at " + contact.toShortString());
			assertFloor(helper, 36);
			ElectrifiedFloor floor = floors(helper).getFirst();
			BlockPos inside = helper.absolutePos(contact).subtract(floor.getCorner());
			helper.assertTrue(floor.covers(inside.getX(), inside.getZ()), "The patch should touch the wire at " + contact.toShortString());
			// Whatever powers it again finds the same patch.
			helper.assertTrue(ElectrifiedFloor.power(level, List.of(helper.absolutePos(contact)), 20) == 1 && floors(helper).equals(List.of(floor)), "It should stay the same patch");
			floor.discard();
		}

		// Two floors with a gap, and a hole in one of them.
		ground(helper, Blocks.STONE);
		fill(helper, COPPER, 0, 0, 3, 3);
		fill(helper, COPPER, 5, 0, 7, 7);
		helper.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
		BlockPos small = helper.absolutePos(new BlockPos(1, 0, 1));
		BlockPos narrow = helper.absolutePos(new BlockPos(6, 0, 1));
		helper.assertTrue(ElectrifiedFloor.power(level, List.of(small), 20) == 1, "The small one");
		assertFloor(helper, 15);
		floors(helper).forEach(ElectrifiedFloor::discard);
		helper.assertTrue(ElectrifiedFloor.power(level, List.of(narrow), 20) == 1, "The narrow one");
		assertFloor(helper, 18);
		helper.assertTrue(ElectrifiedFloor.power(level, List.of(small, narrow), 20) == 2 && floors(helper).size() == 2, "Both at once");
		floors(helper).forEach(ElectrifiedFloor::discard);
		helper.succeed();
	}

	/** A block in the middle is covered, or gets old, and works again later. */
	@GameTest(maxTicks = 60)
	public void coveredAndOldBlocksDropOut(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		fill(helper, COPPER, 1, 1, 6, 6);
		BlockPos block = new BlockPos(4, 0, 4);
		ElectrifiedFloor.power(helper.getLevel(), List.of(helper.absolutePos(new BlockPos(2, 0, 2))), 100);
		assertFloor(helper, 36);
		helper.setBlock(block.above(), Blocks.STONE);
		helper.startSequence().thenIdle(8)
				.thenExecute(() -> {
					assertFloor(helper, 35);
					helper.setBlock(block.above(), Blocks.AIR);
				}).thenIdle(8)
				.thenExecute(() -> {
					assertFloor(helper, 36);
					helper.setBlock(block, Blocks.COPPER_BLOCK.weathering().exposed());
				}).thenIdle(8)
				.thenExecute(() -> {
					assertFloor(helper, 35);
					helper.setBlock(block, COPPER);
				}).thenIdle(8)
				.thenExecute(() -> {
					assertFloor(helper, 36);
					fill(helper, Blocks.STONE, 1, 1, 6, 6);
				}).thenIdle(8)
				.thenExecute(() -> assertFloor(helper, 0)).thenSucceed();
	}

	private static void assertHurt(GameTestHelper helper, LivingEntity entity, float lost, String where) {
		float found = entity.getMaxHealth() - entity.getHealth();
		helper.assertTrue(found == lost, where + " lost " + found + " health instead of " + lost);
		helper.assertFalse(entity.hasEffect(MobEffects.SLOWNESS), where + " should not be slow");
		helper.assertTrue(lost > 0.0F || !ShockEffect.isShocked(entity), where + " should not be frozen");
	}

	/** One and a half damage twice a second without a break, for everyone with their feet on open metal. */
	@GameTest(maxTicks = 100)
	public void floorHurtsWhoStandsOnIt(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		fill(helper, COPPER, 0, 0, 5, 5);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 1);
		helper.setBlock(new BlockPos(1, 1, 4), Blocks.MOSS_CARPET);
		helper.setBlock(new BlockPos(4, 1, 4), Blocks.STONE);
		Mob open = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 1));
		Mob wire = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 1));
		Mob carpet = helper.spawnWithNoFreeWill(EntityTypes.PIG, new Vec3(1.5, 1.2, 4.5));
		Mob stone = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 2, 4));
		Mob beside = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(7, 1, 7));
		Mob late = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(7, 1, 0));
		ArmorStand stand = helper.spawn(EntityTypes.ARMOR_STAND, new BlockPos(3, 1, 3));
		ServerPlayer creative = helper.makeMockServerPlayerInLevel();
		creative.setGameMode(GameType.CREATIVE);
		creative.snapTo(helper.absoluteVec(new Vec3(5.5, 1.0, 0.5)));
		creative.setOnGround(true);
		Vec3 where = open.position();

		helper.startSequence().thenIdle(5)
				.thenExecute(() -> helper.assertTrue(ElectrifiedFloor.power(helper.getLevel(), List.of(helper.absolutePos(new BlockPos(3, 0, 1))), 35) == 1, "One patch"))
				.thenIdle(5)
				.thenExecute(() -> {
					assertHurt(helper, open, 1.5F, "On the copper");
					assertHurt(helper, wire, 1.5F, "On a wire on the copper");
					late.snapTo(helper.absoluteVec(new Vec3(5.5, 1.0, 3.5)));
				}).thenIdle(3)
				.thenExecute(() -> {
					assertHurt(helper, open, 1.5F, "Before the second hit the pig");
					assertHurt(helper, late, 1.5F, "Someone who comes between two hits");
				}).thenIdle(7)
				.thenExecute(() -> assertHurt(helper, open, 3.0F, "Half a second later the pig"))
				.thenIdle(10)
				.thenExecute(() -> {
					assertHurt(helper, open, 4.5F, "After one second the pig");
					assertHurt(helper, carpet, 0.0F, "On a carpet");
					assertHurt(helper, stone, 0.0F, "On a stone on the copper");
					assertHurt(helper, beside, 0.0F, "Beside the copper");
					assertHurt(helper, creative, 0.0F, "In creative mode");
					helper.assertTrue(stand.isAlive(), "The armor stand broke");
					helper.assertTrue(open.position().distanceTo(where) < 0.1, "The floor should not push anyone");
				}).thenIdle(35)
				.thenExecute(() -> {
					assertFloor(helper, 0);
					assertHurt(helper, open, 6.0F, "After the last hit the pig");
				}).thenSucceed();
	}

	/** Now and then, for half a second, and never right after the last time. Never a boss, and not whoever was just stunned by a weapon. */
	@GameTest(maxTicks = 460)
	public void floorSometimesFreezes(GameTestHelper helper) {
		ground(helper, COPPER);
		Mob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(1, 1, 1));
		Mob boss = helper.spawnWithNoFreeWill(EntityTypes.RAVAGER, new BlockPos(1, 1, 4));
		Mob stunned = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(4, 1, 4));
		Vec3 where = golem.position();
		// How long it was frozen each time, and how long it was free before that.
		List<Integer> frozen = new ArrayList<>();
		List<Integer> free = new ArrayList<>();
		int[] ticks = {0, 0};
		boolean[] was = {false, false};
		helper.assertTrue(ElectrifiedFloor.power(helper.getLevel(), List.of(helper.absolutePos(new BlockPos(2, 0, 2))), 500) == 1, "One patch");
		ChargedWeapons.shock(helper.getLevel(), stunned);
		helper.onEachTick(() -> {
			boolean now = ShockEffect.isShocked(golem);
			was[1] |= boss.getHealth() < boss.getMaxHealth();
			List.of(golem, boss, stunned).forEach(mob -> mob.setHealth(mob.getMaxHealth()));
			helper.assertFalse(ShockEffect.isShocked(boss), "A boss should not be frozen");
			helper.assertFalse(golem.hasEffect(MobEffects.SLOWNESS), "The floor should not slow anyone down");
			ticks[1]++;
			helper.assertTrue(ticks[1] <= ChargedWeapons.SHOCK_TICKS + 2 || ticks[1] >= ChargedWeapons.SHOCK_TICKS + ChargedWeapons.RECOVERY_TICKS - 2 || !ShockEffect.isShocked(stunned), "It was frozen right after a stun");

			if (now != was[0]) {
				(was[0] ? frozen : free).add(ticks[0]);
				ticks[0] = 0;
				was[0] = now;
			}

			ticks[0]++;
		});
		helper.runAfterDelay(440, () -> {
			helper.assertTrue(!frozen.isEmpty(), "It was never frozen");
			helper.assertTrue(frozen.stream().allMatch(time -> Math.abs(time - ChargedWeapons.FREEZE_TICKS) <= 1), "It was frozen for " + frozen);
			helper.assertTrue(free.stream().skip(1).allMatch(time -> time >= ElectrifiedFloor.Metal.NORMAL.pause() - 1), "It was only free for " + free);
			helper.assertTrue(was[1], "The floor should hurt a boss");
			helper.assertTrue(golem.position().distanceTo(where) < 0.1, "The floor should not push anyone");
			floors(helper).forEach(ElectrifiedFloor::discard);
			helper.succeed();
		});
	}

	private static void assertRatio(GameTestHelper helper, float found, float expected, float tolerance, String what) {
		helper.assertTrue(Math.abs(found - expected) <= tolerance, what + " froze " + found + " times as often as copper instead of " + expected);
	}

	/** Gold one and a half times and netherite twice as often as copper. Three golems stand on each of them, side by side. */
	@GameTest(maxTicks = 2500)
	public void betterMetalFreezesMoreOften(GameTestHelper helper) {
		float normal = ElectrifiedFloor.Metal.NORMAL.averageInterval();
		helper.assertTrue(normal == 40.0F, "Copper should freeze every two seconds, not every " + normal + " ticks");
		assertRatio(helper, normal / ElectrifiedFloor.Metal.GOLD.averageInterval(), 1.5F, 0.02F, "On average gold");
		assertRatio(helper, normal / ElectrifiedFloor.Metal.NETHERITE.averageInterval(), 2.0F, 0.02F, "On average netherite");
		helper.assertTrue(ElectrifiedFloor.Metal.of(Blocks.IRON_BLOCK.defaultBlockState()) == ElectrifiedFloor.Metal.NORMAL, "Iron should be like copper");
		helper.assertTrue(ElectrifiedFloor.Metal.of(Blocks.RAW_GOLD_BLOCK.defaultBlockState()) == ElectrifiedFloor.Metal.GOLD, "Raw gold should be like gold");

		ground(helper, Blocks.STONE);
		List<Block> metals = List.of(COPPER, Blocks.GOLD_BLOCK, Blocks.NETHERITE_BLOCK);
		List<Mob> golems = new ArrayList<>();
		int[] times = new int[metals.size()];
		boolean[] was = new boolean[9];

		for (int i = 0; i < metals.size(); i++) {
			fill(helper, metals.get(i), 2 * i, 0, 2 * i + 1, 5);

			for (int z = 0; z < 3; z++) {
				golems.add(helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new Vec3(2 * i + 0.8, 1.0, 2 * z + 0.8)));
			}
		}

		helper.assertTrue(ElectrifiedFloor.power(helper.getLevel(), List.of(helper.absolutePos(new BlockPos(2, 0, 2))), 3000) == 1, "One patch");
		assertFloor(helper, 36);
		helper.onEachTick(() -> {
			for (int i = 0; i < golems.size(); i++) {
				Mob golem = golems.get(i);
				boolean now = ShockEffect.isShocked(golem);
				times[i / 3] += now && !was[i] ? 1 : 0;
				was[i] = now;
				golem.setHealth(golem.getMaxHealth());
			}
		});
		helper.runAfterDelay(2400, () -> {
			System.out.println("STUNS in 2400 ticks on copper, gold and netherite: " + times[0] + ", " + times[1] + ", " + times[2]);
			// Chance decides, so this is not exact.
			assertRatio(helper, (float) times[1] / times[0], 1.5F, 0.3F, "Gold");
			assertRatio(helper, (float) times[2] / times[0], 2.0F, 0.3F, "Netherite");
			floors(helper).forEach(ElectrifiedFloor::discard);
			helper.succeed();
		});
	}

	/** Weapons still can stun someone who was only frozen by a floor. */
	@GameTest(maxTicks = 500)
	public void frozenCanBeStunned(GameTestHelper helper) {
		ground(helper, COPPER);
		Mob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(3, 1, 3));
		ElectrifiedFloor.power(helper.getLevel(), List.of(helper.absolutePos(new BlockPos(3, 0, 3))), 1000);
		helper.succeedWhen(() -> {
			golem.setHealth(golem.getMaxHealth());
			helper.assertTrue(ShockEffect.isShocked(golem), "Not frozen yet");
			helper.assertTrue(golem.getEffect(Lightning.SHOCKED).getDuration() <= ChargedWeapons.FREEZE_TICKS, "It is frozen for too long");
			helper.assertTrue(ChargedWeapons.canShock(golem), "It can't be stunned");
			ChargedWeapons.shock(helper.getLevel(), golem);
			helper.assertTrue(golem.getEffect(Lightning.SHOCKED).getDuration() == ChargedWeapons.SHOCK_TICKS, "It should be stunned for as long as always");
			floors(helper).forEach(ElectrifiedFloor::discard);
		});
	}

	/** Half a minute after a strike. */
	@GameTest(maxTicks = 700)
	public void struckFloorCoolsDown(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		fill(helper, COPPER, 2, 1, 7, 6);
		put(helper, ROD, 0, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 1, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 3, 1, 3);
		strike(helper, 0, 1, 3);
		helper.runAfterDelay(20, () -> {
			assertFloor(helper, 36);
			helper.assertFalse(isLit(helper, 1, 1, 3) || isLit(helper, 3, 1, 3), "The wires stay lit");
		});
		helper.runAfterDelay(590, () -> assertFloor(helper, 36));
		helper.runAfterDelay(630, () -> {
			assertFloor(helper, 0);
			helper.succeed();
		});
	}

	// Charged weapons

	private static int strikes(ItemStack stack) {
		LightningCharge charge = stack.get(Lightning.CHARGE);
		return charge == null ? 0 : charge.left();
	}

	@GameTest
	public void coilGivesHalfOfTheDurabilityLeft(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos coil = new BlockPos(3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		for (Item item : CHARGEABLE) {
			for (int damage : new int[] {0, new ItemStack(item).getMaxDamage() / 3, new ItemStack(item).getMaxDamage() - 1}) {
				ItemStack weapon = new ItemStack(item);
				weapon.setDamageValue(damage);
				player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
				helper.useBlock(coil, player);
				helper.assertFalse(weapon.has(Lightning.CHARGE), "A coil without a charge gave one to " + item);
				strike(helper, 3, 1, 3);
				helper.assertTrue(isLit(helper, 3, 1, 3), "The coil should be charged");
				helper.useBlock(coil, player);
				int expected = Math.max(1, (weapon.getMaxDamage() - damage) / 2);
				LightningCharge charge = weapon.get(Lightning.CHARGE);
				helper.assertTrue(charge != null && charge.left() == expected && charge.full() == expected, item + " with " + damage + " damage got " + charge + " instead of " + expected);
				helper.assertTrue(weapon.getDamageValue() == damage && player.getMainHandItem() == weapon, item + " changed");
				helper.assertFalse(isLit(helper, 3, 1, 3), "The charge should be used up");
			}
		}

		// A full one takes nothing, but one that was used does.
		ItemStack sword = player.getMainHandItem();
		sword.setDamageValue(0);
		ChargedWeapons.charge(sword);
		strike(helper, 3, 1, 3);
		helper.useBlock(coil, player);
		helper.assertTrue(isLit(helper, 3, 1, 3), "A full weapon should not use up the coil");
		int full = strikes(sword);
		sword.set(Lightning.CHARGE, new LightningCharge(full - 1, full));
		helper.useBlock(coil, player);
		helper.assertTrue(!isLit(helper, 3, 1, 3) && strikes(sword) == full, "It should be filled up again");
		helper.succeed();
	}

	@GameTest
	public void coilChargesTheOtherHand(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos coil = new BlockPos(3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, 3, 1, 3);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SPEAR));
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_SWORD));
		helper.useBlock(coil, player);
		helper.assertTrue(player.getOffhandItem().has(Lightning.CHARGE), "The sword in the other hand got nothing");
		helper.assertFalse(player.getMainHandItem().has(Lightning.CHARGE), "The diamond spear got a charge");
		helper.assertFalse(isLit(helper, 3, 1, 3), "The charge should be used up");
		helper.succeed();
	}

	@GameTest
	public void diamondStoneAndWoodTakeNoCharge(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos coil = new BlockPos(3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, 3, 1, 3);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);

		for (Item item : NOT_CHARGEABLE) {
			ItemStack weapon = new ItemStack(item);
			player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
			helper.assertFalse(ChargedWeapons.canCharge(weapon) || ChargedWeapons.charge(weapon), item + " can be charged");
			helper.useBlock(coil, player);
			helper.assertFalse(weapon.has(Lightning.CHARGE), item + " got a charge");
			helper.assertTrue(isLit(helper, 3, 1, 3), item + " used up the coil");
		}

		int chargeable = 0;

		for (Item item : BuiltInRegistries.ITEM) {
			chargeable += ChargedWeapons.canCharge(new ItemStack(item)) ? 1 : 0;
		}

		// And the hammer, which has its own tests.
		helper.assertTrue(chargeable == CHARGEABLE.size() + 1, chargeable + " items can be charged");
		helper.succeed();
	}

	@GameTest
	public void weaponKeepsItsChargeWhenSaved(GameTestHelper helper) {
		var json = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
		ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
		sword.set(Lightning.CHARGE, new LightningCharge(7, 1015));
		ItemStack loaded = ItemStack.CODEC.parse(json, ItemStack.CODEC.encodeStart(json, sword).getOrThrow()).getOrThrow();
		helper.assertTrue(ItemStack.isSameItemSameComponents(sword, loaded), "It was loaded as " + loaded.getComponentsPatch());
		helper.succeed();
	}

	private static ServerPlayer fighter(GameTestHelper helper, Item weapon, int strikes) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)));
		ItemStack stack = new ItemStack(weapon);
		stack.set(Lightning.CHARGE, new LightningCharge(strikes, 100));
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player;
	}

	/** So that it can be hit again right away. */
	private static void heal(LivingEntity mob) {
		mob.setHealth(mob.getMaxHealth());
		mob.damageCooldownTime = 0;
	}

	@GameTest
	public void everyBlowUsesOneStrike(GameTestHelper helper) {
		ground(helper, Blocks.STONE);

		for (Item weapon : List.of(Items.GOLDEN_SWORD, Items.IRON_AXE)) {
			ServerPlayer player = fighter(helper, weapon, 3);

			for (int left = 2; left >= 0; left--) {
				Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
				player.attack(husk);
				helper.assertTrue(husk.hasEffect(Lightning.SHOCKED), "The " + weapon + " should stun with " + (left + 1) + " strikes left");
				// It can't be hurt again so fast.
				player.attack(husk);
				helper.assertTrue(strikes(player.getMainHandItem()) == left, strikes(player.getMainHandItem()) + " strikes left on the " + weapon + " instead of " + left);
				husk.discard();
			}

			helper.assertFalse(player.getMainHandItem().has(Lightning.CHARGE), "The charge should be gone");
			Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
			player.attack(husk);
			helper.assertTrue(husk.getHealth() < husk.getMaxHealth() && !husk.hasEffect(Lightning.SHOCKED), "Without a charge it should be a weapon like any other");
			husk.discard();
		}

		// One that kills counts too.
		ServerPlayer player = fighter(helper, Items.IRON_SWORD, 5);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		husk.setHealth(0.01F);
		player.attack(husk);
		helper.assertTrue(!husk.isAlive() && strikes(player.getMainHandItem()) == 4, strikes(player.getMainHandItem()) + " strikes left after killing");
		helper.succeed();
	}

	/** Or a mob could never do anything against a charged weapon. */
	@GameTest(maxTicks = 160)
	public void mobsRecoverFromStuns(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerPlayer attacker = fighter(helper, Items.NETHERITE_SWORD, 5);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		Runnable hit = () -> {
			heal(husk);
			attacker.attack(husk);
			helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "The blow should hurt");
		};
		helper.startSequence().thenIdle(2)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(husk.hasEffect(Lightning.SHOCKED) && strikes(attacker.getMainHandItem()) == 4, "It should be stunned");
				}).thenIdle(15)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(husk.getEffect(Lightning.SHOCKED).getDuration() < 20, "The stun should not start over");
				}).thenIdle(20)
				.thenExecute(() -> {
					hit.run();
					helper.assertFalse(ShockEffect.isShocked(husk), "It should not be stunned again so soon");
					helper.assertTrue(strikes(attacker.getMainHandItem()) == 4, "That should not use up strikes");
				}).thenIdle(60)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(ShockEffect.isShocked(husk) && strikes(attacker.getMainHandItem()) == 3, "It should be stunned again after a while");
				}).thenSucceed();
	}

	@GameTest
	public void enchantedWeaponsHoldNoLightning(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos coil = new BlockPos(3, 1, 3);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		strike(helper, 3, 1, 3);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		var unbreaking = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING);

		for (Item item : CHARGEABLE) {
			ItemStack weapon = new ItemStack(item);
			weapon.enchant(unbreaking, 1);
			player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
			helper.useBlock(coil, player);
			helper.assertFalse(weapon.has(Lightning.CHARGE) || ChargedWeapons.charge(weapon), "An enchanted " + item + " got a charge");
			helper.assertTrue(isLit(helper, 3, 1, 3), "An enchanted " + item + " used up the coil");
		}

		// Nor does it help to charge it first.
		ServerPlayer fighter = fighter(helper, Items.IRON_SWORD, 5);
		ItemStack sword = fighter.getMainHandItem();
		sword.enchant(unbreaking, 1);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		fighter.attack(husk);
		helper.assertTrue(husk.getHealth() < husk.getMaxHealth() && !husk.hasEffect(Lightning.SHOCKED), "An enchanted sword should only hurt");
		helper.assertTrue(ChargedWeapons.chargeOf(sword) == null && strikes(sword) == 5, "Its lightning should sleep");
		EnchantmentHelper.setEnchantments(sword, ItemEnchantments.EMPTY);
		heal(husk);
		fighter.attack(husk);
		helper.assertTrue(husk.hasEffect(Lightning.SHOCKED) && strikes(sword) == 4, "Without the enchantment its lightning should be back");
		helper.succeed();
	}

	/** The charge of a spear goes through several mobs, and hurts some of them. */
	@GameTest
	public void spearUsesOneStrikeForEachMob(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerPlayer player = fighter(helper, Items.IRON_SPEAR, 10);
		Mob first = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		Mob second = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		Mob invulnerable = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 6));
		invulnerable.setPermanentlyInvulnerable(true);

		for (Mob mob : List.of(first, second, invulnerable)) {
			player.stabAttack(EquipmentSlot.MAINHAND, mob, 5.0F, true, true, true);
		}

		helper.assertTrue(first.hasEffect(Lightning.SHOCKED) && second.hasEffect(Lightning.SHOCKED), "Both should be stunned");
		helper.assertFalse(invulnerable.hasEffect(Lightning.SHOCKED), "It was not hurt");
		helper.assertTrue(strikes(player.getMainHandItem()) == 8, strikes(player.getMainHandItem()) + " strikes left instead of 8");
		helper.succeed();
	}

	@GameTest
	public void bossesAreNotStunned(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerPlayer player = fighter(helper, Items.NETHERITE_SWORD, 5);
		Mob ravager = helper.spawnWithNoFreeWill(EntityTypes.RAVAGER, new BlockPos(5, 1, 5));
		player.attack(ravager);
		helper.assertTrue(ravager.getHealth() < ravager.getMaxHealth(), "The blow should still hurt");
		helper.assertFalse(ravager.hasEffect(Lightning.SHOCKED), "A boss should not be stunned");
		helper.assertTrue(strikes(player.getMainHandItem()) == 5, "It should not use up a strike either");

		for (EntityType<?> boss : List.of(EntityTypes.WITHER, EntityTypes.WARDEN, EntityTypes.ENDER_DRAGON, EntityTypes.ELDER_GUARDIAN)) {
			helper.assertFalse(ChargedWeapons.canShock(boss.create(helper.getLevel(), EntitySpawnReason.COMMAND)), boss + " should not be stunned");
		}

		ArmorStand stand = helper.spawn(EntityTypes.ARMOR_STAND, new BlockPos(2, 1, 5));
		player.attack(stand);
		helper.assertTrue(strikes(player.getMainHandItem()) == 5, "An armor stand should not use up a strike");
		helper.succeed();
	}

	/** Another player who can be hurt. */
	private static ServerPlayer opponent(GameTestHelper helper, ItemStack stack) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)), 90.0F, 0.0F);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		// Or nothing could hurt them for the first seconds.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		// Nobody is at the other end of the connection to keep them going.
		helper.onEachTick(player::doTick);
		return player;
	}

	/** One and a half seconds, and then not again for three seconds, or the first blow would decide every fight. */
	@GameTest(maxTicks = 160)
	public void playersAreStunnedToo(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerPlayer attacker = fighter(helper, Items.NETHERITE_SWORD, 5);
		ServerPlayer target = opponent(helper, ItemStack.EMPTY);
		Runnable hit = () -> {
			heal(target);
			attacker.attack(target);
			helper.assertTrue(target.getHealth() < target.getMaxHealth(), "The blow should hurt");
		};
		helper.startSequence().thenIdle(2)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(target.hasEffect(Lightning.SHOCKED) && ShockEffect.isShocked(target), "The player should be stunned");
					helper.assertTrue(strikes(attacker.getMainHandItem()) == 4, "It should use up a strike");
					helper.assertTrue(helper.getEntities(Lightning.SHOCK_ARCS).size() == 1, "There should be lightning on the player");
				}).thenIdle(15)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(target.getEffect(Lightning.SHOCKED).getDuration() < 20, "The stun should not start over");
					helper.assertTrue(strikes(attacker.getMainHandItem()) == 4, "It should not use up a strike while the player is stunned");
				}).thenIdle(20)
				.thenExecute(() -> {
					helper.assertFalse(target.hasEffect(Lightning.SHOCKED) || ShockEffect.isShocked(target), "The stun should be over");
					hit.run();
					helper.assertFalse(ShockEffect.isShocked(target), "The player should not be stunned again so soon");
					helper.assertTrue(strikes(attacker.getMainHandItem()) == 4, "It should not use up a strike so soon");
				}).thenIdle(60)
				.thenExecute(() -> {
					hit.run();
					helper.assertTrue(ShockEffect.isShocked(target), "The player should be stunned again after a while");
					helper.assertTrue(strikes(attacker.getMainHandItem()) == 3, "It should use up a strike again");
				}).thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void stunnedPlayerCanDoNothing(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		BlockPos lever = new BlockPos(3, 1, 3);
		BlockPos plant = new BlockPos(4, 1, 2);
		helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
		helper.setBlock(plant.below(), Blocks.DIRT);
		helper.setBlock(plant, Blocks.SHORT_GRASS);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 4));
		ServerPlayer attacker = fighter(helper, Items.IRON_SWORD, 5);
		ServerPlayer target = opponent(helper, new ItemStack(Items.BOW));
		target.getInventory().add(new ItemStack(Items.ARROW, 5));
		target.startUsingItem(InteractionHand.MAIN_HAND);
		// Uses everything within reach, and returns how much of it worked.
		IntSupplier tryEverything = () -> {
			ServerLevel level = helper.getLevel();
			ItemStack snowballs = new ItemStack(Items.SNOWBALL, 5);
			target.setItemInHand(InteractionHand.MAIN_HAND, snowballs);
			heal(husk);
			target.attack(husk);
			target.gameMode.useItem(target, level, snowballs, InteractionHand.MAIN_HAND);
			target.gameMode.useItemOn(target, level, snowballs, InteractionHand.MAIN_HAND,
					new BlockHitResult(helper.absoluteVec(new Vec3(3.5, 1.2, 3.5)), Direction.UP, helper.absolutePos(lever), false));
			target.gameMode.handleBlockBreakAction(helper.absolutePos(plant), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, level.getMaxY(), 0);
			return (husk.getHealth() < husk.getMaxHealth() ? 1 : 0) + (snowballs.getCount() < 5 ? 1 : 0)
					+ (helper.getBlockState(lever).getValue(LeverBlock.POWERED) ? 1 : 0) + (helper.getBlockState(plant).isAir() ? 1 : 0);
		};
		helper.startSequence().thenIdle(12)
				.thenExecute(() -> {
					helper.assertTrue(target.isUsingItem(), "The player should draw the bow");
					attacker.attack(target);
					helper.assertTrue(ShockEffect.isShocked(target), "The player should be stunned");
					helper.assertFalse(target.isUsingItem(), "The player should let go of the bow");
					target.releaseUsingItem();
					helper.assertTrue(target.getInventory().countItem(Items.ARROW) == 5, "There should be no arrow");
					int worked = tryEverything.getAsInt();
					helper.assertTrue(worked == 0, worked + " of 4 things worked while the player was stunned");
				}).thenIdle(35)
				.thenExecute(() -> {
					int worked = tryEverything.getAsInt();
					helper.assertTrue(worked == 4, "Only " + worked + " of 4 things worked after that");
				}).thenSucceed();
	}

	/** Stabs do not go the same way as other attacks, and push someone away even if they do no harm. */
	@GameTest(maxTicks = 100)
	public void stunnedPlayerDoesNotStab(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 3));
		ServerPlayer attacker = fighter(helper, Items.IRON_SWORD, 5);
		ServerPlayer target = opponent(helper, new ItemStack(Items.IRON_SPEAR));
		target.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 3.5)), -90.0F, 0.0F);
		BooleanSupplier stab = () -> {
			husk.setDeltaMovement(Vec3.ZERO);
			target.getMainHandItem().get(DataComponents.PIERCING_WEAPON).attack(target, EquipmentSlot.MAINHAND);
			return husk.getDeltaMovement().horizontalDistance() > 0.01;
		};
		helper.startSequence().thenIdle(12)
				.thenExecute(() -> {
					attacker.attack(target);
					helper.assertTrue(ShockEffect.isShocked(target), "The player should be stunned");
					helper.assertFalse(stab.getAsBoolean(), "The stab should do nothing");
				}).thenIdle(40)
				.thenExecute(() -> helper.assertTrue(stab.getAsBoolean(), "The stab should work again")).thenSucceed();
	}

	/** Players who come back from death have the same id as before. */
	@GameTest(maxTicks = 40)
	public void lightningStaysWithTheDead(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Mob dead = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		fighter(helper, Items.IRON_SWORD, 5).attack(dead);
		helper.assertTrue(helper.getEntities(Lightning.SHOCK_ARCS).size() == 1, "There should be lightning");
		Mob alive = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
		helper.startSequence().thenExecuteAfter(1, () -> {
			dead.discard();
			alive.setId(dead.getId());
			alive.setNoAi(true);
			alive.snapTo(dead.position());
			level.addFreshEntity(alive);
		}).thenExecuteAfter(2, () -> {
			helper.assertTrue(level.getEntity(dead.getId()) == alive, "The other one should have the same id");
			helper.assertTrue(helper.getEntities(Lightning.SHOCK_ARCS).isEmpty(), "The lightning should be gone");
		}).thenSucceed();
	}

	/** Behind a shield, in creative mode and among friends nobody is hurt, and so nobody is stunned. */
	@GameTest(maxTicks = 60)
	public void onlyPlayersWhoAreHurtAreStunned(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		ServerPlayer attacker = fighter(helper, Items.IRON_SWORD, 5);
		ServerPlayer target = opponent(helper, new ItemStack(Items.SHIELD));
		target.startUsingItem(InteractionHand.MAIN_HAND);
		Consumer<String> assertNothing = who -> {
			attacker.attack(target);
			helper.assertFalse(ShockEffect.isShocked(target), who + " should not be stunned");
			helper.assertTrue(strikes(attacker.getMainHandItem()) == 5, who + " should not use up a strike");
		};
		helper.startSequence().thenIdle(12)
				.thenExecute(() -> {
					helper.assertTrue(target.isBlocking(), "The shield should be up");
					assertNothing.accept("Someone behind a shield");
					target.stopUsingItem();
					heal(target);
					target.setGameMode(GameType.CREATIVE);
					assertNothing.accept("Someone in creative mode");
					target.setGameMode(GameType.SURVIVAL);
					Scoreboard scoreboard = helper.getLevel().getScoreboard();
					PlayerTeam team = scoreboard.addPlayerTeam("friends");

					try {
						team.setAllowFriendlyFire(false);
						scoreboard.addPlayerToTeam(attacker.getScoreboardName(), team);
						scoreboard.addPlayerToTeam(target.getScoreboardName(), team);
						assertNothing.accept("A friend");
					} finally {
						scoreboard.removePlayerTeam(team);
					}

					attacker.attack(target);
					helper.assertTrue(ShockEffect.isShocked(target), "Anyone else should be stunned");
				}).thenSucceed();
	}

	/** Only players can use the charge of a weapon. */
	@GameTest
	public void mobsUseNoStrikes(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		Mob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(5, 1, 3));
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.set(Lightning.CHARGE, new LightningCharge(5, 100));
		husk.setItemSlot(EquipmentSlot.MAINHAND, sword);
		helper.assertTrue(husk.doHurtTarget(helper.getLevel(), golem), "It should hit");
		helper.assertTrue(strikes(husk.getMainHandItem()) == 5 && !golem.hasEffect(Lightning.SHOCKED), "It should hit like without a charge");
		helper.succeed();
	}

	@GameTest(maxTicks = 140)
	public void stunnedMobStandsStill(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(1, 1, 1));
		ServerPlayer player = fighter(helper, Items.IRON_SWORD, 5);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 6.5)));
		Vec3 target = helper.absoluteVec(new Vec3(6.5, 1.0, 6.5));
		Vec3 start = husk.position();
		Vec3[] stop = {null};
		// It wants to walk all the time.
		helper.onEachTick(() -> {
			if (husk.getNavigation().isDone()) {
				husk.getNavigation().moveTo(target.x, target.y, target.z, 1.0);
			}
		});
		helper.startSequence().thenIdle(20)
				.thenExecute(() -> {
					helper.assertTrue(husk.position().distanceTo(start) > 0.5, "It should walk");
					player.attack(husk);
					stop[0] = husk.position();
					helper.assertTrue(strikes(player.getMainHandItem()) == 4, "It was not hit");
				})
				.thenExecuteFor(28, () -> helper.assertTrue(husk.position().distanceTo(stop[0]) < 0.05, "It moved " + husk.position().distanceTo(stop[0]) + " blocks"))
				.thenIdle(30)
				.thenExecute(() -> {
					helper.assertFalse(husk.hasEffect(Lightning.SHOCKED), "The stun should be over");
					helper.assertTrue(husk.position().distanceTo(stop[0]) > 0.5, "It should walk on");
					helper.assertTrue(helper.getEntities(Lightning.SHOCK_ARCS).isEmpty(), "The lightning on it should be gone");
				}).thenSucceed();
	}

	@GameTest(maxTicks = 260)
	public void stunnedMobDoesNotAttack(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Mob husk = helper.spawn(EntityTypes.HUSK, new BlockPos(3, 1, 3));
		Mob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(5, 1, 3));
		helper.onEachTick(() -> husk.setTarget(golem));
		ChargedWeapons.shock(helper.getLevel(), husk);
		helper.startSequence()
				.thenExecuteFor(ChargedWeapons.SHOCK_TICKS - 2, () -> helper.assertTrue(golem.getHealth() == golem.getMaxHealth(), "It attacked while it was stunned"))
				.thenWaitUntil(() -> helper.assertTrue(golem.getHealth() < golem.getMaxHealth(), "It should attack again after that"))
				.thenSucceed();
	}

	@GameTest(maxTicks = 40)
	public void stunnedMobStillFalls(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 5, 3));
		ChargedWeapons.shock(helper.getLevel(), husk);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(husk.onGround() && helper.relativeVec(husk.position()).y < 1.01, "It hangs in the air at " + helper.relativeVec(husk.position()));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void stunnedCreeperDoesNotExplode(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		Creeper creeper = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, new BlockPos(3, 1, 3));
		creeper.ignite();
		helper.startSequence().thenIdle(20)
				.thenExecute(() -> {
					helper.assertTrue(creeper.isAlive() && creeper.getSwelling(1.0F) > 0.4F, "It should be about to explode");
					ChargedWeapons.shock(helper.getLevel(), creeper);
				}).thenIdle(26)
				.thenExecute(() -> {
					helper.assertTrue(creeper.isAlive(), "It exploded");
					helper.assertTrue(creeper.getSwelling(1.0F) == 0.0F, "It should have calmed down");
					creeper.discard();
				}).thenSucceed();
	}

	// The lightning ball

	private static void throwBall(GameTestHelper helper, Vec3 from, Vec3 to) {
		LightningBall ball = new LightningBall(Lightning.THROWN_LIGHTNING_BALL, helper.getLevel());
		Vec3 start = helper.absoluteVec(from);
		Vec3 way = helper.absoluteVec(to).subtract(start);
		ball.setPos(start);
		ball.shoot(way.x, way.y, way.z, 1.5F, 0.0F);
		helper.getLevel().addFreshEntity(ball);
	}

	/** A rod, a wire and a battery, which counts how often lightning came. */
	private static void assertBallStrikesOnce(GameTestHelper helper, Vec3 from, Vec3 to) {
		ground(helper, Blocks.STONE);
		put(helper, ROD, 3, 1, 3);
		put(helper, Lightning.COPPER_WIRE, 4, 1, 3);
		put(helper, Lightning.BATTERY, 5, 1, 3);
		Set<Integer> bolts = new HashSet<>();
		helper.onEachTick(() -> helper.getEntities(EntityTypes.LIGHTNING_BOLT).forEach(bolt -> bolts.add(bolt.getId())));
		throwBall(helper, from, to);
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(helper.getEntities(Lightning.THROWN_LIGHTNING_BALL).isEmpty(), "The ball is still there");
			helper.assertTrue(bolts.size() == 1, bolts.size() + " bolts of lightning");
			int charge = battery(helper, 5, 1, 3).getCharge();
			helper.assertTrue(charge == BatteryBlockEntity.STRIKE, "The battery got " + (float) charge / BatteryBlockEntity.STRIKE + " strikes");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 70)
	public void ballHitsRod(GameTestHelper helper) {
		assertBallStrikesOnce(helper, new Vec3(3.5, 6.0, 3.5), new Vec3(3.5, 2.0, 3.5));
	}

	/** Thrown from the side with the wire, it has to strike the rod and not the wire, or wires on other sides get nothing. */
	@GameTest(maxTicks = 70)
	public void ballHitsRodFromTheSideOfItsWire(GameTestHelper helper) {
		put(helper, Blocks.STONE, 2, 0, 3);
		put(helper, Blocks.STONE, 1, 0, 3);
		put(helper, Lightning.COPPER_WIRE, 2, 1, 3);
		put(helper, Lightning.TESLA_COIL, 1, 1, 3);
		assertBallStrikesOnce(helper, new Vec3(6.5, 3.2, 3.5), new Vec3(3.5, 1.6, 3.5));
		helper.runAfterDelay(49, () -> helper.assertTrue(isLit(helper, 1, 1, 3), "The coil on the other side of the rod got nothing"));
	}

	@GameTest(maxTicks = 70)
	public void ballLandsTwoBlocksFromRod(GameTestHelper helper) {
		assertBallStrikesOnce(helper, new Vec3(1.5, 6.0, 3.5), new Vec3(1.5, 1.0, 3.5));
	}

	@GameTest(maxTicks = 70)
	public void ballHitsWire(GameTestHelper helper) {
		assertBallStrikesOnce(helper, new Vec3(4.5, 6.0, 3.5), new Vec3(4.5, 1.0, 3.5));
	}

	@GameTest(maxTicks = 70)
	public void ballHitsBattery(GameTestHelper helper) {
		assertBallStrikesOnce(helper, new Vec3(5.5, 6.0, 3.5), new Vec3(5.5, 2.0, 3.5));
	}

	@GameTest(maxTicks = 70)
	public void ballHitsRodUnderRoof(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 4, 0, 7, 4, 7)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		assertBallStrikesOnce(helper, new Vec3(3.5, 2.6, 6.5), new Vec3(3.5, 1.6, 3.5));
	}

	@GameTest(maxTicks = 50)
	public void ballChargesCoil(GameTestHelper helper) {
		ground(helper, Blocks.STONE);
		put(helper, Lightning.TESLA_COIL, 3, 1, 3);
		throwBall(helper, new Vec3(3.5, 6.0, 3.5), new Vec3(3.5, 2.0, 3.5));
		helper.succeedWhen(() -> helper.assertTrue(isLit(helper, 3, 1, 3), "The coil has no charge"));
	}
}
