package qualityoflife.client.coffee;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.Roast;

/** Draws the beans in a pan, or the gold and iron. The pan itself is an ordinary block model. */
public class PanRenderer implements BlockEntityRenderer<PanBlockEntity, PanRenderer.State> {
	/** From one piece to the next. */
	private static final float STEP = 3.7F / 16.0F;

	/** Each shows one piece in the middle of the pan. */
	private static final Map<Roast, ExtraModelKey<BlockStateModel>> MODELS = new EnumMap<>(Roast.class);
	private static final Map<Metal, ExtraModelKey<BlockStateModel>> METALS = new EnumMap<>(Metal.class);
	private static final ExtraModelKey<BlockStateModel> YELLOW_BERRY = ExtraModelKey.create();
	/** Coffee berries are red or yellow. In these places they are yellow. */
	private static final Set<Integer> YELLOW = Set.of(1, 3, 8);

	static {
		for (Roast roast : Roast.values()) {
			MODELS.put(roast, ExtraModelKey.create());
		}

		for (Metal metal : Metal.values()) {
			METALS.put(metal, ExtraModelKey.create());
		}
	}

	static void loadModels() {
		ModelLoadingPlugin.register(context -> {
			MODELS.forEach((roast, key) -> context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/pan_" + roast.name().toLowerCase(Locale.ROOT)))));
			METALS.forEach((metal, key) -> context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/pan_" + metal.getSerializedName()))));
			context.addModel(YELLOW_BERRY, SimpleUnbakedExtraModel.blockStateModel(QualityOfLife.id("block/pan_berry_yellow")));
		});
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(PanBlockEntity pan, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(pan, state, partialTick, camera, breakProgress);

		for (int i = 0; i < PanBlockEntity.PLACES; i++) {
			Roast roast = pan.get(i);
			Metal metal = pan.getMetal() == null ? null : pan.getMetal().shown(i);
			state.pieces[i] = metal != null ? METALS.get(metal) : roast == Roast.BERRY && YELLOW.contains(i) ? YELLOW_BERRY : MODELS.get(roast);
		}
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		for (int i = 0; i < PanBlockEntity.PLACES; i++) {
			if (state.pieces[i] != null) {
				List<BlockStateModelPart> parts = new ArrayList<>();
				Minecraft.getInstance().getModelManager().getModel(state.pieces[i]).collectParts(RandomSource.createThreadLocalInstance(), parts);
				pose.pushPose();
				pose.translate((i % 3 - 1) * STEP, 0.0F, (i / 3 - 1) * STEP);
				collector.submitBlockModel(pose, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
				pose.popPose();
			}
		}
	}

	public static class State extends BlockEntityRenderState {
		@SuppressWarnings("unchecked")
		private final @Nullable ExtraModelKey<BlockStateModel>[] pieces = new ExtraModelKey[PanBlockEntity.PLACES];
	}
}
