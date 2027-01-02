package oldworld;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.item.equipment.trim.TrimPatterns;

/** The items of the mod, in all the ways in which a player may have them. */
final class Goods {
	static final String MOD = "quality_of_life";
	static final List<String> ALLOYS = List.of("swift", "fireproof", "leaping", "aether", "sea");
	static final List<String> ARMOR = List.of("helmet", "chestplate", "leggings", "boots");

	/** Among the ids, although no registry knows them. */
	static final String ATTACHMENTS = "attachments that are saved";

	/** Those that only differ in what is saved with them. */
	private static final List<String> SPECIAL = List.of(
			"{id:'quality_of_life:thors_hammer',components:{'quality_of_life:lightning_charge':{left:1200,full:2400}}}",
			"{id:'quality_of_life:thors_hammer',components:{'quality_of_life:lightning_charge':{left:3,full:600},'minecraft:damage':20}}",
			"{id:'quality_of_life:battery',components:{'quality_of_life:battery_charge':1}}",
			"{id:'quality_of_life:battery',components:{'quality_of_life:battery_charge':168000}}",
			"{id:'quality_of_life:battery',count:3,components:{'quality_of_life:battery_charge':336000}}",
			"{id:'quality_of_life:shuriken_pouch',components:{'quality_of_life:shuriken':1}}",
			"{id:'quality_of_life:shuriken_pouch',components:{'quality_of_life:shuriken':9,'minecraft:damage':4}}",
			"{id:'quality_of_life:shuriken_pouch',components:{'quality_of_life:shuriken':16,'minecraft:custom_name':'Sixteen'}}",
			"{id:'quality_of_life:villager_bucket',components:{'minecraft:custom_data':{VillagerData:{type:'minecraft:plains',profession:'minecraft:cleric',level:3},Xp:70,Health:13.0f,CustomName:'Bob'}}}",
			"{id:'minecraft:bundle',components:{'minecraft:bundle_contents':[{id:'quality_of_life:obsidian_shuriken',count:7},{id:'quality_of_life:sulfur_powder',count:5}]}}",
			"{id:'minecraft:shulker_box',components:{'minecraft:container':[{slot:0,item:{id:'quality_of_life:thors_hammer'}},{slot:3,item:{id:'quality_of_life:dynamite',count:16}}]}}",
			"{id:'minecraft:iron_sword',components:{'minecraft:custom_name':'Not of the mod'}}");
	/** The same for what only the new version has. */
	private static final List<String> NEW_SPECIAL = List.of(
			"{id:'quality_of_life:pan',components:{'quality_of_life:pan_metal':{gold_ingot:1,gold_nugget:12}}}",
			"{id:'quality_of_life:pan',components:{'quality_of_life:pan_metal':{iron_ingot:2,iron_nugget:64,ferrite_dust:31}}}",
			"{id:'minecraft:bundle',components:{'minecraft:bundle_contents':[{id:'quality_of_life:coffee_berries',count:7},{id:'quality_of_life:corn',count:5}]}}");

	private Goods() {
	}

	static boolean isOurs(Identifier id) {
		return id.getNamespace().equals(MOD) || id.getNamespace().equals("villagers_and_buckets");
	}

