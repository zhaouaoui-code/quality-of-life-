package oldworld;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

/** What the server does one after the other, between its ticks. Whatever goes wrong in one step, the others still get their turn. */
final class Steps {
	private interface Step {
		boolean isDone();
	}

	private final Deque<Step> steps = new ArrayDeque<>();
	private final MinecraftServer server;

	Steps(MinecraftServer server) {
		this.server = server;
		ServerTickEvents.END_SERVER_TICK.register(ticked -> go());
	}

	void then(String name, Runnable action) {
		this.steps.add(() -> {
			long start = System.nanoTime();

			try {
				action.run();
			} catch (RuntimeException | Error problem) {
				Report.wrong(name + " stopped: " + problem);
				problem.printStackTrace(System.out);
			}

			System.out.println("Step \"" + name + "\" took " + (System.nanoTime() - start) / 1_000_000 + " ms");
			return true;
		});
	}

	void idle(int ticks) {
		int[] left = {ticks};
		this.steps.add(() -> left[0]-- <= 0);
	}

	/** Waits for something, but not for ever. */
	void until(String what, int ticks, BooleanSupplier condition) {
		int[] waited = {0};
		this.steps.add(() -> {
			if (condition.getAsBoolean()) {
				Report.ok(what + " after " + waited[0] + " ticks");
				return true;
			}

			if (waited[0]++ >= ticks) {
				Report.wrong(what + " did not happen in " + ticks + " ticks");
				return true;
			}

			return false;
		});
	}

	private void go() {
		while (!this.steps.isEmpty()) {
			if (!this.steps.peek().isDone()) {
				return;
			}

			this.steps.poll();

			if (this.steps.isEmpty()) {
				Report.ok("all steps are done");
				this.server.halt(false);
			}
		}
	}
}
