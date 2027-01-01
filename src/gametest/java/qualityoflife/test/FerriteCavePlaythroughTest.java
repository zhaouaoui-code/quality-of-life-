package qualityoflife.test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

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
			step("the others from above", () -> arriveEverywhere("ferrite", caves));
			step("pictures from inside", this::photographInside);
			step("blocks", this::measure);
		});
		finish();
	}

	private void photographAbove() {
		photographAbove("ferrite", Stream.of(CaveLook.OPENING, CaveLook.SPIKE, CaveLook.OPENING, CaveLook.SPIKE, CaveLook.HIDDEN, CaveLook.OPENING, CaveLook.SPIKE, CaveLook.OPENING, CaveLook.OPENING).map(look -> next(look, null)).toList());
	}

	private void photographInside() {
		photographInside("ferrite", Stream.of("small", "middle", "big", "small", "middle", "big")
				.map(size -> next(caves.stream().filter(one -> Caves.size(one).equals(size) && !seen.contains(one)).findFirst().orElse(caves.getLast()).look(), size)).toList());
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
