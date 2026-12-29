package qualityoflife.obsidian;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;

/**
 * Holds shuriken, and throws them. It is filled and emptied like a bundle, and its enchantments do for the
 * shuriken thrown from it what those of a bow do for arrows.
 */
public class ShurikenPouchItem extends Item {
	public static final int CAPACITY = 16;
	private static final Set<ResourceKey<Enchantment>> ENCHANTMENTS = Set.of(Enchantments.POWER, Enchantments.PUNCH, Enchantments.FLAME);
	private static final int BAR_COLOR = 0xFF8A72B4;

	public ShurikenPouchItem(Properties properties) {
		super(properties);
	}

	public static int getCount(ItemStack pouch) {
		return pouch.getOrDefault(Obsidian.POUCH_SHURIKEN, 0);
	}

	private static void setCount(ItemStack pouch, int count) {
		if (count > 0) {
			pouch.set(Obsidian.POUCH_SHURIKEN, count);
		} else {
			pouch.remove(Obsidian.POUCH_SHURIKEN);
		}
	}

	/** Only plain shuriken go in, because the pouch would forget the name of a renamed one. */
	private static boolean accepts(ItemStack stack) {
		return stack.is(Obsidian.SHURIKEN) && stack.getComponentsPatch().isEmpty();
	}

	/** Moves as many into the pouch as fit. Returns false if there was no room. */
	public static boolean putIn(ItemStack pouch, ItemStack shuriken) {
		int added = Math.min(shuriken.getCount(), CAPACITY - getCount(pouch));
		setCount(pouch, getCount(pouch) + added);
		shuriken.shrink(added);
		return added > 0;
	}

	/** Takes out one stack. */
	private static ItemStack takeOut(ItemStack pouch) {
		int taken = Math.min(getCount(pouch), Obsidian.SHURIKEN.getDefaultMaxStackSize());
		setCount(pouch, getCount(pouch) - taken);
		return new ItemStack(Obsidian.SHURIKEN, taken);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack pouch = player.getItemInHand(hand);
		int count = getCount(pouch);

		if (count == 0 && !player.hasInfiniteMaterials()) {
			if (!level.isClientSide()) {
				player.sendOverlayMessage(Component.translatable(getDescriptionId() + ".empty"));
			}

			return InteractionResult.FAIL;
		}

		ObsidianShurikenItem.throwOne(level, player, pouch, new ItemStack(Obsidian.SHURIKEN), pouch);

		if (!player.hasInfiniteMaterials()) {
			setCount(pouch, count - 1);
		}

		return InteractionResult.SUCCESS;
	}

	/** Clicking on a slot while carrying the pouch. */
	@Override
	public boolean overrideStackedOnOther(ItemStack pouch, Slot slot, ClickAction action, Player player) {
		if (action == ClickAction.PRIMARY && accepts(slot.getItem())) {
			ItemStack taken = slot.safeTake(slot.getItem().getCount(), CAPACITY - getCount(pouch), player);
			finishClick(player, putIn(pouch, taken) ? SoundEvents.BUNDLE_INSERT : SoundEvents.BUNDLE_INSERT_FAIL);
			return true;
		}

		if (action == ClickAction.SECONDARY && !slot.hasItem() && getCount(pouch) > 0) {
			int before = getCount(pouch);
			putIn(pouch, slot.safeInsert(takeOut(pouch)));

			if (getCount(pouch) < before) {
				finishClick(player, SoundEvents.BUNDLE_REMOVE_ONE);
			}

			return true;
		}

		return false;
	}

	/** Clicking on the pouch in a slot. */
	@Override
	public boolean overrideOtherStackedOnMe(ItemStack pouch, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		if (!slot.allowModification(player)) {
			return false;
		}

		if (action == ClickAction.PRIMARY && accepts(other)) {
			finishClick(player, putIn(pouch, other) ? SoundEvents.BUNDLE_INSERT : SoundEvents.BUNDLE_INSERT_FAIL);
			return true;
		}

		if (action == ClickAction.SECONDARY && other.isEmpty() && getCount(pouch) > 0) {
			carried.set(takeOut(pouch));
			finishClick(player, SoundEvents.BUNDLE_REMOVE_ONE);
			return true;
		}

		return false;
	}

	private static void finishClick(Player player, SoundEvent sound) {
		player.playSound(sound, 0.8F, 0.8F + player.getRandom().nextFloat() * 0.4F);
		player.containerMenu.slotsChanged(player.getInventory());
	}

	/** The contents drop when the pouch is destroyed, as with a bundle. */
	@Override
	public void onDestroyed(ItemEntity entity) {
		List<ItemStack> contents = new ArrayList<>();

		while (getCount(entity.getItem()) > 0) {
			contents.add(takeOut(entity.getItem()));
		}

		ItemUtils.onContainerDestroyed(entity, contents.stream());
	}

	/** In an enchanting table as well as on an anvil. */
	@Override
	public boolean canBeEnchantedWith(ItemStack stack, Holder<Enchantment> enchantment, EnchantingContext context) {
		return ENCHANTMENTS.stream().anyMatch(enchantment::is);
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return getCount(stack) > 0;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return 1 + getCount(stack) * 12 / CAPACITY;
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return BAR_COLOR;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable(getDescriptionId() + ".fullness", getCount(stack), CAPACITY).withStyle(ChatFormatting.GRAY));
	}
}
