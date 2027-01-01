package qualityoflife.coffee;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/**
 * How much has been taken out of the part of a river in one chunk, and when that was. It is saved with the chunk, and full ones have nothing to save.
 * Nothing counts while the river brings new sand: like a pan, it reads the clock when someone wants to know.
 */
public record RiverStretch(int taken, boolean empty, long clock, long time) {
	/** What is in a full one. */
	public static final int SCOOPS = 40;
	/** After this long the river has brought one more, so it is full again after a day. Whoever keeps taking some out stirs it up, so that nothing settles in between. */
	public static final int TICKS_PER_SCOOP = 600;
	/** When there are as many again in an empty one, people can go on. */
	public static final int ENOUGH = 10;

	private static final Codec<RiverStretch> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			ExtraCodecs.intRange(0, SCOOPS).fieldOf("taken").forGetter(RiverStretch::taken),
			Codec.BOOL.fieldOf("empty").forGetter(RiverStretch::empty),
			Codec.LONG.fieldOf("clock").forGetter(RiverStretch::clock),
			Codec.LONG.fieldOf("time").forGetter(RiverStretch::time)).apply(instance, RiverStretch::new));
	public static final AttachmentType<RiverStretch> ATTACHMENT = AttachmentRegistry.createPersistent(QualityOfLife.id("river_stretch"), CODEC);

	static void initialize() {
		// Only loads this class, so that the game knows what is saved with its chunks.
	}

	/** Whether nothing is left here, or not enough yet since nothing was left. */
	public static boolean isEmpty(ServerLevel level, BlockPos pos) {
		RiverStretch stretch = at(level, level.getChunkAt(pos));
		return stretch != null && stretch.empty;
	}

	/** Takes one scoop out. Returns whether there was one. */
	static boolean take(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		RiverStretch stretch = at(level, chunk);

		if (stretch != null && stretch.empty) {
			return false;
		}

		int taken = stretch == null ? 1 : stretch.taken + 1;
		chunk.setAttached(ATTACHMENT, new RiverStretch(taken, taken >= SCOOPS, level.getDefaultClockTime(), level.getGameTime()));
		return true;
	}

	/** How it is now, or null if it is full. */
	private static @Nullable RiverStretch at(ServerLevel level, LevelChunk chunk) {
		RiverStretch saved = chunk.getAttached(ATTACHMENT);

		if (saved == null) {
			return null;
		}

		// The clock jumps when people sleep and stands still when the days do. The time always goes on, so setting the clock back can't stop the river for longer than a day.
		long passed = Math.max(Math.max(level.getDefaultClockTime() - saved.clock, level.getGameTime() - saved.time), 0);
		int taken = (int) Math.max(saved.taken - passed / TICKS_PER_SCOOP, 0);

		if (taken == 0) {
			chunk.removeAttached(ATTACHMENT);
			return null;
		}

		return new RiverStretch(taken, saved.empty && taken > SCOOPS - ENOUGH, saved.clock, saved.time);
	}
}
