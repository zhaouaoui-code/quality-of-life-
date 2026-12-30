package qualityoflife.lightning;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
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

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.SporeEffects;

/** Weapons that were charged at a tesla coil. Whoever they hit is stunned for a moment, until the charge is used up. */
public final class ChargedWeapons {
	/** How long someone is stunned: one and a half seconds. */
	public static final int SHOCK_TICKS = 30;
	/** How long a player can't be stunned again after that: three seconds. Otherwise the first blow would decide every fight. */
	public static final int RECOVERY_TICKS = 60;
	/** The game time from which on a player can be stunned again. */
	private static final AttachmentType<Long> RECOVERED_AT = AttachmentRegistry.create(QualityOfLife.id("recovered_at"));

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

	/** Whether a tesla coil can charge this. */
	public static boolean canCharge(ItemStack stack) {
		return stack.is(Lightning.CHARGEABLE);
	}

	/** A full charge lasts for half of the durability that the weapon has left. */
	public static int strikesFor(ItemStack stack) {
		return Math.max((stack.getMaxDamage() - stack.getDamageValue()) / 2, 1);
	}

	/** Charges a weapon. Returns false if it could not get any more strikes. */
	public static boolean charge(ItemStack stack) {
		int strikes = strikesFor(stack);
		LightningCharge charge = stack.get(Lightning.CHARGE);

		if (!canCharge(stack) || charge != null && charge.left() >= strikes) {
			return false;
		}

		stack.set(Lightning.CHARGE, new LightningCharge(strikes, strikes));
		return true;
	}

	/** Whether a charged weapon stuns this. Bosses only feel the blow, and so do players who have just been stunned. */
	public static boolean canShock(Entity entity) {
		return takesCharge(entity) && entity.isAlive();
	}

	private static boolean takesCharge(Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof ArmorStand) && !entity.is(SporeEffects.WARP_IMMUNE)
				&& !(entity instanceof Player player && isRecovering(player));
	}

	private static boolean isRecovering(Player player) {
		return player.level().getGameTime() < player.getAttachedOrElse(RECOVERED_AT, 0L);
	}

	/** Uses up a strike of the weapon if it is charged. Called for each blow of a player that really hurt someone. */
	public static void strike(ServerLevel level, ItemStack weapon, Entity target) {
		LightningCharge charge = weapon.get(Lightning.CHARGE);

		if (charge == null || !takesCharge(target)) {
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
			ShockArcs.show(level, target);
		}
	}

	/** Stuns someone, or starts over if they are stunned already. */
	public static void shock(ServerLevel level, LivingEntity target) {
		stun(target);

		// What it rides has to stop too, or it would carry it on.
		for (Entity vehicle = target.getVehicle(); vehicle != null; vehicle = vehicle.getVehicle()) {
			if (canShock(vehicle)) {
				stun((LivingEntity) vehicle);
			}
		}

		ShockArcs.show(level, target);
	}

	private static void stun(LivingEntity target) {
		target.addEffect(new MobEffectInstance(Lightning.SHOCKED, SHOCK_TICKS, 0, false, false, target instanceof Player));
		target.setDeltaMovement(Vec3.ZERO);

		if (target instanceof Player player) {
			player.stopUsingItem();
			player.setAttached(RECOVERED_AT, player.level().getGameTime() + SHOCK_TICKS + RECOVERY_TICKS);
		}
	}
}
