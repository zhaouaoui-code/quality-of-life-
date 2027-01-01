package qualityoflife.building;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.QualityOfLife;

/**
 * A kind of building that stands by itself somewhere in the world, and how one arrives there. All numbers are in blocks, and
 * count from the middle of its floor towards the side with the door.
 *
 * @param name of the structure, of the word in the command, and of the texts
 * @param door what one looks at when one arrives
 * @param doorMiddle how far above the floor that is
 * @param bestDistance the best place to stand in front of it
 * @param minDistance the nearest place on the ground outside
 * @param maxDistance the furthest one
 * @param doorstep where one always stands well, if there is no place outside
 */
public record Building(String name, int door, double doorMiddle, int bestDistance, int minDistance, int maxDistance, int... doorstep) {
	public ResourceKey<Structure> key() {
		return ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id(name));
	}

	String text(String key) {
		return "commands.quality_of_life." + name + "." + key;
	}
}
