package qualityoflife.client.coffee;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** How a player holds the pan while they pan with it. Whoever does it sees it in the middle of their view, and others see them bend down to the water. */
public final class PanPose {
	private static final RenderStateDataKey<Held> HELD = RenderStateDataKey.create(() -> "quality_of_life:held_pan");

	/** Where the game puts the right hand in front of the player. */
	private static final float HAND_X = 0.56F;
	private static final float HAND_Y = -0.52F;
	private static final float HAND_Z = -0.72F;
	/** How large a pixel of the pan is in front of the player, and in the hands of others. */
	private static final float NEAR_PIXEL = 0.52F / 16.0F;
	private static final float FAR_PIXEL = 0.62F;
	/** In pixels. A player is drawn a little smaller than their model. */
	private static final float HIPS = 12.0F;
	private static final float ARM_LENGTH = 10.0F;
	private static final float PLAYER_PIXEL = 0.9375F / 16.0F;

	/** How the model of the pan lies in a hand. */
	private static ItemTransforms transforms = ItemTransforms.NO_TRANSFORMS;
	/** What the next pan that is drawn belongs to, or null if nobody pans with it. */
	private static @Nullable Held drawn;
	/** The view of the player, in which the hands are drawn. */
	private static PoseStack.Pose view = new PoseStack.Pose();

	/**
	 * @param lift from 0 in the hand to 1 in front of them
	 * @param water how high the water is above the feet, in pixels of the player
	 * @param pitch how far they look down, in degrees
	 * @param sand how much of it is in the pan, and how far it has turned
	 * @param found one bit for each place with something new in it, and since when it glints
	 * @param partialTick for everything that falls out of it
	 */
	record Held(HumanoidArm arm, float lift, PanMotion motion, float water, float pitch, int sand, float turn, int found, float glintTime, PanDrops drops, float partialTick) {
		float side() {
			return this.arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		}
	}

	/** How someone bends down, so that the pan is as high as it should be, in pixels and radians. */
	private record Bow(float height, float reach, float lean, float kneel, float legs) {
		static Bow of(Held held, boolean sits) {
			float swirl = Mth.clamp(held.water + 5.5F, 11.0F, 25.0F);
			float low = Math.max(held.water - 2.5F, 4.0F);
			float down = (1.0F - held.motion.y()) / 12.5F;
			float height = down > 0.0F ? Mth.lerp(down, swirl, low) : swirl + (held.motion.y() - 1.0F) * 1.5F;
			float kneel = sits ? 0.0F : Mth.clamp(7.0F - height, 0.0F, 3.2F);
			float lean = (float) Math.acos(Mth.clamp((height + kneel - 3.5F) / ARM_LENGTH, 0.45F, 0.97F));
			float shoulder = HIPS - kneel + ARM_LENGTH * Mth.cos(lean);
			float reach = ARM_LENGTH * Mth.sin(lean) + Mth.sqrt(Math.max(ARM_LENGTH * ARM_LENGTH - Mth.square(shoulder - height), 4.0F));
			return new Bow(height, reach, lean, kneel, (float) Math.acos(1.0F - kneel / HIPS));
		}
	}

	private PanPose() {
	}

	static void setTransforms(ItemTransforms transforms) {
		PanPose.transforms = transforms;
	}

	static @Nullable Held held(LivingEntity entity, HumanoidArm mainArm, float partialTick) {
		Sifting sifting = Sifting.of(entity);

		if (sifting == null) {
			return null;
		}

		float water = (float) (sifting.water() - entity.getPosition(partialTick).y) / (PLAYER_PIXEL * entity.getScale());
		return new Held(sifting.hand().asArm(mainArm), sifting.lift(partialTick), sifting.motion(partialTick), water, entity.getViewXRot(partialTick),
				sifting.sand(partialTick), sifting.turn(partialTick), sifting.found(), sifting.glintTime(partialTick), sifting.drops(), partialTick);
	}

