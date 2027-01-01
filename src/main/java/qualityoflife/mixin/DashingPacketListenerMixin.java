package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.katana.Dash;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class DashingPacketListenerMixin {
	/** In one big step they would get stuck at the stairs that they climbed. */
	@WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
	private void qualityOfLife$rush(ServerPlayer player, MoverType type, Vec3 moved, Operation<Void> move) {
		if (!Dash.follow(player, moved)) {
			move.call(player, type, moved);
		}
	}
}
