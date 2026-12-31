package villagersandbuckets.test;

import static villagersandbuckets.test.Hands.CENTER;
import static villagersandbuckets.test.Hands.click;
import static villagersandbuckets.test.Hands.fill;
import static villagersandbuckets.test.Hands.isCalled;
import static villagersandbuckets.test.Hands.isEmptyHanded;
import static villagersandbuckets.test.Hands.player;
import static villagersandbuckets.test.Hands.release;
import static villagersandbuckets.test.Hands.villager;

import java.util.List;
import java.util.UUID;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import villagersandbuckets.VillagerBucketItem;
import villagersandbuckets.VillagersAndBuckets;

/** Putting villagers down: where they come out, and what happens to strange buckets. */
public class PutDownTest {
	@GameTest
	public void standsOnWhateverWasClicked(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.GRASS_BLOCK);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		comesOutAt(helper, player, Blocks.STONE.defaultBlockState(), 1.0);
		comesOutAt(helper, player, Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 0.5);
		comesOutAt(helper, player, Blocks.MOSS_CARPET.defaultBlockState(), 0.0625);
		comesOutAt(helper, player, Blocks.DIRT_PATH.defaultBlockState(), 0.9375);
		comesOutAt(helper, player, Blocks.OAK_FENCE.defaultBlockState(), 1.5);
		comesOutAt(helper, player, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3), 0.25);
		comesOutAt(helper, player, Blocks.SHORT_GRASS.defaultBlockState(), 0.0);
		helper.succeed();
	}

	private static void comesOutAt(GameTestHelper helper, ServerPlayer player, BlockState clicked, double height) {
		helper.setBlock(CENTER, clicked);
		player.setItemInHand(InteractionHand.MAIN_HAND, fill(helper, villager(helper, VillagerProfession.CLERIC)));
		helper.assertTrue(click(helper, player, CENTER, Direction.UP) == InteractionResult.SUCCESS, "Should come out on " + clicked);
		Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
		double y = after.getY() - helper.absolutePos(CENTER).getY();
		helper.assertTrue(Math.abs(y - height) < 1.0E-4, "Stands at " + y + " on " + clicked);
		after.discard();
	}

	@GameTest
	public void comesOutBesideWallsAndBelowCeilings(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		helper.setBlock(CENTER.south().above(), Blocks.STONE);
		helper.setBlock(CENTER.above(3), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);

		for (BlockPos clicked : List.of(CENTER.south().above(), CENTER.above(3))) {
			player.setItemInHand(InteractionHand.MAIN_HAND, fill(helper, villager(helper, VillagerProfession.CLERIC)));
			Direction face = clicked.getX() == CENTER.getX() && clicked.getZ() == CENTER.getZ() ? Direction.DOWN : Direction.NORTH;
			helper.assertTrue(click(helper, player, clicked, face) == InteractionResult.SUCCESS, "Should come out at the " + face + " side");
			Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
			helper.assertTrue(after.blockPosition().equals(helper.absolutePos(CENTER)), "Came out at " + helper.relativePos(after.blockPosition()));
			after.discard();
		}

		helper.succeed();
	}

	/** A bed, a chest or something like that stands in front of the wall. */
	@GameTest
	public void standsOnFurnitureInFrontOfWalls(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		helper.setBlock(CENTER, Blocks.ENCHANTING_TABLE);
		helper.setBlock(CENTER.south(), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, fill(helper, villager(helper, VillagerProfession.CLERIC)));
		helper.assertTrue(click(helper, player, CENTER.south(), Direction.NORTH) == InteractionResult.SUCCESS, "There is room on the table");
		double y = helper.getEntities(EntityTypes.VILLAGER).getFirst().getY() - helper.absolutePos(CENTER).getY();
		helper.assertTrue(Math.abs(y - 0.75) < 1.0E-4, "Stands at " + y + " instead of on the table");
		helper.succeed();
	}

	/** A click on the wall right below such a ceiling hits the block that the ceiling is in. */
	@GameTest
	public void neverComesOutOnTheRoof(GameTestHelper helper) {
		BlockState trapdoor = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP);
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		ItemStack bucket = fill(helper, villager(helper, VillagerProfession.CLERIC));

		for (BlockState ceiling : List.of(Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), trapdoor)) {
			for (int height = 1; height <= 3; height++) {
				BlockPos wall = CENTER.south().above(height);
				helper.setBlock(CENTER.above(height), ceiling);
				helper.setBlock(wall, Blocks.STONE);
				player.setItemInHand(InteractionHand.MAIN_HAND, bucket.copy());
				boolean out = click(helper, player, wall, Direction.NORTH).consumesAction();
				List<Villager> villagers = helper.getEntities(EntityTypes.VILLAGER);
				// The lowest of these rooms has one and a half blocks.
				helper.assertTrue(out == height > 1 && villagers.size() == (out ? 1 : 0), "It came out " + villagers.size() + " times below " + ceiling + " at " + height);

				for (Villager villager : villagers) {
					helper.assertTrue(villager.getBoundingBox().maxY < helper.absolutePos(CENTER.above(height)).getY() + 1.0, "It is above " + ceiling + " at " + height);
					villager.discard();
				}

				helper.setBlock(CENTER.above(height), Blocks.AIR);
				helper.setBlock(wall, Blocks.AIR);
			}
		}

		helper.succeed();
	}

	/** Mods can let everything stack to 64, and copies from creative are equal. */
	@GameTest
	public void stacksOfFullBucketsLoseNobody(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);

		for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
			ServerPlayer player = player(helper, mode);
			player.setItemInHand(InteractionHand.MAIN_HAND, fill(helper, villager(helper, VillagerProfession.CLERIC)).copyWithCount(3));

			for (int out = 1; out <= 3; out++) {
				helper.assertTrue(click(helper, player, CENTER.below(), Direction.UP) == InteractionResult.SUCCESS, "Number " + out + " should come out in " + mode);
				helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).size() == out, "Not everyone is there in " + mode);
				int left = player.getInventory().countItem(VillagerBucketItem.VILLAGER_BUCKET);
				helper.assertTrue(left == 3 - out, "There are " + left + " full buckets left in " + mode);
				helper.assertTrue(player.getInventory().countItem(Items.BUCKET) == out, "The empty buckets are lost in " + mode);
			}

			helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).stream().map(Entity::getUUID).distinct().count() == 3, "They have the same id");
			helper.getEntities(EntityTypes.VILLAGER).forEach(Entity::discard);
		}

		helper.succeed();
	}

	/** There it would die within seconds, with all its trades. */
	@GameTest
	public void staysInTheBucketWhereItWouldBurnOrFreeze(GameTestHelper helper) {
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		ItemStack bucket = fill(helper, villager(helper, VillagerProfession.CLERIC));
		player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
		helper.setBlock(CENTER.below(), Blocks.STONE);

		for (Block danger : List.of(Blocks.LAVA, Blocks.LAVA_CAULDRON, Blocks.FIRE, Blocks.CAMPFIRE, Blocks.POWDER_SNOW)) {
			helper.setBlock(CENTER, danger);
			stays(helper, player, bucket, CENTER.below(), "in " + danger);
		}

		helper.setBlock(CENTER, Blocks.LAVA_CAULDRON);
		stays(helper, player, bucket, CENTER, "on top of a cauldron with lava");
		// Down from a wall.
		helper.setBlock(CENTER.south().above(2), Blocks.STONE);
		helper.assertFalse(click(helper, player, CENTER.south().above(2), Direction.NORTH).consumesAction(), "It should not fall into the cauldron");
		helper.setBlock(CENTER, Blocks.MAGMA_BLOCK);
		stays(helper, player, bucket, CENTER, "on magma");
		helper.setBlock(CENTER, Blocks.CAULDRON);
		helper.assertTrue(click(helper, player, CENTER, Direction.UP).consumesAction() && isEmptyHanded(player), "An empty cauldron does no harm");
		helper.succeed();
	}

	@GameTest
	public void staysInTheBucketWithoutRoom(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		helper.setBlock(CENTER.above(), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);
		ItemStack bucket = fill(helper, villager(helper, VillagerProfession.CLERIC));
		player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
		stays(helper, player, bucket, CENTER.below(), "in a gap of one block");
		helper.setBlock(CENTER.above(), Blocks.AIR);
		helper.setBlock(CENTER, Blocks.CHEST);
		click(helper, player, CENTER, Direction.UP);
		helper.assertTrue(player.getMainHandItem() == bucket && helper.getEntities(EntityTypes.VILLAGER).isEmpty(), "A chest should open instead");
		player.closeContainer();
		BlockPos below = helper.absolutePos(CENTER).atY(helper.getLevel().getMinY() - 4);
		helper.assertFalse(VillagerBucketItem.release(helper.getLevel(), bucket, below, 0.0F), "It fell out of the world");
		helper.assertFalse(VillagerBucketItem.release(helper.getLevel(), bucket, helper.absolutePos(CENTER.above(40)), 0.0F), "It fell to its death");
		helper.setBlock(CENTER, Blocks.AIR);
		helper.assertTrue(click(helper, player, CENTER.below(), Direction.UP).consumesAction() && isEmptyHanded(player), "It should come out at last");
		helper.succeed();
	}

	private static void stays(GameTestHelper helper, ServerPlayer player, ItemStack bucket, BlockPos clicked, String where) {
		helper.assertFalse(click(helper, player, clicked, Direction.UP).consumesAction(), "It should not come out " + where);
		helper.assertTrue(player.getMainHandItem() == bucket && bucket.getCount() == 1 && helper.getEntities(EntityTypes.VILLAGER).isEmpty(), "It is lost " + where);
	}

	@GameTest
	public void protectedLandStaysEmpty(GameTestHelper helper) {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> player.entityTags().contains("visitor") ? InteractionResult.FAIL : InteractionResult.PASS);
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ItemStack bucket = fill(helper, villager(helper, VillagerProfession.CLERIC));

		for (GameType mode : new GameType[] {GameType.ADVENTURE, GameType.SPECTATOR, GameType.SURVIVAL}) {
			ServerPlayer player = player(helper, mode);
			player.addTag("visitor");
			player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
			stays(helper, player, bucket, CENTER.below(), "for a visitor in " + mode);
			player.removeTag("visitor");

			if (mode != GameType.SURVIVAL) {
				stays(helper, player, bucket, CENTER.below(), "in " + mode);
			}
		}

		// Some machines click without a player, and could do it again and again.
		BlockHitResult hit = new BlockHitResult(Vec3.atBottomCenterOf(helper.absolutePos(CENTER)), Direction.UP, helper.absolutePos(CENTER.below()), false);
		helper.assertTrue(bucket.useOn(new UseOnContext(helper.getLevel(), null, InteractionHand.MAIN_HAND, bucket, hit)) == InteractionResult.PASS
				&& helper.getEntities(EntityTypes.VILLAGER).isEmpty(), "It came out without a player");
		helper.succeed();
	}

	/** Two villagers with the same id can't both live. The game would delete one as soon as they are both loaded. */
	@GameTest
	public void copiedBucketsMakeNewVillagers(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		UUID id = villager.getUUID();
		ItemStack bucket = fill(helper, villager);
		Villager first = release(helper, bucket.copy());
		helper.assertTrue(first.getUUID().equals(id), "The first one should be the same as before");
		Villager second = release(helper, bucket.copy());
		helper.assertFalse(second.getUUID().equals(id), "The copy should be another one");

		// Far away, where the game doesn't know about it any more.
		first.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
		Villager third = release(helper, bucket.copy());
		helper.assertFalse(third.getUUID().equals(id), "The first one would be deleted when somebody comes back to it");

		// Picked up and put down again, it is still itself.
		UUID other = second.getUUID();
		helper.assertTrue(release(helper, fill(helper, second)).getUUID().equals(other), "It should stay the same");
		helper.succeed();
	}

	/** Buckets like the big mod "Armors, Mushrooms, and Conveniences" made them, with its id, its name and without a version. */
	@GameTest
	public void oldBucketsStillWork(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		villager.setVillagerXp(100);
		villager.setVillagerData(villager.getVillagerData().withLevel(3));
		villager.getOffers();
		CompoundTag before = Hands.save(villager);
		CompoundTag data = fill(helper, villager).get(DataComponents.CUSTOM_DATA).copyTag();
		data.remove("DataVersion");
		CompoundTag old = parse("{id:'quality_of_life:villager_bucket',count:1,components:{'minecraft:item_name':"
				+ "{translate:'item.quality_of_life.villager_bucket.profession',with:[{translate:'entity.minecraft.villager.cleric'}]}}}");
		old.getCompoundOrEmpty("components").put("minecraft:custom_data", data);
		ItemStack bucket = ItemStack.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), old).getOrThrow();
		helper.assertTrue(bucket.is(VillagerBucketItem.VILLAGER_BUCKET), "The old item turned into " + bucket);
		helper.assertTrue(isCalled(bucket, "Cleric Villager Bucket"), "It is called " + bucket.getHoverName().getString());
		CompoundTag after = Hands.save(release(helper, bucket));
		helper.assertTrue(before.equals(after), "Changed from " + before + " to " + after);
		helper.succeed();
	}

	/** Up to version 1.7.1 the big mod picks villagers up itself. */
	@GameTest
	public void knowsWhichBigModCarriesVillagers(GameTestHelper helper) {
		try {
			for (String version : new String[] {"1.0.0", "1.6.1", "1.7.1"}) {
				helper.assertTrue(VillagersAndBuckets.carriesVillagers(Version.parse(version)), version + " does it itself");
			}

			for (String version : new String[] {"1.7.2", "1.7.10", "1.10.0", "2.0.0"}) {
				helper.assertFalse(VillagersAndBuckets.carriesVillagers(Version.parse(version)), version + " leaves it to this mod");
			}
		} catch (VersionParsingException e) {
			throw new AssertionError(e);
		}

		helper.succeed();
	}

	/** The game never updates what is in a bucket. This one is written the way Minecraft 1.20.1 did it. */
	@GameTest
	public void villagersFromOlderVersionsAreUpdated(GameTestHelper helper) {
		ItemStack bucket = bucket("{DataVersion:3465,UUID:[I;1,2,3,4],VillagerData:{profession:'minecraft:librarian',level:2,type:'minecraft:taiga'},Xp:20,Health:17.0f,"
				+ "CustomName:'{\"text\":\"Bob\"}',Offers:{Recipes:[{buy:{id:'minecraft:paper',Count:24b},buyB:{id:'minecraft:air',Count:0b},"
				+ "sell:{id:'minecraft:emerald',Count:1b},uses:3,maxUses:16,rewardExp:1b,xp:2,priceMultiplier:0.05f,specialPrice:0,demand:0}]}}");
		Villager after = release(helper, bucket);
		helper.assertTrue(after.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) && after.getVillagerData().level() == 2
				&& after.getVillagerXp() == 20 && after.getHealth() == 17.0F, "Not the librarian it was");
		helper.assertTrue(after.getCustomName() != null && after.getCustomName().getString().equals("Bob"), "Its name is " + after.getCustomName());
		helper.assertTrue(after.getOffers().size() == 1, "It has " + after.getOffers().size() + " trades");
		MerchantOffer offer = after.getOffers().getFirst();
		helper.assertTrue(offer.getBaseCostA().is(Items.PAPER) && offer.getBaseCostA().getCount() == 24 && offer.getCostB().isEmpty()
				&& offer.getResult().is(Items.EMERALD) && offer.getUses() == 3 && offer.getMaxUses() == 16, "Its trade changed");
		helper.succeed();
	}

	@GameTest
	public void renamingTheBucketNamesTheVillager(GameTestHelper helper) {
		ItemStack bucket = fill(helper, villager(helper, VillagerProfession.CLERIC));
		helper.assertTrue(release(helper, bucket.copy()).getCustomName() == null, "It should have no name yet");
		bucket.set(DataComponents.CUSTOM_NAME, Component.literal("Bob"));
		Component name = release(helper, bucket).getCustomName();
		helper.assertTrue(name != null && name.getString().equals("Bob"), "It is called " + name);
		helper.succeed();
	}

	@GameTest
	public void strangeBucketsDoNothing(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = player(helper, GameType.SURVIVAL);

		// Without a villager, as from a command.
		for (ItemStack bucket : List.of(new ItemStack(VillagerBucketItem.VILLAGER_BUCKET), bucket("{}"), bucket("{something:1b}"))) {
			player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
			stays(helper, player, bucket, CENTER.below(), "from " + bucket.getComponentsPatch());
		}

		// With a broken one. It may come out or stay inside, but must not be lost or stop the game.
		for (String broken : List.of("{VillagerData:'nonsense'}", "{VillagerData:{profession:'gone:banker',level:900}}", "{VillagerData:{},Pos:[NaN,NaN,NaN]}",
				"{VillagerData:{},Health:0.0f}", "{VillagerData:{},UUID:'x',Brain:5,Inventory:{},Gossips:[1],Offers:{Recipes:[{buy:{id:'gone:thing'},sell:{id:'gone:thing'}}]}}")) {
			ItemStack bucket = bucket(broken);
			player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
			click(helper, player, CENTER.below(), Direction.UP);
			List<Villager> villagers = helper.getEntities(EntityTypes.VILLAGER);
			helper.assertTrue(isEmptyHanded(player) ? villagers.size() == 1 : player.getMainHandItem() == bucket && villagers.isEmpty(), "Lost " + broken);
			villagers.forEach(Entity::discard);
		}

		helper.succeed();
	}

	/** When the mod that made an item is gone, only the trades with this item are gone. */
	@GameTest
	public void unknownTradesDoNotTakeOthersWithThem(GameTestHelper helper) {
		Villager after = release(helper, bucket("{VillagerData:{profession:'minecraft:librarian',level:2,type:'minecraft:plains'},Xp:20,Offers:{Recipes:["
				+ "{buy:{id:'gone:thing',count:1},sell:{id:'minecraft:emerald',count:1}},{buy:{id:'minecraft:paper',count:24},sell:{id:'minecraft:emerald',count:1}}]}}"));
		helper.assertTrue(after.getOffers().size() == 1 && after.getOffers().getFirst().getBaseCostA().is(Items.PAPER), "It has " + after.getOffers().size() + " trades");
		helper.succeed();
	}

	private static ItemStack bucket(String data) {
		ItemStack bucket = new ItemStack(VillagerBucketItem.VILLAGER_BUCKET);
		bucket.set(DataComponents.CUSTOM_DATA, CustomData.of(parse(data)));
		return bucket;
	}

	private static CompoundTag parse(String data) {
		try {
			return TagParser.parseCompoundFully(data);
		} catch (CommandSyntaxException e) {
			throw new AssertionError(e);
		}
	}
}
