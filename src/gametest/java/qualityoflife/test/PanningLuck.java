package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Deposit;

/** Decides what is in the next scoops, so that nobody has to wait for an ingot. */
public final class PanningLuck {
	private static final Deque<List<Deposit.Find>> NEXT = new ArrayDeque<>();

	private PanningLuck() {
	}

	/** From now on there is exactly this in every scoop. */
	static void find(Deposit.Find... finds) {
		findInTurn(List.of(finds));
	}

	/** One after the other. The last one stays. */
	@SafeVarargs
	static synchronized void findInTurn(List<Deposit.Find>... scoops) {
		NEXT.clear();
		NEXT.addAll(Arrays.asList(scoops));
	}

	/** Called when the dice would fall. Returns null if they should. */
	public static synchronized @Nullable List<Deposit.Find> next() {
		return NEXT.size() > 1 ? NEXT.removeFirst() : NEXT.peekFirst();
	}

	static synchronized void end() {
		NEXT.clear();
	}
}
