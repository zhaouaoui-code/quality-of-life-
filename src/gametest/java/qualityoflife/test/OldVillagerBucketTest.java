package qualityoflife.test;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/** Nobody loses a villager who sat in a bucket when the buckets became a mod of their own. */
public class OldVillagerBucketTest {
	private static final BlockPos GROUND = new BlockPos(3, 0, 3);

	@GameTest
	public void fullBucketsCanStillBeEmptied(GameTestHelper helper) {
		helper.setBlock(GROUND, Blocks.STONE);
		Item item = BuiltInRegistries.ITEM.getValue(QualityOfLife.id("villager_bucket"));
		helper.assertTrue(item != Items.AIR, "The game would throw old buckets away");
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, GROUND.above());
		villager.setVillagerData(villager.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.CLERIC)).withLevel(3));
		villager.setVillagerXp(70);
		villager.setCustomName(Component.literal("Bob"));
		villager.setHealth(13.0F);
		villager.getOffers();
		CompoundTag before = save(helper, villager);
		ItemStack bucket = new ItemStack(item);
		bucket.set(DataComponents.CUSTOM_DATA, CustomData.of(before));
		villager.discard();

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(GROUND.offset(0, 1, 2))));
		player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
		BlockPos ground = helper.absolutePos(GROUND);
		InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), bucket, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(ground).add(0.0, 0.5, 0.0), Direction.UP, ground, false));
		helper.assertTrue(result.consumesAction() && player.getMainHandItem().is(Items.BUCKET), "The player holds " + player.getMainHandItem());
		Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
		CompoundTag saved = save(helper, after);
		helper.assertTrue(before.equals(saved), "It changed from " + before + " to " + saved);

		// That is all: picking villagers up is what the other mod does.
		InteractionResult again = UseEntityCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, after, new EntityHitResult(after));
		helper.assertTrue(!again.consumesAction() && after.isAlive() && player.getMainHandItem().is(Items.BUCKET), "The villager is in the bucket again");
		player.discard();
		helper.succeed();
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
