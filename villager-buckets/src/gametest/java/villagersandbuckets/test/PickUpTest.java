package villagersandbuckets.test;

import static villagersandbuckets.test.Hands.CENTER;
import static villagersandbuckets.test.Hands.click;
import static villagersandbuckets.test.Hands.employ;
import static villagersandbuckets.test.Hands.fill;
import static villagersandbuckets.test.Hands.isCalled;
import static villagersandbuckets.test.Hands.isEmptyHanded;
import static villagersandbuckets.test.Hands.pen;
import static villagersandbuckets.test.Hands.player;
import static villagersandbuckets.test.Hands.playerWithBucket;
import static villagersandbuckets.test.Hands.release;
import static villagersandbuckets.test.Hands.save;
import static villagersandbuckets.test.Hands.villager;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import villagersandbuckets.VillagerBucketItem;

/** Picking villagers up, and that they are still the same afterwards. */
public class PickUpTest {
	@GameTest
	public void everyProfessionComesBackTheSame(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = playerWithBucket(helper);

		BuiltInRegistries.VILLAGER_PROFESSION.listElements().forEach(profession -> {
			Villager villager = villager(helper, profession.key());
			villager.setVillagerData(villager.getVillagerData().withLevel(3));
			villager.setVillagerXp(100);
			villager.setCustomName(Component.literal("Bob"));
			villager.setHealth(13.0F);
			villager.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000));
			villager.addTag("mayor");
			villager.getInventory().addItem(new ItemStack(Items.BREAD, 5));
			villager.getGossips().add(player.getUUID(), GossipType.MINOR_NEGATIVE, 25);
			villager.getOffers().forEach(offer -> offer.increaseUses());
			CompoundTag before = save(villager);

			helper.assertTrue(click(player, villager) == InteractionResult.SUCCESS, "Bucket should pick up " + profession);
			ItemStack bucket = player.getMainHandItem();
			helper.assertTrue(bucket.is(VillagerBucketItem.VILLAGER_BUCKET), "Should hold a villager bucket");
			helper.assertTrue(villager.isRemoved(), "Villager should leave the world");
			String name = profession.is(VillagerProfession.NONE) ? "Villager Bucket" : profession.value().name().getString() + " Villager Bucket";
			helper.assertTrue(isCalled(bucket, name), "Bucket is called " + bucket.getHoverName().getString() + " instead of " + name);

			helper.assertTrue(click(helper, player, CENTER.below(), Direction.UP).consumesAction(), "Should put down " + profession);
			helper.assertTrue(isEmptyHanded(player), "The bucket should be empty");
			helper.assertTrue(helper.getEntities(EntityTypes.VILLAGER).size() == 1, "One villager should be there");
			Villager after = helper.getEntities(EntityTypes.VILLAGER).getFirst();
			helper.assertTrue(before.equals(save(after)), profession + " changed from " + before + " to " + save(after));
			after.discard();
		});

		int professions = BuiltInRegistries.VILLAGER_PROFESSION.size();
		helper.assertValueEqual(player.getStats().getValue(Stats.ITEM_USED.get(Items.BUCKET)), professions, "used buckets");
		helper.assertValueEqual(player.getStats().getValue(Stats.ITEM_USED.get(VillagerBucketItem.VILLAGER_BUCKET)), professions, "used villager buckets");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void untradedVillagerKeepsItsProfession(GameTestHelper helper) {
		pen(helper);
		Villager after = release(helper, fill(helper, employ(helper.spawn(EntityTypes.VILLAGER, CENTER), VillagerProfession.CLERIC)));
		helper.runAfterDelay(150, () -> {
			helper.assertTrue(after.getVillagerData().profession().is(VillagerProfession.CLERIC), "Cleric forgot its job");
			helper.succeed();
		});
	}

	/** Experience would only confuse those who have no job, and the first job they find later would be theirs for good. */
	@GameTest
	public void villagersWithoutJobGetNoExperience(GameTestHelper helper) {
		for (ResourceKey<VillagerProfession> profession : List.of(VillagerProfession.NONE, VillagerProfession.NITWIT)) {
			Villager after = release(helper, fill(helper, villager(helper, profession)));
			helper.assertTrue(after.getVillagerXp() == 0 && after.getVillagerData().profession().is(profession), "A villager without a job changed");
			after.discard();
		}

		helper.succeed();
	}

	@GameTest
	public void babiesStayBabies(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.NONE);
		villager.setAge(-5000);
		ServerPlayer player = playerWithBucket(helper);
		helper.assertTrue(click(player, villager).consumesAction(), "Baby should be picked up");
		Villager after = release(helper, player.getMainHandItem());
		helper.assertTrue(after.getAge() == -5000 && after.isBaby(), "Baby should keep its age");
		helper.succeed();
	}

	@GameTest
	public void stackedBucketsAndFullInventoriesNeverLoseVillagers(GameTestHelper helper) {
		for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
			ServerPlayer player = player(helper, mode);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET, 5));
			click(player, villager(helper, VillagerProfession.NONE));
			helper.assertTrue(player.getMainHandItem().getCount() == 4, "One bucket should be used");
			helper.assertTrue(player.getInventory().countItem(VillagerBucketItem.VILLAGER_BUCKET) == 1, "Filled bucket should be kept");

			for (int slot = 0; slot < 36; slot++) {
				player.getInventory().setItem(slot, new ItemStack(slot == player.getInventory().getSelectedSlot() ? Items.BUCKET : Items.STONE, 16));
			}

			click(player, villager(helper, VillagerProfession.NONE));
			helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(VillagerBucketItem.VILLAGER_BUCKET)).count() == 1,
					"Filled bucket should drop when the inventory is full in " + mode);
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
		}

		helper.succeed();
	}

	@GameTest
	public void twoPlayersCannotTakeTheSameVillager(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		ServerPlayer first = playerWithBucket(helper);
		ServerPlayer second = playerWithBucket(helper);
		helper.assertTrue(click(first, villager) == InteractionResult.SUCCESS, "The first one should get it");
		helper.assertTrue(click(second, villager) == InteractionResult.PASS && isEmptyHanded(second), "The second one got it too");
		helper.assertTrue(click(first, villager) == InteractionResult.PASS, "It is gone already");
		helper.succeed();
	}

	/** Machines of other mods click with such a player. It never gets older, and all of them share it. */
	@GameTest
	public void machinesCanMoveOneAfterTheOther(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer machine = FakePlayer.get(helper.getLevel());

		for (int i = 0; i < 3; i++) {
			machine.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			helper.assertTrue(click(machine, villager(helper, VillagerProfession.CLERIC)) == InteractionResult.SUCCESS
					&& machine.getMainHandItem().is(VillagerBucketItem.VILLAGER_BUCKET), "The machine should pick up number " + i);
			helper.assertTrue(click(helper, machine, CENTER.below(), Direction.UP).consumesAction() && isEmptyHanded(machine),
					"The machine should put down number " + i);
			helper.getEntities(EntityTypes.VILLAGER).forEach(Entity::discard);
		}

		machine.getInventory().clearContent();
		helper.succeed();
	}

	/** The game leaves this to whoever handles the click. */
	@GameTest
	public void othersSeeTheArmMove(GameTestHelper helper) {
		ServerPlayer player = playerWithBucket(helper);
		helper.assertFalse(player.isSwinging(), "The arm should be still at first");
		click(player, villager(helper, VillagerProfession.CLERIC));
		helper.assertTrue(player.isSwinging(), "The arm should move");
		helper.succeed();
	}

	@GameTest
	public void onlyVillagersFit(GameTestHelper helper) {
		ServerPlayer player = playerWithBucket(helper);

		for (Entity other : List.of(helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, CENTER),
				helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE_VILLAGER, CENTER), helper.spawnWithNoFreeWill(EntityTypes.COW, CENTER))) {
			helper.assertTrue(click(player, other) == InteractionResult.PASS && other.isAlive() && isEmptyHanded(player), "The bucket did something to " + other);
		}

		Villager villager = villager(helper, VillagerProfession.CLERIC);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
		helper.assertTrue(click(player, villager) == InteractionResult.PASS && villager.isAlive(), "Only empty buckets have room");
		helper.succeed();
	}

	/** Mods that protect land are often loaded later than this one, and have to be asked first anyway. */
	@GameTest
	public void protectedVillagersStay(GameTestHelper helper) {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> entity.entityTags().contains("protected") ? InteractionResult.FAIL : InteractionResult.PASS);
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		villager.addTag("protected");
		ServerPlayer player = playerWithBucket(helper);
		helper.assertTrue(click(player, villager) == InteractionResult.FAIL, "The click was not refused");
		helper.assertTrue(villager.isAlive() && isEmptyHanded(player), "The villager was taken");
		villager.removeTag("protected");
		helper.assertTrue(click(player, villager).consumesAction() && player.getMainHandItem().is(VillagerBucketItem.VILLAGER_BUCKET), "Others should be taken");
		helper.succeed();
	}

	@GameTest
	public void visitorsCannotTakeVillagers(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);

		for (GameType mode : new GameType[] {GameType.ADVENTURE, GameType.SPECTATOR}) {
			ServerPlayer player = player(helper, mode);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			helper.assertTrue(click(player, villager) == InteractionResult.PASS && villager.isAlive() && isEmptyHanded(player), "Taken in " + mode);
		}

		helper.succeed();
	}

	@GameTest
	public void customersGetTheirItemsBack(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		villager.getOffers();
		ServerPlayer customer = player(helper, GameType.SURVIVAL);
		villager.getGossips().add(customer.getUUID(), GossipType.MAJOR_POSITIVE, 20);
		int reputation = villager.getPlayerReputation(customer);
		ServerPlayer player = playerWithBucket(helper);

		// The same without a bucket.
		Villager other = villager(helper, VillagerProfession.CLERIC);
		other.getGossips().add(customer.getUUID(), GossipType.MAJOR_POSITIVE, 20);
		customer.interactOn(other, InteractionHand.MAIN_HAND, Vec3.ZERO);
		customer.closeContainer();

		customer.interactOn(villager, InteractionHand.MAIN_HAND, Vec3.ZERO);
		helper.assertTrue(customer.containerMenu instanceof MerchantMenu && villager.getTradingPlayer() == customer, "The trades did not open");
		customer.containerMenu.getSlot(0).set(new ItemStack(Items.ROTTEN_FLESH, 7));
		List<Integer> open = prices(villager);

		helper.assertTrue(click(player, villager).consumesAction(), "A trading villager should be picked up");
		helper.assertTrue(customer.containerMenu == customer.inventoryMenu, "The trades are still open");
		helper.assertTrue(customer.getInventory().countItem(Items.ROTTEN_FLESH) == 7, "The customer lost something");

		Villager after = release(helper, player.getMainHandItem());
		helper.assertFalse(after.isTrading(), "It is still trading");
		helper.assertTrue(after.getPlayerReputation(customer) == reputation, "It forgot what it thinks of the customer");
		// The game keeps the prices of the last customer for a while. They have to stay the same as those of a villager that never was in a bucket.
		helper.assertTrue(open.stream().allMatch(price -> price < 0) && prices(after).equals(open), "The prices changed from " + open + " to " + prices(after));

		for (ServerPlayer buyer : List.of(customer, customer, player, customer)) {
			buyer.interactOn(other, InteractionHand.MAIN_HAND, Vec3.ZERO);
			List<Integer> usual = prices(other);
			buyer.closeContainer();
			buyer.interactOn(after, InteractionHand.MAIN_HAND, Vec3.ZERO);
			helper.assertTrue(buyer.containerMenu instanceof MerchantMenu && after.getTradingPlayer() == buyer, "Nobody can trade with it any more");
			helper.assertTrue(prices(after).equals(usual), "The prices are " + prices(after) + " instead of " + usual);
			buyer.closeContainer();
		}

		helper.succeed();
	}

	private static List<Integer> prices(Villager villager) {
		return villager.getOffers().stream().map(MerchantOffer::getSpecialPriceDiff).toList();
	}

	/** Between the last trade and the next level there is a moment in which it can be picked up. */
	@GameTest(maxTicks = 200)
	public void levelsUpExactlyOnce(GameTestHelper helper) {
		pen(helper);
		Villager villager = employ(helper.spawn(EntityTypes.VILLAGER, CENTER), VillagerProfession.CLERIC);
		int offers = villager.getOffers().size();
		villager.setVillagerXp(10);
		Villager after = release(helper, fill(helper, villager));
		helper.runAfterDelay(80, () -> {
			helper.assertTrue(after.getVillagerData().level() == 2 && after.getOffers().size() == offers + 2,
					"It has level " + after.getVillagerData().level() + " and " + after.getOffers().size() + " trades, and it had " + offers);
			helper.assertTrue(prices(after).stream().allMatch(price -> price == 0), "It has strange prices");
			helper.assertTrue(after.getVillagerXp() == 10 && helper.getEntities(EntityTypes.EXPERIENCE_ORB).isEmpty(), "It got experience for nothing");
			helper.succeed();
		});
	}

	@GameTest
	public void bedIsFreeAgain(GameTestHelper helper) {
		BlockPos head = CENTER.north();
		BlockState bed = Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		helper.getLevel().setBlock(helper.absolutePos(CENTER), bed.setValue(BedBlock.PART, BedPart.FOOT), flags);
		helper.getLevel().setBlock(helper.absolutePos(head), bed.setValue(BedBlock.PART, BedPart.HEAD), flags);
		helper.runAfterDelay(2, () -> {
			Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CENTER.above());
			claim(helper, villager, MemoryModuleType.HOME, PoiTypes.HOME, head);
			villager.startSleeping(helper.absolutePos(head));
			helper.assertTrue(villager.isSleeping() && helper.getBlockState(head).getValue(BlockStateProperties.OCCUPIED), "It should sleep");
			ServerPlayer player = playerWithBucket(helper);
			helper.assertTrue(click(player, villager).consumesAction(), "A sleeping villager should be picked up");
			helper.assertFalse(helper.getBlockState(head).getValue(BlockStateProperties.OCCUPIED), "The bed is still occupied");
			helper.assertTrue(isFree(helper, PoiTypes.HOME, head), "Nobody else can have the bed");
			helper.setBlock(CENTER, Blocks.AIR);
			helper.assertFalse(release(helper, player.getMainHandItem()).isSleeping(), "It should be awake");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 1200)
	public void workstationIsFreeAndFoundAgain(GameTestHelper helper) {
		pen(helper);
		BlockPos lectern = new BlockPos(5, 1, 5);
		helper.setBlock(lectern, Blocks.LECTERN);
		Villager[] villager = {helper.spawn(EntityTypes.VILLAGER, CENTER)};
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(worksAt(helper, villager[0], lectern), "It should find the lectern")).thenExecute(() -> {
			ItemStack bucket = fill(helper, villager[0]);
			helper.assertTrue(isFree(helper, PoiTypes.LIBRARIAN, lectern), "Nobody else can have the lectern");
			villager[0] = release(helper, bucket);
			helper.assertTrue(villager[0].getVillagerData().profession().is(VillagerProfession.LIBRARIAN), "It should still be a librarian");
			helper.assertFalse(villager[0].getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), "It should not remember the old lectern");
		}).thenWaitUntil(() -> helper.assertTrue(worksAt(helper, villager[0], lectern), "It should find the lectern again")).thenSucceed();
	}

	@GameTest
	public void takesVillagersOutOfVehicles(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);

		for (EntityType<?> type : List.of(EntityTypes.OAK_BOAT, EntityTypes.MINECART)) {
			Entity vehicle = helper.spawn(type, CENTER);
			Villager villager = villager(helper, VillagerProfession.CLERIC);
			helper.assertTrue(villager.startRiding(vehicle, true, true), "Should sit in " + vehicle);
			ServerPlayer player = playerWithBucket(helper);
			helper.assertTrue(click(player, villager).consumesAction(), "Should be picked up from " + vehicle);
			helper.assertTrue(vehicle.isAlive() && vehicle.getPassengers().isEmpty(), "Should leave " + vehicle);
			vehicle.discard();
			Villager after = release(helper, player.getMainHandItem());
			helper.assertFalse(after.isPassenger(), "Should not sit any more");
			after.discard();
		}

		helper.succeed();
	}

	/** Villagers can't be led, unless a command or another mod does it. */
	@GameTest
	public void leadIsNotLost(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		villager.setLeashedTo(player(helper, GameType.SURVIVAL), true);
		Villager after = release(helper, fill(helper, villager));
		helper.assertFalse(after.isLeashed(), "It should not be led any more");
		helper.assertTrue(helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(Items.LEAD)).count() == 1, "The lead is lost");
		helper.succeed();
	}

	@GameTest
	public void whatHappenedToItIsOver(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		villager.igniteForSeconds(10.0F);
		villager.fallDistance = 60.0;
		villager.setTicksFrozen(200);
		villager.setHealth(3.0F);
		villager.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1000));
		Villager after = release(helper, fill(helper, villager));
		helper.assertTrue(after.getRemainingFireTicks() <= 0 && after.fallDistance == 0.0 && after.getTicksFrozen() == 0, "It would still die from it");
		helper.assertTrue(after.getHealth() == 3.0F && after.hasEffect(MobEffects.WEAKNESS), "It should not be healed");
		helper.succeed();
	}

	/** The largest villager there usually is: a master librarian with the trades of all levels and a full inventory. */
	@GameTest
	public void bucketsArriveAtPlayersUnchanged(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.LIBRARIAN);
		MerchantOffers offers = new MerchantOffers();

		for (int level = 1; level <= 5; level++) {
			// Villagers only think of trades once, and only of those for their own level.
			Villager other = villager(helper, VillagerProfession.LIBRARIAN);
			other.setVillagerData(other.getVillagerData().withLevel(level));
			offers.addAll(other.getOffers());
			other.discard();
		}

		helper.assertTrue(offers.size() >= 8, "A master should have more than " + offers.size() + " trades");
		villager.setVillagerData(villager.getVillagerData().withLevel(5));
		villager.setOffers(offers);

		for (int slot = 0; slot < villager.getInventory().getContainerSize(); slot++) {
			villager.getInventory().setItem(slot, new ItemStack(Items.BREAD, 64));
		}

		ItemStack bucket = fill(helper, villager);
		RegistryFriendlyByteBuf packet = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		ItemStack.STREAM_CODEC.encode(packet, bucket);
		int size = packet.readableBytes();
		helper.assertTrue(size < 100_000, "The bucket has " + size + " bytes");
		helper.assertTrue(ItemStack.matches(bucket, ItemStack.STREAM_CODEC.decode(packet)), "The bucket changed on its way");
		helper.succeed();
	}

	/** So much data would kick out everyone who sees the bucket. */
	@GameTest
	public void overloadedVillagersStay(GameTestHelper helper) {
		Villager villager = villager(helper, VillagerProfession.CLERIC);
		ItemStack bread = new ItemStack(Items.BREAD);
		bread.set(DataComponents.CUSTOM_NAME, Component.literal("x".repeat(60_000)));

		for (int slot = 0; slot < villager.getInventory().getContainerSize(); slot++) {
			villager.getInventory().setItem(slot, bread.copy());
		}

		ServerPlayer player = playerWithBucket(helper);
		helper.assertTrue(click(player, villager) == InteractionResult.FAIL && villager.isAlive() && isEmptyHanded(player), "It should not fit");
		villager.getInventory().clearContent();
		helper.assertTrue(click(player, villager) == InteractionResult.SUCCESS, "Without the bread it should");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void dispensersDoNothingWithVillagers(GameTestHelper helper) {
		pen(helper);
		BlockPos full = new BlockPos(1, 1, 1);
		BlockPos empty = new BlockPos(5, 1, 5);
		helper.setBlock(full, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.UP));
		helper.setBlock(empty, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.NORTH));
		helper.getBlockEntity(full, DispenserBlockEntity.class).setItem(0, fill(helper, villager(helper, VillagerProfession.CLERIC)));
		helper.getBlockEntity(empty, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.BUCKET));
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, empty.north());
		helper.setBlock(full.west(), Blocks.REDSTONE_BLOCK);
		helper.setBlock(empty.east(), Blocks.REDSTONE_BLOCK);
		helper.runAfterDelay(20, () -> {
			helper.assertContainerEmpty(full);
			helper.assertContainerEmpty(empty);
			helper.assertTrue(villager.isAlive() && helper.getEntities(EntityTypes.VILLAGER).size() == 1, "Something happened to the villagers");
			ItemStack bucket = helper.getEntities(EntityTypes.ITEM).stream().map(item -> item.getItem())
					.filter(item -> item.is(VillagerBucketItem.VILLAGER_BUCKET)).findFirst().orElse(ItemStack.EMPTY);
			release(helper, bucket);
			helper.succeed();
		});
	}

	private static void claim(GameTestHelper helper, Villager villager, MemoryModuleType<GlobalPos> memory, ResourceKey<PoiType> type, BlockPos pos) {
		BlockPos place = helper.absolutePos(pos);
		helper.assertTrue(helper.getLevel().getPoiManager().take(poi -> poi.is(type), (poi, found) -> found.equals(place), place, 1).isPresent(), "Should be free at first");
		helper.assertFalse(isFree(helper, type, pos), "Should be taken");
		villager.getBrain().setMemory(memory, GlobalPos.of(helper.getLevel().dimension(), place));
	}

	private static boolean isFree(GameTestHelper helper, ResourceKey<PoiType> type, BlockPos pos) {
		BlockPos place = helper.absolutePos(pos);
		return helper.getLevel().getPoiManager().getInRange(poi -> poi.is(type), place, 1, PoiManager.Occupancy.HAS_SPACE).anyMatch(poi -> poi.getPos().equals(place));
	}

	private static boolean worksAt(GameTestHelper helper, Villager villager, BlockPos pos) {
		return villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)
				&& villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(place -> place.pos().equals(helper.absolutePos(pos))).isPresent();
	}
}
