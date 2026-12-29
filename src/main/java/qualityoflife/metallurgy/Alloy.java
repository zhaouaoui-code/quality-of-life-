package qualityoflife.metallurgy;

import java.util.function.Consumer;

import com.mojang.serialization.Codec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipProvider;

import qualityoflife.QualityOfLife;

/** A property that crafting an alloy onto armor gives it. */
public enum Alloy implements StringRepresentable, TooltipProvider {
	SWIFT("swift", Attributes.MOVEMENT_SPEED, 0.10);

	public static final Codec<Alloy> CODEC = StringRepresentable.fromEnum(Alloy::values);

	private static final EquipmentSlot[] OTHER_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private final String name;
	private final Holder<Attribute> attribute;
	private final AttributeModifier modifier;

	Alloy(String name, Holder<Attribute> attribute, double bonus) {
		this.name = name;
		this.attribute = attribute;
		this.modifier = new AttributeModifier(QualityOfLife.id("alloy/" + name), bonus,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	/** Active with the alloy on the chestplate, or on any two other armor pieces. */
	public boolean isActive(LivingEntity wearer) {
		if (isOn(wearer, EquipmentSlot.CHEST)) {
			return true;
		}

		int pieces = 0;

		for (EquipmentSlot slot : OTHER_SLOTS) {
			if (isOn(wearer, slot)) {
				pieces++;
			}
		}

		return pieces >= 2;
	}

	/** Adds or removes the bonus to match what the wearer has on. */
	public void update(LivingEntity wearer) {
		AttributeInstance instance = wearer.getAttribute(this.attribute);

		if (instance == null) {
			return;
		}

		boolean active = isActive(wearer);

		if (active != instance.hasModifier(this.modifier.id())) {
			if (active) {
				instance.addTransientModifier(this.modifier);
			} else {
				instance.removeModifier(this.modifier.id());
			}
		}
	}

	private boolean isOn(LivingEntity wearer, EquipmentSlot slot) {
		return wearer.getItemBySlot(slot).get(Metallurgy.ALLOY) == this;
	}

	/** Turns "Iron Chestplate" into "Swift Iron Chestplate". */
	public Component nameArmor(Component armor) {
		return Component.translatable("alloy.quality_of_life." + this.name + ".armor", armor);
	}

	@Override
	public void addToTooltip(Item.TooltipContext context, Consumer<Component> lines, TooltipFlag flag, DataComponentGetter components) {
		lines.accept(Component.translatable("alloy.quality_of_life." + this.name + ".effect").withStyle(ChatFormatting.AQUA));
		lines.accept(Component.translatable("alloy.quality_of_life.condition").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
