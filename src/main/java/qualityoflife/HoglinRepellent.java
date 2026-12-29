package qualityoflife;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/** Lets a warped fungus in a player's offhand count as a hoglin repellent, like a placed one. */
public final class HoglinRepellent {
	// The same search area vanilla uses for warped fungus blocks.
	private static final int HORIZONTAL_RANGE = 8;
	private static final int VERTICAL_RANGE = 4;

	private HoglinRepellent() {
	}

	/** Returns whichever is closer to the hoglin: the repellent block, or a player holding a fungus. */
	public static Optional<BlockPos> closest(ServerLevel level, Hoglin hoglin, Optional<BlockPos> block) {
		BlockPos origin = hoglin.blockPosition();
		BlockPos closest = block.orElse(null);

		for (Player player : level.players()) {
			BlockPos pos = player.blockPosition();

			if (isRepelling(player) && isInRange(origin, pos)
					&& (closest == null || pos.distSqr(origin) < closest.distSqr(origin))) {
				closest = pos;
			}
		}

		return Optional.ofNullable(closest);
	}

	private static boolean isRepelling(Player player) {
		return player.isAlive() && !player.isSpectator() && player.getOffhandItem().is(Items.WARPED_FUNGUS);
	}

	private static boolean isInRange(BlockPos origin, BlockPos pos) {
		return Math.abs(pos.getX() - origin.getX()) <= HORIZONTAL_RANGE
				&& Math.abs(pos.getZ() - origin.getZ()) <= HORIZONTAL_RANGE
				&& Math.abs(pos.getY() - origin.getY()) <= VERTICAL_RANGE;
	}
}
