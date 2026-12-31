package villagersandbuckets.test;

import java.util.Comparator;
import java.util.List;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import villagersandbuckets.VillagerBucketItem;

/** What the tests do with their hands. */
final class Hands {
	static final BlockPos CENTER = new BlockPos(3, 1, 3);

	private Hands() {
	}

	static ServerPlayer player(GameTestHelper helper, GameType mode) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(mode);
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(CENTER.offset(0, 0, 2))));
		return player;
	}

	static ServerPlayer playerWithBucket(GameTestHelper helper) {
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		return player;
	}

	/** So that villagers who walk around don't get into the other tests. */
	static void pen(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);

				if (x == 0 || x == 7 || z == 0 || z == 7) {
					helper.setBlock(x, 1, z, Blocks.GLASS);
					helper.setBlock(x, 2, z, Blocks.GLASS);
				}
			}
		}
	}

	static Villager villager(GameTestHelper helper, ResourceKey<VillagerProfession> profession) {
		return employ(helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER), profession);
	}

	static Villager employ(Villager villager, ResourceKey<VillagerProfession> profession) {
		villager.setVillagerData(villager.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(profession)));
		return villager;
	}

	static InteractionResult click(ServerPlayer player, Entity entity) {
		return UseEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, entity, new EntityHitResult(entity));
	}

	static InteractionResult click(GameTestHelper helper, ServerPlayer player, BlockPos pos, Direction face) {
		BlockPos clicked = helper.absolutePos(pos);
		Vec3 spot = Vec3.atCenterOf(clicked).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
		return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(spot, face, clicked, false));
	}

	static ItemStack fill(GameTestHelper helper, Villager villager) {
		ItemStack bucket = VillagerBucketItem.fill(helper.getLevel(), villager);
		helper.assertTrue(bucket.is(VillagerBucketItem.VILLAGER_BUCKET), "The villager should be in a bucket");
		return bucket;
	}

	/** On a stone, because nobody comes out above nothing. */
	static Villager release(GameTestHelper helper, ItemStack bucket) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		int before = helper.getEntities(EntityTypes.VILLAGER).size();
		helper.assertTrue(VillagerBucketItem.release(helper.getLevel(), bucket, helper.absolutePos(CENTER), 0.0F), "The villager should come out");
		helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).size() == before + 1, "The villager is not there");
		return helper.getEntities(EntityTypes.VILLAGER).stream().max(Comparator.comparingInt(Entity::getId)).orElseThrow();
	}

	/** Whether servers know the words depends on how they were started. Players always do, which the playthrough checks. */
	static boolean isCalled(ItemStack bucket, String name) {
		String actual = bucket.getHoverName().getString();
		return actual.equals(name) || actual.contains("villager_bucket");
	}

	static boolean isEmptyHanded(ServerPlayer player) {
		return player.getMainHandItem().is(Items.BUCKET) && !player.getInventory().contains(stack -> stack.is(VillagerBucketItem.VILLAGER_BUCKET));
	}

	/** Everything about a villager, except where it stands and whether it was ever saved. */
	static CompoundTag save(Villager villager) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, villager.registryAccess());
		villager.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		List.of("Pos", "Rotation", "Motion", "OnGround", "fall_distance", "VillagerDataFinalized").forEach(tag::remove);
		return tag;
	}
}
