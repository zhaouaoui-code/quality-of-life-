package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Gives the charge of its coil to a hammer. It is also there so that the arcs of a charged coil can be drawn. */
public class TeslaCoilBlockEntity extends BlockEntity {
	/** How often a charged coil looks for a hammer. */
	private static final int LOOK_INTERVAL = 20;
	/** Not right away, so that everyone can see that the coil was charged. */
	private static final int FIRST_LOOK = 10;
	/** How long the wires to the hammer glow. */
	private static final int GLOW_TICKS = 15;

	private int chargedTicks;

	public TeslaCoilBlockEntity(BlockPos pos, BlockState state) {
		super(Lightning.TESLA_COIL_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, TeslaCoilBlockEntity coil) {
		if (!state.getValue(TeslaCoilBlock.LIT)) {
			coil.chargedTicks = 0;
		} else if (++coil.chargedTicks % LOOK_INTERVAL == FIRST_LOOK && level instanceof ServerLevel serverLevel
				&& LightningNetwork.chargeHammer(serverLevel, pos, GLOW_TICKS)) {
			TeslaCoilBlock.discharge(serverLevel, pos);
		}
	}
}
