package qualityoflife.client.coffee;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.PanBlockEntity;

/** A part of the item model of the pan: what is only there while someone pans. That is the sand in it, the water over it, and the glint of what they found. */
final class SandModel implements ItemModel, SpecialModelRenderer<Boolean> {
	private static final Identifier PAN = QualityOfLife.id("block/pan");
	private static final Identifier WATER_TEXTURE = QualityOfLife.id("textures/entity/pan_water.png");
	private static final Identifier GLINT_TEXTURE = QualityOfLife.id("textures/entity/pan_glint.png");
	/** From almost nothing to a full pan. */
	private static final List<ExtraModelKey<BlockStateModel>> SAND = List.of(ExtraModelKey.create(), ExtraModelKey.create(), ExtraModelKey.create(), ExtraModelKey.create());

	/** With so little sand it turns with the water, and must not touch the sticks. */
	private static final int LOOSE = 2;
	private static final float LOOSE_SCALE = 0.96F;
	private static final float STEP = 3.7F;
	private static final float WATER_SIZE = 13.0F;
	private static final int WATER_ALPHA = 165;
	/** The bottom of a river is darker than what is in the sun. */
	private static final float WATER_BRIGHTNESS = 0.8F;
	private static final float GLINT_TICKS = 9.0F;
	private static final float GLINT_SIZE = 2.6F;

	private final ModelRenderProperties properties;

	private SandModel(ModelRenderProperties properties) {
		this.properties = properties;
	}

	static void loadModels() {
		ModelLoadingPlugin.register(context -> {
			for (int i = 0; i < SAND.size(); i++) {
				context.addModel(SAND.get(i), SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/pan_silt_" + (i + 1))));
			}
		});
	}

	@Override
	public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		LivingEntity holder = owner == null ? null : owner.asLivingEntity();
		Sifting sifting = Sifting.of(holder);
		boolean inHand = context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;

		if (sifting != null && inHand && context.leftHand() == (sifting.hand().asArm(holder.getMainArm()) == HumanoidArm.LEFT)) {
			ItemStackRenderState.LayerRenderState layer = state.newLayer();
			layer.setupSpecialModel(this, context.firstPerson());
			this.properties.applyToLayer(layer, context);
		}
	}

	@Override
	public void submit(Boolean first, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
		PanPose.Held held = PanPose.drawn();

		if (held == null) {
			return;
		}

		// In pixels from the middle of the pan, like its movement.
		pose.pushPose();
		pose.translate(0.5F, 0.125F, 0.5F);
		pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

		if (held.sand() > 0) {
			submitSand(held, pose, collector, light, outline);
		}

		// Others see the real water, and real particles.
		if (first) {
			PoseStack view = PanPose.drawnView(held);
			submitWater(held, view, collector, light);
			held.drops().submit(view, collector, held.partialTick(), light);
		}

		if (held.glintTime() >= 0.0F && held.glintTime() < GLINT_TICKS) {
			for (int place = 0; place < PanBlockEntity.PLACES; place++) {
				if ((held.found() & 1 << place) != 0) {
					submitGlint(held.glintTime(), place, pose, collector);
				}
			}
		}

		pose.popPose();
	}

	private static void submitSand(PanPose.Held held, PoseStack pose, SubmitNodeCollector collector, int light, int outline) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		Minecraft.getInstance().getModelManager().getModel(SAND.get(held.sand() - 1)).collectParts(RandomSource.createThreadLocalInstance(), parts);
		pose.pushPose();

		if (held.sand() <= LOOSE) {
			pose.rotate(new Quaternionf().rotationY(held.turn()));
			pose.scale(LOOSE_SCALE, 1.0F, LOOSE_SCALE);
		}

