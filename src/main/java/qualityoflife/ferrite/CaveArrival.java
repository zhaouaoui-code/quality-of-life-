package qualityoflife.ferrite;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

	private CaveArrival() {
	}

	static @Nullable Component arrive(ServerPlayer player, ServerLevel level, StructureStart start) {
		FerriteCavePiece cave = FerriteCavePiece.of(start);
		return cave.look() == CaveLook.HIDDEN ? standAbove(player, level, cave, start) : standBeside(player, level, cave, start);
	}

	private static @Nullable Component standBeside(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		BlockPos show = cave.show();
		Vec3 inwards = Vec3.atLowerCornerOf(cave.room().atY(show.getY()).subtract(show)).normalize();
		boolean isOpening = cave.look() == CaveLook.OPENING;
		// The opening goes on for a bit before one sees that it is a cave.
		Vec3 thing = Vec3.atBottomCenterOf(show).add(isOpening ? inwards.scale(3.0) : new Vec3(0.0, 1.2, 0.0));
		double best = isOpening ? 7.0 : 6.0;
		// Preferably from where one looks into the opening.
		List<BlockPos> places = around(show, FURTHEST).filter(pos -> pos.distSqr(show) >= 9.0)
				.sorted(Comparator.comparingDouble(pos -> Math.abs(Math.sqrt(pos.distSqr(show)) - best) + (isOpening ? 3.0 * Vec3.atLowerCornerOf(pos.subtract(show)).normalize().dot(inwards) : 0.0))).toList();
		// Where high grass is in front of the eyes, and where a hill is.
		Vec3 inTheGrass = null;
		Vec3 behindTheHill = null;

		for (BlockPos place : places) {
			Vec3 feet = isSolid(cave.model(), place) ? TeleportCommand.findGround(level, place) : null;

			if (feet == null) {
				continue;
			}

			Vec3 eyes = TeleportCommand.eyes(feet);
			Vec3 front = thing.add(eyes.subtract(thing).normalize());
			boolean isOpen = TeleportCommand.isOpen(level, eyes, front);

			if (isOpen && isClear(level, eyes, front)) {
				return arrive(player, level, feet, thing, start);
			}

			inTheGrass = inTheGrass == null && isOpen ? feet : inTheGrass;
			behindTheHill = behindTheHill == null ? feet : behindTheHill;
		}

		return inTheGrass != null || behindTheHill != null ? arrive(player, level, inTheGrass != null ? inTheGrass : behindTheHill, thing, start) : null;
	}

	private static @Nullable Component arrive(ServerPlayer player, ServerLevel level, Vec3 feet, Vec3 thing, StructureStart start) {
		return TeleportCommand.stand(player, level, feet, thing) ? Component.translatable(TeleportCommand.text(NAME, "success"), TeleportCommand.place(start)) : null;
	}

	private static @Nullable Component standAbove(ServerPlayer player, ServerLevel level, FerriteCavePiece cave, StructureStart start) {
		for (BlockPos place : around(cave.show(), FURTHEST).sorted(Comparator.comparingDouble(pos -> pos.distSqr(cave.show()))).toList()) {
			int roof = cave.model().roof(place.getX(), place.getZ());
			Vec3 feet = roof > Integer.MIN_VALUE ? TeleportCommand.findGround(level, place) : null;

			if (feet != null && TeleportCommand.stand(player, level, feet, TeleportCommand.eyes(feet).add(Vec3.directionFromRotation(20.0F, player.getYRot())))) {
				return Component.translatable(TeleportCommand.text(NAME, "below"), TeleportCommand.place(start), (int) Math.floor(feet.y) - 1 - roof);
			}
		}

		return null;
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
