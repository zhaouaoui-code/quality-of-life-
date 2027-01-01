package qualityoflife.lightning;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;
import qualityoflife.katana.Dash;
import qualityoflife.katana.Guard;

/** Players can't do anything with their hands while they are stunned, have two katanas crossed or dash with them. They still can look around and open their inventory. */
public final class ShockedPlayers {
	/** Before anything else that a click could do. */
	private static final Identifier FIRST = QualityOfLife.id("shocked_first");

	private ShockedPlayers() {
	}

	public static void initialize() {
		registerFirst(AttackEntityCallback.EVENT, (player, level, hand, entity, hit) -> refuse(player));
		registerFirst(AttackBlockCallback.EVENT, (player, level, hand, pos, side) -> refuse(player));
		registerFirst(UseEntityCallback.EVENT, (player, level, hand, entity, hit) -> refuse(player));
		registerFirst(UseBlockCallback.EVENT, (player, level, hand, hit) -> refuse(player));
		registerFirst(UseItemCallback.EVENT, (player, level, hand) -> refuse(player));
	}

	private static <T> void registerFirst(Event<T> event, T listener) {
		event.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		event.register(FIRST, listener);
	}

	private static InteractionResult refuse(Player player) {
		if (!ShockEffect.isShocked(player) && !Guard.isOn(player) && !Dash.holdsBack(player)) {
			return InteractionResult.PASS;
		}

		// Someone who did not know yet that they are stunned may already have seen an item leave their hand.
		if (player instanceof ServerPlayer serverPlayer) {
			serverPlayer.containerMenu.sendAllDataToRemote();
		}

		return InteractionResult.FAIL;
	}
}
