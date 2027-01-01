package qualityoflife.client.katana;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import qualityoflife.katana.Katanas;
import qualityoflife.katana.Step;

/** Moves both arms and both katanas as in {@link KatanaMoves}, for the player and for everybody who sees them. */
public final class TwoKatanasPose {
	/** Where the game puts the right hand in front of the player, and how much lower it is right after a click. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;
	private static final float LOWERED = 0.6F;
	/** How far somebody who sneaks holds their arms down. */
	private static final float SNEAKING = 0.4F;
	/** In pixels, from the middle of the body. */
	private static final float SHOULDER = 5.0F;

	/** Where a hand holds the model of a katana, and how the blade lies in it: what the right of it is, its point and its edge. */
	private static final Vector3f GRIP = new Vector3f(2.9F, 3.1F, 8.0F).div(16.0F);
	private static final Matrix3f BLADE = new Matrix3f(new Vector3f(0.0F, 0.0F, 1.0F), new Vector3f(1.0F, 1.0F, 0.0F).normalize(), new Vector3f(-1.0F, 1.0F, 0.0F).normalize());

	/** What is going on with both hands. */
	private record Motion(Step step, float time) {
		static @Nullable Motion of(ArmedEntityRenderState state) {
			LivingEntity.SwingDescription swing = state.currentSwing;
			Step step = swing == null || !isKatana(state.rightHandItemStack) || !isKatana(state.leftHandItemStack) ? null : Step.of(swing.animation());
			// Whoever is fast moves their arms faster, and whoever is slow waits longer until the next click.
			return step == null ? null : new Motion(step, state.swingAnimation * Math.max(swing.durationTicks(), step.animation().duration()));
		}

		private static boolean isKatana(ItemStack stack) {
			return stack.is(Katanas.KATANAS);
		}

		private KatanaMoves.@Nullable Hand hand(ArmedEntityRenderState state, HumanoidArm arm, boolean isNear) {
			return KatanaMoves.find(this.step, this.time, arm == state.mainArm, arm == HumanoidArm.RIGHT, isNear);
		}
	}

	private TwoKatanasPose() {
	}

	/** What others see. Returns whether the player moves like that. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Motion motion = motionForOthers(state);

		if (motion == null) {
			return false;
		}

		float turn = KatanaMoves.turn(motion.step, motion.time) * (state.mainArm == HumanoidArm.RIGHT ? 1.0F : -1.0F);
		model.body.yRot = turn;
		model.rightArm.x = -SHOULDER * Mth.cos(turn);
		model.rightArm.z = SHOULDER * Mth.sin(turn);
		model.leftArm.x = SHOULDER * Mth.cos(turn);
		model.leftArm.z = -SHOULDER * Mth.sin(turn);

		for (HumanoidArm side : HumanoidArm.values()) {
			ModelPart arm = model.getArm(side);
			arm.yRot += turn;
			KatanaMoves.Hand hand = motion.hand(state, side, false);

			if (hand != null) {
				aim(arm, hand);
				// The game lowers them afterwards.
				arm.xRot -= state.isCrouching ? SNEAKING * hand.weight() : 0.0F;
			}
		}

		return true;
	}

	static void aim(ModelPart arm, KatanaMoves.Hand hand) {
		Vector3f way = hand.arm();
		Quaternionf aim = new Quaternionf().rotationZYX(0.0F, (float) Mth.atan2(way.x, -way.z), -(float) Math.acos(Mth.clamp(-way.y, -1.0F, 1.0F)));
		Vector3f angles = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot).slerp(aim, hand.weight()).getEulerAnglesZYX(new Vector3f());
		arm.xRot = angles.x;
		arm.yRot = angles.y;
		arm.zRot = angles.z;
	}

	/** Who swims or glides can't. */
	private static @Nullable Motion motionForOthers(ArmedEntityRenderState state) {
		return state instanceof HumanoidRenderState humanoid && humanoid.swimAmount == 0.0F && !humanoid.isFallFlying ? Motion.of(state) : null;
	}

