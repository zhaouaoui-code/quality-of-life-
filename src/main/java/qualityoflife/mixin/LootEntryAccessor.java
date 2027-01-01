package qualityoflife.mixin;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LootPoolEntryContainer.class)
public interface LootEntryAccessor {
	@Accessor("condition")
	Optional<Holder<LootItemCondition>> qualityOfLife$getCondition();

	@Accessor("modifier")
	Optional<Holder<LootItemFunction>> qualityOfLife$getModifier();
}
