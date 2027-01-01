package qualityoflife.ferrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** A whole cave. Each chunk only changes itself, and finds everything that it needs to know in here. */
public class FerriteCavePiece extends StructurePiece {
	/** So far around it there are no springs of lava. */
	private static final int SURROUNDINGS = 20;
	/** What hangs together with fewer blocks than this hangs in the air. */
	private static final int LOOSE = 16;
	/** Further down than this it is no longer the dirt below the grass. */
	private static final int TOPSOIL = 6;
	/** Of geodes and of the rooms with a spawner. If they belong to a chunk that was finished earlier, they may reach into this one already. */
	private static final Set<Block> BUILT = Set.of(Blocks.SPAWNER, Blocks.CHEST, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.SMOOTH_BASALT, Blocks.CALCITE, Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST);
	/** What lush caves and pale gardens of chunks that were finished earlier have laid on the ground of this one, with plants on it. */
	private static final Set<Block> GROWN = Set.of(Blocks.MOSS_BLOCK, Blocks.PALE_MOSS_BLOCK, Blocks.ROOTED_DIRT);
	/** From anywhere in them one of their walls or the floor is nearer than this. */
	private static final int BUILT_SIZE = 4;

	private final CaveModel model;
	private final CaveLook look;
	/** Of the opening, of the spike or of the middle of the biggest room, and how high the ground is there before the cave is made. */
	private final BlockPos show;
	/** On the floor of the biggest room. */
	private final BlockPos room;
	private final int[] spike;
	private final int[] ores;
	private final boolean isPale;

	FerriteCavePiece(CavePlan plan, long seed, int ground) {
		this(plan.model(seed), plan.look(), new BlockPos(plan.showX(), ground, plan.showZ()), new BlockPos(plan.start()[0], plan.start()[1], plan.start()[2]), plan.spike(), plan.ores(), plan.grove() == CaveGrove.PALE);
	}

	private FerriteCavePiece(CaveModel model, CaveLook look, BlockPos show, BlockPos room, int[] spike, int[] ores, boolean isPale) {
		super(Ferrite.CAVE_PIECE, 0, new BoundingBox(model.minX - SURROUNDINGS, model.minY - SURROUNDINGS, model.minZ - SURROUNDINGS,
				model.minX + model.sizeX + SURROUNDINGS, model.minY + model.sizeY + SURROUNDINGS, model.minZ + model.sizeZ + SURROUNDINGS));
		this.model = model;
		this.look = look;
		this.show = show;
		this.room = room;
		this.spike = spike;
		this.ores = ores;
		this.isPale = isPale;
	}

	FerriteCavePiece(CompoundTag tag) {
		super(Ferrite.CAVE_PIECE, tag);
		int[] box = tag.getIntArray("Box").orElseThrow();
		model = new CaveModel(tag.getLongOr("Seed", 0L), box[0], box[1], box[2], box[3], box[4], box[5], tag.getByteArray("Blocks").orElseThrow());
		look = CaveLook.valueOf(tag.getStringOr("Look", CaveLook.HIDDEN.name()));
		show = tag.read("Show", BlockPos.CODEC).orElseThrow();
		room = tag.read("Room", BlockPos.CODEC).orElseThrow();
		spike = tag.getIntArray("Spike").orElseThrow();
		ores = tag.getIntArray("Ores").orElseThrow();
		isPale = tag.getBooleanOr("Pale", false);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putLong("Seed", model.seed);
		tag.putIntArray("Box", new int[] {model.minX, model.minY, model.minZ, model.sizeX, model.sizeY, model.sizeZ});
		tag.putByteArray("Blocks", model.packed());
		tag.putString("Look", look.name());
		tag.store("Show", BlockPos.CODEC, show);
		tag.store("Room", BlockPos.CODEC, room);
		tag.putIntArray("Spike", spike);
		tag.putIntArray("Ores", ores);
		tag.putBoolean("Pale", isPale);
	}

	public static FerriteCavePiece of(StructureStart start) {
		return (FerriteCavePiece) start.getPieces().getFirst();
	}

	CaveModel model() {
		return model;
	}

