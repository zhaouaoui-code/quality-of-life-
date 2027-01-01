package qualityoflife.client.katana;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.katana.Guard;
import qualityoflife.katana.TwoKatanas;

/**
 * How somebody holds two katanas that are crossed like an X, for themselves and for everybody else. Everything is given for the right
 * hand, and the left one does the same the other way round. Angles are in degrees.
 */
public final class GuardPose {
	private static final AttachmentType<Motion> MOTION = AttachmentRegistry.create(QualityOfLife.id("crossing_katanas"));
	private static final RenderStateDataKey<Held> HELD = RenderStateDataKey.create(() -> "quality_of_life:crossed_katanas");

	/** How much higher the arms get in a tick, and how much lower. */
	private static final float UP = 0.4F;
	private static final float DOWN = 1.0F / 3.0F;
	/** When the time is over, they first shove whoever is there away, and then go back. */
	private static final float SHOVE = 1.0F / 5.0F;
	/** If the time is over on the server, there can still be so many ticks left here. */
	private static final int LATE = 4;
	/** How much of a push is left a tick later. */
	private static final float REST_OF_PUSH = 0.6F;
	/** In the last ticks they tremble, and one knows that it ends. */
	private static final int TREMBLES = 10;
	/** With so many ticks left, they have just begun. */
	private static final int NEW = Guard.TICKS - 10;

	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;
	/** Where it is for this, and how it is turned. */
	private static final Vector3f NEAR = new Vector3f(0.2F, -0.395F, -0.586F);
	private static final Quaternionf NEAR_TURN = turn(-32.7F, 9.5F, 47.2F);
	/** Around here it shoves, and there it is afterwards. */
	private static final Vector3f NEAR_SHOVE = new Vector3f(0.343F, -0.35F, -0.969F);
	private static final Quaternionf NEAR_SHOVE_TURN = turn(95.2F, -61.8F, -84.8F);
	private static final Vector3f NEAR_END = new Vector3f(0.684F, -0.411F, -0.818F);
	private static final Quaternionf NEAR_END_TURN = turn(32.4F, 24.1F, -71.5F);
	/** The blade of the main hand lies in front of the other one. */
	private static final float IN_FRONT = 0.045F;
	/** How far the arms of others are lifted. */
	private static final float ARM = -59.5F;
	/** How the katana lies in the hand of somebody else, compared to how the game puts it there. */
	private static final Vector3f FAR = new Vector3f(-0.072F, 0.011F, 0.085F);
	private static final Quaternionf FAR_TURN = turn(-26.7F, 53.6F, 33.0F);
	/** After the shove the arms are spread, and the blades point away to both sides. */
	private static final float SPREAD = 62.0F;
	private static final Quaternionf FAR_END_TURN = turn(0.0F, -40.0F, 0.0F);
	/** How much further somebody who lies reaches, in pixels. The head would be in the way of the blades. */
	private static final float STRETCH = 3.0F;
	/**
	 * How far the blades are crossed in front of the eyes and below them, in blocks. The game draws the player's own hands over everything
	 * else, so for them it is just above the crossing, and nearer than anybody who stands there.
	 */
	private static final Vec3 NEAR_CROSSING = new Vec3(0.0, -0.035, 0.3);
	private static final Vec3 FAR_CROSSING = new Vec3(0.0, -0.34, 0.5);

	/** What one sees of a player, tick by tick. */
	private static final class Motion {
		private float lift;
		private float lastLift;
		private float push;
		private float lastPush;
		private int hits;
		private int ticks = Guard.TICKS;
		private boolean shoves;
		private float shove;
		private float lastShove;
	}

	/**
	 * @param lift from 0 where the hands were to 1 in front of them
	 * @param push how much of the last hit there is
	 * @param shake how far the blades have trembled to one side, in degrees
	 * @param shove from 0 as long as they are crossed to 1 when they have shoved everybody away
	 */
	private record Held(float lift, float push, float shake, float shove) {
	}

	private GuardPose() {
	}

