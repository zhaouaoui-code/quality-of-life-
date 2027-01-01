package qualityoflife.ferrite;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.TeleportCommand;

/** What "/teleport ferrite_cave" does: one stands in the grass beside the opening or the spike, or right above a cave that doesn't show. */
final class CaveArrival {
	static final String NAME = "ferrite_cave";
	private static final int FURTHEST = 14;
	private static final double NEAR = 6.5;
	/** So far around the place where somebody would walk in there are parts of an opening, and places from where one sees it. */
	private static final int WIDE = 22;
	private static final int HIGH = 8;
	/** How much higher or lower one may stand there. */
	private static final int STEEP = 16;
	/** From here one sees an opening best. */
	private static final double OVERLOOK = 8.0;
	/** So many parts of an opening are enough to find out from where one sees it. */
	private static final int SAMPLES = 32;
	/** In the ground there is a wall at most this far away to at least six of eight sides. On a slope there is none below it. */
	private static final int WALL = 8;
	private static final int WALLS = 6;
	/** More of it than this at once isn't better, and less than the other isn't enough. */
	private static final double PLENTY = 0.5;
	private static final double LEAST = 0.1;
	/** The cosine of how far to the side one sees something well. */
	private static final double VIEW = Math.cos(Math.toRadians(25.0));

	private CaveArrival() {
	}

	static @Nullable Component arrive(ServerPlayer player, ServerLevel level, StructureStart start) {
		FerriteCavePiece cave = FerriteCavePiece.of(start);

		return switch (cave.look()) {
			case OPENING -> standBesideOpening(player, level, cave, start);
			case SPIKE -> standBesideSpike(player, level, cave, start);
			case HIDDEN -> standAbove(player, level, cave, start);
		};
	}

	/**
	 * What somebody sees who arrives there.
	 *
	 * @param share of it that is the opening, where dark parts count twice
	 */
	private record View(Vec3 feet, Vec3 target, double share, double good) {
	}

	/** From where one sees the hole in the ground well, and the land around it. */
	private static @Nullable Component standBesideOpening(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		List<BlockPos> hole = around(cave.show(), WIDE).flatMap(column -> IntStream.rangeClosed(-WIDE, HIGH).mapToObj(column::above)).filter(pos -> isHole(level, cave, pos)).toList();
		List<Vec3> parts = IntStream.range(0, hole.size()).filter(i -> i % (hole.size() / SAMPLES + 1) == 0).mapToObj(i -> Vec3.atCenterOf(hole.get(i))).toList();
		View best = bestView(level, cave, parts, pos -> isSolid(cave.model(), pos));

		if (best == null || best.share < LEAST) {
			// In a steep slope there may only be room right in front of it.
			View inFront = bestView(level, cave, parts, pos -> true);
			best = inFront == null ? best : inFront;
		}

		return best == null ? standAbove(player, level, cave, start) : stand(player, level, best.feet, best.target, start);
	}

	private static @Nullable View bestView(ServerLevel level, FerriteCavePiece cave, List<Vec3> parts, Predicate<BlockPos> isAllowed) {
		return around(cave.show(), WIDE).filter(pos -> (pos.getX() + pos.getZ()) % 2 == 0).filter(isAllowed).map(pos -> TeleportCommand.findGround(level, pos, STEEP)).filter(Objects::nonNull)
				.map(feet -> view(level, cave, feet, parts)).filter(Objects::nonNull).max(Comparator.comparingDouble(View::good)).orElse(null);
	}

	/** Looks around from there at the parts of the hole that are in sight. Null if there are none. */
	private static @Nullable View view(ServerLevel level, FerriteCavePiece cave, Vec3 feet, List<Vec3> parts) {
		Vec3 eyes = TeleportCommand.eyes(feet);
		List<Vec3> visible = together(eyes, parts.stream().filter(part -> part.closerThan(eyes, WIDE) && TeleportCommand.isOpen(level, eyes, part)).toList());

		if (visible.isEmpty()) {
			return null;
		}

		Vec3 target = visible.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / visible.size());
		Vec3 ahead = target.subtract(eyes).normalize();
		Vec3 aside = ahead.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = aside.cross(ahead);
		int seen = 0;
		int hidden = 0;

