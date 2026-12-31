package villagersandbuckets;

import java.util.Optional;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class VillagersAndBuckets implements ModInitializer {
	public static final String MOD_ID = "villagers_and_buckets";
	/** "Armors, Mushrooms, and Conveniences" had these buckets first. Worlds that were played with it may hold filled ones. */
	private static final String BIG_MOD = "quality_of_life";
	private static final ResourceKey<Item> OLD_BUCKET = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(BIG_MOD, "villager_bucket"));
	private static final Identifier LAST = id("last");

	@Override
	public void onInitialize() {
		VillagerBucketItem.initialize();
		// Its version says everything. Its item doesn't, because the big mod may come before or after this one.
		Optional<Version> bigMod = FabricLoader.getInstance().getModContainer(BIG_MOD).map(mod -> mod.getMetadata().getVersion());

		if (bigMod.filter(VillagersAndBuckets::carriesVillagers).isPresent()) {
			// Then the big mod picks villagers up, and doing it here as well would only get in its way.
			return;
		}

		if (bigMod.isPresent()) {
			// It still has the item, so there can't be another one behind the same id.
			ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(VillagersAndBuckets::takeOverOldBuckets));
		} else {
			BuiltInRegistries.ITEM.addAlias(OLD_BUCKET.identifier(), id("villager_bucket"));
		}

		registerLast(UseEntityCallback.EVENT, (player, level, hand, entity, hit) ->
				ButtonPress.isUsedUp(level) ? InteractionResult.FAIL : VillagerBucketItem.pickUp(player, level, hand, entity));
		registerLast(UseBlockCallback.EVENT, (player, level, hand, hit) -> refuseIfUsedUp(level));
		registerLast(UseItemCallback.EVENT, (player, level, hand) -> refuseIfUsedUp(level));
	}

	/** The big mod left this to the small one in version 1.7.2. Since then it only puts down the villagers that are still in its buckets. */
	public static boolean carriesVillagers(Version bigMod) {
		try {
			return bigMod.compareTo(Version.parse("1.7.2")) < 0;
		} catch (VersionParsingException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Turns the buckets of the big mod into those of this one as soon as somebody holds them, so that the villager comes out with the same care. */
	private static void takeOverOldBuckets(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);

			if (stack.is(OLD_BUCKET)) {
				player.setItemInHand(hand, stack.transmuteCopy(VillagerBucketItem.VILLAGER_BUCKET));
			}
		}
	}

	private static InteractionResult refuseIfUsedUp(Level level) {
		return ButtonPress.isUsedUp(level) ? InteractionResult.FAIL : InteractionResult.PASS;
	}

	/** Lets all other listeners go first, so that mods that protect land can refuse something before it happens. */
	private static <T> void registerLast(Event<T> event, T listener) {
		event.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		event.register(LAST, listener);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
