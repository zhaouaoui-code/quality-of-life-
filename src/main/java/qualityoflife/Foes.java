package qualityoflife;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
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
}
