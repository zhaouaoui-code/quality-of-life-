package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import qualityoflife.katana.Guard;

/** For the game, two crossed katanas are a shield that somebody holds up. */
@Mixin(LivingEntity.class)
abstract class GuardMixin {
	@ModifyReturnValue(method = "getItemBlockingWith", at = @At("RETURN"))
	private @Nullable ItemStack qualityOfLife$crossKatanas(@Nullable ItemStack shield) {
		return shield == null && (Object) this instanceof ServerPlayer player ? Guard.shieldOf(player) : shield;
	}

	/** Whoever blocks uses the shield. The game looks at it to find out whether everybody should see that they are hurt. */
	@ModifyReturnValue(method = "getUseItem", at = @At("RETURN"))
	private ItemStack qualityOfLife$useKatanas(ItemStack used) {
		ItemStack shield = used.isEmpty() && (Object) this instanceof ServerPlayer player ? Guard.heldUp(player) : null;
		return shield == null ? used : shield;
	}

	@ModifyReturnValue(method = "applyItemBlocking", at = @At("RETURN"))
	private float qualityOfLife$countHit(float blocked, ServerLevel level, DamageSource source, float damage) {
		if (blocked > 0.0F && (Object) this instanceof ServerPlayer player) {
			Guard.onBlocked(player, source, damage);
		}

		return blocked;
	}

	@ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
	private boolean qualityOfLife$walk(boolean sprinting) {
		return sprinting && !((Object) this instanceof Player player && Guard.isOn(player));
	}
}
