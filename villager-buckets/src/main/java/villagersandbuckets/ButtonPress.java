package villagersandbuckets;

import net.minecraft.world.level.Level;

/**
 * While the button is held down, the game clicks again and again. Whoever lets go a little late would put a villager down right
 * after picking it up, or the other way round. So a press that moved a villager does nothing else. Only the client knows
 * how long a button is held, and what it doesn't send never happens.
 */
public final class ButtonPress {
	/** A second click this soon was not meant either: a double click, or a worn-out mouse. */
	private static final int DOUBLE_CLICK = 4;
	private static int pause;
	private static boolean released = true;

	private ButtonPress() {
	}

	/** Call this whenever a villager was moved, on both sides. */
	static void movedVillager(Level level) {
		if (level.isClientSide()) {
			pause = DOUBLE_CLICK;
			released = false;
		}
	}

	static boolean isUsedUp(Level level) {
		return level.isClientSide() && (pause > 0 || !released);
	}

	/** The client calls this every tick, before the clicks. */
	public static void tick(boolean down) {
		pause = Math.max(pause - 1, 0);
		released |= !down;
	}
}
