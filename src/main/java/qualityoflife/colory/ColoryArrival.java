package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.TeleportCommand;

/** What "/teleport colory" does: one stands on the floor of the cave in front of it, and sees something for a while. */
final class ColoryArrival {
	/** From its middle, so 5 to 8 blocks from its wall. */
	private static final int NEAREST = 11;
	private static final int FURTHEST = 14;
	private static final double BEST = 12.5;
	private static final int ASIDE = 6;
	/** How much higher or lower the floor may be there. */
	private static final int MAX_STEP = 4;
	/** How far in front of its middle there is no more wall, and how high above the floor one looks. */
	private static final double FRONT = 7.0;
	private static final double HEIGHT = 2.0;
	private static final int SECONDS = 30;

	private ColoryArrival() {
	}

	static @Nullable Component arrive(ServerPlayer player, ServerLevel level, StructureStart start) {
		ColoryPiece colory = ColoryPiece.of(start);
		Vec3 middle = Vec3.atBottomCenterOf(colory.middle());
		Vec3 way = colory.way();
		Vec3 side = new Vec3(-way.z, 0.0, way.x);
		// Its middle and both of its sides, from in front of it, further down and further up.
		List<Vec3> parts = Stream.of(0.0, -2.0, 2.0, -4.0, 4.0).flatMap(aside -> Stream.of(0.5, HEIGHT, 3.5).map(up -> middle.add(way.scale(FRONT)).add(side.scale(aside)).add(0.0, up, 0.0))).toList();
		List<Vec3> places = new ArrayList<>();

		for (int deep = NEAREST; deep <= FURTHEST; deep++) {
			for (int aside = -ASIDE; aside <= ASIDE; aside++) {
				Vec3 feet = findFloor(level, BlockPos.containing(middle.add(way.scale(deep)).add(side.scale(aside))));

				if (feet != null) {
					places.add(feet);
				}
			}
		}

		// Rather not on the tip of a stalagmite.
		return places.stream().min(Comparator.<Vec3>comparingInt(feet -> feet.y == Math.floor(feet.y) ? 0 : 1).thenComparing(Comparator.comparingDouble(feet -> Math.abs(feet.subtract(middle).horizontalDistance() - BEST) + 0.3 * Math.abs(feet.subtract(middle).dot(side))
						+ parts.stream().filter(part -> !TeleportCommand.isOpen(level, TeleportCommand.eyes(feet), part)).count())))
				.filter(feet -> TeleportCommand.stand(player, level, feet, middle.add(0.0, HEIGHT, 0.0)))
				.map(feet -> {
					player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, SECONDS * 20, 0, false, false, true));
					return Component.translatable(TeleportCommand.text(Colory.NAME, "success"), TeleportCommand.place(start), SECONDS);
				}).orElse(null);
	}

	/** Where one can stand there, at about this height. */
	private static @Nullable Vec3 findFloor(ServerLevel level, BlockPos pos) {
		for (int up = MAX_STEP; up >= -MAX_STEP; up--) {
			Vec3 feet = TeleportCommand.findFooting(level, pos.above(up));

			if (feet != null) {
				return feet;
			}
		}

		return null;
	}
}
