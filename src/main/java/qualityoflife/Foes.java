package qualityoflife;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Who gets hurt by something that hits everyone around it. */
public final class Foes {
	private Foes() {
	}

	/** Friends, pets and mounts are safe, and monsters don't hurt each other unless they fight. */
	public static boolean isFoe(@Nullable Entity attacker, LivingEntity entity) {
		if (entity == attacker || entity.isSpectator() || entity instanceof ArmorStand) {
			return false;
		}

		// Whoever threw it may have left, and nobody knows their friends any more.
		if (attacker == null) {
			return entity instanceof Enemy;
		}

		if (attacker instanceof Enemy) {
			return !(entity instanceof Enemy) || attacker instanceof Mob mob && mob.getTarget() == entity;
		}

		return !attacker.isAlliedTo(entity) && !attacker.isPassengerOfSameVehicle(entity)
				&& !(attacker instanceof Player player && entity instanceof Player other && !player.canHarmPlayer(other))
				&& !(entity instanceof OwnableEntity pet && pet.getOwner() == attacker);
	}

	/**
	 * Whom something that finds its way by itself may hit: monsters, whoever attacks its owner, and more of what it was meant for.
	 * Everyone else has nothing to fear, and neither have pets.
	 *
	 * @param prey what it was meant for
	 */
	public static boolean isWorthSeeking(@Nullable Entity attacker, LivingEntity entity, @Nullable EntityType<?> prey) {
		if (!(entity instanceof Mob mob)) {
			return false;
		}

		boolean attacks = attacker != null && mob.getTarget() == attacker;
		boolean isPrey = mob.getType() == prey && !(mob instanceof AbstractVillager);

		if (!attacks && (isSomeones(mob) || !isMonster(mob) && !isPrey)) {
			return false;
		}

		return attacker == null || !attacker.isAlliedTo(mob) && !attacker.isPassengerOfSameVehicle(mob);
	}

	/** Whoever attacks everybody, and not only those who have hurt or annoyed them, like endermen and piglins. */
	public static boolean isMonster(Entity entity) {
		return entity instanceof Enemy && !(entity instanceof NeutralMob) && !(entity instanceof AbstractPiglin);
	}

	private static boolean isSomeones(Mob mob) {
		return mob.hasCustomName() || mob.isLeashed() || mob instanceof OwnableEntity pet && pet.getOwnerReference() != null;
	}

	/** The whole dragon if this is one of its parts. */
	public static Entity bodyOf(Entity entity) {
		return entity instanceof EnderDragonPart part ? part.parentMob : entity;
	}
}
