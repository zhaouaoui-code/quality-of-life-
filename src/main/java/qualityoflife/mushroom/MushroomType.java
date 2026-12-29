package qualityoflife.mushroom;

import java.util.Locale;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public enum MushroomType {
	BROWN(Blocks.BROWN_MUSHROOM),
	RED(Blocks.RED_MUSHROOM),
	WARPED(Blocks.WARPED_FUNGUS),
	CRIMSON(Blocks.CRIMSON_FUNGUS);

	public final Block block;

	MushroomType(Block block) {
		this.block = block;
	}

	/** Name used in ids, such as "brown" in "brown_spores". */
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
