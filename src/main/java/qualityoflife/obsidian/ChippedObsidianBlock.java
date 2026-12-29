package qualityoflife.obsidian;

import java.util.List;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Obsidian that has had chips knocked off. Every chip leaves it a piece smaller. */
public class ChippedObsidianBlock extends Block {
	/** A block of obsidian gives at least this many chips. */
	public static final int MIN_CHIPS = 9;
	public static final int MAX_CHIPS = 12;
	/** How many chips have been taken. */
	public static final IntegerProperty CHIPS = IntegerProperty.create("chips", 1, MAX_CHIPS - 1);

	/**
	 * Which chip takes each of the 4x4x4 pieces, as a hex digit: along x, then z, then up. The block models are
	 * made from the same list.
	 */
	private static final String PIECES = "bbbabccaccca8cc566b46cca8caa885526642c77899733512244297439713311";

	private final Function<BlockState, VoxelShape> shapes;

	public ChippedObsidianBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(CHIPS, 1));
		this.shapes = getShapeForEachState(state -> shape(state.getValue(CHIPS)));
	}

	private static VoxelShape shape(int chips) {
		VoxelShape shape = Shapes.empty();

		for (int i = 0; i < PIECES.length(); i++) {
			if (Character.digit(PIECES.charAt(i), 16) > chips) {
				int x = i % 4 * 4;
				int z = i / 4 % 4 * 4;
				int y = i / 16 * 4;
				shape = Shapes.or(shape, Block.box(x, y, z, x + 4, y + 4, z + 4));
			}
		}

		return shape.optimize();
	}

	/** How many chips have been taken from this block, or -1 if it is not obsidian. */
	public static int chipsTaken(BlockState state) {
		if (state.is(Blocks.OBSIDIAN)) {
			return 0;
		}

		return state.getBlock() instanceof ChippedObsidianBlock ? state.getValue(CHIPS) : -1;
	}

	/** What is left after one more chip. It lasts 9, 10, 11 or 12 chips, each equally often. */
	public static BlockState afterChip(BlockState state, RandomSource random) {
		int chips = chipsTaken(state) + 1;

		if (chips >= MIN_CHIPS && random.nextInt(MAX_CHIPS - chips + 1) == 0) {
			return Blocks.AIR.defaultBlockState();
		}

		return Obsidian.CHIPPED_OBSIDIAN.defaultBlockState().setValue(CHIPS, chips);
	}

	/** Mining it gives the chips that were certain to be left. */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		int left = MIN_CHIPS - state.getValue(CHIPS);
		return left > 0 ? List.of(new ItemStack(Obsidian.CHIP, left)) : List.of();
	}

	/** The part that is left. The whole block can still be aimed at, so nobody chips the one behind it by accident. */
	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes.apply(state);
	}

	/** Mobs walk around it, instead of trying to go through what is missing. */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(CHIPS);
	}
}
