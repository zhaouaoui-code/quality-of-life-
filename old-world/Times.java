import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Puts together what all servers measured: the middle one of all rounds, for both versions, and how they compare. */
public class Times {
	public static void main(String[] args) throws Exception {
		Map<String, Map<String, List<Double>>> times = new TreeMap<>();

		for (String line : Files.readAllLines(Path.of(args[0]))) {
			String[] words = line.split(" ");
			times.computeIfAbsent(words[1] + " " + words[2], what -> new TreeMap<>()).computeIfAbsent(words[0], version -> new ArrayList<>()).add(Double.parseDouble(words[3]));
		}

		times.forEach((what, versions) -> {
			StringBuilder line = new StringBuilder("PLAYTHROUGH measured " + what + ":");
			List<Double> middles = new ArrayList<>();
			versions.forEach((version, values) -> {
				List<Double> sorted = values.stream().sorted().toList();
				double middle = (sorted.get((sorted.size() - 1) / 2) + sorted.get(sorted.size() / 2)) / 2.0;
				middles.add(middle);
				line.append(String.format(" %s %.2f ms %s,", version, middle, values.stream().map(value -> String.format("%.2f", value)).toList()));
			});

			if (middles.size() == 2) {
				line.append(String.format(" %+.0f %%", (middles.get(1) / middles.get(0) - 1.0) * 100.0));
			}

			System.out.println(line);
		});
	}
}
