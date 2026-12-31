package qualityoflife.dynamite;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** An explosion that digs far into stone, but leaves all ores where they are. For everything else it is a usual one. */
class MiningBlast extends ExplosionDamageCalculator {
	private final ExplosionDamageCalculator usual;
	private final float hardest;

	/** @param hardest no stone resists it more than this */
	MiningBlast(ExplosionDamageCalculator usual, float hardest) {
		this.usual = usual;
		this.hardest = hardest;
	}

	/** Ores hardly shield the stone behind them either. Water does, also if it is in the same place as a crystal. */
	@Override
	public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) {
		Optional<Float> resistance = this.usual.getBlockExplosionResistance(explosion, level, pos, state, fluid);
		return fluid.isEmpty() && (state.is(Dynamite.MINING_DIGS_THROUGH) || state.is(Dynamite.MINING_SPARES))
				? resistance.map(value -> Math.min(value, this.hardest)) : resistance;
	}

	@Override
	public boolean shouldBlockExplode(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state, float power) {
		return !state.is(Dynamite.MINING_SPARES) && this.usual.shouldBlockExplode(explosion, level, pos, state, power);
	}

	/** The next one should not destroy what the one before has mined. */
	@Override
	public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
		return !(entity instanceof ItemEntity) && this.usual.shouldDamageEntity(explosion, entity);
	}

	@Override
	public float getKnockbackMultiplier(Entity entity) {
		return this.usual.getKnockbackMultiplier(entity);
	}

	@Override
	public float getEntityDamageAmount(Explosion explosion, Entity entity, float exposure) {
		return this.usual.getEntityDamageAmount(explosion, entity, exposure);
	}
}
