package qualityoflife.lightning;

import net.minecraft.util.StringRepresentable;

/** What a copper wire does at one of its four sides. */
public enum WireSide implements StringRepresentable {
	NONE("none"),
	/** Runs to the edge of the block. */
	SIDE("side"),
	/** Runs to the edge and climbs the block next to it, to the wire on top of that one. */
	UP("up"),
	/** Runs on into the next block, to something thin in the middle of it. */
	FAR("far");

	private final String name;

	WireSide(String name) {
		this.name = name;
	}

	public boolean isConnected() {
		return this != NONE;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
