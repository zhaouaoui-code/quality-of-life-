package qualityoflife.dynamite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.OptionalDispenseItemBehavior;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

/**
 * Works like TNT in every way, and leaves behind what it is filled with. The game lights it as its own TNT that shows and
 * remembers this block. The mixins for TNT and fire do the rest.
 */
public class FilledTntBlock extends TntBlock {
	private final Filling filling;

	public FilledTntBlock(Filling filling, Properties properties) {
		super(properties);
		this.filling = filling;
	}

	/** What lit TNT breaks, if that depends on what it is filled with. */
	public static @Nullable ExplosionDamageCalculator blast(PrimedTnt tnt, @Nullable ExplosionDamageCalculator usual) {
		return tnt.getBlockState().getBlock() instanceof FilledTntBlock block ? block.filling.blast(Filling.Amount.TNT, usual) : usual;
	}

	/** After lit TNT has exploded. */
	public static void spill(ServerLevel level, PrimedTnt tnt) {
		if (tnt.getBlockState().getBlock() instanceof FilledTntBlock block) {
			block.filling.spill(level, tnt.position(), Filling.Amount.TNT, tnt.getOwner());
		}
	}

	/** Lights it where the block is already gone, or never was. */
	public boolean light(ServerLevel level, BlockPos pos, Holder<GameEvent> event) {
		if (!level.getGameRules().get(GameRules.TNT_EXPLODES)) {
			return false;
		}

		PrimedTnt tnt = lit(level, pos, null);
		level.addFreshEntity(tnt);
		level.playSound(null, tnt.getX(), tnt.getY(), tnt.getZ(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.gameEvent(null, event, pos);
		return true;
	}

	private PrimedTnt lit(ServerLevel level, BlockPos pos, @Nullable LivingEntity igniter) {
		PrimedTnt tnt = new PrimedTnt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, igniter);
		tnt.setBlockState(defaultBlockState());
		return tnt;
	}

	/** Another explosion lights it, and it goes off soon after. */
	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
		if (level.getGameRules().get(GameRules.TNT_EXPLODES)) {
			PrimedTnt tnt = lit(level, pos, explosion.getIndirectSourceEntity());
			tnt.setFuse(PrimedTnt.getRandomShortFuse(tnt.getFuse(), level.getRandom()));
			level.addFreshEntity(tnt);
		}
	}

	/** Dispensers put it down already lit, like TNT. */
	void registerDispensing() {
		DispenserBlock.registerBehavior(this, new OptionalDispenseItemBehavior() {
			@Override
			protected ItemStack execute(BlockSource source, ItemStack stack) {
				setSuccess(light(source.level(), source.pos().relative(source.state().getValue(DispenserBlock.FACING)), GameEvent.ENTITY_PLACE));

				if (isSuccess()) {
					stack.shrink(1);
				}

				return stack;
			}
		});
	}
}
