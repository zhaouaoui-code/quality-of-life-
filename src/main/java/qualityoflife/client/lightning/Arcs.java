package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;

/**
 * Draws bolts of lightning with {@code RenderTypes.lightning()}: jagged tubes with a white core inside two
 * dim blue hulls, which that render type adds up to a glow. The hulls are drawn from the inside out and
 * only show their outer faces, like the ones of the vanilla lightning bolt.
 */
public final class Arcs {
	/** How many ticks a bolt keeps its shape. */
	private static final int SHAPE_TICKS = 2;

	private static final float[] HULL_SIZES = {1.0F, 2.4F, 4.5F};
	private static final int[] HULL_COLORS = {0xE6E4F6FF, 0x5A6FB8FF, 0x2D3F6FD8};

	/** The corners of a tube, counterclockwise when it comes towards you. */
	private static final int[] CORNER_SIDE = {-1, 1, 1, -1};
	private static final int[] CORNER_RISE = {-1, -1, 1, 1};

	private static final float BEND_EVERY = 0.12F;
	private static final float SWAY = 0.17F;
	private static final float MAX_SWAY = 0.25F;
	/** A short bolt has to be thin, or it would look like a blob. */
	private static final float MAX_THICKNESS = 0.05F;

	private final PoseStack.Pose pose;
	private final VertexConsumer buffer;

	// Where the bolt being drawn starts, and its own axes: along it, and two at right angles to it.
	private float startX;
	private float startY;
	private float startZ;
	private float alongX;
	private float alongY;
	private float alongZ;
	private float sideX;
	private float sideY;
	private float sideZ;
	private float riseX;
	private float riseY;
	private float riseZ;
	private float length;

	public Arcs(PoseStack.Pose pose, VertexConsumer buffer) {
		this.pose = pose;
		this.buffer = buffer;
	}

	/**
	 * The seed for the shape of a bolt. It changes every other tick, so the bolt crackles without flickering in every frame,
	 * and the bolts of one owner take turns.
	 */
	public static int seed(int owner, int bolt, long time) {
		return Mth.murmurHash3Mixer(Mth.murmurHash3Mixer(owner * 31 + bolt) + (int) ((time + bolt) / SHAPE_TICKS));
	}

	/** A value from -1 to 1 that is always the same for the same arguments. */
	public static float noise(int seed, int index) {
		return (Mth.murmurHash3Mixer(seed + index * 0x9E3779B9) >> 7) / (float) (1 << 24);
	}

	/** A bolt between two points, with some smaller ones that leave it on the way. */
	public void bolt(float x0, float y0, float z0, float x1, float y1, float z1, float thickness, int branches, int seed) {
		this.draw(x0, y0, z0, x1, y1, z1, thickness, branches, seed, true);
	}

	/** A part of a longer bolt, which goes on where this one ends. */
	public void piece(float x0, float y0, float z0, float x1, float y1, float z1, float thickness, int branches, int seed) {
		this.draw(x0, y0, z0, x1, y1, z1, thickness, branches, seed, false);
	}

	private void draw(float x0, float y0, float z0, float x1, float y1, float z1, float thickness, int branches, int seed, boolean isPointed) {
		if (!this.aim(x0, y0, z0, x1, y1, z1)) {
			return;
		}

		int bends = Mth.clamp(Math.round(this.length / BEND_EVERY), 3, 12);
		this.tube(bends, thickness, seed, isPointed);

		for (int branch = 1; branch <= branches; branch++) {
			int branchSeed = Mth.murmurHash3Mixer(seed + branch);
			int bend = 1 + Math.floorMod(branchSeed, bends - 1);
			float progress = progress(seed, bend, bends);
			float along = progress * this.length;
			float side = this.sway(seed, bend, progress, 1);
			float rise = this.sway(seed, bend, progress, 2);
			float endAlong = along + this.length * (0.3F + 0.15F * noise(branchSeed, 1));
			float endSide = side + this.length * 0.35F * noise(branchSeed, 2);
			float endRise = rise + this.length * 0.35F * noise(branchSeed, 3);

			if (this.aim(this.x(along, side, rise), this.y(along, side, rise), this.z(along, side, rise),
					this.x(endAlong, endSide, endRise), this.y(endAlong, endSide, endRise), this.z(endAlong, endSide, endRise))) {
				this.tube(3, thickness * 0.6F, branchSeed, true);
			}

			this.aim(x0, y0, z0, x1, y1, z1);
		}
	}