	/** All of them, each only once. */
	static List<ItemStack> all(MinecraftServer server, Predicate<Identifier> isWanted) {
		RegistryAccess registries = server.registryAccess();
		List<ItemStack> all = new ArrayList<>();
		Set<String> seen = new HashSet<>();

		for (Identifier id : BuiltInRegistries.ITEM.keySet().stream().sorted().filter(isWanted).toList()) {
			add(all, seen, registries, variants(registries, BuiltInRegistries.ITEM.getValue(id)));
		}

		CreativeModeTab.ItemDisplayParameters parameters = new CreativeModeTab.ItemDisplayParameters(server.getWorldData().enabledFeatures(), true, registries);

		for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
			if (isOurs(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab))) {
				tab.buildContents(parameters);
				add(all, seen, registries, List.copyOf(tab.getDisplayItems()));
			}
		}

		ContextMap context = SlotDisplayContext.fromLevel(server.overworld());

		for (RecipeHolder<?> recipe : server.getRecipeManager().getRecipes()) {
			if (isWanted.test(recipe.id().identifier())) {
				for (RecipeDisplay display : recipe.value().display()) {
					ItemStack result = display.result().resolveForFirstStack(context);

					if (result.has(component("alloy"))) {
						add(all, seen, registries, List.of(result, adorn(registries, result.copy())));
					} else {
						add(all, seen, registries, List.of(result));
					}
				}
			}
		}

		return all;
	}

	static List<ItemStack> special(RegistryAccess registries) {
		return SPECIAL.stream().map(text -> parse(registries, text)).toList();
	}

	static List<ItemStack> newSpecial(RegistryAccess registries) {
		return NEW_SPECIAL.stream().map(text -> parse(registries, text)).toList();
	}

	private static void add(List<ItemStack> all, Set<String> seen, RegistryAccess registries, List<ItemStack> stacks) {
		for (ItemStack stack : stacks) {
			if (!stack.isEmpty() && seen.add(save(registries, stack).toString())) {
				all.add(stack.copy());
			}
		}
	}

	private static List<ItemStack> variants(RegistryAccess registries, Item item) {
		List<ItemStack> variants = new ArrayList<>(List.of(new ItemStack(item), new ItemStack(item, item.getDefaultMaxStackSize()), adorn(registries, new ItemStack(item))));
		ItemStack damaged = new ItemStack(item);

		if (damaged.isDamageableItem()) {
			damaged.setDamageValue(damaged.getMaxDamage() / 2);
			ItemStack broken = new ItemStack(item);
			broken.setDamageValue(broken.getMaxDamage() - 1);
			variants.add(damaged);
			variants.add(broken);
		}

		return variants;
	}

	/** With a name, a description, a trim and all enchantments that it can have, and a bit used. */
	static ItemStack adorn(RegistryAccess registries, ItemStack stack) {
		ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		List<Holder<Enchantment>> chosen = new ArrayList<>();

		for (Holder<Enchantment> enchantment : registries.lookupOrThrow(Registries.ENCHANTMENT).listElements().sorted(java.util.Comparator.comparing(holder -> holder.key().identifier())).toList()) {
			if (enchantment.value().canEnchant(stack) && chosen.stream().allMatch(other -> Enchantment.areCompatible(other, enchantment))) {
				chosen.add(enchantment);
				enchantments.set(enchantment, enchantment.value().getMaxLevel());
			}
		}

		if (!chosen.isEmpty()) {
			EnchantmentHelper.setEnchantments(stack, enchantments.toImmutable());
		}

		stack.set(DataComponents.CUSTOM_NAME, Component.literal("My " + stack.getItem()));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("From the old world"))));

		if (stack.is(net.minecraft.tags.ItemTags.TRIMMABLE_ARMOR)) {
			stack.set(DataComponents.TRIM, new ArmorTrim(registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(TrimMaterials.REDSTONE),
					registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(TrimPatterns.COAST)));
		}

		if (stack.isDamageableItem()) {
			stack.setDamageValue(7);
		}

		return stack;
	}

	static net.minecraft.core.component.DataComponentType<?> component(String name) {
		return BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.fromNamespaceAndPath(MOD, name));
	}

	/** The interface of Fabric doesn't list them. */
	@SuppressWarnings("unchecked")
	private static List<AttachmentType<?>> savedAttachments() {
		try {
			Field all = Stream.of(AttachmentRegistryImpl.class.getDeclaredFields()).filter(field -> field.getType() == Map.class).findFirst().orElseThrow();
			all.setAccessible(true);
			return ((Map<Identifier, AttachmentType<?>>) all.get(null)).values().stream().filter(type -> isOurs(type.identifier()) && type.isPersistent()).toList();
		} catch (IllegalAccessException problem) {
			throw new IllegalStateException(problem);
		}
	}

	static ItemStack parse(RegistryAccess registries, String text) {
		return ItemStack.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries), parse(text)).getOrThrow();
	}

	static CompoundTag parse(String text) {
		try {
			return TagParser.parseCompoundFully(text);
		} catch (CommandSyntaxException problem) {
			throw new IllegalArgumentException(text, problem);
		}
	}

	static Tag save(RegistryAccess registries, ItemStack stack) {
		return stack.isEmpty() ? new CompoundTag() : ItemStack.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), stack).getOrThrow();
	}

	/** A whole armor with that alloy, as the recipes make it. */
	static List<ItemStack> suit(MinecraftServer server, String material, String alloy) {
		ContextMap context = SlotDisplayContext.fromLevel(server.overworld());
		return ARMOR.stream().map(piece -> server.getRecipeManager().getRecipes().stream()
				.filter(recipe -> recipe.id().identifier().equals(Identifier.fromNamespaceAndPath(MOD, alloy + "_" + material + "_" + piece))).findFirst().orElseThrow()
				.value().display().getFirst().result().resolveForFirstStack(context)).toList();
	}

	/** What the game knows about each registered thing: all ids, what items and recipes are like, and who eats how much damage. */
	static CompoundTag describe(MinecraftServer server) {
		RegistryAccess registries = server.registryAccess();
		RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);
		CompoundTag ids = new CompoundTag();
		registries.registries().forEach(entry -> {
			CompoundTag names = new CompoundTag();
			entry.value().keySet().stream().filter(Goods::isOurs).sorted().forEach(id -> names.putBoolean(id.toString(), true));

			if (!names.isEmpty()) {
				ids.put(entry.key().identifier().toString(), names);
			}
		});

		CompoundTag attachments = new CompoundTag();
		savedAttachments().forEach(type -> attachments.putBoolean(type.identifier().toString(), true));
		ids.put(ATTACHMENTS, attachments);
		CompoundTag items = new CompoundTag();
		BuiltInRegistries.ITEM.keySet().forEach(id -> items.put(id.toString(), net.minecraft.core.component.DataComponentMap.CODEC
				.encodeStart(ops, BuiltInRegistries.ITEM.getValue(id).components()).resultOrPartial().orElseGet(CompoundTag::new)));
		CompoundTag recipes = new CompoundTag();
		server.getRecipeManager().getRecipes().forEach(recipe -> recipes.put(recipe.id().identifier().toString(),
				net.minecraft.world.item.crafting.Recipe.DIRECT_CODEC.encodeStart(ops, recipe.value()).resultOrPartial().orElseGet(CompoundTag::new)));
		CompoundTag advancements = new CompoundTag();
		server.getAdvancements().getAllAdvancements().forEach(advancement -> advancements.putBoolean(advancement.id().toString(), true));
		CompoundTag blocks = new CompoundTag();
		BuiltInRegistries.BLOCK.keySet().forEach(id -> {
			var block = BuiltInRegistries.BLOCK.getValue(id);
			CompoundTag tag = new CompoundTag();
			tag.putFloat("hardness", block.defaultDestroyTime());
			tag.putFloat("resistance", block.getExplosionResistance());
			tag.putInt("light", block.defaultBlockState().getLightEmission());
			tag.putInt("states", block.getStateDefinition().getPossibleStates().size());
			blocks.put(id.toString(), tag);
		});

		CompoundTag all = new CompoundTag();
		Map.of("ids", ids, "items", items, "recipes", recipes, "advancements", advancements, "blocks", blocks).forEach(all::put);
		return all;
	}
}
