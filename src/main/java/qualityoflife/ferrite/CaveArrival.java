package qualityoflife.ferrite;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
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
		Vec3 other = null;

		for (BlockPos place : places) {
			Vec3 feet = isSolid(cave.model(), place) ? TeleportCommand.findGround(level, place) : null;

			if (feet == null) {
				continue;
			}

			Vec3 eyes = TeleportCommand.eyes(feet);

			if (TeleportCommand.isOpen(level, eyes, thing.add(eyes.subtract(thing).normalize()))) {
				other = feet;
				break;
			}

			other = other == null ? feet : other;
		}

		return other != null && TeleportCommand.stand(player, level, other, thing) ? Component.translatable(TeleportCommand.text(NAME, "success"), TeleportCommand.place(start)) : null;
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
