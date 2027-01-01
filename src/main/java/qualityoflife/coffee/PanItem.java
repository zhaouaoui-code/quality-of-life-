package qualityoflife.coffee;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Places the pan, and where there is gold or iron in the ground it sifts sand and gravel for it. Holding the button keeps sifting. What it finds stays in the pan. */
public class PanItem extends BlockItem {
	/** How long one block takes. */
	public static final int SIFT_TICKS = 40;
	/** Two shakes a second. */
	public static final int SHAKE_TICKS = 10;
	/** As long as anyone holds the button. */
	private static final int USE_TICKS = 72000;

	/** What everyone is sifting. In singleplayer you are two players with the same number, one of the client and one of the server, so this must not use equals. */
	private static final Map<Player, Sifting> SIFTING = new MapMaker().weakKeys().makeMap();

	/** Which pan is on which block, whether there can be metal in it, and for how long the pan had been in use when it began with it. */
	private record Sifting(ItemStack pan, BlockPos pos, boolean canHaveMetal, int since) {
	}

	public PanItem(Block block, Properties properties) {
		super(block, properties);
	}

	/** Whether someone is panning for gold or iron at the moment. */
	public static boolean isSifting(Player player) {
		Sifting sifting = SIFTING.get(player);
		return sifting != null && sifting.canHaveMetal && player.isUsingItem() && player.getUseItem().getItem() instanceof PanItem;
	}

	/** Whoever sneaks places it. */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();

		if (player == null || context.isSecondaryUseActive() || !maySift(level, player, pos)) {
			return super.useOn(context);
		}

		if (Deposit.at(level, pos) == null) {
			// Who can't be sure waits for the server, which starts to sift or places the pan. Or there would be a pan that is gone again at once.
			return Deposit.canBeTooFarToSee(level, pos) ? InteractionResult.CONSUME : super.useOn(context);
		}

		if (!player.isUsingItem()) {
			SIFTING.put(player, new Sifting(context.getItemInHand(), pos.immutable(), true, 0));
			player.startUsingItem(context.getHand());
		}

		return InteractionResult.CONSUME;
	}

	/** The metal goes with the pan. In creative mode the item stays, but it must not have the same metal once more. */
	@Override
	public InteractionResult place(BlockPlaceContext context) {
		ItemStack stack = context.getItemInHand();
		Player player = context.getPlayer();
		InteractionResult result = super.place(context);

		if (result.consumesAction() && player != null && player.hasInfiniteMaterials() && stack.has(Coffee.PAN_METAL)) {
			changeOne(player, stack, pan -> pan.remove(Coffee.PAN_METAL));
		}

		return result;
	}

	/** Whoever is sifting doesn't see the hand go down and up again because there is something new in the pan. */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
		return !player.isUsingItem();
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
		if (hit == null || !maySift(level, player, hit.getBlockPos())) {
			SIFTING.remove(player);
			return;
		}

		BlockPos pos = hit.getBlockPos();
		Sifting sifting = SIFTING.get(player);

		// Looking for deserts and groves around a river in every tick would be too much. And another pan starts over. Clients get a new stack whenever something in it changes.
		if (sifting == null || !sifting.pos.equals(pos) || sifting.pan != stack && !level.isClientSide()) {
			sifting = new Sifting(stack, pos.immutable(), Deposit.at(level, pos) != null || Deposit.canBeTooFarToSee(level, pos), used);
			SIFTING.put(player, sifting);
		}

		if (!sifting.canHaveMetal) {
			return;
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
			Deposit deposit = Deposit.at(level, pos);

			// Mods that protect land can refuse it.
			if (deposit != null && PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, null) && serverLevel.destroyBlock(pos, false, player)) {
				List<Deposit.Find> finds = deposit.sift(level.getRandom());

				if (!finds.isEmpty()) {
					finds.forEach(find -> keep(serverLevel, player, stack, pos, find));
					player.sendOverlayMessage(Component.translatable(getDescriptionId() + ".found", finds.stream().map(this::describe)
							.reduce((one, other) -> Component.translatable(getDescriptionId() + ".and", one, other)).orElseThrow()));
				}
			}
		}
	}

	private static @Nullable BlockHitResult lookedAt(Player player) {
		return ProjectileUtil.getHitResultOnViewVector(player, entity -> !entity.isSpectator() && entity.isPickable(), player.blockInteractionRange()) instanceof BlockHitResult hit
				&& hit.getType() == BlockHitResult.Type.BLOCK ? hit : null;
	}

	/** Whether someone could sift this block if there was metal in it. */
	private static boolean maySift(Level level, Player player, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL)) && player.mayBuild() && level.mayInteract(player, pos);
	}

	/** Puts it into the pan in the hand. What no longer fits falls down where the block was. */
	private static void keep(ServerLevel level, Player player, ItemStack stack, BlockPos pos, Deposit.Find find) {
		int fits = Math.min(find.count(), PanMetal.room(stack, find.metal()));

		if (fits > 0) {
			changeOne(player, stack, pan -> PanMetal.add(pan, find.metal(), fits));
		}

		if (fits < find.count()) {
			Block.popResource(level, pos, new ItemStack(find.metal().item, find.count() - fits));
		}

		if (find.metal() == Metal.FERRITE_DUST) {
			playSound(level, player, SoundEvents.BRUSH_SAND_COMPLETED, 1.3F);
		} else {
			playSound(level, player, SoundEvents.AMETHYST_CLUSTER_HIT, 1.1F + level.getRandom().nextFloat() * 0.1F);
		}

		if (find.metal().isIngot()) {
			playSound(level, player, SoundEvents.NOTE_BLOCK_BELL.value(), 1.6F);
		}
	}

	/** What is in a pan is in every pan of a stack. So whoever changes one of them keeps that one in the hand, and the others go into the inventory, where they must not land on it again. */
	private static void changeOne(Player player, ItemStack stack, Consumer<ItemStack> change) {
		ItemStack others = stack.split(stack.getCount() - 1);
		change.accept(stack);

		if (!others.isEmpty() && !player.level().isClientSide()) {
			player.getInventory().placeItemBackInInventory(others, Prediction.SERVER_ONLY);
		}
	}

	private static void playSound(ServerLevel level, Player player, SoundEvent sound, float pitch) {
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8F, pitch);
	}

	private Component describe(Deposit.Find find) {
		String key = getDescriptionId() + ".found." + find.metal().getSerializedName();
		return find.count() == 1 ? Component.translatable(key) : Component.translatable(key + "s", find.count());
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
		PanMetal metal = stack.get(Coffee.PAN_METAL);

		if (metal != null) {
			metal.stacks().forEach(piece -> lines.accept(Component.translatable(getDescriptionId() + ".holds", piece.getHoverName(), piece.getCount())));
		}

		for (String line : List.of(".dries", ".sifts", ".where")) {
			lines.accept(Component.translatable(getDescriptionId() + line).withStyle(ChatFormatting.GRAY));
		}
	}
}
