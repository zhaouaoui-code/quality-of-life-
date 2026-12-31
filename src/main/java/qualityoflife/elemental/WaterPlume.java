package qualityoflife.elemental;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * What one sees of the water of a wave ball that bursts: drops pop out of the middle in all directions, jets of water shoot out
 * between them, a fountain rises, and a fine mist flies as far as it hurts. Deep under water there is no fountain,
 * and nothing falls down before it gets out of the water. Every client makes up its own drops.
 */
public final class WaterPlume {
	/** In blocks per tick and tick. */
	private static final double GRAVITY = 0.05;
	/** How close to the middle a wall or the ground has to be for all drops to fly away from it, in blocks. */
	private static final double CLOSE = 0.6;
	/** For how many ticks a big plume can be seen at most. */
	private static final int LARGE_LIFE = 23;
	/** This far below the surface the fountain still gets out of the water, in blocks. */
	private static final double SHALLOW = 3.0;
	/** From where water gets onto a step right beside it. */
	private static final Vec3 STEP = new Vec3(0.0, 1.0, 0.0);
	/** How many drops one jet of water is made of. */
	private static final int JET_DROPS = 11;

	/** One drop. */
	public static final class Drop {
		/** Where it begins, seen from the middle. */
		private final Vec3 from;
		private final Vec3 way;
		/** How far it gets, in blocks. */
		private final float reach;
		private final float size;
		/** From which tick to which it can be seen. */
		private final float start;
		private float end;
		/** How white it is, from 0 to 1. */
		private final float foam;
		/** From when on it falls. Under water it doesn't, until it gets out of it. */
		private float falls;
		/** Whether it ends because it hits something. */
		private boolean lands;

		private Drop(Vec3 way, float reach, float size, float start, float life, float foam, boolean wet) {
			this(Vec3.ZERO, way, reach, size, start, life, foam, wet);
		}

		private Drop(Vec3 from, Vec3 way, float reach, float size, float start, float life, float foam, boolean wet) {
			this.from = from;
			this.way = way;
			this.reach = reach;
			this.size = size;
			this.start = start;
			this.end = start + life;
			this.falls = wet ? Float.MAX_VALUE : start;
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
			float far = (float) Math.pow(random.nextDouble(), 0.6);
			this.drops.add(new Drop(anywhere(random, wet), 0.5F * size.radius * (0.3F + 0.75F * far), bulk * (0.12F + 0.22F * random.nextFloat() + 0.14F * (1.0F - far)),
					0.0F, time * (12.0F + 9.0F * random.nextFloat()), random.nextFloat(), wet));
		}

		for (int jet = 0; jet < size.jets; jet++) {
			// Around the middle, some of them flat and some of them steep.
			double steep = (jet * 4 % size.jets + 0.5) / size.jets;
			double up = wet ? 1.8 * steep - 0.9 : 0.1 + 0.75 * steep;
			double turn = 2.0 * Math.PI * (jet + 0.5 * random.nextDouble()) / size.jets;
			double flat = Math.sqrt(1.0 - up * up);
			float reach = size.radius * (0.55F + 0.2F * random.nextFloat());

			for (int i = 0; i < JET_DROPS; i++) {
				// The first one is the fastest and the smallest.
				float far = (float) i / (JET_DROPS - 1);
				Vec3 way = new Vec3(flat * Math.cos(turn), up, flat * Math.sin(turn)).add(aside(random), aside(random), aside(random)).normalize();
				this.drops.add(new Drop(way, reach * (0.35F + 0.65F * far), bulk * (0.36F - 0.2F * far), time * 0.8F * (1.0F - far), time * (15.0F + 6.0F * far), 0.4F + 0.6F * far, wet));
			}
		}

		for (int i = 0; i < size.fountain && (!wet || isSurfaceNear(level, center)); i++) {
			double turn = 2.0 * Math.PI * random.nextDouble();
			float high = random.nextFloat();
			// It gets wider at the top.
			double aside = (0.06 + 0.18 * high * high) * Math.sqrt(random.nextDouble());
			this.drops.add(new Drop(new Vec3(aside * Math.cos(turn), 1.0, aside * Math.sin(turn)).normalize(), size.radius * (0.12F + 0.6F * high),
					bulk * (0.2F + 0.26F * random.nextFloat()), time * 3.0F * random.nextFloat(), time * (14.0F + 6.0F * random.nextFloat()), random.nextFloat(), wet));
		}

		for (int i = 0; i < size.mist; i++) {
			this.drops.add(new Drop(anywhere(random, wet), size.radius * (0.7F + 0.35F * random.nextFloat()), bulk * (0.07F + 0.07F * random.nextFloat()),
					0.0F, time * (13.0F + 7.0F * random.nextFloat()), 0.6F + 0.4F * random.nextFloat(), wet));
		}

		turnAway(level, center, random);
		this.drops.forEach(drop -> findEnd(level, center, drop));
	}

