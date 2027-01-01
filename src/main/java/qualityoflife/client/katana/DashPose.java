package qualityoflife.client.katana;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import qualityoflife.QualityOfLife;
import qualityoflife.katana.Dash;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;
import qualityoflife.katana.TwoKatanas;

/**
 * How somebody looks who dashes: they lean far forward behind two crossed blades, tear them apart to both sides at the end, and
 * stay low for a moment. Everything is made for the right hand, and the left one does it as in a mirror. X points to the right, Y
 * up and Z back. The time is in ticks.
 */
public final class DashPose {
	private static final AttachmentType<Motion> MOTION = AttachmentRegistry.create(QualityOfLife.id("dashing_with_katanas"));
	private static final RenderStateDataKey<Held> HELD = RenderStateDataKey.create(() -> "quality_of_life:dashing_with_katanas");

	/** How long it takes to tear the blades apart, when the hands begin to go back after that, and how long that takes. */
	private static final float OPEN = 2.5F;
	private static final float HOLD = 7.5F;
	private static final float BACK = 4.0F;
	/** How much of it goes away in a tick if there is something else to do. */
	private static final float FADE = 0.5F;
	/** Whoever moves further than this in a tick walks again. */
	private static final double WALKS = 0.08;
	private static final int WALKS_AFTER = 3;

	/** Where the hands are as long as the blades are crossed, in the middle of the way to the sides, and there. */
	private static final Pose NEAR_CROSSED = new Pose(blade(-0.74F, 0.62F, -0.26F, 0.1F, 0.35F, -1.0F), new Vector3f(0.27F, -0.46F, -0.66F));
	private static final Pose NEAR_MIDDLE = new Pose(blade(0.35F, 0.45F, -0.82F, 0.6F, -0.1F, -0.8F), new Vector3f(0.46F, -0.45F, -0.8F));
	private static final Pose NEAR_OPEN = new Pose(blade(0.88F, 0.38F, -0.3F, 0.3F, 0.2F, -1.0F), new Vector3f(0.6F, -0.54F, -0.8F));
	private static final Pose FAR_CROSSED = new Pose(blade(-0.62F, 0.7F, -0.36F, 0.2F, 0.45F, -0.9F), new Vector3f(0.02F, -0.52F, -0.85F).normalize());
	private static final Pose FAR_MIDDLE = new Pose(blade(0.8F, 0.08F, -0.6F, 0.6F, 0.0F, 0.8F), new Vector3f(0.72F, -0.35F, -0.6F).normalize());
	private static final Pose FAR_OPEN = new Pose(blade(0.5F, 0.02F, 0.86F, -0.86F, 0.0F, 0.5F), new Vector3f(0.8F, -0.5F, 0.33F).normalize());
	/** The blade of the main hand lies in front of the other one, in blocks for the player and in pixels for others. */
	private static final float NEAR_IN_FRONT = 0.045F;
	private static final float FAR_IN_FRONT = 0.7F;

	/** How far the body leans forward, and the legs are apart, in degrees. */
	private static final float LEAN = 48.0F;
	private static final float FRONT_LEG = 62.0F;
	private static final float BACK_LEG = 58.0F;
	/** How much of that is left when the blades are apart. */
	private static final float AFTERWARDS = 0.86F;
	/** How much lower the hips are, how long the body is, and where the arms are on it, in pixels. */
	private static final float LOWER = 5.0F;
	private static final float BODY = 12.0F;
	private static final float SHOULDER_X = 5.0F;
	private static final float SHOULDER_Y = 2.0F;

	/** How much more one sees at the edges. */
	private static final float WIDER = 1.15F;
	private static final int STREAKS = 2;
	/** How far somebody reaches out of their box, in blocks. */
	private static final double ARMS = 0.7;

	/** What one sees of a player, tick by tick. */
	private static final class Motion {
		/** For how many ticks it has been going on, and since when it is over. */
		private int ticks;
		private int ticksAfter;
		private float fade;
		private float lastFade;
		private float walk;
		private float lastWalk;
	}

	/** @param place where the player sees the hilt, in blocks from their eyes, or where the arm of somebody else points */
	private record Pose(Quaternionf blade, Vector3f place) {
		private Pose to(Pose other, float progress) {
			return new Pose(new Quaternionf(this.blade).slerp(other.blade, progress), new Vector3f(this.place).lerp(other.place, progress));
		}
	}

