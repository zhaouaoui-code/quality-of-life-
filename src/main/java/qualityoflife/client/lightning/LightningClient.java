package qualityoflife.client.lightning;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.lightning.Lightning;

/** Everything about lightning that you can see. */
public final class LightningClient {
	private LightningClient() {
	}

	public static void initialize() {
		BlockEntityRenderers.register(Lightning.TESLA_COIL_ENTITY, context -> new TeslaCoilRenderer());
		EntityRenderers.register(Lightning.ELECTRIFIED_FLOOR, ElectrifiedFloorRenderer::new);
		EntityRenderers.register(Lightning.SHOCK_ARCS, ShockArcsRenderer::new);
		EntityRenderers.register(Lightning.THROWN_LIGHTNING_BALL, LightningBallRenderer::new);
		ChargedWeaponModels.initialize();
		LightningMeter.initialize();
	}
}
