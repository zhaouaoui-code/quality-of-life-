package qualityoflife.katana;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * How somebody moves while they dash: straight and level to where they looked when it began, up and down stairs, and off an edge
 * without falling. Solid blocks stop them. Their own client does this, as it does for every step that they make. The server does the
 * same in the same way, because it only hears where they are at the end of a tick, and can't tell how they got there otherwise.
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

	/** The way goes in pieces, or they would bump into the stairs that they climb. */
	private static final double PIECE = 0.35;
	/** How much of a piece has to be left at a wall that they only brush. */
	private static final double LEAST = 0.5;
	/** How high they climb. Down they follow the same steps, and the next one can begin before they are all the way down. */
	private static final float STEP = 1.0F;
	private static final float STEP_IN_THE_AIR = 0.6F;
	private static final double STEP_DOWN = 1.6;
	private static final double CLOSE = 0.01;
	/** Nobody is further than this from where the dash brought them, in blocks, unless something else took them away. */
	private static final double NEAR = 0.5;
	/** In the air they go on like someone who jumped while they ran. */
	private static final double SPEED_IN_THE_AIR = 0.33;
	private static final double SPEED_ON_THE_GROUND = 0.12;

	/** Whom their client showed a cut at already. */
	public final Set<Entity> cut = new HashSet<>();
	private int crossed;
	private int ticks;
	/** Where they rush, or null as long as the blades cross. */
	private @Nullable Vec3 direction;
	/** Whether there is ground that they follow. Who jumped first has none until they land somewhere. */
	private boolean follows;
	/** How high the next piece can climb. */
	private float step;
	/** Where the last tick brought them. */
	private Vec3 place = Vec3.ZERO;
	private boolean isOver;

	public boolean isOver() {
		return this.isOver;
	}

	public void end() {
		this.isOver = true;
	}

	public boolean isRushing() {
		return this.direction != null;
	}

	/** Called in each tick as long as they don't rush. Returns whether the blades have crossed, and they can. */
	public boolean cross() {
		return ++this.crossed > CROSS_TICKS;
	}

	/** Called when they rush off. */
	public void start(Player player, float yaw) {
		this.direction = Vec3.directionFromRotation(0.0F, yaw);
		this.follows = player.onGround();
		this.place = player.position();
	}

	/** Whether they are where the dash brought them. */
	public boolean hasCarried(Player player) {
		return this.place.closerThan(player.position(), NEAR);
	}

	/** The rest of the way, but not more blocks of it than this. */
	public Vec3 ahead(double most) {
		double left = 0.0;

		for (int i = this.ticks; i < SPEEDS.length && !this.isOver; i++) {
			left += SPEEDS[i];
		}

		return this.direction.scale(Math.min(left, most));
	}

	/** How fast they are after the last tick, in blocks per tick. */
	public Vec3 speed(Player player) {
		return this.direction.scale(!this.isOver ? SPEEDS[this.ticks - 1] : this.ticks < SPEEDS.length ? 0.0 : player.onGround() ? SPEED_ON_THE_GROUND : SPEED_IN_THE_AIR);
	}

	/** How high a step can be that they climb. */
	public float step(float normally) {
		return isRushing() ? this.step : normally;
	}

	/** Called in each tick in which they rush, instead of whatever else would move them. */
	public void move(Player player) {
		double length = SPEEDS[this.ticks++] * (isWading(player) ? WADING : 1.0);
		int pieces = Mth.ceil(length / PIECE);

		for (int i = 0; i < pieces && !this.isOver; i++) {
			this.isOver = !move(player, this.direction.scale(length / pieces)) || i == pieces - 1 && this.ticks == SPEEDS.length;
		}

		this.place = player.position();
	}

	/** The game finds out about this only once in a tick, and the server not always in the same one. */
	private static boolean isWading(Player player) {
		AABB box = player.getBoundingBox().deflate(1.0E-3);
		return BlockPos.betweenClosedStream(box).anyMatch(pos -> pos.getY() + player.level().getFluidState(pos).getHeight(player.level(), pos) > box.minY
				&& !player.level().getFluidState(pos).isEmpty());
	}

	/** Returns whether they can go on. */
	private boolean move(Player player, Vec3 piece) {
		Vec3 before = player.position();

		// Nobody knows what is there.
		if (!player.level().getChunkSource().hasChunk(SectionPos.blockToSectionCoord(before.x + piece.x), SectionPos.blockToSectionCoord(before.z + piece.z))) {
			return false;
		}

		// The jump and the step together would carry them over it.
		this.step = this.follows ? STEP : isAtFence(player, piece) ? 0.0F : STEP_IN_THE_AIR;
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

	/** Whether the next piece leads to a fence, a wall or a gate, all of which are higher than their block. */
	private static boolean isAtFence(Player player, Vec3 piece) {
		AABB box = player.getBoundingBox().expandTowards(piece.x, -STEP_IN_THE_AIR, piece.z);
		return BlockPos.betweenClosedStream(box).anyMatch(pos -> {
			VoxelShape shape = player.level().getBlockState(pos).getCollisionShape(player.level(), pos);
			return shape.max(Direction.Axis.Y) > 1.0 && shape.bounds().move(pos).intersects(box);
		});
	}
}
