package oldworld;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Compares two pieces of saved data completely. */
final class Differences {
	/** What tells the entries of a list apart. Their order often only depends on how the game was started. */
	private static final List<List<String>> KEYS = List.of(List.of("x", "y", "z"), List.of("Slot"), List.of("UUID"), List.of("id"), List.of("type"), List.of("name"));

	/**
	 * One thing that is not the same.
	 *
	 * @param kind what it is, the same for all that are alike
	 * @param place where it is
	 */
	record Difference(String kind, String place, String before, String after) {
		@Override
		public String toString() {
			return "[" + place + "] " + cut(before) + " -> " + cut(after);
		}

		private static String cut(String text) {
			return text.length() > 90 ? text.substring(0, 90) + "..." : text;
		}
	}

	private final List<Difference> found = new ArrayList<>();
	private final String place;

	private Differences(String place) {
		this.place = place;
	}

	static List<Difference> between(String place, String kind, Tag before, Tag after) {
		Differences differences = new Differences(place);
		differences.compare(kind, before, after);
		return differences.found;
	}

	private void add(String kind, Tag before, Tag after) {
		this.found.add(new Difference(kind, this.place, before == null ? "nothing" : before.toString(), after == null ? "nothing" : after.toString()));
	}

	private void compare(String kind, Tag before, Tag after) {
		if (before == null || after == null) {
			if (before != after) {
				add(kind, before, after);
			}
		} else if (before.equals(after) || isSameAngle(kind, before, after)) {
			return;
		} else if (before instanceof CompoundTag one && after instanceof CompoundTag other) {
			Set<String> keys = new TreeSet<>(one.keySet());
			keys.addAll(other.keySet());
			keys.forEach(key -> compare(kind + "." + key, one.get(key), other.get(key)));
		} else if (before instanceof ListTag one && after instanceof ListTag other) {
			compareLists(kind, one, other);
		} else {
			add(kind, before, after);
		}
	}

	/** The game loads 360 degrees as 0. */
	private static boolean isSameAngle(String kind, Tag before, Tag after) {
		return kind.endsWith(".Rotation[]") && before instanceof FloatTag one && after instanceof FloatTag other && (one.floatValue() - other.floatValue()) % 360.0F == 0.0F;
	}

	private void compareLists(String kind, ListTag before, ListTag after) {
		List<Tag> gone = new ArrayList<>(before);
		List<Tag> added = new ArrayList<>();

		for (Tag entry : after) {
			if (!gone.remove(entry)) {
				added.add(entry);
			}
		}

		for (Tag entry : gone) {
			Tag partner = added.stream().filter(other -> isSame(entry, other)).findFirst().orElse(null);

			if (partner != null) {
				added.remove(partner);
			}

			compare(kind + "[" + name(entry) + "]", entry, partner);
		}

		added.forEach(entry -> compare(kind + "[" + name(entry) + "]", null, entry));
	}

	private static boolean isSame(Tag one, Tag other) {
		if (!(one instanceof CompoundTag first) || !(other instanceof CompoundTag second)) {
			return !(one instanceof StringTag) && !(one instanceof CollectionTag);
		}

		for (List<String> key : KEYS) {
			if (key.stream().allMatch(first::contains)) {
				return key.stream().allMatch(part -> first.get(part).equals(second.get(part)));
			}
		}

		return true;
	}

	private static String name(Tag entry) {
		return entry instanceof CompoundTag tag ? tag.getString("id").or(() -> tag.getString("type")).orElse("") : "";
	}
}
