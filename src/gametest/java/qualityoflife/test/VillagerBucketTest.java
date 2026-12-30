package qualityoflife.test;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.EntityHitResult;

import qualityoflife.villager.VillagerBucketItem;

public class VillagerBucketTest {
	private static final BlockPos CENTER = new BlockPos(3, 1, 3);

	@GameTest
	public void everyProfessionComesBackTheSame(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);

		BuiltInRegistries.VILLAGER_PROFESSION.listElements().forEach(profession -> {
			Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER);
			villager.setVillagerData(villager.getVillagerData().withProfession(profession).withLevel(3));
			villager.setVillagerXp(70);
			villager.setCustomName(Component.literal("Bob"));
			villager.setHealth(13.0F);
			villager.getOffers();
			CompoundTag before = save(helper, villager);

			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			helper.assertTrue(click(helper, player, villager) == InteractionResult.SUCCESS, "Bucket should pick up " + profession);
			ItemStack bucket = player.getMainHandItem();
			helper.assertTrue(bucket.is(VillagerBucketItem.VILLAGER_BUCKET), "Should hold a villager bucket");
			helper.assertTrue(villager.isRemoved(), "Villager should leave the world");
			String name = bucket.getHoverName().getString();
			String expected = profession.is(VillagerProfession.NONE) ? "Villager Bucket" : profession.value().name().getString() + " Villager Bucket";
			helper.assertTrue(name.equals(expected) || name.contains("villager_bucket"), "Bucket is called " + name);

			release(helper, bucket);
			Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
			CompoundTag saved = save(helper, after);
			helper.assertTrue(before.equals(saved), profession + " changed from " + before + " to " + saved);
			after.discard();
		});
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void untradedVillagerKeepsItsProfession(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, CENTER);
		villager.setVillagerData(villager.getVillagerData().withProfession(
				BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.CLERIC)));
		ItemStack bucket = VillagerBucketItem.fill(helper.getLevel(), villager);
		release(helper, bucket);
		helper.runAfterDelay(150, () -> {
			Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
			helper.assertTrue(after.getVillagerData().profession().is(VillagerProfession.CLERIC), "Cleric forgot its job");
			helper.succeed();
		});
	}

	@GameTest
	public void babiesStayBabies(GameTestHelper helper) {
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER);
		villager.setAge(-5000);
		release(helper, VillagerBucketItem.fill(helper.getLevel(), villager));
		helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).getFirst().getAge() == -5000, "Baby should keep its age");
		helper.succeed();
	}

	@GameTest
	public void stackedBucketsAndFullInventoriesNeverLoseVillagers(GameTestHelper helper) {
		for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
			ServerPlayer player = player(helper, mode);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET, 5));
			click(helper, player, helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER));
			helper.assertTrue(player.getMainHandItem().getCount() == 4, "One bucket should be used");
			helper.assertTrue(player.getInventory().countItem(VillagerBucketItem.VILLAGER_BUCKET) == 1, "Filled bucket should be kept");

			for (int slot = 0; slot < 36; slot++) {
				player.getInventory().setItem(slot, new ItemStack(slot == player.getInventory().getSelectedSlot() ? Items.BUCKET : Items.STONE, 16));
			}

			click(helper, player, helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER));
			Item bucket = VillagerBucketItem.VILLAGER_BUCKET;
			helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(bucket)).count() == 1,
					"Filled bucket should drop when the inventory is full in " + mode);
			helper.getEntities(EntityTypes.ITEM).forEach(net.minecraft.world.entity.Entity::discard);
		}

		helper.succeed();
	}

	@GameTest
	public void doesNotReleaseIntoWalls(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(CENTER.offset(-2, -1, -2), CENTER.offset(2, 3, 2))) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(7, 1, 7));
		ItemStack bucket = VillagerBucketItem.fill(helper.getLevel(), villager);
		helper.assertFalse(VillagerBucketItem.release(helper.getLevel(), bucket.get(DataComponents.CUSTOM_DATA), helper.absolutePos(CENTER), 0.0F),
				"Should keep the villager when there is no room");
		helper.succeed();
	}

	@GameTest
	public void copiedBucketStillWorks(GameTestHelper helper) {
		ItemStack bucket = VillagerBucketItem.fill(helper.getLevel(), helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER));
		release(helper, bucket);
		release(helper, bucket);
		helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).size() == 2, "A copy should give a second villager");
		helper.succeed();
	}

	/** Mods that protect land are often loaded later than this one, and have to be asked first anyway. */
	@GameTest
	public void protectedVillagersStay(GameTestHelper helper) {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> entity.entityTags().contains("protected") ? InteractionResult.FAIL : InteractionResult.PASS);
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER);
		villager.addTag("protected");
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		helper.assertTrue(click(helper, player, villager) == InteractionResult.FAIL, "The click was not refused");
		helper.assertTrue(villager.isAlive() && player.getMainHandItem().is(Items.BUCKET), "The villager was taken");
		villager.removeTag("protected");
		helper.assertTrue(click(helper, player, villager).consumesAction() && player.getMainHandItem().is(VillagerBucketItem.VILLAGER_BUCKET), "Others should be taken");
		player.discard();
		helper.succeed();
	}

	private static ServerPlayer player(GameTestHelper helper, GameType mode) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(mode);
		player.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(CENTER.offset(0, 0, 2))));
		return player;
	}

	private static InteractionResult click(GameTestHelper helper, ServerPlayer player, Villager villager) {
		return UseEntityCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, villager, new EntityHitResult(villager));
	}

	private static void release(GameTestHelper helper, ItemStack bucket) {
		helper.assertTrue(VillagerBucketItem.release(helper.getLevel(), bucket.get(DataComponents.CUSTOM_DATA), helper.absolutePos(CENTER), 0.0F),
				"Villager should come out");
	}

	/** Everything about a villager, except where it stands and whether it was ever saved. */
	private static CompoundTag save(GameTestHelper helper, Villager villager) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		villager.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		java.util.List.of("Pos", "Rotation", "Motion", "OnGround", "fall_distance", "VillagerDataFinalized").forEach(tag::remove);
		return tag;
	}
}
