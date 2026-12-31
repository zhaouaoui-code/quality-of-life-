package qualityoflife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.WaterPlume;
import qualityoflife.elemental.WaveSplash;

/** Shows the drops of a wave ball that burst. The faster they are, the longer they get. */
public class WaveSplashRenderer extends EntityRenderer<WaveSplash, WaveSplashRenderer.State> {
	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/elemental/wave_splash.png");
	private static final int WATER = 0x3FA9D6;
	private static final int FOAM = 0xFFFFFF;
	private static final int SEE_THROUGH = 210;
	/** Or nobody would see it deep down in the sea, where it is dark. */
	private static final int LIGHT_UNDER_WATER = 13;
	/** Smaller ones are not worth drawing, in blocks. */
	private static final float SMALLEST = 0.03F;
	/** For each drop where it is, how it moves, how wide it is, and how white. */
	private static final int NUMBERS = 8;

	public WaveSplashRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected int getBlockLightLevel(WaveSplash splash, BlockPos pos) {
		int light = super.getBlockLightLevel(splash, pos);
		return splash.isUnderWater() ? Math.max(light, LIGHT_UNDER_WATER) : light;
	}

	/** The fountain gets a bit higher than the rest. */
	@Override
	protected AABB getBoundingBoxForCulling(WaveSplash splash, float partialTick) {
		return new AABB(splash.position(), splash.position()).inflate(1.4 * splash.size().radius);
	}

	@Override
	public void extractRenderState(WaveSplash splash, State state, float partialTick) {
		super.extractRenderState(splash, state, partialTick);
		state.drops.clear();
		WaterPlume plume = splash.plume();
		float time = splash.tickCount + partialTick;

		for (WaterPlume.Drop drop : plume.drops()) {
			float width = plume.isVisible(drop, time) ? plume.width(drop, time) : 0.0F;

			if (width > SMALLEST) {
				add(state.drops, plume.position(drop, time));
				add(state.drops, plume.motion(drop, time));
				state.drops.add(width);
				state.drops.add(plume.foam(drop, time));
			}
		}
	}

	private static void add(FloatList numbers, Vec3 vector) {
		numbers.add((float) vector.x);
		numbers.add((float) vector.y);
		numbers.add((float) vector.z);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (!state.drops.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TEXTURE), (last, buffer) -> drawDrops(state, last, buffer));
		}

		super.submit(state, pose, collector, camera);
	}

	private static void drawDrops(State state, PoseStack.Pose pose, VertexConsumer buffer) {
		FloatList drops = state.drops;
		Vector3f middle = new Vector3f();
		Vector3f[] axes = {new Vector3f(), new Vector3f(), new Vector3f()};

		for (int i = 0; i < drops.size(); i += NUMBERS) {
			middle.set(drops.getFloat(i), drops.getFloat(i + 1), drops.getFloat(i + 2));
			Vector3f along = axes[2].set(drops.getFloat(i + 3), drops.getFloat(i + 4), drops.getFloat(i + 5));
			float width = drops.getFloat(i + 6);
			float speed = along.length();

			if (speed < 1.0E-3F) {
				along.set(0.0F, 1.0F, 0.0F);
			} else {
				along.div(speed);
			}

			// Two more directions, both at right angles to its way.
			Vector3f across = axes[0].set(Math.abs(along.y) < 0.95F ? 0.0F : 1.0F, Math.abs(along.y) < 0.95F ? 1.0F : 0.0F, 0.0F).cross(along).normalize();
			axes[1].set(along).cross(across);
			float half = width / 2.0F;
			float[] sizes = {half, half, half * (1.0F + 1.6F * Math.min(speed, 1.0F))};
			int color = ARGB.color(SEE_THROUGH, ARGB.srgbLerp(drops.getFloat(i + 7), WATER, FOAM));
			// Not the same piece of the picture for all of them.
			float u = (i / NUMBERS % 4) * 0.25F;

			for (int axis = 0; axis < 3; axis++) {
				drawSide(state, pose, buffer, middle, axes, sizes, axis, 1.0F, u, color);
				drawSide(state, pose, buffer, middle, axes, sizes, axis, -1.0F, u, color);
			}
		}
	}

	/** One of the six sides of a drop. */
	private static void drawSide(State state, PoseStack.Pose pose, VertexConsumer buffer, Vector3f middle, Vector3f[] axes, float[] sizes, int axis, float sign, float u, int color) {
		Vector3f out = axes[axis];
		int right = (axis + 1) % 3;
		int up = (axis + 2) % 3;

		for (int corner = 0; corner < 4; corner++) {
			float a = corner == 1 || corner == 2 ? 1.0F : -1.0F;
			float b = (corner >= 2 ? 1.0F : -1.0F) * sign;
			float x = middle.x + sign * sizes[axis] * out.x + a * sizes[right] * axes[right].x + b * sizes[up] * axes[up].x;
			float y = middle.y + sign * sizes[axis] * out.y + a * sizes[right] * axes[right].y + b * sizes[up] * axes[up].y;
			float z = middle.z + sign * sizes[axis] * out.z + a * sizes[right] * axes[right].z + b * sizes[up] * axes[up].z;
			buffer.addVertex(pose, x, y, z).setColor(color).setUv(u + (a > 0.0F ? 0.25F : 0.0F), b > 0.0F ? 0.25F : 0.0F).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(state.lightCoords).setNormal(pose, sign * out.x, sign * out.y, sign * out.z);
		}
	}

	public static class State extends EntityRenderState {
		final FloatArrayList drops = new FloatArrayList();
	}
}
