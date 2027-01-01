package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.ThrownDynamite;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.katana.Katanas;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.SaplingerType;

/** The blocks of the ferrite caves: how they are mined, what they are good for, and what the rest of this mod does with them. */
public class FerriteTest {
	private static final List<Block> ALL = List.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Ferrite.THERMITE);

	private static String drops(GameTestHelper helper, Block block, ItemStack tool) {
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 1.5), tool);
		BlockPos pos = new BlockPos(3, 1, 3);
		helper.setBlock(pos, block);
		player.gameMode.destroyBlock(helper.absolutePos(pos));
		player.discard();
		List<ItemEntity> items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(pos)).inflate(2.0));
		String drops = items.stream().map(item -> item.getItem().getCount() + " " + item.getItem().getItem()).collect(Collectors.joining(", "));
		items.forEach(Entity::discard);
		return drops;
	}

	private static ItemStack pickaxe(GameTestHelper helper, Item item, ResourceKey<Enchantment> enchantment, int strength) {
		ItemStack stack = new ItemStack(item);
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), strength);
		return stack;
	}

	/** They drop themselves, never more than one, and only to somebody with the right pickaxe. */
	@GameTest
	public void mining(GameTestHelper helper) {
		for (Block block : ALL) {
			String itself = "1 " + block.asItem();
			boolean needsStone = block == Ferrite.IRON_FERRITE;
			helper.assertTrue(drops(helper, block, ItemStack.EMPTY).isEmpty() && drops(helper, block, new ItemStack(Items.NETHERITE_SHOVEL)).isEmpty(), block + " drops without a pickaxe");
			String wood = drops(helper, block, new ItemStack(Items.WOODEN_PICKAXE));
			helper.assertTrue(wood.equals(needsStone ? "" : itself), "With a wooden pickaxe " + block + " drops " + wood);

			for (ItemStack tool : List.of(new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.NETHERITE_PICKAXE), pickaxe(helper, Items.DIAMOND_PICKAXE, Enchantments.FORTUNE, 3), pickaxe(helper, Items.DIAMOND_PICKAXE, Enchantments.SILK_TOUCH, 1))) {
				for (int i = 0; i < 10; i++) {
					String drops = drops(helper, block, tool.copy());
					helper.assertTrue(drops.equals(itself), "With " + tool + " " + block + " drops " + drops);
				}
			}

			BlockPos pos = helper.absolutePos(new BlockPos(3, 1, 3));
			float hardness = block.defaultBlockState().getDestroySpeed(helper.getLevel(), pos);
			helper.assertTrue(hardness == (needsStone ? 3.0F : 1.5F), block + " is as hard as " + hardness);
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 320)
	public void smelting(GameTestHelper helper) {
		List<AbstractFurnaceBlockEntity> furnaces = new ArrayList<>();

		for (Block block : List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER)) {
			BlockPos pos = new BlockPos(1 + furnaces.size(), 1, 1);
			helper.setBlock(pos, block);
			AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
			furnace.setItem(0, new ItemStack(Ferrite.IRON_FERRITE, 3));
			furnace.setItem(1, new ItemStack(Items.COAL));
			furnaces.add(furnace);
		}

		long start = helper.getLevel().getGameTime();
		long[] took = new long[3];
		helper.onEachTick(() -> {
			for (int i = 0; i < 3; i++) {
				if (took[i] == 0 && !furnaces.get(i).getItem(2).isEmpty()) {
					took[i] = helper.getLevel().getGameTime() - start;
				}
			}
		});
		helper.startSequence().thenIdle(215).thenExecute(() -> {
			helper.assertTrue(Math.abs(took[0] - 200) <= 2 && Math.abs(took[1] - 100) <= 2 && took[2] == 0, "It takes " + Arrays.toString(took) + " ticks");
			helper.assertTrue(furnaces.get(0).getItem(2).is(Katanas.PUREST_IRON_INGOT) && furnaces.get(0).getItem(2).getCount() == 1, "It makes " + furnaces.get(0).getItem(2));
			helper.assertTrue(furnaces.get(1).getItem(2).is(Katanas.PUREST_IRON_INGOT) && furnaces.get(1).getItem(2).getCount() == 2, "A blast furnace makes " + furnaces.get(1).getItem(2));
		}).thenSucceed();
	}

	/** Nothing that takes iron ore or any stone takes them by mistake, and who has the ore learns what to do with it. What is made of ferrite is in {@link FerriteBlocksTest}. */
	@GameTest
	public void recipes(GameTestHelper helper) {
		Map<Block, Set<String>> uses = new HashMap<>();

		helper.getLevel().recipeAccess().getRecipes().forEach(recipe -> recipe.value().placementInfo().ingredients().forEach(ingredient -> Stream.of(Ferrite.IRON_FERRITE, Ferrite.THERMITE).filter(block -> ingredient.test(new ItemStack(block)))
				.forEach(block -> uses.computeIfAbsent(block, key -> new TreeSet<>()).add(recipe.id().identifier().toString()))));
		helper.assertTrue(uses.equals(Map.of(Ferrite.IRON_FERRITE, Set.of("quality_of_life:purest_iron_ingot_from_blasting", "quality_of_life:purest_iron_ingot_from_smelting"))), "They are used for " + uses);

		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 1.5), ItemStack.EMPTY);
		ResourceKey<Recipe<?>> recipe = ResourceKey.create(Registries.RECIPE, QualityOfLife.id("purest_iron_ingot_from_smelting"));
		helper.assertTrue(!player.getRecipeBook().contains(recipe), "The player knows it already");
		player.getInventory().setItem(3, new ItemStack(Ferrite.IRON_FERRITE));
		player.inventoryMenu.broadcastChanges();
		helper.assertTrue(player.getRecipeBook().contains(recipe), "The player does not learn how to smelt it");
		player.discard();

		List<String> words = new ItemStack(Ferrite.THERMITE).getTooltipLines(Item.TooltipContext.of(helper.getLevel()), null, TooltipFlag.NORMAL).stream().map(Component::getString).toList();
		helper.assertTrue(words.size() == 2, "Thermite says " + words);
		helper.succeed();
	}

	// With the rest of this mod

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	/** What the game puts into caves finds its place in them too, but none of its ores, which would take the place of ferrite. */
	@GameTest
	public void likeStoneForTheGame(GameTestHelper helper) {
		BlockState ferrite = Ferrite.FERRITE.defaultBlockState();
		Stream.of(BlockTags.DRIPSTONE_REPLACEABLE, BlockTags.MOSS_REPLACEABLE, BlockTags.LUSH_GROUND_REPLACEABLE, BlockTags.AZALEA_ROOT_REPLACEABLE, BlockTags.SCULK_REPLACEABLE, BlockTags.SCULK_REPLACEABLE_WORLD_GEN, BlockTags.BATS_SPAWNABLE_ON)
				.forEach(tag -> helper.assertTrue(ferrite.is(tag) && Blocks.STONE.defaultBlockState().is(tag), "Ferrite is not in " + tag.location()));
		helper.assertTrue(ferrite.is(BlockTags.SULFUR_SPIKE_REPLACEABLE) == Blocks.STONE.defaultBlockState().is(BlockTags.SULFUR_SPIKE_REPLACEABLE), "Spikes of sulfur grow on one of ferrite and stone");
		Stream.of(BlockTags.STONE_ORE_REPLACEABLES, BlockTags.DEEPSLATE_ORE_REPLACEABLES, BlockTags.BASE_STONE_OVERWORLD).forEach(tag -> helper.assertTrue(!ferrite.is(tag), "Ferrite is in " + tag.location()));
		helper.succeed();
	}

	/** In a dark room with this floor. */
	private static int bats(GameTestHelper helper, Block floor, BlockPos room) {
		helper.setBlock(room.below(), floor);
		return (int) IntStream.range(0, 400).filter(i -> SpawnPlacements.checkSpawnRules(EntityTypes.BAT, helper.getLevel(), EntitySpawnReason.NATURAL, helper.absolutePos(room), helper.getLevel().getRandom())).count();
	}

	@GameTest(maxTicks = 100)
	public void batsLikeIt(GameTestHelper helper) {
		BlockPos room = new BlockPos(3, 3, 3);
		BlockPos.betweenClosed(1, 1, 1, 5, 6, 5).forEach(pos -> helper.setBlock(pos.immutable(), pos.equals(room) || pos.equals(room.above()) ? Blocks.AIR : Ferrite.FERRITE));
		// Until it is dark in there.
		helper.startSequence().thenIdle(40).thenExecute(() -> {
			int ferrite = bats(helper, Ferrite.FERRITE, room);
			int stone = bats(helper, Blocks.STONE, room);
			int cobblestone = bats(helper, Blocks.COBBLESTONE, room);
			System.out.println("PLAYTHROUGH measured: of 400 tries for a bat " + ferrite + " work on ferrite, " + stone + " on stone and " + cobblestone + " on cobblestone");
			helper.assertTrue(stone > 120 && Math.abs(ferrite - stone) < 80 && cobblestone == 0, "Of 400 tries for a bat " + ferrite + " work on ferrite, " + stone + " on stone and " + cobblestone + " on cobblestone");
			BlockPos.betweenClosed(1, 1, 1, 5, 6, 5).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		}).thenSucceed();
	}

	/** In the patches of cobblestone it breaks the cobblestone and leaves the ore. */
	@GameTest
	public void miningTntInPatches(GameTestHelper helper) {
		List<Block> rocks = List.of(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLED_DEEPSLATE);
		List<Block> ores = List.of(Blocks.COAL_ORE, Blocks.COPPER_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			int sum = pos.getX() + pos.getY() + pos.getZ();
			helper.setBlock(pos.immutable(), sum % 4 == 1 ? ores.get((pos.getX() * 3 + pos.getZ()) % ores.size()) : rocks.get(sum % 3));
		});
		helper.setBlock(new BlockPos(3, 3, 3), Blocks.AIR);
		int ore = ores.stream().mapToInt(block -> count(helper, block)).sum();
		int rock = rocks.stream().mapToInt(block -> count(helper, block)).sum();
		Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 3, 3)));
		PrimedTnt tnt = new PrimedTnt(helper.getLevel(), spot.x, spot.y, spot.z, null);
		tnt.setBlockState(Dynamite.MINING_TNT.defaultBlockState());
		tnt.setDeltaMovement(Vec3.ZERO);
		tnt.setFuse(1);
		tnt.tick();
		int broken = rock - rocks.stream().mapToInt(block -> count(helper, block)).sum();
		helper.assertTrue(broken > 20 && ores.stream().mapToInt(block -> count(helper, block)).sum() == ore, "Mining TNT broke " + broken + " blocks of cobblestone, and of " + ore + " ores there are " + ores.stream().mapToInt(block -> count(helper, block)).sum());
		helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(5.0)).forEach(Entity::discard);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		helper.succeed();
	}

	/** Mining TNT digs through ferrite and thermite, without lighting it, and leaves the iron in the wall. */
	@GameTest
	public void miningTnt(GameTestHelper helper) {
		Map<Block, Integer> broken = new HashMap<>();

		for (Block kind : List.of(Blocks.TNT, Dynamite.MINING_TNT)) {
			for (Block rock : List.of(Ferrite.FERRITE, Ferrite.THERMITE)) {
				BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), (pos.getX() + pos.getY() + pos.getZ()) % 4 == 1 ? Ferrite.IRON_FERRITE : rock));
				helper.setBlock(new BlockPos(3, 3, 3), Blocks.AIR);
				int iron = count(helper, Ferrite.IRON_FERRITE);
				int before = count(helper, rock);
				Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 3, 3)));
				PrimedTnt tnt = new PrimedTnt(helper.getLevel(), spot.x, spot.y, spot.z, null);
				tnt.setBlockState(kind.defaultBlockState());
				tnt.setDeltaMovement(Vec3.ZERO);
				tnt.setFuse(1);
				tnt.tick();
				broken.merge(kind, before - count(helper, rock), Integer::sum);
				helper.assertTrue(kind == Blocks.TNT || count(helper, Ferrite.IRON_FERRITE) == iron, "Mining TNT broke " + (iron - count(helper, Ferrite.IRON_FERRITE)) + " of " + iron + " blocks of iron ferrite");
				helper.assertTrue(count(helper, Ferrite.BURNING_THERMITE) == 0, "It lit the thermite");
				helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(5.0)).forEach(Entity::discard);
			}
		}

		System.out.println("MINING TNT broke " + broken.get(Dynamite.MINING_TNT) + " blocks of ferrite and thermite, and TNT " + broken.get(Blocks.TNT));
		helper.assertTrue(broken.get(Dynamite.MINING_TNT) > 1.5 * broken.get(Blocks.TNT), "They broke " + broken);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		helper.succeed();
	}

	@GameTest
	public void miningDynamite(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Item, Integer> broken = new HashMap<>();

		for (Item kind : List.of(Dynamite.DYNAMITE, Dynamite.MINING_DYNAMITE)) {
			for (Block rock : List.of(Ferrite.FERRITE, Ferrite.THERMITE)) {
				BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), pos.getY() > 3 ? Blocks.AIR : (pos.getX() + pos.getY() + pos.getZ()) % 4 == 1 ? Ferrite.IRON_FERRITE : rock));
				int iron = count(helper, Ferrite.IRON_FERRITE);
				int before = count(helper, rock);

				for (int i = 0; i < 4; i++) {
					Vec3 start = helper.absoluteVec(new Vec3(3.2 + i % 2, 6.0, 3.2 + i / 2));
					ThrownDynamite stick = new ThrownDynamite(level, start.x, start.y, start.z, new ItemStack(kind));
					stick.shoot(0.0, -1.0, 0.0, 0.8F, 0.0F);
					level.addFreshEntity(stick);

					for (int tick = 0; tick < 60 && !stick.isRemoved(); tick++) {
						stick.tick();
					}
				}

				broken.merge(kind, before - count(helper, rock), Integer::sum);
				helper.assertTrue(kind == Dynamite.DYNAMITE || count(helper, Ferrite.IRON_FERRITE) == iron, "Mining dynamite broke iron ferrite");
				helper.assertTrue(count(helper, Ferrite.BURNING_THERMITE) == 0, "It lit the thermite");
				level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(6.0)).forEach(Entity::discard);
			}
		}

		System.out.println("MINING DYNAMITE broke " + broken.get(Dynamite.MINING_DYNAMITE) + " blocks of ferrite and thermite, and dynamite " + broken.get(Dynamite.DYNAMITE));
		helper.assertTrue(broken.get(Dynamite.MINING_DYNAMITE) > 1.5 * broken.get(Dynamite.DYNAMITE), "They broke " + broken);
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		helper.succeed();
	}

	/** Their plants grow on ferrite where they grow on stone, and never take the place of one of the blocks. */
	@GameTest
	public void saplingers(GameTestHelper helper) {
		BlockPos spot = new BlockPos(3, 2, 3);

		for (SaplingerType type : SaplingerType.values()) {
			helper.setBlock(spot.below(), Blocks.STONE);
			boolean onStone = type.canGrowAt(helper.getLevel(), helper.absolutePos(spot));
			ALL.forEach(block -> {
				helper.setBlock(spot.below(), block);
				helper.assertTrue(type.canGrowAt(helper.getLevel(), helper.absolutePos(spot)) == onStone, "For " + type + " " + block + " is not like stone");
			});
		}

		helper.assertTrue(ALL.stream().noneMatch(block -> GrowingPlant.canReplace(block.defaultBlockState())), "Plants grow through them");
		helper.succeed();
	}

	/** Spore balls treat ferrite like stone: plants, roots and trees grow on it. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void spores(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// Far above all other tests, because the trees get big.
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		BlockPos middle = corner.offset(5, 1, 5);
		Map<Block, Integer> grown = new HashMap<>();

		for (Block ground : List.of(Blocks.STONE, Ferrite.FERRITE)) {
			for (MushroomType type : MushroomType.values()) {
				BlockPos.betweenClosed(corner.offset(-10, 0, -10), corner.offset(20, 45, 20)).forEach(pos -> level.setBlock(pos, (pos.getY() == corner.getY() && pos.closerThan(middle, 8.0) ? ground : Blocks.AIR).defaultBlockState(),
						Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
				SporeEffects.burst(type, level, Vec3.atBottomCenterOf(middle), middle, null);
				GrowingPlant.finishAll();
				int plants = (int) BlockPos.betweenClosedStream(corner.above(), corner.offset(10, 1, 10)).filter(pos -> !level.getBlockState(pos).isAir()).count();
				helper.assertTrue(plants > 4, "Only " + plants + " plants grew on " + ground + " from a ball of " + type);
				grown.merge(ground, plants, Integer::sum);
				helper.assertTrue(type != MushroomType.BROWN || level.getBlockState(middle).is(Mushrooms.SLOWING_ROOTS), "There are no roots on " + ground);
			}
		}

		System.out.println("MEASURED plants from spore balls: " + grown);
		BlockPos.betweenClosed(corner.offset(-10, 0, -10), corner.offset(20, 45, 20)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0)).forEach(Entity::discard);
		helper.succeed();
	}

	@GameTest
	public void gremlins(GameTestHelper helper) {
		helper.assertTrue(Ferrite.FERRITE.defaultBlockState().is(GremlinSpawner.CAVE_GROUND) && Ferrite.FERRITE.defaultBlockState().is(GremlinSpawner.TOP_GROUND), "Gremlins don't spawn on ferrite");
		helper.assertTrue(!Ferrite.BURNING_THERMITE.defaultBlockState().is(GremlinSpawner.CAVE_GROUND), "They spawn in the fire");
		helper.succeed();
	}
}
