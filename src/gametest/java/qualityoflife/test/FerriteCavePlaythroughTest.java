package qualityoflife.test;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.QualityOfLife;
import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.FerriteCavePiece;

/** Looks at ferrite caves in real worlds: counts what is in them, walks through them and takes pictures. */
public class FerriteCavePlaythroughTest extends CavePlaythrough {
	/** The server must not think for too long at once. */
	private static final int CAVES = 24;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play("42", () -> {
			step("caves of 42", this::findCaves);
			step("pictures from above", this::photographAbove);
			step("pictures from inside", this::photographInside);
			step("blocks", this::measure);
		});
		finish();
	}

	private void photographAbove() {
		int number = 0;

		for (CaveLook look : List.of(CaveLook.OPENING, CaveLook.SPIKE, CaveLook.OPENING, CaveLook.SPIKE, CaveLook.HIDDEN, CaveLook.OPENING, CaveLook.SPIKE)) {
			FerriteCavePiece cave = next(look, null);
			teleport(cave);
			String name = "ferrite-above-" + ++number + "-" + look.name().toLowerCase();
			photograph(name);
			Vec3 show = look == CaveLook.OPENING ? onServer(level -> player().pick(20.0, 1.0F, false).getLocation()) : Vec3.atBottomCenterOf(cave.show());
			server(level -> {
				player().setGameMode(GameType.SPECTATOR);
				Vec3 top = show.add(0.0, 1.5, 0.0);
				// Where no tree is in front of it.
				Vec3 pos = IntStream.range(0, 96).mapToObj(i -> show.add(Vec3.directionFromRotation(0.0F, i * 15.0F).scale(18.0 - 2.5 * (i / 24))).add(0.0, 10.0 + 3.0 * (i / 24), 0.0))
						.max(Comparator.comparingDouble(eyes -> level.clip(new ClipContext(eyes, top, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceToSqr(eyes) - top.distanceToSqr(eyes))).orElseThrow();
				player().teleportTo(pos.x, pos.y - 1.62, pos.z);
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
				Caves.light(level, cave, 6, Set.of());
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
			if (which == 2 && place.closerThan(cave.room(), Math.min(24.0, cave.cave().getXSpan() / 3.0))) {
				continue;
			}

			Vec3 eyes = Vec3.atBottomCenterOf(place).add(0.0, 1.62, 0.0);

			for (int turn = 0; turn < 12; turn++) {
				double sum = 0.0;

				for (int i = 0; i < 15; i++) {
					Vec3 way = Vec3.directionFromRotation(-16.0F + 16.0F * (i / 5), turn * 30.0F + 14.0F * (i % 5 - 2));
					BlockHitResult hit = level.clip(new ClipContext(eyes, eyes.add(way.scale(26.0)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
					double distance = hit.getLocation().distanceTo(eyes);
					// Not into the caves of the land.
					boolean isFerrite = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).getNamespace().equals(QualityOfLife.MOD_ID);
					sum += distance < 2.5 ? -6.0 : isFerrite ? Math.sqrt(distance) : 0.0;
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
		Map<FerriteCavePiece, Integer> thermite = new LinkedHashMap<>();
		int joined = 0;

		for (FerriteCavePiece cave : caves.stream().filter(one -> !seen.contains(one)).limit(CAVES).toList()) {
			long time = System.nanoTime();
			Caves.Report report = onServer(level -> Caves.report(level, cave));
			System.out.println("PLAYTHROUGH measured: " + report + " after " + (System.nanoTime() - time) / 1000000 + " ms");
			problems.addAll(report.problems());
			thermite.put(cave, report.count("thermite"));
			joined += report.isJoined() ? 1 : 0;
			context.waitTicks(2);
		}

		System.out.println("PLAYTHROUGH measured: " + joined + " of " + thermite.size() + " caves are joined to others");
		context.waitTicks(200);
		thermite.forEach((cave, before) -> {
			int now = onServer(level -> Caves.countThermite(level, cave));

			if (now != before) {
				problems.add("At " + cave.show().toShortString() + " " + now + " of " + before + " blocks of thermite are left");
			}
		});

		for (String size : List.of("small", "middle", "big")) {
			thermite.keySet().stream().filter(cave -> Caves.size(cave).equals(size)).findFirst().ifPresent(cave -> System.out.println("PLAYTHROUGH measured: " + size + " cave: " + onServer(level -> Caves.buildAgain(level, cave))));
		}

		check(problems.isEmpty(), problems.toString());
	}
}
