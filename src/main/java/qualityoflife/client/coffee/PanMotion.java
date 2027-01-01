package qualityoflife.client.coffee;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import qualityoflife.coffee.Scoop;

/**
 * Where a pan is while someone pans with it, in pixels of its model from where it is when they swirl it. In front of them is -z, and the water is at {@link #WATER}.
 *
 * @param dip how steeply it goes into the water
 * @param tilt towards them
 * @param roll to the side
 * @param show how near they hold it to have a look at what they found, from 0 to 1
 */
record PanMotion(float x, float y, float z, float dip, float tilt, float roll, float show) {
	/** How far the water is below the pan. */
	static final float WATER = -9.0F;
	/** It goes into the water a little further away. */
	static final float DIP_Z = -3.0F;
	private static final float ROUNDS = 3.5F;
	private static final float SWIRL_TICKS = Scoop.FIND_TICKS - Scoop.LIFT_TICKS;
	/** When the steps of {@link #sand} end, and the last of it falls through the net. */
	private static final float[] SAND_TICKS = {45.5F, 38.4F, 31.4F, 23.8F};
	private static final float SAND_FROM = 6.0F;

	/** One scoop, from 0 to {@link Scoop#TICKS}. */
	static PanMotion at(float ticks) {
		if (ticks < Scoop.DIP_TICKS) {
			float amount = Mth.smoothstep(ticks / Scoop.DIP_TICKS);
			return new PanMotion(0.0F, Mth.lerp(amount, 4.0F, -11.5F), DIP_Z * amount, 0.62F * amount, 0.06F * amount, 0.0F, 0.0F);
		}

		if (ticks < Scoop.LIFT_TICKS) {
			float amount = Mth.smoothstep((ticks - Scoop.DIP_TICKS) / (Scoop.LIFT_TICKS - Scoop.DIP_TICKS));
			return new PanMotion(0.0F, Mth.lerp(amount, -11.5F, 1.0F), DIP_Z * (1.0F - amount), 0.62F * (1.0F - amount), 0.06F, 0.0F, 0.0F);
		}

		if (ticks < Scoop.FIND_TICKS) {
			float part = (ticks - Scoop.LIFT_TICKS) / SWIRL_TICKS;
			float angle = part * ROUNDS * Mth.TWO_PI;
			float amount = Mth.smoothstep(Math.min(part * 6.0F, 1.0F)) * Mth.smoothstep(Math.min((1.0F - part) * 6.0F, 1.0F));
			float cos = Mth.cos(angle) * amount;
			float sin = Mth.sin(angle) * amount;
			return new PanMotion(1.5F * cos, 1.0F + 0.35F * Mth.sin(2.0F * angle) * amount, 1.5F * sin, 0.0F, 0.06F + 0.16F * sin, 0.18F * cos, 0.0F);
		}

		float amount = Mth.smoothstep(Math.min((ticks - Scoop.FIND_TICKS) / 5.0F, 1.0F));
		return new PanMotion(0.0F, 1.0F + 1.2F * amount, 2.0F * amount, 0.0F, 0.06F + 0.3F * amount, 0.0F, amount);
	}

	/** How much sand is in the pan, from 0 to 4. */
	static int sand(float ticks) {
		int sand = 0;

		while (sand < SAND_TICKS.length && ticks >= SAND_FROM && ticks < SAND_TICKS[sand]) {
			sand++;
		}

		return sand;
	}

	/** How far the last heap of sand has turned in the pan. */
	static float turn(float ticks) {
		return Mth.clamp((ticks - Scoop.LIFT_TICKS) / SWIRL_TICKS, 0.0F, 1.0F) * ROUNDS * Mth.PI;
	}

	PanMotion towards(PanMotion other, float amount) {
		return new PanMotion(Mth.lerp(amount, this.x, other.x), Mth.lerp(amount, this.y, other.y), Mth.lerp(amount, this.z, other.z), Mth.lerp(amount, this.dip, other.dip),
				Mth.lerp(amount, this.tilt, other.tilt), Mth.lerp(amount, this.roll, other.roll), Mth.lerp(amount, this.show, other.show));
	}

	/** Brings the pan to where it is. The left hand does everything the other way round. */
	Matrix4f matrix(float side) {
		return new Matrix4f().translate(side * this.x, this.y, this.z).rotateX(this.dip + this.tilt).rotateZ(side * this.roll);
	}
}
