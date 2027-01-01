package qualityoflife.coffee;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** How long coffee has dried in the sun. */
public enum Roast {
	BERRY(0),
	LIGHT(3),
	MID(6),
	DARK(9);

	/** How long the sun shines on one day. */
	public static final int TICKS_OF_SUN_PER_DAY = 12000;
	/** Nothing changes after this. */
	static final int LONGEST = DARK.sun();

	/** How many days of sun it needs. */
	public final int days;

	Roast(int days) {
		this.days = days;
	}

	/** How many ticks of sun it needs. */
	public int sun() {
		return this.days * TICKS_OF_SUN_PER_DAY;
	}

	/** What a berry is after this much sun. */
	public static Roast after(int sun) {
		return values()[Mth.clamp(sun / LIGHT.sun(), 0, DARK.ordinal())];
	}

	/** Or null if it is not coffee that can be in a pan. */
	static @Nullable Roast of(ItemStack stack) {
		for (Roast roast : values()) {
			if (stack.is(Coffee.BEANS.get(roast))) {
				return roast;
			}
		}

		return null;
	}
}
