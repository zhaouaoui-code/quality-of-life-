package qualityoflife.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinType;

public class GremlinRenderer extends MobRenderer<Gremlin, GremlinRenderer.State, GremlinModel> {
	private final Identifier texture;
	private final Identifier deepslateTexture;

	public static class State extends LivingEntityRenderState {
		boolean isDeepslate;
	}

	public GremlinRenderer(EntityRendererProvider.Context context, GremlinType type) {
		super(context, new GremlinModel(context.bakeLayer(GremlinModel.layer(type))), 0.3F);
		this.texture = texture(type.id());
		this.deepslateTexture = type.canBeDeepslate() ? texture(type.id() + "_deepslate") : this.texture;
		RenderType glow = RenderTypes.eyes(texture(type.id() + "_glow"));
		// Eyes and bits of ore that shine in the dark.
		addLayer(new EyesLayer<>(this) {
			@Override
			public RenderType renderType() {
				return glow;
			}
		});
	}

	private static Identifier texture(String name) {
		return QualityOfLife.id("textures/entity/gremlin/" + name + ".png");
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Gremlin gremlin, State state, float partialTick) {
		super.extractRenderState(gremlin, state, partialTick);
		state.isDeepslate = gremlin.isDeepslate();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return state.isDeepslate ? this.deepslateTexture : this.texture;
	}
}
