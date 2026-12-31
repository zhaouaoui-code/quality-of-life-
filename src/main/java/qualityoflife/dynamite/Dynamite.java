package qualityoflife.dynamite;

import java.util.List;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

import qualityoflife.QualityOfLife;

public final class Dynamite {
	public static final FilledTntBlock FIRE_TNT = registerTnt("fire_tnt", Flames.FIRE);
	public static final FilledTntBlock SOUL_FIRE_TNT = registerTnt("soul_fire_tnt", Flames.SOUL_FIRE);
	public static final FilledTntBlock SMOKE_TNT = registerTnt("smoke_tnt", Gas.SMOKE);
	public static final FilledTntBlock NAUSEA_TNT = registerTnt("nausea_tnt", Gas.SULFUR);
	public static final FilledTntBlock MINING_TNT = registerTnt("mining_tnt", Splinters.IRON);
	/** What gunpowder is on the ground. */
	public static final GunpowderFuseBlock GUNPOWDER_FUSE = registerBlock("gunpowder_fuse", GunpowderFuseBlock::new, BlockBehaviour.Properties.of()
			.noCollision().instabreak().sound(SoundType.SAND).lightLevel(GunpowderFuseBlock::light).pushReaction(PushReaction.POPPED));
	/** What the soul fire variants leave behind. */
	public static final FadingSoulFireBlock FADING_SOUL_FIRE = registerBlock("fading_soul_fire", FadingSoulFireBlock::new,
			BlockBehaviour.Properties.ofFullCopy(Blocks.SOUL_FIRE).noLootTable());

	public static final Item DYNAMITE = registerDynamite("dynamite", Flames.NONE);
	public static final Item FIRE_DYNAMITE = registerDynamite("fire_dynamite", Flames.FIRE);
	public static final Item SOUL_FIRE_DYNAMITE = registerDynamite("soul_fire_dynamite", Flames.SOUL_FIRE);
	public static final Item SMOKE_DYNAMITE = registerDynamite("smoke_dynamite", Gas.SMOKE);
	public static final Item NAUSEA_DYNAMITE = registerDynamite("nausea_dynamite", Gas.SULFUR);
	public static final Item MINING_DYNAMITE = registerDynamite("mining_dynamite", Splinters.IRON);

	public static final Item BASALT_DUST = registerItem("basalt_dust", Item::new);
	public static final Item SULFUR_POWDER = registerItem("sulfur_powder", Item::new);
	/** Without anything that explodes. */
	public static final Item SMOKE_BOMB = registerItem("smoke_bomb", properties -> new GasBombItem(Gas.SMOKE, properties));
	public static final Item NAUSEA_BOMB = registerItem("nausea_bomb", properties -> new GasBombItem(Gas.SULFUR, properties));

	public static final EntityType<ThrownDynamite> THROWN_DYNAMITE = registerEntity("dynamite", EntityType.Builder.<ThrownDynamite>of(ThrownDynamite::new, MobCategory.MISC)
			.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));
	public static final EntityType<ThrownGasBomb> THROWN_GAS_BOMB = registerEntity("gas_bomb", EntityType.Builder.<ThrownGasBomb>of(ThrownGasBomb::new, MobCategory.MISC)
			.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));
	public static final EntityType<GasCloud> GAS_CLOUD = registerEntity("gas_cloud", EntityType.Builder.<GasCloud>of(GasCloud::new, MobCategory.MISC)
			.noLootTable().fireImmune().sized(0.5F, 0.5F).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE));

	/** One puff of a cloud each. */
	public static final SimpleParticleType SMOKE_PUFF = registerParticle("smoke_puff");
	public static final SimpleParticleType SULFUR_PUFF = registerParticle("sulfur_puff");
	public static final SoundEvent SMOKE_SPREADS = registerSound("entity.gas_cloud.smoke");
	public static final SoundEvent SULFUR_SPREADS = registerSound("entity.gas_cloud.sulfur");
	public static final SoundEvent FUSE_BURNS = registerSound("block.gunpowder_fuse.burn");

	/** Bosses, and those who don't need eyes. */
	public static final TagKey<EntityType<?>> SEES_THROUGH_SMOKE = TagKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("sees_through_smoke"));

	/** Stone as it lies in the ground. Explosives for mining break more of it. */
	public static final TagKey<Block> MINING_DIGS_THROUGH = TagKey.create(Registries.BLOCK, QualityOfLife.id("mining_tnt_digs_through"));
	/** Ores and crystals. Explosives for mining leave them in the wall. */
	public static final TagKey<Block> MINING_SPARES = TagKey.create(Registries.BLOCK, QualityOfLife.id("mining_tnt_spares"));

	private static final List<FilledTntBlock> TNT = List.of(MINING_TNT, FIRE_TNT, SOUL_FIRE_TNT, SMOKE_TNT, NAUSEA_TNT);
	private static final List<Item> STICKS = List.of(DYNAMITE, MINING_DYNAMITE, FIRE_DYNAMITE, SOUL_FIRE_DYNAMITE, SMOKE_DYNAMITE, NAUSEA_DYNAMITE);
	private static final List<Item> BOMBS = List.of(SMOKE_BOMB, NAUSEA_BOMB);

	private Dynamite() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(tab -> {
			TNT.forEach(tab::accept);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			TNT.forEach(tab::accept);
			STICKS.forEach(tab::accept);
			BOMBS.forEach(tab::accept);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> {
			tab.accept(BASALT_DUST);
			tab.accept(SULFUR_POWDER);
		});

		for (FilledTntBlock tnt : TNT) {
			// The same numbers as for TNT.
			FlammableBlockRegistry.getDefaultInstance().add(tnt, 15, 100);
			tnt.registerDispensing();
		}

		STICKS.forEach(DispenserBlock::registerProjectileBehavior);
		BOMBS.forEach(DispenserBlock::registerProjectileBehavior);
		QualityOfLife.keepOtherHandDown(stack -> stack.getItem() instanceof DynamiteItem || stack.getItem() instanceof GasBombItem);
		GasCloud.initialize();
		GunpowderFuseBlock.registerDispensing();
		GunpowderFuseBlock.keepOtherHandDown();
	}

	private static FilledTntBlock registerTnt(String name, Filling filling) {
		FilledTntBlock block = registerBlock(name, properties -> new FilledTntBlock(filling, properties), BlockBehaviour.Properties.ofFullCopy(Blocks.TNT));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
		return block;
	}

	private static <T extends Block> T registerBlock(String name, Function<BlockBehaviour.Properties, T> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static Item registerDynamite(String name, Filling filling) {
		return registerItem(name, properties -> new DynamiteItem(filling, properties));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
	}

	private static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static SimpleParticleType registerParticle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id(name), FabricParticleTypes.simple());
	}

	private static SoundEvent registerSound(String name) {
		Identifier id = QualityOfLife.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
