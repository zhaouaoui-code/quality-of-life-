package qualityoflife.gremlin;

import net.minecraft.world.level.block.SoundType;

/** There is one ore jock for each world that has ores. */
public enum JockType {
	OVERWORLD("ore_jock", SoundType.STONE),
	NETHER("nether_ore_jock", SoundType.NETHER_ORE);

	/** Name used in ids. */
	public final String id;
	public final SoundType sounds;

	JockType(String id, SoundType sounds) {
		this.id = id;
		this.sounds = sounds;
	}

	/** Like gremlins, those from the Overworld are made of deepslate further down. */
	public boolean canBeDeepslate() {
		return this == OVERWORLD;
	}
}
