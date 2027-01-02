package oldworld;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What the job prints. The lines look like those of the playthroughs, so the same scripts can read them. */
final class Report {
	/** So many examples of each kind of difference are enough. */
	private static final int EXAMPLES = 2;
	private static final int KINDS = 25;

	private Report() {
	}

	static void ok(String what) {
		print("ok " + what);
	}

	static void wrong(String what) {
		print("wrong: " + what);
	}

	static void measured(String what) {
		print("measured " + what);
	}

	static void note(String what) {
		print("note " + what);
	}

	static void check(boolean isRight, String what, String problem) {
		if (isRight) {
			ok(what);
		} else {
			wrong(what + ": " + problem);
		}
	}

	private static void print(String line) {
		String flat = line.replace('\n', ' ');
		System.out.println("PLAYTHROUGH " + (flat.length() > 700 ? flat.substring(0, 700) + " ..." : flat));
	}

	/** Differences of the same kind are counted, and only some of them are shown. */
	static void differences(String what, List<Differences.Difference> differences, boolean isWrong) {
		if (differences.isEmpty()) {
			ok(what + ": nothing is different");
			return;
		}

		Map<String, List<Differences.Difference>> kinds = new TreeMap<>();
		differences.forEach(difference -> kinds.computeIfAbsent(difference.kind(), kind -> new java.util.ArrayList<>()).add(difference));
		String head = what + ": " + differences.size() + " differences of " + kinds.size() + " kinds";

		if (isWrong) {
			wrong(head);
		} else {
			note(head);
		}

		kinds.entrySet().stream().sorted(Comparator.comparingInt(kind -> -kind.getValue().size())).limit(KINDS).forEach(kind ->
				note("  " + kind.getValue().size() + "x " + kind.getKey() + ", such as " + String.join(" | ", kind.getValue().stream().limit(EXAMPLES).map(Differences.Difference::toString).toList())));
	}
}
