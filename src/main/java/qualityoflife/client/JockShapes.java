package qualityoflife.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import qualityoflife.client.GremlinModel.Box;
import qualityoflife.client.GremlinModel.Part;
import qualityoflife.gremlin.JockType;

/** Where the boxes of both kinds of ore jocks are. A name like "body/left_arm" is a part of another part, and measured from there. */
final class JockShapes {
	static final int TEXTURE_SIZE = 128;

	private JockShapes() {
	}

	private static Part part(double x, double y, double z, double xRot, double yRot, double zRot, Box... boxes) {
		return new Part((float) x, (float) y, (float) z, (float) xRot, (float) yRot, (float) zRot, List.of(boxes));
	}

	private static Box box(int u, int v, double x, double y, double z, int width, int height, int depth) {
		return new Box(u, v, (float) x, (float) y, (float) z, width, height, depth);
	}

	static Map<String, Part> of(JockType type) {
		Map<String, Part> parts = new LinkedHashMap<>();

		switch (type) {
			case OVERWORLD -> {
				parts.put("body", part(0, 17, 0, 0, 0, 0,
						box(0, 0, -9, -20, -6, 18, 13, 12),
						box(0, 25, -6, -7, -4, 12, 7, 8),
						box(60, 16, -9.5, -20.5, -6.5, 19, 2, 13),
						box(0, 60, -7, -22, -4.5, 14, 3, 9),
						box(52, 72, -5, -23, -3, 10, 2, 7)));
				parts.put("body/brow_left", part(1, -16, -6, 0, 0, -14,
						box(16, 83, 0, -2, -1.5, 7, 2, 2)));
				parts.put("body/brow_right", part(-1, -16, -6, 0, 0, 14,
						box(16, 83, -7, -2, -1.5, 7, 2, 2)));
				parts.put("left_leg", part(3.5, 16, 0, 0, 0, 0,
						box(94, 60, -2.5, -1, -3, 4, 6, 6),
						box(46, 60, -3, 4, -4, 5, 4, 8)));
				parts.put("right_leg", part(-3.5, 16, 0, 0, 0, 0,
						box(94, 60, -1.5, -1, -3, 4, 6, 6),
						box(46, 60, -2, 4, -4, 5, 4, 8)));
				parts.put("body/left_arm", part(11, -17, 0, 0, 0, -7,
						box(60, 0, -2, -2, -3.5, 6, 9, 7),
						box(64, 46, -1.5, 0, -4.5, 6, 5, 9),
						box(16, 72, -1.5, 7, -3, 6, 5, 6),
						box(86, 72, -2, 8, -3.5, 7, 2, 7),
						box(40, 31, -2.5, 11, -4, 8, 7, 8),
						box(40, 25, -2, 12, -4.5, 7, 4, 1),
						box(0, 40, -2.5, -6, -4.5, 7, 5, 9),
						box(104, 31, -2, -7, -3.5, 5, 6, 7),
						box(52, 81, -0.5, -5, -3.5, 6, 3, 6)));
				parts.put("body/right_arm", part(-11, -17, 0, 0, 0, 7,
						box(86, 0, -4, -2, -3.5, 6, 9, 7),
						box(64, 46, -4.5, 0, -4.5, 6, 5, 9),
						box(16, 72, -4.5, 7, -3, 6, 5, 6),
						box(86, 72, -5, 8, -3.5, 7, 2, 7),
						box(72, 31, -5.5, 11, -4, 8, 7, 8),
						box(0, 54, -5, 12, -4.5, 7, 4, 1),
						box(32, 46, -4.5, -6, -4.5, 7, 5, 9),
						box(72, 60, -3, -7, -3, 5, 6, 6),
						box(76, 81, -5.5, -5, -2.5, 6, 3, 6)));
				parts.put("body/gem", part(0, -24, -2.5, 26.57, -24.09, 39.23,
						box(94, 46, -3.5, -3.5, -3.5, 7, 7, 7)));
				parts.put("body/gem_left", part(5.5, -22.5, -3, 26.57, -24.09, 53.23,
						box(100, 81, -2, -2, -2, 4, 4, 4)));
				parts.put("body/gem_right", part(-5.5, -22.5, -3, 26.57, -24.09, 25.23,
						box(100, 81, -2, -2, -2, 4, 4, 4)));
				parts.put("body/emerald_left", part(5, -20, 1.5, -8, 0, 24,
						box(0, 72, -2, -7, -2, 4, 8, 4),
						box(32, 40, -1, -9, -1, 2, 3, 2)));
				parts.put("body/emerald_right", part(-5, -20, 1.5, -8, 0, -24,
						box(0, 72, -2, -7, -2, 4, 8, 4),
						box(32, 40, -1, -9, -1, 2, 3, 2)));
				parts.put("body/crystal", part(0, -14, 5, -48, 0, 0,
						box(112, 0, -2, -11, -2, 4, 11, 4),
						box(16, 54, -1, -13, -1, 2, 3, 2)));
				parts.put("body/crystal_left", part(4, -16, 5, -42, 0, 26,
						box(114, 60, -1.5, -9, -1.5, 3, 9, 3),
						box(124, 15, -0.5, -11, -0.5, 1, 3, 1)));
				parts.put("body/crystal_right", part(-4, -15, 5, -46, 0, -28,
						box(40, 72, -1.5, -8, -1.5, 3, 8, 3),
						box(124, 19, -0.5, -10, -0.5, 1, 3, 1)));
				parts.put("body/crystal_low", part(1, -9, 5, -78, 0, 8,
						box(114, 72, -1.5, -6, -1.5, 3, 6, 3),
						box(124, 23, -0.5, -8, -0.5, 1, 3, 1)));
			}
			case NETHER -> {
				parts.put("body", part(0, 17, 0, 0, 0, 0,
						box(0, 0, -9, -20, -6, 18, 13, 12),
						box(60, 16, -6, -7, -4, 12, 7, 8),
						box(64, 31, -8, -23, -5, 16, 4, 10),
						box(116, 66, -2, -28, -5.5, 4, 6, 2),
						box(58, 46, -1, -30, -5, 2, 3, 1),
						box(116, 39, -8.5, -26, -5.5, 2, 4, 2),
						box(124, 39, -8, -28, -5, 1, 3, 1),
						box(116, 39, 6.5, -26, -5.5, 2, 4, 2),
						box(124, 39, 7, -28, -5, 1, 3, 1),
						box(116, 39, -8.5, -26, 3.5, 2, 4, 2),
						box(124, 39, -8, -28, 4, 1, 3, 1),
						box(116, 39, 6.5, -26, 3.5, 2, 4, 2),
						box(124, 39, 7, -28, 4, 1, 3, 1),
						box(116, 39, -1, -26, 4, 2, 4, 2),
						box(124, 39, -0.5, -28, 4.5, 1, 3, 1),
						box(64, 45, -6.5, -4, -4.5, 13, 3, 9),
						box(46, 25, -3, -5, -5.5, 6, 5, 1)));
				parts.put("body/brow_left", part(1, -16, -6, 0, 0, -14,
						box(86, 74, 0, -2, -1.5, 7, 2, 2)));
				parts.put("body/brow_right", part(-1, -16, -6, 0, 0, 14,
						box(86, 74, -7, -2, -1.5, 7, 2, 2)));
				parts.put("left_leg", part(3.5, 16, 0, 0, 0, 0,
						box(108, 45, -2.5, -1, -3, 4, 6, 6),
						box(100, 16, -3, 4, -4, 5, 4, 8)));
				parts.put("right_leg", part(-3.5, 16, 0, 0, 0, 0,
						box(108, 45, -1.5, -1, -3, 4, 6, 6),
						box(100, 16, -2, 4, -4, 5, 4, 8)));
				parts.put("body/left_arm", part(11, -17, 0, 0, 0, -7,
						box(60, 0, -2, -2, -3.5, 6, 9, 7),
						box(0, 40, -1.5, 0, -4.5, 6, 5, 9),
						box(76, 57, -1.5, 7, -3, 6, 5, 6),
						box(100, 57, -2, 8, -3.5, 7, 2, 7),
						box(0, 25, -2.5, 11, -4, 8, 7, 8),
						box(72, 68, -2, 12, -4.5, 7, 4, 1),
						box(0, 54, -2.5, -4, -4, 7, 3, 8),
						box(40, 68, -3, -6, -4.5, 4, 3, 4),
						box(56, 68, 1, -5, -4.5, 4, 3, 4),
						box(0, 65, -2, -7, -1.5, 4, 4, 4),
						box(100, 66, 1.5, -6, 0.5, 4, 4, 4),
						box(32, 25, -3, -5, 2.5, 4, 3, 3),
						box(72, 73, 1, -3, 3, 5, 3, 2)));
				parts.put("body/right_arm", part(-11, -17, 0, 0, 0, 7,
						box(86, 0, -4, -2, -3.5, 6, 9, 7),
						box(0, 40, -4.5, 0, -4.5, 6, 5, 9),
						box(76, 57, -4.5, 7, -3, 6, 5, 6),
						box(100, 57, -5, 8, -3.5, 7, 2, 7),
						box(32, 31, -5.5, 11, -4, 8, 7, 8),
						box(0, 73, -5, 12, -4.5, 7, 4, 1),
						box(46, 57, -4.5, -4, -4, 7, 3, 8)));
				parts.put("body/right_arm/shard0", part(-1, -2, -1, 0, 0, -12,
						box(30, 46, -2, -8, -2, 4, 8, 4),
						box(88, 68, -1.5, -10, -1.5, 3, 2, 3)));
				parts.put("body/right_arm/shard1", part(-3.5, -2, 1, -14, 0, -40,
						box(46, 46, -1.5, -7, -1.5, 3, 7, 3),
						box(104, 74, -1, -9, -1, 2, 2, 2)));
				parts.put("body/right_arm/shard2", part(0, -2, 2, -26, 0, -4,
						box(30, 58, -1.5, -6, -1.5, 3, 6, 3),
						box(112, 74, -1, -8, -1, 2, 2, 2)));
				parts.put("body/right_arm/shard3", part(-2.5, -2, -3, 18, 0, -30,
						box(16, 65, -1.5, -5, -1.5, 3, 5, 3),
						box(120, 74, -1, -7, -1, 2, 2, 2)));
				parts.put("body/back0", part(3, -15, 5, -50, 0, 22,
						box(116, 28, -1.5, -8, -1.5, 3, 8, 3),
						box(58, 50, -0.5, -10, -0.5, 1, 3, 1)));
				parts.put("body/back1", part(-3, -13, 5, -56, 0, -20,
						box(112, 0, -2, -9, -2, 4, 9, 4),
						box(16, 73, -1, -11, -1, 2, 3, 2)));
				parts.put("body/back2", part(2, -9, 5, -80, 0, 6,
						box(28, 67, -1.5, -5, -1.5, 3, 5, 3),
						box(42, 58, -0.5, -7, -0.5, 1, 3, 1)));
			}
		}

		return parts;
	}
}
