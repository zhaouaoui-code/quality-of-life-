package qualityoflife.client.coffee;

import com.mojang.serialization.Codec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.PanMetal;

/** For the item model of the pan: what lies in one of its nine places. */
public record PanPlace(int place) implements SelectItemModelProperty<Metal> {
	static final Type<PanPlace, Metal> TYPE = Type.create(ExtraCodecs.intRange(0, PanBlockEntity.PLACES - 1).fieldOf("place").xmap(PanPlace::new, PanPlace::place), Metal.CODEC);

	@Override
	public @Nullable Metal get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed, ItemDisplayContext context) {
		PanMetal metal = stack.get(Coffee.PAN_METAL);
		return metal == null ? null : metal.shown(this.place);
	}

	@Override
	public Codec<Metal> valueCodec() {
		return Metal.CODEC;
	}

	@Override
	public Type<PanPlace, Metal> type() {
		return TYPE;
	}
}
