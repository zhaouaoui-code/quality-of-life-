package qualityoflife;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;

import qualityoflife.gremlin.Gremlins;
import qualityoflife.lightning.Lightning;
import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.sapling.Saplingers;
import qualityoflife.villager.VillagerBucketItem;

public final class QualityOfLife implements ModInitializer {
	public static final String MOD_ID = "quality_of_life";
	private static final Identifier LAST = id("last");

	@Override
	public void onInitialize() {
		Lightning.initialize();
		Gremlins.initialize();
		Metallurgy.initialize();
		Mushrooms.initialize();
		Obsidian.initialize();
		Saplingers.initialize();
		VillagerBucketItem.initialize();
	}

	/** Lets all other listeners go first, so that mods that protect land can refuse something before it happens. */
	public static <T> void registerLast(Event<T> event, T listener) {
		event.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		event.register(LAST, listener);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
