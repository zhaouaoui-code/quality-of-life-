package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What is needed to film somebody who walks through a ferrite cave. */
abstract class CaveFilms extends CavePlaythrough {
	/** So many pictures of a clip on one sheet, or the computer that puts them together has too little memory. */
	private static final int PART = 120;
	private static final double SPEED = 0.216;
	protected static final double EYES = 1.62;
	protected int frame;

	/** One picture of this tick, if it is its turn, and then the next tick. */
	protected void roll(String name, int every) {
		if (this.frame % every == 0) {
			int number = this.frame / every;
			filmOne(name + "-" + (char) ('a' + number / PART), number % PART);
		}

		this.frame++;
		context.waitTick();
	}

	/** Without stopping, as if somebody was walking there. */
	protected void glide(Vec3 feet, Vec3 target) {
		context.runOnClient(client -> {
			client.player.getAbilities().flying = true;
			client.player.setDeltaMovement(Vec3.ZERO);
			client.player.setPos(feet);
		});
		lookAt(target);
	}

	protected void hold(ItemStack stack, GameType mode) {
		server(level -> {
			player().setGameMode(mode);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().setItemInHand(InteractionHand.MAIN_HAND, stack);
		});
		context.waitTicks(3);
		clearToasts();
	}

	/** Goes along a way with soft corners and looks ahead. */
	protected void filmWay(String name, List<BlockPos> way, int every) {
		filmWay(name, way.stream().map(Vec3::atBottomCenterOf).toList(), null, every);
	}

	/** @param target what the eyes stay at, or null to look ahead */
	protected void filmWay(String name, List<Vec3> points, Vec3 target, int every) {
		double length = points.size() - 1;
		List<Vec3> steps = new ArrayList<>();

		for (double at = 0.0; at < length; at += SPEED) {
			double here = at;
			steps.add(context.computeOnClient(client -> fit(client, points, here)));
		}

		Vec3 eyes = null;

		for (int i = 0; i < steps.size(); i++) {
			Vec3 ahead = smooth(points, Math.min(length, i * SPEED + 6.0), 3.0).add(0.0, 1.2, 0.0);
			eyes = eyes == null ? ahead : eyes.lerp(ahead, 0.12);
			glide(steps.get(i), target == null ? eyes : target);
			roll(name, every);
		}
	}

	/** As soft as it can be without going through the corner of a wall. */
	private static Vec3 fit(Minecraft client, List<Vec3> points, double at) {
		for (double around : new double[] {1.6, 1.0, 0.7, 0.5, 0.35}) {
			for (double up = 0.0; up <= 0.8; up += 0.1) {
				Vec3 feet = smooth(points, at, around).add(0.0, up, 0.0);

				if (client.level.noCollision(new AABB(feet.x - 0.3, feet.y, feet.z - 0.3, feet.x + 0.3, feet.y + 1.8, feet.z + 0.3))) {
					return feet;
				}
			}
		}

		return points.get((int) Math.round(at));
	}

	private static Vec3 smooth(List<Vec3> points, double at, double around) {
		Vec3 sum = Vec3.ZERO;
		double weights = 0.0;

		for (int i = Math.max(0, (int) (at - 3.0 * around)); i <= Math.min(points.size() - 1, at + 3.0 * around + 1.0); i++) {
			double weight = Math.exp(-(i - at) * (i - at) / (2.0 * around * around));
			sum = sum.add(points.get(i).scale(weight));
			weights += weight;
		}

		return sum.scale(1.0 / weights);
	}
}
