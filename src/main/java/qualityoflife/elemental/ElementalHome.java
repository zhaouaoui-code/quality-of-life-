package qualityoflife.elemental;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.QualityOfLife;

/** The only places where grazes and waves appear by themselves, as guardians do in ocean monuments and blazes in fortresses. */
public enum ElementalHome {
	/** All monsters of its forest together have about 515 here. */
	MANSION("grazes_live_in", Elementals.GRAZE, 300, UniformInt.of(1, 2), 1),
	/** Guardians have 1 there, too. They get five times as much, so that guardian farms still work well. */
	MONUMENT("waves_live_in", Elementals.WAVE, 1, UniformInt.of(1, 1), 5);

	public final TagKey<Structure> structures;
	public final EntityType<?> inhabitant;
	private final Weighted<SpawnerData> spawner;
	private final int othersTimes;

	ElementalHome(String tag, EntityType<?> inhabitant, int weight, IntProvider count, int othersTimes) {
		this.structures = TagKey.create(Registries.STRUCTURE, QualityOfLife.id(tag));
		this.inhabitant = inhabitant;
		this.spawner = new Weighted<>(new SpawnerData(inhabitant, count), weight);
		this.othersTimes = othersTimes;
	}

	/** The monsters that can appear here, together with ours if this is one of their homes. */
	public static WeightedList<SpawnerData> addTo(WeightedList<SpawnerData> monsters, StructureManager structures, BlockPos pos) {
		if (structures.getAllStructuresAt(pos).isEmpty()) {
			return monsters;
		}

		for (ElementalHome home : values()) {
			if (home.contains(structures, pos)) {
				WeightedList.Builder<SpawnerData> all = WeightedList.builder();
				monsters.unwrap().forEach(monster -> all.add(monster.value(), monster.weight() * home.othersTimes));
				all.add(home.spawner.value(), home.spawner.weight());
				return all.build();
			}
		}

		return monsters;
	}

	/** Whether this place is anywhere in the box around such a structure. That includes a bit of the ground beside its walls. */
	public boolean contains(StructureManager structures, BlockPos pos) {
		Optional<HolderSet.Named<Structure>> homes = structures.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(this.structures);
		return homes.isPresent() && structures.getStructureAt(pos, homes.get()).isValid();
	}
}
