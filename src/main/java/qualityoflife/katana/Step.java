package qualityoflife.katana;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/** What a click of somebody with two katanas does. Each step follows the one before it, and after the last one it starts over. */
public enum Step {
	/** One big level swing that hits like any sword, and sweeps. */
	SWING(1, 8),
	/** Both katanas cut, one after the other. */
	TWO_CUTS(2, 9),
	/** And then the first one cuts once more. */
	THREE_CUTS(3, 10);

	public static final StreamCodec<ByteBuf, Step> STREAM_CODEC = ByteBufCodecs.idMapper(
			ByIdMap.continuous(Step::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Step::ordinal);

	private final int hits;
	private final SwingAnimation animation;

	/** @param ticks how long the arms move. Everyone gets to know how long a player swings, and can tell the steps apart by that. */
	Step(int hits, int ticks) {
		this.hits = hits;
		this.animation = new SwingAnimation(SwingAnimationType.WHACK, ticks);
	}

	public static @Nullable Step of(SwingAnimation animation) {
		for (Step step : values()) {
			if (step.animation.equals(animation)) {
				return step;
			}
		}

		return null;
	}

	/** How often the katanas hit. */
	public int hits() {
		return this.hits;
	}

	public SwingAnimation animation() {
		return this.animation;
	}

	public Step next() {
		return values()[(ordinal() + 1) % values().length];
	}
}