	/** Without the land around it. */
	public BoundingBox cave() {
		return new BoundingBox(model.minX, model.minY, model.minZ, model.minX + model.sizeX - 1, model.minY + model.sizeY - 1, model.minZ + model.sizeZ - 1);
	}

	/** Whether the cave itself is here, and not the rock around it or another cave. */
	public boolean isHollow(BlockPos pos) {
		return CaveModel.isHollow(model.at(pos.getX(), pos.getY(), pos.getZ()));
	}

	public CaveLook look() {
		return look;
	}

	public BlockPos show() {
		return show;
	}

	public BlockPos room() {
		return room;
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos origin) {
		ChunkAccess chunk = level.getChunk(chunkPos.x(), chunkPos.z());
		byte[] kinds = new byte[model.sizeY];
		List<BlockPos> gone = new ArrayList<>();
		List<BoundingBox> tunnels = structures.startsForStructure(chunkPos.x(), chunkPos.z(), other -> !(other instanceof FerriteCaveStructure)).stream()
				.flatMap(start -> start.getPieces().stream()).map(StructurePiece::getBoundingBox).filter(other -> other.intersects(box)).toList();

		for (int x = Math.max(box.minX(), model.minX - CaveModel.MARGIN); x <= Math.min(box.maxX(), model.minX + model.sizeX + CaveModel.MARGIN); x++) {
			for (int z = Math.max(box.minZ(), model.minZ - CaveModel.MARGIN); z <= Math.min(box.maxZ(), model.minZ + model.sizeZ + CaveModel.MARGIN); z++) {
				model.column(x, z, kinds);
				new Column(level, chunk, x, z, kinds, gone, tunnels).make();
			}
		}

		dropLoose(level, chunk, gone);
		dropHanging(level, gone);
	}

	/** Takes away what grew on the rock or the earth that is gone, such as dripstone that reached over from another chunk. */
	private static void dropHanging(WorldGenLevel level, List<BlockPos> gone) {
		ArrayDeque<BlockPos> holes = new ArrayDeque<>(gone);

		while (!holes.isEmpty()) {
			BlockPos hole = holes.poll();

			for (Direction direction : Direction.values()) {
				BlockPos pos = hole.relative(direction);
				BlockState state = level.getBlockState(pos);

				if (!state.isAir() && !state.isSolidRender() && !state.canSurvive(level, pos)) {
					level.setBlock(pos, state.getFluidState().isEmpty() ? CAVE_AIR : state.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS);
					holes.add(pos);
				}
			}
		}
	}

	/**
	 * Takes away small rocks that are left between this cave and others, and that nothing holds.
	 *
	 * @param gone all places where there is air now and was none before, and those where rock took the place of earth
	 */
	private void dropLoose(WorldGenLevel level, ChunkAccess chunk, List<BlockPos> gone) {
		Set<BlockPos> known = new HashSet<>();

		for (BlockPos hole : List.copyOf(gone)) {
			for (Direction direction : Direction.values()) {
				BlockPos start = hole.relative(direction);

				if (!isInside(chunk, start) || known.contains(start) || !isOwnRock(chunk, start)) {
					continue;
				}

				Set<BlockPos> rock = new HashSet<>(Set.of(start));
				ArrayDeque<BlockPos> waiting = new ArrayDeque<>(rock);
				boolean isLoose = true;

				while (isLoose && !waiting.isEmpty()) {
					BlockPos pos = waiting.poll();
					isLoose = isOwnRock(chunk, pos);

					for (Direction side : Direction.values()) {
						BlockPos next = pos.relative(side);

						if (!isInside(chunk, next)) {
							// Nobody knows yet what is in the next chunk.
							isLoose = false;
						} else if (!rock.contains(next) && chunk.getBlockState(next).isSolidRender()) {
							rock.add(next);
							waiting.add(next);
							isLoose &= rock.size() < LOOSE && !known.contains(next);
						}
					}
				}

				if (isLoose) {
					rock.forEach(pos -> level.setBlock(pos, CAVE_AIR, Block.UPDATE_CLIENTS));
					gone.addAll(rock);
				} else {
					known.addAll(rock);
				}
			}
		}
	}

	private boolean isOwnRock(ChunkAccess chunk, BlockPos pos) {
		return chunk.getBlockState(pos).is(Ferrite.FERRITE) || CaveModel.isPatch(model.at(pos.getX(), pos.getY(), pos.getZ()));
	}

