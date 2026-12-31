package qualityoflife.elemental;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;

import qualityoflife.QualityOfLife;

/** The two missing siblings of blazes and breezes: the graze of the mansions and the wave of the monuments. */
public final class Elementals {
	public static final SoundEvent GRAZE_AMBIENT = registerSound("entity.graze.ambient");
	public static final SoundEvent GRAZE_HURT = registerSound("entity.graze.hurt");
	public static final SoundEvent GRAZE_DEATH = registerSound("entity.graze.death");
	public static final SoundEvent GRAZE_CROUCH = registerSound("entity.graze.crouch");
	public static final SoundEvent GRAZE_LEAP = registerSound("entity.graze.leap");
	public static final SoundEvent QUAKE_SOUND = registerSound("entity.earthquake");
	public static final SoundEvent GRAZE_BALL_THROW = registerSound("entity.graze_ball.throw");
	public static final SoundEvent GRAZE_BALL_BURST = registerSound("entity.graze_ball.burst");
	public static final SoundEvent WAVE_HURT = registerSound("entity.wave.hurt");
	public static final SoundEvent WAVE_DEATH = registerSound("entity.wave.death");
	public static final SoundEvent WAVE_CHARGE = registerSound("entity.wave.charge");
	public static final SoundEvent WAVE_SHOOT = registerSound("entity.wave.shoot");
	public static final SoundEvent WAVE_BALL_THROW = registerSound("entity.wave_ball.throw");
	public static final SoundEvent WAVE_BALL_BURST = registerSound("entity.wave_ball.burst");

	public static final ResourceKey<DamageType> QUAKE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("earthquake"));
	public static final ResourceKey<DamageType> WAVE_BALL_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("wave_ball"));
	public static final ResourceKey<DamageType> WAVE_SPLASH_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("wave_splash"));

	public static final EntityType<Graze> GRAZE = registerEntity("graze",
			EntityType.Builder.<Graze>of(Graze::new, MobCategory.MONSTER).sized(0.7F, 1.8F).eyeHeight(1.45F).clientTrackingRange(10).notInPeaceful());
	public static final EntityType<Wave> WAVE = registerEntity("wave",
			EntityType.Builder.<Wave>of(Wave::new, MobCategory.MONSTER).sized(0.7F, 1.8F).eyeHeight(1.5F).clientTrackingRange(8).notInPeaceful());
	public static final EntityType<GrazeBall> THROWN_GRAZE_BALL = registerEntity("graze_ball",
			EntityType.Builder.<GrazeBall>of(GrazeBall::new, MobCategory.MISC).sized(0.25F, 0.25F).noLootTable().clientTrackingRange(4).updateInterval(10));
	public static final EntityType<WaveBall> THROWN_WAVE_BALL = registerEntity("wave_ball",
			EntityType.Builder.<WaveBall>of(WaveBall::new, MobCategory.MISC).sized(0.3F, 0.3F).noLootTable().clientTrackingRange(6).updateInterval(10));
	/** Its light comes from where its eyes would be, and a little higher may already be a ceiling. */
	public static final EntityType<WaveSplash> WAVE_SPLASH = registerEntity("wave_splash",
			EntityType.Builder.<WaveSplash>of(WaveSplash::new, MobCategory.MISC)
					.sized(0.5F, 0.5F).eyeHeight(0.0F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(6).updateInterval(20));
	/** As wide as it gets, so it is still drawn when its middle is out of view. */
	public static final EntityType<Earthquake> EARTHQUAKE = registerEntity("earthquake",
			EntityType.Builder.<Earthquake>of(Earthquake::new, MobCategory.MISC)
					.sized(2.0F * Earthquake.Size.LARGE.radius, 1.0F).noSave().noSummon().noLootTable().fireImmune().clientTrackingRange(6).updateInterval(20));

	/** As fast as a snowball. */
	private static final float BALL_SPEED = 1.5F;

	public static final Item GRAZE_ROD = registerItem("graze_rod", Item::new, new Item.Properties());
	public static final Item WAVE_ROD = registerItem("wave_rod", Item::new, new Item.Properties());
	public static final Item GRAZE_BALL = registerItem("graze_ball", properties -> new BallItem(GrazeBall::new, GRAZE_BALL_THROW, BALL_SPEED, properties), new Item.Properties().stacksTo(16));
	public static final Item WAVE_BALL = registerItem("wave_ball", properties -> new BallItem(WaveBall::new, WAVE_BALL_THROW, BALL_SPEED, properties), new Item.Properties().stacksTo(16));
	public static final Item GRAZE_SPAWN_EGG = registerItem("graze_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(GRAZE));
	public static final Item WAVE_SPAWN_EGG = registerItem("wave_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(WAVE));

	private Elementals() {
	}

	public static void initialize() {
		FabricDefaultAttributeRegistry.register(GRAZE, Graze.createAttributes());
		FabricDefaultAttributeRegistry.register(WAVE, Wave.createAttributes());
		SpawnPlacements.register(GRAZE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules);
		SpawnPlacements.register(WAVE, SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Wave::checkSpawnRules);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> {
			tab.accept(GRAZE_ROD);
			tab.accept(WAVE_ROD);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			tab.accept(GRAZE_BALL);
			tab.accept(WAVE_BALL);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(tab -> {
			tab.accept(GRAZE_SPAWN_EGG);
			tab.accept(WAVE_SPAWN_EGG);
		});
	}

	private static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static SoundEvent registerSound(String name) {
		Identifier id = QualityOfLife.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
