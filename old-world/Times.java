import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Puts together what all servers measured: the middle one of all rounds, and how the others compare with the first one. */
public class Times {
	public static void main(String[] args) throws Exception {
		Map<String, Map<String, List<Double>>> times = new TreeMap<>();

		for (String line : Files.readAllLines(Path.of(args[0]))) {
			String[] words = line.split(" ");
			times.computeIfAbsent(words[1] + " " + words[2], what -> new LinkedHashMap<>()).computeIfAbsent(words[0], version -> new ArrayList<>()).add(Double.parseDouble(words[3]));
		}

		times.forEach((what, versions) -> {
			double first = middle(versions.values().iterator().next());
			StringBuilder line = new StringBuilder("PLAYTHROUGH measured " + what + " in ms:");
			versions.forEach((version, values) -> line.append(String.format(" %s %.2f (%+.0f %%) %s", version, middle(values), (middle(values) / first - 1.0) * 100.0,
					values.stream().map(value -> String.format("%.2f", value)).toList())));
			System.out.println(line);
		});
	}

	private static double middle(List<Double> values) {
		List<Double> sorted = values.stream().sorted().toList();
		return (sorted.get((sorted.size() - 1) / 2) + sorted.get(sorted.size() / 2)) / 2.0;
	}
}
