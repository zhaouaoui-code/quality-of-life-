package qualityoflife.coffee;

import java.util.Locale;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import qualityoflife.katana.Katanas;

/** What someone can find with a pan, in the order in which it is shown. */
public enum Metal implements StringRepresentable {
	GOLD_INGOT(Items.GOLD_INGOT),
	IRON_INGOT(Items.IRON_INGOT),
	GOLD_NUGGET(Items.GOLD_NUGGET),
	IRON_NUGGET(Items.IRON_NUGGET),
	FERRITE_DUST(Katanas.FERRITE_DUST);

	public static final Codec<Metal> CODEC = StringRepresentable.fromEnum(Metal::values);

	public final Item item;

	Metal(Item item) {
		this.item = item;
	}

	boolean isIngot() {
		return this == GOLD_INGOT || this == IRON_INGOT;
	}

	@Override
	public String getSerializedName() {
		return name().toLowerCase(Locale.ROOT);
	}
}
