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

/** A tree stump with a face and moss on it, above rods of wood that turn around a clump of roots, and a piece of the forest floor. */
public class GrazeModel extends EntityModel<GrazeRenderer.State> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(QualityOfLife.id("graze"), "main");

	private static final int RODS = 6;
	private static final int CLODS = 4;
	private static final float HEAD_Y = 4.0F;
	private static final float HEART_Y = 8.5F;
	private static final float BASE_Y = 17.0F;
	private static final float ROD_Y = 8.8F;
	private static final float CLOD_Y = 20.5F;

	private final ModelPart head;
	private final ModelPart heart;
	private final ModelPart base;
	private final ModelPart[] rods = new ModelPart[RODS];
	private final ModelPart[] clods = new ModelPart[CLODS];

	public GrazeModel(ModelPart root) {
		super(root);
		this.head = root.getChild("head");
		this.heart = root.getChild("heart");
		this.base = root.getChild("base");

		for (int i = 0; i < RODS; i++) {
			this.rods[i] = root.getChild("rod" + i);
		}

		for (int i = 0; i < CLODS; i++) {
			this.clods[i] = root.getChild("clod" + i);
		}
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
				.texOffs(0, 16).addBox(-4.5F, -8.6F, -4.5F, 9.0F, 3.0F, 9.0F), PartPose.offset(0.0F, HEAD_Y, 0.0F));
		CubeListBuilder moss = CubeListBuilder.create().texOffs(12, 28).addBox(-4.0F, 0.0F, 0.0F, 8.0F, 6.0F, 0.0F);
		head.addOrReplaceChild("moss_left", moss, PartPose.offsetAndRotation(4.3F, -6.4F, 0.0F, 0.0F, -Mth.HALF_PI, 0.0F));
		head.addOrReplaceChild("moss_right", moss, PartPose.offsetAndRotation(-4.3F, -6.4F, 0.0F, 0.0F, Mth.HALF_PI, 0.0F));
		head.addOrReplaceChild("moss_back", moss, PartPose.offsetAndRotation(0.0F, -6.4F, 4.3F, 0.0F, Mth.PI, 0.0F));
		// A mushroom, or the flower of a pale garden.
		CubeListBuilder plant = CubeListBuilder.create().texOffs(44, 28).addBox(-3.0F, -6.0F, 0.0F, 6.0F, 6.0F, 0.0F);
		head.addOrReplaceChild("plant_a", plant, PartPose.offsetAndRotation(1.5F, -8.4F, 1.0F, 0.0F, Mth.PI / 4.0F, 0.0F));
		head.addOrReplaceChild("plant_b", plant, PartPose.offsetAndRotation(1.5F, -8.4F, 1.0F, 0.0F, -Mth.PI / 4.0F, 0.0F));
		root.addOrReplaceChild("heart", CubeListBuilder.create().texOffs(36, 16).addBox(-2.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F), PartPose.offset(0.0F, HEART_Y, 0.0F));
		root.addOrReplaceChild("base", CubeListBuilder.create()
				.texOffs(32, 0).addBox(-4.0F, -2.0F, -4.0F, 8.0F, 4.0F, 8.0F)
				.texOffs(0, 36).addBox(-2.5F, 2.0F, -1.5F, 1.0F, 4.0F, 1.0F)
				.texOffs(0, 36).addBox(1.5F, 2.0F, 1.0F, 1.0F, 3.0F, 1.0F)
				.texOffs(0, 36).addBox(0.0F, 2.0F, -2.5F, 1.0F, 4.0F, 1.0F), PartPose.offset(0.0F, BASE_Y, 0.0F));

		for (int i = 0; i < RODS; i++) {
			root.addOrReplaceChild("rod" + i, CubeListBuilder.create().texOffs(56, 16).addBox(-1.0F, -4.5F, -1.0F, 2.0F, 9.0F, 2.0F), PartPose.ZERO);
		}

		for (int i = 0; i < CLODS; i++) {
			root.addOrReplaceChild("clod" + i, CubeListBuilder.create().texOffs(0, 28).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F), PartPose.ZERO);
		}

		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(GrazeRenderer.State state) {
		super.setupAnim(state);
		float time = state.ageInTicks;
		float crouch = Math.max(-state.stretch, 0.0F);
		float leap = Math.max(state.stretch, 0.0F);
		float bob = Mth.sin(time * 0.1F) * 0.4F;
		// When it crouches everything moves together, and in the air it is pulled apart.
		this.head.y = HEAD_Y + bob + 6.0F * crouch - 1.5F * leap;
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		this.heart.y = HEART_Y + bob * 0.5F + 5.0F * crouch;
		this.heart.yRot = -time * 0.06F;
		this.base.y = BASE_Y + 1.5F * crouch - 1.0F * leap;
		this.base.yRot = time * 0.04F;

		for (int i = 0; i < RODS; i++) {
			ModelPart rod = this.rods[i];
			float angle = time * 0.09F + Mth.TWO_PI * i / RODS;
			float distance = 6.0F + 1.5F * crouch - 1.0F * leap;
			rod.x = Mth.cos(angle) * distance;
			rod.z = Mth.sin(angle) * distance;
			rod.y = ROD_Y + (i % 2) * 1.6F + Mth.sin(time * 0.12F + i * 2.0F) * 0.5F + 4.5F * crouch + 1.0F * leap;
			rod.yRot = -angle;
			rod.zRot = -0.17F - 0.45F * crouch + 0.35F * leap;
		}

		for (int i = 0; i < CLODS; i++) {
			ModelPart clod = this.clods[i];
			float angle = -time * 0.13F + Mth.TWO_PI * i / CLODS;
			float distance = 6.5F + 1.5F * crouch - 2.5F * leap;
			clod.x = Mth.cos(angle) * distance;
			clod.z = Mth.sin(angle) * distance;
			clod.y = CLOD_Y - (i % 2) * 1.5F + Mth.sin(time * 0.2F + i) * 0.6F + 1.0F * crouch + 2.0F * leap;
			clod.yRot = -angle * 2.0F;
			clod.xRot = i * 0.4F;
		}
	}
}
