package qualityoflife.test;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import qualityoflife.katana.Dash;
import qualityoflife.katana.DashMessage;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Step;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningCharge;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.DashTest.dashKatana;
import static qualityoflife.test.GuardTest.guard;
import static qualityoflife.test.GuardTest.heard;
import static qualityoflife.test.KatanaTest.ALL_LANDED;
import static qualityoflife.test.KatanaTest.DAMAGE;
import static qualityoflife.test.KatanaTest.PAUSE;
import static qualityoflife.test.KatanaTest.READY;
import static qualityoflife.test.KatanaTest.assertLost;
import static qualityoflife.test.KatanaTest.click;
import static qualityoflife.test.KatanaTest.cow;
import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.ground;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.lost;
import static qualityoflife.test.KatanaTest.press;
import static qualityoflife.test.KatanaTest.target;

/** Which two katanas somebody holds: any two cut together, but only two Slash Katanas block, and only two Dash Katanas dash. */
public class KatanaPairTest {
	private static final int FULL = 20;
	private static final List<String> NEEDS_TWO = List.of("one_of_each");
	/** When it works, whatever they read before is gone. */
	private static final List<String> NOTHING_MORE = List.of("");

	private record Pair(boolean isMainDash, boolean isOffDash) {
		private static final List<Pair> ALL = List.of(new Pair(false, false), new Pair(true, true), new Pair(false, true), new Pair(true, false));

		private ItemStack main() {
			return this.isMainDash ? dashKatana() : katana();
		}

		private ItemStack off() {
			return this.isOffDash ? dashKatana() : katana();
		}

		private boolean blocks() {
			return !this.isMainDash && !this.isOffDash;
		}

		private boolean dashes() {
			return this.isMainDash && this.isOffDash;
		}
	}

	private static Fighter samurai(GameTestHelper helper, ItemStack main, ItemStack off) {
		Fighter player = fighter(helper, 2.5, 3.5, main, off);
		player.setYHeadRot(-90.0F);
		heard(player);
		return player;
	}

	/** Whether nothing came of it: nobody rests or loses anything. */
	private static void assertFree(GameTestHelper helper, Fighter player, String who) {
		helper.assertFalse(Guard.isOn(player) || Dash.isOn(player) || player.hasAttached(Guard.CROSSED) || player.hasAttached(Guard.RESTS) || player.hasAttached(Dash.RESTS) || player.hasAttached(Dash.IN_THE_AIR), who + " do something");
		helper.assertFalse(player.getCooldowns().isOnCooldown(katana()) || player.getCooldowns().isOnCooldown(dashKatana()), who + " rest");
		helper.assertTrue(player.getFoodData().getFoodLevel() == FULL && player.getMainHandItem().getDamageValue() == 0 && player.getOffhandItem().getDamageValue() == 0, who + " lose something");
	}

	/** Every pair in both orders, and everything that a client can ask for. */
	@GameTest
	public void onlyTwoOfTheSame(GameTestHelper helper) {
		ground(helper);

		for (Pair pair : Pair.ALL) {
			Fighter player = samurai(helper, pair.main(), pair.off());
			helper.assertTrue(TwoKatanas.holdsTwo(player) && TwoKatanas.holdsOneOfEach(player) == (!pair.blocks() && !pair.dashes()), pair + " is taken for something else");
			helper.assertTrue(Guard.start(player) == pair.blocks() && Guard.isOn(player) == pair.blocks(), pair + " blocks: " + Guard.isOn(player));
			List<String> heard = heard(player);
			helper.assertTrue(heard.equals(pair.blocks() ? NOTHING_MORE : pair.dashes() ? List.of() : NEEDS_TWO), "Whoever wants to block with " + pair + " reads " + heard);
			helper.assertTrue(player.hasAttached(Guard.RESTS) == pair.blocks(), "After a block " + pair + " rests");
			player.removeAttached(Guard.CROSSED);
			player.removeAttached(Guard.RESTS);

			for (DashMessage.Kind kind : List.of(DashMessage.Kind.ASKS, DashMessage.Kind.CROSSES)) {
				Dash.hear(player, new DashMessage(kind));
				heard = heard(player);
				boolean dashes = pair.dashes() && kind == DashMessage.Kind.CROSSES;
				helper.assertTrue(heard.equals(dashes ? NOTHING_MORE : TwoKatanas.holdsOneOfEach(player) ? NEEDS_TWO : List.of()), "Whoever wants to dash with " + pair + " reads " + heard);
				helper.assertTrue(Dash.isOn(player) == dashes, pair + " dashes: " + Dash.isOn(player));
			}

			helper.assertTrue(player.hasAttached(Dash.RESTS) == pair.dashes() && player.getCooldowns().isOnCooldown(dashKatana()) == pair.dashes(), "After a dash " + pair + " rests");

			if (TwoKatanas.holdsOneOfEach(player)) {
				assertFree(helper, player, pair.toString());
			}

			leave(player);
		}

		helper.succeed();
	}

