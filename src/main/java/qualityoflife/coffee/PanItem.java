package qualityoflife.coffee;

import java.util.Map;
import java.util.function.Consumer;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Places the pan, and where there is gold in the ground it sifts sand and gravel for it. Holding the button keeps sifting. */
public class PanItem extends BlockItem {
	/** How long one block takes. */
	public static final int SIFT_TICKS = 40;
	/** Two shakes a second. */
	public static final int SHAKE_TICKS = 10;
	/** As long as anyone holds the button. */
	private static final int USE_TICKS = 72000;
	private static final int DESERT_ODDS = 8;
	private static final int MESA_ODDS = 4;
	/** How far a river can be from the desert or mesa that its gold comes from. */
	private static final int RIVER_REACH = 32;
	private static final int RIVER_STEP = 8;
	private static final int RIVER_DIRECTIONS = 16;
	/** Caves below a mesa can be biomes of their own, so this far above is looked at too. */
	private static final int[] RIVER_HEIGHTS = {0, 64};

	/** What everyone is sifting. In singleplayer you are two players with the same number, one of the client and one of the server, so this must not use equals. */
	private static final Map<Player, Sifting> SIFTING = new MapMaker().weakKeys().makeMap();

	/** A block, and for how long the pan had been in use when it began with it. */
	private record Sifting(BlockPos pos, int since) {
	}

	public PanItem(Block block, Properties properties) {
		super(block, properties);
	}

	/** Whether someone is panning for gold at the moment. */
	public static boolean isSifting(Player player) {
		return player.isUsingItem() && player.getUseItem().getItem() instanceof PanItem && SIFTING.containsKey(player);
	}

	/** Whoever sneaks places it. */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();

		if (player == null || context.isSecondaryUseActive() || !canSift(context.getLevel(), player, context.getClickedPos())) {
			return super.useOn(context);
		}

		SIFTING.put(player, new Sifting(context.getClickedPos().immutable(), 0));
		player.startUsingItem(context.getHand());
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return USE_TICKS;
	}

	@Override
	public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (!(entity instanceof Player player)) {
			return;
		}

		int used = USE_TICKS - remaining;
		BlockHitResult hit = lookedAt(player);

		// It goes on being used without a block to sift. Or the next click of the held button could place it.
		if (hit == null || !canSift(level, player, hit.getBlockPos())) {
			SIFTING.remove(player);
			return;
		}

		BlockPos pos = hit.getBlockPos();
		Sifting sifting = SIFTING.get(player);

		if (sifting == null || !sifting.pos.equals(pos)) {
			sifting = new Sifting(pos.immutable(), used);
			SIFTING.put(player, sifting);
		}

		int ticks = used - sifting.since;
		BlockState state = level.getBlockState(pos);

		if (level.isClientSide()) {
			throwDust(level, state, hit);
		}

		if (ticks % SHAKE_TICKS == 0) {
			level.playSound(player, pos, state.is(Blocks.GRAVEL) ? SoundEvents.BRUSH_GRAVEL : SoundEvents.BRUSH_SAND, SoundSource.BLOCKS, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		}

		if (ticks >= SIFT_TICKS && level instanceof ServerLevel serverLevel) {
			SIFTING.remove(player);

			// Mods that protect land can refuse it.
			if (PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, null)) {
				int nuggets = findGold(goldOdds(level, pos), level.getRandom());
				serverLevel.destroyBlock(pos, false, player);

				if (nuggets > 0) {
					Block.popResource(level, pos, new ItemStack(Items.GOLD_NUGGET, nuggets));
				}
			}
		}
	}

	private static @Nullable BlockHitResult lookedAt(Player player) {
		return ProjectileUtil.getHitResultOnViewVector(player, entity -> !entity.isSpectator() && entity.isPickable(), player.blockInteractionRange()) instanceof BlockHitResult hit
				&& hit.getType() == BlockHitResult.Type.BLOCK ? hit : null;
	}

	private static boolean canSift(Level level, Player player, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL)) && player.mayBuild() && level.mayInteract(player, pos)
				&& goldOdds(level, pos) > 0;
	}

	/** One in this many blocks here has gold in it, or none if this is 0. A river has as much as the nearest desert or mesa. */
	public static int goldOdds(Level level, BlockPos pos) {
		Holder<Biome> biome = level.getBiome(pos);

		if (!biome.is(BiomeTags.IS_RIVER)) {
			return goldOdds(biome);
		}

		for (int distance = RIVER_STEP; distance <= RIVER_REACH; distance += RIVER_STEP) {
			int odds = 0;

			for (int i = 0; i < RIVER_DIRECTIONS; i++) {
				double angle = i * Math.TAU / RIVER_DIRECTIONS;
				int x = QuartPos.fromBlock(pos.getX() + (int) Math.round(distance * Math.cos(angle)));
				int z = QuartPos.fromBlock(pos.getZ() + (int) Math.round(distance * Math.sin(angle)));

				for (int height : RIVER_HEIGHTS) {
					int near = goldOdds(level.getNoiseBiome(x, QuartPos.fromBlock(pos.getY() + height), z));

					if (near == MESA_ODDS) {
						return near;
					}

					odds = Math.max(odds, near);
				}
			}

			if (odds > 0) {
				return odds;
			}
		}

		return 0;
	}

	private static int goldOdds(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_BADLANDS) ? MESA_ODDS : biome.is(Biomes.DESERT) ? DESERT_ODDS : 0;
	}

	/** How many nuggets are in a block. */
	public static int findGold(int odds, RandomSource random) {
		if (random.nextInt(odds) != 0) {
			return 0;
		}

		return odds == MESA_ODDS ? 1 + random.nextInt(2) : 1;
	}

	/** Grains fly up where the pan scrapes over the block. */
	private static void throwDust(Level level, BlockState state, BlockHitResult hit) {
		RandomSource random = level.getRandom();
		Vec3 at = hit.getLocation();
		Vec3 out = hit.getDirection().getUnitVec3();

		for (int i = 0; i < 2; i++) {
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x + out.x * 0.05 + (random.nextDouble() - 0.5) * 0.4, at.y + out.y * 0.05,
					at.z + out.z * 0.05 + (random.nextDouble() - 0.5) * 0.4, out.x * 1.5 + random.nextGaussian(), out.y * 1.5, out.z * 1.5 + random.nextGaussian());
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable(getDescriptionId() + ".dries").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable(getDescriptionId() + ".sifts").withStyle(ChatFormatting.GRAY));
	}
}
