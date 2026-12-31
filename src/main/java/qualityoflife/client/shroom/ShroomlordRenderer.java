package qualityoflife.client.shroom;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import qualityoflife.QualityOfLife;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;

public class ShroomlordRenderer extends MobRenderer<Shroomlord, ShroomlordRenderState, ShroomlordModel> {
	private static final float SHADOW = 1.3F;
	/** How much his spots shine by day and at night. */
	private static final float DAY_GLOW = 0.22F;
	private static final float NIGHT_GLOW = 0.6F;
	private static final int EYE_COLOR = 0xFFD76A;
	private static final int ANGRY_EYES = 0xFF3A1A;
	/** Of his spots, as long as he does not shoot. */
	private static final int SPOTS = 0xFFB45A;
	private static final Identifier TEXTURE = texture("shroomlord");
	private static final RenderType EYES = RenderTypes.entityTranslucentEmissive(texture("eyes"));
	private static final RenderType SPORES = RenderTypes.entityTranslucentEmissive(texture("spores"));

	public ShroomlordRenderer(EntityRendererProvider.Context context) {
		super(context, new ShroomlordModel(context.bakeLayer(ShroomlordModel.LAYER)), SHADOW);
		addLayer(new GlowLayer(this));
	}

	private static Identifier texture(String name) {
		return QualityOfLife.id("textures/entity/shroomlord/" + name + ".png");
	}

	@Override
	public Identifier getTextureLocation(ShroomlordRenderState state) {
		return TEXTURE;
	}

	@Override
	public ShroomlordRenderState createRenderState() {
		return new ShroomlordRenderState();
	}

	@Override
	public void extractRenderState(Shroomlord lord, ShroomlordRenderState state, float partialTick) {
		super.extractRenderState(lord, state, partialTick);
		state.act = lord.getAct();
		state.actTime = lord.getActTime(partialTick);
		state.anger = lord.getAnger(partialTick);
		// He takes long to die, and should not be red all the time.
		state.hasRedOverlay = lord.hurtTime > 0;
		float life = 1.0F - Mth.clamp((state.deathTime - 14.0F) / 10.0F, 0.0F, 1.0F);
		state.eyeColor = ARGB.color(life, ARGB.srgbLerp(0.55F * state.anger, EYE_COLOR, ANGRY_EYES));
		float light = lord.level().getMaxLocalRawBrightness(lord.blockPosition().above(3)) / 15.0F;
		float swelling = state.act == Act.CHARGING ? Math.min(1.0F, state.actTime / Act.CHARGING.ticks)
				: state.act == Act.SHOOTING ? 1.0F - Math.min(1.0F, state.actTime / Act.SHOOTING.ticks)
				: state.act == Act.BURSTING ? Mth.clamp(Math.min((state.actTime - Shroomlord.SWELL_TICK) / (Shroomlord.BURST_TICK - Shroomlord.SWELL_TICK), (Act.BURSTING.ticks - state.actTime) / 10.0F), 0.0F, 1.0F) : 0.0F;
		float pulse = 0.08F * Mth.sin(state.ageInTicks * Mth.lerp(state.anger, 0.08F, 0.25F)) + 0.12F * state.anger;
		float glow = life * (Mth.lerp(light, NIGHT_GLOW, DAY_GLOW) + pulse);

		if (state.act == Act.CALLING) {
			glow = Mth.lerp(Math.min(1.0F, Math.min(state.actTime, Act.CALLING.ticks - state.actTime) / Shroomlord.CALL_TICK), glow, 1.0F);
		}

		// It flickers faster the fuller he is.
		if (swelling > 0.0F) {
			glow = Mth.lerp(swelling, glow, 0.88F + 0.12F * Mth.sin(state.actTime * 1.8F));
		}

		int color = ARGB.srgbLerp(Math.min(1.0F, 2.5F * swelling), SPOTS, lord.getGlow());
		state.sporeColor = ARGB.color(Mth.clamp(glow, 0.0F, 1.0F), color);
	}

	/** How much of him is above the ground, from 0 to 1. */
	private static float getHeight(ShroomlordRenderState state) {
		return switch (state.act) {
			case AWAKENING -> Mth.clamp(state.actTime / 45.0F, 0.0F, 1.0F);
			case SINKING -> 1.0F - Mth.clamp(state.actTime / Act.SINKING.ticks, 0.0F, 1.0F);
			case RISING -> Mth.clamp((state.actTime - Shroomlord.BULGE_TICKS) / 5.0F, 0.0F, 1.0F);
			default -> 1.0F;
		};
	}

	/** There is none as long as he is in the ground, and it goes when he falls apart. */
	@Override
	protected float getShadowRadius(ShroomlordRenderState state) {
		return super.getShadowRadius(state) * getHeight(state) * (1.0F - Mth.clamp(state.deathTime / Shroomlord.DEATH_TICKS, 0.0F, 1.0F));
	}

	/** His cap and his arms are wider than he is. */
	@Override
	protected AABB getBoundingBoxForCulling(Shroomlord lord, float partialTick) {
		return super.getBoundingBoxForCulling(lord, partialTick).inflate(1.5);
	}

	/** He falls apart instead of falling over. */
	@Override
	protected float getFlipDegrees() {
		return 0.0F;
	}

	/** His eyes, and all the spots that spores come out of. */
	private static class GlowLayer extends RenderLayer<ShroomlordRenderState, ShroomlordModel> {
		GlowLayer(ShroomlordRenderer renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, ShroomlordRenderState state, float yRot, float xRot) {
			if (!state.isInvisible) {
				glow(pose, collector, light, state, SPORES, state.sporeColor);
				glow(pose, collector, light, state, EYES, state.eyeColor);
			}
		}

		private void glow(PoseStack pose, SubmitNodeCollector collector, int light, ShroomlordRenderState state, RenderType type, int color) {
			if (ARGB.alpha(color) > 0) {
				collector.order(1).submitModel(getParentModel(), state, pose, type, light, OverlayTexture.NO_OVERLAY, color, null, state.outlineColor);
			}
		}
	}
}
