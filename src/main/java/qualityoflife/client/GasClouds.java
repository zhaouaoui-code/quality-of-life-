package qualityoflife.client;

import java.util.List;

import it.unimi.dsi.fastutil.longs.LongIterator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import org.joml.Vector4f;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.Gas;
import qualityoflife.dynamite.GasCloud;

/** What clouds look like, from outside and from inside. */
public final class GasClouds {
	/** Around the player, in blocks. */
	private static final double RANGE = 96.0;
	/** Many clouds share this many new puffs in a tick. */
	private static final int MOST_PUFFS = 60;
	/** How long a puff lives on average, in ticks. */
	private static final int SMOKE_LIFE = 40;
	private static final int SULFUR_LIFE = 34;
	/** The colour of the smoke by day. */
	private static final Vector4f SMOKE = new Vector4f(0.30F, 0.295F, 0.315F, 1.0F);
	/** Even in the dark it is not quite black. */
	private static final float DARKEST = 0.12F;

	/** How deep the eyes are in smoke, from 0 to 1, now and one tick ago. */
	private static float depth;
	private static float oldDepth;
	/** How much light there is around the eyes. */
	private static float skyLight;
	private static float blockLight;

	private GasClouds() {
	}

	static void initialize() {
		EntityRenderers.register(Dynamite.GAS_CLOUD, NoopRenderer::new);
		ParticleProviderRegistry.getInstance().register(Dynamite.SMOKE_PUFF, sprites -> GasPuffParticle.provider(sprites, 0.95F, SMOKE_LIFE));
		ParticleProviderRegistry.getInstance().register(Dynamite.SULFUR_PUFF, sprites -> GasPuffParticle.provider(sprites, 0.55F, SULFUR_LIFE));
		ClientTickEvents.END_CLIENT_TICK.register(GasClouds::tick);
	}

	private static void tick(Minecraft client) {
		if (client.level == null || client.player == null) {
			depth = 0.0F;
			oldDepth = 0.0F;
			return;
		}

		if (client.isPaused()) {
			return;
		}

		Camera camera = client.gameRenderer.mainCamera();
		BlockPos eyes = camera.blockPosition();
		List<GasCloud> clouds = client.level.getEntitiesOfClass(GasCloud.class, new AABB(eyes).inflate(RANGE));
		float target = 0.0F;
		int cells = 0;

		for (GasCloud cloud : clouds) {
			cells += cloud.filled().size();

			if (cloud.gas() == Gas.SMOKE && cloud.fills(eyes) && !client.player.isSpectator()) {
				target = Math.max(target, cloud.thickness());
			}
		}

		oldDepth = depth;
		// It closes in quickly, but does not jump.
		depth += Mth.clamp(target - depth, -0.12F, 0.12F);

		if (depth > 0.0F) {
			float sky = client.level.getBrightness(LightLayer.SKY, eyes) / 15.0F;
			float block = client.level.getBrightness(LightLayer.BLOCK, eyes) / 15.0F;
			skyLight += (sky - skyLight) * 0.2F;
			blockLight += (block - blockLight) * 0.2F;
		}

		if (client.level.tickRateManager().runsNormally()) {
			for (GasCloud cloud : clouds) {
				puff(client.level, cloud, cells);
			}
		}
	}

	private static void puff(ClientLevel level, GasCloud cloud, int cells) {
		int filled = cloud.filled().size();

		if (filled == 0) {
			return;
		}

		boolean smoke = cloud.gas() == Gas.SMOKE;
		RandomSource random = level.getRandom();
		SimpleParticleType puff = smoke ? Dynamite.SMOKE_PUFF : Dynamite.SULFUR_PUFF;
		// As many as it takes to have one for every other block of smoke, but only one for every six blocks of fumes.
		float share = smoke ? 0.55F / SMOKE_LIFE : 0.17F / SULFUR_LIFE;
		float wanted = Math.min(filled * share, MOST_PUFFS * filled / (float) cells) * cloud.thickness();

		// At first it has to become thick.
		if (cloud.tickCount < 20) {
			wanted *= 3.0F;
		}

		int count = Mth.floor(wanted) + (random.nextFloat() < Mth.frac(wanted) ? 1 : 0);

		for (int i = 0; i < count; i++) {
			BlockPos pos = pick(cloud, random.nextInt(filled));
			// Close to the middle of the block, or it would show on the other side of walls.
			level.addAlwaysVisibleParticle(puff, true, pos.getX() + 0.35 + random.nextFloat() * 0.3, pos.getY() + 0.35 + random.nextFloat() * 0.3,
					pos.getZ() + 0.35 + random.nextFloat() * 0.3, 0.0, 0.0, 0.0);
		}
	}

	private static BlockPos pick(GasCloud cloud, int index) {
		LongIterator all = cloud.filled().iterator();
		all.skip(index);
		return BlockPos.of(all.nextLong());
	}

	/** Those who are in the smoke see it close in around them. */
	public static void addFog(FogData fog, float partialTick) {
		float deep = Mth.lerp(partialTick, oldDepth, depth);

		if (deep <= 0.0F) {
			return;
		}

		// By day the fog of the game is light, and at night it is dark.
		float day = Math.min((fog.color.x() + fog.color.y() + fog.color.z()) / 2.0F, 1.0F);
		float light = Math.max(DARKEST, Math.max(skyLight * day, blockLight * 0.9F));
		float far = Mth.clamp(Math.min(fog.environmentalEnd, fog.renderDistanceEnd), 4.0F, 128.0F);
		// First from far away to nearby, and then slower.
		float end = (float) (GasCloud.SIGHT + 0.5) * (float) Math.pow(far / (GasCloud.SIGHT + 0.5), 1.0 - Math.min(deep * 1.15F, 1.0F));
		fog.environmentalStart = Math.min(fog.environmentalStart, end * 0.1F);
		fog.environmentalEnd = Math.min(fog.environmentalEnd, end);
		fog.renderDistanceStart = Math.min(fog.renderDistanceStart, end * 0.1F);
		fog.renderDistanceEnd = Math.min(fog.renderDistanceEnd, end);
		fog.skyEnd = Math.min(fog.skyEnd, end);
		fog.cloudEnd = Math.min(fog.cloudEnd, end);
		fog.color = new Vector4f(fog.color).lerp(new Vector4f(SMOKE.x() * light, SMOKE.y() * light, SMOKE.z() * light, 1.0F), Math.min(deep * 1.5F, 1.0F));
	}
}
