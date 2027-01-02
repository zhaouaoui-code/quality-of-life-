package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;
import qualityoflife.shroom.ShroomlordSpore;
import qualityoflife.shroom.Shrooms;

/** Tests of the shroomlord on a server. */
public class ShroomlordTest {
	private static final Vec3 MIDDLE = new Vec3(3.5, 2.0, 3.5);

	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(6.0));
	}

	private static <T extends Mob> T put(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.snapTo(helper.absoluteVec(pos));
		mob.setPersistenceRequired();
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** Someone who stays where they are. */
	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = put(helper, type, pos);
		mob.setNoAi(true);
		return mob;
	}

	/** One who only does what he is told. */
	private static Shroomlord statue(GameTestHelper helper, Vec3 pos) {
		return dummy(helper, Shrooms.SHROOMLORD, pos);
	}

	/** One who fights, but does not look for players in the rooms of other tests. */
	private static Shroomlord fighter(GameTestHelper helper, Vec3 pos, LivingEntity target) {
		Shroomlord lord = Shrooms.SHROOMLORD.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		lord.snapTo(helper.absoluteVec(pos));
		lord.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8.0);
		helper.getLevel().addFreshEntity(lord);
		lord.setTarget(target);
		return lord;
	}

	private static ServerPlayer player(GameTestHelper helper, Vec3 pos) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(pos), 0.0F, 0.0F);
		return player;
	}

	/** What he has when so much of his health is left. */
	private static float health(float share) {
		return (float) Shroomlord.HEALTH * share;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private static Map<BlockPos, BlockState> blocks(GameTestHelper helper) {
		Map<BlockPos, BlockState> blocks = new HashMap<>();
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> blocks.put(pos.immutable(), helper.getBlockState(pos)));
		return blocks;
	}

	/** The mushroom stems that were not there before. */
	private static Set<BlockPos> grown(GameTestHelper helper, Map<BlockPos, BlockState> before) {
		Set<BlockPos> grown = new HashSet<>();
		blocks(helper).forEach((pos, state) -> {
			if (state.is(Blocks.MUSHROOM_STEM) && !before.get(pos).is(Blocks.MUSHROOM_STEM)) {
				grown.add(pos);
			}
		});
		return grown;
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) blocks(helper).values().stream().filter(state -> state.is(block)).count();
	}

	/** Lets one spore fly until it bursts. */
	private static void shoot(GameTestHelper helper, Shroomlord lord, MushroomType kind, Vec3 from, Vec3 way) {
		ShroomlordSpore spore = new ShroomlordSpore(helper.getLevel(), lord, kind, helper.absoluteVec(from));
		spore.shoot(way.x, way.y, way.z, (float) ShroomlordSpore.SPEED, 0.0F);
		helper.getLevel().addFreshEntity(spore);

		for (int i = 0; i < 100 && !spore.isRemoved(); i++) {
			spore.tick();
			spore.tickCount++;
		}

		helper.assertTrue(spore.isRemoved(), "The spore flies on and on");
	}

	private static Shroomlord reload(GameTestHelper helper, Shroomlord lord) {
		ServerLevel level = helper.getLevel();
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		lord.saveWithoutId(output);
		lord.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
		Shroomlord loaded = Shrooms.SHROOMLORD.create(level, EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
		return loaded;
	}

	// What he is

	@GameTest
	public void heIsABoss(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, MIDDLE);
		helper.assertTrue(lord.getMaxHealth() == 180.0F && lord.getHealth() == 180.0F, "Health: " + lord.getHealth() + " of " + lord.getMaxHealth());
		helper.assertTrue(lord.getAttributeValue(Attributes.ARMOR) == 4.0 && lord.getAttributeValue(Attributes.ATTACK_DAMAGE) == Shroomlord.DAMAGE
				&& lord.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 1.0, "Wrong attributes");
		TagKey<EntityType<?>> bosses = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("c", "bosses"));
		helper.assertTrue(lord.getType().builtInRegistryHolder().is(bosses) && lord.getType().builtInRegistryHolder().is(SporeEffects.WARP_IMMUNE), "He is not in the tags of bosses");
		lord.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
		lord.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 100));
		helper.assertTrue(!lord.hasEffect(MobEffects.POISON) && lord.hasEffect(MobEffects.STRENGTH), "Effects: " + lord.getActiveEffects());
		ServerLevel level = helper.getLevel();
		helper.assertTrue(!lord.causeFallDamage(30.0, 1.0F, level.damageSources().fall()) && lost(lord) == 0.0F, "Falling hurts him");
		lord.hurtServer(level, level.damageSources().inWall(), 5.0F);
		lord.hurtServer(level, level.damageSources().lava(), 5.0F);
		helper.assertTrue(lost(lord) == 0.0F, "Walls and lava hurt him");
		helper.assertTrue(!lord.canBeLeashed() && !lord.removeWhenFarAway(1.0E9) && !lord.canUsePortal(true), "He can be led away");
		Mob pig = dummy(helper, EntityTypes.PIG, new Vec3(1.5, 2.0, 1.5));
		helper.assertTrue(!lord.startRiding(pig), "He rides");
		helper.assertTrue(lord.getMaxAirSupply() > 1200, "He drowns fast");
		helper.assertTrue(!Shrooms.SHROOMLORD.isAllowedInPeaceful(), "He comes in peaceful worlds");
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void heDoesNotLikePeace(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		Shroomlord lord = statue(helper, MIDDLE);
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
		boolean came = Shroomlord.awaken(level, helper.absolutePos(new BlockPos(3, 2, 3)), 0.0F, null);
		lord.checkDespawn();
		level.getServer().setDifficulty(before, true);
		helper.assertTrue(!came && lord.isRemoved(), "Came: " + came + ", gone: " + lord.isRemoved());
		helper.succeed();
	}

	/** The time he needs to come, what can be done to him meanwhile, and how his bar fills. */
	@GameTest(maxTicks = 120)
	public void heGrowsOutOfTheGround(GameTestHelper helper) {
		floor(helper, Blocks.MYCELIUM);
		ServerLevel level = helper.getLevel();
		helper.assertTrue(Shroomlord.awaken(level, helper.absolutePos(new BlockPos(3, 2, 3)), 90.0F, null), "He did not come");
		List<Shroomlord> lords = all(helper, Shroomlord.class);
		helper.assertTrue(lords.size() == 1, "There are " + lords.size());
		Shroomlord lord = lords.getFirst();
		// So that he stays here.
		lord.setNoAi(true);
		helper.assertTrue(lord.getAct() == Act.AWAKENING, "He does " + lord.getAct());
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			float progress = lord.getBossBar().getProgress();
			helper.assertTrue(progress > 0.2F && progress < 0.5F, "His bar is at " + progress);
			helper.assertTrue(lord.getAct() == Act.AWAKENING && !lord.hurtServer(level, level.damageSources().magic(), 10.0F) && lost(lord) == 0.0F, "He can be hurt already");
		}).thenIdle(45).thenExecute(() -> {
			helper.assertTrue(lord.getAct() == Act.NONE && lord.getBossBar().getProgress() == 1.0F, "He does " + lord.getAct() + " and has " + lord.getBossBar().getProgress());
			helper.assertTrue(lord.hurtServer(level, level.damageSources().magic(), 10.0F) && lost(lord) == 10.0F, "He can't be hurt");
			lord.discard();
		}).thenSucceed();
	}

	/** Walls around him are left alone, so he does not come. Mushrooms and leaves are no walls to him. */
	@GameTest
	public void heNeedsRoom(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos feet = new BlockPos(3, 2, 3);

		for (Block wall : List.of(Blocks.STONE, Blocks.RED_MUSHROOM_BLOCK, Blocks.OAK_LEAVES)) {
			floor(helper, Blocks.STONE);
			helper.setBlock(feet.offset(1, 1, 0), wall);
			boolean came = Shroomlord.awaken(level, helper.absolutePos(feet), 0.0F, null);
			List<Shroomlord> lords = all(helper, Shroomlord.class);
			lords.forEach(Entity::discard);
			helper.assertTrue(came == (wall != Blocks.STONE) && lords.size() == (came ? 1 : 0), "Next to " + wall + " he came: " + came + ", " + lords.size());
			helper.assertBlockPresent(wall, feet.offset(1, 1, 0));
		}

		helper.succeed();
	}

	@GameTest
	public void hisBarShowsHisHealth(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, new Vec3(1.0, 2.0, 1.0));
		Shroomlord lord = statue(helper, MIDDLE);
		lord.startSeenByPlayer(player);
		lord.setHealth(health(0.5F));
		lord.tick();
		helper.assertTrue(lord.getBossBar().getPlayers().contains(player) && lord.getBossBar().getProgress() == 0.5F, "The bar shows " + lord.getBossBar().getProgress());
		lord.setCustomName(Component.literal("Ben"));
		lord.stopSeenByPlayer(player);
		helper.assertTrue(!lord.getBossBar().getPlayers().contains(player), "The bar stays");
		Shroomlord loaded = reload(helper, lord);
		loaded.tick();
		helper.assertTrue(loaded.getHealth() == health(0.5F) && loaded.getBossBar().getProgress() == 0.5F
				&& loaded.getBossBar().getName().getString().equals("Ben") && loaded.getAct() == Act.NONE, "He came back wrong: " + loaded.getBossBar().getName().getString());
		// In the middle of growing out of the ground.
		Shroomlord young = statue(helper, MIDDLE);
		young.start(Act.AWAKENING);

		for (int i = 0; i < 10; i++) {
			young.tick();
		}

		Shroomlord later = reload(helper, young);
		helper.assertTrue(later.getAct() == Act.AWAKENING && later.getActTime(0.0F) == 10.0F && !later.hurtServer(level, level.damageSources().magic(), 10.0F), "He starts again at " + later.getActTime(0.0F));
		player.discard();
		helper.succeed();
	}

	/** His clients count the ticks of what he does by themselves, so they have to know where to start. */
	@GameTest
	public void whoeverComesLateSeesTheRest(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, MIDDLE);
		lord.start(Act.AWAKENING);

		for (int i = 0; i < 10; i++) {
			lord.tick();
		}

		ServerPlayer player = player(helper, new Vec3(1.0, 2.0, 1.0));
		lord.startSeenByPlayer(player);
		// The act is in the lowest four bits, and its ticks are above them.
		int sent = 10 << 4 | Act.AWAKENING.ordinal();
		helper.assertTrue(lord.getEntityData().getNonDefaultValues().stream().anyMatch(value -> value.value().equals(sent)), "Nobody is told that 10 ticks are over: "
				+ lord.getEntityData().getNonDefaultValues());
		player.discard();
		helper.succeed();
	}

	// His spores

	/** Each kind does what it should to whoever it hits. */
	@GameTest(maxTicks = 40)
	public void sporesInfectWhoeverTheyHit(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, new Vec3(1.2, 2.0, 1.2));

		for (MushroomType kind : List.of(MushroomType.BROWN, MushroomType.CRIMSON)) {
			Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(5.5, 2.0, 5.5));
			Mob friend = dummy(helper, EntityTypes.HUSK, new Vec3(6.3, 2.0, 6.3));
			shoot(helper, lord, kind, new Vec3(2.5, 3.0, 5.5), new Vec3(1.0, 0.0, 0.0));
			helper.assertTrue(lost(victim) == ShroomlordSpore.DAMAGE, kind + " did " + lost(victim) + " damage");
			MobEffectInstance poison = victim.getEffect(MobEffects.POISON);
			helper.assertTrue((poison != null) == (kind == MushroomType.BROWN) && (poison == null || poison.getAmplifier() == 0 && poison.getDuration() == 80), kind + " gave " + poison);
			int fire = victim.getRemainingFireTicks();
			helper.assertTrue(kind == MushroomType.CRIMSON ? fire == 40 : fire <= 0, kind + " burns for " + fire);
			helper.assertTrue(lost(friend) == 0.0F && friend.getActiveEffects().isEmpty() && friend.getRemainingFireTicks() <= 0, "Other monsters get hurt");
			victim.discard();
			friend.discard();
		}

		helper.assertTrue(count(helper, Blocks.FIRE) == 0 && lost(lord) == 0.0F, "There is fire, or he hurt himself");
		helper.succeed();
	}

	/** Those close to where it bursts get the effect as well, but no damage, and nothing at all behind a wall. */
	@GameTest
	public void sporesSpread(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(6, 2, 0, 6, 5, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Shroomlord lord = statue(helper, new Vec3(1.2, 2.0, 1.2));
		Mob close = dummy(helper, EntityTypes.VILLAGER, new Vec3(5.0, 2.0, 6.6));
		Mob far = dummy(helper, EntityTypes.VILLAGER, new Vec3(1.0, 2.0, 7.0));
		Mob behind = dummy(helper, EntityTypes.VILLAGER, new Vec3(7.5, 2.0, 5.0));
		shoot(helper, lord, MushroomType.BROWN, new Vec3(2.5, 3.0, 5.0), new Vec3(1.0, 0.0, 0.0));
		helper.assertTrue(close.hasEffect(MobEffects.POISON) && lost(close) == 0.0F, "Nothing happened next to it, or it did damage: " + lost(close));
		helper.assertTrue(!far.hasEffect(MobEffects.POISON), "It reaches too far");
		helper.assertTrue(!behind.hasEffect(MobEffects.POISON), "It goes through walls");
		helper.succeed();
	}

	/** Mushroom stems grow all around with gaps in between, but never where something is, and wither without leaving anything behind. */
	@GameTest(maxTicks = 240)
	public void redSporesGrowACage(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos feet = new BlockPos(3, 2, 3);
		helper.setBlock(feet.offset(2, 0, 0), Blocks.TORCH);
		helper.setBlock(feet.offset(2, -1, 1), Blocks.AIR);
		helper.setBlock(feet.offset(2, -2, 1), Blocks.OAK_FENCE);
		helper.setBlock(feet.offset(0, 1, 2), Blocks.GLASS);
		// Somebody's wall, right next to where some of them grow. At least one of them touches it.
		BlockPos.betweenClosed(2, 2, 0, 4, 2, 0).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.MUSHROOM_STEM));
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 3.5));
		dummy(helper, EntityTypes.HUSK, new Vec3(1.5, 2.0, 3.5));
		Shroomlord lord = statue(helper, new Vec3(6.9, 2.0, 6.9));
		Map<BlockPos, BlockState> before = blocks(helper);
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(lost(victim) == ShroomlordSpore.DAMAGE, "It did " + lost(victim) + " damage");
		// Even if several hit him the gaps stay open.
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		Set<BlockPos> stems = new HashSet<>();
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			stems.addAll(grown(helper, before));
			System.out.println("SHROOMLORD let " + stems.size() + " stems grow: " + stems);
			helper.assertTrue(stems.size() >= 6, "Only " + stems.size() + " stems grew");
			helper.assertTrue(count(helper, Mushrooms.SLOWING_ROOTS) >= 6, "Only " + count(helper, Mushrooms.SLOWING_ROOTS) + " roots grew");
			Map<BlockPos, BlockState> after = blocks(helper);
			before.forEach((pos, state) -> helper.assertTrue(state.isAir() || after.get(pos) == state, "At " + pos + " there was " + state + " and is " + after.get(pos)));
			helper.assertTrue(after.get(feet.offset(-2, 0, 0)).isAir(), "It grew into somebody");
			helper.assertTrue(after.get(feet.offset(2, 0, 1)).isAir(), "It grew without ground");
			helper.assertTrue(after.get(feet).is(Mushrooms.SLOWING_ROOTS), "Nothing holds him");
			helper.assertTrue(lord.hasLineOfSight(victim), "He can't see him any more");

			for (BlockPos stem : stems) {
				helper.assertTrue(after.get(stem) == Blocks.MUSHROOM_STEM.defaultBlockState(), "At " + stem + " there is " + after.get(stem));
				// Two or three high, unless there is something above it.
				boolean isLowest = !stems.contains(stem.below());
				helper.assertTrue(stem.getY() <= 4 && (!isLowest || stem.getY() == 2 && (stems.contains(stem.above()) || !before.get(stem.above()).isAir())), "Wrong height at " + stem);
				helper.assertTrue(stems.stream().allMatch(other -> other.getX() == stem.getX() && other.getZ() == stem.getZ()
						|| Math.abs(other.getX() - stem.getX()) > 1 || Math.abs(other.getZ() - stem.getZ()) > 1), "There is no gap next to " + stem);
			}
		}).thenIdle(100).thenExecute(() -> helper.assertTrue(grown(helper, before).equals(stems), "Some are gone too soon: " + grown(helper, before) + " of " + stems))
				.thenIdle(85).thenExecute(() -> {
					helper.assertTrue(grown(helper, before).isEmpty(), "These are left: " + grown(helper, before));
					Map<BlockPos, BlockState> after = blocks(helper);
					before.forEach((pos, state) -> helper.assertTrue(state.isAir() || after.get(pos) == state, "At " + pos + " there was " + state + " and is " + after.get(pos)));
					helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "They dropped something: " + all(helper, ItemEntity.class));
				}).thenSucceed();
	}

	/** Whoever builds with stems where his were a moment ago keeps them, for example the one below a new spore heart. */
	@GameTest(maxTicks = 240)
	public void heForgetsStemsThatWereCutDown(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 3.5));
		Shroomlord lord = statue(helper, new Vec3(6.9, 2.0, 6.9));
		Map<BlockPos, BlockState> before = blocks(helper);
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		List<BlockPos> built = new ArrayList<>();
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			built.add(grown(helper, before).stream().filter(pos -> pos.getY() == 2).findFirst().orElseThrow());
			helper.setBlock(built.getFirst(), Blocks.AIR);
		}).thenIdle(2).thenExecute(() -> helper.setBlock(built.getFirst(), Blocks.MUSHROOM_STEM)).thenIdle(185).thenExecute(() -> {
			helper.assertTrue(grown(helper, before).equals(Set.copyOf(built)), "Of the one at " + built + " and his own these are left: " + grown(helper, before));
			victim.discard();
		}).thenSucceed();
	}

	/** They go when he dies or disappears, but not when he is only put away for a while. Then he remembers them. */
	@GameTest(maxTicks = 240)
	public void hisStemsGoWithHim(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(0, 2, 0), Blocks.MUSHROOM_STEM);
		Map<BlockPos, BlockState> before = blocks(helper);

		for (boolean dies : new boolean[] {true, false}) {
			Shroomlord lord = growAround(helper, before);

			if (dies) {
				lord.kill(helper.getLevel());
				lord.tick();
			} else {
				lord.discard();
			}

			helper.assertTrue(grown(helper, before).isEmpty(), (dies ? "He died" : "He is gone") + ", and these are left: " + grown(helper, before));
			lord.discard();
		}

		Shroomlord lord = growAround(helper, before);
		Set<BlockPos> stems = grown(helper, before);
		Shroomlord loaded = reload(helper, lord);
		helper.assertTrue(lord.isRemoved() && grown(helper, before).equals(stems), "They are gone with a part of the world that is only put away");
		helper.getLevel().addFreshEntity(loaded);
		helper.startSequence().thenIdle(60).thenExecute(() -> helper.assertTrue(grown(helper, before).equals(stems), "He takes them away too soon"))
				.thenIdle(130).thenExecute(() -> {
					helper.assertTrue(grown(helper, before).isEmpty(), "He forgot these: " + grown(helper, before));
					helper.assertBlockPresent(Blocks.MUSHROOM_STEM, new BlockPos(0, 2, 0));
				}).thenSucceed();
	}

	private static Shroomlord growAround(GameTestHelper helper, Map<BlockPos, BlockState> before) {
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 3.5));
		Shroomlord lord = statue(helper, new Vec3(6.9, 2.0, 6.9));
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		victim.discard();
		helper.assertTrue(!grown(helper, before).isEmpty(), "Nothing grew");
		return lord;
	}

	/** The spores still hurt, but they leave the world as it is. */
	@GameTest
	public void nothingGrowsWithoutGriefing(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 3.5));
		Shroomlord lord = statue(helper, new Vec3(6.9, 2.0, 6.9));
		Map<BlockPos, BlockState> before = blocks(helper);
		// All in one tick, or other tests would notice the rule.
		level.getGameRules().set(GameRules.MOB_GRIEFING, false, level.getServer());
		shoot(helper, lord, MushroomType.RED, new Vec3(3.5, 4.8, 3.5), new Vec3(0.0, -1.0, 0.0));
		level.getGameRules().set(GameRules.MOB_GRIEFING, true, level.getServer());
		helper.assertTrue(lost(victim) == ShroomlordSpore.DAMAGE, "It did " + lost(victim) + " damage");
		helper.assertTrue(before.equals(blocks(helper)), "Something grew");
		helper.succeed();
	}

	/** Straight back from him, no matter where it bursts, in a low arc of about seven blocks, whether someone stands or is in the air. Another one at the same time does not make it faster. */
	@GameTest(maxTicks = 120)
	public void warpedSporesPushYouBack(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, new Vec3(-1.5, 2.0, -1.5));
		lord.setNoGravity(true);
		// Once it has lived for a tick it knows that it is on the ground.
		Mob[] victim = {corner(helper, lord)};
		Vec3 before = victim[0].position();
		double[] top = {0.0};
		helper.onEachTick(() -> top[0] = Math.max(top[0], victim[0].getY() - before.y));
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			helper.assertTrue(victim[0].onGround(), "It does not stand");
			push(helper, lord, victim[0], ShroomlordSpore.PUSH);
		}).thenIdle(30).thenExecute(() -> {
			checkPush(helper, victim[0], before, top[0]);
			victim[0].discard();
			victim[0] = corner(helper, lord);
			top[0] = 0.0;
			push(helper, lord, victim[0], ShroomlordSpore.PUSH_IN_AIR);
		}).thenIdle(30).thenExecute(() -> {
			checkPush(helper, victim[0], before, top[0]);
			victim[0].discard();
			// He is outside of the room, where nobody cleans up.
			lord.discard();
		}).thenSucceed();
	}

	/** Over the boat and away from him, and it does not get in again on the way. */
	@GameTest(maxTicks = 60)
	public void warpedSporesThrowYouOutOfABoat(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, new Vec3(-1.5, 2.0, -1.5));
		lord.setNoGravity(true);
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(1.6, 2.0, 1.6));
		// It looks at him, and who gets out steps forward.
		boat.setYRot(135.0F);
		Mob victim = corner(helper, lord);
		victim.setYRot(135.0F);
		helper.assertTrue(victim.startRiding(boat, true, true), "It can't sit in a boat");
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			helper.assertTrue(victim.getVehicle() == boat, "It does not sit in the boat");
			shoot(helper, lord, MushroomType.WARPED, new Vec3(1.6, 4.8, 1.6), new Vec3(0.0, -1.0, 0.0));
			helper.assertTrue(!victim.isPassenger(), "It sits in " + victim.getVehicle());
		}).thenIdle(30).thenExecute(() -> {
			Vec3 way = victim.position().subtract(boat.position());
			System.out.println("SHROOMLORD a warped spore pushed the husk " + way + " away from its boat");
			helper.assertTrue(!victim.isPassenger(), "It got in again");
			helper.assertTrue(way.horizontalDistance() > 5.0 && way.x > 0.0 && Math.abs(way.x - way.z) < 1.0, "It was pushed " + way);
			lord.discard();
			victim.discard();
		}).thenSucceed();
	}

	/** The longest way through a room goes from one corner to the other. */
	private static Mob corner(GameTestHelper helper, Shroomlord lord) {
		Mob victim = put(helper, EntityTypes.HUSK, new Vec3(1.2, 2.0, 1.2));
		victim.removeFreeWill();
		lord.setTarget(victim);
		return victim;
	}

	private static void push(GameTestHelper helper, Shroomlord lord, Mob victim, double expected) {
		for (int i = 0; i < 3; i++) {
			// Behind it, so that the burst alone would throw it the other way.
			shoot(helper, lord, MushroomType.WARPED, new Vec3(2.0, 4.8, 2.0), new Vec3(0.0, -1.0, 0.0));
			Vec3 speed = victim.getDeltaMovement();
			helper.assertTrue(Math.abs(speed.horizontalDistance() - expected) < 0.01 && Math.abs(speed.x - speed.z) < 0.01 && speed.x > 0.0 && Math.abs(speed.y - ShroomlordSpore.LIFT) < 0.01,
					"After " + (i + 1) + " spores it flies with " + speed);
		}
	}

	private static void checkPush(GameTestHelper helper, Mob victim, Vec3 before, double top) {
		Vec3 way = victim.position().subtract(before);
		System.out.println("SHROOMLORD a warped spore pushed the husk " + way.horizontalDistance() + " blocks back and " + top + " up, " + way + ", and did " + lost(victim) + " damage");
		helper.assertTrue(way.horizontalDistance() > 6.0 && way.horizontalDistance() < 8.0 && Math.abs(way.x - way.z) < 0.1, "It was pushed " + way);
		helper.assertTrue(top > 0.5 && top < 1.5 && Math.abs(way.y) < 0.01, "It was thrown " + top + " blocks up");
		helper.assertTrue(lost(victim) == 0.0F, "The fall did " + lost(victim) + " damage");
	}

	/** Knockback resistance holds, bosses don't move, and nobody stays in a boat. */
	@GameTest
	public void someHoldAgainstWarpedSpores(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, new Vec3(1.2, 2.0, 1.2));
		double[] resistance = {0.0, 0.4, 1.0};

		for (double share : resistance) {
			Mob victim = put(helper, EntityTypes.HUSK, new Vec3(5.5, 2.0, 5.5));
			victim.removeFreeWill();
			victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(share);
			lord.setTarget(victim);
			shoot(helper, lord, MushroomType.WARPED, new Vec3(5.5, 4.8, 5.5), new Vec3(0.0, -1.0, 0.0));
			double speed = victim.getDeltaMovement().horizontalDistance();
			helper.assertTrue(lost(victim) > 0.0F && Math.abs(speed - ShroomlordSpore.PUSH_IN_AIR * (1.0 - share)) < 0.01, "With a knockback resistance of " + share + " it flies with " + speed);
			victim.discard();
		}

		Mob boss = put(helper, EntityTypes.BREEZE, new Vec3(5.5, 2.0, 5.5));
		boss.setNoAi(true);
		boss.setDeltaMovement(Vec3.ZERO);
		lord.setTarget(boss);
		// Right beside it, so that only the wind could move it, and not the damage.
		shoot(helper, lord, MushroomType.WARPED, new Vec3(6.6, 4.8, 6.6), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(boss.getDeltaMovement().horizontalDistance() < 0.01, "A breeze is pushed with " + boss.getDeltaMovement());
		boss.discard();

		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(5.5, 2.0, 5.5));
		Mob rider = put(helper, EntityTypes.HUSK, new Vec3(5.5, 2.0, 5.5));
		rider.removeFreeWill();
		lord.setTarget(rider);
		helper.assertTrue(rider.startRiding(boat, true, true), "It can't sit in a boat");
		shoot(helper, lord, MushroomType.WARPED, new Vec3(5.5, 4.8, 5.5), new Vec3(0.0, -1.0, 0.0));
		helper.assertTrue(!rider.isPassenger() && Math.abs(rider.getDeltaMovement().horizontalDistance() - ShroomlordSpore.PUSH_IN_AIR) < 0.01, "It sits in " + rider.getVehicle() + " and flies with " + rider.getDeltaMovement());
		helper.succeed();
	}

	/** Swells, and shoots three, or five when he is angry, all of the kind that his spots shone in. */
	@GameTest(maxTicks = 60)
	public void heSwellsAndShoots(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 6.8));
		Shroomlord lord = statue(helper, new Vec3(3.5, 2.0, 1.2));
		lord.setTarget(victim);
		Set<Integer> spores = new HashSet<>();
		Set<MushroomType> kinds = new HashSet<>();
		helper.onEachTick(() -> all(helper, ShroomlordSpore.class).forEach(spore -> {
			spores.add(spore.getId());
			kinds.add(spore.getKind());
		}));
		lord.charge(MushroomType.CRIMSON);
		helper.startSequence().thenIdle(8).thenExecute(() -> helper.assertTrue(spores.isEmpty() && lord.getAct() == Act.CHARGING, "He shoots too soon"))
				.thenIdle(17).thenExecute(() -> {
					helper.assertTrue(spores.size() == 3 && kinds.equals(Set.of(MushroomType.CRIMSON)), "He shot " + spores.size() + " of " + kinds);
					helper.assertTrue(lost(victim) >= ShroomlordSpore.DAMAGE && victim.getRemainingFireTicks() > 0, "He missed: " + lost(victim));
					helper.assertTrue(lord.getAct() == Act.NONE, "He still does " + lord.getAct());
					spores.clear();
					kinds.clear();
					lord.setHealth(health(0.5F) - 1.0F);
					lord.charge(MushroomType.BROWN);
				}).thenIdle(25).thenExecute(() -> helper.assertTrue(spores.size() == 5 && kinds.equals(Set.of(MushroomType.BROWN)), "Angry he shot " + spores.size() + " of " + kinds))
				.thenSucceed();
	}

	@GameTest
	public void neverTheSameSporesTwice(GameTestHelper helper) {
		Shroomlord lord = statue(helper, MIDDLE);
		Set<MushroomType> seen = new HashSet<>();

		for (int i = 0; i < 200; i++) {
			MushroomType before = lord.getSporeKind();
			MushroomType next = lord.pickSpores();
			helper.assertTrue(next != before, "Twice " + next);
			lord.charge(next);
			seen.add(next);
		}

		helper.assertTrue(seen.size() == MushroomType.values().length, "Only " + seen);
		helper.succeed();
	}

	// His green spores

	/** They come once, when a quarter of his health is left, reach everyone who isn't behind a wall, and hurt those most who are close. */
	@GameTest(maxTicks = 160)
	public void greenSporesBurstOutOnce(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(6, 2, 0, 6, 6, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Shroomlord lord = statue(helper, new Vec3(2.0, 2.0, 2.0));
		Mob close = dummy(helper, EntityTypes.VILLAGER, new Vec3(4.0, 2.0, 2.0));
		Mob further = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.0, 2.0, 7.3));
		Mob behind = dummy(helper, EntityTypes.VILLAGER, new Vec3(7.5, 2.0, 2.0));
		Mob friend = dummy(helper, EntityTypes.HUSK, new Vec3(4.0, 2.0, 5.0));
		lord.setHealth(health(Shroomlord.BURST_HEALTH) + 1.0F);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			helper.assertTrue(lord.getAct() == Act.NONE, "He can't wait");
			lord.setHealth(health(Shroomlord.BURST_HEALTH));
		}).thenIdle(10).thenExecute(() -> helper.assertTrue(lord.getAct() == Act.BURSTING && !close.hasEffect(MobEffects.NAUSEA), "He does " + lord.getAct()))
				// He takes his time.
				.thenIdle(Shroomlord.BURST_TICK - 14).thenExecute(() -> helper.assertTrue(lord.getAct() == Act.BURSTING && !close.hasEffect(MobEffects.NAUSEA), "Too early, he does " + lord.getAct()))
				.thenIdle(Shroomlord.SPREADING_TICKS + 6).thenExecute(() -> {
					for (Mob victim : List.of(close, further)) {
						MobEffectInstance nausea = victim.getEffect(MobEffects.NAUSEA);
						helper.assertTrue(nausea != null && nausea.getAmplifier() == 0 && nausea.getDuration() > Shroomlord.NAUSEA - 20, "Nausea: " + nausea + ", lost " + lost(victim));
					}

					helper.assertTrue(!behind.hasEffect(MobEffects.NAUSEA) && !friend.hasEffect(MobEffects.NAUSEA) && lost(behind) == 0.0F && lost(friend) == 0.0F, "It goes through walls, or reaches his friends");
					System.out.println("SHROOMLORD the green spores did " + lost(close) + " damage close to him, and " + lost(further) + " further away");
					helper.assertTrue(lost(close) <= Shroomlord.MOST_BURST_DAMAGE && lost(close) > lost(further) + 0.5F && lost(further) >= Shroomlord.LEAST_BURST_DAMAGE, "They did " + lost(close) + " and " + lost(further) + " damage");
				}).thenIdle(20).thenExecute(() -> {
					helper.assertTrue(lord.getAct() == Act.NONE, "He never stops");
					close.removeAllEffects();
				}).thenIdle(45).thenExecute(() -> {
					helper.assertTrue(lord.getAct() == Act.NONE && !close.hasEffect(MobEffects.NAUSEA), "It happens again");
					Shroomlord loaded = reload(helper, lord);
					loaded.tick();
					loaded.tick();
					helper.assertTrue(loaded.getHealth() == health(Shroomlord.BURST_HEALTH) && loaded.getAct() == Act.NONE, "It happens again after loading");
				}).thenSucceed();
	}

	/** If something keeps him from it, he tries again. */
	@GameTest(maxTicks = 100)
	public void nothingKeepsTheGreenSporesIn(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, MIDDLE);
		lord.start(Act.SMASHING);
		lord.setHealth(30.0F);
		helper.startSequence().thenIdle(18).thenExecute(() -> helper.assertTrue(lord.getAct() == Act.SMASHING, "He doesn't finish his attack"))
				.thenIdle(12).thenExecute(() -> {
					helper.assertTrue(lord.getAct() == Act.BURSTING, "He does " + lord.getAct());
					// Too early for the spores.
					Shroomlord loaded = reload(helper, lord);
					loaded.tick();
					loaded.tick();
					helper.assertTrue(loaded.getAct() == Act.BURSTING, "After loading he does " + loaded.getAct());
				}).thenSucceed();
	}

	// His fists

	@GameTest(maxTicks = 40)
	public void hisFistsHitHard(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 5.0));
		Shroomlord lord = statue(helper, new Vec3(3.5, 2.0, 2.5));
		lord.setTarget(victim);
		lord.start(Act.SMASHING);
		helper.startSequence().thenIdle(9).thenExecute(() -> helper.assertTrue(lost(victim) == 0.0F, "He hits before his fists are down"))
				.thenIdle(6).thenExecute(() -> {
					helper.assertTrue(Math.abs(lost(victim) - Shroomlord.DAMAGE) <= Shroomlord.DAMAGE_SPREAD, "He did " + lost(victim) + " damage");
					helper.assertTrue(victim.getDeltaMovement().y <= 0.0, "Nothing moves an iron golem, but he threw it up");
					// Whoever gets away in time is not hit.
					victim.setHealth(victim.getMaxHealth());
					victim.snapTo(helper.absoluteVec(new Vec3(3.5, 2.0, 7.2)));
					lord.start(Act.NONE);
					lord.start(Act.SMASHING);
				}).thenIdle(18).thenExecute(() -> helper.assertTrue(lost(victim) == 0.0F, "He hits someone too far away")).thenSucceed();
	}

	/** A bit like an iron golem, but not as high. */
	@GameTest(maxTicks = 80)
	public void hisFistsThrowYouUp(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob victim = put(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 5.0));
		victim.removeFreeWill();
		victim.setHealth(victim.getMaxHealth());
		Shroomlord lord = statue(helper, new Vec3(3.5, 2.0, 2.5));
		lord.setTarget(victim);
		lord.start(Act.SMASHING);
		double ground = victim.getY();
		double[] top = {0.0};
		Set<Float> hits = new HashSet<>();
		helper.onEachTick(() -> top[0] = Math.max(top[0], victim.getY() - ground));
		helper.startSequence().thenIdle(40).thenExecute(() -> {
			System.out.println("SHROOMLORD his fists threw the husk " + top[0] + " blocks up, and did " + lost(victim) + " damage");
			helper.assertTrue(lost(victim) > 0.0F && top[0] > 1.3 && top[0] < 3.0, "It was thrown " + top[0] + " blocks up, and lost " + lost(victim));
			victim.discard();
			Mob golem = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 5.0));
			lord.setTarget(golem);

			for (int i = 0; i < 10; i++) {
				golem.setHealth(golem.getMaxHealth());
				golem.damageCooldownTime = 0;
				lord.start(Act.NONE);
				lord.start(Act.SMASHING);

				for (int tick = 0; tick < Shroomlord.HIT_TICK; tick++) {
					lord.tick();
				}

				helper.assertTrue(Math.abs(lost(golem) - Shroomlord.DAMAGE) <= Shroomlord.DAMAGE_SPREAD, "He did " + lost(golem) + " damage");
				hits.add(lost(golem));
			}

			helper.assertTrue(hits.size() > 5, "He always hits equally hard: " + hits);
		}).thenSucceed();
	}

	/** The game does not lift anybody by itself, or tell them how fast they fly, if something else has just hurt them. */
	@GameTest
	public void hisFistsThrowUpThePoisonedToo(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		// The game's own test players can't be attacked, but it is the same for everybody.
		Mob victim = put(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 5.0));
		victim.removeFreeWill();
		victim.setHealth(victim.getMaxHealth());
		victim.setOnGround(true);
		Shroomlord lord = statue(helper, new Vec3(3.5, 2.0, 2.5));
		lord.setTarget(victim);
		lord.start(Act.SMASHING);

		for (int tick = 0; tick < Shroomlord.HIT_TICK; tick++) {
			if (tick == Shroomlord.HIT_TICK - 2) {
				victim.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 1.0F);
				helper.assertTrue(lost(victim) == 1.0F, "The poison took " + lost(victim));
				victim.setDeltaMovement(Vec3.ZERO);
				victim.syncVelocity = false;
			}

			lord.tick();
		}

		helper.assertTrue(lost(victim) > 4.0F && victim.getDeltaMovement().y > 0.6 && victim.syncVelocity,
				"Lost " + lost(victim) + ", flies with " + victim.getDeltaMovement() + ", and " + (victim.syncVelocity ? "knows it" : "does not know it"));
		helper.succeed();
	}

	/** Goals only begin and end in every second tick. What he has just begun must not be replaced by something else in between. */
	@GameTest
	public void heFinishesWhatHeBegins(GameTestHelper helper) {
		floor(helper, Blocks.STONE);

		for (int odd = 0; odd < 2; odd++) {
			Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 5.0));
			victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
			victim.setHealth(1000.0F);
			Shroomlord lord = fighter(helper, new Vec3(3.5, 2.0, 2.5), victim);
			// Both of his attacks are ready, and all of this happens in one tick of the world.
			lord.tickCount = 1000 + (lord.getId() + odd) % 2;
			Act act = Act.NONE;
			float time = 0.0F;
			int smashes = 0;
			int charges = 0;

			for (int i = 0; i < 160; i++) {
				lord.tickCount++;
				lord.tick();
				Act now = lord.getAct();

				if (now != act) {
					helper.assertTrue(act != Act.SMASHING || time >= Act.SMASHING.ticks - 1, "After " + time + " ticks of smashing he does " + now + ", odd: " + odd);
					helper.assertTrue(act != Act.CHARGING || now == Act.SHOOTING, "He swells, and then he does " + now + ", odd: " + odd);
					smashes += now == Act.SMASHING ? 1 : 0;
					charges += now == Act.CHARGING ? 1 : 0;
					act = now;
				}

				time = lord.getActTime(0.0F);
			}

			lord.discard();
			victim.discard();
			all(helper, ShroomlordSpore.class).forEach(Entity::discard);
			helper.assertTrue(smashes >= 2 && charges >= 1, "In 160 ticks he smashed " + smashes + " times and shot " + charges + " times, odd: " + odd);
		}

		helper.succeed();
	}

	/** By himself: walks to his enemy, smashes, and shoots several kinds of spores. */
	@GameTest(maxTicks = 320, padding = 8)
	public void heFights(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(6.4, 2.0, 6.4));
		victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		victim.setHealth(1000.0F);
		Shroomlord lord = fighter(helper, new Vec3(1.4, 2.0, 1.4), victim);
		Set<MushroomType> kinds = new HashSet<>();
		int[] smashes = {0};
		int[] stopped = {0};
		int[] charges = {0};
		Act[] last = {Act.NONE};
		float[] time = {0.0F};
		helper.onEachTick(() -> {
			Act act = lord.getAct();
			// Nothing that he does moves it.
			victim.snapTo(helper.absoluteVec(new Vec3(6.4, 2.0, 6.4)));

			if (act != last[0]) {
				// Only those count in which his fists came down.
				if (last[0] == Act.SMASHING && time[0] >= Shroomlord.HIT_TICK) {
					smashes[0]++;
				} else if (last[0] == Act.SMASHING) {
					stopped[0]++;
				}

				if (act == Act.CHARGING) {
					charges[0]++;
					kinds.add(lord.getSporeKind());
				}

				last[0] = act;
			}

			time[0] = lord.getActTime(0.0F);
		});
		helper.startSequence().thenIdle(300).thenExecute(() -> {
			System.out.println("SHROOMLORD in 300 ticks he smashed " + smashes[0] + " times, shot " + charges[0] + " times, " + kinds + ", and did " + lost(victim) + " damage");
			helper.assertTrue(smashes[0] >= 3 && stopped[0] == 0, "He only smashed " + smashes[0] + " times, and stopped " + stopped[0] + " times before he hit");
			helper.assertTrue(charges[0] >= 2 && charges[0] <= 4 && kinds.size() >= 2, "He shot " + charges[0] + " times: " + kinds);
			helper.assertTrue(lost(lord) == 0.0F, "He hurt himself");
			lord.discard();
		}).thenSucceed();
	}

	// Digging

	/** A wall without a door does not help. */
	@GameTest(maxTicks = 320, padding = 8)
	public void heDigsBelowWalls(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 2, 4, 7, 7, 4).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(1.0, 2.0, 6.6));
		Shroomlord lord = fighter(helper, new Vec3(4.5, 2.0, 1.5), victim);
		double wall = helper.absoluteVec(new Vec3(0.0, 0.0, 4.5)).z;
		Map<BlockPos, BlockState> before = blocks(helper);
		int[] sank = {-1};
		boolean[] hurt = {false};
		long start = helper.getLevel().getGameTime();
		helper.onEachTick(() -> {
			if (lord.getAct() == Act.SINKING) {
				if (sank[0] < 0) {
					sank[0] = (int) (helper.getLevel().getGameTime() - start);
				}

				hurt[0] |= lord.hurtServer(helper.getLevel(), helper.getLevel().damageSources().magic(), 1.0F);
			}
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(lord.getAct() == Act.RISING, "He does not dig, but " + lord.getAct())).thenExecute(() -> {
			helper.assertTrue(sank[0] >= Shroomlord.PATIENCE - 5 && sank[0] <= Shroomlord.PATIENCE + 60, "He sank after " + sank[0] + " ticks");
			helper.assertTrue(!hurt[0], "He can be hurt in the ground");
			helper.assertTrue(lord.getZ() > wall && helper.getLevel().noCollision(lord), "He came out at " + lord.position());
			helper.assertTrue(before.equals(blocks(helper)), "He broke something");
		}).thenWaitUntil(() -> helper.assertTrue(lost(victim) > 0.0F, "He does not fight on")).thenExecute(() -> {
			lord.discard();
			victim.discard();
		}).thenSucceed();
	}

	/** Whoever sits in a tiny room is safe there, and he does not get stuck in the wall. */
	@GameTest(maxTicks = 260, padding = 8)
	public void heStaysWithoutAPlace(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(5, 2, 5, 7, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), pos.getX() == 6 && pos.getZ() == 6 && pos.getY() < 4 ? Blocks.AIR : Blocks.STONE));
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(6.5, 2.0, 6.5));
		Shroomlord lord = fighter(helper, new Vec3(2.0, 2.0, 2.0), victim);
		boolean[] sank = {false};
		helper.onEachTick(() -> sank[0] |= lord.getAct() == Act.SINKING);
		helper.startSequence().thenIdle(220).thenExecute(() -> {
			helper.assertTrue(!sank[0], "He digs for nothing");
			helper.assertTrue(lost(victim) == 0.0F && helper.getLevel().noCollision(lord), "He hit someone through a wall");
			lord.discard();
		}).thenSucceed();
	}

	/** Only what belongs to mushrooms and plants, and only if monsters may break things at all. */
	@GameTest(maxTicks = 200, padding = 8)
	public void heTearsDownMushrooms(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		GameRules rules = level.getGameRules();
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		BlockPos.betweenClosed(0, 2, 4, 7, 7, 4).forEach(pos -> helper.setBlock(pos.immutable(), pos.getX() < 2 ? Blocks.OAK_PLANKS.defaultBlockState()
				: pos.getY() < 4 ? Blocks.MUSHROOM_STEM.defaultBlockState() : pos.getY() == 4 ? leaves : Blocks.RED_MUSHROOM_BLOCK.defaultBlockState()));
		int planks = count(helper, Blocks.OAK_PLANKS);
		int stems = count(helper, Blocks.MUSHROOM_STEM);
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(4.0, 2.0, 7.0));
		Shroomlord lord = fighter(helper, new Vec3(4.0, 2.0, 2.0), victim);
		boolean bumped = false;
		// All in one tick, or other tests would notice the rule.
		rules.set(GameRules.MOB_GRIEFING, false, level.getServer());

		for (int i = 0; i < 60; i++) {
			lord.tick();
			bumped |= lord.horizontalCollision;
		}

		rules.set(GameRules.MOB_GRIEFING, true, level.getServer());
		helper.assertTrue(count(helper, Blocks.MUSHROOM_STEM) == stems, "He breaks things although he may not");
		System.out.println("SHROOMLORD bumped into the wall within 60 ticks: " + bumped);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(count(helper, Blocks.MUSHROOM_STEM) < stems, "He is stopped by mushrooms")).thenIdle(20).thenExecute(() -> {
			helper.assertTrue(count(helper, Blocks.OAK_PLANKS) == planks && count(helper, Blocks.STONE) == 128, "He breaks more than he should");
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "He left " + all(helper, ItemEntity.class));
			lord.discard();
			victim.discard();
		}).thenSucceed();
	}

	// His end

	/** He falls apart for two seconds, and only then he leaves something behind. The loot table is made by others. */
	@GameTest(maxTicks = 100)
	public void heFallsApart(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, new Vec3(0.8, 2.0, 0.8));
		Shroomlord lord = statue(helper, MIDDLE);
		lord.hurtServer(level, level.damageSources().playerAttack(player), 10000.0F);
		helper.assertTrue(lord.isDeadOrDying(), "He is still alive");
		List<Integer> experience = new ArrayList<>();
		Set<Integer> orbs = new HashSet<>();
		helper.onEachTick(() -> all(helper, ExperienceOrb.class).forEach(orb -> {
			if (orbs.add(orb.getId())) {
				experience.add(orb.getValue());
			}
		}));
		helper.startSequence().thenIdle(Shroomlord.DEATH_TICKS - 5).thenExecute(() ->
				helper.assertTrue(!lord.isRemoved() && all(helper, ItemEntity.class).isEmpty() && orbs.isEmpty(), "It is over too soon"))
				.thenIdle(10).thenExecute(() -> {
					helper.assertTrue(lord.isRemoved(), "He is still there");
					// Two of the same size can melt into one, which only shows the value of one of them.
					int sum = experience.stream().mapToInt(Integer::intValue).sum();
					helper.assertTrue(sum >= 47 && sum <= 50, "Experience: " + experience);
					ResourceKey<?> table = lord.getLootTable().orElseThrow();
					helper.assertTrue(table.identifier().equals(QualityOfLife.id("entities/shroomlord")), "He drops " + table);
					List<ItemEntity> drops = all(helper, ItemEntity.class);
					helper.assertTrue(drops.stream().filter(drop -> drop.getItem().is(Shrooms.SPORE_CHESTPLATE)).mapToInt(drop -> drop.getItem().getCount()).sum() == 1, "He dropped " + drops);
					drops.forEach(Entity::discard);
					all(helper, ExperienceOrb.class).forEach(Entity::discard);
					player.discard();
				}).thenSucceed();
	}

	/** No matter how he dies, and even if the game is closed meanwhile. */
	@GameTest(maxTicks = 100)
	public void heAlwaysDropsTheChestplate(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord first = statue(helper, new Vec3(2.0, 2.0, 3.5));
		first.kill(helper.getLevel());
		helper.startSequence().thenIdle(15).thenExecute(() -> {
			Shroomlord second = reload(helper, first);
			helper.assertTrue(second.isDeadOrDying(), "He came back to life");
			helper.getLevel().addFreshEntity(second);
		}).thenIdle(Shroomlord.DEATH_TICKS).thenExecute(() -> {
			List<ItemEntity> drops = all(helper, ItemEntity.class);
			helper.assertTrue(all(helper, Shroomlord.class).isEmpty(), "He is still there");
			helper.assertTrue(drops.stream().filter(drop -> drop.getItem().is(Shrooms.SPORE_CHESTPLATE)).count() == 1, "He dropped " + drops);
			drops.forEach(Entity::discard);
		}).thenSucceed();
	}

	@GameTest
	public void heDropsBallsOfAllKinds(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Shroomlord lord = statue(helper, MIDDLE);
		LootTable table = level.getServer().reloadableRegistries().getLootTable(lord.getLootTable().orElseThrow());
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, lord).withParameter(LootContextParams.ORIGIN, lord.position())
				.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic()).create(LootContextParamSets.ENTITY);
		Map<Item, Set<Integer>> counts = new HashMap<>();

		for (int i = 0; i < 200; i++) {
			List<ItemStack> drops = table.getRandomItems(params);
			helper.assertTrue(drops.size() == 7, "He drops " + drops);
			drops.forEach(stack -> counts.computeIfAbsent(stack.getItem(), item -> new HashSet<>()).add(stack.getCount()));
		}

		Map<Item, Set<Integer>> expected = new HashMap<>(Map.of(Shrooms.SPORE_CHESTPLATE, Set.of(1), Items.RED_MUSHROOM, Set.of(3, 4, 5, 6), Items.BROWN_MUSHROOM, Set.of(3, 4, 5, 6)));
		Mushrooms.SPORE_BALLS.values().forEach(ball -> expected.put(ball, Set.of(2, 3, 4)));
		System.out.println("MEASURED in 200 times the shroomlord drops so many of each: " + counts);
		helper.assertTrue(counts.equals(expected), "He drops " + counts);
		lord.discard();
		helper.succeed();
	}

	/** Everything has a name and a picture, and the spawn egg makes him. */
	@GameTest(maxTicks = 40)
	public void theEggGrows(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();

		for (String file : List.of("items/shroomlord_spawn_egg", "models/item/shroomlord_spawn_egg")) {
			helper.assertTrue(ShroomlordTest.class.getResource("/assets/quality_of_life/" + file + ".json") != null, "There is no " + file);
		}

		Entity made = Shrooms.SHROOMLORD.spawn(level, helper.absolutePos(new BlockPos(3, 2, 3)), EntitySpawnReason.SPAWN_ITEM_USE);
		helper.assertTrue(made instanceof Shroomlord lord && lord.getAct() == Act.AWAKENING, "The egg made " + made);
		helper.assertTrue(BuiltInRegistries.ITEM.containsKey(QualityOfLife.id("shroomlord_spawn_egg")), "There is no egg");
		made.discard();
		helper.succeed();
	}
}
