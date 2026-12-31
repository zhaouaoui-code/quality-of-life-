package qualityoflife.shulker;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.BallItem;

/** Shulkers drop cartridges. With a wind charge they become bullets that players can throw. */
public final class ShulkerBullets {
	/** How many a shulker drops. */
	private static final int LEAST = 1;
	private static final int MOST = 2;

	public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("shulker_bullet"));

	/** Not the entity of the game: a shulker that is hit by one of those makes more shulkers, and then they would never run out. */
	public static final EntityType<ThrownShulkerBullet> THROWN_BULLET = registerThrown();

	public static final Item CARTRIDGE = registerItem("shulker_cartridge", Item::new, new Item.Properties());
	/** As long as between two wind charges. */
	public static final Item BULLET = registerItem("shulker_bullet",
			properties -> new BallItem(ThrownShulkerBullet::new, SoundEvents.SHULKER_SHOOT, ThrownShulkerBullet.SPEED, properties),
			new Item.Properties().stacksTo(16).useCooldown(0.5F));

	private ShulkerBullets() {
	}

	public static void initialize() {
		// Also when a data pack changed what they drop, such as one that makes them drop two shells.
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			if (EntityTypes.SHULKER.getDefaultLootTable().filter(key::equals).isPresent()) {
				table.withPool(LootPool.lootPool().add(LootItem.lootTableItem(CARTRIDGE).apply(SetItemCountFunction.setCount(ContextIntProviders.between(LEAST, MOST)))));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.accept(CARTRIDGE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(BULLET));
		QualityOfLife.keepOtherHandDown(stack -> stack.is(BULLET));
	}

	private static EntityType<ThrownShulkerBullet> registerThrown() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("shulker_bullet"));
		// It turns all the time, so clients have to hear about it often.
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ThrownShulkerBullet>of(ThrownShulkerBullet::new, MobCategory.MISC)
				.sized(0.3125F, 0.3125F).noLootTable().clientTrackingRange(8).updateInterval(1).build(key));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
