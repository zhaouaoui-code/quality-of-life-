package qualityoflife;

import java.util.function.Predicate;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import qualityoflife.apple.PurestIronApples;
import qualityoflife.coffee.Coffee;
import qualityoflife.colory.Colory;
import qualityoflife.corn.Corn;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.elemental.Elementals;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.goat.TameGoats;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.katana.Katanas;
import qualityoflife.katana.PurestIronBoots;
import qualityoflife.lightning.Lightning;
import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.sapling.Saplingers;
import qualityoflife.shroom.Shrooms;
import qualityoflife.shulker.ShulkerBullets;
import qualityoflife.villager.OldVillagerBucketItem;

public final class QualityOfLife implements ModInitializer {
	public static final String MOD_ID = "quality_of_life";
	private static final Identifier LAST = id("last");

	@Override
	public void onInitialize() {
		EnchantedIngredient.initialize();
		Coffee.initialize();
		Colory.initialize();
		Corn.initialize();
		Dynamite.initialize();
		Elementals.initialize();
		Ferrite.initialize();
		Lightning.initialize();
		Gremlins.initialize();
		Katanas.initialize();
		Metallurgy.initialize();
		Mushrooms.initialize();
		Obsidian.initialize();
		PurestIronApples.initialize();
		PurestIronBoots.initialize();
		Saplingers.initialize();
		Shrooms.initialize();
		ShulkerBullets.initialize();
		TameGoats.initialize();
		OldVillagerBucketItem.initialize();
	}

	/** Lets all other listeners go first, so that mods that protect land can refuse something before it happens. */
	public static <T> void registerLast(Event<T> event, T listener) {
		event.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		event.register(LAST, listener);
	}

	/**
	 * Between two throws the click would go to the other hand, raising a shield or placing a torch. Only the client refuses
	 * it, because it chooses the hand, and the server must not refuse what the client already did.
	 */
	public static void keepOtherHandDown(Predicate<ItemStack> isThrown) {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> waitsToThrow(isThrown, player, level, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> waitsToThrow(isThrown, player, level, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private static boolean waitsToThrow(Predicate<ItemStack> isThrown, Player player, Level level, InteractionHand hand) {
		ItemStack main = player.getMainHandItem();
		return level.isClientSide() && hand == InteractionHand.OFF_HAND && isThrown.test(main) && player.getCooldowns().isOnCooldown(main);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