	/** An ore of the kind that the nearest vein has. */
	private BlockState ore(BlockPos pos) {
		CaveOre ore = CaveOre.COAL;
		double nearest = Double.MAX_VALUE;

		for (int i = 0; i < ores.length; i += 4) {
			double distance = pos.distToLowCornerSqr(ores[i], ores[i + 1], ores[i + 2]);

			if (distance < nearest) {
				nearest = distance;
				ore = CaveOre.values()[ores[i + 3]];
			}
		}

		boolean isDeep = pos.getY() < 0;
		return (switch (ore) {
			case COAL -> isDeep ? Blocks.DEEPSLATE_COAL_ORE : Blocks.COAL_ORE;
			case COPPER -> isDeep ? Blocks.DEEPSLATE_COPPER_ORE : Blocks.COPPER_ORE;
			case IRON -> isDeep ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE;
			case GOLD -> isDeep ? Blocks.DEEPSLATE_GOLD_ORE : Blocks.GOLD_ORE;
			case REDSTONE -> isDeep ? Blocks.DEEPSLATE_REDSTONE_ORE : Blocks.REDSTONE_ORE;
			case LAPIS -> isDeep ? Blocks.DEEPSLATE_LAPIS_ORE : Blocks.LAPIS_ORE;
			case DIAMOND -> isDeep ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.DIAMOND_ORE;
			case EMERALD -> isDeep ? Blocks.DEEPSLATE_EMERALD_ORE : Blocks.EMERALD_ORE;
		}).defaultBlockState();
	}

	/** In pale gardens no green moss is on it. */
	private BlockState cobblestone(BlockPos pos, byte kind) {
		return (pos.getY() < 0 ? Blocks.COBBLED_DEEPSLATE : kind == CaveModel.MOSSY_COBBLE && !isPale ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
	}

	private static boolean isInside(ChunkAccess chunk, BlockPos pos) {
		return pos.getX() >> 4 == chunk.getPos().x() && pos.getZ() >> 4 == chunk.getPos().z();
	}

	/** What the land is made of before anything stands on it. */
	private static boolean isLand(BlockState state) {
		return isRock(state) || state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.PACKED_ICE);
	}