		for (int i = 0; i < 45; i++) {
			Vec3 way = ahead.add(aside.scale(0.15 * (i % 9 - 4))).add(up.scale(0.18 * (i / 9 - 2))).normalize();
			BlockHitResult hit = level.clip(new ClipContext(eyes, eyes.add(way.scale(WIDE)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
			// Petals are in the hole themselves.
			BlockPos pos = cave.isHollow(hit.getBlockPos()) ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());

			if (hit.getType() == HitResult.Type.MISS) {
				continue;
			}

			if (cave.isHollow(pos) && (hasRoof(level, pos) || isInGround(level, pos))) {
				seen += hasRoof(level, pos) || level.getBlockState(hit.getBlockPos()).is(Ferrite.FERRITE) ? 2 : 1;
			} else if (hit.getLocation().closerThan(eyes, 3.0)) {
				hidden++;
			}
		}

		double share = seen / 45.0;
		return new View(feet, target, share, Math.min(PLENTY, share) - 0.5 * hidden / 45.0 - 0.02 * Math.abs(eyes.distanceTo(target) - OVERLOOK));
	}

	/** Most of these places that one sees at once. */
	private static List<Vec3> together(Vec3 eyes, List<Vec3> places) {
		return places.stream().map(one -> places.stream().filter(other -> one.subtract(eyes).normalize().dot(other.subtract(eyes).normalize()) > VIEW).toList())
				.max(Comparator.comparingInt(List::size)).orElse(places);
	}

	/** Where the ground is gone. What is open in the model also reaches into the air above the grass, and on uneven land that isn't a hole. */
	private static boolean isHole(ServerLevel level, FerriteCavePiece cave, BlockPos pos) {
		return cave.isHollow(pos) && !level.getBlockState(pos).isSolidRender() && isInGround(level, pos)
				&& (!hasRoof(level, pos) || sides(pos, 3).anyMatch(near -> !level.getBlockState(near).isSolidRender() && !hasRoof(level, near)));
	}

	private static boolean isInGround(ServerLevel level, BlockPos pos) {
		return IntStream.range(0, 8).filter(side -> IntStream.rangeClosed(1, WALL).anyMatch(far -> isLand(level, side(pos, side, far)))).count() >= WALLS;
	}

	private static Stream<BlockPos> sides(BlockPos pos, int far) {
		return IntStream.range(0, 8).mapToObj(side -> side(pos, side, far));
	}

	/** One of the eight places around it. */
	private static BlockPos side(BlockPos pos, int side, int far) {
		int place = side < 4 ? side : side + 1;
		return pos.offset((place / 3 - 1) * far, 0, (place % 3 - 1) * far);
	}

	private static boolean hasRoof(ServerLevel level, BlockPos pos) {
		return IntStream.rangeClosed(1, FURTHEST).anyMatch(y -> isLand(level, pos.above(y)));
	}

	/** Trees aren't land. */
	private static boolean isLand(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isSolidRender() && !state.is(BlockTags.LOGS);
	}

	private static @Nullable Component standBesideSpike(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		BlockPos show = cave.show();
		Vec3 spike = Vec3.atBottomCenterOf(show).add(0.0, 1.2, 0.0);
		// Where high grass is in front of the eyes, and where a hill is.
		Vec3 inTheGrass = null;
		Vec3 behindTheHill = null;

		for (BlockPos place : around(show, FURTHEST).filter(pos -> pos.distSqr(show) >= 9.0).sorted(Comparator.comparingDouble(pos -> Math.abs(Math.sqrt(pos.distSqr(show)) - NEAR))).toList()) {
			Vec3 feet = TeleportCommand.findGround(level, place);

			if (feet == null) {
				continue;
			}

			Vec3 eyes = TeleportCommand.eyes(feet);
			Vec3 front = spike.add(eyes.subtract(spike).normalize());
			boolean isOpen = TeleportCommand.isOpen(level, eyes, front);

			if (isOpen && isClear(level, eyes, front)) {
				return stand(player, level, feet, spike, start);
			}

			inTheGrass = inTheGrass == null && isOpen ? feet : inTheGrass;
			behindTheHill = behindTheHill == null ? feet : behindTheHill;
		}

		return behindTheHill == null ? null : stand(player, level, inTheGrass != null ? inTheGrass : behindTheHill, spike, start);
	}

	private static @Nullable Component stand(ServerPlayer player, ServerLevel level, Vec3 feet, Vec3 target, StructureStart start) {
		return TeleportCommand.stand(player, level, feet, target) ? Component.translatable(TeleportCommand.text(NAME, "success"), TeleportCommand.place(start)) : null;
	}

	private static @Nullable Component standAbove(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		for (BlockPos place : around(cave.show(), FURTHEST).sorted(Comparator.comparingDouble(pos -> pos.distSqr(cave.show()))).toList()) {
			int roof = cave.model().roof(place.getX(), place.getZ());
			Vec3 feet = roof > Integer.MIN_VALUE ? TeleportCommand.findGround(level, place) : null;

			if (feet != null && feet.y > roof + 1 && TeleportCommand.stand(player, level, feet, widestView(level, TeleportCommand.eyes(feet)))) {
				return Component.translatable(TeleportCommand.text(NAME, "below"), TeleportCommand.place(start), (int) Math.floor(feet.y) - 1 - roof);
			}
		}

		return null;
	}

	/** Not at the next step of a slope or a trunk. */
	private static Vec3 widestView(ServerLevel level, Vec3 eyes) {
		return IntStream.range(0, 16).mapToObj(turn -> eyes.add(Vec3.directionFromRotation(12.0F, turn * 22.5F).scale(FURTHEST)))
				.max(Comparator.comparingDouble(target -> level.clip(new ClipContext(eyes, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceToSqr(eyes))).orElseThrow();
	}

	private static Stream<BlockPos> around(BlockPos middle, int distance) {
		int side = 2 * distance + 1;
		return IntStream.range(0, side * side).mapToObj(i -> middle.offset(i % side - distance, 0, i / side - distance));
	}

	/** Whether no high grass hides what one looks at. */
	private static boolean isClear(ServerLevel level, Vec3 eyes, Vec3 front) {
		return level.clip(new ClipContext(eyes, eyes.lerp(front, 0.7), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}

	/** Not over the opening or right at its edge. */
	private static boolean isSolid(CaveModel model, BlockPos pos) {
		for (int i = 0; i < 9; i++) {
			if (model.isOpen(pos.getX() + i / 3 - 1, pos.getZ() + i % 3 - 1)) {
				return false;
			}
		}

		return true;
	}
}
