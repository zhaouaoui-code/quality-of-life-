package qualityoflife.test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import qualityoflife.katana.Guard;
import qualityoflife.test.GuardTest.Defence;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.GuardTest.defender;
import static qualityoflife.test.GuardTest.guard;
import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.ground;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.lost;
import static qualityoflife.test.KatanaTest.measured;

/** When crossed katanas are let down, they throw enemies back and do nothing else to them. */
public class GuardShoveTest {
	/** From the middle of a husk to its nearest side. */
	private static final double HALF_A_HUSK = 0.3;

	/** They look to the east. */
	private static Fighter samurai(GameTestHelper helper, double x, double z) {
		return defender(helper, x, z, Defence.KATANAS);
	}

	/** The whole time of a block in a moment, so that nothing else can move anybody. */
	private static void letDown(ServerPlayer player) {
		guard(player);

		for (int i = 0; i < Guard.TICKS; i++) {
			if (!player.hasAttached(Guard.CROSSED)) {
				throw new IllegalStateException("It is over after " + i + " ticks");
			}

			Guard.tick(player);
		}

		if (player.hasAttached(Guard.CROSSED) || player.getAttachedOrElse(Guard.RESTS, 0) != Guard.REST) {
			throw new IllegalStateException("It is not over");
		}
	}

	/** It stands on the ground and only moves if something pushes it. */
	private static <T extends Mob> T still(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.setNoAi(true);
		mob.snapTo(helper.absoluteVec(pos), 90.0F, 0.0F);
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setOnGround(true);
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** It can't walk, but flies like everybody else. */
	private static Mob husk(GameTestHelper helper, Vec3 pos) {
		Mob husk = helper.spawn(EntityTypes.HUSK, pos);
		husk.setBaby(false);
		husk.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		return husk;
	}

	private static double push(Entity entity) {
		return entity.getDeltaMovement().horizontalDistance();
	}

	private static void assertUnhurt(GameTestHelper helper, LivingEntity entity, String who) {
		helper.assertTrue(lost(entity) == 0.0F && entity.hurtTime == 0 && !entity.isOnFire() && entity.getActiveEffects().isEmpty(), who + " was hurt");
		helper.assertTrue(entity.getLastHurtByMob() == null, who + " thinks that it was attacked");
	}

	// Whom it throws back

	/** Every mob that there is stands 2 blocks in front of them: first it does nothing, and then it is after the player. */
	@GameTest
	public void everyMob(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		TreeMap<String, Double> pushed = new TreeMap<>();
		Set<String> heavy = new TreeSet<>();
		Set<String> spared = new TreeSet<>();

		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (!(type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Mob)) {
				continue;
			}

			String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
			@SuppressWarnings("unchecked")
			Mob mob = still(helper, (EntityType<? extends Mob>) type, new Vec3(4.5, 1.0, 3.5));
			letDown(player);
			assertUnhurt(helper, mob, name);
			helper.assertTrue(mob.getTarget() == null, name + " got angry");

			if (push(mob) > 0.0) {
				pushed.put(name, Math.round(100.0 * push(mob)) / 100.0);
				helper.assertTrue(mob.getDeltaMovement().x > 0.0 && Math.abs(mob.getDeltaMovement().z) < 0.01 && mob.getDeltaMovement().y < 0.31, name + " flies with " + mob.getDeltaMovement());
				helper.assertTrue(mob instanceof Enemy, name + " is no enemy");
			} else if (mob instanceof Enemy) {
				heavy.add(name);
			} else {
				spared.add(name);
			}

			mob.discard();
		}

		measured("letting them down throws back " + pushed + ". These are too heavy: " + heavy + ". These are spared: " + spared);
		helper.assertTrue(heavy.equals(new TreeSet<>(List.of("ender_dragon", "shroomlord", "shulker", "warden"))), "These are too heavy: " + heavy);
		helper.assertTrue(pushed.keySet().containsAll(List.of("husk", "zombie", "creeper", "skeleton", "spider", "enderman", "slime", "phantom", "ravager", "wither", "zombified_piglin", "angry_red_mushling")), "Only these fly: " + pushed);
		helper.assertTrue(pushed.get("wither") <= 0.4 && pushed.get("ravager") < 0.5 * pushed.get("husk"), "They fly too far: " + pushed);
		helper.assertTrue(spared.containsAll(List.of("cow", "villager", "wandering_trader", "iron_golem", "snow_golem", "wolf", "bee", "horse", "goat")), "Only these are spared: " + spared);
		leave(player);
		helper.succeed();
	}

