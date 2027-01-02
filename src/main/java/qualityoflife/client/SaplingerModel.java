package qualityoflife.client;

import java.util.List;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;
import qualityoflife.sapling.SaplingerType;

/** A trunk with a face and two little feet, and leaves in the shape of the sapling it is. */
public class SaplingerModel extends EntityModel<LivingEntityRenderState> {
	private static final float FEET_TOP = 22.0F;

	private final ModelPart leaves;
	private final ModelPart leftFoot;
	private final ModelPart rightFoot;

	private record Box(int u, int v, int x, int y, int z, int width, int height, int depth) {
	}

	/** Leaf boxes are measured from the top of the trunk. */
	private record Shape(int trunkHeight, int trunkWidth, int trunkU, int trunkV, List<Box> leaves) {
	}

	public SaplingerModel(ModelPart root) {
		super(root);
		this.leaves = root.getChild("leaves");
		this.leftFoot = root.getChild("left_foot");
		this.rightFoot = root.getChild("right_foot");
	}

	public static ModelLayerLocation layer(SaplingerType type) {
		return new ModelLayerLocation(QualityOfLife.id(type.id() + "_saplinger"), "main");
	}

	public static LayerDefinition createLayer(SaplingerType type) {
		Shape shape = shape(type);
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartPose trunkTop = PartPose.offset(0.0F, FEET_TOP - shape.trunkHeight, 0.0F);
		float half = shape.trunkWidth / 2.0F;
		root.addOrReplaceChild("trunk", CubeListBuilder.create().texOffs(shape.trunkU, shape.trunkV)
				.addBox(-half, 0.0F, -half, shape.trunkWidth, shape.trunkHeight, shape.trunkWidth), trunkTop);
		CubeListBuilder leaves = CubeListBuilder.create();
		float larger = 0.0F;

		for (Box box : shape.leaves) {
			// Each is a tiny bit larger than the one before. Two sides in exactly the same place would flicker.
			larger += 0.01F;
			leaves.texOffs(box.u, box.v).addBox(box.x, box.y, box.z, box.width, box.height, box.depth, new CubeDeformation(larger));
		}

		root.addOrReplaceChild("leaves", leaves, trunkTop);
		CubeListBuilder foot = CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, 0.0F, -1.5F, 2.0F, 2.0F, 3.0F);
		root.addOrReplaceChild("left_foot", foot, PartPose.offset(1.4F, FEET_TOP, 0.0F));
		root.addOrReplaceChild("right_foot", foot, PartPose.offset(-1.4F, FEET_TOP, 0.0F));
		return LayerDefinition.create(mesh, 64, 128);
	}

	private static Box box(int u, int v, int x, int y, int z, int width, int height, int depth) {
		return new Box(u, v, x, y, z, width, height, depth);
	}

	private static Shape shape(SaplingerType type) {
		return switch (type) {
			case OAK -> new Shape(7, 4, 10, 0, List.of(
				box(0, 11, -5, -4, -5, 10, 5, 10),
				box(0, 26, -4, -8, -3, 7, 4, 7),
				box(28, 26, -1, -10, -2, 3, 2, 3),
				box(40, 26, 4, -6, -1, 3, 3, 3),
				box(52, 26, -7, -3, 1, 3, 3, 3)));
			case BIRCH -> new Shape(8, 4, 10, 0, List.of(
				box(26, 0, -4, -3, -4, 8, 4, 8),
				box(0, 12, -5, -8, -5, 10, 5, 10),
				box(0, 27, -3, -12, -3, 7, 4, 7),
				box(28, 27, -1, -14, -1, 3, 2, 3)));
			case SPRUCE -> new Shape(6, 4, 10, 0, List.of(
				box(0, 10, -6, -2, -6, 12, 3, 12),
				box(0, 25, -5, -5, -5, 10, 3, 10),
				box(0, 38, -3, -9, -3, 7, 4, 7),
				box(28, 38, -2, -12, -2, 4, 3, 4),
				box(44, 38, -1, -14, -1, 2, 2, 2)));
			case JUNGLE -> new Shape(9, 4, 10, 0, List.of(
				box(26, 0, -4, -5, -4, 8, 6, 8),
				box(0, 14, -3, -10, -4, 7, 5, 7),
				box(28, 14, 4, -4, -2, 3, 3, 3),
				box(40, 14, -7, -7, 0, 3, 3, 3),
				box(52, 14, -1, -12, -1, 3, 2, 3)));
			case DARK_OAK -> new Shape(7, 6, 10, 0, List.of(
				box(0, 13, -7, -4, -7, 14, 5, 14),
				box(0, 32, -5, -7, -4, 9, 3, 9),
				box(36, 32, 1, -9, -2, 4, 2, 4),
				box(52, 32, -6, -6, 1, 3, 2, 3)));
			case CHERRY -> new Shape(8, 4, 10, 0, List.of(
				box(26, 0, -6, -2, -1, 12, 3, 2),
				box(0, 12, -7, -6, -5, 2, 5, 6),
				box(16, 12, 5, -3, 0, 2, 2, 5),
				box(30, 12, 5, -7, 3, 2, 4, 2),
				box(38, 12, -1, -6, 0, 2, 5, 2),
				box(0, 23, -9, -8, -4, 7, 5, 7),
				box(28, 23, -8, -9, -3, 5, 2, 4),
				box(0, 35, -4, -10, -2, 6, 6, 6),
				box(24, 35, -2, -11, 0, 3, 2, 3),
				box(36, 35, 3, -9, -3, 6, 5, 7),
				box(0, 47, 4, -10, -1, 4, 2, 4),
				box(16, 47, -3, -5, -5, 4, 3, 4),
				box(32, 47, -6, -4, 1, 3, 4, 3),
				box(44, 47, 5, -5, -4, 3, 3, 3)));
			case PALE_OAK -> new Shape(9, 5, 10, 0, List.of(
				box(30, 0, -1, -6, -1, 3, 7, 3),
				box(0, 14, -5, -9, -4, 10, 5, 9),
				box(38, 14, -2, -12, -3, 6, 4, 6),
				box(0, 28, 0, -14, -1, 3, 3, 3),
				box(12, 28, -7, -6, -3, 4, 4, 6),
				box(32, 28, 3, -8, -2, 4, 5, 6),
				box(0, 39, -4, -6, 3, 6, 4, 4),
				box(20, 39, -6, -3, -2, 1, 8, 4),
				box(30, 39, -5, -3, -2, 3, 4, 1),
				box(38, 39, 5, -4, -1, 1, 6, 4),
				box(48, 39, -3, -3, 5, 4, 7, 1)));
			case POPLAR -> new Shape(8, 4, 10, 0, List.of(
				box(26, 0, -4, -3, -4, 8, 4, 8),
				box(0, 12, -3, -5, -3, 6, 3, 6),
				box(24, 12, -2, -7, -2, 4, 3, 4),
				box(0, 21, -4, -10, -4, 8, 4, 8),
				box(32, 21, -3, -13, -3, 6, 4, 6),
				box(0, 33, -2, -16, -2, 4, 4, 4),
				box(16, 33, -1, -18, -1, 2, 3, 2),
				box(24, 33, 3, -6, -1, 2, 4, 2),
				box(32, 33, -5, -12, 0, 2, 3, 2)));
			case MANGROVE -> new Shape(8, 4, 0, 5, List.of(
				box(0, 17, -3, -4, -3, 6, 5, 6),
				box(16, 5, -4, -9, -4, 7, 5, 7),
				box(48, 5, -2, -12, -2, 4, 3, 4),
				box(28, 17, -1, -16, -1, 2, 4, 2),
				box(10, 0, 1, -19, -1, 4, 3, 2),
				box(22, 0, -5, -17, -1, 4, 3, 2),
				box(36, 17, 3, -5, -1, 3, 3, 3),
				box(48, 17, 4, -2, 0, 1, 5, 1),
				box(38, 0, 2, 3, -2, 3, 1, 1),
				box(52, 17, 4, 4, -2, 1, 5, 1),
				box(46, 0, -6, 2, -2, 4, 1, 1),
				box(24, 17, -6, 3, -2, 1, 6, 1),
				box(0, 28, 2, 1, 1, 4, 1, 1),
				box(44, 5, 5, 2, 1, 1, 7, 1),
				box(56, 0, -4, 4, 1, 2, 1, 1),
				box(34, 0, -4, 5, 1, 1, 4, 1)));
			case ACACIA -> new Shape(9, 3, 52, 5, List.of(
				box(0, 5, -7, -3, -6, 13, 2, 13),
				box(0, 20, -5, -1, -4, 9, 1, 9),
				box(28, 0, -3, 0, -1, 7, 1, 2),
				box(36, 20, 2, -7, 1, 2, 4, 2),
				box(0, 30, -1, -9, -2, 9, 2, 8),
				box(10, 0, 1, -7, 0, 5, 1, 4)));
			case COFFEE -> new Shape(7, 4, 40, 5, List.of(
				box(0, 5, -5, -6, -5, 10, 7, 10),
				box(0, 38, -4, -8, -4, 8, 2, 8),
				box(0, 48, -6, -5, -3, 12, 4, 6),
				box(0, 22, -3, -5, -6, 6, 4, 12),
				box(10, 0, -4, -1, -7, 2, 2, 2),
				box(18, 0, 2, -3, -7, 2, 2, 2),
				box(26, 0, 5, 0, -2, 2, 2, 2),
				box(34, 0, -7, -2, 1, 2, 2, 2),
				box(42, 0, 1, -9, -2, 2, 2, 2),
				box(50, 0, -3, 1, 4, 2, 2, 2)));
			case CRIMSON -> new Shape(11, 5, 10, 0, List.of(
				box(0, 16, -5, -3, -5, 10, 4, 10),
				box(40, 16, -3, -5, -3, 6, 2, 6),
				box(0, 30, 3, 1, -5, 2, 2, 2),
				box(8, 30, -5, 1, 2, 2, 3, 2)));
			case WARPED -> new Shape(11, 5, 10, 0, List.of(
				box(0, 16, -5, -2, -5, 10, 3, 10),
				box(0, 29, -4, -4, -4, 8, 2, 8),
				box(32, 29, -5, 1, -4, 2, 3, 2),
				box(40, 29, 3, 1, 3, 2, 2, 2)));
			case CHORUS -> new Shape(8, 4, 10, 0, List.of(
				box(26, 0, -4, -7, -4, 8, 8, 8),
				box(0, 16, 4, 2, -1, 3, 2, 2),
				box(10, 16, 6, -1, -2, 4, 4, 4),
				box(26, 16, -6, 4, -1, 3, 2, 2),
				box(36, 16, -9, 1, -2, 4, 4, 4)));
		};
	}

	@Override
	public void setupAnim(LivingEntityRenderState state) {
		super.setupAnim(state);
		float swing = state.walkAnimationPos * 0.9F;
		float amount = Math.min(state.walkAnimationSpeed, 1.0F);
		this.leftFoot.xRot = Mth.cos(swing) * 1.2F * amount;
		this.rightFoot.xRot = Mth.cos(swing + Mth.PI) * 1.2F * amount;
		this.leaves.zRot = Mth.sin(swing) * 0.1F * amount + Mth.sin(state.ageInTicks * 0.05F) * 0.03F;
	}
}
