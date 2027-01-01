package qualityoflife.katana;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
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
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.mixin.LastHitAccessor;

/**
 * A katana in each hand: the clicks that hit someone follow a pattern. First comes a strike as with one katana, then a one-two, and
 * then another one-two. In a one-two the katana in the main hand hits everyone within reach, and a moment later the other one does.
 * Only the server knows about that. Clients see the other arm swing, and the slashes.
 */
public final class TwoKatanas {
	/** How many ticks the second hit of a one-two comes after the first one. */
	public static final int WAIT = 3;
	/** The next click goes on with the pattern if it comes so many ticks after the last one, or earlier. */
	public static final int PATIENCE = 30;
	/** Everyone gets to know how a player swings their arm. This is how they can tell that the first arm still has to finish its own swing. */
	public static final SwingAnimation SECOND_SWING = new SwingAnimation(SwingAnimationType.WHACK, 7);
	/** They fly nowhere. Their speed says where the player looks. */
	public static final SimpleParticleType SLASH_FROM_THE_RIGHT = registerParticle("katana_slash_from_the_right");
	public static final SimpleParticleType SLASH_FROM_THE_LEFT = registerParticle("katana_slash_from_the_left");

	/** A strike and two one-twos. */
	private static final int STEPS = 3;
	/** As much as the game asks for before a sword sweeps. */
	private static final float CHARGED = 0.9F;
	/** A click every 10 ticks instead of every 12.5. */
	private static final AttributeModifier FASTER = new AttributeModifier(QualityOfLife.id("two_katanas"), 0.4, AttributeModifier.Operation.ADD_VALUE);
	/** How much further away than for a click the target can be by then. */
	private static final double MORE_REACH = 1.5;
	/** As long as the time until somebody can be hurt again is longer than this, another blow of the same strength does nothing. */
	private static final int SAFE = 10;
	/** That is when the next click comes. On its way to the server it can lose a tick or two, and then it would do nothing. */
	private static final int EARLY = 2;
	/** How far below the eyes a katana slashes, and how steeply up or down. */
	private static final double BELOW_EYES = 0.65;
	private static final float STEEPEST = 60.0F;

	private static final AttachmentType<Pattern> PATTERNS = AttachmentRegistry.create(QualityOfLife.id("katana_pattern"));
	/** The second hits of a player that are still to come. More than one only if something makes them faster. */
	private static final AttachmentType<List<SecondHit>> SECOND_HITS = AttachmentRegistry.create(QualityOfLife.id("second_hits"));

	/** What one of the katanas does right now. */
	private static @Nullable Strike striking;

	/**
	 * How far the pattern of a player is.
	 *
	 * @param next what the next click is: 0 for a strike, 1 or 2 for a one-two
	 * @param time the age of the player at the last click that counted
	 */
	private record Pattern(int next, int time, ServerLevel level, ItemStack main, ItemStack off) {
		private boolean goesOnWith(ServerPlayer player) {
			int ticks = player.tickCount - this.time;
			return ticks >= 0 && ticks <= PATIENCE && player.level() == this.level && player.getMainHandItem() == this.main && player.getOffhandItem() == this.off;
		}
	}

	/**
	 * @param targets whom the first one hurt
	 * @param charge for how many ticks the player had waited before they clicked. The second hit is as strong as the first one.
	 * @param step which one-two it belongs to
	 * @param time the age of the player when it lands
	 */
	private record SecondHit(List<Entity> targets, ItemStack main, ItemStack off, int charge, int step, int time) {
	}

	/** One swing of one katana. */
	private static final class Strike {
		private final ServerPlayer player;
		private final boolean isOneTwo;
		private final boolean isSecond;
		private final List<Entity> hurt = new ArrayList<>();
		/** Whether the one that the player points at gets hit right now. */
		private boolean isAtCrosshair = true;

		private Strike(ServerPlayer player, boolean isOneTwo, boolean isSecond) {
			this.player = player;
			this.isOneTwo = isOneTwo;
			this.isSecond = isSecond;
		}
	}

	private TwoKatanas() {
	}

	/** For the particles, which have to be there before the game starts. */
	static void initialize() {
	}

