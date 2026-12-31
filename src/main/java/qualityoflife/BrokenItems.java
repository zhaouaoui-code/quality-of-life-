package qualityoflife;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.phys.Vec3;

/**
 * Items that never disappear. Like an elytra they keep their last durability, and then they are broken: just an item that nobody can
 * wear, throw, put down or use, until somebody repairs it. Nothing remembers that they are broken, only their durability says so.
 */
public final class BrokenItems {
	/** All items that are like that. They have to tell it themselves in their tooltip, with {@link #addTooltip}. */
	public static final TagKey<Item> NEVER_DISAPPEAR = TagKey.create(Registries.ITEM, QualityOfLife.id("never_disappear"));

	private BrokenItems() {
	}

	/** Whether this is one of them, and good for nothing until it is repaired. For them it is the same as "minecraft:broken" in the definition of an item. */
	public static boolean isBroken(ItemStack stack) {
		return stack.is(NEVER_DISAPPEAR) && stack.nextDamageWillBreak();
	}

	/** Adds a line if it is broken. */
	public static void addTooltip(ItemStack stack, Consumer<Component> lines) {
		if (isBroken(stack)) {
			lines.accept(describe(stack).withStyle(ChatFormatting.RED));
		}
	}

	/** Says that it is broken, and what repairs it. If there are several such things, it is the first one in their tag. */
	public static MutableComponent describe(ItemStack stack) {
		Repairable repairable = stack.get(DataComponents.REPAIRABLE);
		Holder<Item> first = repairable == null ? null : repairable.items().stream().findFirst().orElse(null);
		return first == null ? Component.translatable("tooltip.quality_of_life.broken")
				: Component.translatable("tooltip.quality_of_life.broken.repair", new ItemStack(first).getHoverName());
	}

	/** For someone who tries to use a broken one. It tells them why nothing happens. */
	public static InteractionResult refuse(Player player, ItemStack stack) {
		if (player instanceof ServerPlayer) {
			player.sendOverlayMessage(describe(stack));
		}

		return InteractionResult.FAIL;
	}

	/** Puts what they wear into their inventory, because it broke. If there is no room, it lies at their feet and waits there. */
	public static void takeOff(ServerPlayer player, EquipmentSlot slot) {
		ItemStack stack = player.getItemBySlot(slot);
		player.setItemSlot(slot, ItemStack.EMPTY);
		player.sendOverlayMessage(describe(stack));
		int free = player.getInventory().getFreeSlot();

		if (free >= 0) {
			player.getInventory().setItem(free, stack);
			return;
		}

		ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack);
		item.setDefaultPickUpDelay();
		item.setUnlimitedLifetime();
		player.level().addFreshEntity(item);
	}

	/**
	 * For one that breaks while it leaves the hand. The game lets each client look for it there, and it would neither be seen nor heard.
	 * All others break by themselves in {@link ItemStack#hurtAndBreak}.
	 */
	public static void showBreaking(ServerLevel level, Player player, ItemStack stack) {
		Vec3 pos = player.getEyePosition().add(player.getLookAngle().scale(0.6)).subtract(0.0, 0.3, 0.0);
		Holder<SoundEvent> sound = stack.get(DataComponents.BREAK_SOUND);

		if (sound != null) {
			level.playSound(null, pos.x, pos.y, pos.z, sound, player.getSoundSource(), 0.8F, 0.8F + level.getRandom().nextFloat() * 0.4F);
		}

		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(stack)), pos.x, pos.y, pos.z, 5, 0.1, 0.1, 0.1, 0.1);
		player.awardStat(Stats.ITEM_BROKEN.get(stack.getItem()));
	}
}
