package qualityoflife.test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import qualityoflife.goat.TameGoat;
import qualityoflife.goat.TameGoats;
import qualityoflife.katana.ExpectedStep;
import qualityoflife.katana.KatanaClick;
import qualityoflife.katana.KatanaNext;
import qualityoflife.katana.Katanas;
import qualityoflife.katana.Step;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.KatanaTest.ALL_LANDED;
import static qualityoflife.test.KatanaTest.DAMAGE;
import static qualityoflife.test.KatanaTest.LANDED;
import static qualityoflife.test.KatanaTest.PAUSE;
import static qualityoflife.test.KatanaTest.READY;
import static qualityoflife.test.KatanaTest.assertLost;
import static qualityoflife.test.KatanaTest.click;
import static qualityoflife.test.KatanaTest.cow;
import static qualityoflife.test.KatanaTest.enchanted;
import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.ground;
import static qualityoflife.test.KatanaTest.heal;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.keepGoing;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.lost;
import static qualityoflife.test.KatanaTest.measured;
import static qualityoflife.test.KatanaTest.press;
import static qualityoflife.test.KatanaTest.soundsAndSlashes;
import static qualityoflife.test.KatanaTest.strike;
import static qualityoflife.test.KatanaTest.target;
import static qualityoflife.test.KatanaTest.twoKatanas;

/** The pattern of two katanas: one swing, two cuts, three cuts, and everybody whom they hit. */
public class KatanaPatternTest {
	/** In the middle of the ground, with place on all sides. They look to the east. */
	private static final double MIDDLE = 4.0;
	/** Until nobody remembers the pattern. */
	private static final int FORGOTTEN = TwoKatanas.PATIENCE + 1;

	private static Fighter inTheMiddle(GameTestHelper helper) {
		return fighter(helper, MIDDLE, MIDDLE, katana(), katana());
	}

	/**
	 * So far from the player in the middle.
	 *
	 * @param angle to the right of where they look
	 */
	private static Vec3 around(double distance, double angle) {
		double turn = Math.toRadians(angle);
		return new Vec3(MIDDLE + distance * Math.cos(turn), 1.0, MIDDLE + distance * Math.sin(turn));
	}

	private static <T extends Mob> T around(GameTestHelper helper, EntityType<T> type, double distance, double angle) {
		Vec3 pos = around(distance, angle);
		return target(helper, type, pos.x, pos.z);
	}

