package qualityoflife.client;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws a thrown ball as a tumbling 3D ball, instead of a flat picture facing the camera. */
public class BallRenderer<T extends Entity> extends EntityRenderer<T, BallRenderer.State> {
	private static final float SPIN = 24.0F;

	private final Function<T, ItemStack> item;
	private final int glow;
	private final ItemModelResolver itemModels;

	public BallRenderer(EntityRendererProvider.Context context, Function<T, ItemStack> item) {
		this(context, item, 0);
	}

	/** Such a ball looks as if it had a light of this level at its place. It does not light up anything else. */
	public BallRenderer(EntityRendererProvider.Context context, Function<T, ItemStack> item, int glow) {
		super(context);
		this.item = item;
		this.glow = glow;
		this.itemModels = context.getItemModelResolver();
		this.shadowRadius = 0.15F;
	}

	@Override
	protected int getBlockLightLevel(T ball, BlockPos pos) {
		return Math.max(super.getBlockLightLevel(ball, pos), this.glow);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(T ball, State state, float partialTick) {
		super.extractRenderState(ball, state, partialTick);
		this.itemModels.updateForNonLiving(state.item, this.item.apply(ball), ItemDisplayContext.NONE, ball);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0.0F, 0.15F, 0.0F);
		pose.rotateDegrees(Axis.YP, state.ageInTicks * SPIN);
		pose.rotateDegrees(Axis.XP, state.ageInTicks * SPIN * 0.7F);
		pose.scale(0.6F, 0.6F, 0.6F);
		state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
		super.submit(state, pose, collector, camera);
	}

	public static class State extends EntityRenderState {
		public final ItemStackRenderState item = new ItemStackRenderState();
	}
}
