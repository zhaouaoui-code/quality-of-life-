package qualityoflife.katana;

import java.util.LinkedHashSet;
import java.util.Set;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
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
	/** How high a push can lift somebody, in blocks. */
	private static final double LOW = 1.25;
	/** Whoever is so near to the middle of the player gets pushed to where the player looks. */
	private static final double MIDDLE = 0.01;

	private GuardShove() {
	}

	static void shove(ServerPlayer player) {
		boolean moved = false;

		for (LivingEntity enemy : findEnemies(player)) {
			Entity body = enemy.getRootVehicle();

			// Whoever hit the blades a moment ago may still be in the air, and would come down soon. They fly as far as the others.
			if (!(enemy instanceof Player) && !body.isInWater() && !player.level().noCollision(body, body.getBoundingBox().expandTowards(0.0, -LOW, 0.0))) {
				body.setOnGround(true);
			}

			if (push(player, enemy, enemy.is(ConventionalEntityTypeTags.BOSSES) ? BOSS_STRENGTH : STRENGTH)) {
				Vec3 way = body.getDeltaMovement();
				body.setDeltaMovement(way.x, Math.min(way.y, UP), way.z);
				moved = true;
			}
		}

		if (moved) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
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
	private static boolean isEnemy(ServerPlayer player, LivingEntity entity) {
		if (entity instanceof Mob mob && mob.getTarget() == player) {
			return !mob.isLeashed() && !player.isAlliedTo(mob) && !player.isPassengerOfSameVehicle(mob);
		}

		return (entity instanceof Enemy || entity instanceof Player) && !WithinReach.isSpared(player, entity);
	}

	/** Like the knockback of a sword, and nobody takes it for an attack. Returns whether it moved them. */
	static boolean push(ServerPlayer player, LivingEntity enemy, double strength) {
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
		boolean moved = !body.getDeltaMovement().equals(before);
		body.syncVelocity |= moved;
		return moved;
	}
}
