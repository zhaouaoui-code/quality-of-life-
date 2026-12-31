package qualityoflife.gremlin;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import qualityoflife.QualityOfLife;

/**
 * Finds the lights that someone placed. Where they are the place is explored, and gremlins don't appear there. The light of
 * nature, such as lava, glowing plants and the sun, doesn't matter. This remembers what it found, so it is only good for one moment.
 */
public final class PlacedLights {
	/** Lights that people make. */
	public static final TagKey<Block> AVOIDED = tag("gremlins_avoid");
	/** Lights of nature, unless someone placed them: see {@link #remember}. */
	public static final TagKey<Block> IGNORED = tag("gremlins_ignore");
	/** Of those that people make, the ones that are also found in structures. */
	public static final TagKey<Block> IGNORED_IN_STRUCTURES = tag("gremlins_ignore_in_structures");
	/** Of those that people make, the ones that grow in the Nether. */
	public static final TagKey<Block> IGNORED_IN_NETHER = tag("gremlins_ignore_in_the_nether");

	/** How far away from such a light they stay, also behind a wall. */
	public static final int DISTANCE = 16;
	/** Weaker lights than this, such as brown mushrooms, light nothing up. But of what people make every light counts, also a single candle. */
	public static final int WEAKEST = 4;

	/** Where someone placed a light that looks as if it was always there. Saved with each chunk. */
	private static final AttachmentType<List<BlockPos>> PLACED = AttachmentRegistry.createPersistent(QualityOfLife.id("placed_lights"), BlockPos.CODEC.listOf());

	private final ServerLevel level;
	private final Long2ObjectMap<List<Light>> sections = new Long2ObjectOpenHashMap<>();

	/** Those of other mods are not certain. They only count where they shine. */
	private record Light(BlockPos pos, boolean isCertain) {
	}

	public PlacedLights(ServerLevel level) {
		this.level = level;
	}

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, QualityOfLife.id(name));
	}

	/** Attachments have to be known before the first world is loaded. */
	static void initialize() {
	}

	/** Whether someone has placed a light around here. */
	public boolean areAround(BlockPos pos) {
		boolean isBright = this.level.getBrightness(LightLayer.BLOCK, pos) >= WEAKEST;

		for (int x = SectionPos.blockToSectionCoord(pos.getX() - DISTANCE); x <= SectionPos.blockToSectionCoord(pos.getX() + DISTANCE); x++) {
			for (int y = SectionPos.blockToSectionCoord(pos.getY() - DISTANCE); y <= SectionPos.blockToSectionCoord(pos.getY() + DISTANCE); y++) {
				for (int z = SectionPos.blockToSectionCoord(pos.getZ() - DISTANCE); z <= SectionPos.blockToSectionCoord(pos.getZ() + DISTANCE); z++) {
					for (Light light : in(x, y, z)) {
						if ((light.isCertain || isBright) && light.pos.distSqr(pos) <= DISTANCE * DISTANCE) {
							return true;
						}
					}
				}
			}
		}

		return false;
	}

	private List<Light> in(int x, int y, int z) {
		long key = SectionPos.asLong(x, y, z);
		List<Light> lights = this.sections.get(key);

		if (lights == null) {
			lights = find(x, y, z);
			this.sections.put(key, lights);
		}

		return lights;
	}

	private List<Light> find(int x, int y, int z) {
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(x, z);
		int index = this.level.getSectionIndexFromSectionY(y);

		if (chunk == null || index < 0 || index >= chunk.getSectionsCount()) {
			return List.of();
		}

		List<Light> lights = new ArrayList<>();

		for (BlockPos pos : chunk.getAttachedOrElse(PLACED, List.of())) {
			if (SectionPos.blockToSectionCoord(pos.getY()) == y && shinesAt(chunk, pos)) {
				lights.add(new Light(pos, true));
			}
		}

		LevelChunkSection section = chunk.getSection(index);

		// Asking whole sections first costs almost nothing.
		if (section.maybeHas(this::isSuspicious)) {
			BlockPos origin = SectionPos.of(x, y, z).origin();

			for (BlockPos inside : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
				BlockState state = section.getBlockState(inside.getX(), inside.getY(), inside.getZ());

				if (isSuspicious(state)) {
					BlockPos pos = origin.offset(inside);
					boolean isMade = isMadeByPeople(this.level, pos, state);

					if (isMade || !state.is(AVOIDED)) {
						lights.add(new Light(pos, isMade));
					}
				}
			}
		}

		return lights;
	}

	private static boolean shines(BlockState state) {
		int light = state.getLightEmission();
		return light >= WEAKEST || light > 0 && state.is(AVOIDED);
	}

	/** Whether what someone placed here shines now. Vines that they planted grow down, and any part of them may get glow berries. */
	private static boolean shinesAt(LevelChunk chunk, BlockPos pos) {
		if (!chunk.getBlockState(pos).is(BlockTags.CAVE_VINES)) {
			return shines(chunk.getBlockState(pos));
		}

		BlockPos.MutableBlockPos part = pos.mutable();

		while (chunk.getBlockState(part).is(BlockTags.CAVE_VINES)) {
			if (shines(chunk.getBlockState(part))) {
				return true;
			}

			part.move(Direction.DOWN);
		}

		return false;
	}

	/** Whether this is no light of nature. */
	private boolean isSuspicious(BlockState state) {
		return shines(state) && !state.is(IGNORED) && !growsInNether(this.level, state);
	}

	private static boolean growsInNether(ServerLevel level, BlockState state) {
		return level.dimension() == Level.NETHER && state.is(IGNORED_IN_NETHER);
	}

	/** Whether this is certainly a light that someone placed, even if nobody has seen it. */
	public static boolean isMadeByPeople(ServerLevel level, BlockPos pos, BlockState state) {
		return state.is(AVOIDED) && !growsInNether(level, state) && !belongsToStructure(level, pos, state);
	}

	/** Mineshafts have torches on their wooden supports, and ancient cities and trial chambers have lights of their own. */
	private static boolean belongsToStructure(ServerLevel level, BlockPos pos, BlockState state) {
		boolean isFoundThere = state.is(IGNORED_IN_STRUCTURES)
				|| state.is(Blocks.WALL_TORCH) && level.getBlockState(pos.relative(state.getValue(WallTorchBlock.FACING).getOpposite())).is(BlockTags.PLANKS);
		return isFoundThere && level.structureManager().getStructureWithPieceAt(pos, structure -> true).isValid();
	}

	/** Someone placed this. If it is a light that could also have been there before, only this knows that it was not. */
	public static void remember(Level level, BlockPos pos, BlockState state) {
		if (!(level instanceof ServerLevel serverLevel) || !canShine(state) || isMadeByPeople(serverLevel, pos, state)) {
			return;
		}

		LevelChunk chunk = serverLevel.getChunkAt(pos);
		List<BlockPos> placed = new ArrayList<>(chunk.getAttachedOrElse(PLACED, List.of()));
		// The others may be gone by now.
		placed.removeIf(other -> other.equals(pos) || !canShine(chunk.getBlockState(other)));
		placed.add(pos.immutable());
		chunk.setAttached(PLACED, List.copyOf(placed));
	}

	/** Candles and lamps may be lit later, and vines may get glow berries. */
	private static boolean canShine(BlockState state) {
		return shines(state) || state.is(AVOIDED) || state.is(BlockTags.CAVE_VINES);
	}
}
