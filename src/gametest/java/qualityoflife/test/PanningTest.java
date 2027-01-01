package qualityoflife.test;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanItem;

/** Sifting sand and gravel for gold. */
public class PanningTest {
	private static final BlockPos BLOCK = new BlockPos(3, 1, 3);
	private static final BlockPos NEXT = new BlockPos(5, 1, 3);

	/** A hill of this block on stone, and someone who looks at it. */
	private static CoffeeTest.Reader start(GameTestHelper helper, ResourceKey<Biome> biome, Block block) {
		CoffeeTest.setBiome(helper, biome);
		CoffeeTest.ground(helper, Blocks.STONE);
		helper.setBlock(BLOCK, block);
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Coffee.PAN, 2));
		look(helper, player, BLOCK);
		return player;
	}

	private static void look(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		Vec3 way = helper.absoluteVec(Vec3.atCenterOf(pos)).subtract(player.getEyePosition());
		player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
		player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
		player.setYHeadRot(player.getYRot());
	}

	private static void hold(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.doTick();
		}
	}

	private static void end(GameTestHelper helper, ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
		helper.killAllEntitiesOfClass(ItemEntity.class);
		CoffeeTest.setBiome(helper, Biomes.PLAINS);
	}

	/** For each block about two seconds, one after the other without letting go. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void siftsWhileHeld(GameTestHelper helper) {
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)) {
			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				CoffeeTest.Reader player = start(helper, biome, block);
				helper.setBlock(NEXT, block);
				CoffeeTest.click(helper, player, BLOCK);
				helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens with " + block + " in " + biome.identifier());
				hold(player, PanItem.SIFT_TICKS - 1);
				helper.assertBlockPresent(block, BLOCK);
				hold(player, 2);
				helper.assertBlockPresent(Blocks.AIR, BLOCK);
				helper.assertTrue(player.isUsingItem(), "It stopped after a block");
				look(helper, player, NEXT);
				hold(player, PanItem.SIFT_TICKS - 1);
				helper.assertBlockPresent(block, NEXT);
				hold(player, 3);
				helper.assertBlockPresent(Blocks.AIR, NEXT);
				helper.assertTrue(player.getMainHandItem().getCount() == 2 && !player.getMainHandItem().isDamaged(), "It took the pan");
				helper.assertTrue(CoffeeTest.items(helper).keySet().stream().allMatch(item -> item == Items.GOLD_NUGGET), "There are " + CoffeeTest.items(helper));
				end(helper, player);
			}
		}

		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void startsOver(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		helper.setBlock(NEXT, Blocks.SAND);
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 30);
		player.releaseUsingItem();
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		look(helper, player, NEXT);
		hold(player, 2);
		look(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		// At the sky and back.
		player.setXRot(-90.0F);
		hold(player, 2);
		look(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		hold(player, 15);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
		end(helper, player);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void findsGold(GameTestHelper helper) {
		RandomSource random = RandomSource.create(7);

		for (Map.Entry<ResourceKey<Biome>, Integer> entry : Map.of(Biomes.DESERT, 8, Biomes.BADLANDS, 4, Biomes.WOODED_BADLANDS, 4, Biomes.ERODED_BADLANDS, 4).entrySet()) {
			Holder<Biome> biome = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(entry.getKey());
			int[] found = new int[3];

			for (int i = 0; i < 80000; i++) {
				found[PanItem.findGold(biome, random)]++;
			}

			double share = (found[1] + found[2]) / 80000.0;
			System.out.println("COFFEE 80000 blocks of " + entry.getKey().identifier() + " have gold in " + share + " of them, " + found[1] + " times one and " + found[2] + " times two nuggets");
			helper.assertTrue(Math.abs(share - 1.0 / entry.getValue()) < 0.01, "It is in " + share);
			helper.assertTrue(entry.getKey() == Biomes.DESERT ? found[2] == 0 : Math.abs(found[1] - found[2]) < 1000, found[1] + " times one and " + found[2] + " times two");
		}

		// And really out of the ground.
		CoffeeTest.Reader player = start(helper, Biomes.BADLANDS, Blocks.RED_SAND);
		CoffeeTest.click(helper, player, BLOCK);

		for (int i = 0; i < 80; i++) {
			hold(player, PanItem.SIFT_TICKS + 2);
			helper.assertBlockPresent(Blocks.AIR, BLOCK);
			helper.setBlock(BLOCK, Blocks.RED_SAND);
		}

		int nuggets = CoffeeTest.items(helper).getOrDefault(Items.GOLD_NUGGET, 0) + player.getInventory().countItem(Items.GOLD_NUGGET);
		System.out.println("COFFEE 80 blocks of red sand gave " + nuggets + " nuggets");
		end(helper, player);
		helper.assertTrue(nuggets >= 5 && nuggets <= 80, "80 blocks gave " + nuggets);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void placesItOtherwise(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		player.setShiftKeyDown(true);
		CoffeeTest.click(helper, player, BLOCK);
		helper.assertTrue(!player.isUsingItem(), "Sneaking sifts");
		helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
		player.setShiftKeyDown(false);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.PAN));
		helper.setBlock(BLOCK, Blocks.SANDSTONE);
		helper.setBlock(BLOCK.above(), Blocks.AIR);
		CoffeeTest.click(helper, player, BLOCK);
		helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
		end(helper, player);

		for (ResourceKey<Biome> biome : List.of(Biomes.BEACH, Biomes.PLAINS, Biomes.SAVANNA)) {
			player = start(helper, biome, Blocks.SAND);
			helper.setBlock(BLOCK.above(), Blocks.AIR);
			CoffeeTest.click(helper, player, BLOCK);
			helper.assertTrue(!player.isUsingItem(), "There is gold in " + biome.identifier());
			helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
			end(helper, player);
		}

		helper.setBlock(BLOCK.above(), Blocks.AIR);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void onlyThoseWhoMayDig(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		player.setGameMode(GameType.ADVENTURE);
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 60);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		helper.assertBlockPresent(Blocks.AIR, BLOCK.above());

		player.setGameMode(GameType.CREATIVE);
		CoffeeTest.click(helper, player, BLOCK);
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
			hold(player, 60);
			helper.assertBlockPresent(Blocks.SAND, BLOCK);
		} finally {
			border.setCenter(x, z);
			border.setSize(size);
		}

		helper.assertTrue(player.isUsingItem(), "It stopped");
		hold(player, PanItem.SIFT_TICKS + 1);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
		helper.assertTrue(player.getMainHandItem().getCount() == 2, "Creative mode took the pan");
		end(helper, player);
		helper.succeed();
	}
}
