package qualityoflife.ferrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.structure.StructureStart;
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
	/** So many parts of an opening are enough to see that it is one. */
	private static final int SAMPLES = 12;
	/** So far the way into an opening is without a roof. */
	private static final int LONGEST = 22;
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

	/** From where one sees most of the dark hole, without turning the head. */
	private static @Nullable Component standBesideOpening(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		List<Vec3> mouth = mouth(level, cave);
		BlockPos middle = mouth.isEmpty() ? cave.show() : BlockPos.containing(middle(mouth)).atY(cave.show().getY());
		double most = -Double.MAX_VALUE;
		Vec3 best = null;
		Vec3 target = Vec3.atBottomCenterOf(cave.show());

		for (BlockPos place : around(middle, FURTHEST).filter(pos -> pos.distSqr(middle) >= 9.0 && isSolid(cave.model(), pos)).toList()) {
			Vec3 feet = TeleportCommand.findGround(level, place);

			if (feet == null) {
				continue;
			}

			Vec3 eyes = TeleportCommand.eyes(feet);
			List<Vec3> visible = together(eyes, mouth.stream().filter(pos -> TeleportCommand.isOpen(level, eyes, pos) && isClear(level, eyes, pos)).toList());
			double good = Math.min(SAMPLES, visible.size()) - Math.abs(Math.sqrt(place.distSqr(middle)) - NEAR);

			if (good > most) {
				most = good;
				best = feet;
				target = visible.isEmpty() ? Vec3.atBottomCenterOf(middle) : middle(visible);
			}
		}

		return best == null ? null : stand(player, level, best, target, start);
	}

	private static Vec3 middle(List<Vec3> places) {
		return places.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / places.size());
	}

	/** Most of these places that one sees at once. */
	private static List<Vec3> together(Vec3 eyes, List<Vec3> places) {
		return places.stream().map(one -> places.stream().filter(other -> one.subtract(eyes).normalize().dot(other.subtract(eyes).normalize()) > VIEW).toList())
				.max(Comparator.comparingInt(List::size)).orElse(places);
	}

	/** Some of the places where the way into the cave goes below a roof. */
	private static List<Vec3> mouth(ServerLevel level, FerriteCavePiece cave) {
		List<Vec3> mouth = new ArrayList<>();

		for (BlockPos column : around(cave.show(), LONGEST).toList()) {
			for (int y = -LONGEST; y <= 2; y++) {
				BlockPos pos = column.above(y);

				// Not where only a wall leans over a bit.
				if (isBelowRoof(level, cave, pos) && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> cave.isHollow(pos.relative(side)) && !hasRoof(level, pos.relative(side))
						&& IntStream.rangeClosed(1, 4).allMatch(far -> isBelowRoof(level, cave, pos.relative(side, -far))))) {
					mouth.add(Vec3.atCenterOf(pos));
				}
			}
		}

		return IntStream.range(0, mouth.size()).filter(i -> i % (mouth.size() / (2 * SAMPLES) + 1) == 0).mapToObj(mouth::get).toList();
	}

	private static boolean isBelowRoof(ServerLevel level, FerriteCavePiece cave, BlockPos pos) {
		return cave.isHollow(pos) && hasRoof(level, pos);
	}

	/** A tree above it is none. */
	private static boolean hasRoof(ServerLevel level, BlockPos pos) {
		return IntStream.rangeClosed(1, FURTHEST).mapToObj(y -> level.getBlockState(pos.above(y))).anyMatch(state -> state.isSolidRender() && !state.is(BlockTags.LOGS));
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

			if (feet != null && TeleportCommand.stand(player, level, feet, widestView(level, TeleportCommand.eyes(feet)))) {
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