	/** Called whenever a player is about to be drawn. */
	public static void extract(LivingEntity entity, HumanoidRenderState state, float partialTick) {
		Held held = held(entity, state.mainArm, partialTick);

		if (held == null) {
			if (state.getData(HELD) != null) {
				state.setData(HELD, null);
			}

			return;
		}

		state.setData(HELD, held);

		if (bends(state)) {
			// Their whole body faces the water. And they can't sneak and bend down at the same time.
			state.bodyRot += held.lift * state.yRot;
			state.yRot *= 1.0F - held.lift;
			state.isCrouching = false;
		}
	}

	private static @Nullable Held heldIn(ArmedEntityRenderState state, HumanoidArm arm) {
		Held held = state.getData(HELD);
		return held != null && held.arm == arm ? held : null;
	}

	/** For the sand in the pan, which the game draws right after the hand is in its place. */
	static @Nullable Held drawn() {
		return drawn;
	}

	/** Where the middle of the swirling is in front of the player, in pixels of the pan. */
	static PoseStack drawnView(Held held) {
		PoseStack stack = new PoseStack();
		stack.last().set(view);
		stack.mulPose(inView(held));
		return stack;
	}

	/** Who swims or glides can't. */
	private static boolean bends(HumanoidRenderState state) {
		return state.swimAmount == 0.0F && !state.isFallFlying;
	}

	/** What others see: they hold it with both hands if the other one is empty. Returns whether they do. */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Held held = state.getData(HELD);

		if (held == null || !bends(state)) {
			return false;
		}

		Bow bow = Bow.of(held, state.isPassenger);
		float lift = held.lift;
		float hips = HIPS + bow.kneel;
		float shoulders = hips - ARM_LENGTH * Mth.cos(bow.lean);
		float forwards = -ARM_LENGTH * Mth.sin(bow.lean);

		model.body.xRot = Mth.lerp(lift, model.body.xRot, bow.lean);
		model.body.y = model.head.y = Mth.lerp(lift, model.body.y, hips - HIPS * Mth.cos(bow.lean));
		model.body.z = model.head.z = Mth.lerp(lift, model.body.z, -HIPS * Mth.sin(bow.lean));
		move(model.getArm(held.arm), held, bow, shoulders, forwards);
		ModelPart other = model.getArm(held.arm.getOpposite());

		if ((held.arm == HumanoidArm.RIGHT ? state.leftHandItemStack : state.rightHandItemStack).isEmpty()) {
			move(other, held, bow, shoulders, forwards);
		} else {
			other.y = Mth.lerp(lift, other.y, shoulders);
			other.z = Mth.lerp(lift, other.z, forwards);
		}

		if (bow.kneel > 0.0F) {
			model.rightLeg.y = model.leftLeg.y = Mth.lerp(lift, model.rightLeg.y, hips);
			model.rightLeg.xRot = Mth.lerp(lift, model.rightLeg.xRot, bow.legs);
			model.leftLeg.xRot = Mth.lerp(lift, model.leftLeg.xRot, -bow.legs);
		}

