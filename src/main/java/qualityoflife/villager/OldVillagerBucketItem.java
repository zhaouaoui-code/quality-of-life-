package qualityoflife.villager;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/**
 * Carrying villagers in buckets is a mod of its own now. Whoever still has a full bucket from an older version can put the villager
 * down with this one, and nothing else. Without it the game would throw the bucket away, and the villager with it.
 */
public class OldVillagerBucketItem extends Item {
	/** The other mod. It takes the old buckets over by itself, and then they must not be here as well. */
	private static final String OWN_MOD = "villagers_and_buckets";

	public OldVillagerBucketItem(Properties properties) {
		super(properties);
	}

	public static void initialize() {
		if (!FabricLoader.getInstance().isModLoaded(OWN_MOD)) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id("villager_bucket"));
			Registry.register(BuiltInRegistries.ITEM, key, new OldVillagerBucketItem(new Item.Properties().setId(key).stacksTo(1)));
		}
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
}
