package qualityoflife.client.coffee;

import java.util.Map;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.PanItem;
import qualityoflife.coffee.PanMetal;
import qualityoflife.coffee.Scoop;

/** How far someone is with their scoop, as one client sees it. The pan in their hands, the sand in it, the drops and the sounds all follow this one clock. */
final class Sifting {
	/** In singleplayer you are two players with the same number, one of the client and one of the server, so this must not use equals. */
	private static final Map<Player, Sifting> SIFTING = new MapMaker().weakKeys().makeMap();
	/** It takes this long to lift the pan up, to lower it again, and to get from one scoop to the next. */
	private static final int MOVE_TICKS = 5;
	/** Without any glint. */
	private static final int NEVER = -1000;

	private InteractionHand hand = InteractionHand.MAIN_HAND;
	/** What they are doing, or null if they have let go. */
	private @Nullable Scoop scoop;
	private double water;
	private int ticks;
	private PanMotion from = PanMotion.at(0.0F);
	private int lifted;
	private int liftedBefore;
	/** What is left when they let go falls out. */
	private int sand;
	private @Nullable PanMetal metal;
	private int glintTicks = NEVER;
	/** One bit for each place where there is something new in the pan. */
	private int found;
	/** Only for the one who holds the pan. */
	private final PanDrops drops = new PanDrops();

	static void initialize() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level != null && !client.isPaused()) {
				client.level.players().forEach(player -> tick(client, player));
			}
		});
	}

	/** Someone who holds a pan in the air, or null. */
	static @Nullable Sifting of(@Nullable LivingEntity entity) {
		Sifting sifting = entity instanceof Player player ? SIFTING.get(player) : null;
		return sifting != null && (sifting.lifted > 0 || sifting.liftedBefore > 0) ? sifting : null;
	}

	private static void tick(Minecraft client, Player player) {
		Scoop scoop = Scoop.of(player);
		Sifting sifting = SIFTING.get(player);

		if (sifting == null) {
			if (scoop == null) {
				return;
			}

			sifting = new Sifting();
			SIFTING.put(player, sifting);
		}

		sifting.goOn(client, player, scoop);

		if (sifting.scoop == null && sifting.lifted == 0 && sifting.liftedBefore == 0) {
			SIFTING.remove(player);
		}
	}

	private void goOn(Minecraft client, Player player, @Nullable Scoop next) {
		this.liftedBefore = this.lifted;
		this.drops.tick();

		if (next == null) {
			letGo(client, player);
			return;
		}

		PanMetal now = player.getUseItem().get(Coffee.PAN_METAL);

		if (!next.equals(this.scoop)) {
			if (this.scoop == null) {
				this.metal = now;
			}

			this.from = motion(1.0F);
			this.scoop = next;
			this.water = next.water().y;
			this.hand = player.getUsedItemHand();
			this.ticks = 0;
		} else if (this.ticks < Scoop.TICKS) {
			this.ticks++;
		}

		if (now != null && !now.equals(this.metal)) {
			this.found = placesOf(this.metal, now);
			this.glintTicks = 0;
		} else {
			this.glintTicks++;
		}

		this.metal = now;
		this.sand = PanMotion.sand(this.ticks);
		this.lifted = Math.min(this.lifted + 1, MOVE_TICKS);
		PanSpray.spray(client, player, next, this.ticks);
	}

	private void letGo(Minecraft client, Player player) {
		if (this.scoop != null) {
			if (this.sand > 0) {
				PanSpray.spill(client, player, this.scoop);
			}

			// The pan goes back from where it is.
			this.from = motion(1.0F);
			this.ticks++;
			this.scoop = null;
		}

		this.glintTicks = NEVER;
		this.sand = Math.max(this.sand - 1, 0);
		this.lifted = player.getItemInHand(this.hand).getItem() instanceof PanItem ? Math.max(this.lifted - 1, 0) : 0;
	}

	/** The places that show something new. Or one with the same metal, if there is no room for more. */
	private static int placesOf(@Nullable PanMetal before, PanMetal now) {
		int different = 0;
		int same = 0;

		for (int place = 0; place < PanBlockEntity.PLACES; place++) {
			Metal shown = now.shown(place);

			if (shown != null && now.pieces().get(shown) > (before == null ? 0 : before.pieces().getOrDefault(shown, 0))) {
				if (before == null || before.shown(place) != shown) {
					different |= 1 << place;
				} else {
					same |= 1 << place;
				}
			}
		}

		return different != 0 ? different : Integer.lowestOneBit(same);
	}

	InteractionHand hand() {
		return this.hand;
	}

	/** How high the water is. */
	double water() {
		return this.water;
	}

	/** From 0 in the hand to 1 in front of them. */
	float lift(float partialTick) {
		return Mth.smoothstep(Mth.lerp(partialTick, this.liftedBefore, this.lifted) / MOVE_TICKS);
	}

	private float time(float partialTick) {
		return this.scoop == null ? this.ticks : Math.min(this.ticks + partialTick, Scoop.TICKS);
	}

	PanMotion motion(float partialTick) {
		if (this.scoop == null) {
			return this.from;
		}

		float time = time(partialTick);
		return this.from.towards(PanMotion.at(time), Mth.smoothstep(Math.min(time / MOVE_TICKS, 1.0F)));
	}

	int sand(float partialTick) {
		return this.scoop == null ? this.sand : PanMotion.sand(time(partialTick));
	}

	float turn(float partialTick) {
		return PanMotion.turn(time(partialTick));
	}

	float glintTime(float partialTick) {
		return this.glintTicks + partialTick;
	}

	int found() {
		return this.found;
	}

	PanDrops drops() {
		return this.drops;
	}
}
