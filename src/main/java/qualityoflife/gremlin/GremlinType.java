package qualityoflife.gremlin;

import java.util.Locale;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.SoundType;

/** The ores that come alive. */
public enum GremlinType {
	COAL(Home.CAVES, 8, 1, SoundType.STONE, 0, 0, 0, 10, 740, 2180, 2920, 2580, 960),
	COPPER(Home.CAVES, 8, 1, SoundType.STONE, 0, 0, 10, 570, 1550, 2650, 2750, 1630, 460),
	IRON(Home.CAVES, 10, 1, SoundType.STONE, 400, 730, 980, 1610, 2730, 2470, 1150, 230, 230),
	GOLD(Home.CAVES, 8, 2, SoundType.STONE, 580, 540, 1060, 820, 400, 120, 0, 0, 0),
	REDSTONE(Home.CAVES, 8, 2, SoundType.STONE, 2230, 1230, 570, 560, 470, 0, 0, 0, 0),
	LAPIS(Home.CAVES, 8, 2, SoundType.STONE, 280, 280, 490, 720, 670, 410, 210, 110, 0),
	/** Its ore is only under mountains. There it lives, and very few on top. {@link GremlinHome} says how often. */
	EMERALD(Home.CAVES, 10, 4, SoundType.STONE),
	/** Only a 25th of the real amount. Caves are full of gremlins, but this one should still be hard to find. */
	DIAMOND(Home.CAVES, 12, 4, SoundType.STONE, 40, 40, 32, 18, 4, 0, 0, 0, 0),
	/** Lives somewhere else than the others. */
	AMETHYST(Home.GEODE, 8, 2, SoundType.AMETHYST),
	/** Lives nowhere else, and not many of them there. {@link GremlinHome} says how many. */
	PUREST_IRON(Home.FERRITE_CAVE, 12, 3, SoundType.STONE),
	NETHER_GOLD(Home.NETHER, 8, 2, SoundType.NETHER_GOLD_ORE, 0, 0, 0, 0, 930, 930, 1000, 1000, 1000),
	NETHER_QUARTZ(Home.NETHER, 8, 2, SoundType.NETHER_ORE, 0, 0, 0, 0, 2810, 2810, 2900, 2900, 2900),
	/** An eighth of the real amount. It should be something very special. */
	ANCIENT_DEBRIS(Home.NETHER, 20, 5, SoundType.ANCIENT_DEBRIS, 0, 0, 0, 0, 10, 10, 1, 1, 1);

	/** Where they live. */
	public enum Home {
		CAVES, FERRITE_CAVE, GEODE, NETHER
	}

	private static final int LOWEST = -64;
	private static final int BAND = 16;

	public final Home home;
	public final double health;
	public final int experience;
	public final SoundType sounds;
	/** How much of the ore a new world has in 144 chunks, for every 16 blocks of height from -64 up. The last number also counts above that. */
	private final int[] amounts;

	GremlinType(Home home, double health, int experience, SoundType sounds, int... amounts) {
		this.home = home;
		this.health = health;
		this.experience = experience;
		this.sounds = sounds;
		this.amounts = amounts;
	}

	/** Name used in ids, such as "copper" in "copper_gremlin". */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Those from the Overworld are made of deepslate further down. */
	public boolean canBeDeepslate() {
		return this.home == Home.CAVES;
	}

	/** They are as rare as their ore is at this height. */
	public int amountAt(int y) {
		return this.amounts.length == 0 ? 0 : this.amounts[Mth.clamp(Math.floorDiv(y - LOWEST, BAND), 0, this.amounts.length - 1)];
	}
}
