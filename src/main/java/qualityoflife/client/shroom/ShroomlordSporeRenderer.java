package qualityoflife.client.shroom;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;

import qualityoflife.QualityOfLife;
import qualityoflife.shroom.ShroomlordSpore;

/** Draws a tumbling spore that glows in the color of its kind. */
public class ShroomlordSporeRenderer extends EntityRenderer<ShroomlordSpore, ShroomlordSporeRenderer.State> {
	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/shroomlord/spore.png");
	private static final RenderType SPORE = RenderTypes.entityCutout(TEXTURE);
	/** The same once more, as bright from all sides. */
	private static final RenderType GLOW = RenderTypes.eyes(TEXTURE);
	private static final RenderType MIST = RenderTypes.entityTranslucentEmissive(TEXTURE);

	/** How much lighter the spore is than the mist around it, from 0 to 1. */
	private static final float HEAT = 0.45F;

	private final ShroomlordSporeModel spore;
	private final ShroomlordSporeModel mist;

	public static class State extends EntityRenderState {
		/** The color of the spore, and that of its mist. */
		int color;
		int mistColor;
	}

	public ShroomlordSporeRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.spore = new ShroomlordSporeModel(context.bakeLayer(ShroomlordSporeModel.SPORE));
		this.mist = new ShroomlordSporeModel(context.bakeLayer(ShroomlordSporeModel.MIST));
		this.shadowRadius = 0.2F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ShroomlordSpore entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.mistColor = ARGB.opaque(ShroomlordSpore.glow(entity.getKind()));
		state.color = ARGB.srgbLerp(HEAT, state.mistColor, -1);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0.0F, 0.25F, 0.0F);
		collector.submitModel(this.spore, state.ageInTicks, pose, SPORE, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.color, null, state.outlineColor);
		collector.order(1).submitModel(this.spore, state.ageInTicks, pose, GLOW, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.color, null, state.outlineColor);
		collector.order(2).submitModel(this.mist, -0.6F * state.ageInTicks, pose, MIST, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.mistColor, null, state.outlineColor);
		pose.popPose();
		super.submit(state, pose, collector, camera);
	}
}
