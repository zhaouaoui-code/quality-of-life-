package qualityoflife.client.coffee;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import qualityoflife.QualityOfLife;

/**
 * The water and sand that fall out of a pan, and the rings that it makes on the water, for the one who holds it. The pan is drawn in front of the whole world, so particles would always be behind it.
 * Everything here is in pixels from where the pan is swirled, like in {@link PanMotion}.
 */
final class PanDrops {
	/** How much faster a drop falls in every tick. */
	static final double GRAVITY = 1.2;
	private static final Identifier DROP_TEXTURE = QualityOfLife.id("textures/particle/pan_drop.png");
	private static final Identifier RING_TEXTURE = QualityOfLife.id("textures/particle/pan_ripple.png");

	private final List<Drop> drops = new ArrayList<>();
	private final List<Ring> rings = new ArrayList<>();

	private static final class Drop {
		private final int color;
		private final float size;
		private Vec3 before;
		private Vec3 place;
		private Vec3 speed;

		private Drop(Vec3 place, Vec3 speed, int color, float size) {
			this.before = place;
			this.place = place;
			this.speed = speed;
			this.color = color;
			this.size = size;
		}

		/** Returns whether it is in the water now. */
		private boolean fall() {
			this.before = this.place;
			this.place = this.place.add(this.speed);
			this.speed = this.speed.subtract(0.0, GRAVITY, 0.0);
			return this.before.y < PanMotion.WATER;
		}
	}

	private static final class Ring {
		private final float radius;
		private int age;

		private Ring(float radius) {
			this.radius = radius;
		}
	}

	void add(Vec3 place, Vec3 speed, int color, float size) {
		this.drops.add(new Drop(place, speed, ARGB.opaque(color), size));
	}

	void ring(float radius) {
		this.rings.add(new Ring(radius));
	}

	void tick() {
		this.drops.removeIf(Drop::fall);
		this.rings.removeIf(ring -> ++ring.age >= PanRippleParticle.TICKS);
	}

	void submit(PoseStack pose, SubmitNodeCollector collector, float partialTick, int light) {
		if (!this.drops.isEmpty()) {
			Quaternionf toCamera = SandModel.toCamera(pose);
			Vector3f right = toCamera.transform(new Vector3f(1.0F, 0.0F, 0.0F));
			Vector3f up = toCamera.transform(new Vector3f(0.0F, 1.0F, 0.0F));
			collector.submitCustomGeometry(pose, RenderTypes.entityCutout(DROP_TEXTURE), (last, buffer) -> {
				for (Drop drop : this.drops) {
					Vector3f place = drop.before.lerp(drop.place, partialTick).toVector3f();
					SandModel.quad(last, buffer, place, new Vector3f(right).mul(drop.size), new Vector3f(up).mul(drop.size), drop.color, light);
				}
			});
		}

		if (!this.rings.isEmpty()) {
			collector.order(2).submitCustomGeometry(pose, RenderTypes.entityTranslucent(RING_TEXTURE), (last, buffer) -> {
				for (Ring ring : this.rings) {
					float age = ring.age + partialTick;
					float radius = ring.radius + PanRippleParticle.WIDER_PER_TICK * age;
					// Above the water that is over the pan.
					SandModel.quad(last, buffer, new Vector3f(0.0F, PanMotion.WATER + 0.1F, PanMotion.DIP_Z), new Vector3f(radius, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, -radius),
							ARGB.white(PanRippleParticle.ALPHA * Math.max(1.0F - age / PanRippleParticle.TICKS, 0.0F)), light);
				}
			});
		}
	}
}
