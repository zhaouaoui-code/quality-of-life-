package qualityoflife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.QuakeGround;
import qualityoflife.elemental.WaveSplash;

/** Shows the wave that rolls over the ground or through the sea, made of columns of water that are half a block wide. */
public class WaveSplashRenderer extends EntityRenderer<WaveSplash, WaveSplashRenderer.State> {
	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/elemental/wave_splash.png");
	/** How many columns fit next to each other in a block. */
	private static final int PER_BLOCK = 2;
	private static final float WIDE = 1.0F / PER_BLOCK;
	/** Water that is lower than this is not worth drawing. */
	private static final float LOWEST = 1.0F / 16.0F;
	private static final int WATER = 0x3FA9D6;
	private static final int FOAM = 0xFFFFFF;
	private static final int SEE_THROUGH = 200;
	/** Or nobody would see it deep down in the sea, where it is dark. */
	private static final int LIGHT_UNDER_WATER = 13;
	/** For each column where it is, where the ground is, how high the water is, and how high it is in each direction from there. */
	private static final int NUMBERS = 9;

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

	@Override
	protected AABB getBoundingBoxForCulling(WaveSplash splash, float partialTick) {
		float radius = splash.size().radius;
		return new AABB(splash.position(), splash.position()).inflate(radius);
	}

	@Override
	public void extractRenderState(WaveSplash splash, State state, float partialTick) {
		super.extractRenderState(splash, state, partialTick);
		state.columns.clear();
		WaveSplash.Size size = splash.size();
		float front = splash.front(partialTick);
		state.height = size.height;
		state.floating = splash.isFloating();
		Long2FloatMap tops = new Long2FloatOpenHashMap();
		tops.defaultReturnValue(Float.NaN);

		for (QuakeGround.Piece piece : splash.ground().values()) {
			// The farthest corner of a block is less than a block away from its middle.
			if (piece.distance() > front + 2.0 || piece.distance() < front - size.width - 2.0) {
				continue;
			}

			for (int part = 0; part < PER_BLOCK * PER_BLOCK; part++) {
				int x = piece.pos().getX() * PER_BLOCK + part % PER_BLOCK;
				int z = piece.pos().getZ() * PER_BLOCK + part / PER_BLOCK;
				float height = WaveSplash.heightAt(size, front, distance(splash, x, z));
				tops.put(BlockPos.asLong(x, 0, z), (float) (piece.top() - splash.getY()) + (height < LOWEST ? 0.0F : height));
			}
		}

		for (QuakeGround.Piece piece : splash.ground().values()) {
			float base = (float) (piece.top() - splash.getY());

			for (int part = 0; part < PER_BLOCK * PER_BLOCK; part++) {
				int x = piece.pos().getX() * PER_BLOCK + part % PER_BLOCK;
				int z = piece.pos().getZ() * PER_BLOCK + part / PER_BLOCK;
				float top = tops.get(BlockPos.asLong(x, 0, z));

				if (!(top > base)) {
					continue;
				}

				state.columns.add((float) (x * (double) WIDE - splash.getX()));
				state.columns.add((float) (z * (double) WIDE - splash.getZ()));
				state.columns.add(base);
				state.columns.add(top);
				state.columns.add((x & 1) * WIDE + (z & 1) * 2);

				for (Direction side : Direction.Plane.HORIZONTAL) {
					float next = tops.get(BlockPos.asLong(x + side.getStepX(), 0, z + side.getStepZ()));
					state.columns.add(Float.isNaN(next) ? base : Mth.clamp(next, base, top));
				}
			}
		}
	}

	private static double distance(WaveSplash splash, int x, int z) {
		return Math.sqrt(Mth.square((x + 0.5) * WIDE - splash.getX()) + Mth.square((z + 0.5) * WIDE - splash.getZ()));
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (!state.columns.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TEXTURE), (last, buffer) -> {
				drawColumns(state, last, buffer, 1.0F);

				// In the middle of the sea it goes down as well as up.
				if (state.floating) {
					drawColumns(state, last, buffer, -1.0F);
				}
			});
		}

		super.submit(state, pose, collector, camera);
	}

	/** @param up 1, or -1 to draw it upside down */
	private static void drawColumns(State state, PoseStack.Pose pose, VertexConsumer buffer, float up) {
		FloatList columns = state.columns;

		for (int i = 0; i < columns.size(); i += NUMBERS) {
			float x = columns.getFloat(i);
			float z = columns.getFloat(i + 1);
			float base = columns.getFloat(i + 2);
			float top = columns.getFloat(i + 3);
			float half = columns.getFloat(i + 4);
			float u = half % 1.0F;
			float v = half >= 2.0F ? WIDE : 0.0F;
			int color = color(state, top - base);
			corner(state, pose, buffer, x, up * top, z, u, v, color, 0.0F, up, 0.0F);
			corner(state, pose, buffer, x, up * top, z + WIDE, u, v + WIDE, color, 0.0F, up, 0.0F);
			corner(state, pose, buffer, x + WIDE, up * top, z + WIDE, u + WIDE, v + WIDE, color, 0.0F, up, 0.0F);
			corner(state, pose, buffer, x + WIDE, up * top, z, u + WIDE, v, color, 0.0F, up, 0.0F);
			int number = i + 5;

			for (Direction side : Direction.Plane.HORIZONTAL) {
				float bottom = columns.getFloat(number++);

				if (bottom < top) {
					drawSide(state, pose, buffer, side, x, z, base, bottom, top, up);
				}
			}
		}
	}

	private static void drawSide(State state, PoseStack.Pose pose, VertexConsumer buffer, Direction side, float x, float z, float base, float bottom, float top, float up) {
		Direction right = side.getCounterClockWise();
		float middleX = x + WIDE / 2.0F + side.getStepX() * WIDE / 2.0F;
		float middleZ = z + WIDE / 2.0F + side.getStepZ() * WIDE / 2.0F;
		float acrossX = right.getStepX() * WIDE / 2.0F;
		float acrossZ = right.getStepZ() * WIDE / 2.0F;
		int light = color(state, top - base);
		int dark = color(state, bottom - base);
		// The picture hangs from the top, and is used again below.
		float deep = Math.min(top - bottom, 1.0F);
		corner(state, pose, buffer, middleX - acrossX, up * top, middleZ - acrossZ, 0.0F, 0.0F, light, side.getStepX(), 0.0F, side.getStepZ());
		corner(state, pose, buffer, middleX - acrossX, up * bottom, middleZ - acrossZ, 0.0F, deep, dark, side.getStepX(), 0.0F, side.getStepZ());
		corner(state, pose, buffer, middleX + acrossX, up * bottom, middleZ + acrossZ, WIDE, deep, dark, side.getStepX(), 0.0F, side.getStepZ());
		corner(state, pose, buffer, middleX + acrossX, up * top, middleZ + acrossZ, WIDE, 0.0F, light, side.getStepX(), 0.0F, side.getStepZ());
	}

	/** Foam where it is high. */
	private static int color(State state, float height) {
		return ARGB.color(SEE_THROUGH, ARGB.srgbLerp(Mth.clamp(height / state.height, 0.0F, 1.0F), WATER, FOAM));
	}

	private static void corner(State state, PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, int color, float normalX, float normalY, float normalZ) {
		buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(state.lightCoords)
				.setNormal(pose, normalX, normalY, normalZ);
	}

	public static class State extends EntityRenderState {
		final FloatArrayList columns = new FloatArrayList();
		float height;
		boolean floating;
	}
}
