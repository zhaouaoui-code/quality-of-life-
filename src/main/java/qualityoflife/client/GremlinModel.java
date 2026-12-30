package qualityoflife.client;

import java.util.List;
import java.util.Map;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;
import qualityoflife.gremlin.GremlinType;

/** A piece of rock with a face, arms and legs, and its ore on top. The shapes are in {@link GremlinShapes}. */
public class GremlinModel extends EntityModel<GremlinRenderer.State> {
	private final ModelPart leftLeg;
	private final ModelPart rightLeg;
	private final ModelPart leftArm;
	private final ModelPart rightArm;

	/** Measured from the turning point of its part. */
	record Box(int u, int v, float x, float y, float z, int width, int height, int depth) {
	}

	/** The rotation is in degrees. */
	record Part(float x, float y, float z, float xRot, float yRot, float zRot, List<Box> boxes) {
	}

	public GremlinModel(ModelPart root) {
		super(root);
		this.leftLeg = root.getChild("left_leg");
		this.rightLeg = root.getChild("right_leg");
		this.leftArm = root.getChild("left_arm");
		this.rightArm = root.getChild("right_arm");
	}

	public static ModelLayerLocation layer(GremlinType type) {
		return new ModelLayerLocation(QualityOfLife.id(type.id() + "_gremlin"), "main");
	}

	public static LayerDefinition createLayer(GremlinType type) {
		MeshDefinition mesh = new MeshDefinition();

		for (Map.Entry<String, Part> entry : GremlinShapes.of(type).entrySet()) {
			Part part = entry.getValue();
			CubeListBuilder boxes = CubeListBuilder.create();

			for (Box box : part.boxes) {
				boxes.texOffs(box.u, box.v).addBox(box.x, box.y, box.z, box.width, box.height, box.depth);
			}

			mesh.getRoot().addOrReplaceChild(entry.getKey(), boxes, PartPose.offsetAndRotation(part.x, part.y, part.z,
					part.xRot * Mth.DEG_TO_RAD, part.yRot * Mth.DEG_TO_RAD, part.zRot * Mth.DEG_TO_RAD));
		}

		return LayerDefinition.create(mesh, GremlinShapes.TEXTURE_WIDTH, GremlinShapes.TEXTURE_HEIGHT);
	}

	@Override
	public void setupAnim(GremlinRenderer.State state) {
		super.setupAnim(state);
		float swing = state.walkAnimationPos * 0.9F;
		float amount = Math.min(state.walkAnimationSpeed, 1.0F);
		float breath = Mth.sin(state.ageInTicks * 0.08F) * 0.05F;
		this.leftLeg.xRot += Mth.cos(swing) * 1.1F * amount;
		this.rightLeg.xRot -= Mth.cos(swing) * 1.1F * amount;
		this.leftArm.xRot -= Mth.cos(swing) * 0.9F * amount;
		this.rightArm.xRot += Mth.cos(swing) * 0.9F * amount;
		this.leftArm.zRot -= 0.05F + breath;
		this.rightArm.zRot += 0.05F + breath;
	}
}
