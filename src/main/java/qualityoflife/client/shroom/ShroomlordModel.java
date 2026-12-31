package qualityoflife.client.shroom;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;

/**
 * All four mushlings grown together: a red cap out of which a brown one swells, a warped and a crimson one as his arms, and a brown one
 * that looks out of his back. The shapes are in {@link ShroomlordShapes}.
 * All times here are in ticks, all ways in sixteenths of a block, and up is negative.
 */
public class ShroomlordModel extends EntityModel<ShroomlordRenderState> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(QualityOfLife.id("shroomlord"), "main");

	private static final float GROUND = 24.0F;
	/** So far down nothing of him can be seen any more. */
	private static final float DEPTH = 68.0F;
	/** From the hip to the ground, and how far the foot goes to the front and to the back from there. */
	private static final float LEG = 14.0F;
	private static final float TOES = 10.0F;
	private static final float HEEL = 6.0F;
	/** How many little mushrooms grow on him. */
	private static final int MUSHROOMS = 8;

	private final ModelPart body;
	private final ModelPart head;
	private final ModelPart jaw;
	private final ModelPart cap;
	private final ModelPart leftArm;
	private final ModelPart rightArm;
	private final ModelPart leftForearm;
	private final ModelPart rightForearm;
	private final ModelPart leftLeg;
	private final ModelPart rightLeg;
	private final ModelPart veilFront;
	private final ModelPart veilBack;
	private final ModelPart veilLeft;
	private final ModelPart veilRight;
	private final ModelPart[] mushrooms = new ModelPart[MUSHROOMS];

	public ShroomlordModel(ModelPart root) {
		super(root);
		this.body = root.getChild("body");
		this.head = this.body.getChild("head");
		this.jaw = this.head.getChild("jaw");
		this.cap = this.head.getChild("cap");
		this.leftArm = this.body.getChild("left_arm");
		this.rightArm = this.body.getChild("right_arm");
		this.leftForearm = this.leftArm.getChild("left_forearm");
		this.rightForearm = this.rightArm.getChild("right_forearm");
		this.leftLeg = root.getChild("left_leg");
		this.rightLeg = root.getChild("right_leg");
		this.veilFront = this.body.getChild("veil_front");
		this.veilBack = this.body.getChild("veil_back");
		this.veilLeft = this.body.getChild("veil_left");
		this.veilRight = this.body.getChild("veil_right");

		for (int i = 0; i < MUSHROOMS; i++) {
			ModelPart parent = i < 3 ? this.leftArm : i < 5 ? this.rightArm : i < 7 ? this.body : this.leftLeg;
			this.mushrooms[i] = parent.getChild("shroom" + i);
		}
	}

	public static LayerDefinition createLayer() {
		return ShroomlordShapes.createLayer();
	}

	@Override
	public void setupAnim(ShroomlordRenderState state) {
		super.setupAnim(state);

		if (state.deathTime > 0.0F) {
			die(state.deathTime);
			return;
		}

		breathe(state);
		walk(state);
		this.head.yRot += 0.8F * state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot += 0.6F * state.xRot * Mth.DEG_TO_RAD;

		switch (state.act) {
			case NONE -> { }
			case AWAKENING -> awaken(state.actTime);
			case CHARGING -> swell(smooth(state.actTime / Act.CHARGING.ticks), state.actTime);
			case SHOOTING -> shoot(Mth.clamp(state.actTime / Act.SHOOTING.ticks, 0.0F, 1.0F));
			case SMASHING -> smash(state.actTime);
			case SINKING -> sink(state.actTime);
			case RISING -> rise(state.actTime);
			case CALLING -> call(state.actTime);
			case BURSTING -> burst(state.actTime);
		}
	}

	private void breathe(ShroomlordRenderState state) {
		float breath = Mth.lerp(state.anger, Mth.sin(state.ageInTicks * 0.06F), 1.6F * Mth.sin(state.ageInTicks * 0.16F));
		float late = Mth.lerp(state.anger, Mth.sin(state.ageInTicks * 0.06F - 0.9F), 1.6F * Mth.sin(state.ageInTicks * 0.16F - 0.9F));
		this.body.xRot += 0.018F * breath + 0.09F * state.anger;
		this.body.y -= 0.25F * breath;
		this.head.xRot -= 0.012F * late + 0.07F * state.anger;
		this.jaw.xRot += 0.05F * (1.0F + late) + 0.16F * state.anger;
		this.cap.yScale *= 1.0F + 0.018F * late;
		this.cap.xScale *= 1.0F - 0.008F * late;
		this.cap.zScale *= 1.0F - 0.008F * late;
		turnArms(0.04F * breath, 0.05F + 0.03F * late + 0.08F * state.anger, -0.06F - 0.2F * state.anger);

		for (int i = 0; i < MUSHROOMS; i++) {
			this.mushrooms[i].zRot += 0.05F * Mth.sin(state.ageInTicks * 0.11F + i * 1.7F);
		}
	}

	/** Slow and heavy, on short legs, so all of him rolls from side to side. */
	private void walk(ShroomlordRenderState state) {
		float step = state.walkAnimationPos * 0.55F;
		float amount = Math.min(state.walkAnimationSpeed * 1.5F, 1.0F);
		float forward = Mth.cos(step) * amount;
		float side = Mth.sin(step) * amount;
		this.leftLeg.xRot += 0.7F * forward;
		this.rightLeg.xRot -= 0.7F * forward;
		// Whichever foot moves forward is lifted.
		this.leftLeg.y -= 3.0F * Math.max(side, 0.0F) + depth(this.leftLeg.xRot);
		this.rightLeg.y -= 3.0F * Math.max(-side, 0.0F) + depth(this.rightLeg.xRot);
		this.body.y -= 1.4F * Math.abs(side);
		this.body.x -= 1.2F * side;
		this.body.zRot += 0.09F * side;
		this.body.yRot += 0.16F * forward;
		this.body.xRot += 0.07F * amount;
		this.head.zRot -= 0.05F * side;
		this.head.yRot -= 0.12F * forward;
		// The cap is so big that it always comes a little late.
		this.cap.zRot += 0.06F * Mth.sin(step - 1.0F) * amount;
		this.cap.xRot += 0.04F * Mth.cos(2.0F * step - 0.8F) * amount;
		this.leftArm.xRot -= 0.6F * forward;
		this.rightArm.xRot += 0.6F * forward;
		this.leftForearm.xRot -= 0.25F * amount + 0.2F * forward;
		this.rightForearm.xRot -= 0.25F * amount - 0.2F * forward;
		this.veilFront.xRot -= 0.12F * amount + 0.1F * Math.abs(side);
		this.veilBack.xRot += 0.18F * amount - 0.1F * Math.abs(side);
		this.veilLeft.zRot -= 0.08F * side;
		this.veilRight.zRot -= 0.08F * side;

		for (int i = 0; i < MUSHROOMS; i++) {
			this.mushrooms[i].zRot += 0.1F * Mth.sin(2.0F * step + i) * amount;
		}
	}

	/** How far the toes or the heel of a leg that is turned like this would be in the ground. */
	private static float depth(float turn) {
		float foot = turn > 0.0F ? TOES : HEEL;
		return Math.max(0.0F, LEG * Mth.cos(turn) + foot * Mth.sin(Math.abs(turn)) - LEG);
	}

	/** Forwards is negative. Out is away from him, and the elbows bend forwards. */
	private void turnArms(float forward, float out, float elbows) {
		this.leftArm.xRot += forward;
		this.rightArm.xRot += forward;
		this.leftArm.zRot -= out;
		this.rightArm.zRot += out;
		this.leftForearm.xRot += elbows;
		this.rightForearm.xRot += elbows;
	}

	private void scaleCap(float wide, float high) {
		this.cap.xScale *= wide;
		this.cap.zScale *= wide;
		this.cap.yScale *= high;
	}

	/** Moves all of him into the ground. */
	private void bury(float down) {
		this.root.y += down;
	}

	/** Air fills him up until his cap almost bursts. */
	private void swell(float much, float time) {
		float tremble = 0.02F * Mth.sin(time * 2.7F) * Math.abs(much);
		scaleCap(1.0F + 0.16F * much + tremble, 1.0F + 0.34F * much - tremble);
		this.body.xRot -= 0.2F * much;
		this.body.xScale *= 1.0F + 0.06F * much;
		this.body.zScale *= 1.0F + 0.1F * much;
		this.head.xRot -= 0.14F * much;
		this.head.zRot += tremble;
		this.jaw.xRot += 0.22F * much;
		turnArms(0.45F * much, 0.3F * much, -0.7F * much);
	}

	/** Everything comes out of his mouth at once, and he shakes until he has his old shape again. */
	private void shoot(float time) {
		float left = 1.0F - time;
		swell(Mth.cos(time * 9.0F) * left * left, 0.0F);
		float lunge = Mth.sin(Mth.PI * Math.min(time * 1.9F, 1.0F)) * (time < 0.27F ? 1.0F : left);
		this.body.xRot += 0.34F * lunge;
		this.head.xRot += 0.1F * lunge;
		this.jaw.xRot += 0.25F * left + 0.55F * lunge;
	}

	/** Both fists go up around the cap, come down on the ground in front of him, and stay there for a moment. */
	private void smash(float time) {
		// Clients see him a tick later than the server, and his fists have to be down when it hurts.
		float down = Shroomlord.HIT_TICK - 1.0F;
		float lift = smooth(time / 6.5F);
		float hit = Mth.clamp((time - down + 2.6F) / 2.6F, 0.0F, 1.0F);
		float back = smooth((time - down - 4.0F) / (Act.SMASHING.ticks - down - 4.0F));
		hit *= hit;
		swing(this.leftArm, this.leftForearm, 1.0F, lift, hit, back);
		swing(this.rightArm, this.rightForearm, -1.0F, lift, hit, back);
		float shock = time < down ? 0.0F : Mth.cos((time - down) * 1.3F) * (float) Math.exp(-0.45F * (time - down));
		this.body.xRot += Mth.lerp(back, Mth.lerp(hit, -0.3F * lift, 0.55F), 0.0F);
		this.body.y += Mth.lerp(back, Mth.lerp(hit, -2.0F * lift, 3.0F), 0.0F);
		this.head.xRot += Mth.lerp(back, Mth.lerp(hit, -0.2F * lift, -0.35F), 0.0F);
		this.jaw.xRot += 0.6F * lift * (1.0F - back);
		this.cap.xRot += 0.14F * shock;
		scaleCap(1.0F + 0.08F * shock, 1.0F - 0.16F * shock);
	}

	private static void swing(ModelPart arm, ModelPart forearm, float side, float lift, float hit, float back) {
		arm.xRot = Mth.lerp(back, Mth.lerp(hit, Mth.lerp(lift, arm.xRot, -2.75F), -1.25F), arm.xRot);
		arm.zRot = Mth.lerp(back, Mth.lerp(hit, Mth.lerp(lift, arm.zRot, side * 0.5F), side * 0.24F), arm.zRot);
		forearm.xRot = Mth.lerp(back, Mth.lerp(hit, Mth.lerp(lift, forearm.xRot, -0.75F), -0.05F), forearm.xRot);
	}

	/** Goes into the ground like a screw, with his arms up. */
	private void sink(float time) {
		float way = Mth.clamp(time / Act.SINKING.ticks, 0.0F, 1.0F);
		float up = smooth(way / 0.45F);
		bury(DEPTH * way * way);
		this.root.yRot += 1.6F * way * way;
		this.body.zRot += 0.07F * Mth.sin(time * 1.7F);
		raiseArms(up);
		this.jaw.xRot += 0.4F * up;
		scaleCap(1.0F - 0.06F * up, 1.0F + 0.1F * up);
	}

	private void raiseArms(float up) {
		this.leftArm.xRot = Mth.lerp(up, this.leftArm.xRot, -2.9F);
		this.rightArm.xRot = Mth.lerp(up, this.rightArm.xRot, -2.9F);
		this.leftArm.zRot = Mth.lerp(up, this.leftArm.zRot, 0.55F);
		this.rightArm.zRot = Mth.lerp(up, this.rightArm.zRot, -0.55F);
		this.leftForearm.xRot = Mth.lerp(up, this.leftForearm.xRot, -0.5F);
		this.rightForearm.xRot = Mth.lerp(up, this.rightForearm.xRot, -0.5F);
	}

	/** Bursts out of the ground, a little too high, and falls back on his feet. */
	private void rise(float time) {
		float way = Mth.clamp((time - Shroomlord.BULGE_TICKS) / 8.0F, 0.0F, 1.0F);
		float left = 1.0F - way;
		// Goes a bit further than the end, and comes back.
		float out = 1.0F - left * left * (3.4F * left - 2.4F);
		float land = smooth((time - Shroomlord.BULGE_TICKS - 5.0F) / 9.0F);
		bury(DEPTH * (1.0F - out));
		this.root.yRot -= 0.9F * left * left;
		raiseArms(1.0F - land);
		float roar = smooth((time - 9.0F) / 3.0F) * (1.0F - smooth((time - 15.0F) / 5.0F));
		this.jaw.xRot += 0.7F * roar;
		this.head.xRot -= 0.25F * roar;
		this.body.xRot -= 0.1F * roar;
		scaleCap(1.0F - 0.05F * left, 1.0F + 0.2F * left * way * 4.0F - 0.08F * roar);
	}

	/** Slumps, and does not move for a moment. Then he pulls everything in and swells, and flings his arms and his cap open. */
	private void burst(float time) {
		float limp = smooth(time / 7.0F) * (1.0F - smooth((time - Shroomlord.SWELL_TICK) / 8.0F));
		float full = smooth((time - Shroomlord.SWELL_TICK) / (Shroomlord.BURST_TICK - Shroomlord.SWELL_TICK - 2.0F));
		float open = smooth((time - Shroomlord.BURST_TICK + 1.0F) / 2.5F);
		float back = smooth((time - Shroomlord.BURST_TICK - 9.0F) / (Act.BURSTING.ticks - Shroomlord.BURST_TICK - 9.0F));
		float shake = Mth.sin(time * 2.9F) * open * (1.0F - back);
		swell(1.25F * full * (1.0F - open), time);
		float wide = open * (1.0F - back);
		turnArms(-0.35F * wide + 0.05F * shake + 0.12F * limp, 1.15F * wide - 0.08F * limp, -0.25F * wide);
		this.body.xRot += 0.22F * full * (1.0F - open) - 0.16F * wide + 0.2F * limp;
		this.head.xRot += 0.32F * limp - 0.3F * wide;
		this.head.zRot += 0.05F * shake;
		this.jaw.xRot += 0.9F * wide + 0.05F * shake;
		scaleCap(1.0F + 0.16F * wide + 0.02F * shake + 0.03F * limp, 1.0F - 0.16F * wide - 0.1F * limp);
	}

	/** Throws his arms up, and roars at the sky until his mushlings are there. */
	private void call(float time) {
		float up = smooth(time / 9.0F) * (1.0F - smooth((time - 29.0F) / 11.0F));
		float roar = smooth((time - Shroomlord.CALL_TICK + 3.0F) / 4.0F) * (1.0F - smooth((time - 27.0F) / 7.0F));
		float shake = Mth.sin(time * 2.9F) * roar;
		raiseArms(up);
		// Up there out is the other way around.
		turnArms(0.06F * shake, -0.35F * roar, 0.3F * roar + 0.1F * shake);
		this.body.xRot -= 0.12F * up + 0.12F * roar;
		this.head.xRot -= 0.35F * roar;
		this.head.zRot += 0.04F * shake;
		this.jaw.xRot += 0.85F * roar + 0.05F * shake;
		scaleCap(1.0F + 0.07F * roar + 0.015F * shake, 1.0F - 0.06F * up + 0.2F * roar);
	}

	/** Grows out of the ground in three heaves, like a mushroom after the rain. Then he shakes himself and roars. */
	private void awaken(float time) {
		float grown = 0.3F * heave(time, 5.0F, 11.0F) + 0.32F * heave(time, 20.0F, 11.0F) + 0.38F * heave(time, 33.0F, 12.0F);
		float size = 0.6F + 0.4F * smooth((time - 4.0F) / 40.0F);
		bury(DEPTH * (1.0F - grown) * size + GROUND * (1.0F - size));
		this.root.xScale = size;
		this.root.yScale = size;
		this.root.zScale = size;
		float strain = smooth((time - 4.0F) / 8.0F) * (1.0F - smooth((time - 42.0F) / 4.0F));
		this.root.zRot += 0.025F * Mth.sin(time * 1.9F) * strain;
		this.root.yRot += 0.05F * Mth.sin(time * 0.45F) * strain;
		// He props himself up on his arms.
		float prop = smooth((time - 12.0F) / 6.0F) * (1.0F - smooth((time - 36.0F) / 9.0F));
		this.leftArm.zRot = Mth.lerp(prop, this.leftArm.zRot, -1.25F);
		this.rightArm.zRot = Mth.lerp(prop, this.rightArm.zRot, 1.25F);
		this.leftForearm.zRot = Mth.lerp(prop, this.leftForearm.zRot, 1.1F);
		this.rightForearm.zRot = Mth.lerp(prop, this.rightForearm.zRot, -1.1F);
		this.head.xRot += 0.45F * (1.0F - smooth((time - 28.0F) / 14.0F));
		float roar = smooth((time - 44.0F) / 4.0F) * (1.0F - smooth((time - 54.0F) / 6.0F));
		float shake = Mth.sin(time * 2.9F) * roar;
		this.body.xRot -= 0.2F * roar;
		this.head.xRot -= 0.3F * roar;
		this.head.zRot += 0.05F * shake;
		this.jaw.xRot += 0.85F * roar + 0.05F * shake;
		turnArms(0.35F * roar, 0.75F * roar, -0.8F * roar);
		scaleCap(1.0F + 0.07F * roar + 0.015F * shake, 1.0F + 0.14F * roar);
	}

	/** Fast at first, and then slower. */
	private static float heave(float time, float start, float ticks) {
		float left = 1.0F - Mth.clamp((time - start) / ticks, 0.0F, 1.0F);
		return 1.0F - left * left * left;
	}

	/** Falls on his knees, looks up once more, and then only the cap is left of him, which falls apart as well. */
	private void die(float time) {
		float kneel = smooth(time / 9.0F);
		float melt = smooth((time - 17.0F) / 19.0F);
		float look = smooth((time - 9.0F) / 5.0F) * (1.0F - smooth((time - 15.0F) / 6.0F));
		float drop = 9.0F * kneel;
		this.leftLeg.xRot += 1.35F * kneel;
		this.rightLeg.xRot += 1.35F * kneel;
		this.leftLeg.y += drop;
		this.rightLeg.y += drop;
		this.body.y += drop;
		this.body.xRot += 0.22F * kneel + 0.2F * melt;
		this.body.zRot += 0.1F * melt + 0.03F * Mth.sin(time * 1.3F);
		turnArms(-0.75F * kneel, 0.12F * kneel, -0.55F * kneel);
		this.head.xRot += 0.35F * kneel - 0.6F * look - 0.3F * melt;
		this.jaw.xRot += 0.3F * kneel + 0.4F * look;
		this.veilFront.xRot -= 0.5F * kneel;
		this.veilBack.xRot += 0.6F * kneel;
		bury(33.0F * melt * melt);
		scaleCap(1.0F + 0.12F * melt, 1.0F - 0.3F * melt);
		this.cap.zRot += 0.12F * melt;
		// In the end it crumbles.
		float crumble = smooth((time - 34.0F) / 6.0F);
		scaleCap(1.0F - 0.35F * crumble, 1.0F - 0.55F * crumble);
		this.cap.xRot += 0.04F * Mth.sin(time * 3.1F) * melt;
	}

	private static float smooth(float value) {
		float clamped = Mth.clamp(value, 0.0F, 1.0F);
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}
}
