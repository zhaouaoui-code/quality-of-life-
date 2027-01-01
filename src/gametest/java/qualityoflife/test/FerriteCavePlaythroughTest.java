package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.FerriteCavePiece;

/** Looks at ferrite caves in real worlds: counts what is in them, walks through them and takes pictures. */
public class FerriteCavePlaythroughTest extends Playthrough {
	private static final int RADIUS = 320;
	/** The server must not think for too long at once. */
	private static final int CAVES = 24;
	private List<FerriteCavePiece> caves = List.of();
	private final List<FerriteCavePiece> seen = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play("cherry", () -> {
			step("caves of cherry", this::findCaves);
			step("pictures from above", this::photographAbove);
			step("pictures from inside", this::photographInside);
			step("blocks", this::measure);
		});
		finish();
	}

	private void play(String seed, Runnable steps) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed(seed);
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("gamerule advance_time false");
			command("weather clear");
			command("time set 6000");
			context.waitTicks(100);
			steps.run();
		}
	}

	private void findCaves() {
		long time = System.nanoTime();
		caves = onServer(level -> Caves.in(Caves.world(level), 0, 0, RADIUS).stream().map(FerriteCavePiece::of).toList());
		Map<String, Integer> kinds = new HashMap<>();

		for (FerriteCavePiece cave : caves) {
			kinds.merge(Caves.size(cave), 1, Integer::sum);
			kinds.merge(cave.look().name(), 1, Integer::sum);
		}

		System.out.println("PLAYTHROUGH measured: " + caves.size() + " caves " + kinds + ", found after " + (System.nanoTime() - time) / 1000000 + " ms");
		check(caves.size() > 10, "Too few caves");
	}

	private FerriteCavePiece next(CaveLook look, String size) {
		FerriteCavePiece cave = caves.stream().filter(one -> Caves.is(one, look, size) && !seen.contains(one)).findFirst().orElse(caves.getFirst());
		seen.add(cave);
		return cave;
	}

	/** With the command, as players do. */
	private void teleport(FerriteCavePiece cave) {
		goTo(Level.OVERWORLD, cave.show().getX(), cave.show().getY() + 30, cave.show().getZ());
		server(level -> player().setGameMode(GameType.CREATIVE));
		command("execute as @p at @s run teleport ferrite_cave");
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		Vec3 feet = onServer(level -> player().position());
		System.out.println("PLAYTHROUGH measured: " + cave.look() + " at " + cave.show().toShortString() + ", the player came to " + feet + ", on " + onServer(level -> level.getBlockState(BlockPos.containing(feet).below())));
		check(feet.distanceTo(Vec3.atBottomCenterOf(cave.show())) < 24.0, "The player is somewhere else");
	}

	private void photographAbove() {
		int number = 0;

		for (CaveLook look : List.of(CaveLook.OPENING, CaveLook.SPIKE, CaveLook.OPENING, CaveLook.SPIKE, CaveLook.HIDDEN, CaveLook.OPENING, CaveLook.SPIKE)) {
			FerriteCavePiece cave = next(look, null);
			teleport(cave);
			String name = "ferrite-above-" + ++number + "-" + look.name().toLowerCase();
			photograph(name);
			Vec3 show = Vec3.atBottomCenterOf(cave.show());
			Vec3 feet = onServer(level -> player().position());
			Vec3 back = feet.subtract(show).horizontal().normalize();
			server(level -> {
				player().setGameMode(GameType.SPECTATOR);
				Vec3 pos = show.add(back.scale(17.0)).add(0.0, 11.0, 0.0);
				player().teleportTo(pos.x, pos.y, pos.z);
			});
			context.waitTicks(5);
			lookAt(show);
			photograph(name + "-far");
		}
	}

	/** Where one sees furthest, in a cave with torches. */
	private void photographInside() {
		int number = 0;

		for (String size : List.of("small", "middle", "big", "small", "middle", "big")) {
			FerriteCavePiece cave = next(caves.stream().filter(one -> Caves.is(one, one.look(), size) && !seen.contains(one)).findFirst().orElse(caves.getLast()).look(), size);
			goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
			server(level -> {
				Caves.load(level, cave.cave().inflatedBy(20));
				Caves.light(level, cave, 11);
			});
			context.waitTicks(20);
			number++;

			for (int view = 1; view <= 2; view++) {
				int which = view;
				Vec3[] best = onServer(level -> bestView(level, cave, which));
				server(level -> player().teleportTo(best[0].x, best[0].y - 1.62, best[0].z));
				context.waitTicks(10);
				lookAt(best[1]);
				photograph("ferrite-cave-" + number + "-" + size + "-" + view);
			}
		}
	}

	/** The eyes and what they look at. */
	private static Vec3[] bestView(ServerLevel level, FerriteCavePiece cave, int which) {
		List<BlockPos> places = Caves.walk(level, cave.room(), cave.cave(), 1).keySet().stream().filter(cave::isHollow).sorted(Comparator.comparingInt(pos -> pos.hashCode() * 31 + which)).limit(400).toList();
		Vec3[] best = {Vec3.atCenterOf(cave.room()), Vec3.atCenterOf(cave.room()).add(1.0, 0.0, 0.0)};
		double most = 0.0;

		for (BlockPos place : places) {
			if (which == 2 && place.closerThan(cave.room(), 14.0)) {
				continue;
			}

			Vec3 eyes = Vec3.atBottomCenterOf(place).add(0.0, 1.62, 0.0);

			for (int turn = 0; turn < 12; turn++) {
				double sum = 0.0;

				for (int i = 0; i < 15; i++) {
					Vec3 way = Vec3.directionFromRotation(-16.0F + 16.0F * (i / 5), turn * 30.0F + 14.0F * (i % 5 - 2));
					HitResult hit = level.clip(new ClipContext(eyes, eyes.add(way.scale(26.0)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
					double distance = hit.getLocation().distanceTo(eyes);
					sum += distance < 2.5 ? -6.0 : Math.sqrt(distance);
				}

				if (sum > most) {
					most = sum;
					best = new Vec3[] {eyes, eyes.add(Vec3.directionFromRotation(0.0F, turn * 30.0F))};
				}
			}
		}

		return best;
	}

	private void measure() {
		Set<String> problems = new HashSet<>();
		int joined = 0;
		int count = 0;

		for (FerriteCavePiece cave : caves.stream().filter(one -> !seen.contains(one)).limit(CAVES).toList()) {
			long time = System.nanoTime();
			Caves.Report report = onServer(level -> Caves.report(level, cave));
			System.out.println("PLAYTHROUGH measured: " + report + " after " + (System.nanoTime() - time) / 1000000 + " ms");
			problems.addAll(report.problems());
			joined += report.isJoined() ? 1 : 0;
			count++;
			context.waitTicks(2);
		}

		System.out.println("PLAYTHROUGH measured: " + joined + " of " + count + " caves are joined to others");
		check(problems.isEmpty(), problems.toString());
	}
}
