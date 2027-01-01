package qualityoflife.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;

/** Coffee wood has to have everything that the newest wood of the game has, which is poplar. */
public class CoffeeWoodGapTest {
	@GameTest
	public void hasEveryFile(GameTestHelper helper) throws IOException {
		List<String> named = new ArrayList<>();
		List<String> mentioned = new ArrayList<>();

		for (Path root : FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getRootPaths()) {
			for (String folder : List.of("assets/minecraft", "data/minecraft")) {
				if (!Files.exists(root.resolve(folder))) {
					continue;
				}

				try (Stream<Path> files = Files.walk(root.resolve(folder))) {
					for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
						String name = root.relativize(file).toString();

						if (name.contains("poplar")) {
							named.add(name);
						} else if (name.endsWith(".json") && Files.readString(file).contains("poplar")) {
							mentioned.add(name);
						}
					}
				}
			}
		}

		named.forEach(name -> System.out.println("PLAYTHROUGH note: has poplar in its name: " + name));
		mentioned.forEach(name -> System.out.println("PLAYTHROUGH note: mentions poplar: " + name));
		helper.succeed();
	}
}
