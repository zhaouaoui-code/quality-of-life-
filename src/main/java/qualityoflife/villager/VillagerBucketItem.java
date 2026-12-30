package qualityoflife.villager;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/** A bucket holding one villager, with everything about it: profession, trades, level, name and age. */
public class VillagerBucketItem extends Item {
	public static final Item VILLAGER_BUCKET = register();

	public VillagerBucketItem(Properties properties) {
		super(properties);
	}

	public static void initialize() {
		QualityOfLife.registerLast(UseEntityCallback.EVENT, (player, level, hand, entity, hit) -> pickUp(player, level, hand, entity));
	}

	private static InteractionResult pickUp(Player player, Level level, InteractionHand hand, Entity entity) {
		ItemStack bucket = player.getItemInHand(hand);

		if (!(entity instanceof Villager villager) || !bucket.is(Items.BUCKET) || !villager.isAlive() || !player.getAbilities().mayBuild) {
			return InteractionResult.PASS;
		}

		if (level instanceof ServerLevel serverLevel) {
			give(serverLevel, player, hand, bucket, fill(serverLevel, villager));
			level.playSound(null, villager.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}

		return InteractionResult.SUCCESS;
	}

	/** Never loses the villager, even with a full inventory in creative. */
	private static void give(ServerLevel level, Player player, InteractionHand hand, ItemStack bucket, ItemStack filled) {
		if (bucket.getCount() == 1) {
			player.setItemInHand(hand, filled);
			return;
		}

		bucket.shrink(1);

		if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(filled)) {
			level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), filled));
		}
	}

	/** Takes the villager out of the world and returns it as an item. */
	public static ItemStack fill(ServerLevel level, Villager villager) {
		villager.setTradingPlayer(null);

		if (villager.isSleeping()) {
			villager.stopSleeping();
		}

		villager.stopRiding();
		villager.ejectPassengers();
		leaveVillage(villager);

		TagValueOutput data = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		villager.saveWithoutId(data);
		ItemStack stack = new ItemStack(VILLAGER_BUCKET);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data.buildResult()));
		Holder<VillagerProfession> profession = villager.getVillagerData().profession();

		if (!profession.is(VillagerProfession.NONE)) {
			stack.set(DataComponents.ITEM_NAME, Component.translatable("item.quality_of_life.villager_bucket.profession", profession.value().name()));
		}

		villager.discard();
		return stack;
	}

	/** Frees its bed and workstation for others, without letting it forget its profession. */
	private static void leaveVillage(Villager villager) {
		for (MemoryModuleType<?> place : new MemoryModuleType<?>[] {
				MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT}) {
			releasePlace(villager, place);
			villager.getBrain().eraseMemory(place);
		}

		// A villager that never traded gives up its profession when it has no workstation. Any experience prevents that.
		if (!villager.getVillagerData().profession().is(VillagerProfession.NONE) && villager.getVillagerXp() == 0) {
			villager.setVillagerXp(1);
		}
	}

	@SuppressWarnings("unchecked")
	private static void releasePlace(Villager villager, MemoryModuleType<?> place) {
		villager.releasePoi((MemoryModuleType<GlobalPos>) place);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		Player player = context.getPlayer();

		if (data == null || player != null && !player.mayUseItemAt(context.getClickedPos(), context.getClickedFace(), stack)) {
			return InteractionResult.PASS;
		}

		if (!(context.getLevel() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}

		BlockPos clicked = context.getClickedPos();
		BlockPos pos = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty()
				? clicked : clicked.relative(context.getClickedFace());

		if (!release(level, data, pos, context.getRotation() + 180.0F)) {
			return InteractionResult.FAIL;
		}

		level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 1.0F, 1.0F);

		if (player != null) {
			// Even in creative, or the same villager could be put down twice.
			player.setItemInHand(context.getHand(), new ItemStack(Items.BUCKET));
		}

		return InteractionResult.SUCCESS;
	}

	/** Puts the same villager back into the world. */
	public static boolean release(ServerLevel level, CustomData data, BlockPos pos, float yaw) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.BUCKET);

		if (villager == null) {
			return false;
		}

		villager.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data.copyTag()));

		if (level.getEntity(villager.getUUID()) != null) {
			// The bucket was copied in creative mode.
			villager.setUUID(Mth.createInsecureUUID(level.getRandom()));
		}

		villager.setDeltaMovement(Vec3.ZERO);
		villager.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, Mth.wrapDegrees(yaw), 0.0F);

		if (!level.noCollision(villager)) {
			// Clicking a ceiling leaves room below. Anywhere else too tight, keep the villager in the bucket.
			villager.setPos(villager.position().add(0.0, -1.0, 0.0));

			if (!level.noCollision(villager)) {
				return false;
			}
		}

		return level.addFreshEntity(villager);
	}

	private static Item register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id("villager_bucket"));
		return Registry.register(BuiltInRegistries.ITEM, key, new VillagerBucketItem(new Item.Properties().setId(key).stacksTo(1)));
	}
}
