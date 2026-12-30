package qualityoflife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.Graze;

public class GrazeRenderer extends MobRenderer<Graze, GrazeRenderer.State, GrazeModel> {
	private static final Identifier TEXTURE = texture("graze");
	private static final Identifier PALE_TEXTURE = texture("pale_graze");

	public GrazeRenderer(EntityRendererProvider.Context context) {
		super(context, new GrazeModel(context.bakeLayer(GrazeModel.LAYER)), 0.5F);
		addEyes(texture("graze_glow"), false);
		addEyes(texture("pale_graze_glow"), true);
	}

	private static Identifier texture(String name) {
		return QualityOfLife.id("textures/entity/elemental/" + name + ".png");
	}

	private void addEyes(Identifier texture, boolean isPale) {
		RenderType glow = RenderTypes.eyes(texture);
		addLayer(new EyesLayer<>(this) {
			@Override
			public void submit(PoseStack pose, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
				if (state.isPale == isPale) {
					super.submit(pose, collector, light, state, yRot, xRot);
				}
			}

			@Override
			public RenderType renderType() {
				return glow;
			}
		});
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Graze graze, State state, float partialTick) {
		super.extractRenderState(graze, state, partialTick);
		state.isPale = graze.isPale();
		state.stretch = graze.getStretch(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return state.isPale ? PALE_TEXTURE : TEXTURE;
	}

	public static class State extends LivingEntityRenderState {
		public boolean isPale;
		public float stretch;
	}
}