	private static Quaternionf turn(float yaw, float pitch, float roll) {
		return new Quaternionf().rotationYXZ(yaw * Mth.DEG_TO_RAD, pitch * Mth.DEG_TO_RAD, roll * Mth.DEG_TO_RAD);
	}

	public static void initialize() {
		// Before the time of the particles passes, so that one sees the sparks together with the push.
		ClientTickEvents.START_CLIENT_TICK.register(GuardPose::spark);
		ClientTickEvents.END_CLIENT_TICK.register(GuardPose::tick);
	}

	private static void tick(Minecraft client) {
		if (client.level != null && !client.isPaused()) {
			client.level.players().forEach(GuardPose::move);
		}
	}

	private static void move(Player player) {
		boolean isOn = Guard.isOn(player);
		Motion motion = player.getAttached(MOTION);
		Guard.Crossed crossed = player.getAttached(Guard.CROSSED);

		if (motion == null) {
			if (!isOn) {
				return;
			}

			motion = new Motion();
			player.setAttached(MOTION, motion);

			if (crossed != null) {
				motion.hits = crossed.hits();

				// Whoever comes near in the middle of it sees them as they are.
				if (crossed.end() - player.level().getGameTime() < NEW) {
					motion.lift = 1.0F;
				}
			}
		}

		motion.lastShove = motion.shove;

		if (isOn) {
			motion.shoves = true;
			motion.shove = 0.0F;
			motion.lastShove = 0.0F;
		} else if (motion.ticks > LATE || motion.shove >= 1.0F || player.isSwinging() || !TwoKatanas.holdsTwo(player)) {
			// It ended early, or there is something else to do already.
			motion.shoves = false;
		}

		if (!isOn && motion.shoves) {
			motion.shove = Math.min(motion.shove + SHOVE, 1.0F);
		}

		motion.lastLift = motion.lift;
		motion.lift = Mth.clamp(motion.lift + (isOn ? UP : motion.shoves ? 0.0F : -DOWN), 0.0F, 1.0F);
		motion.lastPush = motion.push;
		motion.push *= REST_OF_PUSH;
		motion.ticks--;

		if (crossed != null) {
			motion.ticks = (int) (crossed.end() - player.level().getGameTime());

			if (crossed.hits() > motion.hits) {
				motion.hits = crossed.hits();
				motion.push = 1.0F;
			}
		}

		if (!isOn && motion.lastLift == 0.0F) {
			player.removeAttached(MOTION);
		}
	}

	private static void spark(Minecraft client) {
		if (client.level == null || client.isPaused()) {
			return;
		}

		for (Player player : client.level.players()) {
			Motion motion = player.getAttached(MOTION);
			Guard.Crossed crossed = player.getAttached(Guard.CROSSED);

			if (motion != null && crossed != null && crossed.hits() > motion.hits) {
				spark(client, player);
			}
		}
	}

	/** A few sparks where the blades meet. */
	private static void spark(Minecraft client, Player player) {
		boolean isNear = player == client.player && client.options.getCameraType().isFirstPerson();
		// Others see them in front of the chest, no matter whether the player looks up or down.
		float pitch = isNear ? player.getXRot() : 0.0F;
		Vec3 ahead = Vec3.directionFromRotation(pitch, player.getYHeadRot());
		Vec3 up = Vec3.directionFromRotation(pitch - 90.0F, player.getYHeadRot());
		Vec3 side = ahead.cross(up);
		// The hands look the same with every field of view, and only from there the sparks do too.
		double distance = NEAR_CROSSING.z * Math.tan(0.5 * Camera.BASE_HUD_FOV * Mth.DEG_TO_RAD) / Math.tan(0.5 * client.gameRenderer.mainCamera().getFov() * Mth.DEG_TO_RAD);
		// Whoever walks takes them along.
		Vec3 walk = player.position().subtract(player.oldPosition());
		RandomSource random = player.getRandom();

		for (int i = 0; i < 9; i++) {
			Vec3 place;
			Vec3 way;

			if (isNear) {
				double aside = 2.0 * random.nextDouble() - 1.0;
				place = ahead.scale(distance).add(up.scale(NEAR_CROSSING.y + 0.02 * Math.abs(aside))).add(side.scale(0.03 * aside)).add(walk);
				way = side.scale(0.02 * (aside + random.nextDouble() - 0.5)).add(up.scale(0.012 + 0.022 * random.nextDouble())).add(walk);
			} else {
				place = ahead.scale(FAR_CROSSING.z * player.getScale()).add(up.scale(FAR_CROSSING.y * player.getScale()));
				way = side.scale(2.0 * random.nextDouble() - 1.0).add(up.scale(0.5 + random.nextDouble())).add(ahead.scale(random.nextDouble() - 0.3)).scale(0.11);
			}

			place = player.getEyePosition().add(place);
			player.level().addParticle(Guard.SPARK, place.x, place.y, place.z, way.x, way.y, way.z);
		}
	}

