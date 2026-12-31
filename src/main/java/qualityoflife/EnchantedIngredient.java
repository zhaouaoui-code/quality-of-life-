package qualityoflife;

import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Something in a recipe that must have an enchantment, at any level and with any others. */
public record EnchantedIngredient(Holder<Item> item, Holder<Enchantment> enchantment) implements CustomIngredient {
	private static final Serializer SERIALIZER = new Serializer();

	static void initialize() {
		CustomIngredientSerializer.register(SERIALIZER);
	}

	@Override
	public boolean test(ItemStack stack) {
		return stack.is(this.item) && EnchantmentHelper.getItemEnchantmentLevel(this.enchantment, stack) > 0;
	}

	@Override
	public Stream<Holder<Item>> items() {
		return Stream.of(this.item);
	}

	@Override
	public boolean requiresTesting() {
		return true;
	}

	/** The recipe book shows it with the enchantment. */
	@Override
	public SlotDisplay display() {
		ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		enchantments.set(this.enchantment, 1);
		return new SlotDisplay.ItemStackSlotDisplay(new ItemStackTemplate(this.item, 1,
				DataComponentPatch.builder().set(DataComponents.ENCHANTMENTS, enchantments.toImmutable()).build()));
	}

	@Override
	public CustomIngredientSerializer<?> getSerializer() {
		return SERIALIZER;
	}

	private static final class Serializer implements CustomIngredientSerializer<EnchantedIngredient> {
		private static final MapCodec<EnchantedIngredient> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
				BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("item").forGetter(EnchantedIngredient::item),
				Enchantment.CODEC.fieldOf("enchantment").forGetter(EnchantedIngredient::enchantment)).apply(instance, EnchantedIngredient::new));
		private static final StreamCodec<RegistryFriendlyByteBuf, EnchantedIngredient> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.holderRegistry(Registries.ITEM), EnchantedIngredient::item,
				Enchantment.STREAM_CODEC, EnchantedIngredient::enchantment, EnchantedIngredient::new);

		@Override
		public Identifier getIdentifier() {
			return QualityOfLife.id("enchanted");
		}

		@Override
		public MapCodec<EnchantedIngredient> getCodec() {
			return CODEC;
		}

		@Override
		public StreamCodec<RegistryFriendlyByteBuf, EnchantedIngredient> getStreamCodec() {
			return STREAM_CODEC;
		}
	}
}
