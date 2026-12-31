package qualityoflife.mixin;

import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.BrokenItems;

// Some items never disappear, and are only broken until they are repaired.
@Mixin(ItemStack.class)
abstract class BrokenItemMixin {
	/**
	 * The other methods with this name end up here, so this sees whatever damages an item. The handler of Fabric would miss
	 * dispensers and thrown things. Only {@link ItemStack#hurtWithoutBreaking} goes another way, but it leaves the last durability by itself.
	 */
	@WrapMethod(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V")
	private void qualityOfLife$keepLastDurability(int amount, ServerLevel level, @Nullable ServerPlayer player, Consumer<ItemStack> onBreak, Operation<Void> hurtAndBreak) {
		ItemStack stack = (ItemStack) (Object) this;

		if (!stack.is(BrokenItems.NEVER_DISAPPEAR)) {
			hurtAndBreak.call(amount, level, player, onBreak);
			return;
		}

		// It broke before, and nobody wants to hear that again with every blow.
		if (BrokenItems.isBroken(stack)) {
			return;
		}

		ItemStack whole = stack.copy();
		int spare = stack.getMaxDamage() - 1 - stack.getDamageValue();
		Consumer<ItemStack> nothing = broken -> {
		};
		hurtAndBreak.call(Math.min(amount, spare), level, player, nothing);

		// An enchantment or another mod can still make it more than that.
		if (stack.isEmpty()) {
			stack.setCount(1);
			stack.setDamageValue(stack.getMaxDamage() - 1);
		}

		if (BrokenItems.isBroken(stack)) {
			// As it was before, because whoever wears it now loses what that one gave them.
			onBreak.accept(whole);
		}
	}

	/** For those who wear it, and for the tooltip. The game asks for what they had before and what they have now, so it comes back when it is repaired. */
	@Inject(method = {
			"forEachModifier(Lnet/minecraft/world/entity/EquipmentSlotGroup;Lorg/apache/commons/lang3/function/TriConsumer;)V",
			"forEachModifier(Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/function/BiConsumer;)V"
	}, at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$giveNothing(CallbackInfo info) {
		if (BrokenItems.isBroken((ItemStack) (Object) this)) {
			info.cancel();
		}
	}
}
