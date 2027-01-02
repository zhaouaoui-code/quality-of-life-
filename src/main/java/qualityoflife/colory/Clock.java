package qualityoflife.colory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/** TEMPORARY: where the time goes. */
final class Clock {
	public static int distance = 16;
	public static int edge = 8;
	public static int shifts = 0;
	public static int looks = 4;

	static final Map<String, List<Double>> TIMES = new TreeMap<>();
	static final Map<String, Integer> COUNTS = new TreeMap<>();
	static boolean isOn;

	static <T> T time(String name, Supplier<T> work) {
		long start = System.nanoTime();
		T result = work.get();

		if (isOn) {
			TIMES.computeIfAbsent(name, any -> new ArrayList<>()).add((System.nanoTime() - start) / 1e6);
		}

		return result;
	}

	static void count(String name, int number) {
		if (isOn) {
			COUNTS.merge(name, number, Integer::sum);
		}
	}
}