	/** With one of each they read that, also while both rest or without any food. Two of the same only wait for their own recharge. */
	@GameTest
	public void whileBothRest(GameTestHelper helper) {
		ground(helper);

		for (Pair pair : Pair.ALL) {
			Fighter player = samurai(helper, pair.main(), pair.off());
			player.setAttached(Guard.RESTS, 100);
			player.setAttached(Dash.RESTS, 60);
			player.getFoodData().setFoodLevel(0);
			List<String> expected = pair.blocks() ? List.of("rests 5") : pair.dashes() ? List.of("rests 3") : List.of("one_of_each", "one_of_each");
			helper.assertFalse(Guard.start(player) || Dash.start(player), pair + " work while they rest");
			List<String> heard = heard(player);
			helper.assertTrue(heard.equals(expected), "While both rest, " + pair + " reads " + heard);
			helper.assertTrue(player.getAttached(Guard.RESTS) == 100 && player.getAttached(Dash.RESTS) == 60, pair + " changes how long they rest");
			leave(player);
		}

		helper.succeed();
	}

	/** One katana beside nothing, a hammer, a sword or a shield does nothing, and the player doesn't read anything either. */
	@GameTest
	public void oneAlone(GameTestHelper helper) {
		ground(helper);
		ItemStack charged = new ItemStack(Lightning.THORS_HAMMER);
		charged.set(Lightning.CHARGE, new LightningCharge(10, 10));

		for (Supplier<ItemStack> katana : List.<Supplier<ItemStack>>of(KatanaTest::katana, DashTest::dashKatana)) {
			for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Lightning.THORS_HAMMER), charged, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD))) {
				for (boolean isMain : new boolean[] {true, false}) {
					Fighter player = samurai(helper, isMain ? katana.get() : other.copy(), isMain ? other.copy() : katana.get());
					helper.assertFalse(Guard.start(player) || Dash.start(player), "It works with " + player.getMainHandItem() + " and " + player.getOffhandItem());
					Dash.hear(player, new DashMessage(DashMessage.Kind.ASKS));
					List<String> heard = heard(player);
					helper.assertTrue(heard.isEmpty(), "With " + player.getMainHandItem() + " and " + player.getOffhandItem() + " they read " + heard);
					assertFree(helper, player, player.getMainHandItem() + " and " + player.getOffhandItem());
					leave(player);
				}
			}
		}

		helper.succeed();
	}

	/** The swing, the two cuts and the three cuts are the same with every pair. */
	@GameTest(maxTicks = 300)
	public void everyPairCuts(GameTestHelper helper) {
		ground(helper);
		Mob cow = cow(helper);
		GameTestSequence sequence = helper.startSequence();

		for (Pair pair : Pair.ALL) {
			Fighter[] player = {null};
			sequence.thenExecute(() -> player[0] = fighter(helper, 1.5, 1.5, pair.main(), pair.off())).thenIdle(READY);

			for (Step step : Step.values()) {
				sequence.thenExecute(() -> {
					click(player[0], cow);
					helper.assertTrue(player[0].getCurrentSwing().animation().equals(step.animation()), "With " + pair + " the arms do " + player[0].getCurrentSwing());
				}).thenIdle(ALL_LANDED).thenExecute(() -> {
					assertLost(helper, cow, step.hits() * DAMAGE, "After " + step + " of " + pair);
					cow.setHealth(cow.getMaxHealth());
				}).thenIdle(PAUSE - ALL_LANDED);
			}

			sequence.thenExecute(() -> {
				int main = player[0].getMainHandItem().getDamageValue();
				int off = player[0].getOffhandItem().getDamageValue();
				helper.assertTrue(main == 4 && off == 2, pair + " wears out by " + main + " and " + off);
				leave(player[0]);
			});
		}

		sequence.thenSucceed();
	}

	/** In the middle of it one of the two becomes a Dash Katana, then the other one too, and then both are Slash Katanas again. */
	@GameTest(maxTicks = 200)
	public void changedDuringTheBlock(GameTestHelper helper) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();
		List<Consumer<Fighter>> changes = List.of(
				player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5)),
				player -> player.setItemInHand(InteractionHand.OFF_HAND, dashKatana()),
				player -> {
					player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5));
					press(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND);
				});

		for (int i = 0; i < changes.size(); i++) {
			Consumer<Fighter> change = changes.get(i);
			String name = "change " + i;
			Fighter[] player = {null};
			sequence.thenExecute(() -> {
				player[0] = samurai(helper, katana(), katana());
				player[0].getInventory().setItem(5, dashKatana());
				guard(player[0]);
			}).thenIdle(15).thenExecute(() -> {
				helper.assertTrue(Guard.isOn(player[0]), "They don't block before " + name);
				change.accept(player[0]);
				helper.assertTrue(TwoKatanas.holdsOneOfEach(player[0]) && !Guard.isOn(player[0]), "With " + name + " they go on");
				player[0].hurtServer(player[0].level(), GuardTest.arrow(helper, player[0], 1.5), 4.0F);
				helper.assertTrue(lost(player[0]) == 4.0F, "With " + name + " they still stop a hit");
				heard(player[0]);
				helper.assertFalse(Guard.start(player[0]) || Dash.start(player[0]), "With " + name + " the key does something");
				List<String> heard = heard(player[0]);
				helper.assertTrue(heard.equals(List.of("one_of_each", "one_of_each")), "With " + name + " they read " + heard);
			}).thenIdle(2).thenExecute(() -> {
				int rest = player[0].getAttachedOrElse(Guard.RESTS, 0);
				helper.assertTrue(!player[0].hasAttached(Guard.CROSSED) && rest <= Guard.REST && rest >= Guard.REST - 3, "After " + name + " others still see it, or they rest for " + rest);

				// The other rest is one of its own.
				player[0].setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
				player[0].setItemInHand(InteractionHand.OFF_HAND, dashKatana());
				helper.assertTrue(Dash.start(player[0]), "After " + name + " they can't dash");
				Dash.hear(player[0], new DashMessage(DashMessage.Kind.RUSHES));
				Dash.hear(player[0], new DashMessage(DashMessage.Kind.ARRIVES));
				player[0].setItemInHand(InteractionHand.MAIN_HAND, katana());
				player[0].setItemInHand(InteractionHand.OFF_HAND, katana());
				heard(player[0]);
				helper.assertFalse(Guard.start(player[0]) || Guard.isOn(player[0]), "After " + name + " they block again without a rest");
				List<String> heard = heard(player[0]);
				helper.assertTrue(heard.equals(List.of("rests 15")), "After " + name + " they read " + heard);
				leave(player[0]);
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}

	/** It goes on to its end, whatever they take instead, and then only what they hold now counts. */
	@GameTest(structure = DashTest.LONG_ROOM, maxTicks = 100)
	public void changedDuringTheDash(GameTestHelper helper) {
		DashTest.floor(helper);
		GameTestSequence sequence = helper.startSequence();
		List<Pair> changes = List.of(new Pair(false, true), new Pair(true, false), new Pair(false, false));

		for (Pair now : changes) {
			Fighter[] player = {null};
			DashTest.Client[] client = {null};
			Mob[] husk = {null};
			sequence.thenExecute(() -> {
				player[0] = samurai(helper, dashKatana(), dashKatana());
				client[0] = new DashTest.Client(player[0]);
				husk[0] = target(helper, EntityTypes.HUSK, 8.0, 3.5);
				Vec3 start = player[0].position();
				helper.assertTrue(client[0].press(), "They don't dash");

				for (int tick = 0; tick < DashWay.TICKS; tick++) {
					if (tick == DashWay.CROSS_TICKS + 1) {
						player[0].setItemInHand(InteractionHand.MAIN_HAND, now.main());
						player[0].setItemInHand(InteractionHand.OFF_HAND, now.off());
						heard(player[0]);
						helper.assertFalse(Guard.start(player[0]), "They block on the way");
						helper.assertTrue(heard(player[0]).isEmpty() && Dash.isOn(player[0]), "With " + now + " it ends, or they read something");
					}

					client[0].tick();
				}

				double way = player[0].position().subtract(start).horizontalDistance();
				helper.assertTrue(!Dash.isOn(player[0]) && Math.abs(way - DashWay.LENGTH) < 0.01 && lost(husk[0]) == Dash.DAMAGE, "With " + now + " they get " + way + " blocks far, and a husk loses " + lost(husk[0]));
				helper.assertTrue(player[0].getMainHandItem().getDamageValue() == 0 && player[0].getOffhandItem().getDamageValue() == 0, "What they took instead is worn out");
				heard(player[0]);
				helper.assertTrue(Guard.start(player[0]) == now.blocks(), "With " + now + " they block: " + Guard.isOn(player[0]));
				List<String> heard = heard(player[0]);
				helper.assertTrue(heard.equals(now.blocks() ? NOTHING_MORE : NEEDS_TWO), "With " + now + " they read " + heard);
				husk[0].discard();
				leave(player[0]);
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}
}
