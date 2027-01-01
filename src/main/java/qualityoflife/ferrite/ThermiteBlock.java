package qualityoflife.ferrite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/** A stone that turns into lava once burning gunpowder, lava or other thermite has lit it. Nothing else does. */
public class ThermiteBlock extends Block {
	public ThermiteBlock(Properties properties) {
		super(properties);
	}

	/** Lights the block here, if it is thermite that does not burn yet. */
	public static boolean light(ServerLevel level, BlockPos pos) {
		if (!level.getBlockState(pos).is(Ferrite.THERMITE)) {
			return false;
		}

		level.setBlock(pos, Ferrite.BURNING_THERMITE.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
		return true;
	}

	private static void lightBesideLava(Level level, BlockPos pos) {
		if (level instanceof ServerLevel serverLevel && Direction.stream().anyMatch(direction -> level.getFluidState(pos.relative(direction)).is(FluidTags.LAVA))) {
			light(serverLevel, pos);
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		lightBesideLava(level, pos);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, @Nullable Orientation orientation, boolean movedByPiston) {
		lightBesideLava(level, pos);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(ItemTags.CREEPER_IGNITERS)) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}

		if (player instanceof ServerPlayer serverPlayer) {
			serverPlayer.sendOverlayMessage(Component.translatable("block.quality_of_life.thermite.lit_by"));
		}

		return InteractionResult.SUCCESS;
	}
}
