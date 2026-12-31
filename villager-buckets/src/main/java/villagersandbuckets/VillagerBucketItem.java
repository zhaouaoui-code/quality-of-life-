package villagersandbuckets;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Dynamic;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** A bucket holding one villager, with everything about it: profession, trades, level, name and age. */
public class VillagerBucketItem extends Item {
	public static final Item VILLAGER_BUCKET = register();
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Buckets that don't say which version filled them come from the big mod, which had them only in Minecraft 26.3. */
	private static final int FIRST_DATA_VERSION = 5023;
	/** Every player who sees the item gets the villager's data, and whoever gets more than 2 MB is kicked out. Usual villagers have about 10 kB. */
	private static final int LARGEST_VILLAGER = 256 * 1024;
	private static final List<MemoryModuleType<GlobalPos>> PLACES = List.of(
			MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT);
	/**
	 * The villagers that came out of a bucket and were not picked up since. In creative mode buckets can be copied, and the
	 * game deletes one of two villagers with the same id as soon as they meet. The first one can be far away, where the game doesn't
	 * know about it, so it has to be written down.
	 */
	private static final AttachmentType<Set<UUID>> OUTSIDE = AttachmentRegistry.createPersistent(VillagersAndBuckets.id("outside"), UUIDUtil.CODEC_SET);

	public VillagerBucketItem(Properties properties) {
		super(properties);
	}

	/** Loads this class, which registers the item. */
	static void initialize() {
	}

	// Picking up

