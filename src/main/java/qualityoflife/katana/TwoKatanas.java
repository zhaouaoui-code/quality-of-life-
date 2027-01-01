package qualityoflife.katana;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.mixin.LastHitAccessor;

/**
 * A katana in each hand: the clicks that land follow a pattern. First comes one big swing that sweeps, then two cuts, and then three.
 * A cut only hits one enemy. The first one of a click hits whoever the player points at, and every other one looks for somebody new.
 * If nobody is there, it hits the same one again, unless that is a friend.
 */
public final class TwoKatanas {
	/** How many ticks there are between two cuts. */
	public static final int WAIT = 3;
	/** The next click goes on with the pattern if it comes so many ticks after the last one, or earlier. */
	public static final int PATIENCE = 30;

	/** A click may take longer to the server than the one before it. If the client says that it was in time, it can be so many ticks later. */
	private static final int DELAY = 10;
	/** As much as the game asks for before a sword sweeps. */
	private static final float CHARGED = 0.9F;
	/** A click every 10 ticks instead of every 12.5. */
	private static final AttributeModifier FASTER = new AttributeModifier(QualityOfLife.id("two_katanas"), 0.4, AttributeModifier.Operation.ADD_VALUE);
	/** How much further away than for a click somebody can be who was hit by it already. */
	private static final double MORE_REACH = 1.5;
	/** As long as the time until somebody can be hurt again is longer than this, another blow of the same strength does nothing. */
	private static final int SAFE = 10;
	/** That is when the next click comes. On its way to the server it can lose a tick or two, and then it would do nothing, or be too weak. */
	private static final int EARLY = 2;
	/** So much weaker than a sword does a click push. */
	private static final double SOFTER = 1.0 / 3.0;
	/** Nobody is pushed further than until they are so close to the end of the player's reach, or the next click wouldn't get to them. */
	private static final double EDGE = 0.15;
	/** On flat ground this strength pushes somebody not quite one block. */
	private static final double ONE_BLOCK = 0.25;

	private static final AttachmentType<Pattern> PATTERNS = AttachmentRegistry.create(QualityOfLife.id("katana_pattern"));
	/** The clicks of a player with cuts that are still to come. More than one only if something makes them faster. */
	private static final AttachmentType<List<Click>> CLICKS = AttachmentRegistry.create(QualityOfLife.id("katana_clicks"));
	private static final AttachmentType<Heard> HEARD = AttachmentRegistry.create(QualityOfLife.id("katana_heard"));

	/** What one of the katanas does right now. */
	private static @Nullable Strike striking;

	/**
	 * How far the pattern of a player is.
	 *
	 * @param time the age of the player at the last click that counted
	 */
	private record Pattern(Step next, int time, ServerLevel level, ItemStack main, ItemStack off) {
		private boolean belongsTo(ServerPlayer player) {
			return ticks(player) >= 0 && ticks(player) <= PATIENCE + DELAY && holds(player, this.level, this.main, this.off);
		}

		private int ticks(ServerPlayer player) {
			return player.tickCount - this.time;
		}
	}

	/** What the client of a player said last about their clicks. */
	private static final class Heard {
		private int number;
		/** The click that comes next, or null if it came already. */
		private @Nullable KatanaClick click;
		/** The age of the player when the client said it. */
		private int time;
		private boolean waits;
		/** So many ticks can the next click have lost on its way. */
		private int spare = EARLY;
		/** The age of the player at the last click that the client had told of. */
		private int last;

		/** Returns what the client said about the click that comes now, or null if it said nothing. */
		private @Nullable KatanaClick take(ServerPlayer player) {
			KatanaClick taken = isNew(player) ? this.click : null;
			this.click = null;
			return taken;
		}

		private boolean isNew(ServerPlayer player) {
			return this.click != null && Math.abs(player.tickCount - this.time) <= 1;
		}

		/**
		 * A click only loses ticks on its way if the one before it took longer. So whoever says that they waited longer than they did gets
		 * no more out of it than these few ticks, once.
		 *
		 * @param ticks how long the player waited, as far as the server knows
		 * @param waited the same as their client says it
		 * @return what it is together with the lost ticks
		 */
		private int makeUp(ServerPlayer player, int ticks, int waited) {
			// The clicks since then that they didn't tell of, the weak ones, can have taken longer too.
			int lost = Math.min(this.spare + Math.max(player.tickCount - this.last - ticks, 0), EARLY);
			this.spare = Mth.clamp(lost + ticks - waited, 0, EARLY);
			this.last = player.tickCount;
			return Math.max(Math.min(waited, ticks + lost), ticks);
		}
	}

