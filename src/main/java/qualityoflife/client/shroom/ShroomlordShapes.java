package qualityoflife.client.shroom;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** Where the boxes of the shroomlord are. A name like "body/head" is a part of another part, and measured from there. */
final class ShroomlordShapes {
	private static final int TEXTURE_SIZE = 256;

	/** Measured from the turning point of its part. Where boxes lie in each other, some are a tiny bit smaller, so that their sides don't flicker. */
	private record Box(int u, int v, float x, float y, float z, int width, int height, int depth, float shrink) {
	}

	/** The rotation is in degrees. */
	private record Part(float x, float y, float z, float xRot, float yRot, float zRot, List<Box> boxes) {
	}

	private ShroomlordShapes() {
	}

	private static Part part(double x, double y, double z, double xRot, double yRot, double zRot, Box... boxes) {
		return new Part((float) x, (float) y, (float) z, (float) xRot, (float) yRot, (float) zRot, List.of(boxes));
	}

	private static Box box(int u, int v, double x, double y, double z, int width, int height, int depth) {
		return box(u, v, x, y, z, width, height, depth, 0.0);
	}

	private static Box box(int u, int v, double x, double y, double z, int width, int height, int depth, double shrink) {
		return new Box(u, v, (float) x, (float) y, (float) z, width, height, depth, (float) shrink);
	}

	static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		Map<String, PartDefinition> parts = new HashMap<>();

		all().forEach((name, part) -> {
			int slash = name.lastIndexOf('/');
			PartDefinition parent = slash < 0 ? mesh.getRoot() : parts.get(name.substring(0, slash));
			CubeListBuilder boxes = CubeListBuilder.create();

			for (Box box : part.boxes) {
				boxes.texOffs(box.u, box.v).addBox(box.x, box.y, box.z, box.width, box.height, box.depth, new CubeDeformation(-box.shrink));
			}

			parts.put(name, parent.addOrReplaceChild(name.substring(slash + 1), boxes, PartPose.offsetAndRotation(part.x, part.y, part.z,
					part.xRot * Mth.DEG_TO_RAD, part.yRot * Mth.DEG_TO_RAD, part.zRot * Mth.DEG_TO_RAD)));
		});

