package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.JockType;
import qualityoflife.gremlin.OreJock;

/** The whole dome, and who lives in it. */
public class ColoryPiece extends StructurePiece {
	private static final int GREMLINS = 3;
	/** One of so many has a diamond or an emerald gremlin. */
	private static final int TREASURE_RARITY = 20;
	/** So far around the wall there is no water, not even a puddle, and no dripstone. */
	private static final int DRY = 3;
	/** So high the tallest stalagmites are that may have stood in its place. */
	private static final int TALLEST = 12;

	private final ColoryModel model;
	/** The lowest air in the middle. */
	private final BlockPos middle;
	private final int turn;
	private final long seed;

	ColoryPiece(ColoryModel model, BlockPos middle, int turn, long seed) {
		super(Colory.PIECE, 0, new BoundingBox(middle.getX() - ColoryModel.RADIUS, middle.getY() + ColoryModel.BOTTOM, middle.getZ() - ColoryModel.RADIUS,
				middle.getX() + ColoryModel.RADIUS, middle.getY() + ColoryModel.TOP, middle.getZ() + ColoryModel.RADIUS));
		this.model = model;
		this.middle = middle;
		this.turn = turn;
		this.seed = seed;
	}

	ColoryPiece(CompoundTag tag) {
		super(Colory.PIECE, tag);
		model = new ColoryModel(tag.getByteArray("Blocks").orElseThrow());
		middle = tag.read("Middle", BlockPos.CODEC).orElseThrow();
		turn = tag.getIntOr("Turn", 0);
		seed = tag.getLongOr("Seed", 0L);
	}

	/**
	 * One in any place, whether it is a good one or not.
	 *
	 * @param turn to which side its front looks, in sixteenths of a full turn from east over south
	 * @return null if it would stand on too little there
	 */
	public static @Nullable ColoryPiece make(long seed, BlockPos middle, int turn, ColoryLand land) {
		ColoryModel model = ColoryModel.make(seed, (x, y, z) -> land.at(middle.getX() + x, middle.getY() + y, middle.getZ() + z), ColorySites.wayX(turn), ColorySites.wayZ(turn));
		return model == null ? null : new ColoryPiece(model, middle, turn, seed);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putByteArray("Blocks", model.cells());
		tag.store("Middle", BlockPos.CODEC, middle);
		tag.putInt("Turn", turn);
		tag.putLong("Seed", seed);
	}

	public static ColoryPiece of(StructureStart start) {
		return (ColoryPiece) start.getPieces().getFirst();
	}

	public BlockPos middle() {
		return middle;
	}

	/** The way from its middle into the cave, one block long. */
	public Vec3 way() {
		return new Vec3(ColorySites.wayX(turn), 0.0, ColorySites.wayZ(turn));
	}

	public boolean isHollow(BlockPos pos) {
		return model.isHollow(pos.getX() - middle.getX(), pos.getY() - middle.getY(), pos.getZ() - middle.getZ());
	}

	/** Everything that is here because of it: its wall, its floor, what holds it up, and the air inside. */
	public boolean isPart(BlockPos pos) {
		return kind(pos) != ColoryModel.LAND;
	}

	private byte kind(BlockPos pos) {
		return model.at(pos.getX() - middle.getX(), pos.getY() - middle.getY(), pos.getZ() - middle.getZ());
	}

