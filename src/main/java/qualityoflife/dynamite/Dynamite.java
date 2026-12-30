package qualityoflife.dynamite;

import java.util.List;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

import qualityoflife.QualityOfLife;

public final class Dynamite {
	public static final FireTntBlock FIRE_TNT = registerTnt("fire_tnt", Flames.FIRE);
	public static final FireTntBlock SOUL_FIRE_TNT = registerTnt("soul_fire_tnt", Flames.SOUL_FIRE);
	/** What the soul fire variants leave behind. */
	public static final FadingSoulFireBlock FADING_SOUL_FIRE = registerBlock("fading_soul_fire", FadingSoulFireBlock::new,
			BlockBehaviour.Properties.ofFullCopy(Blocks.SOUL_FIRE).noLootTable());

	public static final Item DYNAMITE = registerDynamite("dynamite", Flames.NONE);
	public static final Item FIRE_DYNAMITE = registerDynamite("fire_dynamite", Flames.FIRE);
	public static final Item SOUL_FIRE_DYNAMITE = registerDynamite("soul_fire_dynamite", Flames.SOUL_FIRE);
	public static final EntityType<ThrownDynamite> THROWN_DYNAMITE = registerThrown();

	private Dynamite() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(tab -> {
			tab.accept(FIRE_TNT);
			tab.accept(SOUL_FIRE_TNT);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			tab.accept(FIRE_TNT);
			tab.accept(SOUL_FIRE_TNT);
			tab.accept(DYNAMITE);
			tab.accept(FIRE_DYNAMITE);
			tab.accept(SOUL_FIRE_DYNAMITE);
		});

		for (FireTntBlock tnt : List.of(FIRE_TNT, SOUL_FIRE_TNT)) {
			// The same numbers as for TNT.
			FlammableBlockRegistry.getDefaultInstance().add(tnt, 15, 100);
			tnt.registerDispensing();
		}

		List.of(DYNAMITE, FIRE_DYNAMITE, SOUL_FIRE_DYNAMITE).forEach(DispenserBlock::registerProjectileBehavior);
		QualityOfLife.keepOtherHandDown(stack -> stack.getItem() instanceof DynamiteItem);
	}

	private static FireTntBlock registerTnt(String name, Flames flames) {
		FireTntBlock block = registerBlock(name, properties -> new FireTntBlock(flames, properties), BlockBehaviour.Properties.ofFullCopy(Blocks.TNT));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
		return block;
	}

	private static <T extends Block> T registerBlock(String name, Function<BlockBehaviour.Properties, T> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static Item registerDynamite(String name, Flames flames) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new DynamiteItem(flames, new Item.Properties().setId(key)));
	}

	private static EntityType<ThrownDynamite> registerThrown() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("dynamite"));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ThrownDynamite>of(ThrownDynamite::new, MobCategory.MISC)
				.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(key));
	}
}
