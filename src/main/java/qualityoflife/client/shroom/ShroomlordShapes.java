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
				box(94, 47, -5, -1, -5, 10, 11, 10),
				box(197, 189, -6, 9, -7, 12, 5, 13),
				box(241, 0, -5.5, 11, -10, 3, 3, 4, 0.03),
				box(241, 0, -1.5, 11, -11, 3, 3, 4, 0.03),
				box(241, 0, 2.5, 11, -10, 3, 3, 4, 0.03),
				box(34, 35, -3, 4, -6, 6, 5, 1)));
		parts.put("right_leg", part(-6, 10, 1, 0, 0, 0,
				box(94, 47, -5, -1, -5, 10, 11, 10),
				box(197, 189, -6, 9, -7, 12, 5, 13),
				box(241, 0, 2.5, 11, -10, 3, 3, 4, 0.03),
				box(241, 0, -1.5, 11, -11, 3, 3, 4, 0.03),
				box(241, 0, -5.5, 11, -10, 3, 3, 4, 0.03),
				box(34, 35, -3, 4, -6, 6, 5, 1)));
		parts.put("body", part(0, 12, 1, 5, 0, 0,
				box(52, 83, -10, -9, -6, 20, 9, 13, 0.03),
				box(162, 0, -13, -23, -8, 26, 15, 15),
				box(144, 202, -10, -27, -1, 20, 6, 10),
				box(0, 202, -10.5, -7, -6.5, 21, 3, 14),
				box(163, 7, -3, -8, -7.5, 6, 5, 2),
				box(35, 14, 9, -13, -9, 3, 3, 1),
				box(248, 18, -12, -16, -9, 3, 3, 1)));
		parts.put("body/veil_front", part(0, -5, -7, -8, 0, 0,
				box(0, 141, -10, 0, 0, 20, 9, 0)));
		parts.put("body/veil_back", part(0, -5, 8, 9, 0, 0,
				box(36, 233, -10, 0, 0, 20, 11, 0)));
		parts.put("body/veil_left", part(11, -5, 0.5, 0, 0, -9,
				box(0, 0, 0, 0, -6.5, 0, 9, 13)));
		parts.put("body/veil_right", part(-11, -5, 0.5, 0, 0, 9,
				box(94, 0, 0, 0, -6.5, 0, 9, 13)));
		parts.put("body/left_arm", part(15, -20, 0, 0, 0, -6,
				box(202, 39, -3, 1, -6, 11, 10, 12),
				box(0, 47, -3, -2, -3, 8, 3, 7),
				box(94, 0, -2, 9, -4, 8, 5, 8)));
		parts.put("body/left_arm/left_cap", part(2, 1, 0, -5, 0, 13,
				box(204, 93, -7, -4, -4, 16, 4, 8),
				box(206, 164, -3, -4, -8, 8, 4, 16, 0.02),
				box(70, 203, -5, -4, -6, 12, 4, 12, 0.04),
				box(112, 237, -5, -5.94, -4, 12, 2, 8),
				box(122, 184, -3, -5.94, -6, 8, 2, 12, 0.02),
				box(0, 83, -3, -6.94, -2.5, 8, 1, 5),
				box(0, 57, -1.5, -6.94, -4, 5, 1, 8, 0.02),
				box(25, 0, -3, -3.2, -8.5, 4, 3, 1, -0.06),
				box(167, 0, 8.5, -3.2, -1, 1, 3, 4, -0.06),
				box(174, 30, 0, -3.2, 7.5, 5, 3, 1, -0.06),
				box(214, 30, 3, -6.5, -5, 3, 1, 3, -0.06),
				box(173, 42, -1, -7.5, -2, 2, 1, 4, -0.06),
				box(104, 39, -2, -7.5, -1, 4, 1, 2, -0.03),
				box(214, 30, -4, -6.5, 2, 3, 1, 3, -0.06),
				box(214, 30, 6, -4.5, 1, 3, 1, 3, -0.06),
				box(114, 39, 3, -7.4, 1, 3, 1, 2, -0.06)));
		parts.put("body/left_arm/left_forearm", part(2, 13, 0, -10, 0, 3,
				box(116, 110, -5, -1, -5, 10, 9, 10),
				box(0, 150, -6, 7, -6, 12, 9, 12),
				box(16, 0, -6, 10, -9, 3, 6, 3),
				box(0, 0, -5.5, 15.6, -9.5, 2, 2, 2),
				box(16, 0, -3, 9, -9, 3, 6, 3),
				box(0, 0, -2.5, 14.6, -9.5, 2, 2, 2),
				box(16, 0, 0, 9, -9, 3, 6, 3),
				box(0, 0, 0.5, 14.6, -9.5, 2, 2, 2),
				box(16, 0, 3, 10, -9, 3, 6, 3),
				box(0, 0, 3.5, 15.6, -9.5, 2, 2, 2),
				box(27, 14, -8, 8, -5, 2, 5, 4)));
		parts.put("body/left_arm/left_forearm/left_thorn0", part(4, 1, 1, 0, 0, 50,
				box(247, 9, -1, -6, -1, 2, 7, 2),
				box(38, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/left_arm/left_forearm/left_thorn1", part(1, 0, 5, -50, 0, 12,
				box(247, 9, -1, -6, -1, 2, 7, 2),
				box(38, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/left_arm/left_forearm/left_thorn2", part(-3, 2, 5, -62, 0, -14,
				box(247, 9, -1, -6, -1, 2, 7, 2),
				box(38, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm", part(-15, -20, 0, 0, 0, 6,
				box(204, 71, -8, 1, -6, 11, 10, 12),
				box(60, 47, -5, -2, -3, 8, 3, 7),
				box(52, 83, -6, 9, -4, 8, 5, 8)));
		parts.put("body/right_arm/right_cap", part(-2, 1, 0, -5, 0, -13,
				box(202, 227, -9, -4, -4, 16, 4, 8),
				box(0, 171, -5, -4, -8, 8, 4, 16, 0.02),
				box(106, 207, -7, -4, -6, 12, 4, 12, 0.04),
				box(180, 237, -7, -5.94, -4, 12, 2, 8),
				box(212, 207, -5, -5.94, -6, 8, 2, 12, 0.02),
				box(0, 89, -5, -6.94, -2.5, 8, 1, 5),
				box(60, 57, -3.5, -6.94, -4, 5, 1, 8, 0.02),
				box(16, 9, -1, -3.2, -8.5, 4, 3, 1, -0.06),
				box(202, 39, -9.5, -3.2, -1, 1, 3, 4, -0.06),
				box(186, 30, -5, -3.2, 7.5, 5, 3, 1, -0.06),
				box(236, 47, -6, -6.5, -5, 3, 1, 3, -0.06),
				box(173, 51, -1, -7.5, -2, 2, 1, 4, -0.06),
				box(124, 39, -2, -7.5, -1, 4, 1, 2, -0.03),
				box(236, 47, 1, -6.5, 2, 3, 1, 3, -0.06),
				box(236, 47, -9, -4.5, 1, 3, 1, 3, -0.06),
				box(78, 47, -6, -7.4, 1, 3, 1, 2, -0.06)));
		parts.put("body/right_arm/right_forearm", part(-2, 13, 0, -10, 0, -3,
				box(82, 136, -5, -1, -5, 10, 9, 10),
				box(174, 159, -6, 7, -6, 12, 9, 12),
				box(162, 0, 3, 10, -9, 3, 6, 3),
				box(0, 0, 3.5, 15.6, -9.5, 2, 2, 2),
				box(162, 0, 0, 9, -9, 3, 6, 3),
				box(0, 0, 0.5, 14.6, -9.5, 2, 2, 2),
				box(162, 0, -3, 9, -9, 3, 6, 3),
				box(0, 0, -2.5, 14.6, -9.5, 2, 2, 2),
				box(162, 0, -6, 10, -9, 3, 6, 3),
				box(0, 0, -5.5, 15.6, -9.5, 2, 2, 2),
				box(240, 18, 6, 8, -5, 2, 5, 4)));
		parts.put("body/right_arm/right_forearm/right_thorn0", part(-4, 1, 1, 0, 0, -50,
				box(120, 13, -1, -6, -1, 2, 7, 2),
				box(173, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm/right_forearm/right_thorn1", part(-1, 0, 5, -50, 0, -12,
				box(120, 13, -1, -6, -1, 2, 7, 2),
				box(173, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/right_arm/right_forearm/right_thorn2", part(3, 2, 5, -62, 0, 14,
				box(120, 13, -1, -6, -1, 2, 7, 2),
				box(173, 0, -0.5, -9, -0.5, 1, 3, 1)));
		parts.put("body/head", part(0, -23, -4, -3, 0, 0,
				box(126, 136, -8, -10, -10, 16, 11, 14),
				box(94, 22, -6, 0, -4, 12, 7, 4),
				box(12, 0, -4, 0.5, -10.6, 1, 3, 1),
				box(241, 0, -1.5, 0.5, -10.6, 1, 2, 1),
				box(241, 0, 0.5, 0.5, -10.6, 1, 2, 1),
				box(12, 0, 3, 0.5, -10.6, 1, 3, 1)));
		parts.put("body/head/brow_left", part(1, -6.5, -10, 0, 0, -17,
				box(202, 61, -0.5, -1.5, -2, 8, 3, 3)));
		parts.put("body/head/brow_right", part(-1, -6.5, -10, 0, 0, 17,
				box(202, 61, -7.5, -1.5, -2, 8, 3, 3)));
		parts.put("body/head/jaw", part(0, 1, -1, 13, 0, 0,
				box(56, 219, -7, 1, -9.5, 14, 4, 10),
				box(118, 0, -7, -3, -10.5, 2, 5, 2, -0.03),
				box(118, 0, 5, -3, -10.5, 2, 5, 2, -0.03),
				box(251, 0, -2.7, -0.5, -9.4, 1, 2, 1, -0.03),
				box(251, 0, 1.7, -0.5, -9.4, 1, 2, 1, -0.03),
				box(252, 3, -6.5, -4.5, -10, 1, 2, 1),
				box(252, 3, 5.5, -4.5, -10, 1, 2, 1)));
		parts.put("body/head/cap", part(0, -9, 3, 0, 0, 0,
				box(34, 162, -23, -6.13, -17, 24, 6, 14),
				box(0, 83, -18, -6.13, -22, 14, 6, 24, 0.02),
				box(56, 110, -21, -6.13, -20, 20, 6, 20, 0.04),
				box(142, 218, -21, -9.07, -16, 20, 3, 12),
				box(186, 136, -17, -9.07, -20, 12, 3, 20, 0.02),
				box(90, 184, -19, -9.07, -18, 16, 3, 16, 0.04),
				box(144, 235, -18, -11.07, -14, 14, 2, 8),
				box(60, 182, -15, -11.07, -17, 8, 2, 14, 0.02),
				box(162, 221, -17, -11.07, -16, 12, 2, 12, 0.04),
				box(60, 66, -15, -12.07, -13, 8, 1, 6),
				box(158, 39, -14, -12.07, -14, 6, 1, 8, 0.02),
				box(94, 79, -21, -5, -13, 42, 5, 26),
				box(0, 0, -13, -5, -21, 26, 5, 42, 0.02),
				box(94, 0, -17, -5, -17, 34, 5, 34, 0.04),
				box(136, 110, -16, -9, -9, 36, 4, 22),
				box(100, 39, -9, -9, -16, 22, 4, 36, 0.02),
				box(0, 49, -13, -9, -13, 30, 4, 30, 0.04),
				box(110, 164, -12, -12.94, -6, 28, 4, 16),
				box(158, 39, -6, -12.94, -12, 16, 4, 28, 0.02),
				box(38, 136, -9, -12.94, -9, 22, 4, 22, 0.04),
				box(92, 223, -7, -14.94, -4, 18, 2, 12),
				box(30, 182, -4, -14.94, -7, 12, 2, 18, 0.02),
				box(94, 47, 6, -9, -15, 3, 4, 2, -0.06),
				box(94, 22, 5, -8, -15, 5, 2, 2, -0.03),
				box(248, 27, 19, -8.5, -2, 2, 4, 2, -0.06),
				box(15, 47, 19, -7.5, -3, 2, 2, 4, -0.03),
				box(105, 90, 11, -9.9, -10, 2, 1, 4, -0.06),
				box(158, 64, 10, -9.9, -9, 4, 1, 2, -0.03),
				box(52, 83, 15, -9.9, 6, 3, 1, 5, -0.06),
				box(72, 47, 18, -8, 9, 3, 3, 3, -0.06),
				box(94, 47, -7, -9, 19, 3, 4, 2, -0.06),
				box(94, 22, -8, -8, 19, 5, 2, 2, -0.03),
				box(94, 51, 4, -8, 19, 3, 3, 2, -0.06),
				box(30, 28, -15, -8.5, 6, 2, 3, 4, -0.06),
				box(198, 30, -7, -9.9, 14, 5, 1, 3, -0.06),
				box(105, 90, 9, -9.9, 14, 2, 1, 4, -0.06),
				box(158, 64, 8, -9.9, 15, 4, 1, 2, -0.03),
				box(110, 68, -1, -12.6, -13, 4, 3, 2, -0.06),
				box(30, 28, 15, -13, 0, 2, 3, 4, -0.06),
				box(105, 85, -11, -13.9, 2, 3, 1, 4, -0.06),
				box(172, 48, -13, -12.6, 7, 2, 3, 3, -0.06),
				box(105, 83, 0, -12.6, 15, 5, 3, 2, -0.06),
				box(73, 57, -1, -16, -5, 3, 2, 5, -0.06),
				box(0, 95, -2, -16, -4, 5, 2, 3, -0.03),
				box(15, 47, 6, -16, 3, 2, 2, 4, -0.06),
				box(162, 30, 5, -16, 4, 4, 2, 2, -0.03),
				box(105, 90, 9, -13.9, -5, 2, 1, 4, -0.06),
				box(158, 64, 8, -13.9, -4, 4, 1, 2, -0.03),
				box(105, 85, 11, -13.9, 6, 3, 1, 4, -0.06),
				box(244, 63, -5, -15.9, 5, 3, 1, 3, -0.06),
				box(94, 0, 4, -4.5, -22, 5, 5, 2, -0.06),
				box(12, 66, 3, -3.5, -22, 7, 3, 2, -0.03),
				box(0, 47, 13.6, -3, -17.6, 3, 3, 1, -0.06),
				box(29, 19, 20, -4, 3, 2, 5, 4, -0.06),
				box(238, 27, 20, -3, 2, 2, 3, 6, -0.03),
				box(225, 0, 20.6, -3, -9, 1, 3, 4, -0.06),
				box(94, 0, -10, -4, 20, 5, 5, 2, -0.06),
				box(12, 66, -11, -3, 20, 7, 3, 2, -0.03),
				box(226, 30, 3, -2.6, 20.6, 4, 3, 1, -0.06),
				box(172, 39, -22, -4, 9, 2, 4, 3, -0.06),
				box(105, 90, 14, -5.9, -15, 2, 1, 4, -0.06),
				box(158, 64, 13, -5.9, -14, 4, 1, 2, -0.03),
				box(105, 85, -16, -5.9, 12, 3, 1, 4, -0.06),
				box(190, 243, -13, -0.06, -21, 26, 2, 4),
				box(6, 244, -13, -0.06, 17, 26, 2, 4),
				box(60, 47, 17, -0.06, -13, 4, 2, 26),
				box(0, 113, -21, -0.06, -13, 4, 2, 26),
				box(240, 57, 13, -0.06, 13, 4, 2, 4),
				box(238, 67, 13, -0.06, -17, 4, 2, 4),
				box(120, 68, -17, -0.06, 13, 4, 2, 4),
				box(238, 73, -17, -0.06, -17, 4, 2, 4)));
		parts.put("body/head/cap/gill0", part(0, 0, 0, 0, 12.86, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill1", part(0, 0, 0, 0, 38.57, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill2", part(0, 0, 0, 0, 64.29, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill3", part(0, 0, 0, 0, 90, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill4", part(0, 0, 0, 0, 115.71, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill5", part(0, 0, 0, 0, 141.43, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill6", part(0, 0, 0, 0, 167.14, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill7", part(0, 0, 0, 0, 192.86, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill8", part(0, 0, 0, 0, 218.57, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill9", part(0, 0, 0, 0, 244.29, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill10", part(0, 0, 0, 0, 270, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill11", part(0, 0, 0, 0, 295.71, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill12", part(0, 0, 0, 0, 321.43, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/head/cap/gill13", part(0, 0, 0, 0, 347.14, 0,
				box(229, 0, 0, 0, 8.5, 0, 5, 9)));
		parts.put("body/twin", part(0, -14, 7, -14, 0, 5,
				box(0, 22, -5, -5, -2, 10, 12, 7),
				box(0, 219, -9, -9, -4, 18, 4, 10),
				box(194, 110, -5, -9, -8, 10, 4, 18, 0.02),
				box(154, 184, -7, -9, -6, 14, 4, 14, 0.04),
				box(68, 236, -7, -10.94, -3, 14, 2, 8),
				box(190, 207, -4, -10.94, -6, 8, 2, 14, 0.02),
				box(122, 223, -5, -10.94, -4, 10, 2, 10, 0.04),
				box(0, 113, -4, -11.94, -2, 8, 1, 6),
				box(158, 48, -3, -11.94, -3, 6, 1, 8, 0.02)));
		parts.put("body/left_arm/shroom0", part(7, 9, 2, -14, 0, 46,
				box(158, 39, -1, -3, -1, 2, 4, 2),
				box(224, 61, -3, -5, -2, 6, 2, 4),
				box(236, 39, -2, -5, -3, 4, 2, 6, 0.02),
				box(0, 100, -2, -5.94, -2, 4, 1, 4)));
		parts.put("body/left_arm/shroom1", part(6.5, 12, -2, 20, 0, 44,
				box(128, 47, -1, -2, -1, 2, 3, 2),
				box(170, 57, -2.5, -4, -1.5, 5, 2, 3),
				box(0, 22, -1.5, -4, -2.5, 3, 2, 5, 0.02),
				box(158, 71, -1.5, -4.94, -1.5, 3, 1, 3)));
		parts.put("body/left_arm/shroom2", part(2, 8, 5, -52, 0, -14,
				box(158, 39, -1, -3, -1, 2, 4, 2),
				box(94, 68, -2.5, -5, -1.5, 5, 2, 3),
				box(13, 57, -1.5, -5, -2.5, 3, 2, 5, 0.02),
				box(170, 71, -1.5, -5.94, -1.5, 3, 1, 3)));
		parts.put("body/right_arm/shroom3", part(-8, 8, 0, -12, 0, -46,
				box(203, 44, -1, -3, -1, 2, 4, 2),
				box(0, 73, -3, -5, -2, 6, 2, 4),
				box(114, 47, -2, -5, -3, 4, 2, 6, 0.02),
				box(76, 105, -2, -5.94, -2, 4, 1, 4)));
		parts.put("body/right_arm/shroom4", part(-2, 8, 5, -52, 0, 14,
				box(203, 44, -1, -3, -1, 2, 4, 2),
				box(170, 57, -2.5, -5, -1.5, 5, 2, 3),
				box(0, 22, -1.5, -5, -2.5, 3, 2, 5, 0.02),
				box(158, 71, -1.5, -5.94, -1.5, 3, 1, 3)));
		parts.put("body/shroom5", part(9, -6, 6, -48, 0, 40,
				box(26, 0, -2, -9, -2, 4, 10, 4),
				box(102, 136, -5.5, -11, -2.5, 11, 3, 5),
				box(34, 113, -2.5, -11, -5.5, 5, 3, 11, 0.02),
				box(218, 136, -4.5, -11, -4.5, 9, 3, 9, 0.04),
				box(158, 57, -3.5, -12.94, -2.5, 7, 2, 5),
				box(229, 0, -2.5, -12.94, -3.5, 5, 2, 7, 0.02),
				box(206, 30, -3, -10.4, -6, 4, 2, 1, -0.06),
				box(173, 51, -1.5, -13.5, -2, 2, 1, 4, -0.06),
				box(124, 39, -2.5, -13.5, -1, 4, 1, 2, -0.03),
				box(248, 52, -1, -10.6, 5, 3, 2, 1, -0.06),
				box(248, 47, 5, -10.5, -2, 1, 2, 3, -0.06),
				box(248, 47, -6, -10.5, -1, 1, 2, 3, -0.06),
				box(82, 51, 2, -12.4, 2, 2, 1, 2, -0.06)));
		parts.put("body/shroom6", part(-9, -5, 6, -52, 0, -40,
				box(0, 0, -2, -8, -2, 4, 9, 4),
				box(218, 148, -5.5, -10, -2.5, 11, 3, 5),
				box(172, 136, -2.5, -10, -5.5, 5, 3, 11, 0.02),
				box(0, 233, -4.5, -10, -4.5, 9, 3, 9, 0.04),
				box(0, 66, -3.5, -11.94, -2.5, 7, 2, 5),
				box(230, 30, -2.5, -11.94, -3.5, 5, 2, 7, 0.02),
				box(94, 39, -3, -9.4, -6, 4, 2, 1, -0.06),
				box(173, 42, -1.5, -12.5, -2, 2, 1, 4, -0.06),
				box(104, 39, -2.5, -12.5, -1, 4, 1, 2, -0.03),
				box(158, 53, -1, -9.6, 5, 3, 2, 1, -0.06),
				box(158, 48, 5, -9.5, -2, 1, 2, 3, -0.06),
				box(158, 48, -6, -9.5, -1, 1, 2, 3, -0.06),
				box(0, 57, 2, -11.4, 2, 2, 1, 2, -0.06)));
		parts.put("left_leg/shroom7", part(5, 10, 3, 0, 0, 40,
				box(231, 0, -0.5, -2, -0.5, 1, 3, 1),
				box(74, 66, -2, -4, -2, 4, 2, 4),
				box(248, 53, -1, -4.94, -1, 2, 1, 2)));
		return parts;
	}
}