	/** Turns the katana in the hand of somebody else. The root is where the player is drawn. */
	public static void turnKatana(ArmedEntityRenderState state, HumanoidArm arm, PoseStack.Pose root, PoseStack stack) {
		Motion motion = motionForOthers(state);
		KatanaMoves.Hand hand = motion == null ? null : motion.hand(state, arm, false);

		if (hand != null) {
			// Whoever crosses them in the middle of a cut doesn't finish it.
			turnKatana(hand, hand.weight() * (1.0F - GuardPose.lift(state)), root, stack);
		}
	}

	static void turnKatana(KatanaMoves.Hand hand, float weight, PoseStack.Pose root, PoseStack stack) {
		Matrix4f toRoot = new Matrix4f(root.pose()).invert().mul(stack.last().pose());
		Matrix4f katana = display(new Matrix4f(toRoot), 0.0F, 4.0F, 0.5F, 55.0F, 0.85F);
		Vector3f grip = katana.transformPosition(new Vector3f(GRIP));
		// Models are upside down.
		Quaternionf blade = new Quaternionf().rotationZ(Mth.PI).mul(hand.blade());
		Matrix4f turn = turn(katana, grip, blade, grip, weight);
		stack.mulPose(new Matrix4f(toRoot).invert().mul(turn).mul(toRoot));
	}

	/**
	 * What the player sees. Called before the hand gets to its place.
	 *
	 * @param lowered how far the game lowers the hand until the next click, from 0 to 1
	 */
	public static void raise(InteractionHand hand, @Nullable ArmedEntityRenderState state, float lowered, PoseStack stack) {
		KatanaMoves.Hand moved = state == null ? null : findNear(state, hand.asArm(state.mainArm));

		if (moved != null) {
			raise(hand.asArm(state.mainArm), moved, stack);
			stack.translate(0.0F, LOWERED * lowered * moved.weight(), 0.0F);
		}
	}

	static void raise(HumanoidArm arm, KatanaMoves.Hand moved, PoseStack stack) {
		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		Matrix4f katana = display(new Matrix4f().translate(side * HAND_X, HAND_Y, HAND_Z), side * 1.13F, 3.2F, 1.13F, 25.0F, 0.68F);
		Vector3f grip = katana.transformPosition(new Vector3f(GRIP));
		stack.mulPose(turn(katana, grip, moved.blade(), grip.lerp(moved.hilt(), moved.weight(), new Vector3f()), moved.weight()));
	}

	/** Whether the player sees the hand somewhere else than the game would put it. */
	public static boolean isMoving(ArmedEntityRenderState state, HumanoidArm arm) {
		return findNear(state, arm) != null;
	}

	private static KatanaMoves.@Nullable Hand findNear(ArmedEntityRenderState state, HumanoidArm arm) {
		Motion motion = Motion.of(state);
		return motion == null ? null : motion.hand(state, arm, true);
	}

	/** How the game holds anything with a handle. Both hands do it in the same way. */
	private static Matrix4f display(Matrix4f hand, float x, float y, float z, float turn, float scale) {
		return hand.translate(x / 16.0F, y / 16.0F, z / 16.0F).rotateXYZ(0.0F, -Mth.HALF_PI, turn * Mth.DEG_TO_RAD).scale(scale).translate(-0.5F, -0.5F, -0.5F);
	}

	/** Brings a katana by its grip to another place, and turns it there. */
	private static Matrix4f turn(Matrix4f katana, Vector3f grip, Quaternionf blade, Vector3f place, float weight) {
		Quaternionf now = katana.getUnnormalizedRotation(new Quaternionf()).mul(new Quaternionf().setFromNormalized(BLADE));
		Quaternionf turn = new Quaternionf(now).slerp(blade, weight).mul(now.conjugate());
		return new Matrix4f().translate(place).rotate(turn).translate(-grip.x, -grip.y, -grip.z);
	}
}
