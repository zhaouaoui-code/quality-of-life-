package qualityoflife.coffee;

import java.util.List;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** What a player with a pan in use is panning for. Only the server counts this. What everyone sees and hears begins with the {@link Scoop} that it sends. */
final class Panning {
	private static final AttachmentType<Panning> PANNING = AttachmentRegistry.create(QualityOfLife.id("panning"));
	/** Until the next scoop can begin. Letting go and clicking again doesn't make it any shorter. */
	private static final int REST_TICKS = Scoop.TICKS - Scoop.FIND_TICKS;
	/** People can read a message for this long before the next one comes. */
	private static final int READ_TICKS = 40;
	/** How often it looks again where there was nothing. */
	private static final int LOOK_TICKS = 10;

	/** What has sand in it, or null between two scoops. */
	private @Nullable ItemStack pan;
	private BlockPos water = BlockPos.ZERO;
	private @Nullable Deposit deposit;
	private int scoops;
	private int ticks;
	private int rest;
	private long found;
	private int untilLook;
	private int untilTold;
	/** Why there was no scoop, or null if the last message was another one. */
	private @Nullable String told;

	static void initialize() {
		// Whoever takes another item into the hand doesn't let go of this one in any other way.
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(player -> {
			if (player.hasAttached(Scoop.ATTACHMENT) && Scoop.of(player) == null) {
				player.removeAttached(Scoop.ATTACHMENT);
			}
		}));
	}

	/** Called in every tick in which a pan is in use. The first one comes with the click. */
	static void tick(ServerPlayer player, ItemStack pan, boolean first) {
		player.getAttachedOrCreate(PANNING, Panning::new).goOn(player, pan, first);
	}

	private void goOn(ServerPlayer player, ItemStack pan, boolean first) {
		if (first) {
			stop(player);
			this.untilLook = 0;
			this.untilTold = 0;

			// It only counts while the button is held.
			if (player.level().getGameTime() - this.found >= REST_TICKS) {
				this.rest = 0;
			}
		}

		this.rest = Math.max(this.rest - 1, 0);
		this.untilLook = Math.max(this.untilLook - 1, 0);
		this.untilTold = Math.max(this.untilTold - 1, 0);
		RiverWater river = RiverWater.lookedAt(player);

		if (river == null || !PanItem.mayPan(player, river.pos()) || this.pan != null && this.pan != pan) {
			stop(player);
		} else if (this.pan != null) {
			this.ticks++;

			if (this.ticks == Scoop.FIND_TICKS) {
				find(player);
			}
		} else if (this.rest == 0 && this.untilLook == 0) {
			begin(player, pan, river);
		}
	}

	private void begin(ServerPlayer player, ItemStack pan, RiverWater river) {
		this.deposit = Deposit.at(player.level(), river.pos());

		if (this.deposit == null) {
			refuse(player, ".nothing");
		} else if (RiverStretch.isEmpty(player.level(), river.pos())) {
			refuse(player, ".empty");
		} else {
			this.pan = pan;
			this.water = river.pos().immutable();
			this.ticks = 0;
			this.scoops++;
			player.setAttached(Scoop.ATTACHMENT, new Scoop(this.scoops, river.surface()));
		}
	}

	private void find(ServerPlayer player) {
		ItemStack pan = this.pan;
		this.pan = null;
		this.rest = REST_TICKS;
		this.found = player.level().getGameTime();

		// Someone else may have been faster.
		if (!RiverStretch.take(player.level(), this.water)) {
			refuse(player, ".empty");
			return;
		}

		List<Deposit.Find> finds = this.deposit.sift(player.getRandom());

		if (!finds.isEmpty()) {
			PanItem.keep(player, pan, finds);
			this.untilTold = READ_TICKS;
			this.told = null;
		}
	}

	private void refuse(ServerPlayer player, String why) {
		stop(player);
		this.untilLook = LOOK_TICKS;

		if (this.untilTold == 0 || this.told != null && !this.told.equals(why)) {
			player.sendOverlayMessage(Component.translatable(Coffee.PAN.getDescriptionId() + why));
			this.untilTold = READ_TICKS;
			this.told = why;
		}
	}

	private void stop(ServerPlayer player) {
		this.pan = null;
		player.removeAttached(Scoop.ATTACHMENT);
	}
}
