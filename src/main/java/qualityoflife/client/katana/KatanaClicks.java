package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import qualityoflife.katana.ExpectedStep;
import qualityoflife.katana.KatanaClick;
import qualityoflife.katana.KatanaNext;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.mixin.LastHitAccessor;

/** Moves the two katanas of the player as soon as they click, without waiting for the server. */
public final class KatanaClicks {
	private static ExpectedStep expected = new ExpectedStep();
	/** After death, and in another dimension, the client gets another player. */
	private static @Nullable LocalPlayer player;

	private KatanaClicks() {
	}

	public static void initialize() {
		SwingParticle.initialize();
		CutParticle.initialize();
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> expected = new ExpectedStep());
		ClientTickEvents.END_CLIENT_TICK.register(KatanaClicks::tick);
		ClientPlayNetworking.registerGlobalReceiver(KatanaNext.TYPE, (answer, context) -> expected.correct(answer, context.player().tickCount));
	}

	private static void tick(Minecraft client) {
		if (client.player != player || player != null && !TwoKatanas.holdsTwo(player)) {
			player = client.player;
			expected.startOver();
		}
	}

	/** Called right before the client tells the server that its player clicked at somebody. */
	public static void click(Player player, Entity target) {
		if (TwoKatanas.counts(player, target) && ClientPlayNetworking.canSend(KatanaClick.TYPE)) {
			KatanaClick click = expected.click(player.tickCount, ((LastHitAccessor) player).qualityOfLife$getAttackStrengthTicker());
			ClientPlayNetworking.send(click);
			player.swing(InteractionHand.MAIN_HAND, click.step().animation(), false);
		}
	}
}
