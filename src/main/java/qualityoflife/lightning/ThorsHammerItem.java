package qualityoflife.lightning;

import java.util.function.Consumer;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;

/**
 * Hits as hard as a trident, and comes back when it is thrown. Put down where lightning reaches it, it gets charged,
 * and then it can slam the ground, shoot a bolt of lightning, or pull its owner up into the air. All of that costs the same.
 */
public class ThorsHammerItem extends BlockItem {
	/** How many ground slams each strike of lightning gives it. */
	public static final int SLAMS_PER_STRIKE = 6;
	/** How many it can hold. */
	public static final int MOST_SLAMS = SLAMS_PER_STRIKE;

	private static final float THROW_SPEED = 2.5F;
	/** How hungry a throw makes. That is as much as sprinting for ten blocks, and four throws cost half a drumstick. */
	public static final float THROW_EXHAUSTION = 1.0F;
	/** About as long as between two blows with it. It rests this long after it was thrown, and again when it is back in the hand. */
	static final int THROW_COOLDOWN = 20;
	/** Someone who holds the button a little too long should not throw it right after picking it up, or pick it up after putting it down. */
	static final int HANDLING_COOLDOWN = 10;

	public ThorsHammerItem(Block block, Properties properties) {
		super(block, properties);
	}

	static void initialize() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> beforeUse(player, level, hand));
		UseItemCallback.EVENT.register(ThorsHammerItem::beforeUse);
	}

	private static InteractionResult beforeUse(Player player, Level level, InteractionHand hand) {
		// On a slow server the client may think that the pause is over, and that the hammer is in the air now.
		if (player instanceof ServerPlayer serverPlayer && rests(player) && player.getItemInHand(hand).getItem() instanceof ThorsHammerItem) {
			serverPlayer.containerMenu.sendAllDataToRemote();
		}

		return waitsToThrow(player, level, hand) ? InteractionResult.FAIL : InteractionResult.PASS;
	}

	/**
	 * Whether a click right after a throw should not go to the other hand, where it could place a torch: neither while
	 * the hammer is away, nor when it is back and still rests. A shield can always be raised. Only the client asks,
	 * because it chooses the hand, and the server must not refuse what the client already did.
	 */
	private static boolean waitsToThrow(Player player, Level level, InteractionHand hand) {
		ItemStack main = player.getMainHandItem();
		return level.isClientSide() && hand == InteractionHand.OFF_HAND && (main.isEmpty() || main.getItem() instanceof ThorsHammerItem)
				&& !player.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) && rests(player);
	}

	/** Whether nothing can be done with a hammer for a moment, because something was just done with it. */
	public static boolean rests(Player player) {
		return player.getCooldowns().isOnCooldown(new ItemStack(Lightning.THORS_HAMMER));
	}

	static void rest(Player player, int ticks) {
		player.getCooldowns().addCooldown(new ItemStack(Lightning.THORS_HAMMER), ticks);
	}

	/** The hand that holds a hammer, or null. One that can slam the ground is better than one that can't. */
	public static @Nullable InteractionHand findHammer(Player player) {
		InteractionHand found = null;

		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);

			if (stack.getItem() instanceof ThorsHammerItem && (found == null || slamsIn(player.getItemInHand(found)) == 0 && slamsIn(stack) > 0)) {
				found = hand;
			}
		}

		return found;
	}

	/** How many ground slams it can do. If it is enchanted or broken, its lightning sleeps. */
	public static int slamsIn(ItemStack hammer) {
		LightningCharge charge = ChargedWeapons.chargeOf(hammer);
		return charge == null ? 0 : charge.left();
	}

	/** Returns how many of these ground slams it had room for. */
	static int addSlams(ItemStack hammer, int slams) {
		if (!ChargedWeapons.canCharge(hammer)) {
			return 0;
		}

		int before = slamsIn(hammer);
		int added = Math.min(slams, MOST_SLAMS - before);

		if (added <= 0) {
			return 0;
		}

		hammer.set(Lightning.CHARGE, new LightningCharge(before + added, MOST_SLAMS));
		return added;
	}

	static void useSlam(ItemStack hammer) {
		int left = slamsIn(hammer) - 1;

		if (left > 0) {
			hammer.set(Lightning.CHARGE, new LightningCharge(left, MOST_SLAMS));
		} else {
			hammer.remove(Lightning.CHARGE);
		}
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack hammer = player.getItemInHand(hand);

		// Tridents can't be thrown either when the next use would break them.
		if (hammer.nextDamageWillBreak()) {
			return BrokenItems.refuse(player, hammer);
		}

		if (level instanceof ServerLevel serverLevel) {
			int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
			hammer.hurtAndBreak(1, serverLevel, player instanceof ServerPlayer owner ? owner : null, whole -> BrokenItems.showBreaking(serverLevel, player, whole));
			Projectile.spawnProjectileFromRotation((world, owner, stack) -> new ThrownHammer(world, owner, stack, slot),
					serverLevel, hammer, player, 0.0F, THROW_SPEED, 0.5F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0F, 0.8F);
		}

		player.causeFoodExhaustion(THROW_EXHAUSTION);
		player.awardStat(Stats.ITEM_USED.get(this));
		rest(player, THROW_COOLDOWN);
		// It also leaves the hand in creative mode, because it comes back.
		hammer.shrink(1);
		return InteractionResult.SUCCESS;
	}

	/** Only someone who sneaks puts it down. Otherwise it is thrown, whatever is in front of them, and if it is broken, it says so. */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		boolean puts = context.getPlayer() == null || context.isSecondaryUseActive() && !BrokenItems.isBroken(context.getItemInHand());
		return puts ? super.useOn(context) : InteractionResult.PASS;
	}

	@Override
	public InteractionResult place(BlockPlaceContext context) {
		if (BrokenItems.isBroken(context.getItemInHand())) {
			return InteractionResult.FAIL;
		}

		InteractionResult result = super.place(context);

		if (result.consumesAction() && context.getPlayer() != null) {
			rest(context.getPlayer(), HANDLING_COOLDOWN);
		}

		return result;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		BrokenItems.addTooltip(stack, lines);
	}
}
