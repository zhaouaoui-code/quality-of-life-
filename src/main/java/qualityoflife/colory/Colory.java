package qualityoflife.colory;

import java.util.Map;
import java.util.Optional;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import qualityoflife.QualityOfLife;
import qualityoflife.building.TeleportCommand;

/** A colony for ore: a small dome in the wall of a large cave, with an ore jock and three gremlins inside. */
public final class Colory {
	static final String NAME = "colory";
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id(NAME));
	static final StructureType<ColoryStructure> TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, QualityOfLife.id(NAME), () -> ColoryStructure.CODEC);
	static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, QualityOfLife.id(NAME), (StructurePieceType.ContextlessType) ColoryPiece::new);

	/** Only this knows where strongholds are. Both are weak, so that closed worlds are forgotten. */
	private static final Map<RandomState, ChunkGeneratorStructureState> STATES = new MapMaker().weakKeys().weakValues().makeMap();

	private Colory() {
	}

	public static void initialize() {
		TeleportCommand.register(NAME, ColoryArrival::arrive);
		ServerLevelEvents.LOAD.register((server, level) -> STATES.put(level.getChunkSource().randomState(), level.getChunkSource().getGeneratorState()));
	}

	static Optional<ChunkGeneratorStructureState> stateOf(RandomState random) {
		return Optional.ofNullable(STATES.get(random));
	}

	/** Nobody new appears in there, neither before nor after somebody opened it. */
	public static boolean isInside(ServerLevel level, BlockPos pos) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(KEY)
				.map(colory -> level.structureManager().getStructureWithPieceAt(pos.getX(), pos.getY(), pos.getZ(), colory.value()).isValid()).orElse(false);
	}
}