		return LayerDefinition.create(mesh, TEXTURE_SIZE, TEXTURE_SIZE);
	}

	private static Map<String, Part> all() {
		Map<String, Part> parts = new LinkedHashMap<>();
		parts.put("left_leg", part(6, 10, 1, 0, 0, 0,
				box(214, 162, -5, -1, -5, 10, 11, 10),
				box(134, 206, -6, 9, -7, 12, 5, 13),
				box(242, 192, -5.5, 11, -10, 3, 3, 4),
				box(242, 192, -1.5, 11, -11, 3, 3, 4),
				box(242, 192, 2.5, 11, -10, 3, 3, 4),
				box(242, 199, -3, 4, -6, 6, 5, 1)));
		parts.put("right_leg", part(-6, 10, 1, 0, 0, 0,
				box(214, 162, -5, -1, -5, 10, 11, 10),
				box(134, 206, -6, 9, -7, 12, 5, 13),
				box(242, 192, 2.5, 11, -10, 3, 3, 4),
				box(242, 192, -1.5, 11, -11, 3, 3, 4),
				box(242, 192, -5.5, 11, -10, 3, 3, 4),
				box(242, 199, -3, 4, -6, 6, 5, 1)));
		parts.put("body", part(0, 12, 1, 5, 0, 0,
				box(148, 162, -10, -9, -6, 20, 9, 13),
				box(136, 106, -13, -23, -8, 26, 15, 15),
				box(0, 224, -10, -27, -1, 20, 6, 10),
				box(40, 207, -10.5, -7, -6.5, 21, 3, 14),
				box(202, 237, -3, -8, -7.5, 6, 5, 2),
				box(208, 244, 5, -16, -9, 4, 4, 1),
				box(248, 225, 9, -12, -9, 3, 3, 1),
				box(88, 246, -8, -13, -9, 4, 3, 1),
				box(248, 225, -11, -17, -9, 3, 3, 1),
				box(32, 246, -7, -18, 7, 5, 5, 1),
				box(208, 244, 3, -14, 7, 4, 4, 1),
				box(248, 225, -2, -10, 7, 3, 3, 1),
				box(248, 225, 7, -19, 7, 3, 3, 1)));
		parts.put("body/veil_front", part(0, -5, -7, -8, 0, 0,
				box(0, 212, -10, 0, 0, 20, 9, 0)));
		parts.put("body/veil_back", part(0, -5, 8, 9, 0, 0,
				box(46, 171, -10, 0, 0, 20, 11, 0)));
		parts.put("body/veil_left", part(11, -5, 0.5, 0, 0, -9,
				box(224, 74, 0, 0, -6.5, 0, 9, 13)));
		parts.put("body/veil_right", part(-11, -5, 0.5, 0, 0, 9,
				box(224, 96, 0, 0, -6.5, 0, 9, 13)));
		parts.put("body/left_arm", part(15, -20, 0, 0, 0, -6,
				box(0, 171, -3, -5, -6, 11, 10, 12),
				box(218, 118, -2, 4, -4, 8, 10, 8),
				box(184, 213, 5.5, 6, -1, 1, 3, 3)));
		parts.put("body/left_arm/left_forearm", part(2, 13, 0, -10, 0, 3,
				box(0, 193, -5, -1, -5, 10, 9, 10),
				box(194, 184, -6, 7, -6, 12, 9, 12),
				box(120, 126, -6, 10, -9, 3, 6, 3),
				box(120, 126, -3, 9, -9, 3, 6, 3),
				box(120, 126, 0, 9, -9, 3, 6, 3),
				box(120, 126, 3, 10, -9, 3, 6, 3),
				box(236, 150, -8, 8, -5, 2, 5, 4)));
		parts.put("body/left_arm/left_forearm/left_thorn0", part(4, 1, 1, 0, 0, 50,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/left_arm/left_forearm/left_thorn1", part(1, 0, 5, -50, 0, 12,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/left_arm/left_forearm/left_thorn2", part(-3, 2, 5, -62, 0, -14,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm", part(-15, -20, 0, 0, 0, 6,
				box(148, 184, -8, -5, -6, 11, 10, 12),
				box(218, 118, -6, 4, -4, 8, 10, 8),
				box(184, 213, -6.5, 6, -1, 1, 3, 3)));
		parts.put("body/right_arm/right_forearm", part(-2, 13, 0, -10, 0, -3,
				box(0, 193, -5, -1, -5, 10, 9, 10),
				box(194, 184, -6, 7, -6, 12, 9, 12),
				box(120, 126, 3, 10, -9, 3, 6, 3),
				box(120, 126, 0, 9, -9, 3, 6, 3),
				box(120, 126, -3, 9, -9, 3, 6, 3),
				box(120, 126, -6, 10, -9, 3, 6, 3),
				box(236, 150, 6, 8, -5, 2, 5, 4)));
		parts.put("body/right_arm/right_forearm/right_thorn0", part(-4, 1, 1, 0, 0, -50,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm/right_forearm/right_thorn1", part(-1, 0, 5, -50, 0, -12,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm/right_forearm/right_thorn2", part(3, 2, 5, -62, 0, 14,
				box(248, 150, -1, -6, -1, 2, 7, 2),
				box(252, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/head", part(0, -23, -4, -3, 0, 0,
				box(88, 162, -8, -10, -10, 16, 11, 14),
				box(88, 145, -6, 0, -4, 12, 7, 4),
				box(252, 4, -4, 0.5, -10.6, 1, 3, 1),
				box(252, 12, -1.5, 0.5, -10.6, 1, 2, 1),
				box(252, 12, 0.5, 0.5, -10.6, 1, 2, 1),
				box(252, 4, 3, 0.5, -10.6, 1, 3, 1)));
		parts.put("body/head/brow_left", part(1, -6.5, -10, 0, 0, -17,
				box(88, 156, -0.5, -1.5, -2, 8, 3, 3)));
		parts.put("body/head/brow_right", part(-1, -6.5, -10, 0, 0, 17,
				box(88, 156, -7.5, -1.5, -2, 8, 3, 3)));
		parts.put("body/head/jaw", part(0, 1, -1, 13, 0, 0,
				box(116, 224, -7, 1, -9.5, 14, 4, 10),
				box(134, 195, -7, -3, -10.5, 2, 5, 2),
				box(134, 195, 5, -3, -10.5, 2, 5, 2),
				box(252, 15, -2.7, -0.5, -9.4, 1, 2, 1),
				box(252, 15, 1.7, -0.5, -9.4, 1, 2, 1),
				box(252, 18, -6.5, -4.5, -10, 1, 2, 1),
				box(252, 18, 5.5, -4.5, -10, 1, 2, 1)));
		parts.put("body/head/cap", part(0, -9, 3, 0, 0, 0,
				box(0, 86, -21, -5, -13, 42, 5, 26),
				box(0, 0, -13, -5, -21, 26, 5, 42, 0.02),
				box(0, 47, -17, -5, -17, 34, 5, 34, 0.04),
				box(120, 136, -18, -9, -11, 36, 4, 22),
				box(136, 0, -11, -9, -18, 22, 4, 36, 0.02),
				box(136, 40, -15, -9, -15, 30, 4, 30, 0.04),
				box(46, 187, -14, -13, -8, 28, 4, 16),
				box(136, 74, -8, -13, -14, 16, 4, 28, 0.02),
				box(0, 145, -11, -13, -11, 22, 4, 22, 0.04),
				box(164, 225, -9, -15, -5, 18, 2, 10),
				box(194, 205, -5, -15, -9, 10, 2, 18, 0.02),
				box(60, 224, -7, -15, -7, 14, 2, 14, 0.04),
				box(0, 240, -13, 0, -21, 26, 2, 4),
				box(60, 240, -13, 0, 17, 26, 2, 4),
				box(0, 117, 17, 0, -13, 4, 2, 26),
				box(60, 117, -21, 0, -13, 4, 2, 26),
				box(160, 244, 13, 0, 13, 4, 2, 4),
				box(176, 244, 13, 0, -17, 4, 2, 4),
				box(192, 244, -17, 0, 13, 4, 2, 4),
				box(0, 246, -17, 0, -17, 4, 2, 4),
				box(120, 238, -9, -10, -17, 6, 1, 5),
				box(218, 241, 7, -16, -4, 5, 1, 5),
				box(44, 246, 8, -10, -14, 4, 1, 4),
				box(110, 215, -15, -10, 6, 5, 1, 6),
				box(238, 241, 12, -10, 6, 4, 1, 5),
				box(66, 182, -8, -14, 4, 5, 1, 4),
				box(120, 238, -4, -16, -5, 6, 1, 5),
				box(46, 182, 5, -10, 13, 6, 1, 4),
				box(60, 246, -6, -4, -22, 7, 3, 1),
				box(134, 202, 4, -8, -19, 5, 3, 1),
				box(120, 117, -22, -4, 2, 1, 3, 6),
				box(120, 117, 21, -4, -4, 1, 3, 6),
				box(134, 187, -19, -8, -7, 1, 3, 5),
				box(134, 187, 18, -8, 0, 1, 3, 5),
				box(60, 246, 0, -4, 21, 7, 3, 1),
				box(110, 156, -14, -12, -7, 1, 2, 4),
				box(236, 159, 2, -12, -15, 4, 2, 1)));
		parts.put("body/head/cap/gill0", part(0, 0, 0, 0, 12.86, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill1", part(0, 0, 0, 0, 38.57, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill2", part(0, 0, 0, 0, 64.29, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill3", part(0, 0, 0, 0, 90, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill4", part(0, 0, 0, 0, 115.71, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill5", part(0, 0, 0, 0, 141.43, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill6", part(0, 0, 0, 0, 167.14, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill7", part(0, 0, 0, 0, 192.86, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill8", part(0, 0, 0, 0, 218.57, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill9", part(0, 0, 0, 0, 244.29, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill10", part(0, 0, 0, 0, 270, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill11", part(0, 0, 0, 0, 295.71, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill12", part(0, 0, 0, 0, 321.43, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill13", part(0, 0, 0, 0, 347.14, 0,
				box(236, 136, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/left_arm/shroom0", part(4, -5, 1, 6, 0, 22,
				box(242, 183, -1.5, -5, -1.5, 3, 6, 3),
				box(220, 225, -3.5, -7, -3.5, 7, 2, 7),
				box(120, 244, -2.5, -8, -2.5, 5, 1, 5)));
		parts.put("body/left_arm/shroom1", part(7, -2, -3, -8, 0, 48,
				box(184, 219, -1, -3, -1, 2, 4, 2),
				box(164, 237, -2.5, -5, -2.5, 5, 2, 5),
				box(76, 246, -1.5, -6, -1.5, 3, 1, 3)));
		parts.put("body/left_arm/shroom2", part(2, -5, 5, -26, 0, 8,
				box(184, 219, -1, -3, -1, 2, 4, 2),
				box(164, 237, -2.5, -5, -2.5, 5, 2, 5),
				box(76, 246, -1.5, -6, -1.5, 3, 1, 3)));
		parts.put("body/right_arm/shroom3", part(-5, -5, -2, 4, 0, -26,
				box(184, 206, -1, -4, -1, 2, 5, 2),
				box(164, 237, -2.5, -6, -2.5, 5, 2, 5),
				box(76, 246, -1.5, -7, -1.5, 3, 1, 3)));
		parts.put("body/right_arm/shroom4", part(-7.5, -1, 3, -14, 0, -60,
				box(252, 8, -0.5, -2, -0.5, 1, 3, 1),
				box(16, 246, -2, -4, -2, 4, 2, 4),
				box(246, 159, -1, -5, -1, 2, 1, 2)));
		parts.put("body/shroom5", part(6, -25, 9, -58, 0, 10,
				box(184, 219, -1, -3, -1, 2, 4, 2),
				box(164, 237, -2.5, -5, -2.5, 5, 2, 5),
				box(76, 246, -1.5, -6, -1.5, 3, 1, 3)));
		parts.put("body/shroom6", part(-9, -8, 7, -80, 0, -14,
				box(252, 8, -0.5, -2, -0.5, 1, 3, 1),
				box(16, 246, -2, -4, -2, 4, 2, 4),
				box(246, 159, -1, -5, -1, 2, 1, 2)));
		parts.put("left_leg/shroom7", part(5, 10, 3, 0, 0, 40,
				box(252, 8, -0.5, -2, -0.5, 1, 3, 1),
				box(16, 246, -2, -4, -2, 4, 2, 4),
				box(246, 159, -1, -5, -1, 2, 1, 2)));
		parts.put("body/shelf0", part(-4.5, -21, 7, -6, 0, 4,
				box(220, 234, -4.5, 0, 0, 9, 2, 5)));
		parts.put("body/shelf1", part(1.5, -17, 7, -4, 0, -6,
				box(142, 238, -3.5, 0, 0, 7, 2, 4)));
		parts.put("body/shelf2", part(7, -12, 7, -8, 0, 5,
				box(140, 244, -3, 0, 0, 6, 2, 4)));
		parts.put("body/right_arm/shelf3", part(-5.5, 2, 0, 0, 0, 8,
				box(110, 207, -3, 0, -3, 4, 2, 6)));
		parts.put("body/right_arm/shelf4", part(-5.5, 6, 0, 0, 0, 8,
				box(184, 237, -2, 0, -2.5, 4, 2, 5)));
		return parts;
	}
}
