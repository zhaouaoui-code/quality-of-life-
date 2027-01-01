package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.cubemob.Slime;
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
import qualityoflife.katana.Katanas;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.test.KatanaTest.Fighter;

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

/** The pattern of two katanas, a strike and two one-twos, and everybody whom a one-two hits. */
public class OneTwoTest {
	/** In the middle of the ground, with place on all sides. They look to the east. */
	private static final double MIDDLE = 4.0;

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

	/** A strike at somebody, and then a one-two. What happens in between comes right before the one-two, so that the strike sweeps nobody away. */
	private static GameTestSequence oneTwo(GameTestHelper helper, ServerPlayer player, LivingEntity aimed, Runnable before) {
		return helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, aimed)).thenIdle(PAUSE).thenExecute(() -> {
			before.run();
			click(player, aimed);
		});
	}

	private static int wear(ItemStack katana) {
		return katana.getDamageValue();
	}

	// The pattern

	/** Twelve clicks in a row: how much they do, how they sound, and what one sees of them. */
	@GameTest(maxTicks = 200)
	public void strikeOneTwoOneTwo(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		List<List<String>> expected = List.of(
				List.of("entity.player.attack.sweep 1.0", "sweep_attack"),
				List.of("entity.player.attack.sweep 1.1", "katana_slash_from_the_right", "entity.player.attack.sweep 1.2", "katana_slash_from_the_left"),
				List.of("entity.player.attack.sweep 1.3", "katana_slash_from_the_right", "entity.player.attack.sweep 1.4", "katana_slash_from_the_left"));
		StringBuilder hits = new StringBuilder();
		GameTestSequence sequence = helper.startSequence().thenIdle(READY).thenExecute(() -> player.messages(Packet.class));

		for (int i = 0; i < 12; i++) {
			int step = i % 3;
			sequence.thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
				hits.append(' ').append(Math.round(lost(cow) / DAMAGE));
				assertLost(helper, cow, step == 0 ? DAMAGE : 2.0 * DAMAGE, "With these hits:" + hits);
				cow.setHealth(cow.getMaxHealth());
				List<String> seen = soundsAndSlashes(player);
				helper.assertTrue(seen.equals(expected.get(step)), "Step " + step + " is " + seen);
			}).thenIdle(PAUSE - LANDED);
		}

		sequence.thenExecute(() -> {
			measured("12 clicks at full speed hit so often:" + hits);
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
		}).thenIdle(TwoKatanas.PATIENCE + 1 - LANDED).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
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

	// Everyone within reach

	/** Each of them gets both hits with all their damage, and each katana wears out once. */
	@GameTest(maxTicks = 100)
	public void everyoneInFront(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		float[] food = {0.0F};
		oneTwo(helper, player, cow, () -> {
			others.add(around(helper, EntityTypes.PIG, 2.2, 45.0));
			others.add(around(helper, EntityTypes.HUSK, 2.5, -50.0));
			others.add(around(helper, EntityTypes.CREEPER, 1.5, 85.0));
			others.add(around(helper, EntityTypes.CHICKEN, 2.0, -88.0));
			player.messages(Packet.class);
			player.getFoodData().setSaturation(5.0F);
		}).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "With the first hit");
			others.forEach(mob -> assertLost(helper, mob, DAMAGE, "With the first hit beside it"));
			helper.assertTrue(wear(player.getMainHandItem()) == 2 && wear(player.getOffhandItem()) == 0, "They wore out by " + wear(player.getMainHandItem()) + " and " + wear(player.getOffhandItem()));
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.equals(List.of("entity.player.attack.sweep 1.1", "katana_slash_from_the_right")), "It is " + seen);
			helper.assertTrue(player.getLastHurtMob() == cow, "Their wolves go for " + player.getLastHurtMob());
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With both hits");
			others.forEach(mob -> assertLost(helper, mob, 2.0 * DAMAGE, "With both hits beside it"));
			helper.assertTrue(wear(player.getMainHandItem()) == 2 && wear(player.getOffhandItem()) == 1, "They wore out by " + wear(player.getMainHandItem()) + " and " + wear(player.getOffhandItem()));
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.equals(List.of("entity.player.attack.sweep 1.2", "katana_slash_from_the_left")), "It is " + seen);
			helper.assertTrue(player.getLastHurtMob() == cow, "Their wolves go for " + player.getLastHurtMob());
			leave(player);
		}).thenSucceed();
	}

	/** With three in front, as in the films. */
	@GameTest(maxTicks = 200)
	public void tenClicksAgainstThree(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		List<Mob> cows = new ArrayList<>();
		GameTestSequence sequence = helper.startSequence().thenIdle(READY).thenExecute(() -> {
			for (int i = -1; i <= 1; i++) {
				cows.add(around(helper, EntityTypes.PIG, 2.4, 40.0 * i));
			}
		});

		for (int i = 0; i < 10; i++) {
			sequence.thenExecute(() -> click(player, cows.get(1))).thenIdle(PAUSE);
		}

		sequence.thenExecute(() -> {
			measured("10 clicks at three in front did " + cows.stream().map(KatanaTest::lost).toList());
			assertLost(helper, cows.get(1), 96.0, "In the middle");

			for (Mob cow : List.of(cows.get(0), cows.get(2))) {
				// The four strikes may sweep them too.
				helper.assertTrue(lost(cow) >= 72.0F && lost(cow) <= 72.0F + 4.0F, "Beside it lost " + lost(cow));
			}

			helper.assertTrue(wear(player.getMainHandItem()) == 10 && wear(player.getOffhandItem()) == 6, "They wore out by " + wear(player.getMainHandItem()) + " and " + wear(player.getOffhandItem()));
			leave(player);
		}).thenSucceed();
	}

	/** More on each other than anybody meets, without a stutter. */
	@GameTest(maxTicks = 100)
	public void thirtyAtOnce(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob husk = around(helper, EntityTypes.HUSK, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		long[] start = {0L};
		oneTwo(helper, player, husk, () -> {
			for (int i = 0; i < 29; i++) {
				others.add(around(helper, EntityTypes.HUSK, 1.2 + 0.05 * i, -84.0 + 6.0 * i));
			}

			player.messages(Packet.class);
			player.getFoodData().setFoodLevel(20);
			player.getFoodData().setSaturation(0.0F);
			start[0] = System.nanoTime();
		}).thenExecute(() -> {
			measured("a one-two at 30 husks took " + (System.nanoTime() - start[0]) / 1000 + " microseconds");
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.size() == 2, "It is " + seen);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, husk, 2.0 * DAMAGE, "The one in the middle");
			others.forEach(mob -> assertLost(helper, mob, 2.0 * DAMAGE, "One of 30"));
			helper.assertTrue(wear(player.getMainHandItem()) == 2 && wear(player.getOffhandItem()) == 1, "They wore out by " + wear(player.getMainHandItem()) + " and " + wear(player.getOffhandItem()));
			helper.assertTrue(player.getFoodData().getFoodLevel() == 20, "It made them hungry");
			leave(player);
		}).thenSucceed();
	}

	/** Up to three blocks from the eyes to the nearest place on them, two more in creative mode, and whatever an attribute adds. */
	@GameTest(maxTicks = 200)
	public void reach(GameTestHelper helper) {
		ground(helper);
		// A chicken is 0.4 blocks wide and 0.7 high, and the eyes are 1.62 above the ground.
		DoubleUnaryOperator flat = reach -> Math.sqrt(reach * reach - 0.92 * 0.92) + 0.2;
		GameTestSequence sequence = helper.startSequence();

		for (double reach : new double[] {3.0, 5.0, 4.0}) {
			Fighter[] player = {null};
			List<Mob> mobs = new ArrayList<>();
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, 0.5, MIDDLE, katana(), katana());

				if (reach == 5.0) {
					player[0].setGameMode(GameType.CREATIVE);
				} else if (reach == 4.0) {
					player[0].getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(4.0);
				}

				mobs.add(target(helper, EntityTypes.PIG, 2.0, MIDDLE));
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs.getFirst())).thenIdle(PAUSE).thenExecute(() -> {
				mobs.add(target(helper, EntityTypes.CHICKEN, 0.5 + flat.applyAsDouble(reach - 0.05), MIDDLE));
				mobs.add(target(helper, EntityTypes.CHICKEN, 0.5 + flat.applyAsDouble(reach + 0.05), MIDDLE));
				click(player[0], mobs.getFirst());
				assertLost(helper, mobs.get(1), DAMAGE, "Within " + reach + " blocks");
				assertLost(helper, mobs.get(2), 0.0, "Further away than " + reach + " blocks");
			}).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, mobs.get(1), 2.0 * DAMAGE, "Within " + reach + " blocks");
				assertLost(helper, mobs.get(2), 0.0, "Further away than " + reach + " blocks");
				leave(player[0]);
				mobs.forEach(Entity::discard);
			});
		}

		sequence.thenSucceed();
	}

	/** Who took a step back after the first hit still gets the second one, and who is gone doesn't. */
	@GameTest(maxTicks = 100)
	public void gettingAway(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, MIDDLE, katana(), katana());
		Mob cow = target(helper, EntityTypes.COW, 3.5, MIDDLE);
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			for (int i = 0; i < 3; i++) {
				others.add(target(helper, EntityTypes.PIG, 3.0, 2.0 + 2.0 * i));
			}
		}).thenIdle(1).thenExecute(() -> {
			others.get(0).teleportTo(others.get(0).getX() + 1.0, others.get(0).getY(), others.get(0).getZ());
			others.get(1).teleportTo(others.get(1).getX() + 4.0, others.get(1).getY(), others.get(1).getZ());
			others.get(2).addTag(KatanaTest.PROTECTED);
			cow.discard();
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, others.get(0), 2.0 * DAMAGE, "A step back");
			assertLost(helper, others.get(1), DAMAGE, "Far away");
			assertLost(helper, others.get(2), DAMAGE, "Protected");
			leave(player);
		}).thenSucceed();
	}

	/** A quarter turn to each side, wherever the player looks. */
	@GameTest(maxTicks = 200)
	public void notBehind(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (float pitch : new float[] {0.0F, 80.0F, -80.0F}) {
			Fighter[] player = {null};
			Map<Double, Mob> mobs = new LinkedHashMap<>();
			sequence.thenExecute(() -> {
				player[0] = inTheMiddle(helper);
				mobs.put(0.0, around(helper, EntityTypes.PIG, 2.0, 0.0));
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], mobs.get(0.0))).thenIdle(PAUSE).thenExecute(() -> {
				for (double angle : new double[] {-180.0, -95.0, -85.0, -45.0, 45.0, 85.0, 95.0, 135.0}) {
					mobs.put(angle, around(helper, EntityTypes.CHICKEN, 2.0, angle));
				}

				player[0].setXRot(pitch);
				click(player[0], mobs.get(0.0));
				mobs.forEach((angle, mob) -> assertLost(helper, mob, Math.abs(angle) < 90.0 ? DAMAGE : 0.0, "At " + angle + " degrees"));
			}).thenIdle(LANDED).thenExecute(() -> {
				mobs.forEach((angle, mob) -> {
					assertLost(helper, mob, Math.abs(angle) < 90.0 ? 2.0 * DAMAGE : 0.0, "At " + angle + " degrees");
					mob.discard();
				});
				leave(player[0]);
			});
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
				assertLost(helper, mobs[0], 2.0 * DAMAGE, "In front of the player");
				assertLost(helper, mobs[1], isOpen ? 2.0 * DAMAGE : 0.0, "Behind " + wall);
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

	/** Spiders and who rides them both get their two hits, and so does a whole tower. What the player rides themselves gets none. */
	@GameTest(maxTicks = 200)
	public void ridersAndTowers(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] friends = {null, null};
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			Mob spider = around(helper, EntityTypes.SPIDER, 2.5, 60.0);
			Mob skeleton = around(helper, EntityTypes.SKELETON, 2.5, 60.0);
			skeleton.startRiding(spider, true, false);
			Mob pig = around(helper, EntityTypes.PIG, 2.0, -60.0);
			Mob chicken = around(helper, EntityTypes.CHICKEN, 2.0, -60.0);
			chicken.startRiding(pig, true, false);
			Mob onTop = around(helper, EntityTypes.SILVERFISH, 2.0, -60.0);
			onTop.startRiding(chicken, true, false);
			Collections.addAll(others, spider, skeleton, pig, chicken, onTop);
			friends[0] = target(helper, EntityTypes.PIG, MIDDLE, MIDDLE);
			player.startRiding(friends[0], true, false);
			friends[1] = target(helper, EntityTypes.CHICKEN, MIDDLE, MIDDLE);
			friends[1].startRiding(friends[0], true, false);
			helper.assertTrue(player.isPassenger() && friends[1].isPassenger(), "They don't ride together");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			others.forEach(mob -> assertLost(helper, mob, 2.0 * DAMAGE, "The " + mob.getType()));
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
		oneTwo(helper, player, cow, () -> {
			others[0] = target(helper, EntityTypes.SPIDER, MIDDLE - 0.3, MIDDLE);
			others[0].snapTo(others[0].position().add(0.0, 1.9, 0.0));
			others[1] = target(helper, EntityTypes.SILVERFISH, MIDDLE - 0.1, MIDDLE);
		}).thenExecute(() -> {
			assertLost(helper, others[0], DAMAGE, "On their head");
			assertLost(helper, others[1], DAMAGE, "At their feet");
			leave(player);
		}).thenSucceed();
	}

	/** The dragon has eight parts, and is one dragon. */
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
		oneTwo(helper, player, cow, () -> {
			helper.getLevel().addFreshEntity(dragon);
			allParts.run();
		}).thenExecute(() -> once[0] = lost(dragon)).thenExecuteFor(LANDED, allParts).thenExecute(() -> {
			float lost = lost(dragon);
			dragon.discard();
			measured("a one-two at a cow in front of the dragon did " + once[0] + " and " + (lost - once[0]) + " to it");
			helper.assertTrue(once[0] > 0.0F && once[0] <= DAMAGE && lost == 2.0F * once[0], "The dragon lost " + once[0] + " and then " + lost);
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			leave(player);
		}).thenSucceed();
	}

	// Who is spared

	/** Friends of the player and of everybody else, and next to them the ones that look like friends and aren't. All players have the same name here, and so they would all be in the team. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void friendsAreSafe(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Fighter other = fighter(helper, 0.5, 0.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Map<String, LivingEntity> safe = new LinkedHashMap<>();
		Map<String, LivingEntity> hit = new LinkedHashMap<>();
		Scoreboard scoreboard = helper.getLevel().getScoreboard();
		PlayerTeam team = scoreboard.addPlayerTeam("one-two");
		team.setAllowFriendlyFire(false);
		oneTwo(helper, player, cow, () -> {
			safe.put("villager", around(helper, EntityTypes.VILLAGER, 2.0, -80.0));
			safe.put("wandering trader", around(helper, EntityTypes.WANDERING_TRADER, 2.0, -70.0));
			safe.put("iron golem", around(helper, EntityTypes.IRON_GOLEM, 2.5, -60.0));
			Mob snowGolem = around(helper, EntityTypes.SNOW_GOLEM, 2.0, -50.0);
			// It may be too warm for them.
			snowGolem.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100));
			safe.put("snow golem", snowGolem);
			safe.put("copper golem", around(helper, EntityTypes.COPPER_GOLEM, 2.0, -40.0));
			Wolf wolf = around(helper, EntityTypes.WOLF, 2.0, -30.0);
			wolf.setOwner(player);
			safe.put("wolf of the player", wolf);
			wolf = around(helper, EntityTypes.WOLF, 2.0, -20.0);
			wolf.setOwner(other);
			safe.put("wolf of somebody else", wolf);
			Horse horse = around(helper, EntityTypes.HORSE, 2.5, -10.0);
			horse.setOwner(other);
			safe.put("horse", horse);
			Goat goat = around(helper, EntityTypes.GOAT, 2.0, 10.0);
			goat.setAttached(TameGoats.TAME, new TameGoat(EntityReference.of(other), false));
			safe.put("goat", goat);
			Mob leashed = around(helper, EntityTypes.SHEEP, 2.0, 20.0);
			leashed.setLeashedTo(other, true);
			safe.put("sheep on a lead", leashed);
			Mob ally = around(helper, EntityTypes.HUSK, 2.0, 30.0);
			scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
			safe.put("husk of the same team", ally);
			safe.put("armor stand", helper.spawn(EntityTypes.ARMOR_STAND, around(2.0, 40.0)));
			hit.put("wild wolf", around(helper, EntityTypes.WOLF, 2.0, -45.0));
			hit.put("wild goat", around(helper, EntityTypes.GOAT, 2.0, 45.0));
			hit.put("wild horse", around(helper, EntityTypes.HORSE, 2.5, 70.0));
			hit.put("zombie villager", around(helper, EntityTypes.ZOMBIE_VILLAGER, 2.0, 75.0));
			hit.put("shulker", around(helper, EntityTypes.SHULKER, 2.0, 80.0));
			Mob named = around(helper, EntityTypes.CHICKEN, 2.0, 15.0);
			named.setCustomName(Component.literal("Nugget"));
			hit.put("chicken with a name", named);
			scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
		}).thenExecute(() -> {
			safe.forEach((name, entity) -> assertLost(helper, entity, 0.0, "A " + name + " was hit:"));
		}).thenIdle(LANDED).thenExecute(() -> {
			scoreboard.removePlayerTeam(team);
			safe.forEach((name, entity) -> assertLost(helper, entity, 0.0, "A " + name + " was hit:"));
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			// The shell of a shulker takes a lot.
			hit.forEach((name, entity) -> helper.assertTrue(lost(entity) > 0.5F * DAMAGE, "A " + name + " only lost " + lost(entity)));
			measured("a one-two spares " + safe.keySet() + " and hits " + hit.keySet());
			leave(player, other);
		}).thenSucceed();
	}

	/** Where players may hurt each other, a one-two hits them as well. */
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
		oneTwo(helper, player, cow, () -> {
			enemy.snapTo(helper.absoluteVec(around(2.1, -60.0)));
			creative.snapTo(helper.absoluteVec(around(2.1, 60.0)));
			watching.snapTo(helper.absoluteVec(around(2.1, 80.0)));
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, enemy, 2.0 * DAMAGE, "Another player");
			assertLost(helper, creative, 0.0, "A player in creative mode");
			assertLost(helper, watching, 0.0, "A spectator");
			heal(enemy, cow);
			player.fights = false;
			enemy.fights = false;
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			assertLost(helper, enemy, 0.0, "Another player without PvP");
			leave(player, enemy, creative, watching);
		}).thenSucceed();
	}

	/** Who is spared beside the target gets both hits if the player points at them, as they would from a sword. */
	@GameTest(maxTicks = 100)
	public void pointingAtAFriend(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob villager = around(helper, EntityTypes.VILLAGER, 2.0, 0.0);
		Mob[] others = {null, null};
		oneTwo(helper, player, villager, () -> {
			others[0] = around(helper, EntityTypes.VILLAGER, 2.0, 50.0);
			others[1] = around(helper, EntityTypes.PIG, 2.0, -50.0);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, villager, 2.0 * DAMAGE, "The villager at the crosshair");
			assertLost(helper, others[0], 0.0, "The one beside them");
			assertLost(helper, others[1], 2.0 * DAMAGE, "The pig");
			leave(player);
		}).thenSucceed();
	}

	/** Somebody protects one of them, and another one can't be hurt at all. */
	@GameTest(maxTicks = 100)
	public void protectedOnes(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			for (int i = 0; i < 3; i++) {
				others.add(around(helper, EntityTypes.PIG, 2.0, 40.0 + 20.0 * i));
			}

			others.get(0).addTag(KatanaTest.PROTECTED);
			others.get(1).setPermanentlyInvulnerable(true);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "The cow");
			assertLost(helper, others.get(0), 0.0, "The protected one");
			assertLost(helper, others.get(1), 0.0, "The invulnerable one");
			assertLost(helper, others.get(2), 2.0 * DAMAGE, "The last one");
			helper.assertTrue(Math.abs(player.getAttackStrengthScale(0.0F) - LANDED / 10.0F) < 0.11F, "The next click is at " + player.getAttackStrengthScale(0.0F));
			leave(player);
		}).thenSucceed();
	}

	/** Even if the one at the crosshair can't be hurt, the others are. */
	@GameTest(maxTicks = 100)
	public void behindAShield(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Fighter victim = fighter(helper, 6.0, MIDDLE, new ItemStack(Items.SHIELD), ItemStack.EMPTY);
		Mob[] pig = {null};
		victim.snapTo(victim.position(), 90.0F, 0.0F);
		oneTwo(helper, player, victim, () -> {
			pig[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			victim.startUsingItem(InteractionHand.MAIN_HAND);

			for (int i = 0; i < 10; i++) {
				victim.doTick();
			}
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "Behind the shield");
			assertLost(helper, pig[0], 2.0 * DAMAGE, "Beside it");
			leave(player, victim);
		}).thenSucceed();
	}

	// Enchantments and everything else that a hit does

	/** Each of them gets what both katanas can do. Only the first one pushes them away. */
	@GameTest(maxTicks = 100)
	public void enchantmentsForAll(GameTestHelper helper) {
		ground(helper);
		ItemStack main = enchanted(helper, enchanted(helper, katana(), Enchantments.SHARPNESS, 5), Enchantments.KNOCKBACK, 1);
		ItemStack off = enchanted(helper, enchanted(helper, enchanted(helper, katana(), Enchantments.SMITE, 5), Enchantments.FIRE_ASPECT, 2), Enchantments.KNOCKBACK, 2);
		Fighter player = fighter(helper, MIDDLE, MIDDLE, main, off);
		Mob husk = around(helper, EntityTypes.HUSK, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		Vec3[] speed = {null, null};
		oneTwo(helper, player, husk, () -> {
			for (int i = 0; i < 2; i++) {
				Mob other = around(helper, EntityTypes.HUSK, 2.0, -45.0 + 90.0 * i);
				other.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
				others.add(other);
			}
		}).thenExecute(() -> {
			others.forEach(mob -> assertLost(helper, mob, DAMAGE + 3.0, "With sharpness"));
			helper.assertTrue(others.stream().allMatch(mob -> mob.getDeltaMovement().horizontalDistance() > 0.4 && !mob.isOnFire()), "They fly with " + others.stream().map(Entity::getDeltaMovement).toList());
		}).thenIdle(LANDED - 1).thenExecute(() -> speed[0] = others.getFirst().getDeltaMovement()).thenIdle(1).thenExecute(() -> {
			speed[1] = others.getFirst().getDeltaMovement();
			helper.assertTrue(speed[1].horizontalDistance() < speed[0].horizontalDistance(), "The second hit pushed them: " + speed[0] + " became " + speed[1]);
			Stream.concat(Stream.of(husk), others.stream()).forEach(mob -> {
				assertLost(helper, mob, 2.0 * DAMAGE + 3.0 + 12.5, "With smite");
				helper.assertTrue(mob.isOnFire(), "It doesn't burn");
			});
			helper.assertTrue(wear(main) == 2 && wear(off) == 1, "They wore out by " + wear(main) + " and " + wear(off));
			leave(player);
		}).thenSucceed();
	}

	/** From a fall the first hit is a critical one for all of them, and somebody who sprints pushes all of them further. */
	@GameTest(maxTicks = 150)
	public void criticalAndSprinting(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		Mob[] other = {null, null};
		oneTwo(helper, player, cow, () -> {
			other[0] = around(helper, EntityTypes.PIG, 2.0, 50.0);
			player.setOnGround(false);
			player.fallDistance = 1.0;
			player.messages(Packet.class);
		}).thenExecute(() -> {
			assertLost(helper, cow, 1.5 * DAMAGE, "From a fall");
			assertLost(helper, other[0], 1.5 * DAMAGE, "Beside it");
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.size() == 3 && seen.contains("entity.player.attack.crit 1.0"), "It is " + seen);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.5 * DAMAGE, "With the second hit");
			assertLost(helper, other[0], 2.5 * DAMAGE, "Beside it with the second hit");
			player.setOnGround(true);
			player.fallDistance = 0.0;
			heal(cow, other[0]);
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> {
			other[1] = around(helper, EntityTypes.PIG, 2.0, -50.0);

			for (Mob mob : List.of(cow, other[1])) {
				mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
			}

			player.setSprinting(true);
			click(player, cow);
			double first = cow.getDeltaMovement().horizontalDistance();
			double second = other[1].getDeltaMovement().horizontalDistance();
			measured("somebody who sprints pushes the one at the crosshair with " + first + " and another one with " + second);
			// The one beside the player doesn't fly straight ahead.
			helper.assertTrue(Math.abs(first - second) < 0.1 && first > 0.5, "They fly with " + first + " and " + second);
			helper.assertFalse(player.isSprinting(), "They should have stopped sprinting");
			leave(player);
		}).thenSucceed();
	}

	/** Who dies from the first hit is done with, and the second one goes to the others. If nobody is left, there is none. */
	@GameTest(maxTicks = 150)
	public void dyingFromTheFirst(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			for (int i = 0; i < 3; i++) {
				others.add(around(helper, EntityTypes.PIG, 2.0, 40.0 + 20.0 * i));
			}

			cow.setHealth(1.0F);
			others.get(0).setHealth(1.0F);
			others.get(1).setHealth(8.0F);
		}).thenExecute(() -> helper.assertTrue(cow.isDeadOrDying() && others.get(0).isDeadOrDying() && others.get(1).isAlive(), "The wrong ones are dead")).thenIdle(LANDED).thenExecute(() -> {
			helper.assertTrue(others.get(1).isDeadOrDying() && others.get(1).getKillCredit() == player, "The second hit did not kill");
			assertLost(helper, others.get(2), 2.0 * DAMAGE, "Who takes more");
			helper.assertTrue(player.getOffhandItem().getDamageValue() == 1, "The second katana has " + wear(player.getOffhandItem()));
			others.get(2).setHealth(1.0F);
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> {
			click(player, others.get(2));
			helper.assertTrue(others.get(2).isDeadOrDying(), "The last one lives");
		}).thenIdle(LANDED + 1).thenExecute(() -> {
			helper.assertTrue(player.getOffhandItem().getDamageValue() == 1, "The second katana hit something dead");
			leave(player);
		}).thenSucceed();
	}

	/** A slime dies, its children are there a second later, and the next one-two hits them all. */
	@GameTest(maxTicks = 200)
	public void slimes(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 60.0);
		Slime slime = helper.spawn(EntityTypes.SLIME, around(2.0, 0.0));
		slime.setSize(4, true);
		slime.setNoAi(true);
		List<Slime> children = new ArrayList<>();
		oneTwo(helper, player, cow, () -> slime.setHealth(1.0F)).thenExecute(() -> helper.assertTrue(slime.isDeadOrDying(), "The slime lives")).thenIdle(25).thenExecute(() -> {
			children.addAll(helper.getEntities(EntityTypes.SLIME));
			helper.assertTrue(children.size() >= 2 && slime.isRemoved(), "There are " + children.size() + " children");
			children.forEach(child -> {
				child.setNoAi(true);
				child.setHealth(1.0F);
			});
			click(player, cow);
			long alive = children.stream().filter(Entity::isAlive).count();
			measured("a one-two at a cow killed " + (children.size() - alive) + " of the " + children.size() + " children of a slime");
			helper.assertTrue(children.stream().allMatch(child -> child.isDeadOrDying() || !player.isWithinEntityInteractionRange(child, 0.0) || child.getBoundingBox().getCenter().x < player.getX()), "Some of the children were left out");
			helper.assertTrue(alive < children.size(), "None of them was hit");
		}).thenIdle(LANDED + 25).thenExecute(() -> {
			assertLost(helper, cow, 4.0 * DAMAGE, "The cow");
			helper.getEntities(EntityTypes.SLIME).forEach(Entity::discard);
			leave(player);
		}).thenSucceed();
	}

	/** The thorns of each of them hurt. Who dies from that hits nobody any more, and drops two katanas. */
	@GameTest(maxTicks = 100)
	public void thornsOfSeveral(GameTestHelper helper) {
		ground(helper);
		Fighter player = inTheMiddle(helper);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			for (int i = 0; i < 4; i++) {
				Mob husk = around(helper, EntityTypes.HUSK, 1.5 + 0.2 * i, -75.0 + 50.0 * i);
				husk.setItemSlot(EquipmentSlot.CHEST, enchanted(helper, new ItemStack(Items.LEATHER_CHESTPLATE), Enchantments.THORNS, 10));
				others.add(husk);
			}

			player.setHealth(0.5F);
			player.damageCooldownTime = 0;
		}).thenExecute(() -> {
			helper.assertTrue(player.isDeadOrDying(), "They live");
			long hit = others.stream().filter(mob -> lost(mob) > 0.0F).count();
			helper.assertTrue(hit == 1, "A dead player hit " + hit);
		}).thenIdle(LANDED).thenExecute(() -> {
			long hit = others.stream().filter(mob -> lost(mob) > 0.0F).count();
			helper.assertTrue(hit == 1 && lost(cow) == DAMAGE, "A dead player hit " + hit + " and did " + lost(cow));
			List<ItemEntity> drops = helper.getEntities(EntityTypes.ITEM);
			helper.assertTrue(drops.size() == 2 && drops.stream().allMatch(drop -> drop.getItem().is(Katanas.KATANA)) && drops.stream().mapToInt(drop -> wear(drop.getItem())).sum() == 2, "They dropped " + drops.stream().map(ItemEntity::getItem).toList());
			leave(player);
		}).thenSucceed();
	}

	/** The last hit of a katana still gets to everyone. */
	@GameTest(maxTicks = 100)
	public void breakingOnSeveral(GameTestHelper helper) {
		ground(helper);
		ItemStack off = katana();
		off.setDamageValue(off.getMaxDamage() - 1);
		ItemStack main = katana();
		Fighter player = fighter(helper, MIDDLE, MIDDLE, main, off);
		Mob cow = around(helper, EntityTypes.COW, 2.0, 0.0);
		List<Mob> others = new ArrayList<>();
		oneTwo(helper, player, cow, () -> {
			for (int i = 0; i < 4; i++) {
				others.add(around(helper, EntityTypes.PIG, 2.0, -75.0 + 50.0 * i));
			}

			main.setDamageValue(main.getMaxDamage() - 5);
		}).thenIdle(LANDED).thenExecute(() -> {
			others.forEach(mob -> assertLost(helper, mob, 2.0 * DAMAGE, "With the last hit"));
			helper.assertTrue(player.getOffhandItem().isEmpty() && player.getMainHandItem() == main && wear(main) == main.getMaxDamage() - 4, "They hold " + player.getMainHandItem() + " and " + player.getOffhandItem());
			helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == DAMAGE, "The whole one only does " + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
			heal(cow);
			others.forEach(KatanaTest::heal);
			player.setItemInHand(InteractionHand.OFF_HAND, katana());
		}).thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenExecute(() -> {
			main.setDamageValue(main.getMaxDamage() - 1);
			others.forEach(KatanaTest::heal);
		}).thenIdle(PAUSE).thenExecute(() -> {
			click(player, cow);
			helper.assertTrue(player.getMainHandItem().isEmpty(), "It should have broken");
			helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == 1.0, "An empty hand does " + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
		}).thenIdle(LANDED).thenExecute(() -> {
			others.forEach(mob -> assertLost(helper, mob, DAMAGE, "With the last hit of the main hand"));
			helper.assertTrue(wear(player.getOffhandItem()) == 0, "One alone hit too");
			leave(player);
		}).thenSucceed();
	}

	// Several players, and others who attack

	/** What one of them just hit is safe from the other one for a moment, as with swords. Nobody gets more than that, and nobody less than in turns. */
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
			mobs.forEach(mob -> assertLost(helper, mob, 2.0 * DAMAGE, "From both at once"));
			helper.assertTrue(wear(first.getOffhandItem()) == 1 && wear(second.getOffhandItem()) == 0, "They hit " + wear(first.getOffhandItem()) + " and " + wear(second.getOffhandItem()) + " times");
			healAll.run();
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(first, mobs.get(1))).thenIdle(PAUSE).thenExecute(() -> click(second, mobs.get(1))).thenIdle(LANDED).thenExecute(() -> {
			mobs.forEach(mob -> assertLost(helper, mob, 4.0 * DAMAGE, "From one after the other"));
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
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "The first one");
			assertLost(helper, others[1], 2.0 * DAMAGE, "Beside it");
			helper.assertTrue(lost(others[0]) > 0.0F && lost(others[0]) < 2.0F, "The one behind lost " + lost(others[0]));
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
		oneTwo(helper, player, cow, () -> player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40))).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * (DAMAGE + 3.0), "The cow");
			assertLost(helper, far, 2.0 * (DAMAGE + 3.0), "The husk further away");
			helper.assertTrue(wear(player.getMainHandItem()) == 0 && wear(player.getOffhandItem()) == 0, "They wore out");
			leave(player);
		}).thenSucceed();
	}
}