		pose.scale(16.0F, 16.0F, 16.0F);
		pose.translate(-0.5F, -0.125F, -0.5F);
		collector.submitBlockModel(pose, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS, light, OverlayTexture.NO_OVERLAY, outline);
		pose.popPose();
	}

	/** The pan is drawn in front of everything else, so the water over it is too. */
	private static void submitWater(PanPose.Held held, PoseStack pose, SubmitNodeCollector collector, int light) {
		float immersed = held.lift() * Mth.clamp((PanMotion.WATER + 3.5F - held.motion().y()) / 3.0F, 0.0F, 1.0F);

		if (immersed == 0.0F) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		int color = ARGB.color((int) (WATER_ALPHA * immersed), ARGB.scaleRGB(BiomeColors.getAverageWaterColor(client.level, client.player.blockPosition()), WATER_BRIGHTNESS));
		collector.order(1).submitCustomGeometry(pose, RenderTypes.entityTranslucent(WATER_TEXTURE), (last, buffer) ->
				quad(last, buffer, new Vector3f(0.0F, PanMotion.WATER, PanMotion.DIP_Z), new Vector3f(WATER_SIZE, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, -WATER_SIZE), color, light));
	}

	/** It flashes twice, and always faces whoever looks at it. */
	private static void submitGlint(float time, int place, PoseStack pose, SubmitNodeCollector collector) {
		float size = GLINT_SIZE * Mth.sin(time / GLINT_TICKS * Mth.PI) * (0.75F + 0.25F * Mth.cos(time / GLINT_TICKS * 2.0F * Mth.TWO_PI));
		pose.pushPose();
		pose.translate((place % 3 - 1) * STEP, 1.5F, (place / 3 - 1) * STEP);
		pose.rotate(toCamera(pose));
		// In front of everything in the pan.
		pose.translate(0.0F, 0.0F, 3.0F);
		collector.order(2).submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(GLINT_TEXTURE), (last, buffer) ->
				quad(last, buffer, new Vector3f(), new Vector3f(size, 0.0F, 0.0F), new Vector3f(0.0F, size, 0.0F), -1, LightCoordsUtil.FULL_BRIGHT));
		pose.popPose();
	}

	/** Turns something to whoever looks at it. Hands are drawn like everything else in the world, as if the camera did not turn. */
	static Quaternionf toCamera(PoseStack pose) {
		return pose.last().pose().getUnnormalizedRotation(new Quaternionf()).conjugate().mul(Minecraft.getInstance().gameRenderer.mainCamera().rotation());
	}

	/** From its middle to the right and to the top. */
	static void quad(PoseStack.Pose pose, VertexConsumer buffer, Vector3f middle, Vector3f right, Vector3f up, int color, int light) {
		vertex(pose, buffer, new Vector3f(middle).sub(right).add(up), 0.0F, 0.0F, color, light);
		vertex(pose, buffer, new Vector3f(middle).sub(right).sub(up), 0.0F, 1.0F, color, light);
		vertex(pose, buffer, new Vector3f(middle).add(right).sub(up), 1.0F, 1.0F, color, light);
		vertex(pose, buffer, new Vector3f(middle).add(right).add(up), 1.0F, 0.0F, color, light);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vector3f place, float u, float v, int color, int light) {
		buffer.addVertex(pose, place).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** It is never drawn in a slot, where the game asks for this. */
	@Override
	public void getExtents(Consumer<Vector3fc> extents) {
		extents.accept(new Vector3f());
	}

	@Override
	public @Nullable Boolean extractArgument(ItemStack stack) {
		return null;
	}

	record Unbaked() implements ItemModel.Unbaked {
		static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

		@Override
		public MapCodec<Unbaked> type() {
			return CODEC;
		}

		@Override
		public void resolveDependencies(Resolver resolver) {
			resolver.markDependency(PAN);
		}

		@Override
		public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
			ResolvedModel pan = context.blockModelBaker().getModel(PAN);
			ModelRenderProperties properties = ModelRenderProperties.fromResolvedModel(context.blockModelBaker(), pan, pan.getTopTextureSlots());
			PanPose.setTransforms(properties.transforms());
			return new SandModel(properties);
		}
	}
}
