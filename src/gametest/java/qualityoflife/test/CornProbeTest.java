package qualityoflife.test;

import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Writes down what this version of the game has, for the corn maze. */
public class CornProbeTest {
	private static <T> void printTag(ServerLevel level, ResourceKey<Registry<T>> registry, String name) {
		List<String> names = level.registryAccess().lookupOrThrow(registry).get(TagKey.create(registry, Identifier.withDefaultNamespace(name))).stream()
				.flatMap(tag -> tag.stream().map(Holder::getRegisteredName)).map(entry -> entry.replace("minecraft:", "")).toList();

		for (int i = 0; i < names.size(); i += 40) {
			System.out.println("PROBE tag " + name + " (" + names.size() + "): " + String.join(" ", names.subList(i, Math.min(names.size(), i + 40))));
		}
	}

	@GameTest
	public void printsWhatThereIs(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().forEach(set -> {
			String placement = set.value().placement() instanceof RandomSpreadStructurePlacement random ? "spacing " + random.spacing() + " separation " + random.separation() + " " + random.spreadType() : set.value().placement().getClass().getSimpleName();
			System.out.println("PROBE set " + set.getRegisteredName() + ": " + placement + " " + set.value().structures().stream().map(entry -> entry.structure().getRegisteredName() + " x" + entry.weight() + " " + entry.structure().value().step()).toList());
		});
		Stream.of("has_structure/village_plains", "has_structure/village_taiga", "has_structure/village_snowy", "has_structure/abandoned_camp", "is_forest", "is_taiga", "is_overworld").forEach(name -> printTag(level, Registries.BIOME, name));
		Stream.of("blocks_motion", "blocks_motion_no_leaves", "blocks_motion_in_heightmap", "blocks_motion_in_heightmap_no_leaves", "blocks_fluid_flow", "washed_away_by_fluids", "causes_suffocation", "supports_vegetation", "supports_crops",
				"maintains_farmland", "crops", "bee_growables", "sword_efficient", "mineable/hoe", "replaceable_by_trees", "replaceable_by_mushrooms", "parrots_spawnable_on", "animals_spawnable_on", "features_cannot_replace", "dirt", "substrate_overworld", "air", "enchantment_power_transmitter").forEach(name -> printTag(level, Registries.BLOCK, name));
		helper.succeed();
	}
}
