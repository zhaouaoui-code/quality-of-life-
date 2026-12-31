package qualityoflife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ShulkerBulletRenderer;
import net.minecraft.client.renderer.entity.state.ShulkerBulletRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;

import qualityoflife.shulker.ThrownShulkerBullet;

/** Lets the game draw it, so it always looks just like the ones that shulkers shoot. */
public class ThrownShulkerBulletRenderer extends EntityRenderer<ThrownShulkerBullet, ShulkerBulletRenderState> {
	private final ShulkerBulletRenderer real;

	public ThrownShulkerBulletRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.real = new ShulkerBulletRenderer(context);
	}

	@Override
	protected int getBlockLightLevel(ThrownShulkerBullet bullet, BlockPos pos) {
		return 15;
	}

	@Override
	public ShulkerBulletRenderState createRenderState() {
		return new ShulkerBulletRenderState();
	}

	@Override
	public void extractRenderState(ThrownShulkerBullet bullet, ShulkerBulletRenderState state, float partialTick) {
		super.extractRenderState(bullet, state, partialTick);
		state.xRot = bullet.getXRot(partialTick);
		state.yRot = bullet.getYRot(partialTick);
	}

	@Override
	public void submit(ShulkerBulletRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		this.real.submit(state, pose, collector, camera);
	}
}