	private static float smooth(float value) {
		return value * value * (3.0F - 2.0F * value);
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, HumanoidRenderState state, float partialTick) {
		Motion motion = entity.getAttached(MOTION);

		if (motion == null) {
			if (state.getData(HELD) != null) {
				state.setData(HELD, null);
			}

			return;
		}

		// Whoever dashes right out of a block has them crossed for that already.
		float lift = smooth(Mth.lerp(partialTick, motion.lastLift, motion.lift)) * (1.0F - DashPose.lift(state));
		float ending = Mth.clamp((TREMBLES - motion.ticks + partialTick) / TREMBLES, 0.0F, 1.0F);
		float shove = 1.0F - (float) Math.pow(1.0F - Mth.lerp(partialTick, motion.lastShove, motion.shove), 1.6);
		float shake = ending == 0.0F ? 0.0F : 1.6F * (0.4F + 0.6F * ending) * (1.0F - shove) * Mth.sin((motion.ticks - partialTick) * 2.4F);
		state.setData(HELD, new Held(lift, Mth.lerp(partialTick, motion.lastPush, motion.push), shake, shove));

		if (!state.isPassenger) {
			// Their whole body faces whoever they look at.
			state.bodyRot += lift * state.yRot;
			state.yRot *= 1.0F - lift;
		}
	}

	private static float side(HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
	}

	private static Vector3f mirrored(Vector3f place, float side) {
		return new Vector3f(side * place.x, place.y, place.z);
	}

	private static Quaternionf mirrored(Quaternionf turn, float side) {
		return new Quaternionf(turn.x, side * turn.y, side * turn.z, turn.w);
	}

	/** What others see. Called when the game has moved everything else. */
	public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Held held = state.getData(HELD);

		if (held == null) {
			return;
		}

		float glide = state instanceof AvatarRenderState avatar && state.isFallFlying ? avatar.fallFlyingScale() : 0.0F;
		float lying = Math.max(state.swimAmount, glide);
		// Whoever swims or glides holds them ahead, where the top of their head points.
		float pitch = Mth.lerp(lying, ARM + 0.4F * Mth.clamp(state.xRot, -60.0F, 45.0F), ARM - 90.0F) - 5.0F * held.push;

		// Whoever sits somewhere only turns the upper half to them.
		float turn = state.isPassenger ? Mth.clamp(Mth.wrapDegrees(state.yRot), -75.0F, 75.0F) * Mth.DEG_TO_RAD : 0.0F;
		model.body.yRot = Mth.lerp(held.lift, model.body.yRot, turn);

