package qualityoflife.client.katana;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.katana.TwoKatanas;

/**
 * With a katana in each hand the other arm begins to swing before the first one is back. The game only knows one swing at a time
 * and would let the first arm jump back, so here it finishes its swing.
 */
public final class TwoKatanasPose {
	/** How far the swing of the first arm is, from 0 to 1. */
	private static final RenderStateDataKey<Float> FIRST_SWING = RenderStateDataKey.create(() -> "quality_of_life:first_swing");
	/** The last swing that the main hand began, as it was when somebody last saw it. */
	private static final AttachmentType<Swing> LAST_SWING = AttachmentRegistry.create(QualityOfLife.id("last_swing"));

	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;

	private record Swing(float progress, float time, int ticks) {
	}

	private TwoKatanasPose() {
	}

	/** How far the swing of the main hand is while the other one swings already, or 0. */
	private static float firstSwing(LivingEntity entity, float partialTick) {
		LivingEntity.SwingDescription swing = entity.getCurrentSwing();
		float time = entity.tickCount + partialTick;

		if (swing == null) {
			return 0.0F;
		}

		if (swing.hand() == InteractionHand.MAIN_HAND) {
			entity.setAttached(LAST_SWING, new Swing(entity.getSwingAnimation(partialTick), time, swing.durationTicks()));
			return 0.0F;
		}

		Swing last = entity.getAttached(LAST_SWING);

		if (last == null || !swing.animation().equals(TwoKatanas.SECOND_SWING)) {
			return 0.0F;
		}

		float progress = last.progress + (time - last.time) / last.ticks;
		return progress < 1.0F ? progress : 0.0F;
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, ArmedEntityRenderState state, float partialTick) {
		float progress = firstSwing(entity, partialTick);

		if (progress > 0.0F) {
			state.setData(FIRST_SWING, progress);
		} else if (state.getData(FIRST_SWING) != null) {
			state.setData(FIRST_SWING, null);
		}
	}

	/** What others see. Called after the game moved the other arm, and does the same with the first one. */
	public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Float progress = state.getData(FIRST_SWING);

		if (progress == null) {
			return;
		}

		ModelPart arm = model.getArm(state.mainArm);
		float turn = 0.2F * Mth.sin(Mth.sqrt(progress) * Mth.TWO_PI) * (state.mainArm == HumanoidArm.RIGHT ? 1.0F : -1.0F);
		float shift = 5.0F * Mth.sin(turn);
		model.body.yRot += turn;
		model.rightArm.z += shift;
		model.leftArm.z -= shift;
		model.rightArm.yRot += turn;
		model.leftArm.yRot += turn;

		float rest = (1.0F - progress) * (1.0F - progress);
		float bow = Mth.sin(progress * Mth.PI);
		arm.xRot -= 1.2F * Mth.sin((1.0F - rest * rest) * Mth.PI) - 0.75F * bow * (model.head.xRot - 0.7F);
		arm.yRot += 2.0F * turn;
		arm.zRot -= 0.4F * bow;
	}

	/** What the player sees. Called before the hand gets to its place, because the game only moves it any further when it swings. */
	public static void raise(InteractionHand hand, @Nullable ArmedEntityRenderState state, PoseStack stack) {
		Float progress = state == null || hand != InteractionHand.MAIN_HAND ? null : state.getData(FIRST_SWING);

		if (progress == null) {
			return;
		}

		float side = state.mainArm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		float root = Mth.sqrt(progress);
		float bow = Mth.sin(root * Mth.PI);
		stack.translate(side * HAND_X, HAND_Y, HAND_Z);
		stack.translate(side * -0.4F * bow, 0.2F * Mth.sin(root * Mth.TWO_PI), -0.2F * Mth.sin(progress * Mth.PI));
		stack.rotateDegrees(Axis.YP, side * (45.0F - 20.0F * Mth.sin(progress * progress * Mth.PI)));
		stack.rotateDegrees(Axis.ZP, side * -20.0F * bow);
		stack.rotateDegrees(Axis.XP, -80.0F * bow);
		stack.rotateDegrees(Axis.YP, side * -45.0F);
		stack.translate(side * -HAND_X, -HAND_Y, -HAND_Z);
	}
}
