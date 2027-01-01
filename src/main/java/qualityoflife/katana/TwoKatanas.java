package qualityoflife.katana;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.mixin.LastHitAccessor;

/**
 * A katana in each hand: whoever gets hit by the one in the main hand gets hit by the other one a moment later. Only the server
 * knows about that. Clients see the other arm swing.
 */
public final class TwoKatanas {
	/** How many ticks the second hit comes after the first one. */
	public static final int WAIT = 3;
	/** Everyone gets to know how a player swings their arm. This is how they can tell that the first arm still has to finish its own swing. */
	public static final SwingAnimation SECOND_SWING = new SwingAnimation(SwingAnimationType.WHACK, 7);

	/** A click every 10 ticks instead of every 12.5. */
	private static final AttributeModifier FASTER = new AttributeModifier(QualityOfLife.id("two_katanas"), 0.4, AttributeModifier.Operation.ADD_VALUE);
	/** How much further away than for a click the target can be by then. */
	private static final double MORE_REACH = 1.5;
	/**
	 * Nobody can be hurt again by the same blow within 10 ticks, which is when the next click comes. On its way to the server it can
	 * lose a tick or two, and then it would do nothing.
	 */
	private static final int EARLY = 2;

	/** The second hits of a player that are still to come. More than one only if the server is slow. */
	private static final AttachmentType<List<SecondHit>> SECOND_HITS = AttachmentRegistry.create(QualityOfLife.id("second_hits"));

	/** Who lands their second hit right now. */
	private static @Nullable ServerPlayer landing;

	/**
	 * @param charge for how many ticks the player had waited before they clicked. The second hit is as strong as the first one.
	 * @param time the age of the player when it lands
	 */
	private record SecondHit(Entity target, ItemStack main, ItemStack off, int charge, int time) {
	}

	private TwoKatanas() {
	}

	public static boolean holdsTwo(Player player) {
		return player.getMainHandItem().is(Katanas.KATANA) && player.getOffhandItem().is(Katanas.KATANA);
	}

	/** Called when a click of a player hurt something. Things that break or open from one click have enough of one. */
	public static void onHit(ServerPlayer player, Entity target, ItemStack weapon, int charge) {
		if (holdsTwo(player) && weapon == player.getMainHandItem() && Foes.bodyOf(target) instanceof LivingEntity body && !(body instanceof ArmorStand)) {
			player.getAttachedOrCreate(SECOND_HITS, ArrayList::new).add(new SecondHit(target, weapon, player.getOffhandItem(), charge, player.tickCount + WAIT + 1));
		}
	}

	/** Called in every tick of every player. */
	public static void tick(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);

		if (holdsTwo(player) != speed.hasModifier(FASTER.id())) {
			if (speed.hasModifier(FASTER.id())) {
				speed.removeModifier(FASTER);
			} else {
				speed.addTransientModifier(FASTER);
			}
		}

		List<SecondHit> hits = player.getAttached(SECOND_HITS);

		if (hits == null) {
			return;
		}

		// After the credits the game makes another player out of this one. They get what was still to come, but their age starts over.
		hits.removeIf(hit -> hit.time > player.tickCount + WAIT + 1);

		while (!hits.isEmpty() && hits.getFirst().time <= player.tickCount) {
			SecondHit hit = hits.removeFirst();

			if (canLand(player, hit)) {
				land(player, hit);
			}
		}
	}

	/** Not if one of the katanas went somewhere else in between, or the target did, or if somebody protects it from a click. */
	private static boolean canLand(ServerPlayer player, SecondHit hit) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping()
				&& holdsTwo(player) && player.getMainHandItem() == hit.main && player.getOffhandItem() == hit.off
				&& hit.target.isAlive() && Foes.bodyOf(hit.target).isAlive() && hit.target.level() == player.level()
				&& player.isWithinEntityInteractionRange(hit.target, MORE_REACH)
				&& AttackEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, hit.target, null) == InteractionResult.PASS;
	}

	/**
	 * For this moment the other katana is in the main hand, because that is where the game looks for whatever a weapon can do. It is
	 * a hit without a sweep, and nobody notices the exchange.
	 */
	private static void land(ServerPlayer player, SecondHit hit) {
		LivingEntity body = (LivingEntity) Foes.bodyOf(hit.target);
		LastHitAccessor attacker = (LastHitAccessor) player;
		LastHitAccessor victim = (LastHitAccessor) body;
		int charge = attacker.qualityOfLife$getAttackStrengthTicker();
		int cooldown = body.damageCooldownTime;
		float lastHurt = victim.qualityOfLife$getLastHurt();
		boolean wasPushed = body.syncVelocity;
		float damage = damageOf(player, hit);
		int slot = player.getInventory().getSelectedSlot();
		exchangeHands(player.getInventory(), slot);
		landing = player;

		try {
			attacker.qualityOfLife$setAttackStrengthTicker(hit.charge);
			boolean strong = player.getAttackStrengthScale(0.5F) > 0.9F;
			body.damageCooldownTime = 0;
			boolean hurt = player.stabAttack(EquipmentSlot.MAINHAND, hit.target, damage, true, false, false);
			player.swing(InteractionHand.OFF_HAND, SECOND_SWING, true);
			play(player, !hurt ? SoundEvents.PLAYER_ATTACK_NODAMAGE : strong ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK);
		} finally {
			landing = null;
			attacker.qualityOfLife$setAttackStrengthTicker(charge);
			exchangeHands(player.getInventory(), slot);
			body.damageCooldownTime = Math.max(cooldown - EARLY, 0);
			victim.qualityOfLife$setLastHurt(lastHurt);
			// Or a player who flies back from the first hit would stop in the air.
			body.syncVelocity = wasPushed;

			// The game takes away what a weapon in the main hand is good for when it breaks there. But that one is whole.
			if (hit.off.isEmpty() && player.getMainHandItem() == hit.main) {
				hit.main.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).addOrUpdateTransientModifier(modifier));
			}
		}
	}

	/** What the other katana would do in the main hand, which has an effect on what the player can do with it at the moment. */
	private static float damageOf(ServerPlayer player, SecondHit hit) {
		AttributeInstance damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, changed -> {
		});
		damage.replaceFrom(player.getAttribute(Attributes.ATTACK_DAMAGE));
		hit.main.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE)) {
				damage.removeModifier(modifier);
			}
		});
		hit.off.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE)) {
				damage.addOrUpdateTransientModifier(modifier);
			}
		});
		return (float) damage.getValue();
	}

	/** Exchanges whatever is there, so that nothing gets lost or doubled if the player died and dropped it, or if it broke. */
	private static void exchangeHands(Inventory inventory, int slot) {
		ItemStack main = inventory.getItem(slot);
		inventory.setItem(slot, inventory.getItem(Inventory.SLOT_OFFHAND));
		inventory.setItem(Inventory.SLOT_OFFHAND, main);
	}

	private static void play(ServerPlayer player, SoundEvent sound) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	/** Whether this is the second hit of somebody, which doesn't push its target out of their reach. */
	public static boolean isSecondHit(@Nullable DamageSource source) {
		return landing != null && source != null && source.getEntity() == landing;
	}
}
