package qualityoflife.client.lightning;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ShockEffect;

/** Everything about lightning that you can see, and what it does to your own hands. */
public final class LightningClient {
	private LightningClient() {
	}

	public static void initialize() {
		BlockEntityRenderers.register(Lightning.TESLA_COIL_ENTITY, context -> new TeslaCoilRenderer());
		BlockEntityRenderers.register(Lightning.THORS_HAMMER_ENTITY, context -> new ThorsHammerRenderer());
		EntityRenderers.register(Lightning.ELECTRIFIED_FLOOR, ElectrifiedFloorRenderer::new);
		EntityRenderers.register(Lightning.SHOCK_ARCS, ShockArcsRenderer::new);
		EntityRenderers.register(Lightning.THROWN_LIGHTNING_BALL, LightningBallRenderer::new);
		EntityRenderers.register(Lightning.THROWN_HAMMER, ThrownHammerRenderer::new);
		EntityRenderers.register(Lightning.GROUND_SLAM, GroundSlamRenderer::new);
		EntityRenderers.register(Lightning.HAMMER_BOLT, HammerBoltRenderer::new);
		ChargedWeaponModels.initialize();
		LightningMeter.initialize();
		HammerKey.initialize();
		BoltKey.initialize();
		// This also stops a hand that is already digging.
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> ShockEffect.isShocked(player));
		ClientTickEvents.START_CLIENT_TICK.register(LightningClient::lowerHands);
	}

	/** The server already took a drawn bow or a raised shield down, but it doesn't know what was raised since then. */
	private static void lowerHands(Minecraft client) {
		if (client.player != null && client.player.isUsingItem() && ShockEffect.isShocked(client.player)) {
			client.player.stopUsingItem();
		}
	}
}
