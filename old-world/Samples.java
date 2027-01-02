import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

/** Says how much of the time the mod needs, and which of its parts and methods need the most. Only names of the mod are printed. */
public class Samples {
	/** One thing that was measured while the server was watched. */
	private record Span(String name, long start, long end, int[] samples, Map<String, Integer> parts, Map<String, Integer> methods) {
	}

	public static void main(String[] args) throws Exception {
		List<Span> spans = Files.readAllLines(Path.of(args[1])).stream().map(line -> line.split(" "))
				.map(words -> new Span(words[0], Long.parseLong(words[1]), Long.parseLong(words[2]), new int[2], new TreeMap<>(), new TreeMap<>())).toList();

		try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
			while (file.hasMoreEvents()) {
				RecordedEvent event = file.readEvent();

				if (event.getEventType().getName().equals("jdk.ExecutionSample") && event.getStackTrace() != null) {
					long time = event.getStartTime().toEpochMilli();
					spans.stream().filter(span -> span.start <= time && time < span.end).forEach(span -> count(span, event));
				}
			}
		}

		for (Span span : spans) {
			System.out.printf("PLAYTHROUGH measured %s: the mod has %.1f %% of %d samples, parts: %s; methods: %s%n", span.name, 100.0 * span.samples[1] / Math.max(span.samples[0], 1), span.samples[0],
					most(span.parts, span.samples[0], 8), most(span.methods, span.samples[0], 40));
		}
	}

	private static void count(Span span, RecordedEvent event) {
		span.samples[0]++;
		List<String> names = event.getStackTrace().getFrames().stream().filter(RecordedFrame::isJavaFrame).map(Samples::name).filter(name -> name != null).toList();

		if (!names.isEmpty()) {
			span.samples[1]++;
			// The one in which the time was spent, and the one that the game called.
			span.methods.merge(event.getStackTrace().getFrames().stream().filter(RecordedFrame::isJavaFrame).filter(frame -> name(frame) != null).findFirst().map(frame -> name(frame) + ":" + frame.getLineNumber()).orElseThrow(), 1, Integer::sum);
			String called = names.getLast();
			span.parts.merge(called.contains(".") ? called.substring(0, called.indexOf('.')) : called, 1, Integer::sum);
		}
	}

	/** Mixins live in the classes of the game, but their methods have a name that says whose they are. */
	private static String name(RecordedFrame frame) {
		String type = frame.getMethod().getType().getName();
		String method = frame.getMethod().getName();

		if (type.startsWith("qualityoflife.")) {
			return type.substring("qualityoflife.".length()).replaceAll("\\$\\$Lambda.*", "") + "." + method;
		}

		int start = method.indexOf("qualityOfLife$");
		return start >= 0 ? "mixin " + method.substring(start) : null;
	}

	private static List<String> most(Map<String, Integer> counts, int all, int number) {
		return counts.entrySet().stream().sorted(Comparator.comparingInt(entry -> -entry.getValue())).limit(number)
				.map(entry -> String.format("%s %.1f %%", entry.getKey(), 100.0 * entry.getValue() / all)).toList();
	}
}