	/** A click that cuts more than once. */
	private static final class Click {
		private final ServerLevel level;
		private final ItemStack main;
		private final ItemStack off;
		private final Step step;
		/** For how many ticks the player had waited before they clicked. Every cut is as strong as the first one. */
		private final int charge;
		/** The age of the player. */
		private final int time;
		/** Whom its cuts went to, beginning with the one that the player pointed at. */
		private final List<Entity> hit = new ArrayList<>();
		/** Whom of them it hurt first. */
		private @Nullable Entity hurt;
		/**
		 * The one that the player pointed at gets no other cut than the first one. They are a friend, or somebody else had hurt them a
		 * moment ago, and the click is lost on them as it would be with a sword.
		 */
		private boolean hitsOnce;
		private int cuts = 1;

		private Click(ServerPlayer player, Entity aimed, Step step, int charge) {
			this.level = player.level();
			this.main = player.getMainHandItem();
			this.off = player.getOffhandItem();
			this.step = step;
			this.charge = charge;
			this.time = player.tickCount;
			this.hit.add(aimed);
			this.hitsOnce = WithinReach.isFriend(player, (LivingEntity) Foes.bodyOf(aimed));
		}

		private boolean hasHit(Entity entity) {
			return this.hit.stream().anyMatch(other -> Foes.bodyOf(other) == Foes.bodyOf(entity));
		}

		/** After the credits the game makes another player out of this one. They get what was still to come, but their age starts over. */
		private boolean goesOnWith(ServerPlayer player) {
			return player.tickCount >= this.time && player.isAlive() && !player.isSpectator() && !player.isSleeping() && !ShockEffect.isShocked(player)
					&& holds(player, this.level, this.main, this.off);
		}
	}

	/** One swing of one katana. */
	private static final class Strike {
		private final ServerPlayer player;
		/** Or null for a click that isn't part of the pattern. It is the one of a sword, and only pushes as softly as the others. */
		private final @Nullable Step step;
		/** Whether the click itself does it, and not one of the cuts after it. */
		private final boolean isFirst;
		private final boolean pushes;
		private boolean hasHurt;
		/** While the push of the enchantment and of a sprint comes on top of the one of every hit. */
		private boolean pushesOn;

		private Strike(ServerPlayer player, @Nullable Step step, boolean isFirst, boolean pushes) {
			this.player = player;
			this.step = step;
			this.isFirst = isFirst;
			this.pushes = pushes;
		}
	}

