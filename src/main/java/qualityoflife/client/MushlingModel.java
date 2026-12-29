package qualityoflife.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;

/** A mushroom with a face and two little feet. */
public class MushlingModel extends EntityModel<MushlingRenderState> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(QualityOfLife.id("mushling"), "main");

	private final ModelPart cap;
	private final ModelPart leftFoot;
	private final ModelPart rightFoot;

	public MushlingModel(ModelPart root) {
		super(root);
		this.cap = root.getChild("cap");
		this.leftFoot = root.getChild("left_foot");
		this.rightFoot = root.getChild("right_foot");
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("stem", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, 0.0F, -3.0F, 6.0F, 7.0F, 6.0F),
				PartPose.offset(0.0F, 15.0F, 0.0F));
		root.addOrReplaceChild("cap", CubeListBuilder.create()
				.texOffs(0, 16).addBox(-5.0F, -4.0F, -5.0F, 10.0F, 4.0F, 10.0F)
				.texOffs(0, 32).addBox(-4.0F, -6.0F, -4.0F, 8.0F, 2.0F, 8.0F),
				PartPose.offset(0.0F, 15.0F, 0.0F));
		CubeListBuilder foot = CubeListBuilder.create().texOffs(24, 0).addBox(-1.0F, 0.0F, -1.5F, 2.0F, 2.0F, 3.0F);
		root.addOrReplaceChild("left_foot", foot, PartPose.offset(1.6F, 22.0F, 0.0F));
		root.addOrReplaceChild("right_foot", foot, PartPose.offset(-1.6F, 22.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(MushlingRenderState state) {
		super.setupAnim(state);
		float swing = state.walkAnimationPos * 0.9F;
		float amount = Math.min(state.walkAnimationSpeed, 1.0F);
		this.leftFoot.xRot = Mth.cos(swing) * 1.2F * amount;
		this.rightFoot.xRot = Mth.cos(swing + Mth.PI) * 1.2F * amount;
		this.cap.zRot = Mth.sin(swing) * 0.12F * amount;
	}
}