	/** An angry wolf, bee or llama, but nobody who belongs to the player, is on a lead, or on the same team. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void angryOnes(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		Map<String, Double> pushes = new LinkedHashMap<>();
		Scoreboard scoreboard = helper.getLevel().getScoreboard();
		PlayerTeam team = scoreboard.addPlayerTeam("samurai friends");
		record Case(String name, EntityType<? extends Mob> type, boolean flies, Consumer<Mob> change) {
		}

		List<Case> cases = List.of(
				new Case("angry wolf", EntityTypes.WOLF, true, mob -> mob.setTarget(player)),
				new Case("angry bee", EntityTypes.BEE, true, mob -> mob.setTarget(player)),
				new Case("angry polar bear", EntityTypes.POLAR_BEAR, true, mob -> mob.setTarget(player)),
				new Case("angry snow golem", EntityTypes.SNOW_GOLEM, true, mob -> mob.setTarget(player)),
				new Case("angry wolf of somebody else", EntityTypes.WOLF, true, mob -> {
					((Wolf) mob).setOwner(husk(helper, new Vec3(0.5, 1.0, 7.5)));
					mob.setTarget(player);
				}),
				new Case("wolf that is after a husk", EntityTypes.WOLF, false, mob -> mob.setTarget(husk(helper, new Vec3(0.5, 1.0, 0.5)))),
				new Case("wolf of the player", EntityTypes.WOLF, false, mob -> ((Wolf) mob).setOwner(player)),
				new Case("angry wolf on a lead", EntityTypes.WOLF, false, mob -> {
					mob.setTarget(player);
					mob.setLeashedTo(player, true);
				}),
				new Case("husk on a lead", EntityTypes.HUSK, false, mob -> mob.setLeashedTo(player, true)),
				new Case("husk of the same team", EntityTypes.HUSK, false, mob -> {
					scoreboard.addPlayerToTeam(mob.getScoreboardName(), team);
					scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
				}));

		for (Case one : cases) {
			Mob mob = still(helper, one.type, new Vec3(4.5, 1.0, 3.5));
			one.change.accept(mob);
			LivingEntity target = mob.getTarget();
			letDown(player);
			pushes.put(one.name, push(mob));
			helper.assertTrue(push(mob) > 0.0 == one.flies, "An " + one.name + " is pushed by " + push(mob));
			helper.assertTrue(mob.getTarget() == target, "An " + one.name + " is after somebody else now");
			assertUnhurt(helper, mob, one.name);
			helper.getEntities(EntityTypes.HUSK).forEach(Entity::discard);
			mob.discard();
		}

		scoreboard.removePlayerTeam(team);
		measured("those who are after the player and those who aren't are pushed by " + pushes);
		helper.assertTrue(helper.getEntities(EntityTypes.ITEM).isEmpty(), "A lead broke");
		leave(player);
		helper.succeed();
	}

	/** Players fly as well, and their clients know it, but not friends, spectators and whoever is in creative mode. */
	@GameTest
	public void otherPlayers(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		Map<String, Double> pushes = new LinkedHashMap<>();

		for (String who : List.of("enemy", "friend", "in creative mode", "spectator")) {
			Fighter other = fighter(helper, 4.5, 3.5, ItemStack.EMPTY, ItemStack.EMPTY);
			other.setGameMode(who.equals("in creative mode") ? GameType.CREATIVE : who.equals("spectator") ? GameType.SPECTATOR : GameType.SURVIVAL);
			other.setDeltaMovement(Vec3.ZERO);
			other.syncVelocity = false;
			player.fights = !who.equals("friend");
			letDown(player);
			pushes.put(who, push(other));
			helper.assertTrue(push(other) > 0.5 == who.equals("enemy") && other.syncVelocity == who.equals("enemy"), "Somebody who is " + who + " is pushed by " + push(other));
			assertUnhurt(helper, other, who);
			leave(other);
		}

		measured("other players are pushed by " + pushes);
		player.fights = true;
		leave(player);
		helper.succeed();
	}

