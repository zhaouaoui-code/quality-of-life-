package qualityoflife.coffee;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Places the pan, and whoever holds it at a river near gold or iron pans in the water. Holding the button goes on with it. What it finds stays in the pan. */
public class PanItem extends BlockItem {
	/** As long as anyone holds the button. */
	private static final int USE_TICKS = 72000;

	public PanItem(Block block, Properties properties) {
		super(block, properties);
	}

	/** The game clicks on the bed of the river. Only whoever sneaks places the pan there. */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();

		if (player == null || context.isSecondaryUseActive()) {
			return super.useOn(context);
		}

		RiverWater river = RiverWater.before(player, context.getClickLocation());

		if (river != null) {
			return pan(player, context.getHand(), river);
		}

		return RiverWater.isBetweenWaves(player) ? surface(player) : super.useOn(context);
	}

	/** Called when nothing but water is near enough. */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player.isSecondaryUseActive()) {
			return super.use(level, player, hand);
		}

		RiverWater river = RiverWater.lookedAt(player);

		if (river != null) {
			return pan(player, hand, river);
		}

		return RiverWater.isBetweenWaves(player) ? surface(player) : super.use(level, player, hand);
	}

	/** Someone stands or swims in a river with their eyes just below the surface. They don't want to lose the pan to its bed, and nobody can pan from there. */
	private InteractionResult surface(Player player) {
		if (player instanceof ServerPlayer swimmer && mayPan(player, player.blockPosition())) {
			swimmer.sendOverlayMessage(Component.translatable(getDescriptionId() + ".below"));
		}

		return InteractionResult.FAIL;
	}

	/** Clients only know that the button is held. The server decides if there is anything to pan for. */
	private static InteractionResult pan(Player player, InteractionHand hand, RiverWater river) {
		if (!mayPan(player, river.pos())) {
			return InteractionResult.FAIL;
		}

		if (!player.isUsingItem()) {
			player.startUsingItem(hand);
		}

		return InteractionResult.CONSUME;
	}

	static boolean mayPan(Player player, BlockPos pos) {
		return player.mayBuild() && player.level().mayInteract(player, pos);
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

	/** Nobody sees the hand go down and up again because there is something new in the pan. */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
		return false;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return USE_TICKS;
	}

	/** It goes on being used without water to pan in. Or the next click of the held button could place it. */
	@Override
	public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (entity instanceof ServerPlayer player) {
			Panning.tick(player, stack, remaining == USE_TICKS);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
		if (entity instanceof ServerPlayer player) {
			player.removeAttached(Scoop.ATTACHMENT);
		}

		return super.releaseUsing(stack, level, entity, remaining);
	}

	/** Puts it into the pan in the hand, and says what it was. */
	static void keep(ServerPlayer player, ItemStack pan, List<Deposit.Find> finds) {
		finds.forEach(find -> keep(player, pan, find));
		player.sendOverlayMessage(Component.translatable(pan.getItem().getDescriptionId() + ".found", finds.stream().map(find -> describe(pan, find))
				.reduce((one, other) -> Component.translatable(pan.getItem().getDescriptionId() + ".and", one, other)).orElseThrow()));
	}

	/** What no longer fits falls down in front of the player. */
	private static void keep(ServerPlayer player, ItemStack pan, Deposit.Find find) {
		int fits = Math.min(find.count(), PanMetal.room(pan, find.metal()));

		if (fits > 0) {
			changeOne(player, pan, one -> PanMetal.add(one, find.metal(), fits));
		}

		if (fits < find.count()) {
			BlockPos front = BlockPos.containing(player.getEyePosition().add(Vec3.directionFromRotation(0.0F, player.getYRot())));
			Block.popResource(player.level(), front, new ItemStack(find.metal().item, find.count() - fits));
		}

		if (find.metal() == Metal.FERRITE_DUST) {
			playSound(player, SoundEvents.BRUSH_SAND_COMPLETED, 1.3F);
		} else {
			playSound(player, SoundEvents.AMETHYST_CLUSTER_HIT, 1.1F + player.getRandom().nextFloat() * 0.1F);
		}

		if (find.metal().isIngot()) {
			playSound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 1.6F);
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

	private static void playSound(ServerPlayer player, SoundEvent sound, float pitch) {
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8F, pitch);
	}

	private static Component describe(ItemStack pan, Deposit.Find find) {
		String key = pan.getItem().getDescriptionId() + ".found." + find.metal().getSerializedName();
		return find.count() == 1 ? Component.translatable(key) : Component.translatable(key + "s", find.count());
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
