package qualityoflife.client.lightning;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperUnbakedItemModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.lightning.ChargedWeapons;

/**
 * Lets lightning crawl over a charged weapon. The item models are wrapped while they load instead of being
 * replaced, so weapons keep the look that a resource pack or another mod gives them.
 */
public final class ChargedWeaponModels {
	private static final List<String> METALS = List.of("copper", "iron", "golden", "netherite");

	private ChargedWeaponModels() {
	}

	public static void initialize() {
		Map<Identifier, Overlay> weapons = new HashMap<>();

		for (String metal : METALS) {
			weapons.put(Identifier.withDefaultNamespace(metal + "_sword"), new Overlay(arcs("sword"), arcs("sword")));
			weapons.put(Identifier.withDefaultNamespace(metal + "_axe"), new Overlay(arcs("axe"), arcs("axe")));
			weapons.put(Identifier.withDefaultNamespace(metal + "_spear"), new Overlay(arcs("spear"), arcs("spear_in_hand")));
		}

		weapons.put(QualityOfLife.id("thors_hammer"), new Overlay(arcs("hammer"), arcs("hammer_3d"), true));

		ModelLoadingPlugin.register(context -> context.modifyItemModelOnLoad().register(ModelModifier.WRAP_PHASE, (item, loaded) -> {
			Overlay overlay = weapons.get(loaded.itemId());
			return overlay == null ? item : new ClientItem(new Unbaked(item.model(), overlay), item.properties(), item.registrySwapper());
		}));
	}

	private static ItemModel.Unbaked arcs(String shape) {
		return new CuboidItemModelWrapper.Unbaked(QualityOfLife.id("item/lightning/" + shape), Optional.empty(), List.of());
	}

	/**
	 * Spears have a small picture for slots, and a long one for hands.
	 *
	 * @param solid whether only slots show the flat picture, because everywhere else the weapon is a model with depth
	 */
	private record Overlay(ItemModel.Unbaked flat, ItemModel.Unbaked inHand, boolean solid) {
		Overlay(ItemModel.Unbaked flat, ItemModel.Unbaked inHand) {
			this(flat, inHand, false);
		}
	}

	private static class Unbaked extends WrapperUnbakedItemModel {
		private final Overlay overlay;

		Unbaked(ItemModel.Unbaked weapon, Overlay overlay) {
			super(weapon);
			this.overlay = overlay;
		}

		@Override
		public void resolveDependencies(ResolvableModel.Resolver resolver) {
			super.resolveDependencies(resolver);
			this.overlay.flat.resolveDependencies(resolver);
			this.overlay.inHand.resolveDependencies(resolver);
		}

		@Override
		public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
			return new Baked(super.bake(context, transformation), this.overlay.flat.bake(context, transformation), this.overlay.inHand.bake(context, transformation), this.overlay.solid);
		}
	}

	private record Baked(ItemModel weapon, ItemModel flat, ItemModel inHand, boolean solid) implements ItemModel {
		@Override
		public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext display,
				@Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
			this.weapon.update(state, stack, resolver, display, level, owner, seed);

			if (ChargedWeapons.chargeOf(stack) != null) {
				// Without the stack: if the weapon shimmers, that belongs on the metal, not on the lightning.
				this.arcs(display).update(state, ItemStack.EMPTY, resolver, display, level, owner, seed);
				// A slot only draws a picture again if it knows that it moves.
				state.setAnimated();
			}
		}

		/** The same choice as in the item models of the vanilla spears. */
		private ItemModel arcs(ItemDisplayContext display) {
			return switch (display) {
				case GUI -> this.flat;
				case GROUND, FIXED, ON_SHELF -> this.solid ? this.inHand : this.flat;
				default -> this.inHand;
			};
		}
	}
}
