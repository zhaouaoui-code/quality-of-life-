package qualityoflife.coffee;

import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/** A profession of villagers. They work at a French press, buy berries and beans, and sell coffee. Their trades are in the folders villager_trade and trade_set. */
public final class Barista {
	private static final Identifier ID = QualityOfLife.id("barista");
	public static final ResourceKey<VillagerProfession> PROFESSION = ResourceKey.create(Registries.VILLAGER_PROFESSION, ID);
	public static final ResourceKey<PoiType> WORKSTATION = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, ID);
	/** One more than with other workstations, because a French press often stands on a counter. */
	private static final int STEPS_TO_PRESS = 2;
	/** From here a villager can take a job. To work, the game wants it a bit nearer, which a counter prevents. */
	private static final double REACH = 2.0;

	private Barista() {
	}

	static void initialize() {
		PoiHelper.register(ID, 1, STEPS_TO_PRESS, Coffee.FRENCH_PRESS);
		Identifier sound = QualityOfLife.id("entity.villager.work_barista");
		Int2ObjectMap<ResourceKey<TradeSet>> trades = new Int2ObjectOpenHashMap<>();

		for (int level = VillagerData.MIN_VILLAGER_LEVEL; level <= VillagerData.MAX_VILLAGER_LEVEL; level++) {
			trades.put(level, ResourceKey.create(Registries.TRADE_SET, QualityOfLife.id("barista/level_" + level)));
		}

		Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, PROFESSION, new VillagerProfession(Component.translatable("entity.quality_of_life.villager.barista"),
				poi -> poi.is(WORKSTATION), poi -> poi.is(WORKSTATION), ImmutableSet.of(), ImmutableSet.of(),
				Registry.register(BuiltInRegistries.SOUND_EVENT, sound, SoundEvent.createVariableRangeEvent(sound)), trades));
	}

	/** The barista of a café, who keeps the job for good and finds the French press by itself. It still has to be added to the world. */
	public static Villager create(ServerLevelAccessor level, BlockPos post, Direction facing) {
		Villager barista = EntityTypes.VILLAGER.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		barista.snapTo(Vec3.atBottomCenterOf(post), facing.toYRot(), 0.0F);
		barista.setYHeadRot(facing.toYRot());
		barista.setYBodyRot(facing.toYRot());
		barista.setVillagerData(barista.getVillagerData().withType(level.registryAccess(), VillagerType.SAVANNA).withProfession(level.registryAccess(), PROFESSION));
		barista.setVillagerDataFinalized(true);
		// The brain was made before there was a job, and would never go to work.
		barista.refreshBrain(level.getLevel());
		// Without any experience it would forget its job before it gets to the press.
		barista.setVillagerXp(1);
		barista.setPersistenceRequired();
		return barista;
	}

	public static boolean reachesPress(ServerLevel level, Villager villager) {
		return villager.getVillagerData().profession().is(PROFESSION) && villager.getBrain().getMemory(MemoryModuleType.JOB_SITE)
				.filter(press -> press.dimension() == level.dimension() && press.pos().closerToCenterThan(villager.position(), REACH)).isPresent();
	}

	/** Whether there is anything else around here that makes a village: beds, a bell, or other workstations that are in use. */
	public static boolean isMoreThanCafe(ServerLevel level, BlockPos pos) {
		SectionPos here = SectionPos.of(pos);
		return ChunkPos.rangeClosed(here.chunk(), 1)
				.flatMap(chunk -> level.getPoiManager().getInChunk(poi -> poi.is(PoiTypeTags.VILLAGE) && !poi.is(WORKSTATION), chunk, PoiManager.Occupancy.IS_OCCUPIED))
				.anyMatch(poi -> Math.abs(SectionPos.of(poi.getPos()).y() - here.y()) <= 1);
	}
}
