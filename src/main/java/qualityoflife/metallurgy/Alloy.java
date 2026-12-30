package qualityoflife.metallurgy;

import java.util.function.Consumer;

import com.mojang.serialization.Codec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
	SWIFT("swift") {
		private static final AttributeModifier BONUS = new AttributeModifier(QualityOfLife.id("alloy/swift"), 0.10,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

		@Override
		protected void apply(LivingEntity wearer, boolean active) {
			setModifier(wearer, Attributes.MOVEMENT_SPEED, BONUS, active);
		}
	},
	FIREPROOF("fireproof") {
		@Override
		protected void apply(LivingEntity wearer, boolean active) {
			if (active) {
				keepEffect(wearer, MobEffects.FIRE_RESISTANCE);
			}
		}
	},
	LEAPING("leaping") {
		// Jump Boost alone reaches 1.84 blocks. This makes it 2.1, just enough to land on something two blocks high.
		private static final AttributeModifier BONUS = new AttributeModifier(QualityOfLife.id("alloy/leaping"), 0.04,
				AttributeModifier.Operation.ADD_VALUE);

		@Override
		protected void apply(LivingEntity wearer, boolean active) {
			if (active) {
				keepEffect(wearer, MobEffects.JUMP_BOOST);
			}

			setModifier(wearer, Attributes.JUMP_STRENGTH, BONUS, active);
		}
	},
	AETHER("aether") {
		// Two and a half extra hearts.
		private static final AttributeModifier BONUS = new AttributeModifier(QualityOfLife.id("alloy/aether"), 5.0,
				AttributeModifier.Operation.ADD_VALUE);

		@Override
		protected void apply(LivingEntity wearer, boolean active) {
			// Saved with the player, because without it the extra hearts would be cut off when the player is loaded.
			setModifier(wearer, Attributes.MAX_HEALTH, BONUS, active, true);

			// The extra hearts go away with the armor.
			if (!active && wearer.getHealth() > wearer.getMaxHealth()) {
				wearer.setHealth(wearer.getMaxHealth());
			}
		}
	},
	SEA("sea") {
		// Walking underwater is as fast as on land, which also makes swimming faster.
		private static final AttributeModifier WATER_SPEED = new AttributeModifier(QualityOfLife.id("alloy/sea"), 1.0,
				AttributeModifier.Operation.ADD_VALUE);
		// Four times the usual sinking speed.
		private static final AttributeModifier SINKING = new AttributeModifier(QualityOfLife.id("alloy/sea_sinking"), 3.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

		private static final AttributeModifier GOLDFISH_SPEED = new AttributeModifier(QualityOfLife.id("alloy/sea_goldfish"), 0.5,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

		@Override
		protected void apply(LivingEntity wearer, boolean active) {
			if (active) {
				keepEffect(wearer, MobEffects.WATER_BREATHING);
			}

			setModifier(wearer, Attributes.WATER_MOVEMENT_EFFICIENCY, WATER_SPEED, active);
			setModifier(wearer, Attributes.GRAVITY, SINKING, active && isSinking(wearer));
			setModifier(wearer, Attributes.MOVEMENT_SPEED, GOLDFISH_SPEED,
					active && wearer.isInWater() && wearer.hasEffect(Metallurgy.GOLDFISH_SPEED));
		}

		// Holding jump swims up at the normal speed.
		private static boolean isSinking(LivingEntity wearer) {
			if (!wearer.isInWater() || wearer.isPassenger()) {
				return false;
			}

			return !(wearer instanceof ServerPlayer player) || !player.getLastClientInput().jump() && !player.getAbilities().flying;
		}
	};

	public static final Codec<Alloy> CODEC = StringRepresentable.fromEnum(Alloy::values);

	private static final int EFFECT_DURATION = 40;
	private static final int EFFECT_REFRESH_AT = 20;
	private static final EquipmentSlot[] OTHER_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private final String name;

	Alloy(String name) {
		this.name = name;
	}

	/** Gives or ends the property. Called every tick. */
	protected abstract void apply(LivingEntity wearer, boolean active);

	public void update(LivingEntity wearer) {
		apply(wearer, isActive(wearer));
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

	/** Gives a short effect that is renewed before it ends, so it never replaces a longer potion. */
	private static void keepEffect(LivingEntity wearer, Holder<MobEffect> effect) {
		MobEffectInstance current = wearer.getEffect(effect);

		if (current == null || current.endsWithin(EFFECT_REFRESH_AT)) {
			wearer.addEffect(new MobEffectInstance(effect, EFFECT_DURATION, 0, true, false, true));
		}
	}

	private static void setModifier(LivingEntity wearer, Holder<Attribute> attribute, AttributeModifier modifier, boolean active) {
		setModifier(wearer, attribute, modifier, active, false);
	}

	private static void setModifier(LivingEntity wearer, Holder<Attribute> attribute, AttributeModifier modifier, boolean active, boolean saved) {
		AttributeInstance instance = wearer.getAttribute(attribute);

		if (instance == null || active == instance.hasModifier(modifier.id())) {
			return;
		}

		if (!active) {
			instance.removeModifier(modifier.id());
		} else if (saved) {
			instance.addPermanentModifier(modifier);
		} else {
			instance.addTransientModifier(modifier);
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
		lines.accept(Component.translatable("alloy.quality_of_life." + this.name + ".effect").withStyle(ChatFormatting.BLUE));
		lines.accept(Component.translatable("alloy.quality_of_life.condition").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
