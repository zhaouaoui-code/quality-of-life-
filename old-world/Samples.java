import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

/** Says how much of the time the mod needs, and which of its methods need the most. Only names of the mod are printed. */
public class Samples {
	public static void main(String[] args) throws Exception {
		Map<String, Integer> first = new HashMap<>();
		Map<String, Integer> last = new HashMap<>();
		int all = 0;
		int ours = 0;

		try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
			while (file.hasMoreEvents()) {
				RecordedEvent event = file.readEvent();

				if (!event.getEventType().getName().equals("jdk.ExecutionSample") || event.getStackTrace() == null) {
					continue;
				}

				all++;
				List<String> names = event.getStackTrace().getFrames().stream().filter(RecordedFrame::isJavaFrame).map(Samples::name).filter(name -> name != null).toList();

				if (!names.isEmpty()) {
					ours++;
					// The one that the game called, and the one in which the time was spent.
					last.merge(names.getFirst(), 1, Integer::sum);
					first.merge(names.getLast(), 1, Integer::sum);
				}
			}
		}

		System.out.printf("PLAYTHROUGH measured %s: %d of %d samples are in the mod, %.1f %%%n", args[1], ours, all, 100.0 * ours / Math.max(all, 1));
		print(args[1] + ", called by the game", first, all);
		print(args[1] + ", where the time goes", last, all);
	}

	/** Mixins live in the classes of the game, but their methods have a name that says whose they are. */
	private static String name(RecordedFrame frame) {
		String type = frame.getMethod().getType().getName();
		String method = frame.getMethod().getName();

		if (type.startsWith("qualityoflife.")) {
			return type.substring("qualityoflife.".length()) + "." + method;
		}

		int start = method.indexOf("qualityOfLife$");
		return start >= 0 ? "mixin " + method.substring(start) : null;
	}

	private static void print(String what, Map<String, Integer> counts, int all) {
		counts.entrySet().stream().sorted(Comparator.comparingInt(entry -> -entry.getValue())).limit(15)
				.forEach(entry -> System.out.printf("PLAYTHROUGH note %s: %.1f %% %s%n", what, 100.0 * entry.getValue() / all, entry.getKey()));
	}
}
