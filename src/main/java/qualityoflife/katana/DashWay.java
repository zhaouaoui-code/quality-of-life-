package qualityoflife.katana;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * How somebody moves while they dash: straight and level to where they looked when it began, up and down stairs, and off an edge
 * without falling. Solid blocks stop them. Their own client does this, as it does for every step that they make.
 */
public final class DashWay {
	/** For so long the blades cross, and the player walks or falls as before. */
	public static final int CROSS_TICKS = 2;
	/** How far they get in each tick after that, in blocks. */
	private static final double[] SPEEDS = {1.5, 1.4, 1.25, 1.1, 0.95, 0.8};
	public static final int TICKS = CROSS_TICKS + SPEEDS.length;
	/** All of it together. */
	public static final double LENGTH = 7.0;
	/** As much of it as there is in water or lava. */
	private static final double WADING = 0.5;

	/** The way goes in pieces, and the server hears about each. It tries every one of them again, and from corner to corner it would get stuck. */
	private static final double PIECE = 0.35;
	/** How much of a piece has to be left at a wall that they only brush. */
	private static final double LEAST = 0.5;
	/** How high they climb. Down they follow the same steps, and the next one can begin before they are all the way down. In the air they climb as much as everybody. */
	private static final float STEP = 1.0F;
	private static final double STEP_DOWN = 1.6;
	private static final float STEP_IN_THE_AIR = 0.6F;
	private static final double CLOSE = 0.01;
	/** In the air they go on like someone who jumped while they ran. */
	private static final double SPEED_IN_THE_AIR = 0.33;
	private static final double SPEED_ON_THE_GROUND = 0.12;

	/** Whom their client showed a cut at already. */
	public final Set<Entity> cut = new HashSet<>();
	private int ticks;
	private Vec3 direction = Vec3.ZERO;
	/** Whether there is ground that they follow. Who jumped first has none until they land somewhere. */
	private boolean follows;
	private boolean isOver;

	public boolean isOver() {
		return this.isOver;
	}

	public void end() {
		this.isOver = true;
	}

	public Vec3 direction() {
		return this.direction;
	}

	public boolean isRushing() {
		return this.ticks > CROSS_TICKS;
	}

	/** Whether the next tick is the first one in which they rush. */
	public boolean isCrossed() {
		return this.ticks == CROSS_TICKS;
	}

	/** How many blocks are left. */
	public double left() {
		double left = 0.0;

		for (int i = Math.max(this.ticks - CROSS_TICKS, 0); i < SPEEDS.length; i++) {
			left += SPEEDS[i];
		}

		return left;
	}

	/** How high a step can be that they climb. */
	public float step(float normally) {
		return !isRushing() ? normally : this.follows ? STEP : STEP_IN_THE_AIR;
	}

	/**
	 * Called in each tick instead of whatever else would move them.
	 *
	 * @param afterPiece called after each piece of the way but the last one
	 * @return false as long as the blades only cross, and the player moves as always
	 */
	public boolean move(Player player, Runnable afterPiece) {
		if (++this.ticks <= CROSS_TICKS) {
			return false;
		}

		if (this.ticks == CROSS_TICKS + 1) {
			this.direction = Vec3.directionFromRotation(0.0F, player.getYRot());
			this.follows = player.onGround();
		}

		double length = SPEEDS[this.ticks - CROSS_TICKS - 1] * (player.isInWater() || player.isInLava() ? WADING : 1.0);
		int pieces = Mth.ceil(length / PIECE);
		boolean goesOn = true;

		for (int i = 0; i < pieces && goesOn; i++) {
			if (i > 0) {
				afterPiece.run();
			}

			goesOn = move(player, this.direction.scale(length / pieces));
		}

		this.isOver = !goesOn || this.ticks >= TICKS;
		player.setDeltaMovement(!this.isOver ? this.direction.scale(length) : !goesOn ? Vec3.ZERO : this.direction.scale(player.onGround() ? SPEED_ON_THE_GROUND : SPEED_IN_THE_AIR));
		return true;
	}

	/** Returns whether they can go on. */
	private boolean move(Player player, Vec3 piece) {
		Vec3 before = player.position();

		// Nobody knows what is there.
		if (!player.level().getChunkSource().hasChunk(SectionPos.blockToSectionCoord(before.x + piece.x), SectionPos.blockToSectionCoord(before.z + piece.z))) {
			return false;
		}

		// Or they would climb nothing.
		player.setOnGround(true);
		player.move(MoverType.SELF, piece);
		player.setOnGround(false);
		Vec3 moved = player.position().subtract(before);
		this.follows |= moved.y > 0.0;
		double length = piece.length();

		if (this.follows) {
			double down = -Entity.collideBoundingBox(player, new Vec3(0.0, -STEP_DOWN - CLOSE, 0.0), player.getBoundingBox(), player.level(), List.of()).y;

			// No steeper than stairs, or they would fall into every little hole.
			if (down <= STEP_DOWN) {
				player.move(MoverType.SELF, new Vec3(0.0, -Math.min(down + CLOSE, length), 0.0));
			}
		}

		return moved.horizontalDistance() >= LEAST * length && !Dash.isHeld(player);
	}
}
