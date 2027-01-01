package qualityoflife.coffee;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The gold, iron and ferrite dust that lies in a pan, and how many pieces there are of each. It is a part of the item and goes into the block
 * when someone places it. A pan without metal doesn't have this at all, or it would not stack with new ones.
 */
public record PanMetal(Map<Metal, Integer> pieces) {
	/** Of each kind. */
	public static final int MOST = 64;
	/** For each place, whether its piece comes first, second or later. The first lies in the middle, where nothing hides it from whoever holds the pan. */
	private static final int[] TURNS = {1, 7, 3, 5, 0, 6, 4, 8, 2};

	public static final Codec<PanMetal> CODEC = ExtraCodecs.nonEmptyMap(Codec.unboundedMap(Metal.CODEC, ExtraCodecs.intRange(1, MOST))).xmap(PanMetal::new, PanMetal::pieces);
	public static final StreamCodec<ByteBuf, PanMetal> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	public PanMetal {
		Map<Metal, Integer> sorted = new EnumMap<>(Metal.class);
		sorted.putAll(pieces);
		pieces = Collections.unmodifiableMap(sorted);
	}

	/** Returns how many of them still fit into the pan. */
	static int room(ItemStack pan, Metal metal) {
		PanMetal before = pan.get(Coffee.PAN_METAL);
		return before == null ? MOST : MOST - before.pieces.getOrDefault(metal, 0);
	}

	static void add(ItemStack pan, Metal metal, int count) {
		PanMetal before = pan.get(Coffee.PAN_METAL);
		Map<Metal, Integer> pieces = new EnumMap<>(Metal.class);

		if (before != null) {
			pieces.putAll(before.pieces);
		}

		pieces.merge(metal, count, Integer::sum);
		pan.set(Coffee.PAN_METAL, new PanMetal(pieces));
	}

	List<ItemStack> stacks() {
		return this.pieces.entrySet().stream().map(entry -> new ItemStack(entry.getKey().item, entry.getValue())).toList();
	}

	/** What is to be seen in one of the places, or null. If there is more than fits, there is still at least one of each kind. */
	public @Nullable Metal shown(int place) {
		int spare = PanBlockEntity.PLACES - this.pieces.size();
		int next = 0;

		for (Map.Entry<Metal, Integer> entry : this.pieces.entrySet()) {
			int more = Math.min(entry.getValue() - 1, spare);
			spare -= more;
			next += 1 + more;

			if (TURNS[place] < next) {
				return entry.getKey();
			}
		}

		return null;
	}
}
