package qualityoflife.test.mixin;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.test.SlowConnection;

@Mixin(Connection.class)
abstract class ConnectionMixin {
	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"), cancellable = true)
	private void qualityOfLifeTest$hold(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo info) {
		if (SlowConnection.hold((Connection) (Object) this, packet, listener, flush)) {
			info.cancel();
		}
	}
}
