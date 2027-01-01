package qualityoflife.apple;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.AlternativesEntry;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.entries.EntryGroup;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.SequentialEntry;
import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.mixin.LootChildrenAccessor;
import qualityoflife.mixin.LootEntryAccessor;
import qualityoflife.mixin.LootItemAccessor;
import qualityoflife.mixin.LootWeightAccessor;
import qualityoflife.mixin.StructurePalettesAccessor;

/**
 * Wherever loot has golden apples, it has purest iron ones too, just as many and just as often. They come on top of everything else:
 * each pool with golden apples gets another one beside it, which gives nothing where the first one gives anything else. So data packs
 * that change how many golden apples there are change these as well.
 */
final class AppleLoot {
	private AppleLoot() {
	}

	static void initialize() {
		QualityOfLife.registerLast(LootTableEvents.MODIFY, (key, table, source, registries) -> {
			// Or a mod whose golden apples can be put down like blocks would give a purest iron one for each that is picked up again.
			if (key.identifier().getPath().startsWith("blocks/")) {
				return;
			}

			List<LootPool.Builder> more = new ArrayList<>();
			table.modifyPools(builder -> {
				LootPool pool = builder.build();

				if (pool.entries.stream().anyMatch(AppleLoot::hasGoldenApple)) {
					more.add(counterpart(pool));
				}
			});
			more.forEach(table::withPool);
		});
	}

	private static boolean hasGoldenApple(LootPoolEntryContainer entry) {
		return entry instanceof CompositeEntryBase ? children(entry).stream().anyMatch(AppleLoot::hasGoldenApple) : purestIronApple(entry) != null;
	}

	private static LootPool.Builder counterpart(LootPool pool) {
		LootPool.Builder builder = LootPool.lootPool().setRolls(pool.rolls).setBonusRolls(pool.bonusRolls);
		pool.condition.ifPresent(builder::when);
		pool.modifier.ifPresent(builder::apply);
		pool.entries.forEach(entry -> builder.add(counterpart(entry)));
		return builder;
	}

	/** Comes as often as the other one. */
	private static LootPoolEntryContainer counterpart(LootPoolEntryContainer entry) {
		Optional<Holder<LootItemCondition>> condition = ((LootEntryAccessor) entry).qualityOfLife$getCondition();
		Optional<Holder<LootItemFunction>> modifier = ((LootEntryAccessor) entry).qualityOfLife$getModifier();

		if (entry instanceof CompositeEntryBase) {
			List<LootPoolEntryContainer> children = children(entry).stream().map(AppleLoot::counterpart).toList();
			return switch (entry) {
				case AlternativesEntry ignored -> new AlternativesEntry(children, condition, modifier);
				case SequentialEntry ignored -> new SequentialEntry(children, condition, modifier);
				default -> new EntryGroup(children, condition, modifier);
			};
		}

		Item apple = purestIronApple(entry);
		UniformContainerBase.Builder<?> builder = apple == null ? EmptyLootItem.emptyItem() : LootItem.lootTableItem(apple);
		condition.ifPresent(builder::when);

		if (apple != null) {
			modifier.ifPresent(builder::apply);
		}

		if (entry instanceof UniformContainerBase) {
			builder.setWeight(((LootWeightAccessor) entry).qualityOfLife$getWeight()).setQuality(((LootWeightAccessor) entry).qualityOfLife$getQuality());
		}

		return builder.build();
	}

	private static List<LootPoolEntryContainer> children(LootPoolEntryContainer entry) {
		return ((LootChildrenAccessor) entry).qualityOfLife$getChildren();
	}

	/** Beside each golden apple comes one of ours, if there is an empty place. */
	static void addToChests(StructureTemplate structure) {
		for (StructureTemplate.Palette palette : ((StructurePalettesAccessor) structure).qualityOfLife$getPalettes()) {
			for (StructureTemplate.StructureBlockInfo block : palette.blocks()) {
				if (block.nbt() != null && block.nbt().contains("Items")) {
					addToChest(block.state(), block.nbt().getListOrEmpty("Items"));
				}
			}
		}
	}

	private static void addToChest(BlockState state, ListTag items) {
		for (CompoundTag golden : items.compoundStream().toList()) {
			PurestIronApples.COUNTERPARTS.forEach((apple, ours) -> {
				if (golden.getStringOr("id", "").equals(nameOf(apple)) && state.getBlock() instanceof EntityBlock block
						&& block.newBlockEntity(BlockPos.ZERO, state) instanceof Container container) {
					Set<Integer> taken = items.compoundStream().map(AppleLoot::slotOf).collect(Collectors.toSet());
					int size = container.getContainerSize();
					IntStream.range(1, size).map(i -> (slotOf(golden) + i) % size)
							.filter(slot -> !taken.contains(slot) && container.canPlaceItem(slot, new ItemStack(ours))).findFirst().ifPresent(slot -> {
								CompoundTag added = golden.copy();
								added.putString("id", nameOf(ours));
								added.putByte("Slot", (byte) slot);
								items.add(added);
							});
				}
			});
		}
	}

	private static String nameOf(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	private static int slotOf(CompoundTag stack) {
		return stack.getByteOr("Slot", (byte) 0);
	}

	private static @Nullable Item purestIronApple(LootPoolEntryContainer entry) {
		return entry instanceof LootItem ? PurestIronApples.COUNTERPARTS.get(((LootItemAccessor) entry).qualityOfLife$getItem().value()) : null;
	}
}
