package qualityoflife.client.lightning;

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
import org.jspecify.annotations.Nullable;

import qualityoflife.lightning.BoltCharge;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.ThorsHammerItem;

/** How a player holds the hammer up to gather lightning, and then points it at whoever they shoot. All times are in ticks. */
public final class BoltPose {
	/** For how many ticks someone gathers lightning, and with which arm. */
	private static final RenderStateDataKey<Gathering> GATHERING = RenderStateDataKey.create(() -> "quality_of_life:bolt_charge");

	private static final float LIFT_TICKS = 6.0F;
	private static final float AIM_TICKS = 1.5F;
	/** Until then the hammer points at the target. */
	private static final float HOLD_TICKS = 5.0F;
	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;

	/** How much of each pose there is. The rest is how they stood before. */
	private final float raised;
	private final float aimed;
	/** The hammer shakes more and more. */
	private final float shake;
	private final float time;

	private record Gathering(HumanoidArm arm, float time) {
	}

	private BoltPose(float raised, float aimed, float shake, float time) {
		this.raised = raised;
		this.aimed = aimed;
		this.shake = shake;
		this.time = time;
	}

	private static BoltPose gathering(float time) {
		return new BoltPose(smooth(time / LIFT_TICKS), 0.0F, Math.min(time / HammerBolt.CHARGE_TICKS, 1.0F), time);
	}

	private static float timeSince(LivingEntity entity, BoltCharge charge, float partialTick) {
		return Math.max(entity.level().getGameTime() - charge.start() + partialTick, 0.0F);
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, ArmedEntityRenderState state, float partialTick) {
		BoltCharge charge = entity.getAttached(HammerBolt.CHARGING);

		if (charge != null) {
			state.setData(GATHERING, new Gathering(charge.hand().asArm(state.mainArm), timeSince(entity, charge, partialTick)));
		} else if (state.getData(GATHERING) != null) {
			state.setData(GATHERING, null);
		}
	}

	/** Returns null if this arm has nothing to do with lightning. */
	private static @Nullable BoltPose of(ArmedEntityRenderState state, HumanoidArm arm) {
		if (!(SmashPose.heldIn(state, arm).getItem() instanceof ThorsHammerItem)) {
			return null;
		}

		Gathering gathering = state.getData(GATHERING);

		if (gathering != null) {
			return gathering.arm == arm ? gathering(gathering.time) : null;
		}

		return shooting(state, arm);
	}

	private static @Nullable BoltPose shooting(ArmedEntityRenderState state, HumanoidArm arm) {
		LivingEntity.SwingDescription swing = state.currentSwing;

		if (swing == null || !swing.animation().equals(HammerBolt.SHOT) || swing.hand().asArm(state.mainArm) != arm) {
			return null;
		}

		// Haste makes the end come sooner.
		float time = state.swingAnimation * swing.durationTicks();
		float aim = smooth(time / AIM_TICKS);
		float rest = smooth((time - HOLD_TICKS) / Math.max(swing.durationTicks() - HOLD_TICKS, 1.0F));
		return new BoltPose(1.0F - aim, aim * (1.0F - rest), 0.0F, time);
	}

	private static float smooth(float value) {
		float clamped = Mth.clamp(value, 0.0F, 1.0F);
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}

	private float at(float before, float whenRaised, float whenAimed) {
		return before * (1.0F - this.raised - this.aimed) + whenRaised * this.raised + whenAimed * this.aimed;
	}

	private float shaking(float speed) {
		return this.shake * Mth.sin(this.time * speed);
	}

	/** What others see. Returns whether it is about a bolt. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		boolean found = false;

		for (HumanoidArm side : HumanoidArm.values()) {
			BoltPose pose = of(state, side);

			if (pose != null) {
				ModelPart arm = model.getArm(side);
				float inwards = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
				arm.xRot = pose.at(arm.xRot, -155.0F * Mth.DEG_TO_RAD, (state.xRot - 90.0F) * Mth.DEG_TO_RAD) + 0.03F * pose.shaking(2.3F);
				arm.yRot = pose.at(arm.yRot, 0.0F, inwards * -4.0F * Mth.DEG_TO_RAD + model.head.yRot);
				arm.zRot = pose.at(arm.zRot, inwards * 8.0F * Mth.DEG_TO_RAD, 0.0F) + 0.03F * pose.shaking(1.7F);
				found = true;
			}
		}

		return found;
	}

	/** The hammer in the hand of someone else: its head points up to the sky, then at the target. */
	public static void turnHammer(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		BoltPose pose = of(state, arm);

		if (pose != null) {
			stack.rotateDegrees(Axis.XP, pose.at(0.0F, -65.0F, -80.0F));
		}
	}

	/** What the player sees in front of them when they shoot. Returns whether they do. */
	public static boolean hold(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		BoltPose pose = SmashPose.heldIn(state, arm).getItem() instanceof ThorsHammerItem ? shooting(state, arm) : null;

		if (pose == null) {
			return false;
		}

		pose.move(stack, arm);
		return true;
	}

	/** What the player sees while they gather lightning. Called before the hand gets to its place, because the game only moves it any further when it swings. */
	public static void raise(InteractionHand hand, PoseStack stack) {
		Minecraft client = Minecraft.getInstance();
		Player player = client.player;
		BoltCharge charge = player == null ? null : player.getAttached(HammerBolt.CHARGING);

		if (charge == null || charge.hand() != hand) {
			return;
		}

		HumanoidArm arm = hand.asArm(player.getMainArm());
		float x = arm == HumanoidArm.RIGHT ? HAND_X : -HAND_X;
		stack.translate(x, HAND_Y, HAND_Z);
		gathering(timeSince(player, charge, client.getDeltaTracker().getGameTimeDeltaPartialTick(false))).move(stack, arm);
		stack.translate(-x, -HAND_Y, -HAND_Z);
	}

	private void move(PoseStack stack, HumanoidArm arm) {
		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		stack.translate(side * at(0.0F, 0.02F, -0.2F) + 0.006F * shaking(2.3F), at(0.0F, 0.22F, 0.12F) + 0.006F * shaking(1.7F), at(0.0F, 0.0F, -0.3F));
		stack.rotateDegrees(Axis.ZP, side * at(0.0F, 6.0F, 4.0F));
		stack.rotateDegrees(Axis.XP, at(0.0F, 12.0F, -62.0F));
	}
}
