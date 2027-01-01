package qualityoflife.katana;

import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/** What a katana leaves in the air for a moment, and how that sounds. None of it flies anywhere, so the speed of it says something else. */
public final class Slashes {
	/** The speed says where the player looks. */
	public static final SimpleParticleType SWING_FROM_THE_RIGHT = registerParticle("katana_swing_from_the_right");
	public static final SimpleParticleType SWING_FROM_THE_LEFT = registerParticle("katana_swing_from_the_left");
	/** The speed goes from the middle of a cut to its end. */
	public static final SimpleParticleType CUT = registerParticle("katana_cut");
	public static final SimpleParticleType LAST_CUT = registerParticle("katana_last_cut");

	/** How far below the eyes the swing is. */
	private static final double BELOW_EYES = 0.4;
	/** How steep the cuts are, and how high they sound. */
	private static final float[] STEEPNESS = {55.0F, 55.0F, 84.0F};
	private static final float[] PITCH = {1.5F, 1.7F, 1.95F};
	/** How near to the eyes a cut can be, and how far away it is if nobody is there. */
	private static final double NEAREST = 1.0;
	private static final double IN_THE_AIR = 2.2;

	private Slashes() {
	}

	/** They have to be there before the game starts. */
	static void initialize() {
	}

	private static SimpleParticleType registerParticle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id(name), FabricParticleTypes.simple());
	}

	/** Level in front of the player, from one side to the other. The game makes the sound. */
	static void swing(ServerPlayer player) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		SimpleParticleType type = player.getMainArm() == HumanoidArm.RIGHT ? SWING_FROM_THE_RIGHT : SWING_FROM_THE_LEFT;
		player.level().sendParticles(type, player.getX(), player.getEyeY() - BELOW_EYES * player.getScale(), player.getZ(), 0, look.x, look.y, look.z, 1.0);
	}

	/**
	 * Right in front of somebody, where the player sees it.
	 *
	 * @param number 0 for the cut of the main hand, 1 for the one of the other hand, and 2 for the last one
	 */
	static void cut(ServerPlayer player, Entity target, int number) {
		Vec3 eyes = player.getEyePosition();
		AABB box = target.getBoundingBox();
		Vec3 chest = new Vec3(box.getCenter().x, Mth.clamp(eyes.y - 0.3, box.minY + 0.5 * box.getYsize(), box.minY + 0.8 * box.getYsize()), box.getCenter().z);
		Vec3 way = chest.subtract(eyes);
		double distance = Math.max(way.length() - 0.5 * box.getXsize() - 0.25, NEAREST);
		draw(player, way.length() < 0.1 ? player.getLookAngle() : way.normalize(), distance, number);
		TwoKatanas.play(player, SoundEvents.PLAYER_ATTACK_SWEEP, PITCH[number]);
	}

	static void cutAir(ServerPlayer player, int number) {
		draw(player, player.getLookAngle(), IN_THE_AIR, number);
		TwoKatanas.play(player, SoundEvents.PLAYER_ATTACK_WEAK, PITCH[number]);
	}

	private static void draw(ServerPlayer player, Vec3 way, double distance, int number) {
		// Whoever looks straight up or down has no right and left there.
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 right = Math.abs(way.y) < 0.95 ? way.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : ahead.cross(new Vec3(0.0, 1.0, 0.0));
		Vec3 down = way.cross(right);
		float steepness = STEEPNESS[number] * Mth.DEG_TO_RAD;
		double side = (player.getMainArm() == HumanoidArm.RIGHT) == (number == 1) ? Math.cos(steepness) : -Math.cos(steepness);
		Vec3 cut = right.scale(side).add(down.scale(Math.sin(steepness))).scale(Mth.clamp(0.5 * distance, 0.6, 1.2));
		Vec3 place = player.getEyePosition().add(way.scale(distance));
		player.level().sendParticles(number == 2 ? LAST_CUT : CUT, place.x, place.y, place.z, 0, cut.x, cut.y, cut.z, 1.0);
	}
}
