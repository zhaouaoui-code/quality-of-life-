package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.building.BuildingSearch;
import qualityoflife.building.TeleportCommand;
import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Cafe;
import qualityoflife.coffee.CafePiece;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.CoffeeWood;
import qualityoflife.coffee.FrenchPressBlock;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.Roast;

/** The cafés in savannas. Places in them are written as in src/main/structures/cafe.json, with the door in the south. */
public class CafeTest {
	private static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, QualityOfLife.id("chests/cafe"));
	private static final Set<ResourceKey<Biome>> SAVANNAS = Set.of(Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA);
	/** Parts of the names of what is only found in other dimensions, or made of it. */
	private static final List<String> FROM_ELSEWHERE = List.of("crimson", "warped", "nether", "soul", "quartz", "blaze", "shroomlight", "glowstone", "froglight", "magma",
			"basalt", "blackstone", "redstone_lamp", "respawn_anchor", "brewing", "ghast", "wither", "ancient_debris", "end_", "purpur", "chorus", "shulker", "ender");
	private static final BlockPos PRESS = new BlockPos(-2, 2, 3);
	private static final BlockPos POST = new BlockPos(-1, 1, 2);

	private static boolean isFromElsewhere(ItemStack stack) {
		return isFromElsewhere(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
	}

	private static boolean isFromElsewhere(String name) {
		return FROM_ELSEWHERE.stream().anyMatch(name::contains);
	}

	static Holder<Structure> cafe(ServerLevel level) {
		return Structures.get(level, "cafe");
	}

	static RandomSpreadStructurePlacement placement(ServerLevel level) {
		return Structures.placement(level, "cafes");
	}

	static Holder<StructureSet> cafes(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, QualityOfLife.id("cafes")));
	}

	static CafePiece piece(StructureStart start) {
		return (CafePiece) start.getPieces().getFirst();
	}

	/** Where something of the plan is in the world. */
	private static BlockPos at(CafePiece cafe, BlockPos plan) {
		return cafe.at(plan.north());
	}

	private static BlockPos at(CafePiece cafe, int x, int y, int z) {
		return at(cafe, new BlockPos(x, y, z));
	}

	// What the data files say

	@GameTest
	public void dataIsThere(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure cafe = cafe(level).value();
		helper.assertTrue(cafe.type() == Cafe.STRUCTURE, "The structure has another type");
		helper.assertTrue(cafe.biomes().size() == 3 && cafe.biomes().stream().allMatch(biome -> SAVANNAS.stream().anyMatch(biome::is)), "It is in " + cafe.biomes());
		helper.assertTrue(cafe.spawnOverrides().containsKey(MobCategory.MONSTER) && cafe.spawnOverrides().get(MobCategory.MONSTER).spawns().isEmpty(), "Monsters spawn in it");
		StructureTemplate template = level.getStructureTemplateManager().get(QualityOfLife.id("cafe")).orElse(null);
		helper.assertTrue(template != null, "No template");
		helper.assertTrue(template.getSize().equals(new BlockPos(12, 9, 12)), "The template has a size of " + template.getSize());
		helper.succeed();
	}

	@GameTest
	public void chestsHaveWhatACafeNeeds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LootTable table = level.getServer().reloadableRegistries().getLootTable(LOOT);
		Map<Item, int[]> always = Map.of(Coffee.BEANS.get(Roast.BERRY), new int[] {4, 10}, Coffee.BEANS.get(Roast.LIGHT), new int[] {2, 5}, Coffee.BEANS.get(Roast.MID), new int[] {1, 4},
				Coffee.BEANS.get(Roast.DARK), new int[] {1, 3});
		Set<Item> sometimes = Set.of(Items.BREAD, Items.EMERALD, Items.GLASS_BOTTLE, Items.WHEAT, Items.APPLE, Items.PAPER, CoffeeWood.SAPLING.asItem());
		Map<Item, Set<Integer>> amounts = new HashMap<>();
		int saplings = 0;

		for (int i = 0; i < 400; i++) {
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO)).create(LootContextParamSets.CHEST);
			Map<Item, Integer> loot = new HashMap<>();
			table.getRandomItems(params).forEach(stack -> loot.merge(stack.getItem(), stack.getCount(), Integer::sum));
			helper.assertTrue(loot.keySet().containsAll(always.keySet()), "Something is missing in " + loot);
			helper.assertTrue(loot.keySet().stream().allMatch(item -> always.containsKey(item) || sometimes.contains(item)), "Something else in " + loot);
			helper.assertTrue(loot.size() > always.size(), "Only coffee in " + loot);
			loot.forEach((item, count) -> amounts.computeIfAbsent(item, key -> new HashSet<>()).add(count));
			saplings += loot.containsKey(CoffeeWood.SAPLING.asItem()) ? 1 : 0;
		}

		always.forEach((item, range) -> helper.assertTrue(Collections.min(amounts.get(item)) == range[0] && Collections.max(amounts.get(item)) == range[1], item + ": " + amounts.get(item)));
		helper.assertTrue(amounts.keySet().containsAll(sometimes), "Never something else than " + amounts.keySet());
		helper.assertTrue(saplings > 50 && saplings < 160, "Saplings in " + saplings + " of 400 chests");
		helper.succeed();
	}

	/** Counts the places in chests. It is a café and no bakery, and a few villager things are enough. */
	@GameTest
	public void chestsHaveMostlyCoffee(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LootTable table = level.getServer().reloadableRegistries().getLootTable(LOOT);
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO)).create(LootContextParamSets.CHEST);
		SimpleContainer chest = new SimpleContainer(27);
		int places = 0;
		int others = 0;
		int crowded = 0;
		int bread = 0;
		int emeralds = 0;

		for (int i = 1; i <= 2000; i++) {
			chest.clearContent();
			table.fill(chest, params, i);
			Map<Item, Integer> counts = new HashMap<>();
			chest.getItems().stream().filter(stack -> !stack.isEmpty()).forEach(stack -> counts.merge(stack.getItem(), 1, Integer::sum));
			int all = counts.values().stream().mapToInt(Integer::intValue).sum();
			int coffee = counts.getOrDefault(CoffeeWood.SAPLING.asItem(), 0) + Coffee.BEANS.values().stream().mapToInt(bean -> counts.getOrDefault(bean, 0)).sum();
			places += all;
			others += all - coffee;
			crowded += all - coffee > coffee ? 1 : 0;
			bread += Collections.max(counts.entrySet(), Map.Entry.comparingByValue()).getKey() == Items.BREAD ? 1 : 0;
			emeralds += counts.containsKey(Items.EMERALD) ? 1 : 0;
		}

		System.out.println("Café: of 2000 chests " + 100 * others / places + " % of the places have no coffee in them, " + crowded + " chests have more of them than of coffee, " + bread
				+ " have bread in the most places, and " + emeralds + " have emeralds");
		helper.assertTrue(others * 100 < places * 40 && crowded < 100 && bread < 140, "Too much everyday loot: " + others + " of " + places + " places, more than coffee in " + crowded + " chests, mostly bread in " + bread);
		helper.assertTrue(emeralds > 900, "Emeralds in only " + emeralds);
		helper.succeed();
	}

	// The building

	static CafePiece build(ServerLevel level, BlockPos middle, Rotation rotation) {
		return build(level, middle, rotation, rotation.ordinal(), chunk -> {
		});
	}

	/** @param decorate what grows in each chunk before something is built there */
	static CafePiece build(ServerLevel level, BlockPos middle, Rotation rotation, int seed, Consumer<ChunkPos> decorate) {
		CafePiece cafe = new CafePiece(level.getStructureTemplateManager(), middle, rotation);
		Structures.place(level, new StructureStart(cafe(level).value(), ChunkPos.containing(middle), 0, new PiecesContainer(List.of(cafe))), seed, decorate);
		// The game limits the one that it builds to the chunk that it built last.
		return new CafePiece(level.getStructureTemplateManager(), middle, rotation);
	}

	/** Like an acacia, whose leaves reach far to one side. */
	private static List<BlockPos> growTree(ServerLevel level, BlockPos foot, Direction side) {
		List<BlockPos> tree = new ArrayList<>();
		BlockPos.betweenClosed(foot, foot.above(4)).forEach(pos -> tree.add(pos.immutable()));
		tree.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.ACACIA_LOG.defaultBlockState()));
		BlockPos top = foot.above(5).relative(side, 2);
		level.setBlockAndUpdate(foot.above(4).relative(side), Blocks.ACACIA_LOG.defaultBlockState());
		tree.add(foot.above(4).relative(side));
		BlockPos.betweenClosed(top.offset(-2, 0, -2), top.offset(2, 0, 2)).forEach(pos -> {
			level.setBlock(pos, Blocks.ACACIA_LEAVES.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			tree.add(pos.immutable());
		});
		return tree;
	}

	/** Far away from all other tests, in an empty flat world. */
	@GameTest(maxTicks = 100)
	public void standsInEveryDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (Rotation rotation : Rotation.values()) {
			// Not in the middle of a chunk, so that all of its chunks cut it differently.
			BlockPos ground = Structures.surface(level, 44000 + 103 * rotation.ordinal(), 44005);
			BlockPos middle = ground.above(rotation.ordinal());
			level.setBlockAndUpdate(ground.above(), Blocks.LAVA.defaultBlockState());
			level.setBlockAndUpdate(ground.above().north(9), Blocks.LAVA.defaultBlockState());
			BlockPos.betweenClosed(ground.offset(-9, 1, -9), ground.offset(-5, 6, -5)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState()));
			// A cave that comes up next to it.
			BlockPos.betweenClosed(ground.offset(5, -3, -5), ground.offset(5, 0, -5)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
			List<BlockPos> through = growTree(level, ground.above().south(2), Direction.EAST);
			List<BlockPos> beside = growTree(level, ground.offset(9, 1, 5), Direction.WEST);
			List<BlockPos> away = growTree(level, ground.offset(4, 1, -11), Direction.NORTH);
			CafePiece cafe = build(level, middle, rotation);
			String where = " with " + rotation;
			assertCafe(helper, level, cafe, ground.getY(), where);
			Predicate<BlockPos> isTree = pos -> level.getBlockState(pos).is(Blocks.ACACIA_LOG) || level.getBlockState(pos).is(Blocks.ACACIA_LEAVES);
			BlockPos hole = middle.offset(5, 0, -5);
			helper.assertTrue(level.getBlockState(hole).is(Blocks.GRASS_BLOCK) && level.getBlockState(hole.below()).is(Blocks.DIRT), "There is a hole next to it" + where);
			helper.assertTrue(through.stream().noneMatch(isTree), "A tree grows through it" + where);
			helper.assertTrue(beside.stream().noneMatch(isTree), "A part of a tree is left beside it" + where);
			helper.assertTrue(away.stream().allMatch(isTree), "A tree that is not in the way is gone" + where);
			BlockPos.betweenClosedStream(cafe.getBoundingBox()).forEach(pos -> helper.assertFalse(level.getFluidState(pos).is(FluidTags.LAVA), "Lava at " + pos.subtract(middle) + where));
		}

		helper.succeed();
	}

	private static List<Villager> baristas(ServerLevel level, CafePiece cafe) {
		return level.getEntitiesOfClass(Villager.class, AABB.of(cafe.getBoundingBox()).inflate(4.0));
	}

	static void assertCafe(GameTestHelper helper, ServerLevel level, CafePiece cafe, int groundHeight, String where) {
		Map<Block, Integer> counts = new HashMap<>();
		BlockPos middle = cafe.middle();

		// Every block of the file, turned the right way, and as it would be if a player had put it there.
		for (Block block : BuiltInRegistries.BLOCK) {
			for (var info : cafe.template().filterBlocks(cafe.templatePosition(), cafe.placeSettings(), block)) {
				BlockState state = level.getBlockState(info.pos());
				BlockPos place = info.pos().subtract(middle);
				helper.assertTrue(state == info.state(), state + " instead of " + info.state() + " at " + place + where);
				// A campfire looks at the block below only when that changes.
				helper.assertTrue(block == Blocks.CAMPFIRE || Block.updateFromNeighbourShapes(state, level, info.pos()) == state, state + " would change to " + Block.updateFromNeighbourShapes(state, level, info.pos()) + " at " + place + where);
				helper.assertTrue(!isFromElsewhere(BuiltInRegistries.BLOCK.getKey(block).getPath()), state + " is from another dimension" + where);
				counts.merge(block, 1, Integer::sum);
			}
		}

		Map.of(Blocks.CHEST, 2, Coffee.FRENCH_PRESS, 1, Coffee.PAN, 2, Blocks.CAMPFIRE, 1, Blocks.FURNACE, 1, CoffeeWood.WALL_SIGN, 1, CoffeeWood.SHELF, 1)
				.forEach((block, count) -> helper.assertTrue(count.equals(counts.get(block)), counts.get(block) + " of " + block + where));
		helper.assertTrue(counts.values().stream().mapToInt(Integer::intValue).sum() == 12 * 8 * 12 + 58, "Another number of blocks: " + counts + where);
		helper.assertTrue(level.getBlockState(at(cafe, PRESS)).getValue(FrenchPressBlock.LIQUID) == FrenchPressBlock.Liquid.NONE, "The press is not empty" + where);
		// The other way round its handle would be in front of the barista's face.
		helper.assertTrue(level.getBlockState(at(cafe, PRESS)).getValue(FrenchPressBlock.FACING) == cafe.doorSide().getOpposite(), "The handle of the press points to the middle of the window" + where);

		for (BlockPos pos : BlockPos.betweenClosed(at(cafe, -5, 0, -4), at(cafe, 6, 8, 7))) {
			switch (level.getBlockEntity(pos)) {
				case ChestBlockEntity chest -> {
					helper.assertTrue(LOOT.equals(chest.getLootTable()), "A chest has the loot of " + chest.getLootTable() + where);
					helper.assertFalse(ChestBlock.isChestBlockedAt(level, pos), "A chest doesn't open" + where);
					chest.unpackLootTable(null);
					helper.assertTrue(chest.countItem(Coffee.BEANS.get(Roast.BERRY)) >= 4, "Not enough berries in a chest" + where);
				}
				case ShelfBlockEntity shelf -> {
					helper.assertTrue(shelf.getItems().stream().noneMatch(ItemStack::isEmpty), "Not all three things are on the shelf: " + shelf.getItems() + where);
					helper.assertTrue(shelf.getItems().stream().noneMatch(CafeTest::isFromElsewhere), "Something from another dimension is on the shelf: " + shelf.getItems() + where);
				}
				case SignBlockEntity sign -> helper.assertTrue(sign.getText(SignTextSlot.FRONT).getMessages(false).stream().anyMatch(line -> line.getString().equals("Café")), "The sign says "
						+ sign.getText(SignTextSlot.FRONT).getMessages(false) + where);
				case null, default -> {
				}
			}
		}

		int berries = 0;

		for (int z = 0; z < 2; z++) {
			PanBlockEntity pan = (PanBlockEntity) level.getBlockEntity(at(cafe, 5, 2, z));
			pan.look(level);

			for (int place = 0; place < PanBlockEntity.PLACES; place++) {
				helper.assertTrue(pan.get(place) == null || pan.get(place) == Roast.BERRY, "There is " + pan.get(place) + " in a new pan" + where);
				berries += pan.get(place) == null ? 0 : 1;
			}
		}

		helper.assertTrue(berries == 14, berries + " berries in the pans" + where);

		// The way in, from the grass to the door, and through the gate to the chests.
		for (BlockPos plan : List.of(new BlockPos(1, 1, 6), new BlockPos(0, 1, 6), new BlockPos(1, 1, 5), new BlockPos(1, 1, 4), new BlockPos(1, 1, 2), new BlockPos(1, 1, 1), new BlockPos(1, 1, 0),
				new BlockPos(-1, 1, 0), new BlockPos(-2, 1, 0), POST, new BlockPos(-2, 1, 2))) {
			helper.assertTrue(Structures.isFree(level, at(cafe, plan)) && Structures.isFree(level, at(cafe, plan.above())), "Something is in the way at " + plan + where);
		}

		// Nothing hangs in the air.
		for (int x = -3; x <= 3; x++) {
			for (int z = -2; z <= 6; z++) {
				for (BlockPos pos = at(cafe, x, 0, z); pos.getY() > groundHeight; pos = pos.below()) {
					helper.assertTrue(level.getBlockState(pos).isCollisionShapeFullBlock(level, pos), level.getBlockState(pos) + " below the floor at " + x + ", " + z + where);
				}
			}
		}

		List<Villager> baristas = baristas(level, cafe);
		helper.assertTrue(baristas.size() == 1, baristas.size() + " villagers" + where);
		Villager barista = baristas.getFirst();
		helper.assertTrue(barista.getVillagerData().profession().is(Barista.PROFESSION) && barista.blockPosition().equals(at(cafe, POST)) && barista.getDirection() == cafe.doorSide(),
				"The barista is " + barista.getVillagerData().profession() + " at " + barista.position() + " and looks to " + barista.getDirection() + where);
	}

	/** When the game saves a café whose chunks are only there in part, the rest must not turn around. */
	@GameTest
	public void isSavedWithItsDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);

		for (Rotation rotation : Rotation.values()) {
			BlockPos middle = new BlockPos(1234, 70, -987);
			ChunkPos chunk = ChunkPos.containing(middle);
			StructureStart start = new StructureStart(cafe(level).value(), chunk, 0, new PiecesContainer(List.of(new CafePiece(level.getStructureTemplateManager(), middle, rotation))));
			CompoundTag tag = start.createTag(context, chunk);
			StructureStart loaded = StructureStart.loadStaticStart(context, tag, level.getSeed());
			helper.assertTrue(piece(loaded).getRotation() == rotation && piece(loaded).middle().equals(middle), rotation + " became " + piece(loaded).getRotation() + " at " + piece(loaded).middle());
			helper.assertTrue(loaded.getBoundingBox().equals(start.getBoundingBox()), "The box changed to " + loaded.getBoundingBox());
		}

		helper.succeed();
	}

	/** As with the place command, which allows every biome. */
	@GameTest(maxTicks = 100)
	public void canBePlacedByHand(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(2800, 2800);
		StructureStart start = cafe(level).value().generate(cafe(level), level.dimension(), level.registryAccess(), level.getChunkSource().getGenerator(),
				level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED),
				level.getChunkSource().randomState(), level.getStructureTemplateManager(), level.getSeed(), chunk, 0, level, biome -> true);
		helper.assertTrue(start.isValid(), "Nothing to place");
		BlockPos ground = Structures.surface(level, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
		helper.assertTrue(piece(start).middle().equals(ground), "It should be at " + ground + ", but is at " + piece(start).middle());
		Structures.place(level, start, 7);
		assertCafe(helper, level, piece(start), ground.getY(), " by hand");
		helper.succeed();
	}

	// Life in it

	/** A café in its own corner of the world that goes on living as long as the test. */
	private static CafePiece live(GameTestHelper helper, int number, Rotation rotation) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(2900 + 20 * number, 2900);
		CafePiece cafe = build(level, Structures.surface(level, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()), rotation);
		level.getChunk(chunk.x(), chunk.z()).setStartForStructure(cafe(level).value(), new StructureStart(cafe(level).value(), chunk, 0, new PiecesContainer(List.of(cafe))));
		level.getChunk(chunk.x(), chunk.z()).addReferenceForStructure(cafe(level).value(), chunk.pack());
		ChunkPos.rangeClosed(chunk, 1).forEach(each -> level.setChunkForced(each.x(), each.z(), true));
		// Mobs only move where the land around is there too, and nobody waits for it.
		ChunkPos.rangeClosed(chunk, 3).forEach(each -> level.getChunk(each.x(), each.z()));
		return cafe;
	}

	private static void end(GameTestHelper helper, CafePiece cafe) {
		ServerLevel level = helper.getLevel();
		level.getEntitiesOfClass(Entity.class, AABB.of(cafe.getBoundingBox()).inflate(16.0)).forEach(Entity::discard);
		ChunkPos.rangeClosed(ChunkPos.containing(cafe.middle()), 1).forEach(each -> level.setChunkForced(each.x(), each.z(), false));
		helper.succeed();
	}

	/** Never out of the two places behind the window. */
	private static boolean isBehindTheCounter(CafePiece cafe, Entity entity) {
		AABB booth = AABB.encapsulatingFullBlocks(at(cafe, -2, 1, 2), at(cafe, -1, 3, 2));
		return booth.contains(entity.position());
	}

	@GameTest(maxTicks = 8000)
	public void baristaWorksAndStaysBehindTheCounter(GameTestHelper helper) {
		CafePiece cafe = live(helper, 0, Rotation.CLOCKWISE_90);
		ServerLevel level = helper.getLevel();
		Villager barista = baristas(level, cafe).getFirst();
		GlobalPos press = GlobalPos.of(level.dimension(), at(cafe, PRESS));
		helper.onEachTick(() -> {
			helper.assertTrue(isBehindTheCounter(cafe, barista), "It got out to " + barista.position().subtract(Vec3.atLowerCornerOf(cafe.middle())));
			barista.getBrain().setActiveActivityIfPossible(Activity.WORK);
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(barista.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, press), "It doesn't find the press"))
				.thenExecute(() -> barista.getOffers().forEach(MerchantOffer::setToOutOfStock))
				.thenWaitUntil(() -> helper.assertTrue(barista.getOffers().stream().noneMatch(MerchantOffer::isOutOfStock), "There is nothing new to buy"))
				.thenExecute(() -> end(helper, cafe));
	}

	/** With a helmet, so that they don't burn. They see it over the counter and through the window, and want nothing else. */
	private static Zombie zombie(ServerLevel level, BlockPos pos, boolean baby, ItemStack weapon) {
		Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		zombie.snapTo(Vec3.atBottomCenterOf(pos));
		zombie.setBaby(baby);
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
		zombie.setItemSlot(EquipmentSlot.MAINHAND, weapon);
		zombie.setPersistenceRequired();
		level.addFreshEntity(zombie);
		return zombie;
	}

	private static void besiege(GameTestHelper helper, int number, Rotation rotation, ItemStack weapon) {
		CafePiece cafe = live(helper, number, rotation);
		ServerLevel level = helper.getLevel();
		Villager barista = baristas(level, cafe).getFirst();
		List<Zombie> zombies = new ArrayList<>();
		AtomicBoolean isOver = new AtomicBoolean();
		int[] wanted = {0};

		for (boolean baby : new boolean[] {false, true}) {
			// At the window, in the shop, at the chests, and on the roof.
			for (BlockPos plan : List.of(new BlockPos(-2, 1, 5), new BlockPos(-1, 1, 6), new BlockPos(-2, 2, 4), new BlockPos(1, 1, 1), new BlockPos(1, 1, 2), new BlockPos(-1, 1, 0), new BlockPos(-2, 1, 0),
					new BlockPos(-2, 2, -1), new BlockPos(0, 5, 0))) {
				zombies.add(zombie(level, at(cafe, plan), baby, weapon.copy()));
			}
		}

		helper.onEachTick(() -> {
			if (isOver.get()) {
				return;
			}

			helper.assertTrue(barista.isAlive() && barista.getHealth() == barista.getMaxHealth(), "The barista was hit, " + barista.getLastHurtByMob() + " is at "
					+ (barista.getLastHurtByMob() == null ? null : barista.getLastHurtByMob().position().subtract(Vec3.atLowerCornerOf(cafe.middle()))) + " with " + rotation);
			helper.assertTrue(isBehindTheCounter(cafe, barista), "It got out to " + barista.position().subtract(Vec3.atLowerCornerOf(cafe.middle())));
			zombies.forEach(zombie -> helper.assertFalse(isBehindTheCounter(cafe, zombie), (zombie.isBaby() ? "A small" : "A") + " zombie got in"));

			// Those with spears hit each other. Whoever is angry with another one for it turns back to the barista.
			if (helper.getTick() % 20 == 0) {
				zombies.stream().filter(zombie -> zombie.isAlive() && zombie.getTarget() instanceof Zombie).forEach(zombie -> zombie.setTarget(barista));
			}

			if (zombies.stream().anyMatch(zombie -> zombie.isAlive() && zombie.getTarget() == barista)) {
				wanted[0]++;
			}
		});
		helper.runAfterDelay(1200, () -> {
			isOver.set(true);
			List<String> left = zombies.stream().filter(Zombie::isAlive).map(zombie -> zombie.position().subtract(Vec3.atLowerCornerOf(cafe.middle())) + " wants " + (zombie.getTarget() == null ? null : zombie.getTarget().getType().toShortString())).toList();
			System.out.println("Café: " + left.size() + " of " + zombies.size() + " zombies with " + weapon + " are left, and somebody wanted the barista for " + wanted[0] + " ticks: " + left);
			helper.assertTrue(wanted[0] > 600, "Somebody wanted the barista for only " + wanted[0] + " ticks");
			end(helper, cafe);
		});
	}

	@GameTest(maxTicks = 1300)
	public void zombiesDoNotReachTheBarista(GameTestHelper helper) {
		besiege(helper, 1, Rotation.NONE, ItemStack.EMPTY);
	}

	@GameTest(maxTicks = 1300)
	public void zombiesDoNotReachTheBaristaInTurnedCafes(GameTestHelper helper) {
		besiege(helper, 2, Rotation.COUNTERCLOCKWISE_90, new ItemStack(Items.IRON_SWORD));
	}

	@GameTest(maxTicks = 1300)
	public void spearsDoNotReachTheBarista(GameTestHelper helper) {
		besiege(helper, 3, Rotation.CLOCKWISE_180, new ItemStack(Items.IRON_SPEAR));
	}

	/** Wherever a monster could stand there is some light. */
	@GameTest(maxTicks = 200)
	public void isLit(GameTestHelper helper) {
		CafePiece cafe = live(helper, 4, Rotation.NONE);
		ServerLevel level = helper.getLevel();
		helper.runAfterDelay(100, () -> {
			int places = 0;

			for (BlockPos plan : BlockPos.betweenClosed(-4, 1, -3, 4, 9, 5)) {
				BlockPos pos = at(cafe, plan);

				// Inside, on the terrace, and on the roof. Behind it there is only grass.
				if ((Math.abs(plan.getX()) < 4 && plan.getZ() > -3 || plan.getY() > 3) && Structures.isFree(level, pos) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
					places++;
					helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) > 0, "It is dark at " + plan);
				}
			}

			helper.assertTrue(places > 40, "Only " + places + " places");
			end(helper, cafe);
		});
	}

	/** Berries in the pans of a new café are fresh when someone comes there for the first time, no matter how old the world is, and dry from then on. */
	@GameTest(maxTicks = 100)
	public void berriesDryFromNowOn(GameTestHelper helper) {
		CafePiece cafe = live(helper, 5, Rotation.NONE);
		ServerLevel level = helper.getLevel();
		helper.runAfterDelay(50, () -> {
			PanBlockEntity pan = (PanBlockEntity) level.getBlockEntity(at(cafe, 5, 2, 1));
			pan.look(level);
			helper.assertTrue(pan.get(0) == Roast.BERRY, "It is " + pan.get(0) + " already");
			CompoundTag tag = pan.saveWithoutMetadata(level.registryAccess());
			helper.assertTrue(tag.getLongOr("time", -5) == level.getGameTime(), "It doesn't count the time: " + tag);
			end(helper, cafe);
		});
	}

	@GameTest(maxTicks = 100)
	public void oneArrivesAtTheDoor(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (Rotation rotation : Rotation.values()) {
			BlockPos ground = Structures.surface(level, 46008 + 160 * rotation.ordinal(), 46008);
			CafePiece cafe = build(level, ground, rotation);
			StructureStart start = new StructureStart(cafe(level).value(), ChunkPos.containing(ground), 0, new PiecesContainer(List.of(cafe)));
			helper.assertTrue(TeleportCommand.bring(player, level, start), "No place with " + rotation);
			Vec3 door = Vec3.atCenterOf(at(cafe, 1, 1, 3));
			helper.assertTrue(player.position().distanceTo(door) < 9.0 && player.getY() == ground.getY() + 1, "One arrives at " + player.position().subtract(door) + " from the door with " + rotation);
			helper.assertTrue(player.getLookAngle().dot(door.subtract(player.getEyePosition()).normalize()) > 0.95, "One looks elsewhere with " + rotation);
		}

		player.discard();
		helper.succeed();
	}

	// Where in the world

	static boolean isSavanna(BiomeResolver biomes, int x, int y, int z) {
		return SAVANNAS.stream().anyMatch(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z))::is);
	}

	private static StructureStart find(Structures.World world, ChunkPos chunk) {
		return world.ask(cafe(world.level()), chunk, cafe(world.level()).value().biomes()::contains);
	}

	static String name(StructureStart start) {
		return start.isValid() ? start.getChunkPos() + " " + piece(start).middle().toShortString() + " " + piece(start).getRotation() : "nothing";
	}

	/** In real worlds: how many there are and how far apart, on which land, and how long the game thinks about it. */
	@GameTest(maxTicks = 400)
	public void standsOnGoodLand(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Rotation, Integer> directions = new EnumMap<>(Rotation.class);
		int squares = 0;
		int all = 0;
		int holes = 0;
		List<Integer> distances = new ArrayList<>();
		Holder<Structure> village = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_SAVANNA);
		RandomSpreadStructurePlacement villages = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET)
				.getOrThrow(BuiltinStructureSets.VILLAGES).value().placement();

		for (long seed : new long[] {1L, 20250731L, -77L, 4L}) {
			Structures.World world = Structures.World.overworld(level, seed);
			BiomeResolver biomes = world.generator().getBiomeSource().createUncachedResolver(world.random());
			List<ChunkPos> asked = new ArrayList<>();

			for (int x = -400; x < 400; x += placement(level).spacing()) {
				for (int z = -400; z < 400; z += placement(level).spacing()) {
					asked.add(placement(level).getPotentialStructureChunk(seed, x, z));
				}
			}

			long time = System.nanoTime();
			List<StructureStart> starts = asked.stream().map(chunk -> find(world, chunk)).filter(StructureStart::isValid).toList();
			long duration = (System.nanoTime() - time) / 1000;
			int savannas = (int) asked.stream().filter(chunk -> isSavanna(biomes, chunk.getMiddleBlockX(), 319, chunk.getMiddleBlockZ())).count();
			squares += savannas;
			all += starts.size();
			System.out.println("Café: " + starts.size() + " with the seed " + seed + " for " + savannas + " of " + asked.size() + " chunks that are in a savanna, " + duration / savannas / 1000
					+ " ms for each of them");

			for (StructureStart start : starts) {
				CafePiece cafe = piece(start);
				BlockPos middle = cafe.middle();
				BoundingBox box = cafe.getBoundingBox();
				String where = " at " + name(start) + " with the seed " + seed;
				directions.merge(cafe.getRotation(), 1, Integer::sum);
				helper.assertTrue(isSavanna(biomes, middle.getX(), 319, middle.getZ()), "Not in a savanna" + where);
				helper.assertTrue(ChunkPos.containing(middle).getChessboardDistance(start.getChunkPos()) <= 2, "Far from its start" + where);
				helper.assertTrue(box.minX() >> 4 == box.maxX() >> 4 && box.minZ() >> 4 == box.maxZ() >> 4, "In more than one chunk" + where);
				int[] ground = BlockPos.betweenClosedStream(box).filter(pos -> pos.getY() == box.minY()).mapToInt(pos -> world.ground(pos.getX(), pos.getZ())).sorted().toArray();
				// A narrow cave may come up to the surface there. The foundation fills it.
				int lowest = ground[10];
				int highest = ground[ground.length - 1];
				holes += ground[0] < lowest - 3 ? 1 : 0;
				helper.assertTrue(lowest >= world.generator().getSeaLevel(), "In the water, from " + lowest + " to " + highest + where);
				// Between the places that it looked at there may be a bump or a hole.
				helper.assertTrue(highest - lowest <= 6 && middle.getY() >= lowest - 1 && middle.getY() <= highest + 1, "The land goes from " + lowest + " to " + highest + where);
				BlockPos way = middle.relative(cafe.doorSide(), 7);
				helper.assertTrue(world.ground(way.getX(), way.getZ()) == middle.getY(), "One can't walk in" + where);
				starts.stream().filter(other -> other != start).mapToInt(other -> (int) Math.sqrt(piece(other).middle().distSqr(middle))).min().ifPresent(distances::add);

				for (ChunkPos chunk : ChunkPos.rangeClosed(ChunkPos.containing(middle), 6).toList()) {
					if (villages.getPotentialStructureChunk(seed, chunk.x(), chunk.z()).equals(chunk)) {
						helper.assertFalse(world.ask(village, chunk, village.value().biomes()::contains).isValid(), "A village in " + chunk + where);
					}
				}
			}

			BuildingSearch search = CafeCommandTest.search(world.forgetful(), chunk -> null);
			StructureStart nearest = starts.stream().min(Comparator.comparingDouble(start -> Math.hypot(piece(start).middle().getX(), piece(start).middle().getZ()))).orElseThrow();
			time = System.nanoTime();
			String found = name(search.find(BlockPos.ZERO, start -> true).start());
			long first = (System.nanoTime() - time) / 1000000;
			time = System.nanoTime();
			search.find(BlockPos.ZERO, start -> true);
			System.out.println("Café: the nearest one is " + found + ", found in " + first + " ms, and the second time in " + (System.nanoTime() - time) / 1000000 + " ms");
			helper.assertTrue(found.equals(name(nearest)), "The command finds " + found + " instead of " + name(nearest) + " with the seed " + seed);

			Collections.shuffle(asked, new Random(seed));
			Structures.World other = world.forgetful();
			Set<String> again = new HashSet<>(asked.parallelStream().map(chunk -> name(find(other, chunk))).filter(name -> !name.equals("nothing")).toList());
			helper.assertTrue(again.equals(new HashSet<>(starts.stream().map(CafeTest::name).toList())), "Other cafés when asked in another order with the seed " + seed);
		}

		Collections.sort(distances);
		System.out.println("Café: " + all + ", " + holes + " of them over a cave, for " + squares + " chunks in savannas, " + directions + ", the next one is " + distances.get(distances.size() / 10) + " to "
				+ distances.get(distances.size() * 9 / 10) + " blocks away, mostly " + distances.get(distances.size() / 2));
		helper.assertTrue(all > squares / 2, "Only " + all + " cafés for " + squares + " chunks in savannas");
		helper.assertTrue(directions.size() == 4, "Only in the directions " + directions);
		helper.assertTrue(distances.getFirst() > 90, "Two are only " + distances.getFirst() + " blocks apart");
		helper.succeed();
	}

	/** Nothing breaks in caves, in the void or between islands in the sky. */
	@GameTest(maxTicks = 200)
	public void oddWorldsAreFine(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Holder<Biome> savanna = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.SAVANNA);
		// A world of its own for each, because what is known about the land of a world is remembered.
		Structures.World nothing = new Structures.World(level, Structures.flat(savanna), Structures.World.overworld(level, 5L).random(), 5L, Structures.OVERWORLD_HEIGHT);
		Structures.World grass = new Structures.World(level, Structures.flat(savanna, new FlatLayerInfo(130, Blocks.STONE)), Structures.World.overworld(level, 5L).random(), 5L, Structures.OVERWORLD_HEIGHT);
		List<ChunkPos> asked = ChunkPos.rangeClosed(new ChunkPos(0, 0), new ChunkPos(127, 127)).filter(chunk -> placement(level).getPotentialStructureChunk(5L, chunk.x(), chunk.z()).equals(chunk)).toList();
		helper.assertTrue(asked.stream().noneMatch(chunk -> find(nothing, chunk).isValid()), "A café in the void");
		helper.assertTrue(!nothing.ask(cafe(level), new ChunkPos(3, 3), biome -> true).isValid(), "A café in the void, by hand");
		helper.assertTrue(asked.stream().filter(chunk -> find(grass, chunk).isValid()).count() > asked.size() / 2, "No cafés in a flat savanna");

		for (var settings : List.of(NoiseGeneratorSettings.NETHER, NoiseGeneratorSettings.END, NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS,
				NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.LARGE_BIOMES)) {
			Structures.World world = Structures.World.of(level, settings, new FixedBiomeSource(savanna), 5L);
			Structures.World low = new Structures.World(level, world.generator(), world.random(), 5L, LevelHeightAccessor.create(0, 256));

			for (Structures.World each : List.of(world.forgetful(), low)) {
				Consumer<StructureStart> check = start -> Optional.of(start).filter(StructureStart::isValid).map(valid -> piece(valid).getBoundingBox()).ifPresent(box ->
						helper.assertTrue(box.minY() > each.height().getMinY() && box.maxY() <= each.height().getMaxY(), "A café at " + box + " in " + settings));
				asked.stream().limit(20).map(chunk -> find(each, chunk)).forEach(check);
				check.accept(each.ask(cafe(level), new ChunkPos(100, -50), biome -> true));
			}
		}

		helper.succeed();
	}
}
