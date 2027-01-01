package qualityoflife.mixin.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.DashKey;
import qualityoflife.katana.Dash;
import qualityoflife.katana.DashWay;

@Mixin(LocalPlayer.class)
abstract class DashingLocalPlayerMixin extends AbstractClientPlayer {
	@Shadow
	@Final
	public ClientPacketListener connection;

	private DashingLocalPlayerMixin(ClientLevel level, GameProfile profile) {
		super(level, profile);
	}

	/** They go where the dash takes them, and the keys don't matter. */
	@Override
	public void travel(Vec3 input) {
		DashWay way = getAttached(Dash.WAY);

		if (way == null || !DashKey.rush((LocalPlayer) (Object) this, way,
				() -> this.connection.send(new ServerboundMovePlayerPacket.Pos(position(), onGround(), this.horizontalCollision)))) {
			super.travel(input);
		}
	}

	/** Or the view would shake. */
	@Override
	protected void addWalkedDistance(float distance) {
		if (!hasAttached(Dash.WAY)) {
			super.addWalkedDistance(distance);
		}
	}

	/** They climb steps anyway, and a jump would begin after the dash. */
	@Inject(method = "updateAutoJump", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayLow(float x, float z, CallbackInfo info) {
		if (hasAttached(Dash.WAY)) {
			info.cancel();
		}
	}
}
