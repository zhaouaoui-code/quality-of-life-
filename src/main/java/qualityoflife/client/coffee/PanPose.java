package qualityoflife.client.coffee;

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

import qualityoflife.coffee.PanItem;

/** How a player holds the pan in front of them and shakes it while they pan for gold. */
public final class PanPose {
	/** With which arm someone sifts, and for how many ticks. */
	private static final RenderStateDataKey<Sifting> SIFTING = RenderStateDataKey.create(() -> "quality_of_life:sifting");

	private static final float LIFT_TICKS = 4.0F;
	/** There and back takes as long as the sound of it. */
	private static final float SPEED = Mth.TWO_PI / PanItem.SHAKE_TICKS;
	private static final float ARM_DEGREES = -52.0F;
	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;

	private record Sifting(HumanoidArm arm, float time) {
		float lift() {
			return Math.min(this.time / LIFT_TICKS, 1.0F);
		}

		float sway() {
			return lift() * Mth.sin(this.time * SPEED);
		}
	}

	private PanPose() {
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, ArmedEntityRenderState state, float partialTick) {
		if (entity instanceof Player player && PanItem.isSifting(player)) {
			state.setData(SIFTING, new Sifting(player.getUsedItemHand().asArm(state.mainArm), player.getTicksUsingItem(partialTick)));
		} else if (state.getData(SIFTING) != null) {
			state.setData(SIFTING, null);
		}
	}

	/** What others see: they hold it with both hands if the other one is empty. Returns whether they do. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Sifting sifting = state.getData(SIFTING);

		if (sifting == null) {
			return false;
		}

		move(model.getArm(sifting.arm), sifting.arm, sifting);

		if ((sifting.arm == HumanoidArm.RIGHT ? state.leftHandItemStack : state.rightHandItemStack).isEmpty()) {
			move(model.getArm(sifting.arm.getOpposite()), sifting.arm.getOpposite(), sifting);
		}

		return true;
	}

	private static void move(ModelPart arm, HumanoidArm side, Sifting sifting) {
		float inwards = side == HumanoidArm.RIGHT ? -1.0F : 1.0F;
		arm.xRot = Mth.lerp(sifting.lift(), arm.xRot, ARM_DEGREES * Mth.DEG_TO_RAD);
		arm.yRot = Mth.lerp(sifting.lift(), arm.yRot, inwards * 22.0F * Mth.DEG_TO_RAD) + 0.14F * sifting.sway();
		arm.zRot = Mth.lerp(sifting.lift(), arm.zRot, 0.0F);
	}

	/** The pan in the hand of someone else stays flat. */
	public static void turnPan(ArmedEntityRenderState state, HumanoidArm arm, PoseStack stack) {
		Sifting sifting = state.getData(SIFTING);

		if (sifting != null && sifting.arm == arm) {
			stack.rotateDegrees(Axis.XP, sifting.lift() * (ARM_DEGREES + 18.0F));
			stack.rotateDegrees(Axis.ZP, 7.0F * sifting.sway());
		}
	}

	/** What the player sees. Called before the hand gets to its place. */
	public static void raise(InteractionHand hand, PoseStack stack) {
		Minecraft client = Minecraft.getInstance();
		Player player = client.player;

		if (player == null || !PanItem.isSifting(player) || player.getUsedItemHand() != hand) {
			return;
		}

		HumanoidArm arm = hand.asArm(player.getMainArm());
		Sifting sifting = new Sifting(arm, player.getTicksUsingItem(client.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		stack.translate(side * HAND_X, HAND_Y, HAND_Z);
		stack.translate(side * -0.2F * sifting.lift() + 0.06F * sifting.sway(), 0.12F * sifting.lift(), -0.12F * sifting.lift());
		stack.rotateDegrees(Axis.ZP, 6.0F * sifting.sway());
		stack.rotateDegrees(Axis.XP, 12.0F * sifting.lift());
		stack.translate(side * -HAND_X, -HAND_Y, -HAND_Z);
	}
}