	/**
	 * @param lift from 0 for how they always look to 1 for how they dash
	 * @param open from 0 as long as the blades are crossed to 1 when they point away to both sides
	 * @param legs the same as the first one, but for the legs, which can walk before the hands are back
	 */
	private record Held(float lift, float open, float legs) {
		private KatanaMoves.Hand hand(HumanoidArm arm, boolean isMain, boolean isNear) {
			Pose crossed = isNear ? NEAR_CROSSED : FAR_CROSSED;
			Pose middle = isNear ? NEAR_MIDDLE : FAR_MIDDLE;
			Pose open = isNear ? NEAR_OPEN : FAR_OPEN;
			Pose pose = this.open < 0.5F ? crossed.to(middle, 2.0F * this.open) : middle.to(open, 2.0F * this.open - 1.0F);

			if (isNear && isMain) {
				pose.place.z -= NEAR_IN_FRONT * (1.0F - this.open);
			}

			KatanaMoves.Hand hand = new KatanaMoves.Hand(this.lift, pose.blade, pose.place, pose.place);
			return arm == HumanoidArm.RIGHT ? hand : hand.mirrored();
		}
	}

	private DashPose() {
	}

	/** How a blade lies that points there, with its edge as near as possible to the other direction. */
	private static Quaternionf blade(float x, float y, float z, float edgeX, float edgeY, float edgeZ) {
		Vector3f point = new Vector3f(x, y, z).normalize();
		Vector3f edge = new Vector3f(edgeX, edgeY, edgeZ);
		edge.sub(new Vector3f(point).mul(edge.dot(point))).normalize();
		return new Quaternionf().setFromNormalized(new Matrix3f(point.cross(edge, new Vector3f()), point, edge));
	}

	public static void initialize() {
		ClientTickEvents.END_CLIENT_TICK.register(DashPose::tick);
	}

	private static void tick(Minecraft client) {
		if (client.level != null && !client.isPaused()) {
			client.level.players().forEach(DashPose::move);
		}
	}

	private static void move(Player player) {
		boolean isOn = Dash.isOn(player);
		Motion motion = player.getAttached(MOTION);

		if (motion == null || isOn && motion.ticksAfter > 0) {
			if (!isOn) {
				return;
			}

			motion = new Motion();
			player.setAttached(MOTION, motion);
		}

		Vec3 way = player.position().subtract(player.xo, player.yo, player.zo);
		motion.lastFade = motion.fade;
		motion.lastWalk = motion.walk;

		if (isOn) {
			if (++motion.ticks > DashWay.CROSS_TICKS) {
				leaveStreaks(player, way);
			}

			return;
		}

		motion.ticksAfter++;

		if (motion.fade > 0.0F || player.isSwinging() || Guard.isOn(player) || !TwoKatanas.holdsTwo(player)) {
			motion.fade = Math.min(motion.fade + FADE, 1.0F);
		}

		if (motion.walk > 0.0F || motion.ticksAfter > WALKS_AFTER && way.horizontalDistance() > WALKS) {
			motion.walk = Math.min(motion.walk + FADE, 1.0F);
		}

		if (motion.ticksAfter > HOLD + BACK + 1.0F || motion.lastFade >= 1.0F) {
			player.removeAttached(MOTION);
		}
	}

	/** Beside them, where they aren't in the way of the view. */
	private static void leaveStreaks(Player player, Vec3 way) {
		if (way.length() < WALKS) {
			return;
		}

		Vec3 ahead = way.normalize();
		Vec3 right = new Vec3(-way.z, 0.0, way.x).normalize();
		RandomSource random = player.getRandom();

		for (int i = 0; i < STREAKS; i++) {
			double side = (i % 2 == 0 ? 1.0 : -1.0) * (0.6 + 0.4 * random.nextDouble());
			Vec3 place = player.position().subtract(way.scale(random.nextDouble())).add(right.scale(side)).add(0.0, (0.15 + 0.75 * random.nextDouble()) * player.getBbHeight(), 0.0);
			Vec3 half = ahead.scale(0.6 + 0.5 * random.nextDouble());
			player.level().addParticle(Dash.STREAK, place.x, place.y, place.z, half.x, half.y, half.z);
		}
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

		float time = motion.ticks + Math.min(motion.ticksAfter, 1) - 1.0F + partialTick;
		float timeAfter = motion.ticksAfter == 0 ? 0.0F : motion.ticksAfter - 1.0F + partialTick;
		float lift = KatanaMoves.smooth(time / DashWay.CROSS_TICKS) * (1.0F - KatanaMoves.smooth((timeAfter - HOLD) / BACK)) * (1.0F - Mth.lerp(partialTick, motion.lastFade, motion.fade));
		float open = 1.0F - (float) Math.pow(1.0F - Math.min(timeAfter / OPEN, 1.0F), 1.6);
		state.setData(HELD, new Held(lift, open, lift * (1.0F - Mth.lerp(partialTick, motion.lastWalk, motion.walk))));
		// Their whole body faces where they go.
		state.bodyRot += lift * state.yRot;
		state.yRot *= 1.0F - lift;
	}