	/** Each chunk does this for itself and for its neighbors, see {@link #build}. */
	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos origin) {
	}

	/**
	 * What grows in one chunk can still reach into the next one. So each of them builds again what its neighbors have of it, and
	 * whichever is the last one, the wall is whole and has no more diamonds than it should.
	 */
	void build(WorldGenLevel level, ChunkPos chunk) {
		BoundingBox reachable = new BoundingBox(chunk.getMinBlockX() - 16, level.getMinY(), chunk.getMinBlockZ() - 16, chunk.getMaxBlockX() + 16, level.getMaxY(), chunk.getMaxBlockZ() + 16);

		if (!reachable.intersects(getBoundingBox().inflatedBy(DRY))) {
			return;
		}

		List<BlockPos> lichens = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(boundingBox.minX() - DRY, boundingBox.minY() - DRY, boundingBox.minZ() - DRY, boundingBox.maxX() + DRY, boundingBox.maxY() + DRY, boundingBox.maxZ() + DRY)) {
			if (!reachable.isInside(pos)) {
				continue;
			}

			byte kind = kind(pos);

			if (kind == ColoryModel.LAND) {
				dry(level, pos);
				dropSpikes(level, pos);
			} else if (kind == ColoryModel.LICHEN) {
				lichens.add(pos.immutable());
			} else {
				set(level, pos, state(level, pos, kind));
			}
		}

		// They need something to hold on to.
		for (BlockPos pos : lichens) {
			int[] hold = model.holdOf(pos.getX() - middle.getX(), pos.getY() - middle.getY(), pos.getZ() - middle.getZ());
			set(level, pos, Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.getNearest(hold[0], hold[1], hold[2], Direction.NORTH)), true));
		}

		// What they hold on to must not be further away either.
		BoundingBox known = reachable.inflatedBy(-1, 0, -1);

		for (BlockPos pos : BlockPos.betweenClosed(boundingBox.minX() - 1, boundingBox.minY(), boundingBox.minZ() - 1, boundingBox.maxX() + 1, boundingBox.maxY() + 1, boundingBox.maxZ() + 1)) {
			if (known.isInside(pos) && kind(pos) == ColoryModel.LAND) {
				dropLoose(level, pos);
			}
		}

		populate(level, chunk);
	}

	private static void set(WorldGenLevel level, BlockPos pos, BlockState state) {
		if (level.getBlockState(pos) != state) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
		}
	}

	private BlockState state(WorldGenLevel level, BlockPos pos, byte kind) {
		boolean isDeep = pos.getY() < 0;

		return switch (kind) {
			case ColoryModel.BASALT -> Blocks.SMOOTH_BASALT.defaultBlockState();
			case ColoryModel.ANDESITE -> Blocks.ANDESITE.defaultBlockState();
			case ColoryModel.DIORITE -> Blocks.DIORITE.defaultBlockState();
			case ColoryModel.COBBLESTONE -> (isDeep ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState();
			case ColoryModel.GRAVEL -> Blocks.GRAVEL.defaultBlockState();
			case ColoryModel.ROCK -> rock(level, pos);
			case ColoryModel.DIAMOND -> (isDeep ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.DIAMOND_ORE).defaultBlockState();
			case ColoryModel.EMERALD -> (isDeep ? Blocks.DEEPSLATE_EMERALD_ORE : Blocks.EMERALD_ORE).defaultBlockState();
			case ColoryModel.COAL -> (isDeep ? Blocks.DEEPSLATE_COAL_ORE : Blocks.COAL_ORE).defaultBlockState();
			case ColoryModel.COPPER -> (isDeep ? Blocks.DEEPSLATE_COPPER_ORE : Blocks.COPPER_ORE).defaultBlockState();
			case ColoryModel.IRON -> (isDeep ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE).defaultBlockState();
			case ColoryModel.REDSTONE -> (isDeep ? Blocks.DEEPSLATE_REDSTONE_ORE : Blocks.REDSTONE_ORE).defaultBlockState();
			case ColoryModel.LAPIS -> (isDeep ? Blocks.DEEPSLATE_LAPIS_ORE : Blocks.LAPIS_ORE).defaultBlockState();
			case ColoryModel.GOLD -> (isDeep ? Blocks.DEEPSLATE_GOLD_ORE : Blocks.GOLD_ORE).defaultBlockState();
			default -> CAVE_AIR;
		};
	}

	/** The same as further down. */
	private BlockState rock(WorldGenLevel level, BlockPos pos) {
		BlockPos below = pos.below();

		while (isPart(below)) {
			below = below.below();
		}

		BlockState state = level.getBlockState(below);
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Ferrite.FERRITE) ? state : (pos.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
	}

	/** Puddles of lush caves and below dripstone become a part of the floor. */
	private void dry(WorldGenLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (state.getFluidState().isEmpty()) {
			return;
		}

		if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			set(level, pos, state.setValue(BlockStateProperties.WATERLOGGED, false));
		} else {
			BlockState below = level.getBlockState(pos.below());
			set(level, pos, below.isSolidRender() ? below : rock(level, pos));
		}
	}

	/** Whole stalagmites and stalactites, because right before its wall they would hide it, and nobody could walk up to it. */
	private static void dropSpikes(WorldGenLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos spike = pos.mutable();

		while (isSpike(level, spike)) {
			spike.move(Direction.UP);
		}

		if (!spike.equals(pos)) {
			while (isSpike(level, spike.move(Direction.DOWN))) {
				level.setBlock(spike, CAVE_AIR, Block.UPDATE_CLIENTS);
			}
		}
	}

	private static boolean isSpike(WorldGenLevel level, BlockPos pos) {
		return level.getBlockState(pos).getBlock() instanceof SpeleothemBlock;
	}

	/** What grew on something that is gone now, such as the upper half of a stalagmite. */
	private static void dropLoose(WorldGenLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos loose = pos.mutable();

		for (int i = 0; i < TALLEST && !level.getBlockState(loose).isAir() && !level.getBlockState(loose).canSurvive(level, loose); i++, loose.move(Direction.UP)) {
			level.setBlock(loose, CAVE_AIR, Block.UPDATE_CLIENTS);
		}
	}

	/** Those whose place is in this chunk. They were always there, and they stay. */
	private void populate(WorldGenLevel level, ChunkPos chunk) {
		Random random = new Random(seed);
		Vec3 big = places(2, 3).stream().min(Comparator.comparingDouble(place -> place.horizontalDistance() + 1.5 * random.nextDouble())).orElseThrow();
		List<Vec3> places = new ArrayList<>(List.of(big));
		boolean isDeep = middle.getY() < 0;

		if (level.getDifficulty() != Difficulty.PEACEFUL && isIn(chunk, big)) {
			OreJock jock = Gremlins.JOCKS.get(JockType.OVERWORLD).create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			prepare(level, jock, big, (float) Math.toDegrees(Math.atan2(-ColorySites.wayX(turn), ColorySites.wayZ(turn))));
			jock.setDeepslate(isDeep);
			jock.rest();
			level.addFreshEntityWithPassengers(jock);
		}

		for (GremlinType ore : gremlins()) {
			// As far away from the others as possible, so that nobody stands in anyone else.
			Vec3 small = places(1, 2).stream().max(Comparator.comparingDouble(place -> Math.min(2.5 + random.nextDouble(), places.stream().mapToDouble(place::distanceTo).min().orElseThrow()))).orElseThrow();
			float yaw = 360.0F * random.nextFloat();
			places.add(small);

			if (isIn(chunk, small)) {
				Gremlin gremlin = Gremlins.TYPES.get(ore).create(level.getLevel(), EntitySpawnReason.STRUCTURE);
				prepare(level, gremlin, small, yaw);
				gremlin.setDeepslate(isDeep);
				level.addFreshEntityWithPassengers(gremlin);
			}
		}
	}

	private boolean isIn(ChunkPos chunk, Vec3 place) {
		return ChunkPos.containing(BlockPos.containing(place.add(Vec3.atLowerCornerOf(middle)))).equals(chunk);
	}

	private void prepare(WorldGenLevel level, Mob mob, Vec3 place, float yaw) {
		mob.snapTo(place.add(Vec3.atLowerCornerOf(middle)), yaw, 0.0F);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.STRUCTURE, null);
		mob.setPersistenceRequired();
	}

	/** On its floor, where something stands well that is so wide and so high, from its middle. */
	private List<Vec3> places(int wide, int high) {
		List<Vec3> places = new ArrayList<>();

		for (int x = -ColoryModel.RADIUS; x <= ColoryModel.RADIUS; x++) {
			for (int z = -ColoryModel.RADIUS; z <= ColoryModel.RADIUS; z++) {
				if (isFree(x, z, wide, high)) {
					places.add(new Vec3(x + wide / 2.0, 0.0, z + wide / 2.0));
				}
			}
		}

		return places;
	}

	private boolean isFree(int x, int z, int wide, int high) {
		for (int i = 0; i < wide * wide * high; i++) {
			if (!model.isHollow(x + i % wide, i / (wide * wide), z + i / wide % wide)) {
				return false;
			}
		}

		return true;
	}

	/** Three kinds that live at this height, each as often as elsewhere. Only few have treasure. */
	private Set<GremlinType> gremlins() {
		RandomSource random = RandomSource.create(seed);
		Set<GremlinType> kinds = EnumSet.noneOf(GremlinType.class);

		if (random.nextInt(TREASURE_RARITY) == 0) {
			kinds.add(random.nextBoolean() && GremlinType.DIAMOND.amountAt(middle.getY()) > 0 ? GremlinType.DIAMOND : GremlinType.EMERALD);
		}

		while (kinds.size() < GREMLINS) {
			GremlinType kind = GremlinSpawner.pick(random, middle.getY(), false);

			if (kind != null && kind != GremlinType.DIAMOND && kind != GremlinType.EMERALD) {
				kinds.add(kind);
			}
		}

		return kinds;
	}
}
