package qualityoflife.katana;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import qualityoflife.Foes;

/** Whoever lets crossed katanas down shoves the enemies in front of them back. It is a push and nothing else. */
final class GuardShove {
	/** In blocks, from the player to the nearest place on somebody. */
	private static final double REACH = 4.0;
	/** As far as the eyes can be away from somebody in reach. */
	private static final double SIGHT = 6.0;
	/** About 4 blocks on flat ground. */
	private static final double STRENGTH = 0.87;
	/** As much as from any hit. Bosses fly, and nothing would slow them down. */
	private static final double BOSS_STRENGTH = 0.4;
	/** A hit would lift them more than that, and they would fly over the heads of each other. */
	private static final double UP = 0.3;
	/** How high that lifts somebody who stands there, in blocks. */
	private static final double TOP = 0.7;
	/** How high a hit can lift somebody, in blocks. */
	private static final double LOW = 1.25;
	/** Whoever is so near to the middle of the player gets pushed to where the player looks. */
	private static final double MIDDLE = 0.01;

	private GuardShove() {
	}

	static void shove(ServerPlayer player) {
		Set<Entity> moved = new HashSet<>();

		for (LivingEntity enemy : findEnemies(player)) {
			Entity body = enemy.getRootVehicle();

			// Riders fly together with what carries them, and not once for each of them.
			if (moved.contains(body)) {
				continue;
			}

			double height = enemy instanceof Player || body.isInWater() ? LOW : heightOf(body);
			double up = UP;

			// Whoever was hit a moment ago may still be in the air, and would come down soon. They fly as far as the others, and not higher.
			if (height < LOW) {
				body.setOnGround(true);
				up *= Math.sqrt(Math.max(1.0 - height / TOP, 0.0));
			}

			if (push(player, enemy, enemy.is(ConventionalEntityTypeTags.BOSSES) ? BOSS_STRENGTH : STRENGTH, up)) {
				moved.add(body);
			}
		}

		if (!moved.isEmpty()) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
	}

	/** How far they are above the ground, or {@link #LOW} if it is further than that. */
	private static double heightOf(Entity body) {
		if (body.onGround()) {
			return 0.0;
		}

		AABB box = body.getBoundingBox();
		return -Shapes.collide(Direction.Axis.Y, box, body.level().getBlockCollisions(body, box.expandTowards(0.0, -LOW, 0.0)), -LOW);
	}

	private static Set<LivingEntity> findEnemies(ServerPlayer player) {
		Vec3 eyes = player.getEyePosition();
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		Set<LivingEntity> enemies = new LinkedHashSet<>();

		for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(REACH), EntitySelector.NO_SPECTATORS)) {
			AABB box = entity.getBoundingBox();

			if (Foes.bodyOf(entity) instanceof LivingEntity body && body.isAlive() && isEnemy(player, body)
					&& isNear(player, box) && WithinReach.isAhead(eyes, ahead, box) && WithinReach.canReach(player, eyes, box, SIGHT)) {
				enemies.add(body);
			}
		}

		return enemies;
	}

	private static boolean isNear(ServerPlayer player, AABB box) {
		double x = Mth.clamp(player.getX(), box.minX, box.maxX) - player.getX();
		double z = Mth.clamp(player.getZ(), box.minZ, box.maxZ) - player.getZ();
		double y = Math.max(0.0, Math.max(box.minY - player.getEyeY(), player.getY() - box.maxY));
		return x * x + y * y + z * z <= REACH * REACH;
	}

	/** Monsters, whoever is after the player right now, and players whom a sweep would hit. */
	static boolean isEnemy(ServerPlayer player, LivingEntity entity) {
		if (entity instanceof Mob mob && mob.getTarget() == player) {
			return !mob.isLeashed() && !player.isAlliedTo(mob) && !player.isPassengerOfSameVehicle(mob);
		}

		return (entity instanceof Enemy || entity instanceof Player) && !WithinReach.isSpared(player, entity);
	}

	/**
	 * Like the knockback of a sword, and nobody takes it for an attack.
	 *
	 * @param up how fast they go up at most, in blocks per tick
	 * @return whether it moved them
	 */
	static boolean push(ServerPlayer player, LivingEntity enemy, double strength, double up) {
		LivingEntity body = enemy;

		if (enemy.isPassenger()) {
			// A rider can't be pushed off, only together with the mob that carries them.
			if (enemy instanceof Player || !(enemy.getRootVehicle() instanceof Mob mount)) {
				return false;
			}

			body = mount;
		}

		Vec3 before = body.getDeltaMovement();
		Vec3 back = player.position().subtract(body.position()).horizontal();

		if (back.lengthSqr() < MIDDLE) {
			back = Vec3.directionFromRotation(0.0F, player.getYRot()).reverse();
		}

		body.knockback(strength, back.x, back.z, player.damageSources().playerAttack(player), 0.0F);
		Vec3 way = body.getDeltaMovement();

		if (way.equals(before)) {
			return false;
		}

		body.setDeltaMovement(way.x, Math.min(way.y, up), way.z);
		body.syncVelocity = true;
		return true;
	}
}
