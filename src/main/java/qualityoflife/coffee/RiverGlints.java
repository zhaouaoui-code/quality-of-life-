package qualityoflife.coffee;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/** Gold and iron sparkle on the water now and then, but only people with a pan in their hand have an eye for it. So they see where a river still has some. */
public final class RiverGlints {
	/** On average. */
	private static final int TICKS_BETWEEN = 13;
	private static final int REACH = 16;
	private static final int TRIES = 10;
	/** To each side of where they look. */
	private static final float DEGREES = 60.0F;

	private RiverGlints() {
	}

	static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(RiverGlints::tick);
	}

	public static void tick(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isHolding(stack -> stack.getItem() instanceof PanItem) && level.getRandom().nextInt(TICKS_BETWEEN) == 0) {
				sparkle(level, player);
			}
		}
	}

	private static void sparkle(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();

		for (int i = 0; i < TRIES; i++) {
			float angle = (player.getYRot() + Mth.randomBetween(random, -DEGREES, DEGREES)) * Mth.DEG_TO_RAD;
			double distance = Mth.nextDouble(random, 1.5, REACH);
			double x = player.getX() - Mth.sin(angle) * distance;
			double z = player.getZ() + Mth.cos(angle) * distance;

			if (sparkle(level, player, x, z)) {
				return;
			}
		}
	}

	/** Returns whether there is something in the water here. */
	private static boolean sparkle(ServerLevel level, ServerPlayer player, double x, double z) {
		BlockPos column = BlockPos.containing(x, player.getY(), z);

		if (!level.isLoaded(column)) {
			return false;
		}

		BlockPos pos = column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1);
		FluidState fluid = level.getFluidState(pos);

		if (!fluid.is(FluidTags.WATER) || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() || !level.getBiome(pos).is(BiomeTags.IS_RIVER)
				|| !player.getEyePosition().closerThan(Vec3.atCenterOf(pos), REACH + 1)) {
			return false;
		}

		Deposit deposit = Deposit.at(level, pos);

		if (deposit == null || RiverStretch.isEmpty(level, pos)) {
			return false;
		}

		level.sendParticles(player, deposit == Deposit.CHERRY_GROVE ? Coffee.IRON_GLINT : Coffee.GOLD_GLINT, false, false, x, pos.getY() + fluid.getHeight(level, pos) + 0.03, z, 1, 0.0, 0.0, 0.0, 0.0);
		return true;
	}
}
