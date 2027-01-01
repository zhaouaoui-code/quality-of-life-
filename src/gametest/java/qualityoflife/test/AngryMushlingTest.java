package qualityoflife.test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.AngryMushling;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shroomlord.Act;
import qualityoflife.shroom.ShroomlordSpore;
import qualityoflife.shroom.Shrooms;

/** Tests of the mushlings that the shroomlord calls. */
public class AngryMushlingTest {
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
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** One that stays where it is. */
	private static AngryMushling put(GameTestHelper helper, MushroomType kind, Vec3 pos) {
		AngryMushling mushling = put(helper, Shrooms.ANGRY_MUSHLINGS.get(kind), pos);
		mushling.setNoAi(true);
		return mushling;
	}

	/** Lets them move, but not to players in the rooms of other tests. */
	private static void letGo(AngryMushling mushling) {
		mushling.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8.0);
		mushling.setNoAi(false);
	}

	/** One who only does what he is told. */
	private static Shroomlord statue(GameTestHelper helper, Vec3 pos) {
		Shroomlord lord = put(helper, Shrooms.SHROOMLORD, pos);
		lord.setNoAi(true);
		return lord;
	}

	/** One who fights, but does not look for players in the rooms of other tests. */
	private static Shroomlord fighter(GameTestHelper helper, Vec3 pos, LivingEntity target) {
		Shroomlord lord = put(helper, Shrooms.SHROOMLORD, pos);
		lord.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8.0);
		lord.setTarget(target);
		helper.assertTrue(lord.getTarget() == target, "He does not go after " + target);
		return lord;
	}

	/**
	 * Someone who takes a lot, and does not heal by himself. The game makes its own players for tests the same way, but these always
	 * count as creative, so that nobody goes after them.
	 */
	static ServerPlayer player(GameTestHelper helper, Vec3 pos) {
		ServerLevel level = helper.getLevel();
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "fighter"), false);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(pos), 0.0F, 0.0F);
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		player.setHealth(1000.0F);
		player.getFoodData().setFoodLevel(10);
		// Or nothing could hurt them for the first seconds.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		helper.assertTrue(player.level() == level && !player.isCreative() && player.canBeSeenAsEnemy(), "Nobody would go after this player");
		return player;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	/** Lets him call some at once, without waiting for the world. They stay where they are. */
	private static List<AngryMushling> call(GameTestHelper helper, Shroomlord lord) {
		List<AngryMushling> before = all(helper, AngryMushling.class);
		lord.start(Act.CALLING);

		for (int i = 0; i < Shroomlord.CALL_TICK; i++) {
			lord.tick();
		}

		List<AngryMushling> called = all(helper, AngryMushling.class);
		called.removeAll(before);
		called.forEach(mushling -> mushling.setNoAi(true));
		return called;
	}

	/** Lets him fight for so many of his ticks, in only one of the world. Returns after how many he began to call mushlings. */
	private static List<Integer> fight(GameTestHelper helper, Shroomlord lord, int ticks) {
		return fight(helper, lord, ticks, act -> act == Act.CALLING);
	}

	private static List<Integer> fight(GameTestHelper helper, Shroomlord lord, int ticks, Predicate<Act> wanted) {
		List<Integer> starts = new ArrayList<>();
		Act act = lord.getAct();

		for (int i = 1; i <= ticks; i++) {
			lord.tickCount++;
			lord.tick();

			if (lord.getAct() != act) {
				act = lord.getAct();

				if (wanted.test(act)) {
					starts.add(i);
				}
			}
		}

		all(helper, ShroomlordSpore.class).forEach(Entity::discard);
		return starts;
	}

	private static <T extends Entity> T reload(GameTestHelper helper, T entity, int older) {
		ServerLevel level = helper.getLevel();
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		entity.saveWithoutId(output);
		entity.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
		CompoundTag saved = output.buildResult();

		if (older > 0) {
			saved.putLong("start", saved.getLongOr("start", 0L) - older);
		}

		@SuppressWarnings("unchecked")
		T loaded = (T) entity.getType().create(level, EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
		level.addFreshEntity(loaded);
		return loaded;
	}

	private static boolean withers(AngryMushling mushling) {
		return mushling.getTime(0.0F) >= AngryMushling.LIFETIME;
	}

	// How they come

	/** Three or four, not all of the same kind, on solid ground, and neither in lava nor behind a wall or a fence. */
	@GameTest
	public void theyGrowAroundHim(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(1, 1, 3, 1, 1, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.LAVA));
		BlockPos.betweenClosed(3, 0, 1, 4, 1, 1).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		BlockPos.betweenClosed(6, 2, 0, 6, 3, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		BlockPos.betweenClosed(0, 2, 6, 5, 2, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OAK_FENCE));
		helper.setBlock(new BlockPos(5, 2, 2), Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Shroomlord lord = statue(helper, MIDDLE);
		Set<Integer> counts = new HashSet<>();
		Set<MushroomType> kinds = new HashSet<>();

		for (int round = 0; round < 24; round++) {
			List<AngryMushling> called = call(helper, lord);
			Set<MushroomType> together = new HashSet<>();
			Set<BlockPos> places = new HashSet<>();

			for (AngryMushling mushling : called) {
				Vec3 place = helper.relativeVec(mushling.position());
				double distance = place.subtract(MIDDLE).horizontalDistance();
				helper.assertTrue(distance >= Shroomlord.MIN_CALL && distance <= Shroomlord.MAX_CALL && Math.abs(place.y - 2.0) <= 1.0, "One is " + distance + " blocks away, at " + place);
				helper.assertTrue(level.noCollision(mushling) && !level.containsAnyLiquid(mushling.getBoundingBox()), "One is stuck at " + place);
				BlockPos ground = mushling.blockPosition().below();
				helper.assertTrue(level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP), "One is in the air at " + place);
				helper.assertTrue(place.x < 6.0 && place.z < 6.0, "One is behind the wall or the fence at " + place);
				together.add(mushling.mushroom);
				places.add(mushling.blockPosition());
			}

			helper.assertTrue(called.size() >= Shroomlord.MIN_MUSHLINGS && called.size() <= Shroomlord.MAX_MUSHLINGS, called.size() + " came");
			helper.assertTrue(together.size() > 1 && places.size() == called.size(), "Kinds: " + together + ", places: " + places);
			counts.add(called.size());
			kinds.addAll(together);
			called.forEach(Entity::discard);
		}

		helper.assertTrue(counts.size() == 2 && kinds.size() == MushroomType.values().length, "There were always " + counts + " of " + kinds);
		helper.succeed();
	}

	/** Not in the first seconds, never while some of the last ones are left, and not often. */
	@GameTest(padding = 8)
	public void heCallsThemNowAndThen(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper, new Vec3(5.5, 2.0, 5.5));
		Shroomlord lord = fighter(helper, new Vec3(2.0, 2.0, 2.0), player);
		List<Integer> first = fight(helper, lord, 1000);
		helper.assertTrue(first.size() == 1 && first.getFirst() >= Shroomlord.FIRST_CALL && first.getFirst() <= Shroomlord.FIRST_CALL + 80, "He called after " + first + " ticks");
		List<AngryMushling> called = all(helper, AngryMushling.class);
		helper.assertTrue(called.size() >= Shroomlord.MIN_MUSHLINGS && called.stream().allMatch(mushling -> mushling.getTarget() == player), called + " came, and are not after him");
		// One is enough to make him wait.
		called.removeFirst().discard();
		helper.assertTrue(fight(helper, lord, 100).isEmpty(), "He called others too soon");
		called.forEach(Entity::discard);
		List<Integer> next = fight(helper, lord, 1400);
		// These are still there, so the third time never comes.
		helper.assertTrue(next.size() == 1 && next.getFirst() <= 80, "Then he called after " + next + " ticks");
		all(helper, AngryMushling.class).forEach(Entity::discard);
		int pause = fight(helper, lord, 80).size();
		helper.assertTrue(pause == 1, "He called " + pause + " times");
		all(helper, AngryMushling.class).forEach(Entity::discard);
		List<Integer> last = fight(helper, lord, Shroomlord.MAX_CALL_PAUSE + 80);
		helper.assertTrue(last.size() == 1 && last.getFirst() >= Shroomlord.MIN_CALL_PAUSE - 80, "After a pause he called after " + last + " ticks");
		System.out.println("SHROOMLORD called mushlings after " + first + ", then after " + next + ", and then after " + last + " ticks");
		all(helper, AngryMushling.class).forEach(Entity::discard);
		lord.discard();
		player.discard();
		helper.succeed();
	}

	/** He has other attacks. Nobody could stand on this ground, and against a golem they would not help. */
	@GameTest(padding = 8)
	public void heDoesSomethingElseWithoutRoom(GameTestHelper helper) {
		floor(helper, Blocks.MAGMA_BLOCK);
		ServerPlayer player = player(helper, new Vec3(5.5, 2.0, 5.5));
		Shroomlord lord = fighter(helper, new Vec3(2.0, 2.0, 2.0), player);
		helper.assertTrue(fight(helper, lord, 500).isEmpty(), "He calls them although there is no room");
		helper.assertTrue(!fight(helper, lord, 200, act -> act == Act.CHARGING || act == Act.SMASHING).isEmpty(), "He does nothing at all");
		// If the room is gone after he began, nobody comes.
		helper.assertTrue(call(helper, lord).isEmpty(), "They grow out of magma");
		lord.discard();
		player.discard();
		floor(helper, Blocks.STONE);
		Mob golem = put(helper, EntityTypes.IRON_GOLEM, new Vec3(5.5, 2.0, 5.5));
		golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		golem.setHealth(1000.0F);
		Shroomlord other = fighter(helper, new Vec3(2.0, 2.0, 2.0), golem);
		helper.assertTrue(fight(helper, other, 500).isEmpty(), "He calls them against a golem");
		other.discard();
		golem.discard();
		helper.succeed();
	}

	// What they do

	/** If somebody else hurts him while he raises his arms, they still don't go after that one. */
	@GameTest(padding = 8)
	public void theyOnlyGoAfterPlayers(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, MIDDLE);
		Mob golem = put(helper, EntityTypes.IRON_GOLEM, new Vec3(6.5, 2.0, 6.5));
		ServerPlayer player = player(helper, new Vec3(0.5, 2.0, 0.5));

		for (LivingEntity target : List.of(golem, player)) {
			lord.setTarget(target);
			helper.assertTrue(lord.getTarget() == target, "He does not go after " + target);
			List<AngryMushling> called = call(helper, lord);
			helper.assertTrue(called.size() >= Shroomlord.MIN_MUSHLINGS, called.size() + " came");
			called.forEach(mushling -> helper.assertTrue(mushling.getTarget() == (target == player ? player : null), "While he is after " + target + ", one is after " + mushling.getTarget()));
			called.forEach(Entity::discard);
		}

		lord.discard();
		golem.discard();
		player.discard();
		helper.succeed();
	}

	/** One of them alone, so that every hit counts. It waits until it has grown, and then it hits about once a second. */
	@GameTest(maxTicks = 220, padding = 8)
	public void theyRunAtPlayers(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper, new Vec3(6.2, 2.0, 6.2));
		Mob villager = put(helper, EntityTypes.VILLAGER, new Vec3(6.5, 2.0, 1.5));
		villager.setNoAi(true);
		AngryMushling mushling = put(helper, MushroomType.RED, new Vec3(1.5, 2.0, 1.5));
		letGo(mushling);
		Vec3 start = mushling.position();
		float damage = switch (helper.getLevel().getDifficulty()) {
			case PEACEFUL -> 0.0F;
			case EASY, NORMAL -> 2.0F;
			case HARD -> 3.0F;
		};
		List<Integer> hits = new ArrayList<>();
		float[] health = {player.getHealth()};
		int[] time = {0};
		helper.onEachTick(() -> {
			time[0]++;

			if (player.getHealth() < health[0]) {
				helper.assertTrue(Math.abs(health[0] - player.getHealth() - damage) < 0.01F, "It did " + (health[0] - player.getHealth()) + " damage instead of " + damage);
				hits.add(time[0]);
			}

			health[0] = player.getHealth();
		});
		helper.startSequence().thenIdle(AngryMushling.GROWTH_TICKS - 3).thenExecute(() ->
				helper.assertTrue(mushling.position().distanceTo(start) < 0.1 && hits.isEmpty(), "It does not wait until it has grown")).thenIdle(170).thenExecute(() -> {
					System.out.println("SHROOMLORD an angry mushling hit after these ticks: " + hits);
					// It looks for players and for its way only now and then, so the first hit can take a while.
					helper.assertTrue(hits.size() >= 3 && hits.getFirst() < 130, "It hit after " + hits);

					for (int i = 1; i < hits.size(); i++) {
						helper.assertTrue(hits.get(i) - hits.get(i - 1) >= 18, "It hits too fast: " + hits);
					}

					helper.assertTrue(lost(villager) == 0.0F, "It hit a villager");
					mushling.discard();
					player.discard();
				}).thenSucceed();
	}

	/** Half as far as a zombie. */
	@GameTest
	public void theyOnlyPushALittle(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mob first = put(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 5.5));
		Mob second = put(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 1.5));
		Mob zombie = put(helper, EntityTypes.HUSK, new Vec3(4.5, 2.0, 5.5));
		Mob mushling = put(helper, MushroomType.BROWN, new Vec3(4.5, 2.0, 1.5));
		zombie.doHurtTarget(helper.getLevel(), first);
		helper.assertTrue(mushling.doHurtTarget(helper.getLevel(), second) && lost(second) == 2.0F, "It did " + lost(second) + " damage");
		double usual = first.getDeltaMovement().horizontalDistance();
		double push = second.getDeltaMovement().horizontalDistance();
		helper.assertTrue(push > 0.05 && Math.abs(push - usual / 2.0) < 0.05, "It pushes with " + push + ", and a zombie with " + usual);
		zombie.discard();
		helper.succeed();
	}

	/** Neither he nor they hurt anybody of their own. */
	@GameTest(maxTicks = 80, padding = 8)
	public void theyAreOnHisSide(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Shroomlord lord = statue(helper, MIDDLE);
		List<AngryMushling> called = call(helper, lord);

		for (AngryMushling mushling : called) {
			for (MushroomType kind : List.of(MushroomType.BROWN, MushroomType.CRIMSON)) {
				ShroomlordSpore spore = new ShroomlordSpore(level, lord, kind, mushling.position().add(0.0, 2.0, 0.0));
				spore.shoot(0.0, -1.0, 0.0, (float) ShroomlordSpore.SPEED, 0.0F);
				level.addFreshEntity(spore);

				for (int i = 0; i < 10 && !spore.isRemoved(); i++) {
					spore.tick();
				}

				helper.assertTrue(spore.isRemoved(), "The spore flies on and on");
			}

			letGo(mushling);
		}

		helper.startSequence().thenIdle(60).thenExecute(() -> {
			for (AngryMushling mushling : called) {
				helper.assertTrue(lost(mushling) == 0.0F && mushling.getActiveEffects().isEmpty() && mushling.getRemainingFireTicks() <= 0, "One of them was hurt");
				helper.assertTrue(mushling.getTarget() == null, "One is after " + mushling.getTarget());
			}

			helper.assertTrue(lost(lord) == 0.0F, "They hurt him");
			lord.discard();
			called.forEach(Entity::discard);
		}).thenSucceed();
	}

	/** Nobody can farm, keep or breed them. All others are as they were. */
	@GameTest(maxTicks = 60)
	public void theyLeaveNothingBehind(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, new Vec3(0.7, 2.0, 0.7));

		for (MushroomType kind : MushroomType.values()) {
			AngryMushling mushling = put(helper, kind, new Vec3(1.5 + 1.5 * kind.ordinal(), 2.0, 5.5));
			AngryMushling other = put(helper, kind, new Vec3(1.5 + 1.5 * kind.ordinal(), 2.0, 6.5));
			Mushling ordinary = put(helper, Mushrooms.MUSHLINGS.get(kind), new Vec3(1.5 + 1.5 * kind.ordinal(), 2.0, 3.5));
			helper.assertTrue(mushling.mushroom == kind && mushling.getMaxHealth() == 6.0F && mushling.getHealth() == 6.0F, "It is " + mushling.mushroom + " and has " + mushling.getHealth());
			helper.assertTrue(ordinary.getMaxHealth() == 4.0F && !(ordinary instanceof Enemy) && ordinary.canBeLeashed() && ordinary.shouldDropExperience() && ordinary.getLootTable().isPresent(), "An ordinary one has changed");
			helper.assertTrue(!mushling.canBeLeashed() && !mushling.canUsePortal(true) && !mushling.canMate(other), "One can take it away, or breed it");
			helper.assertTrue(List.of(Items.BEETROOT, Items.WHEAT, Items.RED_MUSHROOM).stream().noneMatch(food -> mushling.isFood(new ItemStack(food))), "It eats");
			helper.assertTrue(mushling.getLootTable().isEmpty() && !mushling.getType().isAllowedInPeaceful(), "It has loot, or comes in peaceful worlds");
			ordinary.discard();
			mushling.hurtServer(level, level.damageSources().playerAttack(player), 100.0F);
			other.hurtServer(level, level.damageSources().playerAttack(player), 100.0F);
		}

		player.discard();
		helper.startSequence().thenIdle(30).thenExecute(() -> {
			helper.assertTrue(all(helper, AngryMushling.class).isEmpty(), "Some are left");
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty() && all(helper, ExperienceOrb.class).isEmpty(), "They left " + all(helper, ItemEntity.class) + " and " + all(helper, ExperienceOrb.class));
		}).thenSucceed();
	}

	/** A small one looks for a big one that it can follow. An angry one does not count. */
	@GameTest(padding = 8)
	public void smallOnesDoNotFollowThem(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Mushling small = put(helper, Mushrooms.MUSHLINGS.get(MushroomType.RED), new Vec3(1.5, 2.0, 1.5));
		small.setBaby(true);
		AngryMushling angry = put(helper, MushroomType.RED, new Vec3(6.5, 2.0, 6.5));
		BlockPos there = angry.blockPosition();
		helper.assertTrue(!there.equals(wayOf(small)), "It follows an angry one");
		angry.discard();
		Mob big = put(helper, Mushrooms.MUSHLINGS.get(MushroomType.RED), new Vec3(6.5, 2.0, 6.5));
		big.setNoAi(true);
		helper.assertTrue(there.equals(wayOf(small)), "It does not follow a big one, but goes to " + small.getNavigation().getTargetPos());
		small.discard();
		big.discard();
		helper.succeed();
	}

	/** Where someone wants to go after a while, without waiting for the world. */
	private static BlockPos wayOf(Mob mob) {
		// Then it does not walk around without a reason.
		mob.setNoActionTime(100);

		for (int i = 0; i < 30; i++) {
			mob.tickCount++;
			mob.tick();
		}

		return mob.getNavigation().getTargetPos();
	}

	// How they go

	/** Their time goes on while nobody is there. */
	@GameTest(maxTicks = 100)
	public void theyWither(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		AngryMushling young = put(helper, MushroomType.WARPED, new Vec3(1.5, 2.0, 1.5));
		AngryMushling old = reload(helper, put(helper, MushroomType.WARPED, new Vec3(5.5, 2.0, 5.5)), AngryMushling.LIFETIME - 20);
		AngryMushling forgotten = reload(helper, put(helper, MushroomType.WARPED, new Vec3(1.5, 2.0, 5.5)), 100000);
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			helper.assertTrue(forgotten.isRemoved(), "One is still there after more than an hour");
			helper.assertTrue(old.isAlive() && !withers(old), "One withers too soon");
		}).thenIdle(15).thenExecute(() -> helper.assertTrue(old.isAlive() && withers(old), "It does not wither")).thenIdle(AngryMushling.WITHER_TICKS).thenExecute(() -> {
			helper.assertTrue(old.isRemoved(), "It is still there");
			helper.assertTrue(young.isAlive() && !withers(young), "The young one is gone as well");
			helper.assertTrue(all(helper, ItemEntity.class).isEmpty() && all(helper, ExperienceOrb.class).isEmpty(), "It left something behind");
			young.discard();
		}).thenSucceed();
	}

	/** When he dies, when he disappears without dying, and when he calls others. */
	@GameTest(maxTicks = 320)
	public void theyGoWithHim(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord first = statue(helper, MIDDLE);
		List<AngryMushling> ofFirst = call(helper, first);
		Shroomlord[] second = {null};
		List<AngryMushling> before = new ArrayList<>();
		List<AngryMushling> after = new ArrayList<>();
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			helper.assertTrue(ofFirst.stream().noneMatch(AngryMushlingTest::withers), "They wither although he is there");
			first.kill(helper.getLevel());
		}).thenIdle(3).thenExecute(() -> helper.assertTrue(ofFirst.stream().allMatch(AngryMushlingTest::withers), "He is dead, and they live on"))
				.thenIdle(AngryMushling.WITHER_TICKS).thenExecute(() -> {
					helper.assertTrue(ofFirst.stream().allMatch(Entity::isRemoved), "Some are left");
					first.discard();
					second[0] = statue(helper, MIDDLE);
					before.addAll(call(helper, second[0]));
					after.addAll(call(helper, second[0]));
				}).thenIdle(3).thenExecute(() -> {
					helper.assertTrue(before.stream().allMatch(AngryMushlingTest::withers), "There are two groups at once");
					helper.assertTrue(after.size() >= Shroomlord.MIN_MUSHLINGS && after.stream().noneMatch(AngryMushlingTest::withers), "The new ones wither");
					second[0].discard();
				}).thenIdle(100).thenExecute(() -> helper.assertTrue(all(helper, AngryMushling.class).isEmpty(), "He is gone, and these are left: " + all(helper, AngryMushling.class)))
				.thenSucceed();
	}

	// Not among those that stay peaceful for a while, where no monster can come.
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 60)
	public void theyDoNotLikePeace(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		AngryMushling mushling = put(helper, MushroomType.CRIMSON, MIDDLE);
		// All in one tick, or other tests would notice.
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
		mushling.checkDespawn();
		level.getServer().setDifficulty(before, true);
		helper.assertTrue(withers(mushling), "It lives on in peace");
		helper.startSequence().thenIdle(AngryMushling.WITHER_TICKS + 3).thenExecute(() -> helper.assertTrue(mushling.isRemoved(), "It is still there")).thenSucceed();
	}

	/** The game is closed in the middle of the fight. They are still his, and he does not call others as long as they are there. */
	@GameTest(padding = 8, maxTicks = 60)
	public void heRemembersThem(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Shroomlord lord = statue(helper, MIDDLE);
		List<AngryMushling> called = new ArrayList<>(call(helper, lord));
		called.replaceAll(mushling -> reload(helper, mushling, 0));
		Shroomlord loaded = reload(helper, lord, 0);
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			helper.assertTrue(called.stream().noneMatch(AngryMushlingTest::withers), "They don't know him any more");
			ServerPlayer player = player(helper, new Vec3(6.5, 2.0, 6.5));
			loaded.setNoAi(false);
			loaded.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8.0);
			loaded.setTarget(player);
			helper.assertTrue(fight(helper, loaded, 700).isEmpty(), "He called others although these are still there");
			called.forEach(Entity::discard);
			helper.assertTrue(fight(helper, loaded, 80).size() == 1, "He does not call others when they are gone");
			all(helper, AngryMushling.class).forEach(Entity::discard);
			loaded.discard();
			player.discard();
		}).thenSucceed();
	}

	@GameTest
	public void theyHaveNames(GameTestHelper helper) {
		try (InputStream file = AngryMushlingTest.class.getResourceAsStream("/assets/quality_of_life/lang/en_us.json")) {
			String names = new String(file.readAllBytes(), StandardCharsets.UTF_8);
			Shrooms.ANGRY_MUSHLINGS.values().forEach(type -> helper.assertTrue(names.contains('"' + type.getDescriptionId() + '"'), "There is no name for " + type));
		} catch (IOException problem) {
			throw new IllegalStateException(problem);
		}

		helper.succeed();
	}
}
