package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Deposit;
import qualityoflife.coffee.PanItem;

/** Decides what is in the next blocks that someone sifts, so that nobody has to wait for an ingot. */
final class PanningLuck {
	/** Everyone who sifts asks this right before the dice fall. */
	private static volatile @Nullable Long seed;
	private static volatile boolean refuses;

	static {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
			if (!(player.getUseItem().getItem() instanceof PanItem)) {
				return true;
			}

			if (seed != null) {
				level.getRandom().setSeed(seed);
			}

			return !refuses;
		});
	}

	private PanningLuck() {
	}

	/** From now on there is exactly this in every block. */
	static void find(ServerLevel level, Deposit deposit, Deposit.Find... finds) {
		RandomSource random = level.getRandom();

		for (long next = 0; next < 1000000; next++) {
			random.setSeed(next);

			if (deposit.sift(random).equals(List.of(finds))) {
				seed = next;
				return;
			}
		}

		throw new IllegalArgumentException("There is never " + List.of(finds) + " in the ground of " + deposit);
	}

	/** Like a mod that protects land. */
	static void refuse(boolean refuse) {
		refuses = refuse;
	}

	static void end(ServerLevel level) {
		seed = null;
		refuses = false;
		level.getRandom().setSeed(System.nanoTime());
	}
}