	private static boolean isRock(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.GRAVEL) || state.is(BlockTags.SAND) || state.is(BlockTags.TERRACOTTA)
				|| state.is(Blocks.SANDSTONE) || state.is(ConventionalBlockTags.ORES) || state.is(Blocks.RAW_IRON_BLOCK) || state.is(Blocks.RAW_COPPER_BLOCK);
	}

	/** One column of one chunk. */
	private final class Column {
		private final WorldGenLevel level;
		private final ChunkAccess chunk;
		private final byte[] kinds;
		/** Where there is something else now, so that what stood or hung there has lost its hold. */
		private final List<BlockPos> gone;
		/** Of mineshafts and the like, which are made after this. */
		private final List<BoundingBox> tunnels;
		private final BlockPos.MutableBlockPos pos;
		/** The highest block of the land, without trees and the like. */
		private final int ground;
		/** Under water and under a tree of another chunk the cave never comes up to the ground. */
		private final boolean isFree;

		private Column(WorldGenLevel level, ChunkAccess chunk, int x, int z, byte[] kinds, List<BlockPos> gone, List<BoundingBox> tunnels) {
			this.level = level;
			this.chunk = chunk;
			this.kinds = kinds;
			this.gone = gone;
			this.tunnels = tunnels;
			// The game only keeps the other one once a chunk is done, as for the place command.
			pos = new BlockPos.MutableBlockPos(x, chunk.getHeight(chunk instanceof ProtoChunk ? Heightmap.Types.WORLD_SURFACE_WG : Heightmap.Types.WORLD_SURFACE, x, z), z);

			while (pos.getY() > chunk.getMinY() && !isLand(chunk.getBlockState(pos))) {
				pos.move(Direction.DOWN);
			}

			ground = pos.getY();
			BlockState above = chunk.getBlockState(pos.move(Direction.UP));
			isFree = above.getFluidState().isEmpty() && !above.is(BlockTags.LOGS);
		}

		private byte kind(int y) {
			byte kind = y < model.minY || y >= model.minY + model.sizeY ? CaveModel.LAND : kinds[y - model.minY];
			return kind == CaveModel.OPEN && !isFree ? CaveModel.AIR : kind;
		}

		private void set(BlockState state) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
		}

		private void replace(BlockState old, BlockState state) {
			set(state);

			if (!old.isAir() && (isRock(old) ? !state.isSolidRender() : !(old.getBlock() instanceof LiquidBlock))) {
				gone.add(pos.immutable());
			}
		}

		private void make() {
			int highest = model.minY + model.sizeY - 1;

			while (highest >= model.minY && kind(highest) != CaveModel.OPEN) {
				highest--;
			}

			// A roof that is this thin is gone as well.
			boolean isOpen = highest >= model.minY && ground - highest <= CaveModel.THIN;

			for (int y = Math.max(chunk.getMinY() + 1, model.minY - CaveModel.MARGIN); y <= Math.min(ground, model.minY + model.sizeY + CaveModel.MARGIN); y++) {
				pos.setY(y);
				BlockState state = chunk.getBlockState(pos);
				byte kind = isOpen && y > highest ? CaveModel.OPEN : kind(y);

				if (kind == CaveModel.LAND) {
					keep(state);
				} else if (isLand(state) || state.isAir() || !state.getFluidState().isEmpty()) {
					change(state, kind);
				}
			}

			if (isOpen) {
				tidy();
			}

			if (isPale) {
				keepTreesBack();
			}

			raiseSpike();
		}

		/** What lies around the cave. */
		private void keep(BlockState state) {
			if (!state.getFluidState().isEmpty()) {
				if (model.isBesideCave(pos.getX(), pos.getY(), pos.getZ())) {
					replace(state, Ferrite.FERRITE.defaultBlockState());
				}
			} else if (pos.getY() <= ground - CaveModel.THIN && (isRock(state) || state.is(BlockTags.SUBSTRATE_OVERWORLD) && !GROWN.contains(state.getBlock()) && pos.getY() < ground - TOPSOIL)
					&& (model.isFerrite(pos.getX(), pos.getY(), pos.getZ()) || model.isEnclosed(pos.getX(), pos.getY(), pos.getZ()))) {
				replace(state, Ferrite.FERRITE.defaultBlockState());
			}
		}

		private void change(BlockState state, byte kind) {
			if (state.isAir() && (kind == CaveModel.WATER || kind == CaveModel.ROCK) && isBuilt()) {
				return;
			}

			boolean isSolid = isLand(state);
			double grain = model.grain(pos.getX(), pos.getY(), pos.getZ());

			switch (kind) {
				case CaveModel.AIR, CaveModel.OPEN -> {
					if (!state.isAir() && (kind == CaveModel.OPEN || pos.getY() < ground - CaveModel.THIN)) {
						set(CAVE_AIR);
						gone.add(pos.immutable());
					}
				}
				case CaveModel.WATER -> replace(state, Blocks.WATER.defaultBlockState());
				case CaveModel.ROCK -> replace(state, Ferrite.FERRITE.defaultBlockState());
				case CaveModel.PETALS -> {
					BlockState below = chunk.getBlockState(pos.below());
					replace(state, below.is(Blocks.PALE_MOSS_BLOCK) ? Blocks.PALE_MOSS_CARPET.defaultBlockState() : below.is(Blocks.MOSS_BLOCK)
							? Blocks.PINK_PETALS.defaultBlockState().setValue(FlowerBedBlock.AMOUNT, 1 + (int) (grain * 4)).setValue(FlowerBedBlock.FACING, Direction.from2DDataValue((int) (grain * 64))) : CAVE_AIR);
				}
				case CaveModel.VINE -> {
					boolean isLowest = kind(pos.getY() - 1) != CaveModel.VINE;
					// The roof comes after it, so whether there is one is only known by now if the land has a hole there.
					int top = pos.getY();

					while (kind(top) == CaveModel.VINE) {
						top++;
					}

					BlockPos roof = pos.atY(top);
					boolean hangs = isLand(chunk.getBlockState(roof)) && tunnels.stream().noneMatch(tunnel -> tunnel.isInside(roof));
					BlockState vine = isLowest ? Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVinesBlock.AGE, 20 + (int) (grain * 6)) : Blocks.CAVE_VINES_PLANT.defaultBlockState();
					replace(state, hangs ? vine.setValue(CaveVines.BERRIES, isLowest || grain < 0.5) : CAVE_AIR);
				}
				default -> {
					if (!state.getFluidState().isEmpty()) {
						replace(state, Ferrite.FERRITE.defaultBlockState());
					} else if (isSolid && !GROWN.contains(state.getBlock()) && (kind != CaveModel.MOSS || pos.getY() < ground)) {
						replace(state, switch (kind) {
							case CaveModel.IRON -> Ferrite.IRON_FERRITE.defaultBlockState();
							case CaveModel.THERMITE -> Ferrite.THERMITE.defaultBlockState();
							case CaveModel.MOSS -> (isPale ? Blocks.PALE_MOSS_BLOCK : Blocks.MOSS_BLOCK).defaultBlockState();
							case CaveModel.COBBLE, CaveModel.MOSSY_COBBLE -> cobblestone(pos, kind);
							case CaveModel.ORE -> ore(pos);
							default -> Ferrite.FERRITE.defaultBlockState();
						});
					}
				}
			}
		}

		/** Whether this is the inside of something that the game has made there. */
		private boolean isBuilt() {
			return BlockPos.betweenClosedStream(pos.offset(-BUILT_SIZE, -BUILT_SIZE, -BUILT_SIZE), pos.offset(BUILT_SIZE, BUILT_SIZE, BUILT_SIZE))
					.anyMatch(near -> isInside(chunk, near) && BUILT.contains(chunk.getBlockState(near).getBlock()) && !CaveModel.isPatch(model.at(near.getX(), near.getY(), near.getZ())));
		}

		/** The trunks of pale oaks are two blocks wide, and only the first one of each needs earth. So there is rock where the others would hang over an edge. */
		private void keepTreesBack() {
			pos.setY(ground);

			while (pos.getY() > model.minY && !chunk.getBlockState(pos).isSolidRender()) {
				pos.move(Direction.DOWN);
			}

			if (chunk.getBlockState(pos).is(BlockTags.SUBSTRATE_OVERWORLD) && IntStream.rangeClosed(1, 3).anyMatch(i -> model.openFloor(pos.getX() + (i & 1), pos.getZ() + (i >> 1)) < pos.getY() - 1)) {
				replace(chunk.getBlockState(pos), Ferrite.FERRITE.defaultBlockState());
			}
		}

		/** Takes away the plants whose ground is gone, and lets grass grow on the dirt that is in the sun now. */
		private void tidy() {
			for (int y = ground + 1; y <= ground + 2; y++) {
				BlockState state = chunk.getBlockState(pos.setY(y));

				if (!state.isAir() && state.getFluidState().isEmpty() && !state.canSurvive(level, pos)) {
					set(Blocks.AIR.defaultBlockState());
				}
			}

			pos.setY(ground);

			while (pos.getY() > model.minY && !chunk.getBlockState(pos).isSolidRender()) {
				pos.move(Direction.DOWN);
			}

			if (chunk.getBlockState(pos).is(Blocks.DIRT)) {
				set(Blocks.GRASS_BLOCK.defaultBlockState());
			}
		}

		/** Each part stands on the ground of its own column. */
		private void raiseSpike() {
			for (int i = 0; i < spike.length; i += CavePlan.PART) {
				// Where a ravine runs through the place there is none.
				if (show.getX() + spike[i] != pos.getX() || show.getZ() + spike[i + 1] != pos.getZ() || Math.abs(ground + 1 - show.getY()) > 2 || !isFree) {
					continue;
				}

				for (int y = 0; y < spike[i + 3]; y++) {
					pos.setY(ground + 1 + spike[i + 2] + y);
					set((spike[i + 4] == 0 ? Ferrite.THERMITE : Ferrite.FERRITE).defaultBlockState());
				}

				if (spike[i + 4] != 0 && !chunk.getBlockState(pos.move(Direction.UP)).canSurvive(level, pos)) {
					set(Blocks.AIR.defaultBlockState());
				}
			}
		}
	}
}