		for (HumanoidArm side : HumanoidArm.values()) {
			ModelPart arm = model.getArm(side);
			float shoulder = -5.0F * side(side);
			float back = (side == state.mainArm ? -0.7F : 0.0F) + 1.3F * held.push;
			arm.x = Mth.lerp(held.lift, arm.x, shoulder * Mth.cos(turn) + back * Mth.sin(turn));
			arm.y -= held.lift * lying * STRETCH;
			arm.z = Mth.lerp(held.lift, arm.z, -shoulder * Mth.sin(turn) + back * Mth.cos(turn));
			arm.xRot = Mth.lerp(held.lift, arm.xRot, pitch * Mth.DEG_TO_RAD);
			float spread = side(side) * held.shove * SPREAD * Mth.DEG_TO_RAD;
			arm.yRot = Mth.lerp(held.lift, arm.yRot, turn + (1.0F - lying) * spread);
			arm.zRot = Mth.lerp(held.lift, arm.zRot, -lying * spread);
		}
	}

	/** The katana in the hand of somebody else. */
	public static void turnKatana(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		Held held = state.getData(HELD);

		if (held != null) {
			float side = side(arm);
			Quaternionf turn = mirrored(FAR_TURN, side).slerp(mirrored(FAR_END_TURN, side), held.shove).rotateX(held.shake * Mth.DEG_TO_RAD);
			stack.mulPose(new Matrix4f().translationRotate(mirrored(FAR, side).mul(held.lift * (1.0F - held.shove)), new Quaternionf().slerp(turn, held.lift)));
		}
	}

	/** Also for those who cross them to dash. */
	static float lift(@Nullable ArmedEntityRenderState state) {
		Held held = state == null ? null : state.getData(HELD);
		return Math.max(held == null ? 0.0F : held.lift, DashPose.lift(state));
	}

	/** What the player sees. Called before the hand gets to its place. */
	public static void raise(InteractionHand hand, @Nullable ArmedEntityRenderState state, PoseStack stack) {
		Held held = state == null ? null : state.getData(HELD);

		if (held == null) {
			return;
		}

		float side = side(hand.asArm(state.mainArm));
		Vector3f place = mirrored(new Vector3f(NEAR).lerp(NEAR_SHOVE, held.shove).lerp(new Vector3f(NEAR_SHOVE).lerp(NEAR_END, held.shove), held.shove), side)
				.add(0.0F, -0.015F * held.push, 0.06F * held.push - (hand == InteractionHand.MAIN_HAND ? IN_FRONT * (1.0F - held.shove) : 0.0F));
		Quaternionf near = new Quaternionf(NEAR_TURN).slerp(NEAR_SHOVE_TURN, held.shove).slerp(new Quaternionf(NEAR_SHOVE_TURN).slerp(NEAR_END_TURN, held.shove), held.shove);
		Quaternionf turn = new Quaternionf().rotationX(5.0F * held.push * Mth.DEG_TO_RAD).rotateZ(side * held.shake * Mth.DEG_TO_RAD).mul(mirrored(near, side));
		Vector3f rest = new Vector3f(side * HAND_X, HAND_Y, HAND_Z);
		stack.mulPose(new Matrix4f().translationRotate(rest.lerp(place, held.lift, new Vector3f()), new Quaternionf().slerp(turn, held.lift)).translate(rest.negate()));
	}

	/** Takes back as much of a swing as the hands are crossed already, so that it doesn't shake them. */
	public static void calm(@Nullable ArmedEntityRenderState state, PoseStack.Pose before, PoseStack stack) {
		float lift = lift(state);

		if (lift > 0.0F) {
			Matrix4f swing = new Matrix4f(before.pose()).invert().mul(stack.last().pose());
			stack.last().set(before);
			stack.mulPose(new Matrix4f().translationRotate(swing.getTranslation(new Vector3f()).mul(1.0F - lift), swing.getUnnormalizedRotation(new Quaternionf()).slerp(new Quaternionf(), lift)));
		}
	}

	/** The game lowers a hand after each hit. Here it comes up at once. */
	public static void bringUp(FirstPersonHandsAndItemsRenderState hands, @Nullable ArmedEntityRenderState state) {
		float lift = lift(state);
		hands.mainHandHeight = Mth.lerp(lift, hands.mainHandHeight, 1.0F);
		hands.oldMainHandHeight = Mth.lerp(lift, hands.oldMainHandHeight, 1.0F);
		hands.offHandHeight = Mth.lerp(lift, hands.offHandHeight, 1.0F);
		hands.oldOffHandHeight = Mth.lerp(lift, hands.oldOffHandHeight, 1.0F);
	}
}
