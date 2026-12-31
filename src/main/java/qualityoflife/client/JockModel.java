package qualityoflife.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;
import qualityoflife.gremlin.JockType;

/** A big gremlin with a broad chest and long arms. The shapes are in {@link JockShapes}. */
public class JockModel extends EntityModel<JockRenderer.State> {
	/** When its fists are over its head, and when they hit. */
	private static final float LIFTED = 0.2F;
	private static final float HIT = 0.4F;
	private static final float RESTED = 0.6F;

	private final ModelPart body;
	private final ModelPart leftArm;
	private final ModelPart rightArm;
	private final ModelPart leftLeg;
	private final ModelPart rightLeg;

	public JockModel(ModelPart root) {
		super(root);
		this.body = root.getChild("body");
		this.leftArm = this.body.getChild("left_arm");
		this.rightArm = this.body.getChild("right_arm");
		this.leftLeg = root.getChild("left_leg");
		this.rightLeg = root.getChild("right_leg");
	}

	public static ModelLayerLocation layer(JockType type) {
		return new ModelLayerLocation(QualityOfLife.id(type.id), "main");
	}

	public static LayerDefinition createLayer(JockType type) {
		return GremlinModel.build(JockShapes.of(type), JockShapes.TEXTURE_SIZE, JockShapes.TEXTURE_SIZE);
	}

	@Override
	public void setupAnim(JockRenderer.State state) {
		super.setupAnim(state);
		// It is heavy, so it takes slow steps and sways.
		float step = state.walkAnimationPos * 0.5F;
		float amount = Math.min(state.walkAnimationSpeed * 1.4F, 1.0F);
		float breath = Mth.sin(state.ageInTicks * 0.07F);
		this.leftLeg.xRot += 0.8F * Mth.cos(step) * amount;
		this.rightLeg.xRot -= 0.8F * Mth.cos(step) * amount;
		this.body.zRot += 0.07F * Mth.sin(step) * amount;
		this.body.yRot += 0.12F * Mth.cos(step) * amount;
		this.body.xRot += 0.06F * amount + 0.012F * breath;
		this.leftArm.xRot -= 0.55F * Mth.cos(step) * amount;
		this.rightArm.xRot += 0.55F * Mth.cos(step) * amount;
		this.leftArm.zRot -= 0.05F + 0.03F * breath;
		this.rightArm.zRot += 0.05F + 0.03F * breath;

		if (state.smash < 1.0F) {
			smash(state.smash);
		}
	}

	/** Both fists go up, down on its enemy, and back. */
	private void smash(float time) {
		float lift = smooth(time / LIFTED);
		float hit = Mth.clamp((time - LIFTED) / (HIT - LIFTED), 0.0F, 1.0F);
		float back = smooth((time - RESTED) / (1.0F - RESTED));
		hit *= hit;
		swing(this.leftArm, 1.0F, lift, hit, back);
		swing(this.rightArm, -1.0F, lift, hit, back);
		this.body.xRot += Mth.lerp(back, Mth.lerp(hit, -0.12F * lift, 0.38F), 0.0F);
	}

	private static void swing(ModelPart arm, float side, float lift, float hit, float back) {
		arm.xRot = Mth.lerp(back, Mth.lerp(hit, Mth.lerp(lift, arm.xRot, -2.7F), -1.05F), arm.xRot);
		arm.zRot = Mth.lerp(back, Mth.lerp(hit, Mth.lerp(lift, arm.zRot, side * 0.12F), side * 0.3F), arm.zRot);
	}

	private static float smooth(float value) {
		float clamped = Mth.clamp(value, 0.0F, 1.0F);
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}
}
