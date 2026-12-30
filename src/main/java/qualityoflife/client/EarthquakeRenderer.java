package qualityoflife.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

import qualityoflife.elemental.Earthquake;

/** Shows the blocks of the ground jumping up in a ring. The real ones stay where they are, inside of them. */
public class EarthquakeRenderer extends EntityRenderer<Earthquake, EarthquakeRenderer.State> {
	/** How far they lean away from the middle, in degrees. */
	private static final float TILT = 12.0F;

	public EarthquakeRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Earthquake quake, State state, float partialTick) {
		super.extractRenderState(quake, state, partialTick);
		state.blocks.clear();

		if (quake.level() instanceof ClientLevel level) {
			quake.forEachLifted(partialTick, (pos, lift) -> {
				float height = lift * quake.size().height;
				add(state, level, quake, pos, height, lift);
				// Grass and carpets go up with the ground.
				add(state, level, quake, pos.above(), height, lift);
			});
		}
	}

	private static void add(State state, ClientLevel level, Earthquake quake, BlockPos pos, float height, float lift) {
		BlockState block = level.getBlockState(pos);

		if (block.getRenderShape() != RenderShape.MODEL || block.hasBlockEntity() || block.getBlock() instanceof DoublePlantBlock) {
			return;
		}

		MovingBlockRenderState moving = new MovingBlockRenderState();
		moving.randomSeedPos = pos;
		// The light above the ground, because inside of a block it is dark.
		moving.blockPos = block.isSolidRender() ? pos.above() : pos;
		moving.blockState = block;
		moving.biome = level.getBiome(pos);
		moving.cardinalLighting = level.cardinalLighting();
		moving.lightEngine = level.getLightEngine();
		double x = pos.getX() + 0.5 - quake.getX();
		double z = pos.getZ() + 0.5 - quake.getZ();
		state.blocks.add(new Lifted(moving, (float) x, (float) (pos.getY() + height - quake.getY()), (float) z, lift));
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		for (Lifted block : state.blocks) {
			float distance = Math.max((float) Math.sqrt(block.x * block.x + block.z * block.z), 0.1F);
			pose.pushPose();
			pose.translate(block.x, block.y, block.z);
			pose.rotateDegrees(Axis.XP, TILT * block.lift * block.z / distance);
			pose.rotateDegrees(Axis.ZP, -TILT * block.lift * block.x / distance);
			pose.translate(-0.5F, 0.0F, -0.5F);
			collector.submitMovingBlock(pose, block.moving, state.outlineColor);
			pose.popPose();
		}

		super.submit(state, pose, collector, camera);
	}

	private record Lifted(MovingBlockRenderState moving, float x, float y, float z, float lift) {
	}

	public static class State extends EntityRenderState {
		final List<Lifted> blocks = new ArrayList<>();
	}
}
