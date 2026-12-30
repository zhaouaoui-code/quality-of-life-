package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.ThorsHammerItem;

/** How a player lifts the hammer over their head and slams it into the ground. All times are in ticks. */
public final class SmashPose {
	/** When the hammer is at the top. */
	private static final float TOP = 3.0F;
	/** When it hits the ground, which is when the lightning of {@link GroundSlam#WINDUP} gets here. */
	private static final float HIT = 4.0F;
	/** Until then it stays on the ground. */
	private static final float HOLD = 7.0F;

	private final float up;
	private final float down;
	private final float back;

	private SmashPose(float time, float end) {
		float lift = Mth.clamp(time / TOP, 0.0F, 1.0F);
		float smash = Mth.clamp((time - TOP) / (HIT - TOP), 0.0F, 1.0F);
		float rest = Mth.clamp((time - HOLD) / Math.max(end - HOLD, 1.0F), 0.0F, 1.0F);
		this.up = 1.0F - (1.0F - lift) * (1.0F - lift);
		this.down = smash * smash;
		this.back = rest * rest * (3.0F - 2.0F * rest);
	}

	/** Returns null if this is no ground slam, or not one with this arm. */
	private static @Nullable SmashPose of(ArmedEntityRenderState state, HumanoidArm arm) {
		LivingEntity.SwingDescription swing = state.currentSwing;

		if (swing == null || !swing.animation().equals(GroundSlam.SMASH) || swing.hand().asArm(state.mainArm) != arm
				|| !(heldIn(state, arm).getItem() instanceof ThorsHammerItem)) {
			return null;
		}

		// Haste makes the end come sooner, but not the hit.
		return new SmashPose(state.swingAnimation * swing.durationTicks(), Math.min(swing.durationTicks(), GroundSlam.SMASH.duration()));
	}

	private static ItemStack heldIn(ArmedEntityRenderState state, HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? state.rightHandItemStack : state.leftHandItemStack;
	}

	/** From where it was, over what it is at the top and on the ground, back to where it was. */
	private float at(float before, float top, float ground) {
		return Mth.lerp(this.back, Mth.lerp(this.down, Mth.lerp(this.up, before, top), ground), before);
	}

	/** What others see. Returns whether it is a ground slam. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		if (state.currentSwing == null) {
			return false;
		}

		HumanoidArm arm = state.currentSwing.hand().asArm(state.mainArm);
		SmashPose pose = of(state, arm);

		if (pose == null) {
			return false;
		}

		pose.swing(model.getArm(arm), arm);

		// The other hand helps if it has nothing else to do.
		if (heldIn(state, arm.getOpposite()).isEmpty()) {
			pose.swing(model.getArm(arm.getOpposite()), arm.getOpposite());
		}

		if (!state.isCrouching && !state.isPassenger && !state.isFallFlying && state.swimAmount == 0.0F) {
			pose.bend(model);
		}

		return true;
	}

	private void swing(ModelPart arm, HumanoidArm side) {
		float inwards = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		arm.xRot = at(arm.xRot, -195.0F * Mth.DEG_TO_RAD, -26.0F * Mth.DEG_TO_RAD);
		arm.yRot = at(arm.yRot, 0.0F, inwards * -21.0F * Mth.DEG_TO_RAD);
		arm.zRot = at(arm.zRot, inwards * 10.0F * Mth.DEG_TO_RAD, 0.0F);
	}

	/** First a little back, and then over the hammer, like someone who sneaks. */
	private void bend(HumanoidModel<?> model) {
		float bend = at(0.0F, -0.25F, 1.45F);
		float lower = Math.max(bend, 0.0F);
		model.head.xRot += 0.2F * bend;
		model.head.y += 4.2F * lower;
		model.body.xRot += 0.5F * bend;
		model.body.y += 3.2F * lower;
		model.rightArm.y += 3.2F * lower;
		model.leftArm.y += 3.2F * lower;
		model.rightLeg.z += 4.0F * bend;
		model.leftLeg.z += 4.0F * bend;
	}

	/** The hammer in the hand of someone else: its head goes back, then down to the ground. */
	public static void turnHammer(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		SmashPose pose = of(state, arm);

		if (pose != null) {
			stack.rotateDegrees(Axis.XP, pose.at(0.0F, 25.0F, -129.0F));
			// Held further at its end.
			stack.translate(0.0F, pose.at(0.0F, 0.0F, 0.27F), 0.0F);
		}
	}

	/** What the player sees in front of them. Returns whether it is a ground slam. */
	public static boolean hold(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		SmashPose pose = of(state, arm);

		if (pose == null) {
			return false;
		}

		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		stack.translate(side * pose.at(0.0F, -0.18F, -0.35F), pose.at(0.0F, 0.62F, 0.04F), pose.at(0.0F, 0.12F, 0.08F));
		stack.rotateDegrees(Axis.ZP, side * pose.at(0.0F, 8.0F, 14.0F));
		stack.rotateDegrees(Axis.YP, side * pose.at(0.0F, 0.0F, 5.0F));
		stack.rotateDegrees(Axis.XP, pose.at(0.0F, 38.0F, -63.0F));
		return true;
	}
}
