package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Deposit;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanMetal;
import qualityoflife.coffee.RiverGlints;
import qualityoflife.coffee.RiverStretch;
import qualityoflife.coffee.Scoop;

/** Panning for gold and iron in the water of rivers. */
public class PanningTest {
	/** Water in a small river, and a place on its bank for the pan. */
	static final BlockPos RIVER = new BlockPos(1, 1, 1);
	static final BlockPos BANK = new BlockPos(4, 1, 4);
	private static final Vec3 SURFACE = new Vec3(1.8, 1.889, 1.5);
	/** In another corner of the test, as far away from the water as the nearest land that counts. */
	private static final BlockPos LAND = new BlockPos(6, 0, 6);
	/** Without the blocks beside it noticing anything. */
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final Vec3 STANDING = new Vec3(3.1, 2.0, 1.5);
	/** For how long they look at the river. */
	private static final int MINUTES = 5;
	private static final String EMPTY = "This part of the river is empty. Try further along or come back later";
	private static final String NOTHING = "There is no gold or iron in this river";
	private static final String BELOW = "Your head has to be above the water to pan";

	/** Someone with two pans who stands at a river near a mesa and looks at the water. */
	static CoffeeTest.Reader start(GameTestHelper helper) {
		setBiomeOfWater(helper, Biomes.RIVER);
		setBiome(helper, LAND, Biomes.BADLANDS);
		dig(helper);
		return wade(helper, STANDING, SURFACE);
	}

