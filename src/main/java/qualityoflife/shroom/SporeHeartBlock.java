package qualityoflife.shroom;

import java.util.List;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;

/** The heart of the shroomlord. With mushroom stems below and on two opposite sides, a mushroom cap on top brings him to life. */
public class SporeHeartBlock extends Block {
	/** Everything happens within one tick, so nobody has to know until it is certain. */
	private static final int QUIETLY = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS;

	public SporeHeartBlock(Properties properties) {
		super(properties);
	}

	static void initialize() {
		// Whoever sneaks uses the item in their hand instead of the block, and would put the cap on their head.
		QualityOfLife.registerLast(UseBlockCallback.EVENT, (player, level, hand, hit) -> {
			MushroomType cap = findCap(player.getItemInHand(hand));
			boolean isHeart = level.getBlockState(hit.getBlockPos()).getBlock() instanceof SporeHeartBlock;
			return cap != null && isHeart && player.isSecondaryUseActive() && !player.isSpectator()
					? useCap(level, hit.getBlockPos(), player, player.getItemInHand(hand), cap)
					: InteractionResult.PASS;
		});
	}

	private static @Nullable MushroomType findCap(ItemStack stack) {
		for (MushroomType type : MushroomType.values()) {
			if (stack.is(Mushrooms.CAPS.get(type))) {
				return type;
			}
		}

		return null;
	}

	/** Never lets a cap through to the head, even if nothing else happens. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		MushroomType cap = findCap(stack);
		return cap != null ? useCap(level, pos, player, stack, cap) : super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	private static InteractionResult useCap(Level level, BlockPos heart, Player player, ItemStack stack, MushroomType cap) {
		if (!player.mayBuild() || !level.mayInteract(player, heart)) {
			// If a block fails, the game goes on and uses the item. Only this ends the click, and nobody swings their arm.
			return InteractionResult.CONSUME;
		}

		if (level instanceof ServerLevel serverLevel) {
			String problem = awaken(serverLevel, heart, player, cap);

			if (problem == null) {
				stack.consume(1, player);
			} else {
				player.sendOverlayMessage(Component.translatable(Shrooms.SPORE_HEART.getDescriptionId() + "." + problem));
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** Turns the four blocks into the shroomlord, or tells what is missing and changes nothing. */
	private static @Nullable String awaken(ServerLevel level, BlockPos heart, Player player, MushroomType cap) {
		Direction.Axis arms = findArms(level, heart);

		if (arms == null) {
			return "incomplete";
		}

		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return "peaceful";
		}

		BlockPos feet = heart.below();
		List<BlockPos> body = List.of(feet, heart, heart.relative(arms, 1), heart.relative(arms, -1));

		List<BlockState> states = body.stream().map(level::getBlockState).toList();
		body.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIETLY));
		float yaw = (float) (Mth.atan2(player.getZ() - feet.getZ() - 0.5, player.getX() - feet.getX() - 0.5) * Mth.RAD_TO_DEG) - 90.0F;

		// He knows best whether there is room for him, and can only tell when his four blocks are out of the way.
		if (!Shroomlord.awaken(level, feet, yaw, cap, player)) {
			for (int i = 0; i < body.size(); i++) {
				level.setBlock(body.get(i), states.get(i), QUIETLY);
			}

			return "no_room";
		}

		for (int i = 0; i < body.size(); i++) {
			BlockPos pos = body.get(i);
			level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, pos, Block.getId(states.get(i)));
			level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);
			// Now torches on the stems fall off.
			level.updateNeighborsAt(pos, Blocks.AIR, null);
			level.getBlockState(pos).updateNeighbourShapes(level, pos, UPDATE_ALL);
		}

		return null;
	}

	/** In which direction the stems are beside the heart, or null if one of them or the one below is missing. */
	private static Direction.@Nullable Axis findArms(Level level, BlockPos heart) {
		if (!level.getBlockState(heart.below()).is(Blocks.MUSHROOM_STEM)) {
			return null;
		}

		for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
			if (level.getBlockState(heart.relative(axis, 1)).is(Blocks.MUSHROOM_STEM) && level.getBlockState(heart.relative(axis, -1)).is(Blocks.MUSHROOM_STEM)) {
				return axis;
			}
		}

		return null;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		// Spores of all kinds come out of its open top, and a few out of its sides.
		if (random.nextInt(3) == 0 && !level.getBlockState(pos.above()).isSolidRender()) {
			MushroomType type = MushroomType.values()[random.nextInt(MushroomType.values().length)];
			level.addParticle(new DustParticleOptions(type.sporeColor, 0.7F + random.nextFloat() * 0.5F), pos.getX() + 0.25 + random.nextDouble() * 0.5, pos.getY() + 1.05,
					pos.getZ() + 0.25 + random.nextDouble() * 0.5, 0.0, 0.4, 0.0);
		}

		if (random.nextInt(4) == 0) {
			level.addParticle(ParticleTypes.CRIMSON_SPORE, pos.getX() - 0.5 + random.nextDouble() * 2.0, pos.getY() + 0.3 + random.nextDouble() * 1.4,
					pos.getZ() - 0.5 + random.nextDouble() * 2.0, 0.0, 0.02, 0.0);
		}
	}
}
