package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Knows how much charge a battery has, and lets it power floors and charge tesla coils. The charge is gone when the battery is taken away. */
public class BatteryBlockEntity extends BlockEntity {
	public static final int TICKS_PER_DAY = 24000;
	/** What one strike of lightning adds: enough to power a floor for a week. */
	public static final int STRIKE = 7 * TICKS_PER_DAY;
	public static final int FULL = 2 * STRIKE;

	/** All batteries look for floors in the same tick, so that they can see what the others power. */
	private static final int LOOK_INTERVAL = 10;
	/** Longer than until the next look, so that floors stay on without a gap. */
	private static final int POWER_TICKS = 15;
	/** How often it looks for tesla coils. A multiple of the other interval. */
	private static final int COIL_INTERVAL = 4 * LOOK_INTERVAL;

	private static final String CHARGE_KEY = "charge";

	/** For how many more ticks it can power one floor. */
	private int charge;

	public BatteryBlockEntity(BlockPos pos, BlockState state) {
		super(Lightning.BATTERY_ENTITY, pos, state);
	}

	public int getCharge() {
		return this.charge;
	}

	/** Lightning reached it. It takes that whether it is on or off. */
	public void addStrike(ServerLevel level) {
		setCharge(level, this.charge + STRIKE);
		LightningNetwork.crackle(level, getBlockPos());
	}

	/** How many tesla coils a charge is enough for. Each takes a whole strike, but the last one makes do with half of that if there is no more. */
	private static int countCoils(int charge) {
		return (charge + STRIKE / 2) / STRIKE;
	}

	private void setCharge(ServerLevel level, int charge) {
		this.charge = Mth.clamp(charge, 0, FULL);
		setChanged();
		updateGauge(level);
	}

	private void updateGauge(ServerLevel level) {
		BlockState state = getBlockState();
		int quarters = BatteryBlock.quarters(this.charge);

		if (state.getValue(BatteryBlock.CHARGE) != quarters) {
			level.setBlock(getBlockPos(), state.setValue(BatteryBlock.CHARGE, quarters), Block.UPDATE_CLIENTS);
		}
	}

	static void tick(Level level, BlockPos pos, BlockState state, BatteryBlockEntity battery) {
		if (level.getGameTime() % LOOK_INTERVAL != 0 || !(level instanceof ServerLevel serverLevel)) {
			return;
		}

		// A command can change the charge without the gauge.
		battery.updateGauge(serverLevel);

		if (battery.charge > 0 && state.getValue(BatteryBlock.ON) && level.getGameTime() % COIL_INTERVAL == 0) {
			int coils = LightningNetwork.chargeCoils(serverLevel, pos, countCoils(battery.charge), POWER_TICKS);

			if (coils > 0) {
				battery.setCharge(serverLevel, battery.charge - coils * STRIKE);
			}
		}

		if (battery.charge > 0 && state.getValue(BatteryBlock.ON)) {
			int floors = LightningNetwork.power(serverLevel, pos, POWER_TICKS);

			if (floors > 0) {
				battery.setCharge(serverLevel, battery.charge - floors * LOOK_INTERVAL);
			}
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.charge = Mth.clamp(input.getIntOr(CHARGE_KEY, 0), 0, FULL);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putInt(CHARGE_KEY, this.charge);
	}

	/** Not even in creative mode can someone take it along with its charge. */
	@Override
	public void removeComponentsFromTag(ValueOutput output) {
		super.removeComponentsFromTag(output);
		output.discard(CHARGE_KEY);
	}
}
