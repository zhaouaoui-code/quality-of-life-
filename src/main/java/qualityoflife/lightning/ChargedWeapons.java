package qualityoflife.lightning;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.SporeEffects;

/** Weapons that were charged at a tesla coil. Whoever they hit is stunned for a moment, until the charge is used up. */
public final class ChargedWeapons {
	/** How long someone is stunned: one and a half seconds. */
	public static final int SHOCK_TICKS = 30;
	/** How long they can't be stunned again after that: three seconds. Otherwise the first blow would decide every fight. */
	public static final int RECOVERY_TICKS = 60;
	/** How long an electrified floor freezes someone: half a second. */
	public static final int FREEZE_TICKS = 10;
	/** The game time from which on someone can be stunned again. */
	private static final AttachmentType<Long> RECOVERED_AT = AttachmentRegistry.create(QualityOfLife.id("recovered_at"));
	/** The same for being frozen by a floor. */
	private static final AttachmentType<Long> THAWED_AT = AttachmentRegistry.create(QualityOfLife.id("thawed_at"));

	private ChargedWeapons() {
	}

	public static void initialize() {
		// Slimes and pufferfish hurt whoever touches them, even if they can't move.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !isBlowOfShocked(source));
		ShockedPlayers.initialize();
	}

	private static boolean isBlowOfShocked(DamageSource source) {
		return source.getDirectEntity() instanceof LivingEntity attacker && !source.is(DamageTypes.THORNS) && ShockEffect.isShocked(attacker);
	}

	/** Whether a tesla coil can charge this. Both enchantments and lightning would be too much for one weapon, and a broken one has to be repaired first. */
	public static boolean canCharge(ItemStack stack) {
		return stack.is(Lightning.CHARGEABLE) && !stack.isEnchanted() && !BrokenItems.isBroken(stack);
	}

	/** The charge that this weapon can use, or null. If it was enchanted after it was charged, its lightning sleeps, and so it does while it is broken. */
	public static @Nullable LightningCharge chargeOf(ItemStack stack) {
		return stack.isEnchanted() || BrokenItems.isBroken(stack) ? null : stack.get(Lightning.CHARGE);
	}

	/** A full charge lasts for half of the durability that the weapon has left. */
	public static int strikesFor(ItemStack stack) {
		return Math.max((stack.getMaxDamage() - stack.getDamageValue()) / 2, 1);
	}

	/** How much this weapon can hold. Hammers from before version 1.10.0 were full with less than that. */
	public static int fullChargeOf(ItemStack stack, LightningCharge charge) {
		return stack.getItem() instanceof ThorsHammerItem ? Math.max(charge.full(), ThorsHammerItem.MOST_SLAMS) : charge.full();
	}

	/** What the charge of a weapon is good for, and how much is left of it. */
	public static Component describe(ItemStack stack) {
		LightningCharge charge = stack.get(Lightning.CHARGE);
		String key = stack.getItem() instanceof ThorsHammerItem ? "ground_slams" : "lightning_strikes";
		return Component.translatable("tooltip.quality_of_life." + key, charge.left(), fullChargeOf(stack, charge));
	}

	/** Charges a weapon as much as one strike of lightning can. Returns false if it could not get any more strikes. */
	public static boolean charge(ItemStack stack) {
		if (stack.getItem() instanceof ThorsHammerItem) {
			return ThorsHammerItem.addSlams(stack, ThorsHammerItem.SLAMS_PER_STRIKE) > 0;
		}

		int strikes = strikesFor(stack);
		LightningCharge charge = stack.get(Lightning.CHARGE);

		if (!canCharge(stack) || charge != null && charge.left() >= strikes) {
			return false;
		}

		stack.set(Lightning.CHARGE, new LightningCharge(strikes, strikes));
		return true;
	}

	/** Whether a charged weapon stuns this. Bosses only feel the blow, and so does everyone who has just been stunned. */
	public static boolean canShock(Entity entity) {
		return takesCharge(entity) && entity.isAlive();
	}

	private static boolean takesCharge(Entity entity) {
		return isStunnable(entity) && entity.level().getGameTime() >= entity.getAttachedOrElse(RECOVERED_AT, 0L);
	}

	private static boolean isStunnable(Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof ArmorStand) && !entity.is(SporeEffects.WARP_IMMUNE);
	}

	/** Uses up a strike of the weapon if it is charged. Called for each blow of a player that really hurt someone. */
	public static void strike(ServerLevel level, ItemStack weapon, Entity target) {
		LightningCharge charge = chargeOf(weapon);

		// A hammer keeps its charge for the ground.
		if (charge == null || weapon.getItem() instanceof ThorsHammerItem || !takesCharge(target)) {
			return;
		}

		if (charge.left() > 1) {
			weapon.set(Lightning.CHARGE, new LightningCharge(charge.left() - 1, charge.full()));
		} else {
			weapon.remove(Lightning.CHARGE);
		}

		if (target.isAlive()) {
			shock(level, (LivingEntity) target);
		} else {
			// It died from the blow, and lightning still runs over it while it falls over.
			ShockArcs.show(level, target, SHOCK_TICKS);
		}
	}

	/** Stuns someone, or starts over if they are stunned already. */
	public static void shock(ServerLevel level, LivingEntity target) {
		stun(target);

		// What it rides has to stop too, or it would carry it on, even if it was stunned before.
		for (Entity vehicle = target.getVehicle(); vehicle != null; vehicle = vehicle.getVehicle()) {
			if (isStunnable(vehicle) && vehicle.isAlive()) {
				stun((LivingEntity) vehicle);
			}
		}

		ShockArcs.show(level, target, SHOCK_TICKS);
	}

	/**
	 * A short stun by an electrified floor, unless it or a weapon stunned them a moment ago. Weapons don't care about it:
	 * they still can stun whoever a floor has frozen.
	 *
	 * @param pause for how many ticks no floor can freeze them again after that. Otherwise nobody would get off it.
	 */
	static void freeze(ServerLevel level, LivingEntity target, int pause) {
		long now = level.getGameTime();

		if (takesCharge(target) && now >= target.getAttachedOrElse(THAWED_AT, 0L)) {
			stop(target, FREEZE_TICKS);
			target.setAttached(THAWED_AT, now + FREEZE_TICKS + pause);
			ShockArcs.show(level, target, FREEZE_TICKS);
		}
	}

	private static void stun(LivingEntity target) {
		stop(target, SHOCK_TICKS);
		target.setAttached(RECOVERED_AT, target.level().getGameTime() + SHOCK_TICKS + RECOVERY_TICKS);
	}

	private static void stop(LivingEntity target, int ticks) {
		target.addEffect(new MobEffectInstance(Lightning.SHOCKED, ticks, 0, false, false, target instanceof Player));
		target.setDeltaMovement(Vec3.ZERO);

		if (target instanceof Player player) {
			player.stopUsingItem();
		}
	}
}
