package qualityoflife.katana;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import qualityoflife.Foes;

/** Whom a cut can hit that looks for somebody by itself. */
final class WithinReach {
	/** How far from the surface of somebody a place on them is, as a part of their size. */
	private static final double INSET = 0.1;

	/** What a click can't get through. Plants that one walks through are not in the way of a blade. */
	private static final class Sight extends ClipContext {
		private Sight(Vec3 from, Vec3 to, Entity watcher) {
			super(from, to, Block.OUTLINE, Fluid.NONE, watcher);
		}

		@Override
		public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
			return state.getCollisionShape(level, pos).isEmpty() ? Shapes.empty() : super.getBlockShape(state, level, pos);
		}
	}

	private WithinReach() {
	}

	/** Everyone once, also those with several parts, and the nearest ones first. */
	static List<Entity> of(ServerPlayer player) {
		Vec3 eyes = player.getEyePosition();
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		Map<Entity, Entity> nearest = new LinkedHashMap<>();
		player.level().getEntities(player, new AABB(eyes, eyes).inflate(player.entityInteractionRange()), EntitySelector.CAN_BE_PICKED).stream()
				.filter(entity -> Foes.bodyOf(entity) instanceof LivingEntity body && body.isAlive() && !isSpared(player, body)
						&& !body.isInvulnerableTo(player.level(), player.damageSources().playerAttack(player)) && isAhead(eyes, ahead, entity.getBoundingBox()) && canHit(player, eyes, entity.getBoundingBox()))
				.sorted(Comparator.comparingDouble(entity -> entity.getBoundingBox().distanceToSqr(eyes)))
				.forEach(entity -> nearest.putIfAbsent(Foes.bodyOf(entity), entity));
		return List.copyOf(nearest.values());
	}

	/** Who only gets hit by somebody who points at them. */
	static boolean isSpared(Player player, LivingEntity entity) {
		return entity instanceof ArmorStand || entity instanceof AbstractVillager
				|| entity instanceof AbstractGolem && !(entity instanceof Enemy)
				|| entity instanceof OwnableEntity pet && pet.getOwnerReference() != null
				|| entity instanceof Leashable animal && animal.isLeashed()
				|| entity instanceof Player other && (other.hasInfiniteMaterials() || !player.canHarmPlayer(other))
				|| player.isAlliedTo(entity) || player.isPassengerOfSameVehicle(entity);
	}

	/** Whom a click only hits once, because their player can't have meant it. Whoever fights with the player is no friend. */
	static boolean isFriend(Player player, LivingEntity entity) {
		return isSpared(player, entity) && !(entity instanceof Mob mob && mob.getTarget() == player);
	}

	/** No more than a quarter turn to either side. Who stands on the player's head or below their feet is always there. */
	static boolean isAhead(Vec3 eyes, Vec3 ahead, AABB box) {
		return box.contains(eyes.x, box.getCenter().y, eyes.z) || box.getCenter().subtract(eyes).dot(ahead) >= 0.0;
	}

	/** Whether there is any place on them that is near enough and not behind a wall. */
	private static boolean canHit(Player player, Vec3 eyes, AABB box) {
		return player.isWithinEntityInteractionRange(box, 0.0) && canReach(player, eyes, box, player.entityInteractionRange());
	}

	/** Whether there is any place on them that is no further from the eyes than this and not behind a wall. */
	static boolean canReach(Player player, Vec3 eyes, AABB box, double reach) {
		AABB inside = box.deflate(INSET * box.getXsize(), INSET * box.getYsize(), INSET * box.getZsize());

		if (isOpen(player, eyes, new Vec3(Mth.clamp(eyes.x, inside.minX, inside.maxX), Mth.clamp(eyes.y, inside.minY, inside.maxY), Mth.clamp(eyes.z, inside.minZ, inside.maxZ)))) {
			return true;
		}

		for (int i = 0; i < 27; i++) {
			Vec3 place = new Vec3(Mth.lerp(i % 3 / 2.0, inside.minX, inside.maxX), Mth.lerp(i / 3 % 3 / 2.0, inside.minY, inside.maxY), Mth.lerp(i / 9 / 2.0, inside.minZ, inside.maxZ));

			if (place.closerThan(eyes, reach) && isOpen(player, eyes, place)) {
				return true;
			}
		}

		return false;
	}

	private static boolean isOpen(Player player, Vec3 eyes, Vec3 place) {
		return player.level().clip(new Sight(eyes, place, player)).getType() == HitResult.Type.MISS;
	}
}
