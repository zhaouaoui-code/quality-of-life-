package qualityoflife.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.GuardKey;

/** A client that wants to swap the hands of its player only asks the server, and changes nothing until that has answered. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class SwappedHandsMixin {
	@Inject(method = "send", at = @At("HEAD"))
	private void qualityOfLife$swapHands(Packet<?> packet, CallbackInfo info) {
		LocalPlayer player = Minecraft.getInstance().player;

		if (player != null && packet instanceof ServerboundPlayerActionPacket action && action.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
			GuardKey.swapHands(player);
		}
	}
}
