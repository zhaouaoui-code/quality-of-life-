package qualityoflife.corn;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

/** Asks in the same chunks as another structure set, such as the villages, also if a data pack has changed how far those are apart. */
public class VillagePlacement extends RandomSpreadStructurePlacement {
	/** The game wants the one of the class that this is made of. */
	static final MapCodec<RandomSpreadStructurePlacement> CODEC = StructureSet.CODEC.fieldOf("beside").xmap(VillagePlacement::new, placement -> ((VillagePlacement) placement).other);

	private final Holder<StructureSet> other;

	/** The other set may not be there yet. So its numbers are only looked up when somebody asks. */
	public VillagePlacement(Holder<StructureSet> other) {
		super(2, 1, RandomSpreadType.LINEAR, 0);
		this.other = other;
	}

	@Override
	public int spacing() {
		return other.value().placement() instanceof RandomSpreadStructurePlacement placement ? placement.spacing() : super.spacing();
	}

	@Override
	public int separation() {
		return other.value().placement() instanceof RandomSpreadStructurePlacement placement ? placement.separation() : super.separation();
	}

	@Override
	public ChunkPos getPotentialStructureChunk(long seed, int x, int z) {
		return other.value().placement() instanceof RandomSpreadStructurePlacement placement ? placement.getPotentialStructureChunk(seed, x, z) : super.getPotentialStructureChunk(seed, x, z);
	}

	@Override
	public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
		return other.value().placement().isStructureChunk(state, x, z);
	}

	@Override
	public boolean applyAdditionalChunkRestrictions(int x, int z, long seed) {
		return other.value().placement().applyAdditionalChunkRestrictions(x, z, seed);
	}

	@Override
	public MapCodec<RandomSpreadStructurePlacement> codec() {
		return CODEC;
	}
}
