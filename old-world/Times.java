import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Puts together what all servers measured: the middle one of all rounds, and how the others compare with the first one. What was only counted stands behind the times. */
public class Times {
	private static final String COUNT = "with_";

	public static void main(String[] args) throws Exception {
		Map<String, Map<String, List<Double>>> times = new TreeMap<>();

		for (String line : Files.readAllLines(Path.of(args[0]))) {
			String[] words = line.split(" ");
			times.computeIfAbsent(words[1] + " " + words[2], what -> new LinkedHashMap<>()).computeIfAbsent(words[0], version -> new ArrayList<>()).add(Double.parseDouble(words[3]));
		}

		times.forEach((what, versions) -> {
			if (what.startsWith(COUNT)) {
				return;
			}

			String place = what.substring(what.indexOf(' '));
			double first = middle(versions.values().iterator().next());
			StringBuilder line = new StringBuilder("PLAYTHROUGH measured " + what + " in ms:");
			versions.forEach((version, values) -> line.append(String.format(" %s %.2f (%+.0f %%) %s%s", version, middle(values), (middle(values) / first - 1.0) * 100.0,
					values.stream().map(value -> String.format("%.2f", value)).toList(), counts(times, place, version))));
			System.out.println(line);
		});
	}

	private static String counts(Map<String, Map<String, List<Double>>> times, String place, String version) {
		StringBuilder counts = new StringBuilder();
		times.forEach((what, versions) -> {
			if (what.startsWith(COUNT) && what.endsWith(place) && versions.containsKey(version)) {
				counts.append(String.format(" %s %.0f", what.substring(COUNT.length(), what.indexOf(' ')), middle(versions.get(version))));
			}
		});
		return counts.isEmpty() ? "" : " with" + counts;
	}

	private static double middle(List<Double> values) {
		List<Double> sorted = values.stream().sorted().toList();
		return (sorted.get((sorted.size() - 1) / 2) + sorted.get(sorted.size() / 2)) / 2.0;
	}
}
