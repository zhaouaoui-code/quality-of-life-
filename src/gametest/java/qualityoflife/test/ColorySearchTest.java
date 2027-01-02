package qualityoflife.test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import qualityoflife.colory.ColoryPiece;
import qualityoflife.mixin.StructurePalettesAccessor;

/** How a place for a Colory is looked for, in worlds that nobody has built yet. */
public class ColorySearchTest {
	/** At so many of 100 places there is one at least. In amplified worlds there are always fewer. */
	private static final Map<ResourceKey<NoiseGeneratorSettings>, Integer> LEAST = Map.of(NoiseGeneratorSettings.OVERWORLD, 42, NoiseGeneratorSettings.LARGE_BIOMES, 42, NoiseGeneratorSettings.AMPLIFIED, 15);

	/** The command works out several places at the same time, and then many of them ask the same templates. */
	@GameTest
	public void templatesAnswerManyAtOnce(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CompoundTag saved = level.getStructureTemplateManager().getOrCreate(Identifier.withDefaultNamespace("village/plains/houses/plains_temple_3")).save(new CompoundTag());
		List<Block> blocks = BuiltInRegistries.BLOCK.stream().toList();

		for (int i = 0; i < 40; i++) {
			StructureTemplate template = new StructureTemplate();
			template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK), saved);
			StructureTemplate.Palette palette = ((StructurePalettesAccessor) template).qualityOfLife$getPalettes().getFirst();
			int found = blocks.parallelStream().mapToInt(block -> palette.blocks(block).size()).sum();
			helper.assertTrue(found == palette.blocks().size() && found > 0, "Of " + palette.blocks().size() + " blocks " + found + " were found");
		}

		helper.succeed();
	}

	/** Worlds can be higher or lower, or look quite different, and the game asks for Colories in all of them. */
	@GameTest(maxTicks = 200)
	public void looksForThemInAllKindsOfWorlds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BiomeSource biomes = Structures.World.overworld(level, 3L).generator().getBiomeSource();
		Map<String, String> found = new TreeMap<>();

		for (ResourceKey<NoiseGeneratorSettings> key : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES, NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS)) {
			Structures.World world = Structures.World.of(level, key, biomes, 3L);
			NoiseSettings noise = ((NoiseBasedChunkGenerator) world.generator()).generatorSettings().value().noiseSettings();

			for (LevelHeightAccessor height : List.of(LevelHeightAccessor.create(noise.minY(), noise.height()), LevelHeightAccessor.create(0, 48))) {
				int least = height.getHeight() == noise.height() ? LEAST.getOrDefault(key, 0) : 0;
				Colories.Found colories = Colories.in(new Structures.World(level, world.generator(), world.random(), world.seed(), height).forgetful(), least > 0 ? 5 : 1);
				found.put(key.identifier().getPath() + " up to " + height.getMaxY(), colories.starts().size() + " at " + colories.asked() + " places");
				helper.assertTrue(colories.starts().size() >= least, "Only " + colories.starts().size() + " at " + colories.asked() + " places in " + key.identifier());
				helper.assertTrue(colories.starts().stream().map(start -> ColoryPiece.of(start).getBoundingBox()).noneMatch(box -> height.isOutsideBuildHeight(box.minY()) || height.isOutsideBuildHeight(box.maxY())), "One is partly outside of " + key.identifier() + " up to " + height.getMaxY());
			}
		}

		System.out.println("PLAYTHROUGH measured: in each kind of world there are Colories " + found);
		helper.succeed();
	}
}
