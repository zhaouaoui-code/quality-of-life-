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
	/** The colours by day. */
	private static final Vector4f SMOKE = new Vector4f(0.30F, 0.295F, 0.315F, 1.0F);
	private static final Vector4f FUMES = new Vector4f(0.86F, 0.78F, 0.42F, 1.0F);
	/** How far one can see in the fumes, in blocks. They are only a haze. */
	private static final float HAZE = 28.0F;
	/** Even in the dark it is not quite black. */
	private static final float DARKEST = 0.12F;

	/** How deep the eyes are in it. */
	private static final Depth IN_SMOKE = new Depth();
	private static final Depth IN_FUMES = new Depth();
	/** How much light there is around the eyes. */
	private static float skyLight;
	private static float blockLight;

	private GasClouds() {
	}

	static void initialize() {
		EntityRenderers.register(Dynamite.GAS_CLOUD, NoopRenderer::new);
		ParticleProviderRegistry.getInstance().register(Dynamite.SMOKE_PUFF, sprites -> GasPuffParticle.provider(sprites, 0.95F, 1.0F, SMOKE_LIFE));
		ParticleProviderRegistry.getInstance().register(Dynamite.SULFUR_PUFF, sprites -> GasPuffParticle.provider(sprites, 0.85F, 0.4F, SULFUR_LIFE));
		ClientTickEvents.END_CLIENT_TICK.register(GasClouds::tick);
	}

	private static void tick(Minecraft client) {
		if (client.level == null || client.player == null) {
			IN_SMOKE.reset();
			IN_FUMES.reset();
			return;
		}

		if (client.isPaused()) {
			return;
		}

		Camera camera = client.gameRenderer.mainCamera();
		BlockPos eyes = camera.blockPosition();
		List<GasCloud> clouds = client.level.getEntitiesOfClass(GasCloud.class, new AABB(eyes).inflate(RANGE));
		float smoke = 0.0F;
		float fumes = 0.0F;
		int cells = 0;

		for (GasCloud cloud : clouds) {
			cells += cloud.filled().size();

			if (cloud.fills(eyes) && !client.player.isSpectator()) {
				if (cloud.gas() == Gas.SMOKE) {
					smoke = Math.max(smoke, cloud.thickness());
				} else {
					fumes = Math.max(fumes, cloud.thickness());
				}
			}
		}

		// The light of the last cloud does not matter any more.
		float follow = IN_SMOKE.isOutside() && IN_FUMES.isOutside() ? 1.0F : 0.2F;
		IN_SMOKE.follow(smoke);
		IN_FUMES.follow(fumes);

		if (!IN_SMOKE.isOutside() || !IN_FUMES.isOutside()) {
			float sky = client.level.getBrightness(LightLayer.SKY, eyes) / 15.0F;
			float block = client.level.getBrightness(LightLayer.BLOCK, eyes) / 15.0F;
			skyLight += (sky - skyLight) * follow;
			blockLight += (block - blockLight) * follow;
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
		// As many as it takes to have one for every other block of smoke, but only one for every three blocks of fumes.
		float share = smoke ? 0.55F / SMOKE_LIFE : 0.34F / SULFUR_LIFE;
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

	/** How much the smoke hides the sun, the moon and the stars, from 0 to 1. */
	public static float hidesSky(float partialTick) {
		return IN_SMOKE.at(partialTick);
	}

	/** Those who are in it see it close in around them. */
	public static void addFog(FogData fog, float partialTick) {
		// By day the fog of the game is light, and at night it is dark.
		float day = Math.min((fog.color.x() + fog.color.y() + fog.color.z()) / 2.0F, 1.0F);
		float light = Math.max(DARKEST, Math.max(skyLight * day, blockLight * 0.9F));
		addFog(fog, IN_FUMES.at(partialTick), HAZE, FUMES, light, 0.7F);
		addFog(fog, IN_SMOKE.at(partialTick), (float) GasCloud.SIGHT + 0.5F, SMOKE, light, 1.0F);
	}

	private static void addFog(FogData fog, float deep, float sight, Vector4f color, float light, float strength) {
		if (deep <= 0.0F) {
			return;
		}

		float close = Math.min(deep * 1.15F, 1.0F);
		fog.environmentalStart = comeCloser(fog.environmentalStart, sight * 0.1F, close);
		fog.environmentalEnd = comeCloser(fog.environmentalEnd, sight, close);
		fog.renderDistanceStart = comeCloser(fog.renderDistanceStart, sight * 0.1F, close);
		fog.renderDistanceEnd = comeCloser(fog.renderDistanceEnd, sight, close);
		fog.skyEnd = comeCloser(fog.skyEnd, sight, close);
		fog.cloudEnd = comeCloser(fog.cloudEnd, sight, close);
		fog.color = new Vector4f(fog.color).lerp(new Vector4f(color.x() * light, color.y() * light, color.z() * light, 1.0F), Math.min(deep * 1.5F, 1.0F) * strength);
	}

	/** First quickly from far away, and then slower. What is closer already, as in lava, stays where it is. */
	private static float comeCloser(float distance, float sight, float close) {
		return distance <= sight ? distance : sight * (float) Math.pow(distance / sight, 1.0F - close);
	}

	/** From 0 to 1, now and one tick ago. */
	private static class Depth {
		private float now;
		private float before;

		/** It closes in quickly, but does not jump. */
		void follow(float target) {
			this.before = this.now;
			this.now += Mth.clamp(target - this.now, -0.12F, 0.12F);
		}

		void reset() {
			this.now = 0.0F;
			this.before = 0.0F;
		}

		boolean isOutside() {
			return this.now <= 0.0F && this.before <= 0.0F;
		}

		float at(float partialTick) {
			return Mth.lerp(partialTick, this.before, this.now);
		}
	}
}
