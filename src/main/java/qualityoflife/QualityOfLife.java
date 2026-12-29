package qualityoflife;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;

import qualityoflife.metallurgy.Metallurgy;

public final class QualityOfLife implements ModInitializer {
	public static final String MOD_ID = "quality_of_life";

	@Override
	public void onInitialize() {
		Metallurgy.initialize();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
