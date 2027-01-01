package qualityoflife.test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.zip.DeflaterOutputStream;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import qualityoflife.ferrite.FerriteCavePiece;

/** Writes down what the land is like where a ferrite cave will be, so that caves for it can be tried out without the game. */
final class LandDump {
	private static final int SIDE = 12;
	private static final int BOTTOM = -32;
	private static final int TOP = 256;

	private LandDump() {
	}

	static void write(ServerLevel level, FerriteCavePiece cave, String name) {
		ChunkPos middle = ChunkPos.containing(cave.room());
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
			for (int i = 0; i < SIDE * SIDE; i++) {
				ChunkAccess chunk = level.getChunk(middle.x() - SIDE / 2 + i / SIDE, middle.z() - SIDE / 2 + i % SIDE, ChunkStatus.TERRAIN);
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
				out.write(new byte[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1});

				for (int column = 0; column < 256; column++) {
					int last = -1;
					int count = 0;

					for (int y = BOTTOM; y < TOP; y++) {
						int kind = kind(chunk.getBlockState(pos.set(chunk.getPos().getMinBlockX() + column % 16, y, chunk.getPos().getMinBlockZ() + column / 16)));

						if (kind == last && count < 31) {
							count++;
						} else {
							if (last >= 0) {
								out.write(last << 5 | count);
							}

							last = kind;
							count = 0;
						}
					}

					out.write(last << 5 | count);
				}
			}
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}

		String text = Base64.getEncoder().encodeToString(bytes.toByteArray());

		for (int i = 0; i < text.length(); i += 3000) {
			System.out.println("LAND " + name + "_" + middle.x() + "_" + middle.z() + " " + text.substring(i, Math.min(text.length(), i + 3000)));
		}
	}

	private static int kind(BlockState state) {
		if (state.isAir()) {
			return 0;
		}

		return state.getFluidState().is(FluidTags.WATER) ? 2 : state.getFluidState().is(FluidTags.LAVA) ? 3 : state.is(BlockTags.DIRT) || state.is(Blocks.GRASS_BLOCK) ? 4 : state.is(BlockTags.BASE_STONE_OVERWORLD) ? 1 : 5;
	}
}