	private static @Nullable Held held(@Nullable ArmedEntityRenderState state) {
		return state == null ? null : state.getData(HELD);
	}

	static float lift(@Nullable ArmedEntityRenderState state) {
		Held held = held(state);
		return held == null ? 0.0F : held.lift;
	}

	/** What others see. Called when the game has moved everything else. */
	public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Held held = held(state);

		if (held == null) {
			return;
		}

		float much = Mth.lerp(held.open, 1.0F, AFTERWARDS);
		float lean = much * LEAN * Mth.DEG_TO_RAD;
		// The hips stay where they are, and the head comes forward.
		float lower = much * LOWER * held.legs;
		float neckY = BODY * (1.0F - Mth.cos(lean));
		float neckZ = -BODY * Mth.sin(lean);
		place(model.head, held.lift, 0.0F, neckY, neckZ, lower);
		place(model.body, held.lift, 0.0F, neckY, neckZ, lower);
		model.body.xRot = Mth.lerp(held.lift, model.body.xRot, lean);
		model.body.yRot *= 1.0F - held.lift;

		for (HumanoidArm side : HumanoidArm.values()) {
			boolean isMain = side == state.mainArm;
			ModelPart arm = model.getArm(side);
			place(arm, held.lift, side == HumanoidArm.RIGHT ? -SHOULDER_X : SHOULDER_X, neckY + SHOULDER_Y * Mth.cos(lean),
					neckZ + SHOULDER_Y * Mth.sin(lean) - (isMain ? FAR_IN_FRONT * (1.0F - held.open) : 0.0F), lower);
			TwoKatanasPose.aim(arm, held.hand(side, isMain, false));
		}

		place(model.rightLeg, held.legs, model.rightLeg.x, BODY, 0.0F, lower);
		place(model.leftLeg, held.legs, model.leftLeg.x, BODY, 0.0F, lower);
		model.rightLeg.xRot = Mth.lerp(held.legs, model.rightLeg.xRot, -much * FRONT_LEG * Mth.DEG_TO_RAD);
		model.leftLeg.xRot = Mth.lerp(held.legs, model.leftLeg.xRot, much * BACK_LEG * Mth.DEG_TO_RAD);
	}

	private static void place(ModelPart part, float weight, float x, float y, float z, float lower) {
		part.x = Mth.lerp(weight, part.x, x);
		part.y = Mth.lerp(weight, part.y, y) + lower;
		part.z = Mth.lerp(weight, part.z, z);
	}

	/** The katana in the hand of somebody else. The root is where the player is drawn. */
	public static void turnKatana(ArmedEntityRenderState state, HumanoidArm arm, PoseStack.Pose root, PoseStack stack) {
		Held held = held(state);

		if (held != null) {
			TwoKatanasPose.turnKatana(held.hand(arm, arm == state.mainArm, false), held.lift, root, stack);
		}
	}

	/** What the player sees. Called before the hand gets to its place. */
	public static void raise(InteractionHand hand, @Nullable ArmedEntityRenderState state, PoseStack stack) {
		Held held = held(state);

		if (held != null) {
			HumanoidArm arm = hand.asArm(state.mainArm);
			TwoKatanasPose.raise(arm, held.hand(arm, hand == InteractionHand.MAIN_HAND, true), stack);
		}
	}

	/** Whether the eyes of a player who dashes are about to go through somebody. Then they would only see the inside of them. */
	public static boolean isPassing(Minecraft client, Entity entity, double x, double y, double z) {
		return client.player != null && entity != client.player && client.options.getCameraType().isFirstPerson() && Dash.isOn(client.player)
				&& entity.getBoundingBox().inflate(ARMS, 0.0, ARMS).contains(x, y, z);
	}

	/** @param strength how much of that somebody wants who finds it unpleasant, from 0 to 1 */
	public static float widen(AbstractClientPlayer player, float view, float strength) {
		DashWay way = player.getAttached(Dash.WAY);
		return way != null && way.isRushing() ? view * Mth.lerp(strength, 1.0F, WIDER) : view;
	}
}
