package qualityoflife.mushroom;

import java.util.Locale;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public enum MushroomType {
	BROWN(Blocks.BROWN_MUSHROOM, 0xA8836A),
	RED(Blocks.RED_MUSHROOM, 0xD84840),
	WARPED(Blocks.WARPED_FUNGUS, 0x269C94),
	CRIMSON(Blocks.CRIMSON_FUNGUS, 0xB02C32);

	public final Block block;
	public final int sporeColor;

	MushroomType(Block block, int sporeColor) {
		this.block = block;
		this.sporeColor = sporeColor;
	}

	/** Name used in ids, such as "brown" in "brown_spore_ball". */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static @Nullable MushroomType of(BlockState state) {
		for (MushroomType type : values()) {
			if (state.is(type.block)) {
				return type;
			}
		}

		return null;
	}
}