	private static SimpleParticleType registerParticle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id(name), FabricParticleTypes.simple());
	}

	public static boolean holdsTwo(Player player) {
		return player.getMainHandItem().is(Katanas.KATANA) && player.getOffhandItem().is(Katanas.KATANA);
	}

	/**
	 * Called instead of every attack of a player.
	 *
	 * @param attack what the game does then
	 */
	public static void attack(ServerPlayer player, Entity target, Runnable attack) {
		// The others of a one-two are attacked one by one, and those are no clicks.
		if (striking != null || !holdsTwo(player) || player.getWeaponItem() != player.getMainHandItem()) {
			attack.run();
			return;
		}

		letThrough(target);
		boolean counts = player.getAttackStrengthScale(0.5F) > CHARGED && Foes.bodyOf(target) instanceof LivingEntity body && !(body instanceof ArmorStand);

		if (!counts) {
			attack.run();
			return;
		}

		Pattern pattern = player.getAttached(PATTERNS);
		int step = pattern != null && pattern.goesOnWith(player) ? pattern.next : 0;
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		int charge = ((LastHitAccessor) player).qualityOfLife$getAttackStrengthTicker();
		Strike strike = new Strike(player, step > 0, false);

		if (step == 0) {
			during(strike, attack);
		} else {
			List<Entity> others = WithinReach.of(player, Foes.bodyOf(target));
			during(strike, () -> attackAll(strike, attack, others, charge));
			finish(strike, main, EquipmentSlot.MAINHAND, step);
		}

		// Whoever clicks at a shield, or at someone who was hurt a moment ago, does the same again.
		if (!strike.hurt.isEmpty()) {
			player.setAttached(PATTERNS, new Pattern((step + 1) % STEPS, player.tickCount, player.level(), main, off));

			if (step > 0) {
				player.getAttachedOrCreate(SECOND_HITS, ArrayList::new).add(new SecondHit(List.copyOf(strike.hurt), main, off, charge, step, player.tickCount + WAIT + 1));
			}
		}
	}

	private static void during(Strike strike, Runnable action) {
		striking = strike;

		try {
			action.run();
		} finally {
			striking = null;
		}
	}

	/** Each of them as if the player had clicked on them, with the same force. */
	private static void attackAll(Strike strike, Runnable attack, List<Entity> others, int charge) {
		ServerPlayer player = strike.player;
		LastHitAccessor attacker = (LastHitAccessor) player;
		ItemStack katana = player.getMainHandItem();
		boolean wasSprinting = player.isSprinting();
		attack.run();
		boolean isSprinting = player.isSprinting();
		int afterwards = attacker.qualityOfLife$getAttackStrengthTicker();
		strike.isAtCrosshair = false;

		for (Entity other : others) {
			// Thorns can kill them in between.
			if (!player.isAlive() || player.getMainHandItem() != katana) {
				break;
			}

			if (other.isAlive() && Foes.bodyOf(other).isAlive()) {
				letThrough(other);
				player.setSprinting(wasSprinting);
				attacker.qualityOfLife$setAttackStrengthTicker(charge);
				player.attack(other);
			}
		}

		player.setSprinting(isSprinting);
		attacker.qualityOfLife$setAttackStrengthTicker(afterwards);
	}

	private static void letThrough(Entity target) {
		if (Foes.bodyOf(target) instanceof LivingEntity body && body.damageCooldownTime <= SAFE + EARLY) {
			body.damageCooldownTime = Math.min(body.damageCooldownTime, SAFE);
		}
	}

	/** The sound and the picture of one swing of a one-two, and it only wears the katana out once. */
	private static void finish(Strike strike, ItemStack katana, EquipmentSlot slot, int step) {
		ServerPlayer player = strike.player;

		if (strike.hurt.isEmpty()) {
			play(player, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0F);
			return;
		}

		// Wolves and goats help against the one that the player fights, and not against whoever stood there too.
		player.setLastHurtMob(strike.hurt.getFirst());
		play(player, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F + 0.1F * (2 * step - (strike.isSecond ? 0 : 1)));
		Vec3 look = Vec3.directionFromRotation(Mth.clamp(player.getXRot(), -STEEPEST, STEEPEST), player.getYRot());
		SimpleParticleType slash = (player.getMainArm() == HumanoidArm.RIGHT) != strike.isSecond ? SLASH_FROM_THE_RIGHT : SLASH_FROM_THE_LEFT;
		player.level().sendParticles(slash, player.getX(), player.getEyeY() - BELOW_EYES, player.getZ(), 0, look.x, look.y, look.z, 1.0);
		Weapon weapon = katana.get(DataComponents.WEAPON);

		if (weapon != null) {
			katana.hurtAndBreak(weapon.itemDamagePerAttack(), player, slot);

			if (katana.isEmpty() && player.getItemBySlot(slot) == katana) {
				player.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
	}

	/** Called when a hit of a player hurt something. */
	public static void onHit(Player player, Entity target) {
		if (isStriking(player)) {
			striking.hurt.add(target);
		}
	}

	/** In singleplayer the client asks too, at any time, but never about a player of the server. */
	private static boolean isStriking(Player player) {
		Strike strike = striking;
		return strike != null && strike.player == player;
	}

	/** Whether the player is in the middle of a one-two, which doesn't sweep and only wears its katana out at the end. */
	public static boolean isInOneTwo(Player player) {
		return isStriking(player) && striking.isOneTwo;
	}

	/** Each half of a one-two has one sound of its own. Only critical hits and the ones of somebody who sprints sound like themselves too. */
	public static boolean isHeard(Player player, SoundEvent sound) {
		return !isInOneTwo(player) || striking.isAtCrosshair && (sound == SoundEvents.PLAYER_ATTACK_CRIT || sound == SoundEvents.PLAYER_ATTACK_KNOCKBACK);
	}

	/** A swing makes as hungry as any other, however many it hits. */
	public static boolean makesHungry(Player player) {
		return !isInOneTwo(player) || striking.hurt.size() < 2;
	}

	/** Forgets how far the pattern is, and what is still to come. */
	static void startOver(ServerPlayer player) {
		player.removeAttached(PATTERNS);
		player.removeAttached(SECOND_HITS);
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

		Pattern pattern = player.getAttached(PATTERNS);

		// Whoever puts a katana away and takes it out again starts over.
		if (pattern != null && !pattern.goesOnWith(player)) {
			player.removeAttached(PATTERNS);
		}

		List<SecondHit> hits = player.getAttached(SECOND_HITS);

		if (hits == null) {
			return;
		}

		// After the credits the game makes another player out of this one. They get what was still to come, but their age starts over.
		hits.removeIf(hit -> hit.time > player.tickCount + WAIT + 1);

		while (!hits.isEmpty() && hits.getFirst().time <= player.tickCount) {
			SecondHit hit = hits.removeFirst();
			List<Entity> targets = hit.targets.stream().filter(target -> canLand(player, hit, target)).toList();

			if (!targets.isEmpty()) {
				land(player, hit, targets);
			}
		}
	}

	/** Not if one of the katanas went somewhere else in between, or the target did, or if somebody protects it from a click. */
	private static boolean canLand(ServerPlayer player, SecondHit hit, Entity target) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping()
				&& holdsTwo(player) && player.getMainHandItem() == hit.main && player.getOffhandItem() == hit.off
				&& target.isAlive() && Foes.bodyOf(target).isAlive() && target.level() == player.level()
				&& player.isWithinEntityInteractionRange(target, MORE_REACH)
				&& AttackEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, target, null) == InteractionResult.PASS;
	}

	/**
	 * For this moment the other katana is in the main hand, because that is where the game looks for whatever a weapon can do. Nobody
	 * notices the exchange.
	 */
	private static void land(ServerPlayer player, SecondHit hit, List<Entity> targets) {
		LastHitAccessor attacker = (LastHitAccessor) player;
		int charge = attacker.qualityOfLife$getAttackStrengthTicker();
		float damage = damageOf(player, hit);
		int slot = player.getInventory().getSelectedSlot();
		Strike strike = new Strike(player, true, true);
		exchangeHands(player.getInventory(), slot);

		try {
			attacker.qualityOfLife$setAttackStrengthTicker(hit.charge);
			during(strike, () -> {
				for (Entity target : targets) {
					if (player.isAlive() && player.getMainHandItem() == hit.off && target.isAlive()) {
						hitAgain(player, target, damage);
					}
				}
			});
		} finally {
			attacker.qualityOfLife$setAttackStrengthTicker(charge);
			exchangeHands(player.getInventory(), slot);
		}

		player.swing(InteractionHand.OFF_HAND, SECOND_SWING, true);
		finish(strike, hit.off, EquipmentSlot.OFFHAND, hit.step);
	}

	/** As if nothing had hit them a moment ago, and for whatever hits them next it was never there. */
	private static void hitAgain(ServerPlayer player, Entity target, float damage) {
		LivingEntity body = (LivingEntity) Foes.bodyOf(target);
		LastHitAccessor victim = (LastHitAccessor) body;
		int cooldown = body.damageCooldownTime;
		float lastHurt = victim.qualityOfLife$getLastHurt();
		boolean wasPushed = body.syncVelocity;

		try {
			body.damageCooldownTime = 0;
			player.stabAttack(EquipmentSlot.MAINHAND, target, damage, true, false, false);
		} finally {
			body.damageCooldownTime = cooldown;
			victim.qualityOfLife$setLastHurt(lastHurt);
			// Or a player who flies back from the first hit would stop in the air.
			body.syncVelocity = wasPushed;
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

	/** Exchanges whatever is there, so that nothing gets lost or doubled if the player died and dropped it. */
	private static void exchangeHands(Inventory inventory, int slot) {
		ItemStack main = inventory.getItem(slot);
		inventory.setItem(slot, inventory.getItem(Inventory.SLOT_OFFHAND));
		inventory.setItem(Inventory.SLOT_OFFHAND, main);
	}

	private static void play(ServerPlayer player, SoundEvent sound, float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0F, pitch);
	}

	/** Whether this is the second hit of somebody, which doesn't push its target out of their reach. */
	public static boolean isSecondHit(@Nullable DamageSource source) {
		Strike strike = striking;
		return strike != null && strike.isSecond && source != null && source.getEntity() == strike.player;
	}
}