	static InteractionResult pickUp(Player player, Level level, InteractionHand hand, Entity entity) {
		ItemStack bucket = player.getItemInHand(hand);

		// Other mods have villagers of their own kind. They would come out as normal ones.
		if (!bucket.is(Items.BUCKET) || !(entity instanceof Villager villager) || villager.getType() != EntityTypes.VILLAGER || !villager.isAlive()) {
			return InteractionResult.PASS;
		}

		// Where you may not build, a bucket is like any other item, and the click opens the trades.
		if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, villager.blockPosition())) {
			return InteractionResult.PASS;
		}

		if (level instanceof ServerLevel serverLevel) {
			BlockPos pos = villager.blockPosition();
			ItemStack filled = fill(serverLevel, villager);

			if (filled.isEmpty()) {
				return InteractionResult.FAIL;
			}

			SwingAnimation swing = bucket.getInteractAnimation();

			if (bucket.getCount() == 1) {
				player.setItemInHand(hand, filled);
			} else {
				bucket.shrink(1);
				give(serverLevel, player, filled);
			}

			player.awardStat(Stats.ITEM_USED.get(Items.BUCKET));
			level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.NEUTRAL, 1.0F, 1.0F);
			// The game shows this to the others only for clicks that it handles itself. The player has seen it already.
			player.swing(hand, swing, false);
		}

		ButtonPress.movedVillager(level);
		return InteractionResult.SUCCESS;
	}

	/** Never loses the item, even with a full inventory in creative. */
	private static void give(ServerLevel level, Player player, ItemStack stack) {
		if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(stack)) {
			level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack));
		}
	}

	/** Takes the villager out of the world and returns it as an item. If it can't be kept as it is, it stays and there is no item. */
	public static ItemStack fill(ServerLevel level, Villager villager) {
		if (villager.getTradingPlayer() instanceof ServerPlayer customer) {
			// Gives back what the player had put down to pay.
			customer.closeContainer();
		}

		villager.setTradingPlayer(null);
		// Takes things out of its hands that it only holds for the moment, such as the bone meal of a farmer.
		villager.getBrain().stopAll(level, villager);

		if (villager.isSleeping()) {
			villager.stopSleeping();
		}

		villager.stopRiding();
		villager.ejectPassengers();
		villager.dropAllLeashConnections(null);
		leaveVillage(villager);
		CompoundTag data = save(level, villager);

		if (data == null) {
			return ItemStack.EMPTY;
		}

		ItemStack stack = new ItemStack(VILLAGER_BUCKET);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		Holder<VillagerProfession> profession = villager.getVillagerData().profession();

		if (!profession.is(VillagerProfession.NONE)) {
			stack.set(DataComponents.ITEM_NAME, Component.translatable("item.villagers_and_buckets.villager_bucket.profession", profession.value().name()));
		}

		villager.discard();
		setOutside(level, villager.getUUID(), false);
		return stack;
	}

	/** Frees its bed and workstation for others, without letting it forget its profession. */
	private static void leaveVillage(Villager villager) {
		for (MemoryModuleType<GlobalPos> place : PLACES) {
			villager.releasePoi(place);
			villager.getBrain().eraseMemory(place);
		}

		Holder<VillagerProfession> profession = villager.getVillagerData().profession();

		// A villager that never traded gives up its profession when it has no workstation. Any experience prevents that.
		if (villager.getVillagerXp() == 0 && !profession.is(VillagerProfession.NONE) && !profession.is(VillagerProfession.NITWIT)) {
			villager.setVillagerXp(1);
		}
	}

	private static @Nullable CompoundTag save(ServerLevel level, Villager villager) {
		try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(villager.problemPath(), LOGGER)) {
			TagValueOutput output = TagValueOutput.createWithContext(problems, level.registryAccess());
			villager.saveWithoutId(output);
			NbtUtils.addCurrentDataVersion(output);
			CompoundTag data = output.buildResult();

			if (data.sizeInBytes() > LARGEST_VILLAGER) {
				LOGGER.warn("{} carries too much to fit into a bucket", villager);
				return null;
			}

			return problems.isEmpty() ? data : null;
		}
	}

	// Putting down

	@Override
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		Player player = context.getPlayer();
		Level level = context.getLevel();
		BlockPos clicked = context.getClickedPos();
		BlockPos beside = clicked.relative(context.getClickedFace());
		BlockPos pos = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty() ? clicked : beside;

		// Without a player, nobody would be there to take the empty bucket.
		if (player == null || !holdsVillager(stack) || !player.mayUseItemAt(beside, context.getClickedFace(), stack) || !level.mayInteract(player, pos)) {
			return InteractionResult.PASS;
		}

		if (level instanceof ServerLevel serverLevel) {
			if (!release(serverLevel, stack, pos, context.getRotation() + 180.0F)) {
				return InteractionResult.FAIL;
			}

			// Even in creative, or the same villager could be put down twice.
			stack.shrink(1);

			if (stack.isEmpty()) {
				player.setItemInHand(context.getHand(), new ItemStack(Items.BUCKET));
			} else {
				// Some mods let everything stack. In creative the game fills up the stack that was used, but not a copy of it.
				player.setItemInHand(context.getHand(), stack.copy());
				give(serverLevel, player, new ItemStack(Items.BUCKET));
			}

			level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}

		ButtonPress.movedVillager(level);
		return InteractionResult.SUCCESS;
	}

	/** An item from a command can be empty, or hold something else. */
	private static boolean holdsVillager(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains("VillagerData");
	}

	/** Puts the same villager back into the world. If there is no good place for it, it stays in the bucket. */
	public static boolean release(ServerLevel level, ItemStack stack, BlockPos pos, float yaw) {
		Villager villager = holdsVillager(stack) ? load(level, stack.get(DataComponents.CUSTOM_DATA).copyTag()) : null;

		if (villager == null || !findRoom(level, villager, pos) || !isSafe(level, villager)) {
			return false;
		}

		if (isOutside(level, villager.getUUID())) {
			// The bucket was copied in creative mode.
			villager.setUUID(Mth.createInsecureUUID(level.getRandom()));
		}

		if (stack.getCustomName() != null) {
			// Renamed on an anvil. That names the animals in all other buckets too.
			villager.setCustomName(stack.getCustomName());
		}

		villager.snapTo(villager.position(), Mth.wrapDegrees(yaw), 0.0F);
		villager.setYHeadRot(villager.getYRot());
		villager.setYBodyRot(villager.getYRot());

		if (!level.addFreshEntity(villager)) {
			return false;
		}

		setOutside(level, villager.getUUID(), true);
		continueLevelUp(level, villager);
		return true;
	}

	private static @Nullable Villager load(ServerLevel level, CompoundTag data) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.BUCKET);

		if (villager == null) {
			return null;
		}

		try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(villager.problemPath(), LOGGER)) {
			villager.load(TagValueInput.create(problems, level.registryAccess(), update(data)));
		} catch (RuntimeException e) {
			LOGGER.warn("The villager in a bucket is broken, so it stays there", e);
			return null;
		}

		// Whatever was happening to it is long over. A villager caught in the middle of a deep fall would die from it only now.
		villager.setDeltaMovement(Vec3.ZERO);
		villager.resetFallDistance();
		villager.clearFire();
		villager.clearFreeze();
		return villager.isAlive() ? villager : null;
	}

	/** The game updates everything in a world when it gets newer, except what mods keep in items. */
	private static CompoundTag update(CompoundTag data) {
		int filledWith = NbtUtils.getDataVersion(data, FIRST_DATA_VERSION);
		int now = SharedConstants.getCurrentVersion().dataVersion().version();

		if (filledWith >= now) {
			return data;
		}

		// Without this the game would not know what kind of entity it updates.
		data.putString("id", "minecraft:villager");
		return (CompoundTag) DataFixers.getDataFixer().update(References.ENTITY, new Dynamic<>(NbtOps.INSTANCE, data), filledWith, now).getValue();
	}

	/** On a fence, or in front of a wall behind a bed, there may be room a bit further up, and below a low ceiling further down. */
	private static boolean findRoom(ServerLevel level, Villager villager, BlockPos pos) {
		for (double height : new double[] {0.0, 0.5, -1.0, -1.5, 1.0}) {
			villager.setPos(pos.getX() + 0.5, pos.getY() + height, pos.getZ() + 0.5);

			if (level.noCollision(villager)) {
				// Down onto the slab, the carpet or the snow that was clicked.
				Vec3 down = new Vec3(0.0, -1.0, 0.0);
				AABB box = villager.getBoundingBox();
				Vec3 way = Entity.collideBoundingBox(villager, down, box, level, level.getEntityCollisions(villager, box.expandTowards(down)));
				villager.setPos(villager.position().add(way));
				// Whatever fills the block to its top can be a ceiling, such as the upper half of a slab. Then this is the roof.
				return height < 1.0 || way.y < -0.01;
			}
		}

		return false;
	}

	/** It would be gone for good if it fell out of the world or down a high cliff, or if it came out in lava, fire or powder snow. */
	private static boolean isSafe(ServerLevel level, Villager villager) {
		// A look down that starts right on the ground could miss it.
		Vec3 ankles = villager.position().add(0.0, 0.1, 0.0);
		// The first three blocks of a fall don't hurt, and every other one takes half a heart.
		double deepest = villager.getHealth() + 2.0;
		BlockHitResult ground = level.clip(new ClipContext(ankles, ankles.subtract(0.0, deepest, 0.0),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, villager));

		if (ground.getType() == HitResult.Type.MISS) {
			return false;
		}

		// Everything on its way down, and the block that it will stand on.
		AABB way = villager.getBoundingBox().setMinY(ground.getLocation().y - 0.1);
		return level.getBlockStates(way).noneMatch(state ->
				NodeEvaluator.isBurningBlock(state) || state.getFluidState().is(FluidTags.LAVA) || state.is(Blocks.POWDER_SNOW));
	}

	/**
	 * After a trade it takes two seconds until a villager gets to its next level. The game forgets about that when it saves the
	 * villager, so this makes it think of it again, with a trade that gives nothing.
	 */
	private static void continueLevelUp(ServerLevel level, Villager villager) {
		int now = villager.getVillagerData().level();

		if (!VillagerData.canLevelUp(now) || villager.getVillagerXp() < VillagerData.getMaxXpPerLevel(now)) {
			return;
		}

		CompoundTag item = new CompoundTag();
		item.putString("id", "minecraft:emerald");
		CompoundTag offer = new CompoundTag();
		offer.put("buy", item);
		offer.put("sell", item.copy());
		offer.putInt("xp", 0);
		offer.putBoolean("rewardExp", false);
		MerchantOffer.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), offer).ifSuccess(villager::notifyTrade);
	}

	private static boolean isOutside(ServerLevel level, UUID villager) {
		return level.getEntityInAnyDimension(villager) != null || level.getServer().overworld().getAttachedOrElse(OUTSIDE, Set.of()).contains(villager);
	}

	private static void setOutside(ServerLevel level, UUID villager, boolean outside) {
		ServerLevel overworld = level.getServer().overworld();
		Set<UUID> all = new HashSet<>(overworld.getAttachedOrElse(OUTSIDE, Set.of()));

		if (outside ? all.add(villager) : all.remove(villager)) {
			overworld.setAttached(OUTSIDE, all);
		}
	}

	private static Item register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, VillagersAndBuckets.id("villager_bucket"));
		return Registry.register(BuiltInRegistries.ITEM, key, new VillagerBucketItem(new Item.Properties().setId(key).stacksTo(1)));
	}
}
