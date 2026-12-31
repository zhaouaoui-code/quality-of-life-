package qualityoflife.client.shroom;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.RegistrationHelper;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;
import qualityoflife.shroom.Shrooms;

/**
 * What sticks out of a spore chestplate that somebody wears: a mushroom cap on each shoulder, small mushrooms on one of
 * them, and the heart on the chest, which glows. All the rest is drawn by the game, like any other armor. When it is broken,
 * pieces are missing, and the heart is dark.
 */
public class SporeChestplateLayer extends RenderLayer<HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(QualityOfLife.id("spore_chestplate"), "main");
	public static final ModelLayerLocation BROKEN_LAYER = new ModelLayerLocation(QualityOfLife.id("spore_chestplate"), "broken");

	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/spore_chestplate.png");
	private static final Identifier BROKEN_TEXTURE = QualityOfLife.id("textures/entity/spore_chestplate_broken.png");
	/** What the game draws. */
	private static final ResourceKey<EquipmentAsset> ARMOR = ResourceKey.create(EquipmentAssets.ROOT_ID, QualityOfLife.id("spore"));
	private static final ResourceKey<EquipmentAsset> BROKEN_ARMOR = ResourceKey.create(EquipmentAssets.ROOT_ID, QualityOfLife.id("spore_broken"));
	/** The game draws the armor first, then its trim. The light of the heart falls onto both. */
	private static final int AFTER_ARMOR = 8;

	/** How far the caps hang down on the outer side. */
	private static final float CAP_TILT = 11.0F * Mth.DEG_TO_RAD;
	/** How far a cap leans over when the arm is stretched out. Far less than the arm, or it would tip off the shoulder. */
	private static final float SHOULDER_LEAN = 32.0F * Mth.DEG_TO_RAD;
	/** The heart swells once in this many ticks. */
	private static final float HEARTBEAT = 50.0F;

	private final RenderType glowType = RenderTypes.entityTranslucentEmissive(TEXTURE);
	private final Look whole;
	private final Look broken;
	private final ModelPart glow;

	private record Look(RenderType type, ModelPart rightShoulder, ModelPart leftShoulder, ModelPart heart) {
		// From both sides, because one can look into it through its holes.
		Look(Identifier texture, ModelPart root) {
			this(RenderTypes.armorCutoutNoCull(texture), root.getChild("right_shoulder"), root.getChild("left_shoulder"), root.getChild("heart"));
		}
	}

	private SporeChestplateLayer(RenderLayerParent<HumanoidRenderState, HumanoidModel<HumanoidRenderState>> wearer, ModelPart whole, ModelPart broken) {
		super(wearer);
		this.whole = new Look(TEXTURE, whole);
		this.broken = new Look(BROKEN_TEXTURE, broken);
		this.glow = whole.getChild("glow");
	}

	/** For everybody on whom the game draws armor: players, armor stands, zombies, skeletons, piglins and the like. */
	@SuppressWarnings("unchecked")
	static void addTo(LivingEntityRenderer<?, ?, ?> renderer, RegistrationHelper helper, EntityRendererProvider.Context context) {
		if (renderer instanceof AvatarRenderer || renderer instanceof ArmorStandRenderer || renderer instanceof HumanoidMobRenderer) {
			var wearer = (RenderLayerParent<HumanoidRenderState, HumanoidModel<HumanoidRenderState>>) (RenderLayerParent<?, ?>) renderer;
			helper.register(new SporeChestplateLayer(wearer, context.bakeLayer(LAYER), context.bakeLayer(BROKEN_LAYER)));
		}
	}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("right_shoulder", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-4.0F, -1.0F, -4.0F, 6.0F, 2.0F, 8.0F)
				.texOffs(0, 10).addBox(-3.0F, -2.6F, -3.0F, 4.0F, 2.0F, 6.0F), PartPose.offsetAndRotation(-1.0F, -3.0F, 0.0F, 0.0F, 0.0F, -CAP_TILT));
		PartDefinition left = root.addOrReplaceChild("left_shoulder", CubeListBuilder.create(), PartPose.ZERO);
		left.addOrReplaceChild("cap", CubeListBuilder.create().mirror()
				.texOffs(0, 0).addBox(-2.0F, -1.0F, -4.0F, 6.0F, 2.0F, 8.0F)
				.texOffs(0, 10).addBox(-1.0F, -2.6F, -3.0F, 4.0F, 2.0F, 6.0F), PartPose.offsetAndRotation(1.0F, -3.0F, 0.0F, 0.0F, 0.0F, CAP_TILT));
		// Far enough from the head for a helmet, and low enough for a mushroom cap on it.
		left.addOrReplaceChild("mushroom", CubeListBuilder.create()
				.texOffs(40, 6).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F)
				.texOffs(28, 6).addBox(-1.5F, -3.6F, -1.5F, 3.0F, 2.0F, 3.0F), turned(2.8F, -4.3F, 2.0F, -10.0F, 20.0F, 12.0F));
		left.addOrReplaceChild("small_mushroom", CubeListBuilder.create()
				.texOffs(44, 6).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 1.0F, 1.0F)
				.texOffs(28, 12).addBox(-1.0F, -1.9F, -1.0F, 2.0F, 1.0F, 2.0F), turned(2.8F, -4.9F, -2.1F, 14.0F, -15.0F, 14.0F));
		root.addOrReplaceChild("heart", heart(CubeListBuilder.create(), 0.0F), PartPose.ZERO);
		// A bit bigger than the heart, or the two would be at the same place. Behind it, the light that falls onto the cap skin.
		root.addOrReplaceChild("glow", heart(CubeListBuilder.create(), 0.1F)
				.texOffs(0, 20).addBox(-4.0F, 0.0F, -3.25F, 8.0F, 8.0F, 0.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 32);
	}

	/** The same with cuts through the caps, where one sees the pale flesh. The piece with the bigger mushroom is gone, and so is a corner of the heart. */
	public static LayerDefinition createBrokenLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		// The front corner on the outer side broke off.
		root.addOrReplaceChild("right_shoulder", CubeListBuilder.create()
				.texOffs(0, 14).addBox(-4.0F, -1.0F, -1.0F, 6.0F, 2.0F, 5.0F)
				.texOffs(22, 14).addBox(-1.0F, -1.0F, -4.0F, 3.0F, 2.0F, 3.0F)
				.texOffs(36, 14).addBox(-2.0F, -1.0F, -2.0F, 1.0F, 2.0F, 1.0F)
				.texOffs(0, 21).addBox(-3.0F, -2.6F, 0.0F, 4.0F, 2.0F, 3.0F)
				.texOffs(14, 21).addBox(-1.0F, -2.6F, -1.0F, 2.0F, 2.0F, 1.0F)
				.texOffs(20, 21).addBox(-1.0F, -1.6F, -3.0F, 2.0F, 1.0F, 2.0F), PartPose.offsetAndRotation(-1.0F, -3.0F, 0.0F, 0.0F, 0.0F, -CAP_TILT));
		PartDefinition left = root.addOrReplaceChild("left_shoulder", CubeListBuilder.create(), PartPose.ZERO);
		// Here it is the back corner.
		left.addOrReplaceChild("cap", CubeListBuilder.create().mirror()
				.texOffs(0, 0).addBox(-2.0F, -1.0F, -4.0F, 6.0F, 2.0F, 6.0F)
				.texOffs(24, 0).addBox(-2.0F, -1.0F, 2.0F, 4.0F, 2.0F, 2.0F)
				.texOffs(0, 8).addBox(-1.0F, -2.6F, -3.0F, 4.0F, 2.0F, 4.0F)
				.texOffs(16, 8).addBox(-1.0F, -2.6F, 1.0F, 2.0F, 2.0F, 2.0F), PartPose.offsetAndRotation(1.0F, -3.0F, 0.0F, 0.0F, 0.0F, CAP_TILT));
		left.addOrReplaceChild("small_mushroom", CubeListBuilder.create()
				.texOffs(52, 0).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 1.0F, 1.0F)
				.texOffs(44, 0).addBox(-1.0F, -1.9F, -1.0F, 2.0F, 1.0F, 2.0F), turned(2.8F, -4.9F, -2.1F, 24.0F, -15.0F, 20.0F));
		root.addOrReplaceChild("heart", CubeListBuilder.create()
				.texOffs(36, 4).addBox(-2.0F, 3.0F, -3.6F, 4.0F, 2.0F, 1.0F)
				.texOffs(46, 4).addBox(-1.0F, 2.0F, -3.6F, 2.0F, 4.0F, 1.0F)
				.texOffs(52, 4).addBox(-1.0F, 3.0F, -4.1F, 1.0F, 2.0F, 1.0F)
				.texOffs(56, 4).addBox(0.0F, 4.0F, -4.1F, 1.0F, 1.0F, 1.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 32);
	}

	private static CubeListBuilder heart(CubeListBuilder cubes, float bigger) {
		CubeDeformation deformation = new CubeDeformation(bigger);
		return cubes.texOffs(28, 0).addBox(-2.0F, 3.0F, -3.6F, 4.0F, 2.0F, 1.0F, deformation)
				.texOffs(38, 0).addBox(-1.0F, 2.0F, -3.6F, 2.0F, 4.0F, 1.0F, deformation)
				.texOffs(44, 0).addBox(-1.0F, 3.0F, -4.1F, 2.0F, 2.0F, 1.0F, deformation);
	}

	private static PartPose turned(float x, float y, float z, float xDegrees, float yDegrees, float zDegrees) {
		return PartPose.offsetAndRotation(x, y, z, xDegrees * Mth.DEG_TO_RAD, yDegrees * Mth.DEG_TO_RAD, zDegrees * Mth.DEG_TO_RAD);
	}

	/** The game asks the item what to draw on whoever wears it, and an item always says the same. */
	public static ResourceKey<EquipmentAsset> choose(ResourceKey<EquipmentAsset> armor, ItemStack stack) {
		return armor.equals(ARMOR) && BrokenItems.isBroken(stack) ? BROKEN_ARMOR : armor;
	}

	/** The same item, but its trim is only drawn where there is armor below it, and not across the holes. */
	public static ItemStack tearTrim(ItemStack stack) {
		ArmorTrim trim = stack.is(Shrooms.SPORE_CHESTPLATE) && BrokenItems.isBroken(stack) ? stack.get(DataComponents.TRIM) : null;

		if (trim == null || trim.pattern().value().decal()) {
			return stack;
		}

		TrimPattern pattern = trim.pattern().value();
		ItemStack torn = stack.copy();
		torn.set(DataComponents.TRIM, new ArmorTrim(trim.material(), Holder.direct(new TrimPattern(pattern.assetId(), pattern.description(), true))));
		return torn;
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, HumanoidRenderState state, float yRot, float xRot) {
		if (!state.chestEquipment.is(Shrooms.SPORE_CHESTPLATE)) {
			return;
		}

		// Little ones have other arms, and only wear what the game draws.
		if (state.isBaby || state instanceof ArmorStandRenderState stand && stand.isSmall) {
			return;
		}

		boolean isBroken = BrokenItems.isBroken(state.chestEquipment);
		Look look = isBroken ? this.broken : this.whole;
		HumanoidModel<HumanoidRenderState> wearer = getParentModel();
		pose.pushPose();
		wearer.root().translateAndRotate(pose);
		submitShoulder(look.rightShoulder, look.type, wearer.rightArm, wearer.body, pose, collector, light);
		submitShoulder(look.leftShoulder, look.type, wearer.leftArm, wearer.body, pose, collector, light);
		wearer.body.translateAndRotate(pose);
		submit(look.heart, look.type, pose, collector, light);

		if (!isBroken) {
			submitGlow(pose, collector, state.ageInTicks);
		}

		pose.popPose();
	}

	/** The light of the heart. */
	private void submitGlow(PoseStack pose, SubmitNodeCollector collector, float age) {
		// Never so faint that the game would leave out the edge of the light.
		int color = ARGB.white(0.85F + 0.15F * Mth.sin(age * Mth.TWO_PI / HEARTBEAT));
		collector.order(AFTER_ARMOR).submitCustomGeometry(pose, this.glowType, (last, buffer) -> {
			PoseStack place = new PoseStack();
			place.last().set(last);
			this.glow.render(place, buffer, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
		});
	}

	/** Draws a cap on top of a shoulder. It turns with the body, and leans a bit to where the hand is. */
	private void submitShoulder(ModelPart cap, RenderType type, ModelPart arm, ModelPart body, PoseStack pose, SubmitNodeCollector collector, int light) {
		Quaternionf turnOfBody = turnOf(body);
		// Seen from the body, where an arm that hangs down points to (0, 1, 0).
		Vector3f hand = new Vector3f(0.0F, 1.0F, 0.0F).rotate(turnOf(arm)).rotate(turnOfBody.conjugate(new Quaternionf()));
		pose.pushPose();
		pose.translate(arm.x / 16.0F, arm.y / 16.0F, arm.z / 16.0F);
		pose.rotate(turnOfBody);
		pose.rotate(new Quaternionf().rotationZYX(-hand.x * SHOULDER_LEAN, 0.0F, hand.z * SHOULDER_LEAN));
		submit(cap, type, pose, collector, light);
		pose.popPose();
	}

	/** In the order in which the game turns the parts of its models. */
	private static Quaternionf turnOf(ModelPart part) {
		return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	private void submit(ModelPart thing, RenderType type, PoseStack pose, SubmitNodeCollector collector, int light) {
		collector.submitModelPart(thing, pose, type, light, OverlayTexture.NO_OVERLAY, null);
	}
}
