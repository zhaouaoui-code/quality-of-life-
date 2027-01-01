package qualityoflife.client.katana;

import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import qualityoflife.katana.Step;

/**
 * How the katanas and the arms move in each {@link Step}. Everything is made for the right hand, and the left one does it as in a
 * mirror. X points to the right, Y up and Z back. The time is in ticks since the click.
 */
final class KatanaMoves {
	/** How long a katana stays where a stroke ended. */
	private static final float HOLD = 0.4F;
	/** The longest that a hand takes until it can strike. */
	private static final float RAISE = 2.2F;
	/** How far below the straight way a hand comes back, so that it isn't in the middle of the view. */
	private static final float DIP = 0.45F;
	/** Before it strikes again, a hand goes around the place where the other one strikes. */
	private static final Vector3f AROUND = new Vector3f(1.15F, -0.65F, -0.5F);

	private static final Stroke SWING = new Stroke(1.0F, 3.8F, 0.0F, 2.0F,
			new Turn(-5.0F, 125.0F), new Path(1.1F, -0.2F, -0.5F, 0.15F, -0.2F, -0.85F, -1.15F, -0.22F, -0.45F),
			new Turn(-10.0F, 175.0F), new Path(1.0F, -0.05F, 0.25F, 0.3F, -0.05F, -1.4F, -1.0F, -0.05F, -0.35F));
	private static final Move MAIN_SWING = new Move(8.0F, SWING);
	private static final Move FIRST_OF_TWO = new Move(7.0F, cut(0.8F));
	private static final Move SECOND_OF_TWO = new Move(9.0F, cut(3.8F));
	private static final Move FIRST_OF_THREE = new Move(9.8F, cut(0.8F), lastCut(6.6F));
	private static final Move SECOND_OF_THREE = new Move(8.4F, cut(3.8F));

	/** When the body of the fighter is turned how far, in degrees. Forwards with the main hand is less than 0. */
	private static final float[][] SWING_TURNS = {{0.0F, 0.0F}, {1.0F, 32.0F}, {3.8F, -38.0F}, {8.0F, 0.0F}};
	private static final float[][] CUT_TURNS = {{0.0F, 0.0F}, {0.8F, 10.0F}, {2.3F, -8.0F}, {3.8F, -10.0F}, {5.3F, 8.0F}, {8.5F, 0.0F}};

	/**
	 * Where a hand is.
	 *
	 * @param weight from 0 for where it always is to 1 for the rest of this
	 * @param blade turns something that lies to the right with its point, which is up, and its edge, which is back, into the katana
	 * @param hilt where the player sees the hilt, in blocks from their eyes
	 * @param arm where the arm points, for others
	 */
	record Hand(float weight, Quaternionf blade, Vector3f hilt, Vector3f arm) {
		private Hand mirrored() {
			return new Hand(this.weight, new Quaternionf(this.blade.x, -this.blade.y, -this.blade.z, this.blade.w),
					new Vector3f(-this.hilt.x, this.hilt.y, this.hilt.z), new Vector3f(-this.arm.x, this.arm.y, this.arm.z));
		}
	}

	private record Path(Vector3f from, Vector3f over, Vector3f to) {
		private Path(float fromX, float fromY, float fromZ, float overX, float overY, float overZ, float toX, float toY, float toZ) {
			this(new Vector3f(fromX, fromY, fromZ), new Vector3f(overX, overY, overZ), new Vector3f(toX, toY, toZ));
		}

		private Vector3f at(float progress) {
			float rest = 1.0F - progress;
			return new Vector3f(this.from).mul(rest * rest).add(new Vector3f(this.over).mul(2.0F * progress * rest)).add(new Vector3f(this.to).mul(progress * progress));
		}
	}

	/** Where the blade points, in degrees: 0 is back to where the stroke comes from, 90 ahead, and 180 to where it goes. */
	private record Turn(float from, float to) {
	}

	/**
	 * One straight way of a blade, from the right to the left.
	 *
	 * @param steepness how steep it goes down, in degrees
	 * @param lag how much later than the hand the blade turns in the view of the player
	 * @param nearTurn for the player, whose arms are too short to be seen
	 * @param farTurn for others
	 */
	private record Stroke(float start, float end, float steepness, float lag, Turn nearTurn, Path hilt, Turn farTurn, Path arm) {
		private Hand at(float progress, boolean isNear) {
			float angle = (isNear ? Mth.lerp((float) Math.pow(progress, this.lag), this.nearTurn.from, this.nearTurn.to) : Mth.lerp(progress, this.farTurn.from, this.farTurn.to)) * Mth.DEG_TO_RAD;
			Vector3f way = new Vector3f(-Mth.cos(this.steepness * Mth.DEG_TO_RAD), -Mth.sin(this.steepness * Mth.DEG_TO_RAD), 0.0F);
			Vector3f ahead = new Vector3f(0.0F, 0.0F, -1.0F);
			Vector3f point = new Vector3f(way).mul(-Mth.cos(angle)).add(new Vector3f(ahead).mul(Mth.sin(angle)));
			Vector3f edge = new Vector3f(way).mul(Mth.sin(angle)).add(new Vector3f(ahead).mul(Mth.cos(angle)));
			Quaternionf blade = new Quaternionf().setFromNormalized(new Matrix3f(point.cross(edge, new Vector3f()), point, edge));
			return new Hand(1.0F, blade, this.hilt.at(progress), this.arm.at(progress).normalize());
		}
	}

