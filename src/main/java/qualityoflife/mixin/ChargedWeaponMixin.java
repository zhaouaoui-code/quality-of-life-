package qualityoflife.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.lightning.ChargedWeapons;

// Vanilla calls this for each blow of a weapon, also of a spear, but not for those who are only swept away beside it.
@Mixin(Player.class)
abstract class ChargedWeaponMixin {
	/** Before the weapon takes damage, because it could break. */
	@Inject(method = "itemAttackInteraction", at = @At("HEAD"))
	private void qualityOfLife$strike(Entity target, ItemStack weapon, DamageSource source, boolean hurt, CallbackInfo info) {
		if (hurt && target.level() instanceof ServerLevel level) {
			ChargedWeapons.strike(level, weapon, target);
		}
	}
}