	private TwoKatanas() {
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(KatanaClick.TYPE, KatanaClick.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(KatanaNext.TYPE, KatanaNext.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(KatanaClick.TYPE, (click, context) -> hear(context.player(), click));
	}

	public static boolean holdsTwo(Player player) {
		return player.getMainHandItem().is(Katanas.KATANAS) && player.getOffhandItem().is(Katanas.KATANAS);
	}

	/** They cut like any two, but only two of the same can be crossed. */
	public static boolean holdsOneOfEach(Player player) {
		return holdsTwo(player) && !ItemStack.isSameItem(player.getMainHandItem(), player.getOffhandItem());
	}

	private static boolean holds(ServerPlayer player, ServerLevel level, ItemStack main, ItemStack off) {
		return holdsTwo(player) && player.level() == level && player.getMainHandItem() == main && player.getOffhandItem() == off;
	}

	/** Whether a click is part of the pattern, if it lands. */
	public static boolean counts(Player player, Entity target) {
		return holdsTwo(player) && player.getWeaponItem() == player.getMainHandItem() && !player.isSpectator()
				&& player.getAttackStrengthScale(0.5F) > CHARGED && Foes.bodyOf(target) instanceof LivingEntity body && !(body instanceof ArmorStand);
	}

	/** Called when a client says something about the click that comes next. */
	public static void hear(ServerPlayer player, KatanaClick click) {
		Heard heard = player.getAttachedOrCreate(HEARD, Heard::new);
		heard.number = click.number();
		heard.click = click;
		heard.time = player.tickCount;
		heard.waits = true;
	}

	/**
	 * What a click does that counts. If possible it is the same as its player saw.
	 *
	 * @param seen or null if that isn't known
	 */
	private static Step findStep(ServerPlayer player, @Nullable Step seen) {
		Pattern pattern = player.getAttached(PATTERNS);
		Step next = pattern != null && pattern.belongsTo(player) ? pattern.next : Step.SWING;
		return next == Step.SWING || seen == Step.SWING || seen != next && pattern.ticks(player) > PATIENCE ? Step.SWING : next;
	}

	/**
	 * Called instead of every attack of a player.
	 *
	 * @param attack what the game does then
	 */
	public static void attack(ServerPlayer player, Entity target, Runnable attack) {
		if (striking != null || !holdsTwo(player) || player.getWeaponItem() != player.getMainHandItem()) {
			attack.run();
			return;
		}

		LastHitAccessor attacker = (LastHitAccessor) player;
		Heard heard = player.getAttached(HEARD);
		KatanaClick seen = heard == null ? null : heard.take(player);
		int ticks = attacker.qualityOfLife$getAttackStrengthTicker();
		int charge = seen == null ? ticks : heard.makeUp(player, ticks, seen.waited());
		boolean isTooEarly = !letThrough(target, charge - ticks);
		attacker.qualityOfLife$setAttackStrengthTicker(charge);

		// If their client knows how to tell and doesn't, it was a weak one for the player, and their arms moved like that.
		if (!counts(player, target) || heard != null && seen == null) {
			during(new Strike(player, null, true, true), attack);
			return;
		}

		Step step = findStep(player, seen == null ? null : seen.step());
		Click click = new Click(player, target, step, charge);
		Strike strike = new Strike(player, step, true, true);
		player.swing(InteractionHand.MAIN_HAND, step.animation(), false);
		during(strike, attack);

		if (strike.hasHurt) {
			goOn(player, click, target);

			if (step != Step.SWING) {
				Slashes.cut(player, target, 0);
			}
		}

		if (step != Step.SWING) {
			click.hitsOnce |= isTooEarly && !strike.hasHurt;
			player.getAttachedOrCreate(CLICKS, ArrayList::new).add(click);
		}
	}

	/** Called for everybody that a click hurts. Whoever only hits a shield, or someone who was hurt a moment ago, does the same again. */
	private static void goOn(ServerPlayer player, Click click, Entity target) {
		if (click.hurt == null) {
			click.hurt = target;
			player.setAttached(PATTERNS, new Pattern(click.step.next(), click.time, click.level, click.main, click.off));
			tellClient(player);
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

	/**
	 * Returns whether the next hit of the same strength does something.
	 *
	 * @param lost how many ticks the click lost on its way
	 */
	private static boolean letThrough(Entity target, int lost) {
		if (Foes.bodyOf(target) instanceof LivingEntity body) {
			if (body.damageCooldownTime > SAFE + EARLY + lost) {
				return false;
			}

			body.damageCooldownTime = Math.min(body.damageCooldownTime, SAFE);
		}

		return true;
	}

	/** Called when a hit of a player hurt something. */
	public static void onHit(Player player) {
		if (isStriking(player)) {
			striking.hasHurt = true;
		}
	}

	/** In singleplayer the client asks too, at any time, but never about a player of the server. */
	private static boolean isStriking(Player player) {
		Strike strike = striking;
		return strike != null && strike.player == player;
	}

	private static boolean isCutting(Player player) {
		return isStriking(player) && striking.step != null && striking.step != Step.SWING;
	}

	/** Whether a hit of a player sweeps. The big swing always does, and cuts never do. */
	public static boolean sweeps(Player player, boolean normally) {
		return isStriking(player) && striking.step != null ? striking.step == Step.SWING : normally;
	}

	/** Called for everybody that a sweep of a player would hit. */
	public static boolean isSwept(Player player, Entity entity) {
		return !isStriking(player) || !(entity instanceof LivingEntity body) || !WithinReach.isSpared(player, body);
	}

	/** Called before the game shows the sweep of a player. Returns whether there is something else to see. */
	public static boolean showSwing(Player player) {
		if (!isStriking(player) || striking.step != Step.SWING) {
			return false;
		}

		Slashes.swing(striking.player);
		return true;
	}

	/** Cuts have a sound of their own. Critical ones, the ones of somebody who sprints, and the ones that do nothing, sound like themselves too. */
	public static boolean isHeard(Player player, SoundEvent sound) {
		return !isCutting(player) || sound == SoundEvents.PLAYER_ATTACK_CRIT || sound == SoundEvents.PLAYER_ATTACK_KNOCKBACK || sound == SoundEvents.PLAYER_ATTACK_NODAMAGE;
	}

	/** Every cut wears out the katana that makes it. The game only does that right as long as it is the one in the main hand. */
	public static boolean wearsOut(Player player) {
		return !isStriking(player) || striking.isFirst;
	}

	/** Forgets how far the pattern is, and what is still to come. */
	static void startOver(ServerPlayer player) {
		player.removeAttached(CLICKS);
		forget(player);
	}

	private static void forget(ServerPlayer player) {
		player.removeAttached(PATTERNS);
		tellClient(player);
	}

	/** At the end of the tick. */
	private static void tellClient(ServerPlayer player) {
		Heard heard = player.getAttached(HEARD);

		if (heard != null) {
			heard.waits = true;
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

		Pattern pattern = player.getAttached(PATTERNS);
		Heard heard = player.getAttached(HEARD);

		// Whoever puts a katana away and takes it out again starts over.
		if (pattern != null && !pattern.belongsTo(player)) {
			forget(player);
		}

		// The click comes right behind it, unless something stopped it.
		if (heard != null && heard.waits && !heard.isNew(player)) {
			heard.click = null;
			heard.waits = false;

			if (ServerPlayNetworking.canSend(player, KatanaNext.TYPE)) {
				ServerPlayNetworking.send(player, answer(player, heard.number));
			}
		}

		List<Click> clicks = player.getAttached(CLICKS);

		if (clicks != null) {
			clicks.removeIf(click -> !click.goesOnWith(player));

			for (Click click : List.copyOf(clicks)) {
				// The click came at the beginning of a tick, before the player got older.
				if (player.tickCount > click.time + click.cuts * WAIT && click.goesOnWith(player)) {
					cut(player, click);
				}
			}

			clicks.removeIf(click -> click.cuts >= click.step.hits());
		}
	}

	/** What comes after everything that the server has heard of until now. */
	public static KatanaNext answer(ServerPlayer player, int number) {
		Pattern pattern = player.getAttached(PATTERNS);
		return pattern == null ? new KatanaNext(number, Step.SWING, 0) : new KatanaNext(number, pattern.next, pattern.ticks(player));
	}

	private static void cut(ServerPlayer player, Click click) {
		int number = click.cuts++;
		Entity target = findTarget(player, click);

		if (target == null) {
			Slashes.cutAir(player, number);
			return;
		}

		boolean isNew = !click.hasHit(target);
		Strike strike = new Strike(player, click.step, false, isNew);
		EquipmentSlot slot = number % 2 == 0 ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		strike(strike, click, target, slot);

		if (isNew) {
			click.hit.add(target);
		}

		if (!strike.hasHurt) {
			play(player, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0F);
			return;
		}

		goOn(player, click, target);

		// Wolves and goats help against the one that the player fights, and not against whoever stood there too.
		if (click.hurt.isAlive()) {
			player.setLastHurtMob(click.hurt);
		}

		Slashes.cut(player, target, number);
		wearOut(player, slot == EquipmentSlot.MAINHAND ? click.main : click.off, slot);
	}

	/** Somebody new if possible, and the nearest one of them. */
	private static @Nullable Entity findTarget(ServerPlayer player, Click click) {
		for (Entity entity : WithinReach.of(player)) {
			if (!click.hasHit(entity) && isAllowed(player, entity)) {
				return entity;
			}
		}

		for (Entity entity : click.hitsOnce ? click.hit.subList(1, click.hit.size()) : click.hit) {
			if (entity.isAlive() && Foes.bodyOf(entity).isAlive() && entity.level() == player.level()
					&& player.isWithinEntityInteractionRange(entity, MORE_REACH) && isAllowed(player, entity)) {
				return entity;
			}
		}

		return null;
	}

	/** Whether nobody protects them from a click. */
	static boolean isAllowed(ServerPlayer player, Entity target) {
		return AttackEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, target, null) == InteractionResult.PASS;
	}

	/**
	 * If the other katana cuts, it is in the main hand for this moment, because that is where the game looks for whatever a weapon can do.
	 * Nobody notices the exchange.
	 */
	private static void strike(Strike strike, Click click, Entity target, EquipmentSlot slot) {
		ServerPlayer player = strike.player;
		LastHitAccessor attacker = (LastHitAccessor) player;
		boolean isOther = slot == EquipmentSlot.OFFHAND;
		float damage = isOther ? damageOfOther(player, click) : (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		int charge = attacker.qualityOfLife$getAttackStrengthTicker();
		int selected = player.getInventory().getSelectedSlot();

		if (isOther) {
			exchangeHands(player.getInventory(), selected);
		}

		try {
			attacker.qualityOfLife$setAttackStrengthTicker(click.charge);
			during(strike, () -> hit(strike, target, damage));
		} finally {
			attacker.qualityOfLife$setAttackStrengthTicker(charge);

			if (isOther) {
				exchangeHands(player.getInventory(), selected);
			}
		}
	}

	/** As if nothing had hit them a moment ago, and for whatever hits them next it was never there. */
	private static void hit(Strike strike, Entity target, float damage) {
		ServerPlayer player = strike.player;
		LivingEntity body = (LivingEntity) Foes.bodyOf(target);
		LastHitAccessor victim = (LastHitAccessor) body;
		int cooldown = body.damageCooldownTime;
		float lastHurt = victim.qualityOfLife$getLastHurt();
		boolean wasPushed = body.syncVelocity;
		Vec3 movement = target.getDeltaMovement();

		try {
			body.damageCooldownTime = 0;
			player.stabAttack(EquipmentSlot.MAINHAND, target, damage, true, false, false);

			if (strike.pushes && strike.hasHurt) {
				DamageSource source = player.damageSources().playerAttack(player);
				float knockback = ((LastHitAccessor) player).qualityOfLife$getKnockback(target, source);

				if (knockback > 0.0F) {
					player.causeExtraKnockback(target, knockback, movement, source, damage, false);
				}
			}
		} finally {
			body.damageCooldownTime = cooldown;
			victim.qualityOfLife$setLastHurt(lastHurt);

			// Or a player who flies back from the first hit would stop in the air.
			if (!strike.pushes) {
				body.syncVelocity = wasPushed;
			}
		}
	}

	private static void wearOut(ServerPlayer player, ItemStack katana, EquipmentSlot slot) {
		Weapon weapon = katana.get(DataComponents.WEAPON);

		if (weapon != null) {
			katana.hurtAndBreak(weapon.itemDamagePerAttack(), player, slot);

			if (katana.isEmpty() && player.getItemBySlot(slot) == katana) {
				player.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
	}

	/** What the other katana would do in the main hand, which has an effect on what the player can do with it at the moment. */
	private static float damageOfOther(ServerPlayer player, Click click) {
		AttributeInstance damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, changed -> {
		});
		damage.replaceFrom(player.getAttribute(Attributes.ATTACK_DAMAGE));
		click.main.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE)) {
				damage.removeModifier(modifier);
			}
		});
		click.off.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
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

	static void play(ServerPlayer player, SoundEvent sound, float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0F, pitch);
	}

	/** Called for every push. Returns how strong it is if it comes from a click, and a cut that hits somebody once more doesn't push them at all. */
	public static double soften(LivingEntity target, @Nullable DamageSource source, double strength) {
		Strike strike = striking;

		if (strike == null || source == null || source.getEntity() != strike.player) {
			return strength;
		}

		if (!strike.pushes) {
			return 0.0;
		}

		if (strike.pushesOn) {
			return strength;
		}

		ServerPlayer player = strike.player;
		double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(player.getEyePosition()));
		return Math.min(SOFTER * strength, ONE_BLOCK * Math.max(player.entityInteractionRange() - EDGE - distance, 0.0));
	}

	/**
	 * Called for what comes on top of that. The enchantment pushes as hard as it always does, and a sprint is as soft as the rest.
	 *
	 * @param push what the game does then, with the strength of both
	 */
	public static void pushOn(Player player, Entity target, DamageSource source, float strength, FloatConsumer push) {
		if (!isStriking(player)) {
			push.accept(strength);
			return;
		}

		float enchanted = ((LastHitAccessor) player).qualityOfLife$getKnockback(target, source);
		striking.pushesOn = true;

		try {
			push.accept(enchanted + (float) SOFTER * (strength - enchanted));
		} finally {
			striking.pushesOn = false;
		}
	}
}