		return true;
	}

	/** Stretches an arm out to the pan. */
	private static void move(ModelPart arm, Held held, Bow bow, float shoulders, float forwards) {
		float side = Math.signum(arm.x);
		Vector3f way = new Vector3f(-held.side() * FAR_PIXEL * held.motion.x() - 0.3F * side - arm.x, 24.0F - bow.height - shoulders, -bow.reach - forwards).normalize();
		arm.y = Mth.lerp(held.lift, arm.y, shoulders);
		arm.z = Mth.lerp(held.lift, arm.z, forwards);
		arm.xRot = Mth.lerp(held.lift, arm.xRot, -(float) Math.acos(way.y));
		arm.yRot = Mth.lerp(held.lift, arm.yRot, (float) Mth.atan2(-way.x, -way.z));
		arm.zRot = Mth.lerp(held.lift, arm.zRot, 0.0F);
	}

	/** The pan is where both hands are, and not where the game puts it in one of them. The root is where the player is drawn. */
	public static void turnPan(ArmedEntityRenderState state, HumanoidArm arm, PoseStack.Pose root, PoseStack stack) {
		Held held = heldIn(state, arm);
		drawn = held;

		if (held == null || !(state instanceof HumanoidRenderState humanoid) || !bends(humanoid)) {
			return;
		}

		Bow bow = Bow.of(held, humanoid.isPassenger);
		Matrix4f display = display(arm == HumanoidArm.RIGHT ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND);
		Matrix4f toHand = new Matrix4f(stack.last().pose()).invert().mul(root.pose());
		Matrix4f rest = new Matrix4f(toHand).invert().mul(display);
		Matrix4f target = new Matrix4f().scale(1.0F / 16.0F).translate(-held.side() * FAR_PIXEL * held.motion.x(), 24.0F - bow.height, -bow.reach)
				.rotateZ(Mth.PI).rotateX(held.motion.tilt() - held.motion.dip()).rotateZ(held.side() * held.motion.roll()).scale(FAR_PIXEL);
		stack.mulPose(toHand.mul(between(rest, target, held.lift)).mul(display.invert()));
	}

	/** Where others see the middle of the pan in the world. */
	static Vec3 inHands(Player player, Held held) {
		Bow bow = Bow.of(held, player.isPassenger());
		double pixel = PLAYER_PIXEL * player.getScale();
		Vec3 place = new Vec3(-held.side() * FAR_PIXEL * held.motion.x(), bow.height, bow.reach).scale(pixel);
		return player.position().add(place.yRot(-player.getYHeadRot() * Mth.DEG_TO_RAD));
	}

	static double farPixel(Player player) {
		return FAR_PIXEL * PLAYER_PIXEL * player.getScale();
	}

	/** What the player sees. Called before the hand gets to its place. */
	public static void raise(InteractionHand hand, @Nullable ArmedEntityRenderState state, PoseStack stack) {
		Held held = state == null ? null : heldIn(state, hand.asArm(state.mainArm));
		drawn = held;

		if (held == null) {
			return;
		}

		view = stack.last().copy();
		Matrix4f rest = new Matrix4f().translate(held.side() * HAND_X, HAND_Y, HAND_Z)
				.mul(display(held.arm == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND));
		Matrix4f target = inView(held).mul(inFrame(held));
		stack.mulPose(between(rest, target, held.lift).mul(rest.invert()));
	}

	/** Where the pan is swirled in front of the camera, in pixels of its model. It is as flat as the water is. */
	static Matrix4f inView(Held held) {
		float show = held.motion.show();
		return new Matrix4f().translate(0.0F, -0.185F + 0.07F * show, -0.95F + 0.08F * show)
				.rotateX(Mth.clamp(held.pitch, 40.0F, 60.0F) * Mth.DEG_TO_RAD).rotateY(held.side() * 0.35F).scale(NEAR_PIXEL);
	}

	/** Where the pan is at the moment. In the left hand it lies the other way round. */
	static Matrix4f inFrame(Held held) {
		Matrix4f matrix = held.motion.matrix(held.side());
		return held.arm == HumanoidArm.RIGHT ? matrix : matrix.rotateY(Mth.PI);
	}

	/** From the pixels of the pan to where the game draws it in a hand. */
	private static Matrix4f display(ItemDisplayContext context) {
		PoseStack.Pose pose = new PoseStack.Pose();
		transforms.getTransform(context).apply(context.leftHand(), pose);
		return pose.pose().translate(0.5F, 0.125F, 0.5F).scale(1.0F / 16.0F);
	}

	private static Matrix4f between(Matrix4f from, Matrix4f to, float amount) {
		Vector3f place = from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()), amount);
		Quaternionf turn = from.getUnnormalizedRotation(new Quaternionf()).slerp(to.getUnnormalizedRotation(new Quaternionf()), amount);
		float scale = Mth.lerp(amount, from.getScale(new Vector3f()).x, to.getScale(new Vector3f()).x);
		return new Matrix4f().translationRotateScale(place, turn, scale);
	}
}