	/** What one hand does, and when it is back. */
	private record Move(float end, Stroke... strokes) {
		private @Nullable Hand at(float time, boolean isNear) {
			if (time <= 0.0F || time >= this.end) {
				return null;
			}

			Hand last = null;
			float since = 0.0F;

			for (Stroke stroke : this.strokes) {
				if (time < stroke.start) {
					Hand start = stroke.at(0.0F, isNear);

					if (last == null) {
						return new Hand(smooth(1.0F + (time - stroke.start) / Math.min(stroke.start, RAISE)), start.blade, start.hilt, start.arm);
					}

					float progress = smooth((time - since) / (stroke.start - since));
					return new Hand(1.0F, last.blade.slerp(start.blade, progress), new Path(last.hilt, AROUND, start.hilt).at(progress),
							last.arm.lerp(start.arm, progress).normalize());
				}

				if (time < stroke.end) {
					return stroke.at(strike((time - stroke.start) / (stroke.end - stroke.start)), isNear);
				}

				last = stroke.at(1.0F, isNear);
				since = stroke.end + HOLD;
			}

			float progress = smooth((time - since) / (this.end - since));
			return new Hand(1.0F - progress, last.blade, last.hilt.sub(0.0F, DIP * Mth.sin(progress * Mth.PI), 0.0F), last.arm);
		}
	}

	private KatanaMoves() {
	}

	/** From high outside to low inside. */
	private static Stroke cut(float start) {
		return new Stroke(start, start + 1.5F, 55.0F, 1.3F,
				new Turn(-12.0F, 125.0F), new Path(0.62F, 0.4F, -0.55F, 0.3F, -0.05F, -1.05F, -0.42F, -0.72F, -0.55F),
				new Turn(-15.0F, 150.0F), new Path(0.45F, 0.75F, 0.1F, 0.35F, 0.15F, -1.0F, -0.55F, -0.55F, -0.75F));
	}

	/** Through the middle of the others, and almost straight down. */
	private static Stroke lastCut(float start) {
		return new Stroke(start, start + 1.4F, 84.0F, 1.3F,
				new Turn(-12.0F, 125.0F), new Path(0.16F, 0.45F, -0.55F, 0.1F, 0.1F, -1.1F, 0.02F, -0.8F, -0.55F),
				new Turn(-20.0F, 150.0F), new Path(-0.05F, 1.0F, -0.05F, -0.1F, 0.25F, -1.0F, -0.3F, -0.6F, -0.75F));
	}

	/**
	 * @param isNear whether the player sees it, and not others
	 * @return null if the hand is where it always is
	 */
	static @Nullable Hand find(Step step, float time, boolean isMain, boolean isRight, boolean isNear) {
		Move move = switch (step) {
			case SWING -> isMain ? MAIN_SWING : null;
			case TWO_CUTS -> isMain ? FIRST_OF_TWO : SECOND_OF_TWO;
			case THREE_CUTS -> isMain ? FIRST_OF_THREE : SECOND_OF_THREE;
		};
		Hand hand = move == null ? null : move.at(time, isNear);
		return hand == null || isRight ? hand : hand.mirrored();
	}

	/** How far the body of a fighter with their main hand on the right is turned, in radians. */
	static float turn(Step step, float time) {
		float[][] turns = step == Step.SWING ? SWING_TURNS : CUT_TURNS;

		for (int i = 1; i < turns.length; i++) {
			if (time < turns[i][0]) {
				return Mth.DEG_TO_RAD * Mth.lerp(smooth((time - turns[i - 1][0]) / (turns[i][0] - turns[i - 1][0])), turns[i - 1][1], turns[i][1]);
			}
		}

		return 0.0F;
	}

	private static float smooth(float progress) {
		float clamped = Mth.clamp(progress, 0.0F, 1.0F);
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}

	/** Fast from the beginning. */
	private static float strike(float progress) {
		return 0.5F * (1.0F - (float) Math.pow(1.0F - progress, 1.6)) + 0.5F * smooth(progress);
	}
}
