package qualityoflife.coffee;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Solid leaves with twigs that hang out of their sides. */
public class CoffeeLeavesBlock extends TintedParticleLeavesBlock {
	/** As many leaves fall from it as from an oak. */
	private static final float FALLING_LEAVES = 0.01F;

	public CoffeeLeavesBlock(Properties properties) {
		super(FALLING_LEAVES, properties);
	}

	/** Twigs that hang into other coffee leaves can't be seen, and a tree has a lot of them. */
	@Override
	protected boolean skipRendering(BlockState state, BlockState neighbor, Direction direction) {
		return neighbor.is(this) || super.skipRendering(state, neighbor, direction);
	}
}