	private boolean aim(float x0, float y0, float z0, float x1, float y1, float z1) {
		float x = x1 - x0;
		float y = y1 - y0;
		float z = z1 - z0;
		float newLength = Mth.sqrt(x * x + y * y + z * z);

		if (newLength < 1.0E-3F) {
			return false;
		}

		this.startX = x0;
		this.startY = y0;
		this.startZ = z0;
		this.length = newLength;
		this.alongX = x / newLength;
		this.alongY = y / newLength;
		this.alongZ = z / newLength;
		// Any direction that is not nearly the same as that of the bolt gives a second one at right angles to it.
		boolean steep = Math.abs(this.alongY) > 0.9F;
		float upX = steep ? 1.0F : 0.0F;
		float upY = steep ? 0.0F : 1.0F;
		float crossX = upY * this.alongZ;
		float crossY = -upX * this.alongZ;
		float crossZ = upX * this.alongY - upY * this.alongX;
		float crossLength = Mth.sqrt(crossX * crossX + crossY * crossY + crossZ * crossZ);
		this.sideX = crossX / crossLength;
		this.sideY = crossY / crossLength;
		this.sideZ = crossZ / crossLength;
		this.riseX = this.alongY * this.sideZ - this.alongZ * this.sideY;
		this.riseY = this.alongZ * this.sideX - this.alongX * this.sideZ;
		this.riseZ = this.alongX * this.sideY - this.alongY * this.sideX;
		return true;
	}

	private void tube(int bends, float thickness, int seed, boolean isPointed) {
		for (int hull = 0; hull < HULL_SIZES.length; hull++) {
			float halfThickness = Math.min(thickness, this.length * MAX_THICKNESS) * HULL_SIZES[hull] * 0.5F;
			float along = 0.0F;
			float side = 0.0F;
			float rise = 0.0F;
			float half = halfThickness * 0.5F;

			for (int bend = 1; bend <= bends; bend++) {
				float progress = progress(seed, bend, bends);
				float nextAlong = progress * this.length;
				float nextSide = this.sway(seed, bend, progress, 1);
				float nextRise = this.sway(seed, bend, progress, 2);
				// It gets thinner towards its end, and ends in a point.
				float nextHalf = isPointed ? halfThickness * Math.min(1.0F, 3.0F * (1.0F - progress)) : halfThickness * 0.5F;

				for (int corner = 0; corner < 4; corner++) {
					int next = (corner + 1) % 4;
					this.vertex(along, side + CORNER_SIDE[corner] * half, rise + CORNER_RISE[corner] * half, HULL_COLORS[hull]);
					this.vertex(along, side + CORNER_SIDE[next] * half, rise + CORNER_RISE[next] * half, HULL_COLORS[hull]);
					this.vertex(nextAlong, nextSide + CORNER_SIDE[next] * nextHalf, nextRise + CORNER_RISE[next] * nextHalf, HULL_COLORS[hull]);
					this.vertex(nextAlong, nextSide + CORNER_SIDE[corner] * nextHalf, nextRise + CORNER_RISE[corner] * nextHalf, HULL_COLORS[hull]);
				}

				along = nextAlong;
				side = nextSide;
				rise = nextRise;
				half = nextHalf;
			}
		}
	}

	/** How far along the bolt a bend is, from 0 to 1. */
	private static float progress(int seed, int bend, int bends) {
		return bend == bends ? 1.0F : (bend + 0.35F * noise(seed, bend * 3)) / bends;
	}

	/** How far a bend is off the straight line, which the bolt only touches at its ends. */
	private float sway(int seed, int bend, float progress, int axis) {
		float room = Math.min(1.0F, 4.0F * Math.min(progress, 1.0F - progress));
		return Math.min(this.length * SWAY, MAX_SWAY) * room * noise(seed, bend * 3 + axis);
	}

	private void vertex(float along, float side, float rise, int color) {
		this.buffer.addVertex(this.pose, this.x(along, side, rise), this.y(along, side, rise), this.z(along, side, rise)).setColor(color);
	}

	private float x(float along, float side, float rise) {
		return this.startX + this.alongX * along + this.sideX * side + this.riseX * rise;
	}

	private float y(float along, float side, float rise) {
		return this.startY + this.alongY * along + this.sideY * side + this.riseY * rise;
	}

	private float z(float along, float side, float rise) {
		return this.startZ + this.alongZ * along + this.sideZ * side + this.riseZ * rise;
	}
}
