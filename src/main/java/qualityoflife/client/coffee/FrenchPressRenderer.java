package qualityoflife.client.coffee;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.FrenchPressBlockEntity;
import qualityoflife.coffee.Roast;

/**
 * Draws the plunger and the beans of a French press. The glass and what it is filled with are ordinary block models, which
 * the game draws after this, because they are see-through.
 */
public class FrenchPressRenderer implements BlockEntityRenderer<FrenchPressBlockEntity, FrenchPressRenderer.State> {
	/** How far the plunger goes down with each step. */
	private static final float STEP = 1.2F / 16.0F;

	private static final ExtraModelKey<BlockStateModel> PLUNGER = ExtraModelKey.create();
	/** The first and the second bean lie in different places. */
	private static final List<Map<Roast, ExtraModelKey<BlockStateModel>>> BEANS = new ArrayList<>();

	static {
		for (int i = 0; i < FrenchPressBlockEntity.BEANS; i++) {
			Map<Roast, ExtraModelKey<BlockStateModel>> models = new HashMap<>();
			List.of(Roast.LIGHT, Roast.MID, Roast.DARK).forEach(roast -> models.put(roast, ExtraModelKey.create()));
			BEANS.add(models);
		}
	}

	static void loadModels() {
		ModelLoadingPlugin.register(context -> {
			context.addModel(PLUNGER, SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/french_press_plunger_0")));

			for (int i = 0; i < BEANS.size(); i++) {
				String place = "_" + (i + 1);
				BEANS.get(i).forEach((roast, key) ->
						context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/french_press_bean_" + roast.name().toLowerCase(Locale.ROOT) + place))));
			}
		});
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(FrenchPressBlockEntity press, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(press, state, partialTick, camera, breakProgress);
		state.pressed = press.pressed(partialTick);
		state.beans = List.copyOf(press.getBeans());
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		for (int i = 0; i < state.beans.size(); i++) {
			submit(BEANS.get(i).get(state.beans.get(i)), state, pose, collector);
		}

		pose.pushPose();
		pose.translate(0.0F, -state.pressed * STEP, 0.0F);
		submit(PLUNGER, state, pose, collector);
		pose.popPose();
	}

	private static void submit(ExtraModelKey<BlockStateModel> model, State state, PoseStack pose, SubmitNodeCollector collector) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		Minecraft.getInstance().getModelManager().getModel(model).collectParts(RandomSource.createThreadLocalInstance(), parts);
		collector.submitBlockModel(pose, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
	}

	public static class State extends BlockEntityRenderState {
		public float pressed;
		public List<Roast> beans = List.of();
	}
}
