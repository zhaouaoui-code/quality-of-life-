package qualityoflife.ferrite;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Whether ferrite caves know the land into which they dig their tunnels.
 *
 * @param both places that are caves for the plan and in the world
 * @param onlyPlan places that only the plan takes for caves
 * @param onlyWorld places that the plan takes for rock
 * @param wet places that the plan takes for air, and where there is water or lava
 */
public record LandCheck(int both, int onlyPlan, int onlyWorld, int wet) {
	private static final int STEP = 3;
	/** So near to the ground there may be trees and other things that are made later. */
	private static final int COVER = 8;

	/** In a world without ferrite caves. */
	public static LandCheck of(ServerLevel level, FerriteCaveStructure structure, BoundingBox box) {
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RandomState random = level.getChunkSource().randomState();
		FerriteCaveStructure.Land grove = structure.new Land(new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), level.getSeed(), ChunkPos.containing(box.getCenter()), level, biome -> true), null);
		int[] counts = new int[4];

		try (FerriteCaveStructure.Ground land = structure.new Ground(grove, box)) {
			for (int x = box.minX(); x <= box.maxX(); x += STEP) {
				for (int z = box.minZ(); z <= box.maxZ(); z += STEP) {
					byte[] column = land.column(x, z);

					for (int i = 0; i < column.length - COVER; i++) {
						BlockPos pos = new BlockPos(x, CaveLand.BOTTOM + i, z);
						BlockState state = level.getBlockState(pos);
						boolean isHole = state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();

						if (column[i] == CaveLand.AIR) {
							counts[isHole ? 0 : state.getFluidState().isEmpty() ? 1 : 3]++;
						} else if (isHole) {
							counts[2]++;
						}
					}
				}
			}
		}

		return new LandCheck(counts[0], counts[1], counts[2], counts[3]);
	}
}
