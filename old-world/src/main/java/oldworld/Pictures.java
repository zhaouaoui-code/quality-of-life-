package oldworld;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import javax.imageio.ImageIO;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Maps of old land and the new land around it, to see whether they fit together. Old land has a red line around it. */
final class Pictures {
	private static final int LINE = 0xFF2020;
	private static final int CAVE = 0x10101C;
	private static final int SKY = 0x9CC4F0;

	private Pictures() {
	}

	/** From above, like the maps of the game. */
	static void drawMap(ServerLevel level, Land.Place place, Set<ChunkPos> old, int around) {
		int minX = (place.minX() - around) * 16;
		int minZ = (place.minZ() - around) * 16;
		BufferedImage image = new BufferedImage((place.maxX() - place.minX() + 1 + 2 * around) * 16, (place.maxZ() - place.minZ() + 1 + 2 * around) * 16, BufferedImage.TYPE_INT_RGB);

		for (int x = 0; x < image.getWidth(); x++) {
			int last = 0;

			for (int z = 0; z < image.getHeight(); z++) {
				BlockPos top = new BlockPos(minX + x, level.getHeight(Heightmap.Types.WORLD_SURFACE, minX + x, minZ + z) - 1, minZ + z);
				double light = z == 0 || top.getY() == last ? 0.86 : top.getY() > last ? 1.0 : 0.7;
				last = top.getY();
				image.setRGB(x, z, isEdge(old, top.getX(), top.getZ()) ? LINE : shade(level, top, light));
			}
		}

		write(image, place.name() + "-map");
	}

	/** Cut through from west to east, as if the front half were taken away. */
	static void drawSlice(ServerLevel level, Land.Place place, Set<ChunkPos> old, int around, int z, int minY, int maxY) {
		int minX = (place.minX() - around) * 16;
		BufferedImage image = new BufferedImage((place.maxX() - place.minX() + 1 + 2 * around) * 16, maxY - minY + 1, BufferedImage.TYPE_INT_RGB);

		for (int x = 0; x < image.getWidth(); x++) {
			int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, minX + x, z);

			for (int y = minY; y <= maxY; y++) {
				BlockPos pos = new BlockPos(minX + x, y, z);
				boolean isLine = x % 16 == 0 && old.contains(ChunkPos.containing(pos)) != old.contains(ChunkPos.containing(pos.west()));
				int color = level.getBlockState(pos).isAir() ? y >= ground ? SKY : CAVE : shade(level, pos, 0.9);
				image.setRGB(x, maxY - y, isLine ? LINE : color);
			}
		}

		write(image, place.name() + "-slice");
	}

	private static boolean isEdge(Set<ChunkPos> old, int x, int z) {
		return old.contains(ChunkPos.containing(new BlockPos(x, 0, z))) && !(old.contains(ChunkPos.containing(new BlockPos(x - 1, 0, z))) && old.contains(ChunkPos.containing(new BlockPos(x + 1, 0, z)))
				&& old.contains(ChunkPos.containing(new BlockPos(x, 0, z - 1))) && old.contains(ChunkPos.containing(new BlockPos(x, 0, z + 1))));
	}

	private static int shade(ServerLevel level, BlockPos pos, double light) {
		BlockState state = level.getBlockState(pos);
		int color = state.getMapColor(level, pos).col;
		return (int) ((color >> 16 & 255) * light) << 16 | (int) ((color >> 8 & 255) * light) << 8 | (int) ((color & 255) * light);
	}

	private static void write(BufferedImage image, String name) {
		try {
			Path folder = Files.createDirectories(OldWorld.FILES.resolve("pictures"));
			ImageIO.write(image, "png", folder.resolve(name.replace('_', '-') + ".png").toFile());
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}
}
