package qualityoflife.lightning;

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

import qualityoflife.mushroom.SporeEffects;

/** Weapons that were charged at a tesla coil. Mobs they hit are stunned for a moment, until the charge is used up. */
public final class ChargedWeapons {
	/** How long a mob is stunned: one and a half seconds. */
	public static final int SHOCK_TICKS = 30;

	private ChargedWeapons() {
	}

	public static void initialize() {
		// Slimes and pufferfish hurt whoever touches them, even if they can't move.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !isBlowOfShocked(source));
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

	/** Whether a charged weapon stuns this. Bosses only feel the blow. */
	public static boolean canShock(Entity entity) {
		return isMobThatShocks(entity) && entity.isAlive();
	}

	private static boolean isMobThatShocks(Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof Player) && !(entity instanceof ArmorStand)
				&& !entity.is(SporeEffects.WARP_IMMUNE);
	}

	/** Uses up a strike of the weapon if it is charged. Called for each blow of a player that really hurt someone. */
	public static void strike(ServerLevel level, ItemStack weapon, Entity target) {
		LightningCharge charge = weapon.get(Lightning.CHARGE);

		if (charge == null || !isMobThatShocks(target)) {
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

	/** Stuns a mob, or starts over if it is stunned already. */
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

	private static void stun(LivingEntity mob) {
		mob.addEffect(new MobEffectInstance(Lightning.SHOCKED, SHOCK_TICKS, 0, false, false, false));
		mob.setDeltaMovement(Vec3.ZERO);
	}
}