	/** A swing at somebody, and then the two cuts. What happens in between comes right before the cuts, so that the swing sweeps nobody away. */
	private static GameTestSequence twoCuts(GameTestHelper helper, ServerPlayer player, LivingEntity aimed, Runnable before) {
		return helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, aimed)).thenIdle(PAUSE).thenExecute(() -> {
			before.run();
			click(player, aimed);
		});
	}

	/** The same with the three cuts. */
	private static GameTestSequence threeCuts(GameTestHelper helper, ServerPlayer player, LivingEntity aimed, Runnable before) {
		return twoCuts(helper, player, aimed, () -> {
		}).thenIdle(PAUSE).thenExecute(() -> {
			heal(aimed);
			before.run();
			click(player, aimed);
		});
	}

	private static int wear(ItemStack katana) {
		return katana.getDamageValue();
	}

	private static void assertWorn(GameTestHelper helper, Fighter player, int main, int off) {
		helper.assertTrue(wear(player.getMainHandItem()) == main && wear(player.getOffhandItem()) == off, "They wore out by " + wear(player.getMainHandItem()) + " and " + wear(player.getOffhandItem()));
	}

	/** Nobody hit them: no damage, no push, no fire, no anger. Husks are always after a player. */
	private static void assertUntouched(GameTestHelper helper, Mob mob, String who) {
		assertLost(helper, mob, 0.0, who);
		helper.assertTrue(mob.hurtTime == 0 && mob.getLastHurtByMob() == null && !mob.isOnFire() && mob.getDeltaMovement().horizontalDistance() < 0.001 && !(mob instanceof NeutralMob && mob.getTarget() != null),
				who + " noticed something: " + mob.hurtTime + ", " + mob.getLastHurtByMob() + ", " + mob.getDeltaMovement() + ", " + mob.getTarget());
	}

	// The pattern

	/** Twelve clicks in a row: how much they do, how they sound, and what one sees of them. */
	@GameTest(maxTicks = 200)
	public void swingTwoCutsThreeCuts(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		List<List<String>> expected = List.of(
				List.of("entity.player.attack.sweep 1.0", "katana_swing_from_the_right"),
				List.of("katana_cut", "entity.player.attack.sweep 1.5", "katana_cut", "entity.player.attack.sweep 1.7"),
				List.of("katana_cut", "entity.player.attack.sweep 1.5", "katana_cut", "entity.player.attack.sweep 1.7", "katana_last_cut", "entity.player.attack.sweep 2.0"));
		StringBuilder hits = new StringBuilder();
		GameTestSequence sequence = helper.startSequence().thenIdle(READY).thenExecute(() -> player.messages(Packet.class));

		for (int i = 0; i < 12; i++) {
			Step step = Step.values()[i % 3];
			sequence.thenExecute(() -> {
				click(player, cow);
				helper.assertTrue(player.getCurrentSwing().animation().equals(step.animation()), "The arms do " + player.getCurrentSwing());
			}).thenIdle(ALL_LANDED).thenExecute(() -> {
				hits.append(' ').append(Math.round(lost(cow) / DAMAGE));
				assertLost(helper, cow, step.hits() * DAMAGE, "With these hits:" + hits);
				cow.setHealth(cow.getMaxHealth());
				List<String> seen = soundsAndSlashes(player);
				helper.assertTrue(seen.equals(expected.get(step.ordinal())), step + " is " + seen);
			}).thenIdle(PAUSE - ALL_LANDED);
		}

		sequence.thenExecute(() -> {
			measured("12 clicks at full speed hit so often:" + hits);
			assertWorn(helper, player, 16, 8);
			leave(player);
		}).thenSucceed();
	}

	/** The cuts come after 3 and after 6 ticks, and the swing and every click begin at once. */
	@GameTest(maxTicks = 60)
	public void rhythm(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		List<Long> hits = new ArrayList<>();
		float[] before = {0.0F};
		long[] start = {0L};
		threeCuts(helper, player, cow, () -> {
			start[0] = helper.getTick();
			helper.onEachTick(() -> {
				if (lost(cow) > before[0]) {
					before[0] = lost(cow);
					hits.add(helper.getTick() - start[0]);
				}
			});
		}).thenExecute(() -> assertLost(helper, cow, DAMAGE, "At once")).thenIdle(PAUSE - 1).thenExecute(() -> {
			measured("the three cuts landed after these ticks: " + hits);
			helper.assertTrue(hits.size() == 3 && hits.get(1) - hits.get(0) >= 3 && hits.get(1) - hits.get(0) <= 4 && hits.get(2) - hits.get(1) == 3, "They landed after " + hits);
			leave(player);
		}).thenSucceed();
	}

	/** The next click has a second and a half. */
	@GameTest(maxTicks = 200)
	public void patience(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(TwoKatanas.PATIENCE).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With a click after " + TwoKatanas.PATIENCE + " ticks");
			heal(cow);
		}).thenIdle(TwoKatanas.PATIENCE + 1 - LANDED).thenExecute(() -> click(player, cow)).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "With a click one tick later than that");
			leave(player);
		}).thenSucceed();
	}

	private record Event(String name, boolean goesOn, Consumer<Fighter> first, Consumer<Fighter> then) {
	}

	/** What makes the pattern start over, and what doesn't. */
	@GameTest(maxTicks = 500)
	public void startingOver(GameTestHelper helper) {
		ground(helper);
		Mob[] cow = {null};
		Mob[] pig = {null};
		Consumer<Fighter> nothing = player -> {
		};
		Consumer<Fighter> swap = player -> press(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND);
		List<Event> events = List.of(
				new Event("nothing", true, nothing, nothing),
				new Event("another slot", false, player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5)), player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(0))),
				new Event("swapping hands once", false, swap, nothing),
				new Event("swapping hands twice", false, swap, swap),
				new Event("another katana", false, player -> player.setItemInHand(InteractionHand.OFF_HAND, katana()), nothing),
				new Event("a click into the air", true, player -> player.connection.handlePunch(new ServerboundPunchPacket()), nothing),
				new Event("a weak click", true, player -> click(player, cow[0]), nothing),
				new Event("weak clicks at somebody else", true, player -> click(player, pig[0]), player -> click(player, pig[0])),
				new Event("turning away", true, player -> player.setYRot(90.0F), player -> player.setYRot(-90.0F)),
				new Event("creative mode for a moment", true, player -> player.setGameMode(GameType.CREATIVE), player -> player.setGameMode(GameType.SURVIVAL)));
		GameTestSequence sequence = helper.startSequence();

		for (Event event : events) {
			Fighter[] player = {null};
			sequence.thenExecute(() -> {
				player[0] = twoKatanas(helper);
				cow[0] = cow(helper);
				pig[0] = target(helper, EntityTypes.PIG, 0.5, 3.5);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], cow[0])).thenIdle(1).thenExecute(() -> event.first.accept(player[0])).thenIdle(2).thenExecute(() -> event.then.accept(player[0]))
					.thenIdle(PAUSE + 2).thenExecute(() -> {
						heal(cow[0]);
						click(player[0], cow[0]);
					}).thenIdle(LANDED).thenExecute(() -> {
						assertLost(helper, cow[0], event.goesOn ? 2.0 * DAMAGE : DAMAGE, "After " + event.name);
						leave(player[0]);
						cow[0].discard();
						pig[0].discard();
					});
		}

		sequence.thenSucceed();
	}

	/** The next click may hit somebody else. */
	@GameTest(maxTicks = 100)
	public void goingOnWithAnother(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob pig = around(helper, EntityTypes.PIG, 2.0, 170.0);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			player.setYRot(90.0F);
			click(player, pig);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, pig, 2.0 * DAMAGE, "In front of the player");
			assertLost(helper, cow, 0.0, "Behind them");
			leave(player);
		}).thenSucceed();
	}

	private static void back(GameTestHelper helper, Fighter player) {
		player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
		ServerPlayer back = player.connection.player;
		helper.assertTrue(back != player && back.isAlive(), "They are not back");
		back.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		back.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)), -90.0F, 0.0F);
		back.setOnGround(true);
		keepGoing(helper, back);
	}

	/** Also if they get their katanas back at once. */
	@GameTest(maxTicks = 100)
	public void dying(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			strike(helper, player, cow);
			player.kill(player.level());
			back(helper, player);
			player.connection.player.setItemInHand(InteractionHand.MAIN_HAND, main.copyWithCount(1));
			player.connection.player.setItemInHand(InteractionHand.OFF_HAND, off.copyWithCount(1));
		}).thenIdle(READY).thenExecute(() -> click(player.connection.player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "After dying");
			leave(player.connection.player);
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
		}).thenSucceed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void goingToAnotherDimension(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ServerLevel here = helper.getLevel();
		ServerLevel nether = here.getServer().getLevel(Level.NETHER);
		Vec3 pos = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(2).thenExecute(() -> {
			player.setPermanentlyInvulnerable(true);
			player.teleport(new TeleportTransition(nether, pos, Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		}).thenIdle(3).thenExecute(() -> {
			helper.assertTrue(player.level() == nether, "They are not in the Nether");
			player.teleport(new TeleportTransition(here, pos, Vec3.ZERO, -90.0F, 0.0F, TeleportTransition.DO_NOTHING));
			player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		}).thenIdle(READY).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "Back from the Nether");
			leave(player);
		}).thenSucceed();
	}

	// Who gets hit

	/**
	 * The three clicks at one of some husks, who stand in front of the player. The swing sweeps whoever is next to its target, and each
	 * cut hits the nearest one that is still left. If nobody is, the target gets it.
	 */
	@GameTest(maxTicks = 400)
	public void whoLosesHowMuch(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (int count : new int[] {1, 2, 3, 6, 30}) {
			Fighter[] player = {null};
			List<Mob> husks = new ArrayList<>();
			long[] took = new long[3];
			Runnable healAll = () -> husks.forEach(husk -> {
				heal(husk);
				husk.hurtTime = 0;
				husk.setLastHurtByMob(null);
				husk.setTarget(null);
			});
			sequence.thenExecute(() -> {
				player[0] = inTheMiddle(helper);

				// From one side to the other, and every next one a little further away.
				for (int i = 0; i < count; i++) {
					double angle = (i % 2 == 0 ? 1.0 : -1.0) * (i + 1) / 2 * (count > 6 ? 5.0 : 25.0);
					husks.add(around(helper, EntityTypes.HUSK, 1.7 + Math.min(0.1 * i, 1.0), angle));
				}
			}).thenIdle(READY).thenExecute(() -> {
				Mob aimed = husks.getFirst();
				player[0].messages(Packet.class);
				long start = System.nanoTime();
				click(player[0], aimed);
				took[0] = (System.nanoTime() - start) / 1000;
				assertLost(helper, aimed, DAMAGE, "With the swing");
				int swept = 0;

				for (Mob husk : husks.subList(1, count)) {
					boolean isNear = husk.getBoundingBox().intersects(aimed.getBoundingBox().inflate(1.0, 0.25, 1.0)) && husk.distanceToSqr(player[0]) < 9.0;
					assertLost(helper, husk, isNear ? 1.0 : 0.0, "Beside the swing");
					swept += isNear ? 1 : 0;
				}

				List<String> seen = soundsAndSlashes(player[0]);
				// Many husks push each other, and then one of them can be hurt right next to the player.
				boolean isNextToPlayer = seen.removeIf(sound -> sound.startsWith("entity.husk."));
				helper.assertTrue(seen.equals(List.of("entity.player.attack.sweep 1.0", "katana_swing_from_the_right")), "The swing at one of " + count + " is " + seen + (isNextToPlayer ? " and a husk" : ""));
				measured("the swing at one of " + count + " swept " + swept + " others");
			}).thenIdle(PAUSE).thenExecute(() -> {
				healAll.run();
				long start = System.nanoTime();
				click(player[0], husks.getFirst());
				took[1] = (System.nanoTime() - start) / 1000;
			}).thenIdle(ALL_LANDED).thenExecute(() -> {
				assertLost(helper, husks.getFirst(), count == 1 ? 2.0 * DAMAGE : DAMAGE, "With the two cuts");

				for (int i = 1; i < count; i++) {
					if (i == 1) {
						assertLost(helper, husks.get(i), DAMAGE, "The nearest other one");
					} else {
						assertUntouched(helper, husks.get(i), "Number " + i + " of " + count);
					}
				}
			}).thenIdle(PAUSE - ALL_LANDED).thenExecute(() -> {
				healAll.run();
				long start = System.nanoTime();
				click(player[0], husks.getFirst());
				took[2] = (System.nanoTime() - start) / 1000;
			}).thenIdle(ALL_LANDED).thenExecute(() -> {
				assertLost(helper, husks.getFirst(), count == 1 ? 3.0 * DAMAGE : count == 2 ? 2.0 * DAMAGE : DAMAGE, "With the three cuts");

				for (int i = 1; i < count; i++) {
					if (i <= 2) {
						assertLost(helper, husks.get(i), DAMAGE, "Number " + i);
					} else {
						assertUntouched(helper, husks.get(i), "Number " + i + " of " + count);
					}
				}

				assertWorn(helper, player[0], 4, 2);
				measured("the three clicks at " + count + " husks took " + took[0] + ", " + took[1] + " and " + took[2] + " microseconds");
				leave(player[0]);
				husks.forEach(Entity::discard);
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}

	/** Nothing of a cut gets to whoever stands right beside the one that it hits, not even with enchantments that burn and push. */
	@GameTest(maxTicks = 100)
	public void cutsTouchNobodyElse(GameTestHelper helper) {
		ground(helper);
		ItemStack[] katanas = {katana(), katana()};

		for (ItemStack katana : katanas) {
			enchanted(helper, enchanted(helper, enchanted(helper, katana, Enchantments.FIRE_ASPECT, 2), Enchantments.KNOCKBACK, 2), Enchantments.SWEEPING_EDGE, 3);
		}

		Fighter player = fighter(helper, MIDDLE, MIDDLE, katanas[0], katanas[1]);
		Mob cow = around(helper, EntityTypes.COW, 1.7, 0.0);
		Mob second = around(helper, EntityTypes.COW, 1.8, 60.0);
		List<Mob> others = new ArrayList<>();

		// The flames would hurt them once a second.
		for (Mob mob : List.of(cow, second)) {
			mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
		}

		twoCuts(helper, player, cow, () -> {
			heal(second);
			second.setDeltaMovement(Vec3.ZERO);

			for (int i = 0; i < 4; i++) {
				Mob other = around(helper, EntityTypes.ZOMBIFIED_PIGLIN, 2.0 + 0.1 * i, -40.0 + 20.0 * i);
				other.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
				others.add(other);
			}
		}).thenExecute(() -> others.forEach(mob -> assertUntouched(helper, mob, "Beside the first cut"))).thenIdle(PAUSE - 1).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The target");
			assertLost(helper, second, DAMAGE, "The nearest one");
			helper.assertTrue(cow.isOnFire() && second.isOnFire(), "They don't burn");
			others.forEach(mob -> assertUntouched(helper, mob, "Beside both"));
			leave(player);
		}).thenSucceed();
	}

	/** The nearest one comes first, wherever it stands and whatever it is. */
	@GameTest(maxTicks = 300)
	public void theNearestIsNext(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (int i = 0; i < 4; i++) {
			int round = i;
			List<EntityType<? extends Mob>> kinds = i < 2 ? List.of(EntityTypes.HUSK, EntityTypes.PIG) : List.of(EntityTypes.SHEEP, EntityTypes.CREEPER);
			Fighter[] player = {null};
			Mob[] mobs = new Mob[4];
			sequence.thenExecute(() -> {
				player[0] = inTheMiddle(helper);
				mobs[0] = around(helper, EntityTypes.COW, 2.3, 0.0);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> click(player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
				heal(mobs[0]);
				double side = round % 2 == 0 ? 1.0 : -1.0;
				// Two are nearer than the target, and one is in between.
				mobs[1] = around(helper, kinds.get(0), 1.6, side * 75.0);
				mobs[2] = around(helper, kinds.get(1), 1.9, side * -65.0);
				mobs[3] = around(helper, EntityTypes.HUSK, 2.2, side * 40.0);
				click(player[0], mobs[0]);
				assertLost(helper, mobs[0], DAMAGE, "The target");
				assertLost(helper, mobs[1], 0.0, "Too early the nearest one");
			}).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, mobs[1], DAMAGE, "The nearest one");
				assertLost(helper, mobs[2], 0.0, "Too early the next one");
			}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
				for (int k = 0; k < 4; k++) {
					assertLost(helper, mobs[k], k == 3 ? 0.0 : DAMAGE, "Number " + k);
					mobs[k].discard();
				}

				leave(player[0]);
			});
		}

		sequence.thenSucceed();
	}

	/** Who comes near after the click is there for the next cut. */
	@GameTest(maxTicks = 100)
	public void whoComesInBetween(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] late = {null};
		threeCuts(helper, player, cow, () -> {
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With two cuts");
			late[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
		}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With three cuts");
			assertLost(helper, late[0], DAMAGE, "Who came late");
			leave(player);
		}).thenSucceed();
	}

	/** Up to three blocks from the eyes to the nearest place on them, two more in creative mode, and whatever an attribute adds. */
	@GameTest(maxTicks = 300)
	public void reach(GameTestHelper helper) {
		ground(helper);
		// A chicken is 0.4 blocks wide and 0.7 high, and the eyes are 1.62 above the ground.
		DoubleUnaryOperator flat = reach -> Math.sqrt(reach * reach - 0.92 * 0.92) + 0.2;
		GameTestSequence sequence = helper.startSequence();

		for (double reach : new double[] {3.0, 5.0, 4.0}) {
			for (double more : new double[] {-0.05, 0.05}) {
				Fighter[] player = {null};
				Mob[] mobs = {null, null};
				sequence.thenExecute(() -> {
					player[0] = fighter(helper, 0.5, MIDDLE, katana(), katana());

					if (reach == 5.0) {
						player[0].setGameMode(GameType.CREATIVE);
					} else if (reach == 4.0) {
						player[0].getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(4.0);
					}

					mobs[0] = target(helper, EntityTypes.PIG, 2.0, MIDDLE);
				}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
					mobs[1] = target(helper, EntityTypes.CHICKEN, 0.5 + flat.applyAsDouble(reach + more), MIDDLE);
					click(player[0], mobs[0]);
				}).thenIdle(LANDED).thenExecute(() -> {
					assertLost(helper, mobs[0], more < 0.0 ? DAMAGE : 2.0 * DAMAGE, "The pig in front of it");
					assertLost(helper, mobs[1], more < 0.0 ? DAMAGE : 0.0, (reach + more) + " blocks away");
					leave(player[0]);
					mobs[0].discard();
					mobs[1].discard();
				});
			}
		}

		sequence.thenSucceed();
	}

	/** A quarter turn to each side, wherever the player looks. */
	@GameTest(maxTicks = 700)
	public void notBehind(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (float pitch : new float[] {0.0F, 80.0F, -80.0F}) {
			for (double angle : new double[] {-180.0, -95.0, -85.0, 85.0, 95.0, 135.0}) {
				Fighter[] player = {null};
				Mob[] mobs = {null, null};
				boolean isAhead = Math.abs(angle) < 90.0;
				sequence.thenExecute(() -> {
					player[0] = inTheMiddle(helper);
					mobs[0] = around(helper, EntityTypes.PIG, 2.0, 0.0);
				}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
					mobs[1] = around(helper, EntityTypes.CHICKEN, 2.0, angle);
					player[0].setXRot(pitch);
					click(player[0], mobs[0]);
				}).thenIdle(LANDED).thenExecute(() -> {
					assertLost(helper, mobs[1], isAhead ? DAMAGE : 0.0, "At " + angle + " degrees");
					assertLost(helper, mobs[0], isAhead ? DAMAGE : 2.0 * DAMAGE, "In front, with another one at " + angle + " degrees");
					mobs[0].discard();
					mobs[1].discard();
					leave(player[0]);
				});
			}
		}

		sequence.thenSucceed();
	}

	/** What is between the player and a cow beside the target, and whether a blade gets through. */
	@GameTest(maxTicks = 400)
	public void walls(GameTestHelper helper) {
		ground(helper);
		Map<BlockState, Boolean> walls = new LinkedHashMap<>();
		walls.put(Blocks.STONE.defaultBlockState(), false);
		walls.put(Blocks.GLASS.defaultBlockState(), false);
		walls.put(Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH), false);
		walls.put(Blocks.SHORT_GRASS.defaultBlockState(), true);
		walls.put(Blocks.OAK_FENCE.defaultBlockState(), true);
		walls.put(Blocks.WATER.defaultBlockState(), true);
		walls.put(Blocks.AIR.defaultBlockState(), true);
		GameTestSequence sequence = helper.startSequence();
		walls.forEach((wall, isOpen) -> {
			Fighter[] player = {null};
			Mob[] mobs = {null, null};
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, 1.5, 1.5, katana(), katana());
				mobs[0] = target(helper, EntityTypes.PIG, 3.5, 1.5);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
				for (int x = 0; x < 7; x++) {
					helper.setBlock(new BlockPos(x, 0, 2), Blocks.GRASS_BLOCK);
					helper.setBlock(new BlockPos(x, 1, 2), wall);
					helper.setBlock(new BlockPos(x, 2, 2), wall.getBlock() == Blocks.STONE || wall.getBlock() == Blocks.GLASS ? wall
							: wall.hasProperty(DoorBlock.HALF) ? wall.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER) : Blocks.AIR.defaultBlockState());
				}

				mobs[1] = target(helper, EntityTypes.COW, 2.0, 3.6);
				click(player[0], mobs[0]);
			}).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, mobs[0], isOpen ? DAMAGE : 2.0 * DAMAGE, "In front of the player");
				assertLost(helper, mobs[1], isOpen ? DAMAGE : 0.0, "Behind " + wall);
				leave(player[0]);
				mobs[0].discard();
				mobs[1].discard();

				for (int x = 0; x < 7; x++) {
					helper.setBlock(new BlockPos(x, 2, 2), Blocks.AIR);
					helper.setBlock(new BlockPos(x, 1, 2), Blocks.AIR);
				}
			}).thenIdle(2);
		});
		sequence.thenSucceed();
	}

	/** A spider and who rides it are two, and a tower is as many as there are in it. What the player rides themselves is safe. */
	@GameTest(maxTicks = 200)
	public void ridersAndTowers(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] friends = {null, null};
		List<Mob> others = new ArrayList<>();
		threeCuts(helper, player, cow, () -> {
			Mob spider = around(helper, EntityTypes.SPIDER, 2.2, 60.0);
			Mob rider = around(helper, EntityTypes.HUSK, 2.2, 60.0);
			rider.startRiding(spider, true, false);
			others.add(spider);
			others.add(rider);
			friends[0] = target(helper, EntityTypes.PIG, MIDDLE, MIDDLE);
			player.startRiding(friends[0], true, false);
			friends[1] = target(helper, EntityTypes.CHICKEN, MIDDLE, MIDDLE);
			friends[1].startRiding(friends[0], true, false);
			helper.assertTrue(player.isPassenger() && friends[1].isPassenger(), "They don't ride together");
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The cow");
			others.forEach(mob -> assertLost(helper, mob, DAMAGE, "The " + mob.getType()));
			assertLost(helper, friends[0], 0.0, "The pig below the player");
			assertLost(helper, friends[1], 0.0, "The chicken that rides it too");
			leave(player);
		}).thenSucceed();
	}

	/** On the player's head and below their feet, where there is no in front and no behind. */
	@GameTest(maxTicks = 100)
	public void aboveAndBelow(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] others = {null, null};
		threeCuts(helper, player, cow, () -> {
			others[0] = target(helper, EntityTypes.SPIDER, MIDDLE, MIDDLE);
			others[0].snapTo(helper.absoluteVec(new Vec3(MIDDLE - 0.3, 2.9, MIDDLE)));
			others[0].setNoGravity(true);
			others[1] = target(helper, EntityTypes.SILVERFISH, MIDDLE, MIDDLE);
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, others[0], DAMAGE, "On their head");
			assertLost(helper, others[1], DAMAGE, "At their feet");
			leave(player);
		}).thenSucceed();
	}

	/** The dragon has eight parts, and is one dragon. After it, the third cut goes back to the cow. */
	@GameTest(maxTicks = 100)
	public void oneDragon(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		dragon.snapTo(helper.absoluteVec(new Vec3(MIDDLE, 40.0, MIDDLE)));
		dragon.setNoAi(true);
		Runnable allParts = () -> {
			int i = 0;

			for (EnderDragonPart part : dragon.getSubEntities()) {
				part.setPos(helper.absoluteVec(around(3.0 + 0.1 * i, -40.0 + 10.0 * i++)));
			}
		};
		float[] once = {0.0F};
		threeCuts(helper, player, cow, () -> {
			helper.getLevel().addFreshEntity(dragon);
			allParts.run();
		}).thenExecuteFor(LANDED, allParts).thenExecute(() -> once[0] = lost(dragon)).thenExecuteFor(TwoKatanas.WAIT, allParts).thenExecute(() -> {
			float lost = lost(dragon);
			dragon.discard();
			measured("three cuts at a cow in front of the dragon did " + lost + " to it");
			helper.assertTrue(once[0] > 0.0F && once[0] <= DAMAGE && lost == once[0], "The dragon lost " + once[0] + " and then " + lost);
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			leave(player);
		}).thenSucceed();
	}

	// Who gets the next cut if somebody dies or leaves

	/** The target dies from the first cut, and the others go on without it. */
	@GameTest(maxTicks = 100)
	public void theTargetDies(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] pig = {null};
		threeCuts(helper, player, cow, () -> {
			pig[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			cow.setHealth(1.0F);
		}).thenExecute(() -> helper.assertTrue(cow.isDeadOrDying(), "The cow lives")).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, pig[0], DAMAGE, "The pig");
			helper.assertTrue(player.getLastHurtMob() == pig[0], "Their wolves go for " + player.getLastHurtMob());
		}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
			assertLost(helper, pig[0], 2.0 * DAMAGE, "The pig, where nobody else is left,");
			leave(player);
		}).thenSucceed();
	}

	/** Somebody dies from the second cut, and then the third one goes back to the target, or to somebody new if there is one. */
	@GameTest(maxTicks = 200)
	public void theSecondOneDies(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (boolean hasThird : new boolean[] {false, true}) {
			Fighter[] player = {null};
			Mob[] mobs = {null, null, null};
			sequence.thenExecute(() -> {
				player[0] = inTheMiddle(helper);
				mobs[0] = around(helper, EntityTypes.COW, 2.0, 0.0);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> click(player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
				heal(mobs[0]);
				mobs[1] = around(helper, EntityTypes.PIG, 1.8, 50.0);
				mobs[1].setHealth(1.0F);
				mobs[2] = around(helper, EntityTypes.PIG, hasThird ? 2.0 : 3.8, -50.0);
				click(player[0], mobs[0]);
			}).thenIdle(LANDED).thenExecute(() -> {
				helper.assertTrue(mobs[1].isDeadOrDying() && mobs[1].getKillCredit() == player[0], "The second one lives");
			}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
				assertLost(helper, mobs[0], hasThird ? DAMAGE : 2.0 * DAMAGE, "The target");
				assertLost(helper, mobs[2], hasThird ? DAMAGE : 0.0, "The third one");
				assertWorn(helper, player[0], 4, 2);
				leave(player[0]);
				Stream.of(mobs).forEach(Entity::discard);
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}

	/** Nobody is left, and the other katanas cut through the air: another sound, and no wear. */
	@GameTest(maxTicks = 100)
	public void cutsInTheAir(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		threeCuts(helper, player, cow, () -> {
			cow.setHealth(1.0F);
			player.messages(Packet.class);
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.equals(List.of("katana_cut", "entity.player.attack.sweep 1.5", "katana_cut", "entity.player.attack.weak 1.7", "katana_last_cut", "entity.player.attack.weak 2.0")), "It is " + seen);
			assertWorn(helper, player, 3, 1);
		}).thenIdle(PAUSE - ALL_LANDED).thenExecute(() -> {
			Mob next = around(helper, EntityTypes.COW, 2.0, 0.0);
			click(player, next);
			helper.assertTrue(player.getCurrentSwing().animation().equals(Step.SWING.animation()), "The next one is " + player.getCurrentSwing());
			leave(player);
		}).thenSucceed();
	}

	/** Whoever was hit can take a step back and is still hit, but not if they are gone. Somebody new has to be within reach. */
	@GameTest(maxTicks = 300)
	public void gettingAway(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		// The last one was too far away from the beginning.
		for (double step : new double[] {1.0, 4.0, 0.0}) {
			boolean isHit = step > 0.0;
			Fighter[] player = {null};
			Mob[] mobs = {null, null};
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, 0.5, MIDDLE, katana(), katana());
				mobs[0] = target(helper, EntityTypes.COW, 2.5, MIDDLE);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> click(player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
				heal(mobs[0]);
				mobs[1] = target(helper, EntityTypes.PIG, isHit ? 2.5 : 4.3, MIDDLE + 1.0);
				click(player[0], mobs[0]);
			}).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, mobs[1], isHit ? DAMAGE : 0.0, "The pig");
				mobs[1].teleportTo(mobs[1].getX() + step, mobs[1].getY(), mobs[1].getZ());
				mobs[0].discard();
			}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
				assertLost(helper, mobs[1], step == 1.0 ? 2.0 * DAMAGE : isHit ? DAMAGE : 0.0, "The pig " + step + " blocks further away");
				leave(player[0]);
				mobs[1].discard();
			});
		}

		sequence.thenSucceed();
	}

	// Who is spared

	/** Friends of the player and of everybody else. Neither the swing nor the cuts get to them, although they are nearer than the cow. */
	@GameTest(maxTicks = 300)
	public void friendsAreSafe(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, "shogun", MIDDLE, MIDDLE, katana(), katana());
		Fighter other = fighter(helper, 0.5, 0.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Mob cow = around(helper, EntityTypes.COW, 2.2, 0.0);
		Map<String, LivingEntity> safe = new LinkedHashMap<>();
		Mob[] chicken = {null};
		Scoreboard scoreboard = helper.getLevel().getScoreboard();
		PlayerTeam team = scoreboard.addPlayerTeam("shogun");
		team.setAllowFriendlyFire(false);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY).thenExecute(() -> {
			safe.put("villager", around(helper, EntityTypes.VILLAGER, 2.0, -40.0));
			safe.put("wandering trader", around(helper, EntityTypes.WANDERING_TRADER, 2.0, -35.0));
			safe.put("iron golem", around(helper, EntityTypes.IRON_GOLEM, 2.3, -30.0));
			Mob snowGolem = around(helper, EntityTypes.SNOW_GOLEM, 2.0, -25.0);
			// It may be too warm for them.
			snowGolem.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
			safe.put("snow golem", snowGolem);
			safe.put("copper golem", around(helper, EntityTypes.COPPER_GOLEM, 2.0, -20.0));
			Wolf wolf = around(helper, EntityTypes.WOLF, 2.0, -15.0);
			wolf.setOwner(player);
			safe.put("wolf of the player", wolf);
			wolf = around(helper, EntityTypes.WOLF, 2.0, -10.0);
			wolf.setOwner(other);
			safe.put("wolf of somebody else", wolf);
			Horse horse = around(helper, EntityTypes.HORSE, 2.3, 10.0);
			horse.setOwner(other);
			safe.put("horse", horse);
			Goat goat = around(helper, EntityTypes.GOAT, 2.0, 15.0);
			goat.setAttached(TameGoats.TAME, new TameGoat(EntityReference.of(other), false));
			safe.put("goat", goat);
			Mob leashed = around(helper, EntityTypes.SHEEP, 2.0, 20.0);
			leashed.setLeashedTo(other, true);
			safe.put("sheep on a lead", leashed);
			Mob ally = around(helper, EntityTypes.HUSK, 2.0, 25.0);
			scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
			safe.put("husk of the same team", ally);
			safe.put("armor stand", helper.spawn(EntityTypes.ARMOR_STAND, around(2.0, 30.0)));
			chicken[0] = around(helper, EntityTypes.CHICKEN, 2.5, 0.0);
			scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
		});
		double[] expected = {0.0};

		for (Step step : Step.values()) {
			sequence.thenExecute(() -> {
				if (step != Step.SWING) {
					chicken[0].snapTo(helper.absoluteVec(new Vec3(0.5, 1.0, 7.5)));
				}

				click(player, cow);
				expected[0] += step.hits() * DAMAGE;
			}).thenIdle(ALL_LANDED).thenExecute(() -> {
				safe.forEach((name, entity) -> assertLost(helper, entity, 0.0, "A " + name + " was hit by " + step + ":"));
				assertLost(helper, cow, expected[0], "The cow");
				assertLost(helper, chicken[0], 1.0, "The chicken that was swept");
			}).thenIdle(PAUSE - ALL_LANDED);
		}

		sequence.thenExecute(() -> {
			scoreboard.removePlayerTeam(team);
			measured("the swing and the cuts spare " + safe.keySet());
			leave(player, other);
		}).thenSucceed();
	}

	/** They look like friends, and aren't. */
	@GameTest(maxTicks = 400)
	public void strangersAreHit(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (EntityType<? extends Mob> type : List.of(EntityTypes.WOLF, EntityTypes.GOAT, EntityTypes.HORSE, EntityTypes.ZOMBIE_VILLAGER, EntityTypes.SHULKER, EntityTypes.CHICKEN, EntityTypes.COW)) {
			Fighter[] player = {null};
			Mob[] mobs = {null, null};
			sequence.thenExecute(() -> {
				player[0] = inTheMiddle(helper);
				mobs[0] = around(helper, EntityTypes.COW, 2.0, 0.0);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE).thenExecute(() -> {
				mobs[1] = around(helper, type, 2.1, 60.0);
				mobs[1].setCustomName(Component.literal("Nugget"));
				click(player[0], mobs[0]);
			}).thenIdle(LANDED).thenExecute(() -> {
				// The shell of a shulker takes a lot.
				helper.assertTrue(lost(mobs[1]) > 0.5F * DAMAGE, "A " + type + " only lost " + lost(mobs[1]));
				assertLost(helper, mobs[0], DAMAGE, "The cow");
				leave(player[0]);
				mobs[0].discard();
				mobs[1].discard();
			});
		}

		sequence.thenSucceed();
	}

	/** Where players may hurt each other, a cut looks for them as well. */
	@GameTest(maxTicks = 120)
	public void otherPlayers(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Fighter enemy = fighter(helper, 0.5, 0.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Fighter creative = fighter(helper, 0.5, 7.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Fighter watching = fighter(helper, 0.5, 6.5, ItemStack.EMPTY, ItemStack.EMPTY);
		creative.setGameMode(GameType.CREATIVE);
		watching.setGameMode(GameType.SPECTATOR);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		twoCuts(helper, player, cow, () -> {
			enemy.snapTo(helper.absoluteVec(around(2.1, -60.0)));
			creative.snapTo(helper.absoluteVec(around(1.8, 60.0)));
			watching.snapTo(helper.absoluteVec(around(1.8, 80.0)));
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The cow");
			assertLost(helper, enemy, DAMAGE, "Another player");
			assertLost(helper, creative, 0.0, "A player in creative mode");
			assertLost(helper, watching, 0.0, "A spectator");
			heal(enemy, cow);
			player.fights = false;
			enemy.fights = false;
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(player, cow)).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, cow, 3.0 * DAMAGE, "The cow");
			assertLost(helper, enemy, 0.0, "Another player without PvP");
			leave(player, enemy, creative, watching);
		}).thenSucceed();
	}

	/** Whoever points at a friend by mistake hits them once, as with a sword. The further cuts go to somebody else. */
	@GameTest(maxTicks = 100)
	public void pointingAtAFriend(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob villager = around(helper, EntityTypes.VILLAGER, 2.0, 0.0);
		Mob[] others = {null, null};
		threeCuts(helper, player, villager, () -> {
			others[0] = around(helper, EntityTypes.VILLAGER, 1.8, 50.0);
			others[1] = around(helper, EntityTypes.PIG, 2.0, -50.0);
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, villager, DAMAGE, "The villager at the crosshair");
			assertLost(helper, others[0], 0.0, "The one beside them");
			assertLost(helper, others[1], 2.0 * DAMAGE, "The pig");
			leave(player);
		}).thenSucceed();
	}

	/** The same with nobody else around, where the further cuts go into the air. Only who is after the player already gets all of them. */
	@GameTest(maxTicks = 600)
	public void aFriendAlone(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();
		StringBuilder results = new StringBuilder("the three cuts at somebody alone:");

		for (String who : List.of("villager", "wolf of the player", "wolf of somebody else", "horse", "sheep on a lead", "iron golem", "angry iron golem", "angry wolf of somebody else", "cow")) {
			boolean isFriend = !who.startsWith("angry") && !who.equals("cow");
			EntityType<? extends Mob> type = who.contains("villager") ? EntityTypes.VILLAGER : who.contains("wolf") ? EntityTypes.WOLF : who.contains("golem") ? EntityTypes.IRON_GOLEM
					: who.equals("horse") ? EntityTypes.HORSE : who.startsWith("sheep") ? EntityTypes.SHEEP : EntityTypes.COW;
			Fighter[] players = {null, null};
			Mob[] mob = {null};
			float[] most = {0.0F};
			sequence.thenExecute(() -> {
				players[0] = inTheMiddle(helper);
				players[1] = fighter(helper, 3.4, 0.5, ItemStack.EMPTY, ItemStack.EMPTY);
				mob[0] = around(helper, EntityTypes.COW, 2.0, 0.0);
			}).thenIdle(READY).thenExecute(() -> click(players[0], mob[0])).thenIdle(PAUSE).thenExecute(() -> click(players[0], mob[0])).thenIdle(PAUSE).thenExecute(() -> {
				mob[0].discard();
				mob[0] = around(helper, type, 2.0, 0.0);

				if (mob[0] instanceof Wolf wolf) {
					wolf.setOwner(who.endsWith("player") ? players[0] : players[1]);
				} else if (mob[0] instanceof Horse horse) {
					horse.setOwner(players[0]);
				} else if (who.endsWith("lead")) {
					mob[0].setLeashedTo(players[1], true);
				}

				if (who.startsWith("angry")) {
					mob[0].setTarget(players[0]);
				}

				click(players[0], mob[0]);
				// Horses heal by themselves now and then.
			}).thenExecuteFor(ALL_LANDED, () -> most[0] = Math.max(most[0], lost(mob[0]))).thenExecute(() -> {
				most[0] = Math.max(most[0], lost(mob[0]));
				results.append(" %s %.0f,".formatted(who, most[0]));
				helper.assertTrue(players[0].getCurrentSwing().animation().equals(Step.THREE_CUTS.animation()), "The arms do " + players[0].getCurrentSwing());
				helper.assertTrue(Math.abs(most[0] - (isFriend ? 1.0 : 3.0) * DAMAGE) < 0.01, who + " lost " + most[0]);
				assertWorn(helper, players[0], isFriend ? 3 : 4, isFriend ? 1 : 2);
				mob[0].dropLeash();
				mob[0].discard();
				leave(players);
			}).thenIdle(2);
		}

		sequence.thenExecute(() -> {
			measured(results.toString());
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
		}).thenSucceed();
	}

	/** Somebody protects one of them, and another one can't be hurt at all. The cut goes to the next one. */
	@GameTest(maxTicks = 100)
	public void protectedOnes(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		twoCuts(helper, player, cow, () -> {
			// So far from each other that they don't push.
			for (double angle : new double[] {45.0, 85.0, -60.0}) {
				others.add(around(helper, EntityTypes.PIG, 1.8 + 0.1 * others.size(), angle));
			}

			others.get(0).addTag(KatanaTest.PROTECTED);
			others.get(1).setPermanentlyInvulnerable(true);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The cow");
			assertUntouched(helper, others.get(0), "The protected one");
			assertUntouched(helper, others.get(1), "The invulnerable one");
			assertLost(helper, others.get(2), DAMAGE, "The last one");
			helper.assertTrue(Math.abs(player.getAttackStrengthScale(0.0F) - LANDED / 10.0F) < 0.11F, "The next click is at " + player.getAttackStrengthScale(0.0F));
			leave(player);
		}).thenSucceed();
	}

	/** A shield stops the first cut and the last one, which comes back to it, and the one between them goes to somebody else. That counts for the pattern too. */
	@GameTest(maxTicks = 100)
	public void behindAShield(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Fighter victim = fighter(helper, 6.0, MIDDLE, new ItemStack(Items.SHIELD), ItemStack.EMPTY);
		Mob[] pig = {null};
		victim.snapTo(victim.position(), 90.0F, 0.0F);
		threeCuts(helper, player, victim, () -> {
			pig[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			victim.startUsingItem(InteractionHand.MAIN_HAND);

			for (int i = 0; i < 10; i++) {
				victim.doTick();
			}
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "Behind the shield");
			assertLost(helper, pig[0], DAMAGE, "Beside it");
			helper.assertTrue(victim.getMainHandItem().getDamageValue() == 2 * (1 + (int) DAMAGE), "The shield wore out by " + victim.getMainHandItem().getDamageValue());
			victim.snapTo(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
		}).thenIdle(PAUSE - ALL_LANDED).thenExecute(() -> {
			click(player, pig[0]);
			helper.assertTrue(player.getCurrentSwing().animation().equals(Step.SWING.animation()), "The next click is " + player.getCurrentSwing());
			leave(player, victim);
		}).thenSucceed();
	}

	// The swing

	/**
	 * Every click that begins the pattern sweeps, also where an iron sword doesn't: while running, and in the air. It is a critical hit
	 * there, and pushes as far as from a runner.
	 */
	@GameTest(maxTicks = 300)
	public void theSwingAlwaysSweeps(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (boolean hasTwo : new boolean[] {true, false}) {
			for (String how : List.of("standing", "running", "falling", "weak")) {
				Fighter[] player = {null};
				Mob[] mobs = {null, null};
				sequence.thenExecute(() -> {
					player[0] = hasTwo ? inTheMiddle(helper) : fighter(helper, MIDDLE, MIDDLE, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY);
					mobs[0] = around(helper, EntityTypes.COW, 2.0, 0.0);
					mobs[0].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
					mobs[1] = around(helper, EntityTypes.PIG, 2.2, 35.0);
				}).thenIdle(how.equals("weak") ? 2 : READY).thenExecute(() -> {
					if (how.equals("weak")) {
						player[0].resetAttackStrengthTicker();
					}

					player[0].setSprinting(how.equals("running"));

					if (how.equals("falling")) {
						player[0].setOnGround(false);
						player[0].fallDistance = 1.0;
					}

					player[0].messages(Packet.class);
					click(player[0], mobs[0]);
					boolean sweeps = hasTwo && !how.equals("weak") || how.equals("standing");
					List<String> seen = soundsAndSlashes(player[0]);
					assertLost(helper, mobs[1], sweeps ? 1.0 : 0.0, how + (hasTwo ? " with two katanas" : " with an iron sword"));
					helper.assertTrue(seen.contains("entity.player.attack.sweep 1.0") == sweeps && seen.contains("katana_swing_from_the_right") == (hasTwo && sweeps), how + " it is " + seen);

					if (!how.equals("weak")) {
						assertLost(helper, mobs[0], how.equals("falling") ? 1.5 * DAMAGE : DAMAGE, how);
					}

					double speed = mobs[0].getDeltaMovement().horizontalDistance();
					double normal = how.equals("running") ? 0.7 : 0.4;
					helper.assertTrue(Math.abs(speed - (hasTwo ? normal / 3.0 : normal)) < 0.01, how + " it pushes with " + speed);
					leave(player[0]);
					mobs[0].discard();
					mobs[1].discard();
				}).thenIdle(2);
			}
		}

		sequence.thenSucceed();
	}

	/** The enchantment of the katana in the main hand makes the sweep as strong as that of a sword. */
	@GameTest(maxTicks = 60)
	public void sweepingEdge(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = fighter(helper, 1.5, 1.5, enchanted(helper, katana(), Enchantments.SWEEPING_EDGE, 3), katana());
		Fighter knight = fighter(helper, 1.5, 5.5, enchanted(helper, new ItemStack(Items.IRON_SWORD), Enchantments.SWEEPING_EDGE, 3), ItemStack.EMPTY);
		Mob first = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		Mob beside = target(helper, EntityTypes.PIG, 3.5, 2.6);
		Mob besideSecond = target(helper, EntityTypes.PIG, 3.5, 6.6);
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			click(samurai, first);
			click(knight, second);
			measured("the swing with Sweeping Edge III did " + lost(beside) + " beside its target, and an iron sword " + lost(besideSecond));
			helper.assertTrue(lost(beside) > 1.0F && lost(beside) == lost(besideSecond) && lost(first) == lost(second), "They lost " + lost(beside) + " and " + lost(besideSecond));
			leave(samurai, knight);
		}).thenSucceed();
	}

	// Enchantments and everything else that a hit does

	/** How far and how high everybody flies from a click of two katanas, and from an iron sword: about a third as far, and hardly up. */
	@GameTest(maxTicks = 2400)
	public void softPushes(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (EntityType<? extends Mob> type : List.of(EntityTypes.HUSK, EntityTypes.ZOMBIE, EntityTypes.SPIDER, EntityTypes.COW)) {
			Map<String, Double> ways = new LinkedHashMap<>();
			Map<String, Double> heights = new LinkedHashMap<>();
			boolean[] burns = {false};

			for (String how : List.of("an iron sword", "the swing", "the two cuts", "the three cuts", "the sweep of an iron sword", "the sweep of the swing", "a weak click of an iron sword", "a weak click")) {
				boolean isSword = how.endsWith("iron sword");
				boolean isWeak = how.startsWith("a weak click");
				boolean isSwept = how.startsWith("the sweep");
				Fighter[] player = {null};
				Mob[] mobs = {null, null};
				double[] height = {0.0};
				sequence.thenExecute(() -> {
					player[0] = isSword ? fighter(helper, 1.0, MIDDLE, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY) : fighter(helper, 1.0, MIDDLE, katana(), katana());
					mobs[1] = target(helper, type, 3.0, isSwept ? MIDDLE + 1.4 : MIDDLE);
					mobs[0] = isSwept ? target(helper, EntityTypes.COW, 3.0, MIDDLE) : mobs[1];
					// Zombies burn by day, and who was hurt by that a moment ago isn't pushed by any sword.
					mobs[1].addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
				}).thenIdle(READY);

				for (int i = List.of("the swing", "the two cuts", "the three cuts").indexOf(how); i > 0; i--) {
					sequence.thenExecute(() -> strike(helper, player[0], mobs[0])).thenIdle(PAUSE);
				}

				if (isWeak) {
					sequence.thenExecute(() -> player[0].resetAttackStrengthTicker()).thenIdle(3);
				}

				sequence.thenExecute(() -> {
					// The second of the two cuts came after the last time.
					mobs[1].setHealth(mobs[1].getMaxHealth());
					mobs[1].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
					click(player[0], mobs[0]);
				}).thenExecuteFor(25, () -> height[0] = Math.max(height[0], helper.relativeVec(mobs[1].position()).y - 1.0)).thenExecute(() -> {
					if (isWeak) {
						helper.assertTrue(lost(mobs[1]) > 0.0F && lost(mobs[1]) < 0.5F * DAMAGE, how + " did " + lost(mobs[1]));
					} else {
						assertLost(helper, mobs[1], isSwept ? 1.0 : DAMAGE * Math.max(List.of("the swing", "the two cuts", "the three cuts").indexOf(how) + 1, 1), how + ", " + (mobs[1].isOnFire() ? "on fire, " : ""));
					}

					burns[0] |= mobs[1].isOnFire();
					ways.put(how, mobs[1].position().distanceTo(helper.absoluteVec(new Vec3(3.0, 1.0, isSwept ? MIDDLE + 1.4 : MIDDLE))));
					heights.put(how, height[0]);
					leave(player[0]);
					mobs[0].discard();
					mobs[1].discard();
				}).thenIdle(1);
			}

			sequence.thenExecute(() -> {
				measured("a " + type.toShortString() + " flies so many blocks: " + ways + ", and so high: " + heights + (burns[0] ? ", and it was on fire" : ""));
				ways.forEach((how, way) -> {
					if (!how.endsWith("iron sword")) {
						double normal = ways.get(how.startsWith("the sweep") ? "the sweep of an iron sword" : how.equals("a weak click") ? "a weak click of an iron sword" : "an iron sword");
						helper.assertTrue(way > 0.3 && way < 0.4 * normal && heights.get(how) < 0.4, "A " + type + " flies " + way + " blocks from " + how + ", and " + normal + " from a sword");
					}
				});
			});
		}

		sequence.thenSucceed();
	}

	/** Most clicks of somebody who clicks all the time are weak, and they don't throw a husk out of reach either. */
	@GameTest(maxTicks = 900)
	public void fastClicksDontPushAway(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (int pause : new int[] {1, 3, 5, 7, 8}) {
			for (boolean runs : new boolean[] {false, true}) {
				Fighter[] player = {null};
				Mob[] husk = {null};
				double[] furthest = {0.0};
				double[] highest = {0.0};
				sequence.thenExecute(() -> {
					player[0] = fighter(helper, 2.0, MIDDLE, katana(), katana());
					husk[0] = target(helper, EntityTypes.HUSK, 4.0, MIDDLE);
					husk[0].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
				}).thenIdle(READY);

				for (int i = 0; i < 60; i++) {
					boolean clicks = i % pause == 0;
					sequence.thenExecute(() -> {
						if (clicks) {
							player[0].setSprinting(runs);
							click(player[0], husk[0]);
						}
					}).thenIdle(1).thenExecute(() -> {
						furthest[0] = Math.max(furthest[0], husk[0].distanceTo(player[0]));
						highest[0] = Math.max(highest[0], helper.relativeVec(husk[0].position()).y - 1.0);
						helper.assertTrue(player[0].isWithinEntityInteractionRange(husk[0], 0.0), "With a click every " + pause + " ticks it is out of reach: " + helper.relativeVec(husk[0].position()));
					});
				}

				sequence.thenExecute(() -> {
					measured("a husk that is clicked at every " + pause + " ticks" + (runs ? " by a runner" : "") + " is never further away than " + furthest[0] + " and higher than " + highest[0] + ", and lost " + lost(husk[0]));
					helper.assertTrue(lost(husk[0]) > 1.5F * DAMAGE && highest[0] < 0.4, "It lost " + lost(husk[0]) + " and was " + highest[0] + " blocks high");
					leave(player[0]);
					husk[0].discard();
				}).thenIdle(1);
			}
		}

		sequence.thenSucceed();
	}

	/** Ten clicks at full speed by somebody who stands still, at a husk that does nothing, and at two more beside it. All stay within reach. */
	@GameTest(maxTicks = 700)
	public void pushesDontAddUp(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (double distance : new double[] {1.6, 2.4, 3.1}) {
			for (int count : new int[] {1, 3}) {
				Fighter[] player = {null};
				List<Mob> husks = new ArrayList<>();
				sequence.thenExecute(() -> {
					player[0] = fighter(helper, 2.0, MIDDLE, katana(), katana());

					for (int i = 0; i < count; i++) {
						Mob husk = target(helper, EntityTypes.HUSK, 2.0 + distance, MIDDLE + (i + 1) / 2 * (i % 2 == 0 ? -1.1 : 1.1));
						husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
						husks.add(husk);
					}
				}).thenIdle(READY);

				for (int i = 0; i < 10; i++) {
					sequence.thenExecute(() -> click(player[0], husks.getFirst())).thenIdle(PAUSE).thenExecute(() -> helper.assertTrue(player[0].isWithinEntityInteractionRange(husks.getFirst(), 0.0),
							"It is out of reach: " + helper.relativeVec(husks.getFirst().position())));
				}

				sequence.thenExecute(() -> {
					if (count == 1) {
						assertLost(helper, husks.getFirst(), 19.0 * DAMAGE, "From " + distance + " blocks");
					}

					List<Double> distances = husks.stream().map(husk -> (double) husk.distanceTo(player[0])).toList();
					measured("after ten clicks at " + count + " husks that were " + distance + " blocks away, they are " + distances);
					helper.assertTrue(distances.stream().allMatch(far -> far < 4.0), "They are far away: " + distances);
					leave(player[0]);
					husks.forEach(Entity::discard);
				}).thenIdle(1);
			}
		}

		sequence.thenSucceed();
	}

	/** Each of them gets what the katana can do that cuts them, and its enchantment pushes as hard as always. */
	@GameTest(maxTicks = 100)
	public void enchantmentsForEach(GameTestHelper helper) {
		ground(helper);
		ItemStack main = enchanted(helper, katana(), Enchantments.SHARPNESS, 5);
		ItemStack off = enchanted(helper, enchanted(helper, enchanted(helper, katana(), Enchantments.SMITE, 5), Enchantments.FIRE_ASPECT, 2), Enchantments.KNOCKBACK, 2);
		Fighter player = fighter(helper, 1.5, 1.5, main, off);
		Fighter knight = fighter(helper, 1.5, 4.9, off.copy(), ItemStack.EMPTY);
		Mob husk = target(helper, EntityTypes.HUSK, 3.5, 1.5);
		Mob[] others = {null, null};
		double[] speeds = {0.0, 0.0};
		threeCuts(helper, player, husk, () -> {
			// Alone it got the cut of the other one before.
			husk.clearFire();

			for (int i = 0; i < 2; i++) {
				// Both right in front of their fighter's left side.
				others[i] = target(helper, EntityTypes.HUSK, 3.2, 2.6 + 3.4 * i);
				others[i].getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
				others[i].addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
			}
		}).thenIdle(LANDED).thenExecute(() -> {
			speeds[0] = others[0].getDeltaMovement().horizontalDistance();
			assertLost(helper, husk, DAMAGE + 3.0, "With sharpness");
			assertLost(helper, others[0], DAMAGE + 12.5, "With smite");
			helper.assertTrue(others[0].isOnFire() && !husk.isOnFire(), "The wrong one burns");
			click(knight, others[1]);
			assertLost(helper, others[1], DAMAGE + 12.5, "From one katana");
		}).thenIdle(1).thenExecute(() -> {
			speeds[1] = others[1].getDeltaMovement().horizontalDistance();
			measured("the cut of the other katana with Knockback II pushes with " + speeds[0] + ", and a hit of it alone with " + speeds[1]);
			// A hit pushes with 0.4, or a third of it, and half of that is left when the 1.0 of the enchantment comes.
			helper.assertTrue(Math.abs(speeds[0] / speeds[1] - 0.9) < 0.02, "They fly with " + speeds[0] + " and " + speeds[1]);
		}).thenIdle(TwoKatanas.WAIT - 1).thenExecute(() -> {
			assertLost(helper, husk, 2.0 * (DAMAGE + 3.0), "With the third cut, as the other one is gone,");
			helper.assertTrue(wear(main) == 4 && wear(off) == 2, "They wore out by " + wear(main) + " and " + wear(off));
			leave(player, knight);
		}).thenSucceed();
	}

	/** Only the first cut can be a critical one, and only that one has the push of a runner. */
	@GameTest(maxTicks = 150)
	public void criticalAndSprinting(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] other = {null, null};
		twoCuts(helper, player, cow, () -> {
			other[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			player.setOnGround(false);
			player.fallDistance = 1.0;
			player.messages(Packet.class);
		}).thenExecute(() -> {
			assertLost(helper, cow, 1.5 * DAMAGE, "From a fall");
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.size() == 3 && seen.contains("entity.player.attack.crit 1.0"), "It is " + seen);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 1.5 * DAMAGE, "With both cuts");
			assertLost(helper, other[0], DAMAGE, "Beside it");
			player.setOnGround(true);
			player.fallDistance = 0.0;
			other[0].discard();
			heal(cow);
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> {
			other[1] = around(helper, EntityTypes.COW, 2.0, -50.0);

			for (Mob mob : List.of(cow, other[1])) {
				mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
			}

			player.setSprinting(true);
			click(player, cow);
			double speed = cow.getDeltaMovement().horizontalDistance();
			helper.assertTrue(Math.abs(speed - 0.7 / 3.0) < 0.01, "It flies with " + speed);
			helper.assertFalse(player.isSprinting(), "They should have stopped sprinting");
		}).thenIdle(LANDED).thenExecute(() -> {
			double speed = other[1].getDeltaMovement().horizontalDistance();
			assertLost(helper, other[1], DAMAGE, "The other one");
			helper.assertTrue(speed > 0.05 && speed < 0.15, "The other one flies with " + speed);
			leave(player);
		}).thenSucceed();
	}

	/** Whoever dies from the thorns of the second one doesn't cut a third time, and drops two katanas. */
	@GameTest(maxTicks = 100)
	public void thornsOfTheSecondOne(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] husk = {null};
		threeCuts(helper, player, cow, () -> {
			husk[0] = around(helper, EntityTypes.HUSK, 2.0, 50.0);
			husk[0].setItemSlot(EquipmentSlot.CHEST, enchanted(helper, new ItemStack(Items.LEATHER_CHESTPLATE), Enchantments.THORNS, 10));
			player.setHealth(0.5F);
			player.damageCooldownTime = 0;
		}).thenIdle(LANDED).thenExecute(() -> {
			helper.assertTrue(player.isDeadOrDying() && lost(husk[0]) > 0.0F, "They live, and the husk lost " + lost(husk[0]));
		}).thenIdle(TwoKatanas.WAIT + 1).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The cow");
			List<ItemEntity> drops = helper.getEntities(EntityTypes.ITEM);
			helper.assertTrue(drops.size() == 2 && drops.stream().allMatch(drop -> drop.getItem().is(Katanas.KATANA)) && drops.stream().mapToInt(drop -> wear(drop.getItem())).sum() == 5, "They dropped " + drops.stream().map(ItemEntity::getItem).toList());
			leave(player);
		}).thenSucceed();
	}

	/** If the other katana breaks at the second cut, the first one goes on alone. */
	@GameTest(maxTicks = 100)
	public void breakingInTheMiddle(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		threeCuts(helper, player, cow, () -> player.getOffhandItem().setDamageValue(player.getOffhandItem().getMaxDamage() - 1)).thenIdle(ALL_LANDED + 1).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With the last cut of the other katana");
			helper.assertTrue(player.getOffhandItem().isEmpty() && wear(player.getMainHandItem()) == 3, "They hold " + player.getMainHandItem() + " and " + player.getOffhandItem());
		}).thenIdle(READY).thenExecute(() -> {
			heal(cow);
			click(player, cow);
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "With one left");
			leave(player);
		}).thenSucceed();
	}

	// Several players, and others who attack

	/** Cuts of two players that go to the same one both count, and a click on somebody who was hurt a moment ago does as little as one with a sword. */
	@GameTest(maxTicks = 200)
	public void twoPlayersAtTheSameMobs(GameTestHelper helper) {
		ground(helper);
		Fighter first = fighter(helper, 2.0, 2.5, katana(), katana());
		Fighter second = fighter(helper, 2.0, 5.5, katana(), katana());
		first.fights = false;
		second.fights = false;
		List<Mob> mobs = new ArrayList<>();

		for (int i = 0; i < 3; i++) {
			mobs.add(target(helper, EntityTypes.HUSK, 3.6, 3.0 + i));
		}

		Runnable healAll = () -> mobs.forEach(KatanaTest::heal);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, first, mobs.get(0))).thenExecute(healAll).thenExecute(() -> strike(helper, second, mobs.get(2))).thenExecute(healAll).thenIdle(PAUSE).thenExecute(() -> {
			click(first, mobs.get(0));
			click(second, mobs.get(2));
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, mobs.get(0), DAMAGE, "The first one");
			assertLost(helper, mobs.get(1), 2.0 * DAMAGE, "The one between them");
			assertLost(helper, mobs.get(2), DAMAGE, "The last one");
			assertWorn(helper, first, 2, 1);
			assertWorn(helper, second, 2, 1);
			healAll.run();
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> {
			click(first, mobs.get(1));
			click(second, mobs.get(1));
		}).thenIdle(ALL_LANDED).thenExecute(() -> {
			// The first cut of the second player is lost.
			assertLost(helper, mobs.get(1), DAMAGE, "The one that both clicked at");
			helper.assertTrue(lost(mobs.get(0)) + lost(mobs.get(2)) == 4.0F * DAMAGE, "The others lost " + lost(mobs.get(0)) + " and " + lost(mobs.get(2)));
			assertLost(helper, first, 0.0, "The first player");
			assertLost(helper, second, 0.0, "The second player");
			leave(first, second);
		}).thenSucceed();
	}

	/** Some mods attack everyone around with one click. Only the first of these attacks is charged, so it is the only one that counts. */
	@GameTest(maxTicks = 100)
	public void attacksOfOtherMods(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] others = {null, null};
		float[] weak = {0.0F};
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(2).thenExecute(() -> {
			player.stabAttack(EquipmentSlot.MAINHAND, cow, DAMAGE, true, false, false);
			cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
			helper.assertTrue(lost(cow) > 0.0F, "It did nothing");
			heal(cow);
		}).thenIdle(PAUSE).thenExecute(() -> {
			others[0] = around(helper, EntityTypes.PIG, 2.0, 120.0);
			others[1] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			player.attack(cow);
			player.attack(others[0]);
			player.attack(others[1]);
			weak[0] = lost(others[0]);
			helper.assertTrue(weak[0] > 0.0F && weak[0] < 2.0F && lost(others[1]) == weak[0], "The others lost " + weak[0] + " and " + lost(others[1]));
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "The first one");
			assertLost(helper, others[1], weak[0] + DAMAGE, "Beside it");
			assertLost(helper, others[0], weak[0], "The one behind");
			helper.assertTrue(wear(player.getOffhandItem()) == 1, "The second katana hit " + wear(player.getOffhandItem()) + " times");
			leave(player);
		}).thenSucceed();
	}

	/** Something in the main hand that isn't a katana, or nothing in the other one, and there is no pattern. */
	@GameTest(maxTicks = 200)
	public void oneAloneHasNoPattern(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = fighter(helper, 1.5, 1.5, katana(), ItemStack.EMPTY);
		Fighter knight = fighter(helper, 1.5, 5.5, new ItemStack(Items.IRON_SWORD), katana());
		Mob first = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		Mob beside = target(helper, EntityTypes.CHICKEN, 4.3, 1.5);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (int i = 1; i <= 6; i++) {
			int clicks = i;
			sequence.thenExecute(() -> {
				samurai.messages(Packet.class);
				click(samurai, first);
				click(knight, second);
				List<String> seen = soundsAndSlashes(samurai);
				helper.assertTrue(seen.equals(List.of("entity.player.attack.sweep 1.0", "sweep_attack")), "Click " + clicks + " is " + seen);
			}).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, first, DAMAGE * clicks, "With one katana");
				assertLost(helper, second, DAMAGE * clicks, "With a sword");
				assertLost(helper, beside, clicks, "Swept away");
			}).thenIdle(READY - LANDED);
		}

		sequence.thenExecute(() -> leave(samurai, knight)).thenSucceed();
	}

	/** In creative mode nothing wears out, and the reach is longer. */
	@GameTest(maxTicks = 100)
	public void creativeMode(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 0.5, MIDDLE, katana(), katana());
		player.setGameMode(GameType.CREATIVE);
		Mob cow = target(helper, EntityTypes.COW, 2.5, MIDDLE);
		Mob far = target(helper, EntityTypes.HUSK, 5.2, 5.0);
		twoCuts(helper, player, cow, () -> player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40))).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE + 3.0, "The cow");
			assertLost(helper, far, DAMAGE + 3.0, "The husk further away");
			helper.assertTrue(wear(player.getMainHandItem()) == 0 && wear(player.getOffhandItem()) == 0, "They wore out");
			leave(player);
		}).thenSucceed();
	}

	// What the client knows

	/** How much is left of each hit if somebody waited for so many ticks. */
	private static double strength(int waited) {
		double charge = Math.min((waited + 0.5) / 10.0, 1.0);
		return 0.2 + 0.8 * charge * charge;
	}

	/**
	 * A client that the server is far away from: everything takes some ticks in both directions, and not always the same time. What the
	 * player sees has to be what happens, and no cut gets lost, for clicks as fast as they can, for the ones around the moment at which the
	 * pattern is forgotten, and after weak ones, which the client shows as a normal swing.
	 */
	@GameTest(maxTicks = 2100)
	public void movementsFitFromFarAway(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ExpectedStep expected = new ExpectedStep();
		TreeMap<Long, List<Runnable>> events = new TreeMap<>();
		List<KatanaNext> answers = new ArrayList<>();
		List<String> wrong = new ArrayList<>();
		int[] clicks = {0};
		int[] seen = new int[3];
		RandomSource random = RandomSource.create(7L);
		long[] next = {READY};
		long[] last = {0L, 0L};
		// When the client and the server had the click before, and how much damage it may have done.
		long[] before = {0L, 0L};
		double[] damage = {0.0, 0.0};
		Map<Long, Integer> waits = new TreeMap<>();
		// In each tick it comes after the player got older.
		helper.startSequence().thenExecuteFor(2000, () -> {
			long now = helper.getTick();

			if (now == next[0]) {
				int waited = (int) (now - before[0]);
				before[0] = now;
				next[0] += ++clicks[0] % 5 == 0 ? 27 + random.nextInt(8) : clicks[0] % 7 == 3 ? 5 + random.nextInt(4) : 9 + random.nextInt(3);
				// Messages don't overtake each other.
				last[0] = Math.max(last[0], now + 4 + random.nextInt(3));
				// Too weak, and the client doesn't tell.
				KatanaClick click = waited < 9 ? null : expected.click((int) now, waited);
				events.computeIfAbsent(last[0], time -> new ArrayList<>()).add(() -> {
					waits.merge(helper.getTick() - before[1] - waited, 1, Integer::sum);
					before[1] = helper.getTick();

					if (click == null) {
						Step step = TwoKatanas.answer(player, 0).step();
						click(player, cow);
						damage[1] += DAMAGE;

						if (TwoKatanas.answer(player, 0).step() != step) {
							wrong.add("a weak click after " + waited + " ticks was " + step);
						}

						return;
					}

					if (lost(cow) < damage[0] - 0.01 || lost(cow) > damage[1] + 0.01) {
						wrong.add("before click " + click.number() + " it lost " + lost(cow) + " instead of " + damage[0] + " to " + damage[1]);
					}

					cow.setHealth(cow.getMaxHealth());
					damage[0] = DAMAGE * click.step().hits() * strength(waited);
					// Whoever clicked after 9 ticks can also have luck on the way.
					damage[1] = DAMAGE * click.step().hits();
					TwoKatanas.hear(player, click);
					click(player, cow);
					Step step = Step.of(player.getCurrentSwing().animation());

					if (step != click.step()) {
						wrong.add("click " + click.number() + " after " + waited + " ticks: " + click.step() + " is " + step);
					} else {
						seen[step.ordinal()]++;
					}

					KatanaNext answer = TwoKatanas.answer(player, click.number());
					last[1] = Math.max(last[1], helper.getTick() + 4 + random.nextInt(3));
					events.computeIfAbsent(last[1], time -> new ArrayList<>()).add(() -> {
						answers.add(answer);
						expected.correct(answer, (int) helper.getTick());
					});
				});
			}

			while (!events.isEmpty() && events.firstKey() <= now) {
				events.pollFirstEntry().getValue().forEach(Runnable::run);
			}
		}).thenExecute(() -> {
			measured("of " + clicks[0] + " clicks with a delay of 8 to 12 ticks " + seen[0] + " were a swing, " + seen[1] + " two cuts and " + seen[2] + " three. So often did the time between two of them change by so much on the way: " + waits + ". These were wrong: " + wrong);
			helper.assertTrue(wrong.isEmpty() && clicks[0] > 130 && answers.size() > 110 && Math.min(Math.min(seen[0], seen[1]), seen[2]) > 15 && waits.getOrDefault(-2L, 0) > 5, "Wrong: " + wrong);
			leave(player);
		}).thenSucceed();
	}

	/** A click that lands on a shield, or a katana that leaves the hand, and the client knows it as soon as it hears of it. */
	@GameTest(maxTicks = 100)
	public void theClientIsCorrected(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ExpectedStep expected = new ExpectedStep();
		Runnable clickAtCow = () -> {
			KatanaClick click = expected.click(player.tickCount, PAUSE);
			TwoKatanas.hear(player, click);
			click(player, cow);
			expected.correct(TwoKatanas.answer(player, click.number()), player.tickCount);
		};
		Consumer<Step> look = step -> helper.assertTrue(player.getCurrentSwing().animation().equals(step.animation()), "Instead of " + step + " it is " + player.getCurrentSwing());
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			cow.setPermanentlyInvulnerable(true);
			clickAtCow.run();
			look.accept(Step.SWING);
		}).thenIdle(PAUSE).thenExecute(() -> {
			cow.setPermanentlyInvulnerable(false);
			clickAtCow.run();
			look.accept(Step.SWING);
		}).thenIdle(PAUSE).thenExecute(() -> {
			clickAtCow.run();
			look.accept(Step.TWO_CUTS);
			press(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND);
		}).thenIdle(PAUSE).thenExecute(() -> {
			expected.correct(TwoKatanas.answer(player, 3), player.tickCount);
			helper.assertTrue(expected.click(player.tickCount, PAUSE).step() == Step.SWING, "The client doesn't know that they start over");
			// Somebody who only says that it is their turn for three cuts doesn't get them.
			TwoKatanas.hear(player, new KatanaClick(5, Step.THREE_CUTS, PAUSE));
			click(player, cow);
			look.accept(Step.SWING);
			leave(player);
		}).thenSucceed();
	}

	/** The clicks that come while the katanas still move don't stop them in the middle, and nobody sees another swing. */
	@GameTest(maxTicks = 100)
	public void weakClicksDontStopTheMovement(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		threeCuts(helper, player, cow, () -> {
		}).thenIdle(5).thenExecute(() -> {
			click(player, cow);
			helper.assertTrue(player.getCurrentSwing().animation().equals(Step.THREE_CUTS.animation()), "The arms do " + player.getCurrentSwing());
		}).thenIdle(2).thenExecute(() -> {
			assertLost(helper, cow, 3.0 * DAMAGE, "With a weak click in between");
			player.connection.handlePunch(new ServerboundPunchPacket());
			helper.assertTrue(player.getCurrentSwing().animation().equals(Step.THREE_CUTS.animation()), "The arms do " + player.getCurrentSwing());
		}).thenIdle(PAUSE).thenExecute(() -> {
			player.connection.handlePunch(new ServerboundPunchPacket());
			helper.assertTrue(player.getCurrentSwing() != null && Step.of(player.getCurrentSwing().animation()) == null, "A click into the air does " + player.getCurrentSwing());
			leave(player);
		}).thenSucceed();
	}

	// Compared with swords

	/** Ten charged clicks at the middle one of some cows side by side. */
	private static void tenClicks(GameTestHelper helper, int count, double[] expected) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();
		StringBuilder results = new StringBuilder("10 clicks at " + count + " cows side by side:");

		for (Map.Entry<String, Supplier<ItemStack>> weapon : weapons().entrySet()) {
			boolean hasTwo = weapon.getKey().equals("two katanas");
			Fighter[] player = {null};
			List<Mob> cows = new ArrayList<>();
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, MIDDLE, MIDDLE, weapon.getValue().get(), hasTwo ? katana() : ItemStack.EMPTY);

				for (int i = 0; i < count; i++) {
					cows.add(around(helper, EntityTypes.COW, 2.0 + 0.1 * i, (i + 1) / 2 * (i % 2 == 0 ? -35.0 : 35.0)));
				}
			}).thenIdle(READY);

			for (int i = 0; i < 10; i++) {
				sequence.thenExecute(() -> click(player[0], cows.getFirst())).thenIdle(hasTwo ? PAUSE : 13);
			}

			sequence.thenExecute(() -> {
				double sum = cows.stream().mapToDouble(KatanaTest::lost).sum();
				results.append(" %s %s, together %.0f;".formatted(weapon.getKey(), cows.stream().map(KatanaTest::lost).toList(), sum));

				if (hasTwo) {
					for (int i = 0; i < count; i++) {
						assertLost(helper, cows.get(i), expected[i], "Number " + i);
					}
				}

				leave(player[0]);
				cows.forEach(Entity::discard);
			}).thenIdle(2);
		}

		sequence.thenExecute(() -> measured(results.toString())).thenSucceed();
	}

	private static Map<String, Supplier<ItemStack>> weapons() {
		Map<String, Supplier<ItemStack>> weapons = new LinkedHashMap<>();
		weapons.put("two katanas", KatanaTest::katana);
		weapons.put("an iron sword", () -> new ItemStack(Items.IRON_SWORD));
		weapons.put("a netherite sword", () -> new ItemStack(Items.NETHERITE_SWORD));
		return weapons;
	}

	@GameTest(maxTicks = 600)
	public void tenClicksAtOne(GameTestHelper helper) {
		tenClicks(helper, 1, new double[] {114.0});
	}

	/** The other one gets a cut from each click that has more than one, and the 1 of the sweep from the four swings. */
	@GameTest(maxTicks = 600)
	public void tenClicksAtTwo(GameTestHelper helper) {
		tenClicks(helper, 2, new double[] {78.0, 40.0});
	}

	/** In three clicks: three cuts for the target, two for the nearest one, and one for the last one. */
	@GameTest(maxTicks = 600)
	public void tenClicksAtThree(GameTestHelper helper) {
		tenClicks(helper, 3, new double[] {60.0, 40.0, 22.0});
	}

	/** Six husks that stand around the front of the player, and a click at the nearest one left whenever the weapon is ready. */
	@GameTest(maxTicks = 1200)
	public void sixHusks(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();
		StringBuilder results = new StringBuilder("six husks:");
		Map<String, Integer> times = new LinkedHashMap<>();

		for (Map.Entry<String, Supplier<ItemStack>> weapon : weapons().entrySet()) {
			boolean hasTwo = weapon.getKey().equals("two katanas");
			Fighter[] player = {null};
			List<Mob> husks = new ArrayList<>();
			int[] clicks = {0};
			long[] start = {0L};
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, MIDDLE, MIDDLE, weapon.getValue().get(), hasTwo ? katana() : ItemStack.EMPTY);

				for (int i = 0; i < 6; i++) {
					Vec3 pos = around(2.0 + 0.05 * i, -62.5 + 25.0 * i);
					Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, pos);
					husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
					husks.add(husk);
				}
			}).thenIdle(READY).thenExecute(() -> start[0] = helper.getTick()).thenWaitUntil(() -> {
				Mob target = husks.stream().filter(LivingEntity::isAlive).findFirst().orElse(null);

				if (target != null && player[0].getAttackStrengthScale(0.0F) >= 1.0F) {
					click(player[0], target);
					clicks[0]++;
				}

				helper.assertTrue(husks.stream().noneMatch(LivingEntity::isAlive), "There are some left");
			}).thenExecute(() -> {
				int ticks = (int) (helper.getTick() - start[0]);
				times.put(weapon.getKey(), ticks);
				results.append(" %s: %d clicks in %.1f seconds;".formatted(weapon.getKey(), clicks[0], ticks / 20.0));
				leave(player[0]);
				husks.forEach(Entity::discard);
				helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			}).thenIdle(2);
		}

		sequence.thenExecute(() -> {
			measured(results.toString());
			helper.assertTrue(times.get("two katanas") < times.get("an iron sword"), "Two katanas are slower than an iron sword: " + times);
		}).thenSucceed();
	}
}
