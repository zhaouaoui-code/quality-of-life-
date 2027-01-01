package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What is needed to play through something in the real game, step by step, and to take pictures and films of it. */
abstract class Playthrough implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	protected ClientGameTestContext context;
	protected TestSingleplayerContext world;

	protected interface Step {
		void run() throws Exception;
	}

	protected void step(String name, Step step) {
		try {
			step.run();
			System.out.println("PLAYTHROUGH ok: " + name);
		} catch (Throwable problem) {
			System.out.println("PLAYTHROUGH wrong: " + name + ": " + problem);
			StackTraceElement[] trace = problem.getStackTrace();

			for (int i = 0; i < Math.min(trace.length, 12); i++) {
				System.out.println("PLAYTHROUGH wrong at " + trace[i]);
			}

			this.failures.add(name + ": " + problem);
			context.takeScreenshot("problem-" + name.replaceAll("[^a-z]+", "-"));
			context.setScreen(() -> null);
		}
	}

	/** At the end, when every step had its chance. */
	protected void finish() {
		if (!this.failures.isEmpty()) {
			throw new AssertionError("Problems:\n" + String.join("\n", this.failures));
		}
	}

	protected ServerLevel here() {
		return player().level();
	}

	protected void goTo(ResourceKey<Level> dimension, double x, double y, double z) {
		server(level -> player().setGameMode(GameType.SPECTATOR));
		command("execute in " + dimension.identifier() + " run tp @p " + x + " " + y + " " + z);
		context.waitTicks(40);
		world.getConnection().waitForChunksRender();
	}

	protected void lookAt(Vec3 target) {
		float[] angles = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
		});
		context.getInput().lookAt(angles[0], angles[1]);
	}

	/** Turns the head a part of the way to the direction of this place. */
	protected void turnTo(Vec3 target, float pitch, float part) {
		float[] angles = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			float turn = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-way.x, way.z)) - client.player.getYRot());
			return new float[] {client.player.getYRot() + turn * part, client.player.getXRot() + (pitch - client.player.getXRot()) * part};
		});
		context.getInput().lookAt(angles[0], angles[1]);
	}

	protected void fly(double x, double y, double z, float pitch) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(x, y, z);
		});
		context.waitTicks(3);
		context.getInput().lookAt(0.0F, pitch);
		context.waitTicks(3);
	}

	protected void film(String name, int ticks, int picturesPerTick) {
		film(name, ticks, picturesPerTick, level -> false);
	}

	/** Films a clip at the real speed until something happens or the time is over. The build puts the pictures together on one sheet. */
	protected void film(String name, int ticks, int picturesPerTick, Predicate<ServerLevel> end) {
		AtomicInteger unsaved = new AtomicInteger();

		for (int tick = 0; tick < ticks && !onServer(end::test); tick++) {
			for (int i = 0; i < picturesPerTick; i++) {
				String file = "clip-%s-%03d.png".formatted(name, tick * picturesPerTick + i);
				float partialTick = (float) i / picturesPerTick;
				unsaved.incrementAndGet();
				context.runOnClient(client -> photographNow(client, file, partialTick, unsaved));
			}

			context.waitTick();
		}

		context.waitFor(client -> unsaved.get() == 0);
	}

	/** One picture of a clip, for those who have something else to do in every tick. */
	protected void filmOne(String name, int number) {
		filmOne(name, number, 0.0F);
	}

	/** For long clips. The build cannot put more than about 230 pictures on one sheet. */
	protected void filmLong(String name, int number) {
		filmOne(number < 200 ? name : name + "-continued", number % 200);
	}

	/** Also one between two ticks. */
	protected void filmOne(String name, int number, float partialTick) {
		AtomicInteger unsaved = new AtomicInteger(1);
		context.runOnClient(client -> photographNow(client, "clip-%s-%03d.png".formatted(name, number), partialTick, unsaved));
	}

	/** Without waiting for the next tick, unlike the pictures of the test framework. */
	private static void photographNow(Minecraft client, String file, float partialTick, AtomicInteger unsaved) {
		DeltaTracker time = new DeltaTracker() {
			@Override
			public float getGameTimeDeltaTicks() {
				return 1.0F;
			}

			@Override
			public float getGameTimeDeltaPartialTick(boolean ignoreFrozenGame) {
				return partialTick;
			}

			@Override
			public float getRealtimeDeltaTicks() {
				return 1.0F;
			}
		};
		client.gameRenderer.update(time);
		client.gameRenderer.extract(time, true);
		client.gameRenderer.render();
		RenderSystem.getDevice().createCommandEncoder().submit();
		Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
			try (image) {
				Path folder = FabricLoader.getInstance().getGameDir().resolve("screenshots");
				Files.createDirectories(folder);
				image.writeToFile(folder.resolve(file));
			} catch (java.io.IOException problem) {
				throw new java.io.UncheckedIOException(problem);
			} finally {
				unsaved.decrementAndGet();
			}
		});
	}

	protected void photographWithHud(String name) {
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
	}

	protected void photograph(String name) {
		context.waitTicks(5);
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		photographWithHud(name);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	protected void waitUntil(Predicate<ServerLevel> condition, int ticks, String problem) {
		for (int i = 0; i < ticks; i++) {
			if (onServer(condition::test)) {
				return;
			}

			context.waitTick();
		}

		throw new AssertionError(problem);
	}

	protected static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, Vec3 pos, float yaw) {
		T entity = type.create(level, EntitySpawnReason.COMMAND);
		entity.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		entity.setYHeadRot(yaw);
		entity.setYBodyRot(yaw);
		level.addFreshEntity(entity);
		return entity;
	}

	/** New recipes and advancements would cover the pictures. */
	protected void clearToasts() {
		context.runOnClient(client -> client.gui.toastManager().clear());
	}

	/** Moves the mouse to a place of the trading window. */
	protected void pointAt(double x, double y) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 276) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
	}

	/** Of the barista in front of the player. */
	protected void openTrades() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(MerchantScreen.class);
		context.waitTicks(5);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
		String title = context.computeOnClient(client -> client.gui.screen().getTitle().getString());
		check(title.equals("Barista"), "The window says " + title);
	}

	protected void closeTrades() {
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	protected ServerPlayer player() {
		return world.getConnection().getServerPlayer();
	}

	protected void server(Consumer<ServerLevel> action) {
		world.getServer().runOnServer(server -> action.accept(world.getConnection().getServerLevel()));
	}

	protected <T> T onServer(Function<ServerLevel, T> action) {
		return world.getServer().computeOnServer(server -> action.apply(world.getConnection().getServerLevel()));
	}

	protected void command(String command) {
		world.getServer().runCommand(command);
	}

	protected static void check(boolean condition, String problem) {
		if (!condition) {
			throw new AssertionError(problem);
		}
	}
}
