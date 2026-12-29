package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Has nothing to remember. It is there so that the arcs of a charged coil can be drawn. */
public class TeslaCoilBlockEntity extends BlockEntity {
	public TeslaCoilBlockEntity(BlockPos pos, BlockState state) {
		super(Lightning.TESLA_COIL_ENTITY, pos, state);
	}
}
