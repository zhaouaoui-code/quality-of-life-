package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import qualityoflife.QualityOfLife;
import qualityoflife.lightning.ElectrifiedFloor;

/** Lightning that runs over a metal floor. It flashes up in the rhythm in which it hurts. */
public class ElectrifiedFloorRenderer extends EntityRenderer<ElectrifiedFloor, ElectrifiedFloorRenderer.State> {
	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/electrified_floor.png");
	private static final int FRAMES = 8;
	private static final int FRAMES_PER_PULSE = 3;
	/** High enough above the metal to stay visible from far away, and lower than anything that lies on it. */
	private static final float ABOVE = 1.0F + 1.0F / 64.0F;

	public ElectrifiedFloorRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(ElectrifiedFloor floor, float partialTick) {
		BlockPos corner = floor.getCorner();
		return new AABB(corner.getX(), corner.getY() + 1.0, corner.getZ(),
				corner.getX() + ElectrifiedFloor.SIZE, corner.getY() + 1.1, corner.getZ() + ElectrifiedFloor.SIZE);
	}

	@Override
	public void extractRenderState(ElectrifiedFloor floor, State state, float partialTick) {
		super.extractRenderState(floor, state, partialTick);
		BlockPos corner = floor.getCorner();
		state.offsetX = (float) (corner.getX() - state.x);
		state.offsetY = (float) (corner.getY() - state.y);
		state.offsetZ = (float) (corner.getZ() - state.z);
		state.covered = 0L;

		for (int x = 0; x < ElectrifiedFloor.SIZE; x++) {
			for (int z = 0; z < ElectrifiedFloor.SIZE; z++) {
				if (floor.covers(x, z)) {
					state.covered |= bit(x, z);
				}
			}
		}

		// Always another part of another picture, turned another way, so that the pattern never repeats.
		int look = Mth.murmurHash3Mixer(floor.getId() * 31 + floor.tickCount * FRAMES_PER_PULSE / ElectrifiedFloor.PULSE_TICKS);
		state.frame = Math.floorMod(look, FRAMES);
		state.shiftX = (look >>> 8) % ElectrifiedFloor.SIZE;
		state.shiftZ = (look >>> 16) % ElectrifiedFloor.SIZE;
		state.mirrored = (look & 0x40) != 0;
		state.turned = (look & 0x80) != 0;
		float fading = (floor.tickCount % ElectrifiedFloor.PULSE_TICKS + partialTick) / ElectrifiedFloor.PULSE_TICKS;
		// More than 1 would make it invisible.
		state.color = ARGB.white(0.9F - 0.45F * fading + 0.1F * Arcs.noise(look, 1));
	}

	private static long bit(int x, int z) {
		return 1L << x * ElectrifiedFloor.SIZE + z;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.covered != 0L) {
			pose.pushPose();
			pose.translate(state.offsetX, state.offsetY + ABOVE, state.offsetZ);
			collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(TEXTURE), (last, buffer) -> drawBlocks(state, last, buffer));
			pose.popPose();
		}

		super.submit(state, pose, collector, camera);
	}

	private static void drawBlocks(State state, PoseStack.Pose pose, VertexConsumer buffer) {
		for (int x = 0; x < ElectrifiedFloor.SIZE; x++) {
			for (int z = 0; z < ElectrifiedFloor.SIZE; z++) {
				if ((state.covered & bit(x, z)) != 0L) {
					drawCorner(state, pose, buffer, x, z, 0, 0);
					drawCorner(state, pose, buffer, x, z, 0, 1);
					drawCorner(state, pose, buffer, x, z, 1, 1);
					drawCorner(state, pose, buffer, x, z, 1, 0);
				}
			}
		}
	}

	/** The edges of the picture fit together, so it can be shifted by whole blocks. */
	private static void drawCorner(State state, PoseStack.Pose pose, VertexConsumer buffer, int x, int z, int east, int south) {
		int column = (x + state.shiftX) % ElectrifiedFloor.SIZE + east;
		int row = (z + state.shiftZ) % ElectrifiedFloor.SIZE + south;

		if (state.mirrored) {
			column = ElectrifiedFloor.SIZE - column;
		}

		float u = (float) (state.turned ? row : column) / ElectrifiedFloor.SIZE;
		float v = (float) (state.turned ? column : row) / ElectrifiedFloor.SIZE;
		buffer.addVertex(pose, x + east, 0.0F, z + south).setColor(state.color).setUv(u, (state.frame + v) / FRAMES)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	public static class State extends EntityRenderState {
		public float offsetX;
		public float offsetY;
		public float offsetZ;
		/** One bit for each block of the square. */
		public long covered;
		public int frame;
		public int shiftX;
		public int shiftZ;
		public boolean mirrored;
		public boolean turned;
		public int color;
	}
}
