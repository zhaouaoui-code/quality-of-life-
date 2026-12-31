package qualityoflife.elemental;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What one sees of the water of a wave ball that bursts: hundreds of drops fly in all directions, and a fountain shoots up in the
 * middle of them. Under water there is no fountain, and nothing falls down. Every client makes up its own drops.
 */
public final class WaterPlume {
	/** In blocks per tick and tick. */
	private static final double GRAVITY = 0.05;
	/** How close to the middle a wall or the ground has to be for all drops to fly away from it, in blocks. */
	private static final double CLOSE = 0.6;
	/** For how many ticks a big plume can be seen at most. */
	private static final int LARGE_LIFE = 28;

	/** One drop. */
	public static final class Drop {
		private final Vec3 way;
		/** How far it gets, in blocks. */
		private final float reach;
		private final float size;
		/** From which tick to which it can be seen. */
		private final float start;
		private float end;
		/** How white it is, from 0 to 1. */
		private final float foam;
		/** Whether it ends because it hits something. */
		private boolean lands;

		private Drop(Vec3 way, float reach, float size, float start, float life, float foam) {
			this.way = way;
			this.reach = reach;
			this.size = size;
			this.start = start;
			this.end = start + life;
			this.foam = foam;
		}
	}

	private final WaveSplash.Size size;
	private final boolean wet;
	private final List<Drop> drops = new ArrayList<>();

	WaterPlume(Level level, Vec3 center, WaveSplash.Size size, boolean wet, RandomSource random) {
		this.size = size;
		this.wet = wet;
		float big = size.radius / WaveSplash.Size.LARGE.radius;
		// Small plumes are made of smaller drops, but not that much smaller.
		float bulk = Mth.sqrt(big);
		float time = (float) size.ticks / WaveSplash.Size.LARGE.ticks;

		for (int i = 0; i < size.drops; i++) {
			// The same number everywhere on the sphere.
			double up = 2.0 * random.nextDouble() - 1.0;
			double turn = 2.0 * Math.PI * random.nextDouble();
			double flat = Math.sqrt(1.0 - up * up);
			Vec3 way = new Vec3(flat * Math.cos(turn), up, flat * Math.sin(turn));
			float far = (float) Math.pow(random.nextDouble(), 0.6);
			this.drops.add(new Drop(wet ? way : way.add(0.0, 0.22, 0.0).normalize(), size.radius * (0.3F + 0.75F * far), bulk * (0.14F + 0.3F * random.nextFloat() + 0.16F * (1.0F - far)),
					0.0F, time * (15.0F + 11.0F * random.nextFloat()), random.nextFloat()));
		}

		for (int i = 0; i < size.fountain && !wet; i++) {
			double turn = 2.0 * Math.PI * random.nextDouble();
			float high = random.nextFloat();
			// It gets wider at the top.
			double aside = (0.07 + 0.16 * high * high) * Math.sqrt(random.nextDouble());
			this.drops.add(new Drop(new Vec3(aside * Math.cos(turn), 1.0, aside * Math.sin(turn)).normalize(), big * (1.5F + 10.0F * high), bulk * (0.3F + 0.45F * random.nextFloat()),
					time * 4.0F * random.nextFloat(), time * (16.0F + 8.0F * random.nextFloat()), random.nextFloat()));
		}

		turnAway(level, center);
		this.drops.forEach(drop -> findEnd(level, center, drop));
	}

	/** For how many ticks one of this size can be seen. */
	static int life(WaveSplash.Size size) {
		return Mth.ceil((float) LARGE_LIFE * size.ticks / WaveSplash.Size.LARGE.ticks);
	}

	/** How much of its way something that bursts has gone, from 0 to 1. It is fast in the beginning. */
	static float progress(float ticks, WaveSplash.Size size) {
		float left = 1.0F - Mth.clamp(ticks / size.ticks, 0.0F, 1.0F);
		return 1.0F - left * left;
	}

	public List<Drop> drops() {
		return this.drops;
	}

	/** Whether this drop is in the air at this time, in ticks. */
	public boolean isVisible(Drop drop, float time) {
		return time > drop.start && time < drop.end;
	}

	/** How far this drop is from the middle. */
	public Vec3 position(Drop drop, float time) {
		float ticks = time - drop.start;
		return drop.way.scale(drop.reach * progress(ticks, this.size)).add(0.0, this.wet ? 0.0 : -0.5 * GRAVITY * ticks * ticks, 0.0);
	}

	/** In blocks per tick. */
	public Vec3 motion(Drop drop, float time) {
		float ticks = time - drop.start;
		float left = Math.max(1.0F - ticks / this.size.ticks, 0.0F);
		return drop.way.scale(2.0 * drop.reach * left / this.size.ticks).add(0.0, this.wet ? 0.0 : -GRAVITY * ticks, 0.0);
	}

	/** How wide this drop is, in blocks. It swells quickly, and dries up slowly. */
	public float width(Drop drop, float time) {
		float life = this.size.ticks / 12.0F;
		return drop.size * Math.min((time - drop.start) / (2.5F * life), 1.0F) * (drop.lands ? 1.0F : Math.min((drop.end - time) / (7.0F * life), 1.0F));
	}

	/** How white this drop is, from 0 to 1. All of it is white in the beginning, and more of it under water. */
	public float foam(Drop drop, float time) {
		float ticks = time - drop.start;
		return Mth.clamp(0.75F * Math.max(1.0F - ticks / (0.75F * this.size.ticks), 0.0F) + 0.35F * drop.foam + (this.wet ? 0.3F : 0.0F), 0.0F, 1.0F);
	}

	/** Whether this drop hit something in the last tick. */
	boolean landed(Drop drop, int tick) {
		return drop.lands && drop.end > tick - 1 && drop.end <= tick;
	}

	/** Right at a wall or at the ground everything flies away from it. */
	private void turnAway(Level level, Vec3 center) {
		boolean[] closed = new boolean[6];

		for (Direction side : Direction.values()) {
			closed[side.ordinal()] = isSolid(level, center.relative(side, CLOSE));
		}

		this.drops.replaceAll(drop -> {
			Vec3 way = new Vec3(turnAway(drop.way.x, closed[Direction.WEST.ordinal()], closed[Direction.EAST.ordinal()]),
					turnAway(drop.way.y, closed[Direction.DOWN.ordinal()], closed[Direction.UP.ordinal()]),
					turnAway(drop.way.z, closed[Direction.NORTH.ordinal()], closed[Direction.SOUTH.ordinal()]));
			return new Drop(way, drop.reach, drop.size, drop.start, drop.end - drop.start, drop.foam);
		});
	}

	private static double turnAway(double way, boolean closedBelow, boolean closedAbove) {
		if (closedBelow == closedAbove) {
			return way;
		}

		return closedBelow ? Math.abs(way) : -Math.abs(way);
	}

	/** It ends where it hits something, or falls into water. */
	private void findEnd(Level level, Vec3 center, Drop drop) {
		for (float time = drop.start + 0.5F; time < drop.end; time += 0.5F) {
			Vec3 spot = center.add(position(drop, time));

			if (isSolid(level, spot) || !this.wet && level.getFluidState(BlockPos.containing(spot)).is(FluidTags.WATER)) {
				drop.end = time;
				drop.lands = true;
				return;
			}
		}
	}

	private static boolean isSolid(Level level, Vec3 spot) {
		BlockPos pos = BlockPos.containing(spot);
		VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
		return !shape.isEmpty() && shape.bounds().move(pos).contains(spot);
	}
}
