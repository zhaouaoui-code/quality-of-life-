package qualityoflife.test;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A camera that stands somewhere, while the player runs around in front of it. */
public final class SideCamera {
	/** Where it is, or null if the camera is where the game wants it. */
	public static @Nullable Vec3 place;
	public static float yaw;
	public static float pitch;

	private SideCamera() {
	}

	static void put(Minecraft client, Vec3 pos, Vec3 target) {
		Vec3 way = target.subtract(pos);
		yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
		pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
		place = pos;
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
	}

	static void remove(Minecraft client) {
		place = null;
		client.options.setCameraType(CameraType.FIRST_PERSON);
	}
}
