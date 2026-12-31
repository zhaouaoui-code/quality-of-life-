package qualityoflife.client.shroom;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** A round spore with little thorns all over it. The mist around it is a model of its own, because it is see-through. */
public class ShroomlordSporeModel extends Model<Float> {
	public static final ModelLayerLocation SPORE = new ModelLayerLocation(QualityOfLife.id("shroomlord_spore"), "main");
	public static final ModelLayerLocation MIST = new ModelLayerLocation(QualityOfLife.id("shroomlord_spore"), "mist");

	private static final float EIGHTH = Mth.PI / 4.0F;

	/** One of the two groups of discs in the mist, or null. */
	private final @Nullable ModelPart inner;

	public ShroomlordSporeModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		this.inner = root.hasChild("inner") ? root.getChild("inner") : null;
	}

	public static LayerDefinition createSpore() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		CubeListBuilder core = CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F);
		root.addOrReplaceChild("core", core, PartPose.ZERO);
		root.addOrReplaceChild("turned", core, PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, EIGHTH, EIGHTH, 0.0F));
		CubeListBuilder thorns = CubeListBuilder.create().texOffs(20, 0).addBox(-0.5F, -4.5F, -0.5F, 1.0F, 9.0F, 1.0F);
		root.addOrReplaceChild("thorns_y", thorns, PartPose.ZERO);
		root.addOrReplaceChild("thorns_x", thorns, PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, Mth.HALF_PI));
		root.addOrReplaceChild("thorns_z", thorns, PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, Mth.HALF_PI, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 32);
	}

	/** Soft round discs that cross in the middle, so that it looks like a cloud from everywhere. Two groups of them turn against each other. */
	public static LayerDefinition createMist() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		addDiscs(root, CubeListBuilder.create().texOffs(0, 12).addBox(-7.0F, -7.0F, 0.0F, 14.0F, 14.0F, 0.0F));
		addDiscs(root.addOrReplaceChild("inner", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, EIGHTH, EIGHTH, 0.0F)),
				CubeListBuilder.create().texOffs(28, 12).addBox(-6.0F, -6.0F, 0.0F, 12.0F, 12.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 32);
	}

	private static void addDiscs(PartDefinition parent, CubeListBuilder disc) {
		parent.addOrReplaceChild("disc_z", disc, PartPose.ZERO);
		parent.addOrReplaceChild("disc_x", disc, PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, Mth.HALF_PI, 0.0F));
		parent.addOrReplaceChild("disc_y", disc, PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, Mth.HALF_PI, 0.0F, 0.0F));
	}

	/** @param age in ticks */
	@Override
	public void setupAnim(Float age) {
		super.setupAnim(age);
		this.root.xRot = 0.31F * age;
		this.root.yRot = 0.43F * age;
		float beat = 1.0F + 0.12F * Mth.sin(0.9F * age);
		this.root.xScale = beat;
		this.root.yScale = beat;
		this.root.zScale = beat;

		if (this.inner != null) {
			// Twice as fast, because the root turns it along with the others.
			this.inner.yRot -= 0.86F * age;
			this.inner.xRot -= 0.62F * age;
		}
	}
}
