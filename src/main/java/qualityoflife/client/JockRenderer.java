package qualityoflife.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import qualityoflife.gremlin.JockType;
import qualityoflife.gremlin.OreJock;

public class JockRenderer extends MobRenderer<OreJock, JockRenderer.State, JockModel> {
	private final Identifier texture;
	private final Identifier deepslateTexture;

	public static class State extends LivingEntityRenderState {
		boolean isDeepslate;
		float smash;
	}

	public JockRenderer(EntityRendererProvider.Context context, JockType type) {
		super(context, new JockModel(context.bakeLayer(JockModel.layer(type))), 0.9F);
		this.texture = GremlinRenderer.texture(type.id);
		this.deepslateTexture = type.canBeDeepslate() ? GremlinRenderer.texture(type.id + "_deepslate") : this.texture;
		RenderType glow = RenderTypes.eyes(GremlinRenderer.texture(type.id + "_glow"));
		addLayer(new EyesLayer<>(this) {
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
	public void extractRenderState(OreJock jock, State state, float partialTick) {
		super.extractRenderState(jock, state, partialTick);
		state.isDeepslate = jock.isDeepslate();
		state.smash = jock.getSmash(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return state.isDeepslate ? this.deepslateTexture : this.texture;
	}
}
