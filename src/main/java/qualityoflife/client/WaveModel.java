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

/** A blaze made of water: a head with fins and a breaking wave on top, and three rings of rods that rise and fall like the sea. */
public class WaveModel extends EntityModel<WaveRenderer.State> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(QualityOfLife.id("wave"), "main");

	private static final int RINGS = 3;
	private static final int RODS = 4;
	private static final float[] DISTANCE = {7.5F, 6.0F, 4.0F};
	private static final float[] HEIGHT = {6.5F, 11.5F, 17.5F};
	private static final float HEAD_Y = 4.0F;
	private static final float HEART_Y = 10.0F;

	private final ModelPart head;
	private final ModelPart leftFin;
	private final ModelPart rightFin;
	private final ModelPart heart;
	private final ModelPart[][] rods = new ModelPart[RINGS][RODS];

	public WaveModel(ModelPart root) {
		super(root);
		this.head = root.getChild("head");
		this.leftFin = this.head.getChild("left_fin");
		this.rightFin = this.head.getChild("right_fin");
		this.heart = root.getChild("heart");

		for (int ring = 0; ring < RINGS; ring++) {
			for (int i = 0; i < RODS; i++) {
				this.rods[ring][i] = root.getChild("rod" + ring + i);
			}
		}
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
				.texOffs(0, 16).addBox(0.0F, -14.0F, -6.0F, 0.0F, 6.0F, 12.0F), PartPose.offset(0.0F, HEAD_Y, 0.0F));
		CubeListBuilder fin = CubeListBuilder.create().texOffs(32, 16).addBox(0.0F, -4.0F, 0.0F, 0.0F, 7.0F, 5.0F);
		head.addOrReplaceChild("left_fin", fin, PartPose.offset(4.0F, -4.0F, -1.0F));
		head.addOrReplaceChild("right_fin", fin, PartPose.offset(-4.0F, -4.0F, -1.0F));
		root.addOrReplaceChild("heart", CubeListBuilder.create().texOffs(40, 0).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F), PartPose.offset(0.0F, HEART_Y, 0.0F));

		for (int ring = 0; ring < RINGS; ring++) {
			for (int i = 0; i < RODS; i++) {
				root.addOrReplaceChild("rod" + ring + i, CubeListBuilder.create().texOffs(32, 0).addBox(-1.0F, -4.0F, -1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}

		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(WaveRenderer.State state) {
		super.setupAnim(state);
		float time = state.ageInTicks;
		float flap = 0.6F + Mth.sin(time * 0.15F) * 0.2F;
		this.head.y = HEAD_Y + Mth.sin(time * 0.08F) * 0.5F;
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		this.leftFin.yRot = flap;
		this.rightFin.yRot = -flap;
		this.heart.y = HEART_Y + Mth.sin(time * 0.1F) * 0.6F;
		this.heart.yRot = time * 0.1F;
		this.heart.zRot = 0.35F;
		// They spread out before it shoots.
		this.heart.xScale = this.heart.yScale = this.heart.zScale = 1.0F + 0.35F * state.charge;

		for (int ring = 0; ring < RINGS; ring++) {
			float direction = ring == 1 ? -1.0F : 1.0F;

			for (int i = 0; i < RODS; i++) {
				ModelPart rod = this.rods[ring][i];
				float place = Mth.TWO_PI * i / RODS + ring * Mth.PI / 4.0F;
				float angle = direction * time * 0.08F + place;
				float distance = DISTANCE[ring] + 1.5F * state.charge;
				rod.x = Mth.cos(angle) * distance;
				rod.z = Mth.sin(angle) * distance;
				// One after the other, like a wave that runs around.
				rod.y = HEIGHT[ring] + Mth.sin(time * 0.16F + place * 2.0F + ring) * 1.4F;
				rod.yRot = -angle;
				rod.zRot = (ring == 2 ? -0.14F : 0.0F) - 0.3F * state.charge;
			}
		}
	}
}