	/** A client only knows about it if the server says so. */
	@GameTest(maxTicks = 20)
	public void theirClientsKnow(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		Fighter other = fighter(helper, 4.5, 3.5, ItemStack.EMPTY, ItemStack.EMPTY);
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			other.messages(ClientboundSetEntityMotionPacket.class);
			letDown(player);
		}).thenIdle(3).thenExecute(() -> {
			long pushes = other.messages(ClientboundSetEntityMotionPacket.class).stream().filter(message -> message.id() == other.getId()).count();
			helper.assertTrue(pushes == 1, "They hear " + pushes + " times that they fly");
			leave(player, other);
		}).thenSucceed();
	}

	/** Whoever rides flies together with what they ride, and what the player rides stays where it is. */
	@GameTest
	public void riders(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		Mob horse = still(helper, EntityTypes.HORSE, new Vec3(2.5, 1.0, 3.5));
		helper.assertTrue(player.startRiding(horse, true, true), "They can't get on");
		// The horse turned them.
		player.setYRot(-90.0F);
		Mob chicken = still(helper, EntityTypes.CHICKEN, new Vec3(5.0, 1.0, 3.5));
		Mob zombie = still(helper, EntityTypes.ZOMBIE, new Vec3(5.0, 1.0, 3.5));
		zombie.setBaby(true);
		helper.assertTrue(zombie.startRiding(chicken, true, true), "The zombie can't get on");
		letDown(player);
		measured("on a horse they push a chicken that carries a zombie by " + push(chicken) + ", and the horse by " + push(horse));
		helper.assertTrue(push(chicken) > 0.5 && zombie.getVehicle() == chicken && push(horse) == 0.0, "The chicken is pushed by " + push(chicken) + " and the horse by " + push(horse));
		chicken.discard();
		zombie.discard();
		// Somebody in a boat stays there, and then nobody hears that they were thrown back.
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(5.0, 1.0, 3.5));
		Mob husk = still(helper, EntityTypes.HUSK, new Vec3(5.0, 1.0, 3.5));
		helper.assertTrue(husk.startRiding(boat, true, true), "The husk can't get in");
		heard(player);
		letDown(player);
		helper.assertTrue(husk.getVehicle() == boat && push(boat) == 0.0 && push(husk) == 0.0 && heard(player) == 0, "In a boat it is pushed by " + push(husk));
		player.stopRiding();
		leave(player);
		helper.succeed();
	}

	/** Whoever carries enemies is thrown back once, and not again for each of them. */
	@GameTest
	public void severalOnOne(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		Map<String, Double> pushes = new LinkedHashMap<>();

		for (List<EntityType<? extends Mob>> pile : List.<List<EntityType<? extends Mob>>>of(List.of(EntityTypes.SPIDER, EntityTypes.SKELETON), List.of(EntityTypes.CAMEL_HUSK, EntityTypes.HUSK, EntityTypes.PARCHED))) {
			String name = BuiltInRegistries.ENTITY_TYPE.getKey(pile.getFirst()).getPath();

			for (int size = 1; size <= pile.size(); size++) {
				Mob mount = still(helper, pile.getFirst(), new Vec3(5.0, 1.0, 3.5));
				List<Mob> riders = new ArrayList<>();

				for (EntityType<? extends Mob> type : pile.subList(1, size)) {
					Mob rider = still(helper, type, new Vec3(5.0, 1.0, 3.5));
					helper.assertTrue(rider.startRiding(mount, true, true), "It can't get on a " + name);
					riders.add(rider);
				}

				heard(player);
				letDown(player);
				pushes.put(name + " with " + riders.size(), push(mount));
				// A camel without enemies on it is no enemy.
				boolean flies = size > 1 || name.equals("spider");
				helper.assertTrue(Math.abs(push(mount) - (flies ? 0.87 : 0.0)) < 0.01 && mount.getDeltaMovement().y < 0.31 && heard(player) == (flies ? 1 : 0), "With " + riders.size() + " on it a " + name + " is pushed by " + mount.getDeltaMovement());
				helper.assertTrue(riders.stream().allMatch(rider -> rider.getVehicle() == mount), "Somebody fell off a " + name);
				riders.forEach(Entity::discard);
				mount.discard();
			}
		}

		measured("those who carry enemies are pushed by " + pushes);
		leave(player);
		helper.succeed();
	}

	// How far, and where

	/** Whoever hits the blades slides back a little each time, and hardly leaves the ground. */
	@GameTest(maxTicks = 60)
	public void whoeverHitsThem(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 1.5, 3.5);
		Mob husk = husk(helper, new Vec3(3.0, 1.0, 3.5));
		// Or it would hit them by itself too.
		husk.removeFreeWill();
		double ground = helper.absoluteVec(new Vec3(0.0, 1.0, 0.0)).y;
		double[] highest = {0.0};
		List<Double> ways = new ArrayList<>();
		helper.onEachTick(() -> highest[0] = Math.max(highest[0], husk.getY() - ground));
		GameTestSequence sequence = helper.startSequence().thenIdle(5).thenExecute(() -> guard(player));

		for (int i = 0; i < 3; i++) {
			double[] before = {0.0};
			sequence.thenExecute(() -> {
				before[0] = husk.getX();
				helper.assertTrue(husk.onGround(), "It doesn't stand on the ground");
				husk.doHurtTarget(helper.getLevel(), player);
			}).thenIdle(14).thenExecute(() -> ways.add(husk.getX() - before[0]));
		}

		sequence.thenExecute(() -> {
			measured("a husk that hits them three times slides " + ways + " blocks back, and gets " + highest[0] + " high");
			helper.assertTrue(ways.stream().allMatch(way -> way > 0.4 && way < 1.3) && highest[0] < 0.15, "It gets " + ways + " blocks back and " + highest[0] + " high");
			helper.assertTrue(player.getAttachedOrThrow(Guard.CROSSED).hits() == 3 && lost(player) == 0.0F, "It hit them");
			assertUnhurt(helper, husk, "The husk");
			leave(player);
		}).thenSucceed();
	}

	/** In front of them on flat ground, in water, in the air, and off an edge. */
	@GameTest(maxTicks = 80, padding = 8)
	public void howFar(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 1.5, 1.5);
		Mob husk = husk(helper, new Vec3(3.2, 1.0, 1.5));
		double[] highest = {0.0};
		double ground = helper.absoluteVec(new Vec3(0.0, 1.0, 0.0)).y;
		helper.onEachTick(() -> highest[0] = Math.max(highest[0], husk.getY() - ground));
		Vec3[] start = {null};
		// A pool behind a wall, so that both don't meet.
		BlockPos.betweenClosed(0, 1, 4, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), pos.getZ() == 4 || pos.getZ() == 7 || pos.getX() == 0 || pos.getX() == 7 ? Blocks.STONE : Blocks.WATER));
		Fighter swimmer = samurai(helper, 1.5, 6.0);
		Mob drowned = helper.spawn(EntityTypes.DROWNED, new Vec3(3.2, 1.0, 6.0));
		drowned.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			start[0] = husk.position();
			guard(player);
			guard(swimmer);
		}).thenIdle(Guard.TICKS - 2).thenExecute(() -> helper.assertTrue(husk.position().distanceTo(start[0]) < 0.01, "It flies too early")).thenIdle(1).thenExecute(() -> start[0] = drowned.position()).thenIdle(18).thenExecute(() -> {
			double way = husk.getX() - helper.absoluteVec(new Vec3(3.2, 1.0, 1.5)).x;
			double swum = drowned.getX() - start[0].x;
			measured("a husk on flat ground flies " + way + " blocks back and up to " + highest[0] + " high, and something in water " + swum);
			helper.assertTrue(way > 3.5 && way < 4.6 && highest[0] > 0.3 && highest[0] < 0.9, "It flies " + way + " blocks back and " + highest[0] + " high");
			helper.assertTrue(swum > 1.5, "In water it only gets " + swum + " blocks back");
			assertUnhurt(helper, husk, "The husk");
			leave(player, swimmer);
		}).thenSucceed();
	}

	/** Whoever was pushed up by a hit a moment ago flies as far as somebody who stands there, and no higher. */
	@GameTest(maxTicks = 60, padding = 8)
	public void inTheAir(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 1.5, 3.5);
		Mob husk = husk(helper, new Vec3(3.2, 1.6, 3.5));
		husk.setDeltaMovement(0.1, -0.1, 0.0);
		double start = husk.getX();
		double ground = helper.absoluteVec(new Vec3(0.0, 1.0, 0.0)).y;
		double[] highest = {0.0};
		helper.onEachTick(() -> highest[0] = Math.max(highest[0], husk.getY() - ground));
		letDown(player);
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			measured("a husk that is in the air flies " + (husk.getX() - start) + " blocks back and up to " + highest[0] + " high");
			helper.assertTrue(husk.getX() - start > 3.3 && husk.getX() - start < 5.0 && highest[0] < 0.85, "It flies " + (husk.getX() - start) + " blocks back and " + highest[0] + " high");
			assertUnhurt(helper, husk, "The husk");
			leave(player);
		}).thenSucceed();
	}

	/** From the edge of a cliff they fall down. */
	@GameTest(maxTicks = 60)
	public void overTheEdge(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		BlockPos.betweenClosed(0, 1, 2, 4, 4, 5).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		BlockPos.betweenClosed(7, 1, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Fighter player = samurai(helper, 1.5, 3.5);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 5.0, 3.5)), -90.0F, 0.0F);
		Mob husk = husk(helper, new Vec3(4.0, 5.0, 3.5));
		helper.startSequence().thenIdle(5).thenExecute(() -> letDown(player)).thenIdle(25).thenExecute(() -> {
			double height = husk.getY() - helper.absoluteVec(Vec3.ZERO).y;
			measured("at an edge it falls from 5 to " + height + " and loses " + lost(husk));
			helper.assertTrue(height < 1.5 && lost(husk) > 0.0F, "It is still at " + height);
			helper.assertTrue(Math.abs(player.getY() - helper.absoluteVec(new Vec3(0.0, 5.0, 0.0)).y) < 0.01, "The player falls");
			leave(player);
		}).thenSucceed();
	}

	/** Around them, 4 and 5 blocks away, above and below. */
	@GameTest
	public void where(GameTestHelper helper) {
		ground(helper);
		record Place(String name, double x, double y, double z, boolean flies) {
		}

		List<Place> places = List.of(
				new Place("just in front", 0.8, 0.0, 0.0, true),
				new Place("3 blocks in front", 3.0 + HALF_A_HUSK, 0.0, 0.0, true),
				new Place("3.9 blocks in front", 3.9 + HALF_A_HUSK, 0.0, 0.0, true),
				new Place("4.1 blocks in front", 4.1 + HALF_A_HUSK, 0.0, 0.0, false),
				new Place("5 blocks in front", 5.0 + HALF_A_HUSK, 0.0, 0.0, false),
				new Place("at the left corner", 2.0, 0.0, -2.0, true),
				new Place("right beside them", 0.05, 0.0, 2.0, true),
				new Place("a little behind them", -0.5, 0.0, 2.0, false),
				new Place("behind them", -1.5, 0.0, 0.0, false),
				new Place("above them", 2.0, 3.0, 0.0, true),
				new Place("far above them", 2.0, 6.0, 0.0, false));

		for (Place place : places) {
			Fighter player = samurai(helper, 2.5, 3.5);
			// It doesn't matter whether they look up or down.
			player.setXRot(place.y > 0.0 ? 60.0F : -60.0F);
			Mob husk = still(helper, EntityTypes.HUSK, new Vec3(2.5 + place.x, 1.0 + place.y, 3.5 + place.z));
			letDown(player);
			helper.assertTrue(push(husk) > 0.5 == place.flies, "Somebody " + place.name + " is pushed by " + push(husk));
			Vec3 way = new Vec3(place.x, 0.0, place.z).normalize();
			helper.assertTrue(!place.flies || husk.getDeltaMovement().horizontal().normalize().dot(way) > 0.99, "Somebody " + place.name + " flies to " + husk.getDeltaMovement());
			husk.discard();
			leave(player);
		}

		helper.succeed();
	}

	/** A wall is in the way, and grass isn't, and neither is a wall that they can look over. */
	@GameTest
	public void walls(GameTestHelper helper) {
		ground(helper);
		BlockPos.betweenClosed(2, 0, 0, 2, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.GRASS_BLOCK));
		Fighter player = samurai(helper, 1.5, 3.5);
		Mob husk = still(helper, EntityTypes.HUSK, new Vec3(4.0, 1.0, 3.5));
		record Wall(String name, int height, Block block, boolean flies) {
		}

		for (Wall wall : List.of(new Wall("stone", 4, Blocks.STONE, false), new Wall("glass", 4, Blocks.GLASS, false), new Wall("a low wall", 1, Blocks.STONE, true), new Wall("grass", 1, Blocks.SHORT_GRASS, true))) {
			BlockPos.betweenClosed(2, 1, 0, 2, wall.height, 7).forEach(pos -> helper.setBlock(pos.immutable(), wall.block));
			helper.assertTrue(helper.getBlockState(new BlockPos(2, 1, 3)).is(wall.block), "There is no " + wall.name);
			husk.setDeltaMovement(Vec3.ZERO);
			letDown(player);
			helper.assertTrue(push(husk) > 0.5 == wall.flies, "Behind " + wall.name + " it is pushed by " + push(husk));
			BlockPos.betweenClosed(2, 1, 0, 2, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		}

		leave(player);
		helper.succeed();
	}

	/** Thirty of them, and one more that stands right in the player. */
	@GameTest
	public void thirtyAtOnce(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		List<Mob> husks = new ArrayList<>();
		husks.add(still(helper, EntityTypes.HUSK, new Vec3(2.5, 1.0, 3.5)));

		for (int i = 0; i < 30; i++) {
			husks.add(still(helper, EntityTypes.HUSK, new Vec3(3.3 + 0.5 * (i % 6), 1.0, 2.3 + 0.6 * (i / 6))));
		}

		heard(player);
		long before = System.nanoTime();
		letDown(player);
		double took = (System.nanoTime() - before) / 1.0E6;
		measured("throwing 31 husks back takes " + took + " ms");

		for (Mob husk : husks) {
			helper.assertTrue(push(husk) > 0.7 && husk.getDeltaMovement().x > 0.0, "One of them only flies with " + husk.getDeltaMovement());
			assertUnhurt(helper, husk, "One of them");
		}

		helper.assertTrue(heard(player) == 1, "One hears it more than once");
		helper.assertTrue(took < 50.0, "It takes " + took + " ms");
		leave(player);
		helper.succeed();
	}

	/** How often they heard that they threw somebody back. Others do that as well, in the tests next to this one. */
	private static long heard(Fighter player) {
		return player.messages(ClientboundSoundPacket.class).stream().filter(sound -> sound.getSound().value() == SoundEvents.PLAYER_ATTACK_KNOCKBACK
				&& player.position().distanceToSqr(sound.getX(), sound.getY(), sound.getZ()) < 1.0).count();
	}

	// When

	/** Once, at the end, no matter whether something was blocked. It costs nothing, and nobody hears it if nobody is there. */
	@GameTest(maxTicks = 420)
	public void once(GameTestHelper helper) {
		ground(helper);
		Fighter player = samurai(helper, 2.5, 3.5);
		player.getFoodData().setFoodLevel(20);
		heard(player);
		letDown(player);
		helper.assertTrue(heard(player) == 0, "One hears something although nobody is there");
		Mob husk = still(helper, EntityTypes.HUSK, new Vec3(4.0, 1.0, 3.5));
		int[] ticks = {0, 0};
		guard(player);
		heard(player);
		helper.onEachTick(() -> {
			ticks[0]++;

			if (push(husk) > 0.0) {
				helper.assertTrue(ticks[1] == 0, "It was pushed again after " + ticks[0] + " ticks");
				ticks[1] = ticks[0];
				helper.assertTrue(!player.hasAttached(Guard.CROSSED) && player.getAttachedOrElse(Guard.RESTS, 0) >= Guard.REST - 1, "They still have them crossed");
				husk.setDeltaMovement(Vec3.ZERO);
			}
		});
		helper.startSequence().thenIdle(Guard.TICKS + Guard.REST + 20).thenExecute(() -> {
			measured("they throw somebody back once, after " + ticks[1] + " ticks");
			helper.assertTrue(Math.abs(ticks[1] - Guard.TICKS) <= 1 && heard(player) == 1, "It was after " + ticks[1] + " ticks, or one hears it more than once");
			helper.assertTrue(player.getFoodData().getFoodLevel() == 20 && player.getMainHandItem().getDamageValue() == 0 && player.getOffhandItem().getDamageValue() == 0, "It cost something");
			helper.assertFalse(player.hasAttached(Guard.RESTS), "They still rest");
			leave(player);
		}).thenSucceed();
	}

	/** If it ends early, nobody is thrown back. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 1100)
	public void onlyIfTheTimeIsOver(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		record End(String name, boolean flies, Consumer<Fighter> end) {
		}

		List<End> ends = List.of(
				new End("nothing else", true, player -> { }),
				new End("another slot", false, player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5))),
				new End("putting one away", false, player -> player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY)),
				new End("a Dash Katana instead", false, player -> player.setItemInHand(InteractionHand.OFF_HAND, DashTest.dashKatana())),
				new End("an axe", false, player -> {
					Mob vindicator = still(helper, EntityTypes.VINDICATOR, new Vec3(4.0, 1.0, 5.0));
					vindicator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
					vindicator.doHurtTarget(level, player);
					vindicator.discard();
				}),
				new End("a katana that breaks", false, player -> {
					player.getMainHandItem().setDamageValue(katana().getMaxDamage() - 1);
					Mob zombie = still(helper, EntityTypes.ZOMBIE, new Vec3(4.0, 1.0, 5.0));
					zombie.doHurtTarget(level, player);
					zombie.discard();
				}),
				new End("spectating", false, player -> player.setGameMode(GameType.SPECTATOR)),
				new End("death", false, player -> player.kill(level)),
				new End("another dimension", false, player -> {
					player.teleport(new TeleportTransition(level.getServer().getLevel(Level.NETHER), player.position(), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
					player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
				}));
		GameTestSequence sequence = helper.startSequence();

		for (End end : ends) {
			Fighter[] player = {null};
			Mob[] husk = {null};
			sequence.thenExecute(() -> {
				player[0] = samurai(helper, 2.5, 3.5);
				player[0].setPermanentlyInvulnerable(end.name.equals("another dimension"));
				guard(player[0]);
			}).thenIdle(20).thenExecute(() -> {
				helper.assertTrue(Guard.isOn(player[0]), "It is over before " + end.name);
				end.end.accept(player[0]);
				husk[0] = still(helper, EntityTypes.HUSK, new Vec3(4.0, 1.0, 3.5));
			}).thenIdle(Guard.TICKS).thenExecute(() -> {
				helper.assertTrue(push(husk[0]) > 0.3 == end.flies, "After " + end.name + " it is pushed by " + push(husk[0]));
				helper.assertTrue(end.name.equals("nothing else") || !player[0].hasAttached(Guard.CROSSED), "After " + end.name + " it goes on");
				husk[0].discard();
				leave(player[0]);
				helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}
}
