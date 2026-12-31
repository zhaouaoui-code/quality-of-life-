package qualityoflife.lightning;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/**
 * Thor's Hammers don't drop when their owner dies. Two seconds after the owner is back, wherever that is, they come flying from
 * where the owner died, or so it looks: the way there may be long, and nobody is there to keep the world running.
 */
public final class ReturningHammers {
	/** How long the owner has to be back before they come, in ticks. */
	public static final int PAUSE = 40;
	/** How far away they appear, in blocks. */
	private static final double FARTHEST = 28.0;
	private static final double CLOSEST = 8.0;
	/** How much higher than the owner they appear, for each block that they are away. */
	private static final double CLIMB = 0.25;
	/** How far apart several of them fly, in degrees. */
	private static final float SPREAD = 12.0F;

	/** One hammer, and where in the inventory it was. */
	private record Kept(ItemStack hammer, int slot) {
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ItemStack.CODEC.fieldOf("hammer").forGetter(Kept::hammer),
				Codec.INT.fieldOf("slot").forGetter(Kept::slot)).apply(instance, Kept::new));
	}

	/** It is saved with the player, so nothing gets lost if they leave before they are back in the world. */
	private static final AttachmentType<List<Kept>> KEPT = AttachmentRegistry.create(QualityOfLife.id("kept_hammers"),
			builder -> builder.persistent(Kept.CODEC.listOf()).copyOnDeath());
	/** For how many ticks they have been back. */
	private static final AttachmentType<Integer> BACK_FOR = AttachmentRegistry.create(QualityOfLife.id("back_for"));

	private ReturningHammers() {
	}

	static void initialize() {
		ServerTickEvents.END_SERVER_TICK.register(server -> List.copyOf(server.getPlayerList().getPlayers()).forEach(ReturningHammers::tick));
	}

	/** Takes all hammers away from someone who is about to drop everything. */
	public static void keepAll(ServerPlayer player) {
		Inventory inventory = player.getInventory();

		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);

			if (isHammer(stack)) {
				inventory.setItem(slot, ItemStack.EMPTY);
				keep(player, stack, slot);
			}
		}

		// Or at the mouse pointer, or in a crafting table.
		AbstractContainerMenu menu = player.containerMenu;
		ItemStack carried = menu.getCarried();

		if (isHammer(carried)) {
			menu.setCarried(ItemStack.EMPTY);
			keep(player, carried, inventory.getSelectedSlot());
		}

		for (Slot slot : menu.slots) {
			ItemStack stack = slot.getItem();

			if (slot.container instanceof CraftingContainer && isHammer(stack)) {
				slot.set(ItemStack.EMPTY);
				keep(player, stack, inventory.getSelectedSlot());
			}
		}
	}

	private static boolean isHammer(ItemStack stack) {
		return stack.is(Lightning.THORS_HAMMER.asItem());
	}

	/** Keeps one for someone who is dead. */
	static void keep(ServerPlayer player, ItemStack hammer, int slot) {
		List<Kept> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
		kept.add(new Kept(hammer.copy(), slot));
		player.setAttached(KEPT, List.copyOf(kept));
		player.removeAttached(BACK_FOR);
	}

	/** Whether there are hammers on the way to them that nobody can see yet. */
	public static boolean isWaiting(ServerPlayer player) {
		return player.hasAttached(KEPT);
	}

	private static void tick(ServerPlayer player) {
		// Someone who still looks at the loading screen would miss it.
		if (!player.hasAttached(KEPT) || !player.isAlive() || player.isRemoved() || player.isSpectator() || !player.connection.hasClientLoaded()) {
			return;
		}

		int ticks = player.getAttachedOrElse(BACK_FOR, 0) + 1;

		if (ticks < PAUSE) {
			player.setAttached(BACK_FOR, ticks);
			return;
		}

		List<Kept> hammers = player.getAttachedOrElse(KEPT, List.of());
		player.removeAttached(KEPT);
		player.removeAttached(BACK_FOR);
		float way = findWay(player);
		double distance = findDistance(player);

		for (int i = 0; i < hammers.size(); i++) {
			// The first one in the middle, and the others beside it.
			float aside = (i % 2 == 0 ? -1.0F : 1.0F) * ((i + 1) / 2) * SPREAD;
			send(player, hammers.get(i), way + aside, distance);
		}

		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0F, 0.9F);
	}

	private static void send(ServerPlayer player, Kept kept, float way, double distance) {
		ServerLevel level = player.level();
		ThrownHammer hammer = new ThrownHammer(level, player, kept.hammer(), ThrownHammer.validSlot(kept.slot()));

		// Where nothing moves the hammer would not either.
		for (double from = distance; from >= CLOSEST / 2.0; from -= CLOSEST / 2.0) {
			Vec3 start = player.getEyePosition().add(Vec3.directionFromRotation(0.0F, way).scale(from)).add(0.0, from * CLIMB, 0.0);

			if (level.isPositionEntityTicking(BlockPos.containing(start)) && hammer.comeFrom(player, start)) {
				return;
			}
		}

		hammer.giveTo(player);
	}

	/** In which direction they died, in degrees, or right ahead if that is in another world or just here. */
	private static float findWay(ServerPlayer player) {
		Vec3 way = wayToDeath(player);
		return way == null || way.horizontalDistance() < 2.0 ? player.getYRot() : (float) Math.toDegrees(Mth.atan2(-way.x, way.z));
	}

	private static double findDistance(ServerPlayer player) {
		Vec3 way = wayToDeath(player);
		return way == null ? FARTHEST : Mth.clamp(way.horizontalDistance(), CLOSEST, FARTHEST);
	}

	private static @Nullable Vec3 wayToDeath(ServerPlayer player) {
		GlobalPos death = player.getLastDeathLocation().orElse(null);
		return death == null || death.dimension() != player.level().dimension() ? null : Vec3.atCenterOf(death.pos()).subtract(player.position());
	}
}
