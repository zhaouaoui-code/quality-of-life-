package qualityoflife.obsidian;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Knocks chips off obsidian. Holding the button keeps chipping. */
public class ObsidianChipperItem extends Item {
	/** Time between two chips, and the length of the stabbing motion. */
	public static final int CHIP_TICKS = 8;

	public ObsidianChipperItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		BlockPos pos = context.getClickedPos();
		BlockState state = context.getLevel().getBlockState(pos);

		if (ChippedObsidianBlock.chipsTaken(state) < 0) {
			return InteractionResult.PASS;
		}

		Player player = context.getPlayer();
		ItemStack stack = context.getItemInHand();

		if (player != null) {
			// A little shorter on the server, so a delayed message doesn't make it ignore the next chip.
			player.getCooldowns().addCooldown(stack, context.getLevel().isClientSide() ? CHIP_TICKS : CHIP_TICKS - 2);
		}

		if (context.getLevel() instanceof ServerLevel level) {
			chip(level, pos, state, context, player);

			if (player != null) {
				stack.hurtAndBreak(1, player, context.getHand());
			}
		}

		return InteractionResult.SUCCESS;
	}

	private static void chip(ServerLevel level, BlockPos pos, BlockState state, UseOnContext context, @Nullable Player player) {
		BlockState left = ChippedObsidianBlock.afterChip(state, level.getRandom());
		BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
		level.setBlock(pos, left, Block.UPDATE_ALL);
		level.gameEvent(player, left.isAir() ? GameEvent.BLOCK_DESTROY : GameEvent.BLOCK_CHANGE, pos);

		if (left.isAir()) {
			level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(obsidian));
		}

		// The splinters fly from the obsidian itself, which may be a little behind the edge of the block.
		Vec3 corner = Vec3.atLowerCornerOf(pos);
		Vec3 aim = context.getClickLocation().subtract(corner);
		Vec3 hit = state.getCollisionShape(level, pos).closestPointTo(aim).orElse(aim).add(corner);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, obsidian), hit.x, hit.y, hit.z, 14, 0.12, 0.12, 0.12, 0.1);
		level.playSound(null, pos, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 0.8F, 1.3F + level.getRandom().nextFloat() * 0.3F);
		level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.5F, 0.6F + level.getRandom().nextFloat() * 0.2F);
		Block.popResourceFromFace(level, pos, context.getClickedFace(), new ItemStack(Obsidian.CHIP));
	}
}
