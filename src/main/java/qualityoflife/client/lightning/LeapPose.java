package qualityoflife.client.lightning;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.ThorsHammerItem;

/** How a player points the hammer at the sky while it pulls them up. All times are in ticks. */
public final class LeapPose {
	/** For how many ticks someone is on their way up, and with which arm. */
	private static final RenderStateDataKey<Rising> RISING = RenderStateDataKey.create(() -> "quality_of_life:hammer_leap");

	private static final float LIFT_TICKS = 2.5F;
	/** At the top they take their arm down again. */
	private static final float LOWER_TICKS = 4.0F;
	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;

	private record Rising(HumanoidArm arm, float amount) {
	}

	/** Since when this client knows about a leap, in ticks of the player's life. */
	private record Seen(HammerLeap.Leap leap, float since) {
	}

	private static final Map<LivingEntity, Seen> SEEN = new WeakHashMap<>();

	private LeapPose() {
	}

	/** How much of the pose there is, from 0 to 1. */
	private static float amount(LivingEntity entity, HammerLeap.Leap leap, float partialTick) {
		float now = entity.tickCount + partialTick;
		Seen seen = SEEN.get(entity);

		// The news about it are late, and the arm must not jump to where it would be by now.
		if (seen == null || !seen.leap.equals(leap) || seen.since > now) {
			seen = new Seen(leap, now);
			SEEN.put(entity, seen);
		}

		float time = entity.level().getGameTime() - leap.start() + partialTick;
		float value = Math.min(Math.min((now - seen.since) / LIFT_TICKS, (HammerLeap.RISE_TICKS + 1.0F - time) / LOWER_TICKS), 1.0F);
		float clamped = Math.max(value, 0.0F);
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, ArmedEntityRenderState state, float partialTick) {
		HammerLeap.Leap leap = entity.getAttached(HammerLeap.LEAPING);

		if (leap != null) {
			state.setData(RISING, new Rising(leap.hand().asArm(state.mainArm), amount(entity, leap, partialTick)));
		} else if (state.getData(RISING) != null) {
			state.setData(RISING, null);
		}
	}

	/** What others see. Returns whether they are on their way up. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Rising rising = state.getData(RISING);

		if (rising == null || !holdsHammer(state, rising.arm)) {
			return false;
		}

		float amount = rising.amount;
		float inwards = rising.arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		SmashPose.applyLifted(model, state, rising.arm, 1.0F - amount);
		turn(model.getArm(rising.arm), amount, -178.0F, inwards * 6.0F);
		turn(model.getArm(rising.arm.getOpposite()), amount, 22.0F, inwards * -14.0F);

		if (!state.isPassenger && !state.isFallFlying && state.swimAmount == 0.0F) {
			// They hang on it, and their legs stay behind.
			turn(model.rightLeg, amount, 14.0F, 3.0F);
			turn(model.leftLeg, amount, 30.0F, -3.0F);
		}

		return true;
	}

	private static void turn(ModelPart part, float amount, float x, float z) {
		part.xRot = Mth.lerp(amount, part.xRot, x * Mth.DEG_TO_RAD);
		part.yRot = Mth.lerp(amount, part.yRot, 0.0F);
		part.zRot = Mth.lerp(amount, part.zRot, z * Mth.DEG_TO_RAD);
	}

	private static boolean holdsHammer(ArmedEntityRenderState state, HumanoidArm arm) {
		return SmashPose.heldIn(state, arm).getItem() instanceof ThorsHammerItem;
	}

	/** The hammer in the hand of someone else: its head points at the sky. Returns whether it does. */
	public static boolean turnHammer(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		Rising rising = state.getData(RISING);

		if (rising == null || rising.arm != arm || !holdsHammer(state, arm)) {
			return false;
		}

		stack.rotateDegrees(Axis.XP, Mth.lerp(rising.amount, SmashPose.tiltLifted(state, arm), -42.0F));
		return true;
	}

	/** Called when the hand of the player is in its place, except for what is left of lifting the hammer. Returns whether nothing else must move it. */
	public static boolean hold(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		Rising rising = state.getData(RISING);

		if (rising == null || rising.arm != arm || !holdsHammer(state, arm)) {
			return false;
		}

		SmashPose.holdLifted(state, arm, stack, 1.0F - rising.amount);
		return true;
	}

	/** What the player sees in front of them. Called before the hand gets to its place. */
	public static void raise(InteractionHand hand, PoseStack stack) {
		Minecraft client = Minecraft.getInstance();
		Player player = client.player;
		HammerLeap.Leap leap = player == null ? null : player.getAttached(HammerLeap.LEAPING);

		if (leap == null || leap.hand() != hand) {
			return;
		}

		float amount = amount(player, leap, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		float side = hand.asArm(player.getMainArm()) == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		stack.translate(side * HAND_X, HAND_Y, HAND_Z);
		stack.translate(side * -0.05F * amount, 0.34F * amount, -0.05F * amount);
		stack.rotateDegrees(Axis.ZP, side * 7.0F * amount);
		stack.rotateDegrees(Axis.XP, 8.0F * amount);
		stack.translate(side * -HAND_X, -HAND_Y, -HAND_Z);
	}
}