	/** A pool of two by two blocks in stone. Nobody has taken anything out of it, also if another test was here before. */
	static void dig(GameTestHelper helper) {
		refill(helper);
		empty(helper);
		CoffeeTest.ground(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		BlockPos.betweenClosed(1, 1, 1, 2, 1, 2).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
	}

	/** A whole pool with so much water in it. */
	static void fill(GameTestHelper helper, int depth) {
		refill(helper);
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7;
			helper.setBlock(pos.immutable(), pos.getY() > depth ? Blocks.AIR : wall ? Blocks.STONE : Blocks.WATER);
		});
	}

	private static CoffeeTest.Reader wade(GameTestHelper helper, Vec3 at, Vec3 to) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Coffee.PAN, 2));
		player.snapTo(helper.absoluteVec(at));
		look(helper, player, to);
		return player;
	}

	static void look(GameTestHelper helper, ServerPlayer player, Vec3 at) {
		Vec3 way = helper.absoluteVec(at).subtract(player.getEyePosition());
		player.snapTo(player.position(), (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	static void lookAtRiver(GameTestHelper helper, ServerPlayer player) {
		look(helper, player, SURFACE);
	}

	private static void lookUp(ServerPlayer player) {
		player.snapTo(player.position(), 0.0F, -90.0F);
	}

	static void hold(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.doTick();
		}
	}

	/** Clicks like the game of a player. It looks through water, so it finds the bed of a river, or nothing. */
	static void click(GameTestHelper helper, ServerPlayer player, InteractionHand hand) {
		ServerLevel level = helper.getLevel();
		Vec3 eyes = player.getEyePosition();
		ItemStack stack = player.getItemInHand(hand);
		BlockHitResult hit = level.clip(new ClipContext(eyes, eyes.add(player.getLookAngle().scale(player.blockInteractionRange())), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		InteractionResult result = hit.getType() == HitResult.Type.BLOCK ? player.gameMode.useItemOn(player, level, stack, hand, hit) : InteractionResult.PASS;

		if (result instanceof InteractionResult.Pass) {
			player.gameMode.useItem(player, level, stack, hand);
		}
	}

	static void click(GameTestHelper helper, ServerPlayer player) {
		click(helper, player, InteractionHand.MAIN_HAND);
	}

	/** Goes on until one more scoop is out of the river, and returns how many ticks that took. */
	static int scoop(GameTestHelper helper, ServerPlayer player) {
		if (!player.isUsingItem()) {
			click(helper, player);
		}

		int before = taken(helper);
		int ticks = 0;

		while (taken(helper) == before) {
			hold(player, 1);
			ticks++;
			helper.assertTrue(ticks <= 2 * Scoop.TICKS, "They don't pan");
		}

		return ticks;
	}

	private static @Nullable Deposit deposit(GameTestHelper helper) {
		return Deposit.at(helper.getLevel(), helper.absolutePos(RIVER));
	}

	private static LevelChunk chunk(GameTestHelper helper) {
		return helper.getLevel().getChunkAt(helper.absolutePos(RIVER));
	}

	/** How many scoops were missing when somebody last took one. */
	static int taken(GameTestHelper helper) {
		RiverStretch stretch = chunk(helper).getAttached(RiverStretch.ATTACHMENT);
		return stretch == null ? 0 : stretch.taken();
	}

	static void refill(GameTestHelper helper) {
		chunk(helper).removeAttached(RiverStretch.ATTACHMENT);
	}

	/** As if that many had been taken so many ticks ago, when the clock showed this. */
	private static void pretend(GameTestHelper helper, int taken, long ticksAgo, long clock) {
		chunk(helper).setAttached(RiverStretch.ATTACHMENT, new RiverStretch(taken, taken == RiverStretch.SCOOPS, clock, helper.getLevel().getGameTime() - ticksAgo));
	}

	private static boolean isEmpty(GameTestHelper helper) {
		return RiverStretch.isEmpty(helper.getLevel(), helper.absolutePos(RIVER));
	}

	/** What lies in a pan. */
	static Map<Metal, Integer> metal(ItemStack pan) {
		PanMetal metal = pan.get(Coffee.PAN_METAL);
		return metal == null ? Map.of() : metal.pieces();
	}

	/** Does something in a river, and these biomes are this far away from it. The tests can be in a desert, so for that long everything else around is plains. */
	static void inRiver(GameTestHelper helper, Map<BlockPos, ResourceKey<Biome>> biomes, Runnable test) {
		ServerLevel level = helper.getLevel();
		Holder<Biome> plains = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
		Map<ChunkAccess, List<Holder<Biome>>> before = new HashMap<>();
		ChunkPos.rangeClosed(ChunkPos.containing(helper.absolutePos(RIVER)), 5).map(pos -> level.getChunk(pos.x(), pos.z())).forEach(chunk -> {
			List<Holder<Biome>> there = new ArrayList<>();
			before.put(chunk, there);
			chunk.fillBiomesFromNoise((x, y, z) -> {
				there.add(chunk.getNoiseBiome(x, y, z));
				return plains;
			});
		});

		try {
			setBiomeOfWater(helper, Biomes.RIVER);
			biomes.forEach((way, biome) -> setBiome(helper, way, biome));
			test.run();
		} finally {
			before.forEach((chunk, there) -> {
				Iterator<Holder<Biome>> next = there.iterator();
				chunk.fillBiomesFromNoise((x, y, z) -> next.next());
			});
		}
	}

	/** So much of it that every block of a pool has it at the same distance. */
	private static Map<BlockPos, ResourceKey<Biome>> wide(ResourceKey<Biome> biome, int height) {
		Map<BlockPos, ResourceKey<Biome>> biomes = new HashMap<>();
		BlockPos.betweenClosed(-3, 0, 2, 3, 1, 5).forEach(pos -> biomes.put(pos.multiply(4).above(height), biome));
		return biomes;
	}

	/** The borders of biomes are blurred, so this begins outside of the test. */
	private static void setBiomeOfWater(GameTestHelper helper, ResourceKey<Biome> biome) {
		ServerLevel level = helper.getLevel();
		BlockPos from = helper.absolutePos(new BlockPos(-4, 0, -4));
		BlockPos to = helper.absolutePos(new BlockPos(7, 7, 7));
		// The command does not load anything.
		ChunkPos.rangeClosed(ChunkPos.containing(from), ChunkPos.containing(to)).forEach(pos -> level.getChunk(pos.x(), pos.z()));
		CoffeeTest.command(helper, "fillbiome %d %d %d %d %d %d %s".formatted(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(), biome.identifier()));
		helper.assertTrue(level.getBiome(helper.absolutePos(RIVER)).is(biome), "The water is not in " + biome.identifier());
	}

	static void setBiome(GameTestHelper helper, BlockPos way, ResourceKey<Biome> biome) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(RIVER).offset(way);
		// The command does not load it.
		level.getChunk(pos);
		CoffeeTest.command(helper, "fillbiome %1$d %2$d %3$d %1$d %2$d %3$d %4$s".formatted(pos.getX(), pos.getY(), pos.getZ(), biome.identifier()));
		helper.assertTrue(level.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ())).is(biome),
				"There is no " + biome.identifier() + " " + way.toShortString() + " away");
	}

	static void empty(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
	}

	static void end(GameTestHelper helper, ServerPlayer player) {
		CoffeeTest.leave(player);
		helper.killAllEntitiesOfClass(ItemEntity.class);
		setBiomeOfWater(helper, Biomes.PLAINS);
		refill(helper);
	}

	private static void assertPans(GameTestHelper helper, CoffeeTest.Reader player, String where) {
		click(helper, player);
		helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens " + where);
		hold(player, 1);
		helper.assertTrue(Scoop.of(player) != null, "There is no scoop " + where);
		hold(player, Scoop.FIND_TICKS - 1);
		helper.assertTrue(taken(helper) == 0 && metal(player.getMainHandItem()).isEmpty(), "It was too fast " + where);
		hold(player, 1);
		helper.assertTrue(taken(helper) == 1 && !metal(player.getMainHandItem()).isEmpty(), "There is nothing in the pan " + where);
		assertNoPanAround(helper, where);
		player.releaseUsingItem();
		helper.assertTrue(Scoop.of(player) == null && !player.hasAttached(Scoop.ATTACHMENT), "It goes on after letting go " + where);
	}

	private static void assertNoPanAround(GameTestHelper helper, String where) {
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> helper.assertTrue(!helper.getBlockState(pos).is(Coffee.PAN), "They put it down " + where + ", at " + pos.toShortString()));
	}

	// Panning

	/** One scoop after the other without letting go. What they find stays in the pan, and the water stays in the river. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void pansWhileHeld(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		PanningLuck.find(new Deposit.Find(Metal.GOLD_NUGGET, 2));
		click(helper, player);
		helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens");
		hold(player, 1);

		for (int scoop = 1; scoop <= 3; scoop++) {
			Scoop shown = Scoop.of(player);
			helper.assertTrue(shown != null && shown.number() == scoop, "They see " + shown);
			Vec3 water = helper.relativeVec(shown.water());
			helper.assertTrue(water.distanceTo(SURFACE) < 0.01, "The pan goes in at " + water);
			hold(player, Scoop.FIND_TICKS - 1);
			helper.assertTrue(taken(helper) == scoop - 1, "It was too fast");
			hold(player, 1);
			helper.assertTrue(taken(helper) == scoop, "It took no scoop out of the river");
			helper.assertTrue(metal(player.getMainHandItem()).equals(Map.of(Metal.GOLD_NUGGET, 2 * scoop)), "There is " + metal(player.getMainHandItem()) + " in the pan");
			helper.assertTrue(player.message.equals("Found 2 gold nuggets"), "It says " + player.message);
			hold(player, Scoop.TICKS - Scoop.FIND_TICKS);
		}

		helper.assertTrue(player.isUsingItem(), "It stopped");
		helper.assertTrue(player.getInventory().countItem(Coffee.PAN.asItem()) == 2 && !player.getMainHandItem().isDamaged(), "It took the pan");
		helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "On the ground there are " + CoffeeTest.items(helper));
		BlockPos.betweenClosed(1, 1, 1, 2, 1, 2).forEach(pos -> helper.assertTrue(helper.getBlockState(pos).is(Blocks.WATER) && helper.getBlockState(pos).getFluidState().isSource(), "The river lost water"));
		PanningLuck.end();
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	/** Letting go, looking away or taking something else into the hand ends a scoop, and it doesn't count. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void startsOver(GameTestHelper helper) {
		Map<String, Consumer<CoffeeTest.Reader>> ways = Map.of(
				"letting go", ServerPlayer::releaseUsingItem,
				"looking up", player -> {
					lookUp(player);
					hold(player, 1);
					helper.assertTrue(player.isUsingItem() && Scoop.of(player) == null, "They pan in the sky");
					lookAtRiver(helper, player);
				},
				"looking at the bank", player -> {
					look(helper, player, Vec3.atBottomCenterOf(BANK.above()));
					hold(player, 20);
					helper.assertTrue(player.isUsingItem() && Scoop.of(player) == null, "They pan in the ground");
					assertNoPanAround(helper, "while the button is held");
					lookAtRiver(helper, player);
				},
				"another slot", player -> {
					player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
					helper.assertTrue(Scoop.of(player) == null, "They pan without a pan");
					player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(0));
				});
		PanningLuck.find(new Deposit.Find(Metal.GOLD_NUGGET, 1));

		ways.forEach((name, way) -> {
			CoffeeTest.Reader player = start(helper);
			click(helper, player);
			hold(player, Scoop.FIND_TICKS);
			way.accept(player);

			if (!player.isUsingItem()) {
				click(helper, player);
			}

			hold(player, Scoop.FIND_TICKS);
			helper.assertTrue(taken(helper) == 0 && metal(player.getMainHandItem()).isEmpty(), "After " + name + " it did not start over");
			scoop(helper, player);
			helper.assertTrue(metal(player.getMainHandItem()).equals(Map.of(Metal.GOLD_NUGGET, 1)), "After " + name + " there is " + metal(player.getMainHandItem()) + " in the pan");

			// Clicking again after something was found isn't any faster.
			player.releaseUsingItem();
			int ticks = scoop(helper, player);
			helper.assertTrue(ticks >= Scoop.TICKS && ticks <= Scoop.TICKS + 1, "The next scoop took " + ticks + " ticks");
			end(helper, player);
		});
		PanningLuck.end();
		empty(helper);
		helper.succeed();
	}

	/** Nobody has to wait again for a scoop that was over long ago. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void beginsAtOnce(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		scoop(helper, player);
		player.releaseUsingItem();
		helper.runAfterDelay(Scoop.TICKS - Scoop.FIND_TICKS, () -> {
			lookAtRiver(helper, player);
			click(helper, player);
			hold(player, 1);
			helper.assertTrue(Scoop.of(player) != null, "They don't pan yet");
			end(helper, player);
			empty(helper);
			helper.succeed();
		});
	}

	/** Wherever there is water on top, and wherever someone stands or swims with their head out of it. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void findsTheSurface(GameTestHelper helper) {
		PanningLuck.find(new Deposit.Find(Metal.IRON_NUGGET, 1));
		BlockState slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM).setValue(BlockStateProperties.WATERLOGGED, true);
		BlockState tallGrass = Blocks.TALL_SEAGRASS.defaultBlockState();

		inRiver(helper, wide(Biomes.CHERRY_GROVE, 64), () -> {
			Map<String, Runnable> waters = Map.of(
					"in still water", () -> {
					},
					"in flowing water", () -> helper.setBlock(RIVER, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 2)),
					"in seagrass", () -> helper.setBlock(RIVER, Blocks.SEAGRASS),
					"in tall seagrass", () -> {
						helper.setBlock(RIVER.below(), tallGrass.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
						helper.setBlock(RIVER, tallGrass.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
					},
					"in kelp", () -> helper.setBlock(RIVER, Blocks.KELP),
					"above a slab", () -> helper.setBlock(RIVER, slab));
			waters.forEach((where, build) -> {
				dig(helper);
				build.run();
				CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);
				assertPans(helper, player, where);
				end(helper, player);
				setBiomeOfWater(helper, Biomes.RIVER);
			});

			// They all look at the same block, because there can be a border of two chunks beside it.
			Map<String, Vec3[]> places = Map.of(
					"on the other side", new Vec3[] {new Vec3(3.5, 1.0, 4.5), new Vec3(1.5, 1.88, 1.5)},
					"with wet feet", new Vec3[] {new Vec3(3.5, 1.0, 3.5), new Vec3(1.9, 1.88, 1.9)},
					"at their own feet", new Vec3[] {new Vec3(1.5, 1.0, 1.5), new Vec3(1.5, 1.88, 1.51)});
			places.forEach((where, place) -> {
				CoffeeTest.ground(helper, Blocks.STONE);
				fill(helper, 1);
				CoffeeTest.Reader player = wade(helper, place[0], place[1]);
				assertPans(helper, player, where);
				end(helper, player);
				setBiomeOfWater(helper, Biomes.RIVER);
			});

			// Five deep, so that the bed is too far away to click on. The eyes of the second one are only just above the water.
			for (double height : List.of(5.0, 4.4)) {
				fill(helper, 5);
				CoffeeTest.Reader player = wade(helper, new Vec3(2.5, height, 2.5), new Vec3(1.5, 5.88, 1.5));
				player.setNoGravity(true);
				assertPans(helper, player, "while they swim at " + height);
				end(helper, player);
				setBiomeOfWater(helper, Biomes.RIVER);
			}

			// A fish swims past.
			fill(helper, 2);
			CoffeeTest.Reader player = wade(helper, new Vec3(3.5, 1.5, 3.5), new Vec3(1.5, 2.88, 1.5));
			player.setNoGravity(true);
			var fish = EntityTypes.COD.create(helper.getLevel(), EntitySpawnReason.COMMAND);
			fish.snapTo(player.getEyePosition().add(player.getLookAngle().scale(0.7)).subtract(0.0, 0.2, 0.0));
			fish.setNoAi(true);
			helper.getLevel().addFreshEntity(fish);
			assertPans(helper, player, "behind a fish");
			fish.discard();
			end(helper, player);
		});
		PanningLuck.end();
		empty(helper);
		helper.succeed();
	}

	/** Whoever wants to pan never loses the pan to the bed of the river, whatever the reason is that they can't. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void neverPutsItOnTheBed(GameTestHelper helper) {
		Map<String, BiConsumer<CoffeeTest.Reader, Vec3>> reasons = Map.of(
				"in an empty river", (player, standing) -> pretend(helper, RiverStretch.SCOOPS, 0, helper.getLevel().getDefaultClockTime()),
				"in a river without gold", (player, standing) -> {
				},
				"in adventure mode", (player, standing) -> player.setGameMode(GameType.ADVENTURE),
				"between the waves", (player, standing) -> player.snapTo(standing.subtract(0.0, 1.62 + 0.3, 0.0)));
		Map<String, String> messages = Map.of("in an empty river", EMPTY, "in a river without gold", NOTHING, "between the waves", BELOW);

		// In the last one the bed is too far away to click on.
		for (int depth : List.of(1, 3, 5)) {
			reasons.forEach((reason, change) -> inRiver(helper, reason.endsWith("without gold") ? Map.of() : wide(Biomes.BADLANDS, 0), () -> {
				CoffeeTest.ground(helper, Blocks.STONE);
				fill(helper, depth);
				CoffeeTest.Reader player = wade(helper, new Vec3(3.5, depth + 0.88, 3.5), new Vec3(1.5, depth + 0.88, 1.5));
				Vec3 standing = player.position();
				player.setNoGravity(true);

				for (int i = 0; i < 5; i++) {
					change.accept(player, standing);
					click(helper, player);
					hold(player, 20);
					assertNoPanAround(helper, reason);
					helper.assertTrue(Scoop.of(player) == null && metal(player.getMainHandItem()).isEmpty(), "They pan " + reason);
					player.releaseUsingItem();
				}

				helper.assertTrue(player.getMainHandItem().getCount() == 2, "They lost a pan " + reason);
				helper.assertTrue(Objects.equals(player.message, messages.get(reason)), "It says " + player.message + " " + reason + ", " + depth + " deep");
				end(helper, player);
			}));
		}

		empty(helper);
		helper.succeed();
	}

	/** Everywhere else, and in the hand of someone who sneaks, it is a block like any other. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void placesItOtherwise(GameTestHelper helper) {
		// Nobody pans in the ground any more.
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS, Biomes.CHERRY_GROVE, Biomes.RIVER, Biomes.PLAINS)) {
			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				inRiver(helper, Map.of(LAND, Biomes.BADLANDS), () -> {
					dig(helper);
					setBiomeOfWater(helper, biome);
					helper.setBlock(BANK, block);
					CoffeeTest.Reader player = wade(helper, STANDING, Vec3.atBottomCenterOf(BANK.above()));
					click(helper, player);
					helper.assertTrue(!player.isUsingItem(), "They pan in " + block);
					helper.assertBlockPresent(Coffee.PAN, BANK.above());
					helper.assertTrue(player.getMainHandItem().getCount() == 1, "It did not take the pan");
					end(helper, player);
				});
			}
		}

		// Other water, also near a mesa.
		for (ResourceKey<Biome> biome : List.of(Biomes.BADLANDS, Biomes.SWAMP, Biomes.OCEAN, Biomes.BEACH)) {
			inRiver(helper, Map.of(LAND, Biomes.BADLANDS), () -> {
				dig(helper);
				setBiomeOfWater(helper, biome);
				CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);
				click(helper, player);
				helper.assertTrue(!player.isUsingItem() && player.message == null, "They pan in " + biome.identifier());
				helper.assertBlockPresent(Coffee.PAN, RIVER);
				end(helper, player);
			});
		}

		// Something lies on the water.
		for (Block block : List.of(Blocks.LILY_PAD, Blocks.ICE)) {
			CoffeeTest.Reader player = start(helper);
			helper.setBlock(block == Blocks.ICE ? RIVER : RIVER.above(), block);
			click(helper, player);
			helper.assertTrue(!player.isUsingItem(), "They pan through " + block);
			end(helper, player);
		}

		// Sneaking, and it goes through the water. With the bed too far away nothing happens.
		CoffeeTest.Reader player = start(helper);
		player.setShiftKeyDown(true);
		click(helper, player);
		helper.assertTrue(!player.isUsingItem(), "Sneaking pans");
		helper.assertBlockPresent(Coffee.PAN, RIVER);
		fill(helper, 5);
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 5.0, 3.5)));
		look(helper, player, new Vec3(3.0, 5.88, 3.0));
		click(helper, player);
		helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().getCount() == 1, "Sneaking pans in deep water");
		player.setShiftKeyDown(false);

		// From deep below the surface it is a block too.
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		look(helper, player, new Vec3(1.5, 1.0, 1.5));
		click(helper, player);
		helper.assertTrue(!player.isUsingItem(), "They pan below the water");
		helper.assertBlockPresent(Coffee.PAN, RIVER);
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void onlyThoseWhoMayDig(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		PanningLuck.find(new Deposit.Find(Metal.GOLD_NUGGET, 1));
		player.setGameMode(GameType.CREATIVE);
		click(helper, player);
		hold(player, 20);
		// The world border and the protected spawn of a server are the same question for the game.
		WorldBorder border = helper.getLevel().getWorldBorder();
		double x = border.getCenterX();
		double z = border.getCenterZ();
		double size = border.getSize();
		Vec3 corner = helper.absoluteVec(new Vec3(-20.0, 0.0, -20.0));
		border.setCenter(corner.x, corner.z);
		border.setSize(4.0);

		try {
			hold(player, 2 * Scoop.TICKS);
			helper.assertTrue(taken(helper) == 0 && Scoop.of(player) == null && metal(player.getMainHandItem()).isEmpty() && player.message == null, "They found something on protected land");
			player.releaseUsingItem();
			click(helper, player);
			helper.assertTrue(!player.isUsingItem(), "They pan on protected land");
			assertNoPanAround(helper, "on protected land");
		} finally {
			border.setCenter(x, z);
			border.setSize(size);
		}

		scoop(helper, player);
		helper.assertTrue(player.getInventory().countItem(Coffee.PAN.asItem()) == 2 && metal(player.getMainHandItem()).equals(Map.of(Metal.GOLD_NUGGET, 1)), "In creative mode there is " + player.getMainHandItem());
		PanningLuck.end();
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	// What is in a river

	private static void assertRiver(GameTestHelper helper, Map<BlockPos, ResourceKey<Biome>> biomes, @Nullable Deposit expected) {
		inRiver(helper, biomes, () -> helper.assertTrue(deposit(helper) == expected, "With " + biomes + " around it a river has " + deposit(helper) + " and not " + expected));
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void nearestLandDecidesAboutRivers(GameTestHelper helper) {
		// In each ring, in different directions, next to it and far above it.
		for (BlockPos way : List.of(new BlockPos(8, 0, 0), new BlockPos(0, 0, -16), new BlockPos(-17, 0, 17), new BlockPos(0, 0, 32), new BlockPos(-32, 0, 0), new BlockPos(0, 64, 8), new BlockPos(32, 64, 0))) {
			assertRiver(helper, Map.of(way, Biomes.DESERT), Deposit.DESERT);
			assertRiver(helper, Map.of(way, Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
			assertRiver(helper, Map.of(way, Biomes.PALE_GARDEN), Deposit.PALE_GARDEN);
			assertRiver(helper, Map.of(way, Biomes.SAVANNA), null);

			for (ResourceKey<Biome> mesa : List.of(Biomes.BADLANDS, Biomes.WOODED_BADLANDS, Biomes.ERODED_BADLANDS)) {
				assertRiver(helper, Map.of(way, mesa), Deposit.MESA);
			}
		}

		// Iron comes from further away than gold.
		for (BlockPos way : List.of(new BlockPos(40, 0, 0), new BlockPos(0, 64, -48), new BlockPos(-40, 0, 40), new BlockPos(0, 0, 64), new BlockPos(-64, 64, 0))) {
			assertRiver(helper, Map.of(way, Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
			assertRiver(helper, Map.of(way, Biomes.PALE_GARDEN), Deposit.PALE_GARDEN);
			assertRiver(helper, Map.of(way, Biomes.DESERT), null);
			assertRiver(helper, Map.of(way, Biomes.BADLANDS), null);
		}

		BlockPos near = new BlockPos(8, 0, 0);
		BlockPos far = new BlockPos(16, 0, 0);
		BlockPos farOnTheOtherSide = new BlockPos(-16, 0, 0);
		Map<ResourceKey<Biome>, Deposit> lands = Map.of(Biomes.DESERT, Deposit.DESERT, Biomes.BADLANDS, Deposit.MESA, Biomes.CHERRY_GROVE, Deposit.CHERRY_GROVE, Biomes.PALE_GARDEN, Deposit.PALE_GARDEN);
		lands.forEach((land, deposit) -> lands.forEach((other, otherDeposit) -> {
			if (land != other) {
				assertRiver(helper, Map.of(near, land, far, other), deposit);
				assertRiver(helper, Map.of(far, land, farOnTheOtherSide, other), deposit.compareTo(otherDeposit) < 0 ? deposit : otherDeposit);
			}
		}));
		// A desert that is too far away for gold doesn't keep the iron away.
		assertRiver(helper, Map.of(new BlockPos(40, 0, 0), Biomes.DESERT, new BlockPos(-56, 0, 0), Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
		helper.assertTrue(List.of(Deposit.values()).equals(List.of(Deposit.MESA, Deposit.DESERT, Deposit.CHERRY_GROVE, Deposit.PALE_GARDEN)), "The order is wrong");
		helper.succeed();
	}

	/** Does something in water that belongs to this land, as high as the sea, with these biomes around it. And so far there is more water. */
	private static void atEdge(GameTestHelper helper, ResourceKey<Biome> land, Map<BlockPos, ResourceKey<Biome>> biomes, BlockPos canal, Runnable test) {
		ServerLevel level = helper.getLevel();
		BlockPos water = helper.absolutePos(RIVER);
		BlockPos corner = water.offset(canal.getX(), 0, 0);
		Map<BlockPos, BlockState> before = new HashMap<>();
		dig(helper);
		Stream.concat(BlockPos.betweenClosedStream(water, corner), BlockPos.betweenClosedStream(corner, water.offset(canal))).map(BlockPos::immutable).forEach(pos -> before.put(pos, level.getBlockState(pos)));
		inRiver(helper, Map.of(), () -> {
			setBiomeOfWater(helper, land);
			biomes.forEach((way, biome) -> setBiome(helper, way, biome));
			before.keySet().forEach(pos -> level.setBlock(pos, Blocks.WATER.defaultBlockState(), QUIETLY));
			SeaLevel.level = water.getY() + 1;

			try {
				test.run();
			} finally {
				SeaLevel.level = null;
				before.forEach((pos, state) -> level.setBlock(pos, state, QUIETLY));
			}
		});
	}

	/** Deserts and mesas can begin in the water of a river already, and there is gold in all of it. But not in other water there. */
	@GameTest(environment = QualityOfLifeTests.ALONE, skyAccess = true)
	public void edgesOfRivers(GameTestHelper helper) {
		BlockPos near = new BlockPos(8, 0, 0);
		BlockPos far = new BlockPos(0, 0, 24);

		for (BlockPos way : List.of(near, new BlockPos(0, 0, -12), new BlockPos(-16, 0, 0), new BlockPos(11, 0, 11), far, new BlockPos(-32, 0, 0), new BlockPos(28, 0, -28), new BlockPos(48, 0, 0))) {
			Map.of(Biomes.DESERT, Deposit.DESERT, Biomes.BADLANDS, Deposit.MESA, Biomes.WOODED_BADLANDS, Deposit.MESA).forEach((land, expected) -> atEdge(helper, land, Map.of(way, Biomes.RIVER), way, () ->
					helper.assertTrue(deposit(helper) == expected, "With a river " + way.toShortString() + " away, water in " + land.identifier() + " has " + deposit(helper))));
		}

		// Wells, farms and pools, also beside a river, and a river that is too far away.
		for (ResourceKey<Biome> land : List.of(Biomes.DESERT, Biomes.BADLANDS)) {
			atEdge(helper, land, Map.of(), far, () -> assertPlaces(helper, "in " + land.identifier()));
			atEdge(helper, land, Map.of(near, Biomes.RIVER), BlockPos.ZERO, () -> assertPlaces(helper, "in " + land.identifier() + " beside a river"));
			atEdge(helper, land, Map.of(far, Biomes.RIVER), far.north(4), () -> assertPlaces(helper, "in " + land.identifier() + " where the water ends before the river"));
			atEdge(helper, land, Map.of(far.multiply(3), Biomes.RIVER), far.multiply(3), () -> assertPlaces(helper, "in " + land.identifier() + " with a river far away"));
		}

		// Where the sea is between them, and where a river flows into it.
		atEdge(helper, Biomes.DESERT, Map.of(far, Biomes.RIVER, far.north(12), Biomes.OCEAN), far, () -> assertPlaces(helper, "behind the sea"));
		atEdge(helper, Biomes.DESERT, Map.of(far, Biomes.RIVER, near, Biomes.OCEAN), far, () -> helper.assertTrue(deposit(helper) == Deposit.DESERT, "Beside the sea there is " + deposit(helper)));

		// Poured water above a river, and a cave below it.
		for (int height : List.of(-1, 1)) {
			atEdge(helper, Biomes.DESERT, Map.of(near, Biomes.RIVER), near, () -> {
				SeaLevel.level += height;
				assertPlaces(helper, "with the sea " + height + " higher");
			});
		}

		for (ResourceKey<Biome> land : List.of(Biomes.OCEAN, Biomes.BEACH, Biomes.PLAINS, Biomes.SWAMP, Biomes.CHERRY_GROVE, Biomes.PALE_GARDEN)) {
			atEdge(helper, land, Map.of(near, Biomes.RIVER), near, () -> assertPlaces(helper, "in " + land.identifier()));
		}

		PanningLuck.find(new Deposit.Find(Metal.GOLD_NUGGET, 1));

		for (ResourceKey<Biome> land : List.of(Biomes.DESERT, Biomes.BADLANDS)) {
			for (BlockPos way : List.of(near, far)) {
				atEdge(helper, land, Map.of(way, Biomes.RIVER), way, () -> {
					CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);
					assertPans(helper, player, "at the edge in " + land.identifier());
					helper.assertTrue(!glints(helper, player).isEmpty(), "Nothing sparkles at the edge in " + land.identifier());
					end(helper, player);
				});
			}
		}

		PanningLuck.end();
		empty(helper);
		helper.succeed();
	}

	/** A lake in a desert that isn't joined to the river beside it. This is the longest search for one. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void lakesDontTakeLong(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// There is nothing in the air.
		BlockPos up = new BlockPos(0, 40, 0);
		BlockPos middle = helper.absolutePos(RIVER).offset(up);
		List<BlockPos> lake = BlockPos.betweenClosedStream(middle.offset(-56, 0, -56), middle.offset(44, 0, 56)).map(BlockPos::immutable).toList();
		Map<BlockPos, ResourceKey<Biome>> biomes = new HashMap<>(Map.of(up.offset(48, 0, 0), Biomes.RIVER));
		BlockPos.betweenClosed(-2, -2, -2, 2, 2, 2).forEach(pos -> biomes.put(pos.multiply(4).offset(up), Biomes.DESERT));
		inRiver(helper, biomes, () -> {
			lake.forEach(pos -> level.setBlock(pos, Blocks.WATER.defaultBlockState(), QUIETLY));
			SeaLevel.level = middle.getY() + 1;

			try {
				helper.assertTrue(level.getBiome(middle).is(Biomes.DESERT) && Deposit.at(level, middle) == null, "There is " + Deposit.at(level, middle) + " in a lake");
				int searches = 500;
				long time = System.nanoTime();

				for (int i = 0; i < searches; i++) {
					Deposit.at(level, middle);
				}

				long each = (System.nanoTime() - time) / searches;
				System.out.println("COFFEE looking for a river around a lake in a desert takes " + each + " ns");
				helper.assertTrue(each < 2000000, "It takes " + each + " ns");
				// And with the last bit of water to it, it is an edge of this river.
				BlockPos.betweenClosed(middle.offset(45, 0, 0), middle.offset(48, 0, 0)).forEach(pos -> level.setBlock(pos, Blocks.WATER.defaultBlockState(), QUIETLY));
				helper.assertTrue(Deposit.at(level, middle) == Deposit.DESERT, "There is " + Deposit.at(level, middle) + " in a wide river");
			} finally {
				SeaLevel.level = null;
				BlockPos.betweenClosed(middle.offset(-56, 0, -56), middle.offset(48, 0, 56)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIETLY));
			}
		});
		helper.succeed();
	}

	/** There is nothing in the water, and no message, and the pan goes into it like any other block. */
	private static void assertPlaces(GameTestHelper helper, String where) {
		CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);
		helper.assertTrue(deposit(helper) == null, "There is " + deposit(helper) + " " + where);
		helper.assertTrue(glints(helper, player).isEmpty(), "Something sparkles " + where);
		click(helper, player);
		helper.assertTrue(!player.isUsingItem() && player.message == null, "They pan " + where);
		helper.assertBlockPresent(Coffee.PAN, RIVER);
		CoffeeTest.leave(player);
	}

	/** And it says so, also while the button is held. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void otherRiversHaveNothing(GameTestHelper helper) {
		BlockPos tooFar = new BlockPos(36, 0, 0);
		BlockPos tooFarForIron = new BlockPos(0, 0, 72);

		for (Map<BlockPos, ResourceKey<Biome>> biomes : List.<Map<BlockPos, ResourceKey<Biome>>>of(Map.of(), Map.of(tooFar, Biomes.BADLANDS, tooFar.multiply(-1), Biomes.DESERT, tooFarForIron, Biomes.CHERRY_GROVE, tooFarForIron.multiply(-1), Biomes.PALE_GARDEN))) {
			inRiver(helper, biomes, () -> {
				helper.assertTrue(deposit(helper) == null, "There is something although there is only " + biomes);
				dig(helper);
				CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);
				click(helper, player);

				for (int i = 0; i < 3; i++) {
					hold(player, i == 0 ? 1 : 50);
					helper.assertTrue(NOTHING.equals(player.message), "It says " + player.message);
					player.message = null;
				}

				hold(player, 2 * Scoop.TICKS);
				helper.assertTrue(Scoop.of(player) == null && taken(helper) == 0 && metal(player.getMainHandItem()).isEmpty(), "They pan although there is only " + biomes);
				assertNoPanAround(helper, "in a river without gold");
				end(helper, player);
			});
		}

		// The longest search is the one that finds nothing.
		inRiver(helper, Map.of(), () -> {
			int searches = 20000;
			long time = System.nanoTime();

			for (int i = 0; i < searches; i++) {
				deposit(helper);
			}

			long each = (System.nanoTime() - time) / searches;
			System.out.println("COFFEE looking for a desert, a mesa, a cherry grove or a pale garden around a river takes " + each + " ns");
			helper.assertTrue(each < 200000, "It takes " + each + " ns");
		});
		empty(helper);
		helper.succeed();
	}

	/** How often there is something, and what. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void odds(GameTestHelper helper) {
		int scoops = 300000;
		RandomSource random = RandomSource.create(7);

		for (Deposit deposit : Deposit.values()) {
			Map<Deposit.Find, Integer> counts = new HashMap<>();
			int dustWithMetal = 0;

			for (int i = 0; i < scoops; i++) {
				List<Deposit.Find> finds = deposit.sift(random);
				finds.forEach(find -> counts.merge(find, 1, Integer::sum));
				dustWithMetal += finds.size() == 2 ? 1 : 0;
			}

			boolean iron = deposit.isIron();
			boolean half = deposit == Deposit.DESERT || deposit == Deposit.PALE_GARDEN;
			Metal nugget = iron ? Metal.IRON_NUGGET : Metal.GOLD_NUGGET;
			Metal ingot = iron ? Metal.IRON_INGOT : Metal.GOLD_INGOT;
			double one = counts.getOrDefault(new Deposit.Find(nugget, 1), 0) / (double) scoops;
			double two = counts.getOrDefault(new Deposit.Find(nugget, 2), 0) / (double) scoops;
			double ingots = counts.getOrDefault(new Deposit.Find(ingot, 1), 0) / (double) scoops;
			double dust = counts.getOrDefault(new Deposit.Find(Metal.FERRITE_DUST, 1), 0) / (double) scoops;
			double dustOdds = deposit == Deposit.CHERRY_GROVE ? 1.0 / 3.0 : deposit == Deposit.PALE_GARDEN ? 1.0 / 6.0 : 0.0;
			System.out.println("COFFEE of " + scoops + " scoops near a " + deposit + " " + counts + ", " + dustWithMetal + " times dust and metal together");
			helper.assertTrue(Math.abs(ingots - 1.0 / 300.0) < 0.0006, "An ingot is in " + ingots);
			helper.assertTrue(Math.abs(one + two - (half ? 1.0 / 8.0 : 1.0 / 4.0)) < 0.005, "Nuggets are in " + (one + two));
			helper.assertTrue(half ? two == 0.0 : Math.abs(one - two) < 0.005, one + " times one and " + two + " times two");
			helper.assertTrue(Math.abs(dust - dustOdds) < 0.003 && Math.abs(dustWithMetal / (double) scoops - dustOdds * (one + two + ingots)) < 0.002 && (iron || dust == 0.0), "Dust is in " + dust + ", with metal " + dustWithMetal);
			helper.assertTrue(counts.size() == (half ? 2 : 3) + (iron ? 1 : 0), "There is something else in " + counts);
		}

		helper.succeed();
	}

	/** Real luck, and really out of the water. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void findsSomething(GameTestHelper helper) {
		findsSomething(helper, new BlockPos(0, 0, 24), Biomes.BADLANDS, Metal.GOLD_NUGGET, 80);
		findsSomething(helper, new BlockPos(0, 64, 40), Biomes.CHERRY_GROVE, Metal.IRON_NUGGET, 80);
		findsSomething(helper, new BlockPos(64, 0, 0), Biomes.PALE_GARDEN, Metal.IRON_NUGGET, 160);
		helper.succeed();
	}

	private static void findsSomething(GameTestHelper helper, BlockPos way, ResourceKey<Biome> land, Metal nugget, int scoops) {
		inRiver(helper, Map.of(way, land), () -> {
			dig(helper);
			CoffeeTest.Reader player = wade(helper, STANDING, SURFACE);

			for (int i = 0; i < scoops; i++) {
				scoop(helper, player);

				if (i % 30 == 29) {
					refill(helper);
				}
			}

			Map<Metal, Integer> found = metal(player.getMainHandItem());
			System.out.println("COFFEE " + scoops + " scoops in a river near " + land.identifier() + " gave " + found);
			helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "On the ground there are " + CoffeeTest.items(helper));
			end(helper, player);
			empty(helper);
			helper.assertTrue(found.getOrDefault(nugget, 0) >= 5 && found.getOrDefault(nugget, 0) <= 64, scoops + " scoops gave " + found);
		});
	}

	// How much there is

	/** After 40 scoops there is nothing left, and it says so. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void runsOut(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		PanningLuck.findInTurn(List.of(new Deposit.Find(Metal.GOLD_NUGGET, 1)), List.of());
		click(helper, player);

		for (int i = 1; i <= RiverStretch.SCOOPS; i++) {
			helper.assertTrue(!isEmpty(helper), "It was empty after " + (i - 1) + " scoops");
			scoop(helper, player);
			helper.assertTrue(taken(helper) == i, "After " + i + " scoops there are " + taken(helper) + " missing");
		}

		helper.assertTrue(isEmpty(helper), "There is still something left");
		player.message = null;
		hold(player, 4 * Scoop.TICKS);
		helper.assertTrue(EMPTY.equals(player.message), "It says " + player.message);
		helper.assertTrue(player.isUsingItem() && Scoop.of(player) == null, "The pan moves");

		// Nothing helps: a new click, another pan, other water, or coming back into the world.
		player.releaseUsingItem();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.PAN));
		BlockPos.betweenClosed(1, 1, 1, 2, 1, 2).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		BlockPos.betweenClosed(1, 1, 1, 2, 1, 2).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		CoffeeTest.leave(player);
		CoffeeTest.Reader again = wade(helper, STANDING, SURFACE);

		click(helper, again);
		hold(again, 2 * Scoop.TICKS);
		helper.assertTrue(EMPTY.equals(again.message) && Scoop.of(again) == null && metal(again.getMainHandItem()).isEmpty(), "It says " + again.message);

		assertNoPanAround(helper, "in an empty river");

		// Another part of the same river still has all of it.
		BlockPos next = helper.absolutePos(RIVER).offset(16, 0, 0);
		helper.assertTrue(!RiverStretch.isEmpty(helper.getLevel(), next), "All of the river is empty");
		PanningLuck.end();
		end(helper, again);
		empty(helper);
		helper.succeed();
	}

	/** They share what is there, and the slower one finds out at the end of the scoop. What was found is still to be read then. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void twoShareIt(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		CoffeeTest.Reader other = wade(helper, STANDING.add(0.0, 0.0, 1.0), SURFACE);
		PanningLuck.find(new Deposit.Find(Metal.GOLD_NUGGET, 1));
		click(helper, player);
		click(helper, other);

		for (int i = 0; i < 25 * Scoop.TICKS; i++) {
			hold(player, 1);
			hold(other, 1);
		}

		int first = metal(player.getMainHandItem()).getOrDefault(Metal.GOLD_NUGGET, 0);
		int second = metal(other.getMainHandItem()).getOrDefault(Metal.GOLD_NUGGET, 0);
		helper.assertTrue(first == 20 && second == 20 && isEmpty(helper), "They found " + first + " and " + second);

		// One scoop is left, and both want it.
		pretend(helper, RiverStretch.SCOOPS - 1, 0, helper.getLevel().getDefaultClockTime());
		helper.assertTrue(!isEmpty(helper), "It is empty too early");
		player.releaseUsingItem();
		other.releaseUsingItem();
		click(helper, player);
		click(helper, other);
		hold(other, 1);
		hold(player, Scoop.FIND_TICKS + 20);
		hold(other, Scoop.FIND_TICKS + 20);
		helper.assertTrue(metal(player.getMainHandItem()).get(Metal.GOLD_NUGGET) == 21 && metal(other.getMainHandItem()).get(Metal.GOLD_NUGGET) == 20, "Both got the last one");
		helper.assertTrue(EMPTY.equals(other.message) && Scoop.of(other) == null, "The other one reads " + other.message);
		helper.assertTrue("Found a gold nugget".equals(player.message), "Nobody can read what was found, because it says " + player.message);
		hold(player, 40);
		helper.assertTrue(EMPTY.equals(player.message), "It says " + player.message);
		PanningLuck.end();
		CoffeeTest.leave(other);
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	/** One scoop more every 30 seconds, and 10 before an empty part works again. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void fillsUpAgain(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		PanningLuck.find();
		CoffeeTest.withClock(helper, () -> {
			long now = 1000000;
			CoffeeTest.setClock(helper, now);

			for (int i = 0; i < RiverStretch.SCOOPS; i++) {
				scoop(helper, player);
			}

			// The clock goes on, or someone slept.
			CoffeeTest.setClock(helper, now + 5 * 60 * 20 - 1);
			helper.assertTrue(isEmpty(helper), "It was too fast");
			CoffeeTest.setClock(helper, now + 5 * 60 * 20);
			helper.assertTrue(!isEmpty(helper), "It is still empty after five minutes");

			for (int i = 0; i < RiverStretch.ENOUGH; i++) {
				scoop(helper, player);
			}

			helper.assertTrue(isEmpty(helper), "There was more than what came back");
			CoffeeTest.setClock(helper, now + 2 * 5 * 60 * 20 + 7 * 600);
			helper.assertTrue(!isEmpty(helper), "It is still empty");
			scoop(helper, player);
			helper.assertTrue(taken(helper) == RiverStretch.SCOOPS - 17 + 1, "There are " + taken(helper) + " missing");

			// Full ones are forgotten.
			CoffeeTest.setClock(helper, now + 2 * 5 * 60 * 20 + 7 * 600 + 24000);
			helper.assertTrue(!isEmpty(helper) && !chunk(helper).hasAttached(RiverStretch.ATTACHMENT), "It remembers a full river");
			pretend(helper, RiverStretch.SCOOPS, 0, 0);
			helper.assertTrue(!isEmpty(helper) && !chunk(helper).hasAttached(RiverStretch.ATTACHMENT), "It is not full after many days");

			// Somebody turned the clock back, or stopped the days. Then the time counts that went by.
			for (long clock : List.of(now + 10 * 24000L, now + 2 * 5 * 60 * 20 + 7 * 600 + 24000L)) {
				pretend(helper, RiverStretch.SCOOPS, 5999, clock);
				helper.assertTrue(isEmpty(helper), "It was too fast after someone turned the clock back");
				pretend(helper, RiverStretch.SCOOPS, 6000, clock);
				helper.assertTrue(!isEmpty(helper), "It is stuck after someone turned the clock back");
				pretend(helper, RiverStretch.SCOOPS, 24000, clock);
				helper.assertTrue(!isEmpty(helper) && !chunk(helper).hasAttached(RiverStretch.ATTACHMENT), "It is not full a day after someone turned the clock back");
			}
		});
		PanningLuck.end();
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	/** New sand only settles while nobody pans there, so many slow scoops don't bring more than fast ones. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void nothingSettlesWhilePanning(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper);
		PanningLuck.find();
		CoffeeTest.withClock(helper, () -> {
			long clock = 1000000;

			for (int i = 1; i <= RiverStretch.SCOOPS; i++) {
				CoffeeTest.setClock(helper, clock);
				helper.assertTrue(!isEmpty(helper), "It was empty after " + (i - 1) + " scoops");
				scoop(helper, player);
				helper.assertTrue(taken(helper) == i, "After " + i + " scoops there are " + taken(helper) + " missing");
				clock += RiverStretch.TICKS_PER_SCOOP - 1;
			}

			helper.assertTrue(isEmpty(helper), "There is still something left");
			refill(helper);
			CoffeeTest.setClock(helper, clock);

			for (int i = 0; i < 5; i++) {
				scoop(helper, player);
			}

			CoffeeTest.setClock(helper, clock + 3 * RiverStretch.TICKS_PER_SCOOP);
			scoop(helper, player);
			helper.assertTrue(taken(helper) == 3, "After a break of 90 seconds and another scoop there are " + taken(helper) + " missing");
		});
		PanningLuck.end();
		end(helper, player);
		empty(helper);
		helper.succeed();
	}

	/** They are saved with the world, and are cheap. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void remembersRivers(GameTestHelper helper) {
		RiverStretch stretch = new RiverStretch(RiverStretch.SCOOPS, true, 123456789012L, 98765432109L);
		var codec = RiverStretch.ATTACHMENT.persistenceCodec();
		Tag saved = codec.encodeStart(NbtOps.INSTANCE, stretch).getOrThrow();
		helper.assertTrue(codec.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(stretch), "Loading " + saved + " gives " + codec.parse(NbtOps.INSTANCE, saved));
		pretend(helper, 12, 0, helper.getLevel().getDefaultClockTime());
		int looks = 100000;
		long time = System.nanoTime();

		for (int i = 0; i < looks; i++) {
			isEmpty(helper);
		}

		long each = (System.nanoTime() - time) / looks;
		System.out.println("COFFEE looking how much is left in a river takes " + each + " ns, and 1000 parts of rivers take " + 1000 * saved.sizeInBytes() / 1024 + " KB of memory");
		helper.assertTrue(each < 20000, "It takes " + each + " ns");
		refill(helper);
		helper.succeed();
	}

	// What they see

	/** Only who holds a pan sees something sparkle, and only where there is still something. */
	@GameTest(environment = QualityOfLifeTests.ALONE, skyAccess = true)
	public void sparkles(GameTestHelper helper) {
		Map<ResourceKey<Biome>, Object> lands = Map.of(Biomes.BADLANDS, Coffee.GOLD_GLINT, Biomes.DESERT, Coffee.GOLD_GLINT, Biomes.CHERRY_GROVE, Coffee.IRON_GLINT, Biomes.PALE_GARDEN, Coffee.IRON_GLINT);
		lands.forEach((land, particle) -> {
			inRiver(helper, wide(land, 0), () -> {
				CoffeeTest.ground(helper, Blocks.STONE);
				fill(helper, 1);
				CoffeeTest.Reader player = wade(helper, new Vec3(3.5, 2.0, 0.5), new Vec3(3.5, 1.88, 5.0));
				List<ClientboundLevelParticlesPacket> glints = glints(helper, player);
				double inAMinute = (double) glints.size() / MINUTES;
				System.out.println("COFFEE in a minute near " + land.identifier() + " there are " + inAMinute + " glints");
				helper.assertTrue(inAMinute > 60 && inAMinute < 125, "There are " + inAMinute + " glints in a minute");

				for (ClientboundLevelParticlesPacket glint : glints) {
					BlockPos pos = BlockPos.containing(glint.x(), glint.y() - 0.1, glint.z());
					helper.assertTrue(glint.particle() == particle && helper.getLevel().getBlockState(pos).is(Blocks.WATER) && helper.getLevel().getBlockState(pos.above()).isAir(), "There is " + glint.particle() + " in " + pos);
				}

				player.setItemInHand(InteractionHand.OFF_HAND, player.getMainHandItem());
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
				helper.assertTrue(!glints(helper, player).isEmpty(), "There is nothing with the pan in the other hand");
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				helper.assertTrue(glints(helper, player).isEmpty(), "There is something without a pan");
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.PAN));
				ChunkPos.rangeClosed(ChunkPos.containing(player.blockPosition()), 2).forEach(pos -> helper.getLevel().getChunk(pos.x(), pos.z())
						.setAttached(RiverStretch.ATTACHMENT, new RiverStretch(RiverStretch.SCOOPS, true, helper.getLevel().getDefaultClockTime(), helper.getLevel().getGameTime())));
				helper.assertTrue(glints(helper, player).isEmpty(), "There is something in an empty river");
				ChunkPos.rangeClosed(ChunkPos.containing(player.blockPosition()), 2).forEach(pos -> helper.getLevel().getChunk(pos.x(), pos.z()).removeAttached(RiverStretch.ATTACHMENT));
				end(helper, player);
			});
		});

		inRiver(helper, Map.of(), () -> {
			CoffeeTest.Reader player = wade(helper, new Vec3(3.5, 2.0, 0.5), new Vec3(3.5, 1.88, 5.0));
			long time = System.nanoTime();
			helper.assertTrue(glints(helper, player).isEmpty(), "There is something in a river without gold");
			System.out.println("COFFEE looking for glints costs " + (System.nanoTime() - time) / (MINUTES * 1200) + " ns in every tick");
			end(helper, player);
		});
		empty(helper);
		helper.succeed();
	}

	/** What they see within five minutes. In a single one it can be a third less by chance. */
	private static List<ClientboundLevelParticlesPacket> glints(GameTestHelper helper, CoffeeTest.Reader player) {
		player.channel.flushOutbound();
		player.channel.outboundMessages().clear();

		for (int i = 0; i < MINUTES * 1200; i++) {
			RiverGlints.tick(helper.getLevel());
		}

		player.channel.flushOutbound();
		return player.channel.outboundMessages().stream().filter(ClientboundLevelParticlesPacket.class::isInstance).map(ClientboundLevelParticlesPacket.class::cast).toList();
	}
}