	/** Any direction, all of them equally often. In the air a little more of it goes up. */
	private static Vec3 anywhere(RandomSource random, boolean wet) {
		double up = 2.0 * random.nextDouble() - 1.0;
		double turn = 2.0 * Math.PI * random.nextDouble();
		double flat = Math.sqrt(1.0 - up * up);
		Vec3 way = new Vec3(flat * Math.cos(turn), up, flat * Math.sin(turn));
		return wet ? way : way.add(0.0, 0.22, 0.0).normalize();
	}

	/** Jets are not quite straight. */
	private static double aside(RandomSource random) {
		return 0.035 * (2.0 * random.nextDouble() - 1.0);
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
		float fall = Math.max(time - drop.falls, 0.0F);
		return drop.from.add(drop.way.scale(drop.reach * progress(time - drop.start, this.size))).subtract(0.0, 0.5 * GRAVITY * fall * fall, 0.0);
	}

	/** In blocks per tick. */
	public Vec3 motion(Drop drop, float time) {
		float left = Math.max(1.0F - (time - drop.start) / this.size.ticks, 0.0F);
		return drop.way.scale(2.0 * drop.reach * left / this.size.ticks).subtract(0.0, GRAVITY * Math.max(time - drop.falls, 0.0F), 0.0);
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

	/** Right at a wall or at the ground everything flies away from it. If the wall is only one block high, half of it gets over it instead. */
	private void turnAway(Level level, Vec3 center, RandomSource random) {
		boolean[] closed = new boolean[6];
		boolean[] high = new boolean[6];
		Vec3 above = center.add(STEP);
		boolean isFreeAbove = findWall(level, center, above) == null;

		for (Direction side : Direction.values()) {
			closed[side.ordinal()] = findWall(level, center, center.relative(side, CLOSE)) != null;
			high[side.ordinal()] = closed[side.ordinal()] && !(isFreeAbove && findWall(level, above, above.relative(side, CLOSE)) == null);
		}

		this.drops.replaceAll(drop -> {
			if (hits(drop.way, closed) && !hits(drop.way, high) && random.nextBoolean()) {
				return new Drop(STEP, new Vec3(drop.way.x, Math.abs(drop.way.y), drop.way.z), drop.reach, drop.size, drop.start, drop.end - drop.start, drop.foam, this.wet);
			}

			Vec3 way = new Vec3(turnAway(drop.way.x, closed[Direction.WEST.ordinal()], closed[Direction.EAST.ordinal()]),
					turnAway(drop.way.y, closed[Direction.DOWN.ordinal()], closed[Direction.UP.ordinal()]),
					turnAway(drop.way.z, closed[Direction.NORTH.ordinal()], closed[Direction.SOUTH.ordinal()]));
			return new Drop(way, drop.reach, drop.size, drop.start, drop.end - drop.start, drop.foam, this.wet);
		});
	}

	/** Whether something that flies this way gets to one of these walls. */
	private static boolean hits(Vec3 way, boolean[] walls) {
		return walls[(way.x < 0.0 ? Direction.WEST : Direction.EAST).ordinal()] || walls[(way.z < 0.0 ? Direction.NORTH : Direction.SOUTH).ordinal()];
	}

	private static double turnAway(double way, boolean closedBelow, boolean closedAbove) {
		if (closedBelow == closedAbove) {
			return way;
		}

		return closedBelow ? Math.abs(way) : -Math.abs(way);
	}

	/** It ends where it hits something, or falls into water. */
	private void findEnd(Level level, Vec3 center, Drop drop) {
		Vec3 before = center.add(drop.from);
		float time = drop.start;

		while (time < drop.end) {
			// It is fast in the beginning.
			float next = Math.min(time + (time - drop.start < 4.0F ? 1.0F : 2.0F), drop.end);
			Vec3 spot = center.add(position(drop, next));
			Vec3 wall = findWall(level, before, spot);

			if (wall != null) {
				land(drop, time + (next - time) * (float) (before.distanceTo(wall) / Math.max(before.distanceTo(spot), 1.0E-4)));
				return;
			}

			boolean inWater = isWater(level, BlockPos.containing(spot));

			if (drop.falls > next) {
				drop.falls = inWater ? drop.falls : next;
			} else if (inWater) {
				land(drop, next);
				return;
			}

			before = spot;
			time = next;
		}
	}

	private static void land(Drop drop, float time) {
		drop.end = time;
		drop.lands = true;
	}

	/** The first spot on this way where something is in the way, or null. Even glass panes and doors are. */
	private static @Nullable Vec3 findWall(Level level, Vec3 from, Vec3 to) {
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
	}

	/** Whether the water ends right above. */
	private static boolean isSurfaceNear(Level level, Vec3 center) {
		for (BlockPos pos = BlockPos.containing(center); pos.getY() <= center.y + SHALLOW; pos = pos.above()) {
			if (!isWater(level, pos)) {
				return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
			}
		}

		return false;
	}

	private static boolean isWater(Level level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER);
	}
}
