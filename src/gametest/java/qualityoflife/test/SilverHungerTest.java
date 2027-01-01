package qualityoflife.test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.apple.PurestIronApples;
import qualityoflife.apple.SilverHunger;
import qualityoflife.coffee.Coffee;
import qualityoflife.katana.Dash;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.ground;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.measured;

/** The silver drumsticks of purest iron apples: what takes them, what they allow, and how long they stay. */
public class SilverHungerTest {
	private static final int REGULAR = 4;
	private static final int ENCHANTED = 16;
	private static final int TWO_MINUTES = 2400;

	private static void eat(ServerPlayer player, Item apple) {
		new ItemStack(apple).finishUsingItem(player.level(), player);
		player.removeEffect(MobEffects.STRENGTH);
		player.removeEffect(MobEffects.SPEED);
		player.removeEffect(MobEffects.JUMP_BOOST);
	}

	/** With so much food, saturation and silver, and nothing that will take any of it. */
	private static void prepare(ServerPlayer player, int food, float saturation, int silver) {
		player.removeAllEffects();
		TagValueOutput fresh = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.registryAccess());
		new FoodData().addAdditionalSaveData(fresh);
		player.getFoodData().readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, player.registryAccess(), fresh.buildResult()));
		player.setHealth(player.getMaxHealth());

		if (silver > 0) {
			eat(player, PurestIronApples.ENCHANTED_APPLE);
			SilverHunger.eatUp(player, ENCHANTED - silver);
		}

		player.getFoodData().setFoodLevel(food);
		player.getFoodData().setSaturation(saturation);
	}

	private static String hunger(ServerPlayer player) {
		return player.getFoodData().getFoodLevel() + " food, " + player.getFoodData().getSaturationLevel() + " saturation and " + SilverHunger.left(player) + " silver";
	}

	/** How many points of everything are gone. */
	private static float gone(ServerPlayer player) {
		return 20 - player.getFoodData().getFoodLevel() + 5.0F - player.getFoodData().getSaturationLevel();
	}

	private static void tickFood(ServerPlayer player) {
		player.getFoodData().tick(player);
	}

	// What takes them

	/** Everything that costs exhaustion: as many points as before, but all of silver, and then the rest from the normal hunger. */
	@GameTest
	public void everythingTakesSilverFirst(GameTestHelper helper) {
		ground(helper);
		BlockPos.betweenClosed(5, 1, 0, 7, 3, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Vec3 land = player.position();
		Vec3 water = helper.absoluteVec(new Vec3(6.5, 1.5, 3.5));
		Mob cow = KatanaTest.cow(helper);
		Map<String, Consumer<ServerPlayer>> costs = new LinkedHashMap<>();
		costs.put("running", someone -> {
			someone.setSprinting(true);
			someone.checkMovementStatistics(8.0, 0.0, 0.0);
		});
		costs.put("jumping", someone -> someone.jumpFromGround());
		costs.put("jumping while running", someone -> {
			someone.setSprinting(true);
			someone.jumpFromGround();
		});
		costs.put("swimming", someone -> {
			someone.snapTo(water);
			someone.baseTick();
			someone.setSwimming(true);
			someone.checkMovementStatistics(20.0, 0.0, 0.0);
			someone.setSwimming(false);
		});
		costs.put("hitting", someone -> {
			cow.damageCooldownTime = 0;
			cow.setHealth(cow.getMaxHealth());
			someone.attack(cow);
		});
		costs.put("being hit", someone -> {
			someone.damageCooldownTime = 0;
			someone.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(cow), 1.0F);
			someone.setHealth(someone.getMaxHealth());
		});
		costs.put("digging", someone -> {
			for (int i = 0; i < 20; i++) {
				helper.setBlock(new BlockPos(1, 0, 3), Blocks.DIRT);
				someone.gameMode.destroyBlock(helper.absolutePos(new BlockPos(1, 0, 3)));
			}
		});
		costs.put("the effect Hunger", someone -> {
			someone.addEffect(new MobEffectInstance(MobEffects.HUNGER, 2, 200));
			someone.getEffect(MobEffects.HUNGER).getEffect().value().applyEffectTick(helper.getLevel(), someone, 200);
			someone.removeEffect(MobEffects.HUNGER);
		});
		costs.forEach((name, cost) -> {
			List<String> all = new ArrayList<>();
			float[] points = new float[3];

			for (int silver : new int[] {0, ENCHANTED, 3}) {
				prepare(player, 20, 5.0F, silver);
				player.snapTo(land);
				player.setSprinting(false);

				for (int i = 0; i < 160 && gone(player) + silver - SilverHunger.left(player) < 7.0F; i++) {
					cost.accept(player);
					tickFood(player);
				}

				player.setSprinting(false);
				points[all.size()] = gone(player);
				all.add(hunger(player));
			}

			System.out.println("SILVER " + name + ": without " + all.get(0) + ", with 16 " + all.get(1) + ", with 3 " + all.get(2));
			helper.assertTrue(points[0] >= 1.0F, name + " costs nothing");
			helper.assertTrue(points[1] == 0.0F && all.get(1).endsWith(" and " + Math.round(ENCHANTED - points[0]) + " silver"), name + " with 16 silver leaves " + all.get(1) + ", without " + all.get(0));
			helper.assertTrue(points[2] == Math.max(points[0] - 3.0F, 0.0F), name + " with 3 silver leaves " + all.get(2) + ", without " + all.get(0));
		});
		leave(player);
		helper.succeed();
	}

	/** It still needs normal food, and goes on at full speed while the silver pays for it. */
	@GameTest
	public void healing(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		List<String> results = new ArrayList<>();

		for (int silver : new int[] {0, ENCHANTED}) {
			prepare(player, 20, 5.0F, silver);
			player.setHealth(6.0F);

			for (int i = 0; i < 100; i++) {
				tickFood(player);
			}

			results.add(player.getHealth() + " health, " + hunger(player));
			helper.assertTrue(player.getHealth() > 8.0F, "They only have " + player.getHealth());
			helper.assertTrue(silver == 0 ? gone(player) > 4.0F : gone(player) == 0.0F && SilverHunger.left(player) < ENCHANTED - 4, "Healing leaves " + hunger(player));
		}

		measured("five seconds of healing from 6 health: " + results.get(0) + ", with silver " + results.get(1));

		for (int food : new int[] {0, 10, 17, 18}) {
			prepare(player, food, 0.0F, ENCHANTED);
			player.setHealth(6.0F);

			for (int i = 0; i < 170; i++) {
				tickFood(player);
			}

			helper.assertTrue(player.getHealth() > 6.0F == food >= 18, "With " + food + " food and silver they have " + player.getHealth() + " health");
			helper.assertTrue(player.getFoodData().getFoodLevel() == food, "It took food");
		}

		leave(player);
		helper.succeed();
	}

	@GameTest
	public void throwingTheHammer(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 1.5), ItemStack.EMPTY);

		for (int silver : new int[] {0, REGULAR}) {
			prepare(player, 20, 5.0F, silver);

			for (int thrown = 1; thrown <= 9; thrown++) {
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Lightning.THORS_HAMMER));
				player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(player.getMainHandItem()));
				ThorsHammerTest.throwAt(player, KatanaTest.cow(helper));
				ThorsHammerTest.inTheAir(helper).forEach(ThrownHammer::discard);
				tickFood(player);
			}

			System.out.println("SILVER nine throws leave " + hunger(player));
			helper.assertTrue(silver == 0 ? gone(player) == 2.0F : gone(player) == 0.0F && SilverHunger.left(player) == 2, "Nine throws leave " + hunger(player));
		}

		helper.succeed();
	}

	@GameTest
	public void boots(GameTestHelper helper) {
		PurestIronBootsTest.pool(helper);
		ServerPlayer player = PurestIronBootsTest.jumper(helper, 0.3);

		for (int silver : new int[] {0, REGULAR}) {
			prepare(player, 20, 5.0F, silver);

			for (int i = 0; i < 90; i++) {
				helper.assertTrue(PurestIronBootsTest.canJump(player), "The boots don't work");
				tickFood(player);
			}

			System.out.println("SILVER 90 jumps on water leave " + hunger(player));
			helper.assertTrue(silver == 0 ? gone(player) == 1.0F : gone(player) == 0.0F && SilverHunger.left(player) == 3, "90 jumps leave " + hunger(player));
		}

		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** They take the food itself, and never the saturation. */
	@GameTest
	public void blocking(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 2.5, 2.5, katana(), katana());
		player.setYHeadRot(-90.0F);

		for (int silver : new int[] {0, 1, REGULAR}) {
			for (int food : new int[] {20, 2, 0}) {
				prepare(player, food, 0.0F, silver);
				GuardTest.heard(player);

				if (food + silver == 0) {
					helper.assertTrue(!Guard.start(player) && GuardTest.heard(player).equals(List.of("hungry")), "They block without any food");
					continue;
				}

				GuardTest.guard(player);

				for (int hit = 1; hit <= 3; hit++) {
					player.hurtServer(player.level(), GuardTest.arrow(helper, player, 1.5), 3.0F);
				}

				int lost = Math.min(3, food + silver);
				helper.assertTrue(player.getHealth() == player.getMaxHealth() && SilverHunger.left(player) == Math.max(silver - lost, 0) && player.getFoodData().getFoodLevel() == food - Math.max(lost - silver, 0),
						"Three blocked arrows with " + food + " food and " + silver + " silver leave " + hunger(player));
				player.removeAttached(Guard.CROSSED);
				player.removeAttached(Guard.RESTS);
			}
		}

		leave(player);
		helper.succeed();
	}

	@GameTest(structure = "quality_of_life_test:long_room")
	public void dashing(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 29, 0, 10).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Fighter player = fighter(helper, 2.5, 5.5, new ItemStack(Katanas.DASH_KATANA), new ItemStack(Katanas.DASH_KATANA));

		for (int silver : new int[] {0, 1, REGULAR}) {
			for (int food : new int[] {20, 1, 0}) {
				prepare(player, food, 0.0F, silver);
				player.removeAttached(Dash.RESTS);
				player.removeAttached(Dash.IN_THE_AIR);
				player.snapTo(helper.absoluteVec(new Vec3(2.5, 1.0, 5.5)), -90.0F, 0.0F);
				player.setOnGround(true);
				DashTest.Client client = new DashTest.Client(player);
				helper.assertTrue(client.press() == (food + silver > 0), "With " + food + " food and " + silver + " silver they " + (food + silver > 0 ? "don't " : "") + "dash");

				for (int i = 0; i < 60; i++) {
					client.tick();
				}

				int lost = Math.min(1, food + silver);
				helper.assertTrue(SilverHunger.left(player) == Math.max(silver - lost, 0) && player.getFoodData().getFoodLevel() == food - Math.max(lost - silver, 0), "A dash with " + food + " food and " + silver + " silver leaves " + hunger(player));
			}
		}

		leave(player);
		helper.succeed();
	}

	/** Running with coffee costs nothing at all. */
	@GameTest
	public void coffee(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		prepare(player, 20, 5.0F, ENCHANTED);
		player.addEffect(new MobEffectInstance(Coffee.COFFEE_RUSH, 600));
		player.setSprinting(true);

		for (int i = 0; i < 100; i++) {
			player.checkMovementStatistics(8.0, 0.0, 0.0);
			player.jumpFromGround();
			tickFood(player);
		}

		helper.assertTrue(SilverHunger.left(player) == ENCHANTED && gone(player) == 0.0F, "With coffee running leaves " + hunger(player));
		leave(player);
		helper.succeed();
	}

	// What they allow

	@GameTest
	public void sprintingAndStarving(GameTestHelper helper) throws ReflectiveOperationException {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		var canSprint = Player.class.getDeclaredMethod("hasEnoughFoodToDoExhaustiveManoeuvres");
		canSprint.setAccessible(true);

		for (int food : new int[] {0, 6, 7}) {
			for (int silver : new int[] {0, 1, ENCHANTED}) {
				prepare(player, food, 0.0F, silver);
				helper.assertTrue((boolean) canSprint.invoke(player) == (food > 6 || silver > 0), "With " + food + " food and " + silver + " silver they " + (silver > 0 ? "can't" : "can") + " sprint");
			}
		}

		for (int silver : new int[] {ENCHANTED, 1, 0}) {
			prepare(player, 0, 0.0F, silver);

			for (int i = 0; i < 200; i++) {
				player.damageCooldownTime = 0;
				tickFood(player);
			}

			measured("ten seconds without any food and with " + silver + " silver leave " + player.getHealth() + " health");
			helper.assertTrue(player.getHealth() == player.getMaxHealth() == silver > 0 && SilverHunger.left(player) == silver, "With " + silver + " silver they have " + player.getHealth() + " health");
		}

		leave(player);
		helper.succeed();
	}

	/** Only the normal hunger decides over that, and the food goes there. */
	@GameTest
	public void eatingStaysPossible(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, new ItemStack(Items.BREAD, 3), ItemStack.EMPTY);

		for (int silver : new int[] {0, ENCHANTED}) {
			prepare(player, 20, 0.0F, silver);
			player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(!player.isUsingItem(), "They eat with a full stomach");
			player.getFoodData().setFoodLevel(10);
			player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.isUsingItem(), "They can't eat with " + silver + " silver");
			player.stopUsingItem();
			player.getMainHandItem().copy().finishUsingItem(player.level(), player);
			helper.assertTrue(player.getFoodData().getFoodLevel() == 15 && SilverHunger.left(player) == silver, "Bread leaves " + hunger(player));
		}

		leave(player);
		helper.succeed();
	}

	// How long they stay

	/** They don't add up, and a weaker apple takes nothing away. */
	@GameTest
	public void anotherApple(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Item regular = PurestIronApples.APPLE;
		Item enchanted = PurestIronApples.ENCHANTED_APPLE;
		record Case(Item first, int spent, Item second, int left) {
		}
		List<Case> cases = List.of(new Case(regular, 0, regular, 4), new Case(regular, 3, regular, 4), new Case(regular, 1, enchanted, 16), new Case(enchanted, 0, regular, 16), new Case(enchanted, 5, regular, 11),
				new Case(enchanted, 15, regular, 4), new Case(enchanted, 9, enchanted, 16));

		for (Case each : cases) {
			prepare(player, 20, 5.0F, 0);
			eat(player, each.first);
			SilverHunger.eatUp(player, each.spent);

			for (int i = 0; i < 100; i++) {
				player.doTick();
			}

			eat(player, each.second);
			MobEffectInstance effect = player.getEffect(SilverHunger.EFFECT);
			boolean weaker = each.first == enchanted && each.second == regular;
			helper.assertTrue(SilverHunger.left(player) == each.left, each + " gives " + SilverHunger.left(player));
			helper.assertTrue(effect.getDuration() == (weaker ? TWO_MINUTES - 100 : TWO_MINUTES), each + " lasts " + effect.getDuration());
		}

		// When the time of the stronger one is over, no more is left than the weaker one gives, for the rest of its time.
		for (int spent : new int[] {2, 14}) {
			prepare(player, 20, 5.0F, 0);
			player.addEffect(new MobEffectInstance(SilverHunger.EFFECT, 50, 3));
			SilverHunger.eatUp(player, spent);
			eat(player, regular);
			helper.assertTrue(SilverHunger.left(player) == Math.max(16 - spent, 4), "They have " + hunger(player));

			for (int i = 0; i < 60; i++) {
				player.doTick();
			}

			MobEffectInstance effect = player.getEffect(SilverHunger.EFFECT);
			helper.assertTrue(effect != null && effect.getAmplifier() == 0 && effect.getDuration() > 2300 && SilverHunger.left(player) == 4, "After the stronger one they have " + effect + " and " + hunger(player));
		}

		leave(player);
		helper.succeed();
	}

	@GameTest
	public void endsWithTheTimeOrTheLastOne(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);

		for (Item apple : List.of(PurestIronApples.APPLE, PurestIronApples.ENCHANTED_APPLE)) {
			prepare(player, 20, 5.0F, 0);
			eat(player, apple);
			int silver = SilverHunger.left(player);
			int ticks = 0;

			while (SilverHunger.left(player) > 0 && ticks < 3000) {
				player.doTick();
				ticks++;
				helper.assertTrue(SilverHunger.left(player) == silver || SilverHunger.left(player) == 0, "It loses silver without any reason");
			}

			helper.assertTrue(Math.abs(ticks - TWO_MINUTES) <= 1 && !player.hasEffect(SilverHunger.EFFECT), apple + " lasts " + ticks + " ticks");
		}

		prepare(player, 20, 5.0F, 1);
		player.doTick();
		helper.assertTrue(player.hasEffect(SilverHunger.EFFECT), "It is over with one point left");
		SilverHunger.eatUp(player, 1);
		player.doTick();
		helper.assertTrue(!player.hasEffect(SilverHunger.EFFECT) && gone(player) == 0.0F, "It goes on without any silver");
		prepare(player, 20, 5.0F, 8);
		player.removeEffect(SilverHunger.EFFECT);
		player.addEffect(new MobEffectInstance(SilverHunger.EFFECT, 100));
		helper.assertTrue(SilverHunger.left(player) == REGULAR, "An old one comes back: " + hunger(player));
		leave(player);
		helper.succeed();
	}

	/** Leaving and coming back, and the way back from the End, where the game makes a new player. */
	@GameTest
	public void stays(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		prepare(player, 20, 5.0F, 7);
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.registryAccess());
		player.saveWithoutId(saved);
		Fighter later = fighter(helper, 3.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		helper.assertTrue(SilverHunger.left(later) == 0, "Somebody else has it too");
		later.load(TagValueInput.create(ProblemReporter.DISCARDING, player.registryAccess(), saved.buildResult()));
		helper.assertTrue(SilverHunger.left(later) == 7 && later.getEffect(SilverHunger.EFFECT).getAmplifier() == 3, "After coming back they have " + hunger(later));
		leave(later);
		ServerPlayer again = helper.getLevel().getServer().getPlayerList().respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
		int left = SilverHunger.left(again);
		helper.getLevel().getServer().getPlayerList().remove(again);
		helper.assertTrue(left == 7, "After the End they have " + left);
		helper.succeed();
	}

	@GameTest
	public void everyoneHasTheirOwn(GameTestHelper helper) {
		ground(helper);
		Fighter one = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Fighter other = fighter(helper, 3.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		prepare(one, 20, 5.0F, ENCHANTED);
		prepare(other, 20, 5.0F, 0);
		eat(other, PurestIronApples.APPLE);

		for (int i = 0; i < 3; i++) {
			one.causeFoodExhaustion(5.0F);
			other.causeFoodExhaustion(4.5F);
			tickFood(one);
			tickFood(other);
		}

		helper.assertTrue(SilverHunger.left(one) == 13 && SilverHunger.left(other) == 1, "They have " + hunger(one) + " and " + hunger(other));
		leave(one, other);
		helper.succeed();
	}

	/** Nobody gets hungry there. */
	@GameTest(environment = QualityOfLifeTests.PEACEFUL)
	public void nothingIsLostInPeace(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		Fighter player = fighter(helper, 1.5, 1.5, katana(), katana());
		player.setYHeadRot(-90.0F);
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);

		try {
			prepare(player, 10, 0.0F, REGULAR);

			for (int i = 0; i < 20; i++) {
				player.causeFoodExhaustion(6.0F);
				tickFood(player);
			}

			GuardTest.guard(player);
			player.hurtServer(level, GuardTest.arrow(helper, player, 1.5), 15.0F);
			helper.assertTrue(SilverHunger.left(player) == REGULAR && player.getFoodData().getFoodLevel() == 10, "In peace they have " + hunger(player));
		} finally {
			level.getServer().setDifficulty(before, true);
		}

		player.setGameMode(GameType.CREATIVE);
		prepare(player, 10, 0.0F, REGULAR);

		for (int i = 0; i < 20; i++) {
			player.causeFoodExhaustion(6.0F);
			tickFood(player);
		}

		helper.assertTrue(SilverHunger.left(player) == REGULAR, "In creative mode they have " + hunger(player));
		leave(player);
		helper.succeed();
	}

	/** Commands can give it to mobs, which have no hunger. */
	@GameTest(maxTicks = 20)
	public void onlyPlayers(GameTestHelper helper) {
		ground(helper);
		Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 1.0, 3.5));
		husk.addEffect(new MobEffectInstance(SilverHunger.EFFECT, 100, 3));
		helper.startSequence().thenExecuteAfter(5, () -> helper.assertTrue(husk.isAlive() && !husk.hasEffect(SilverHunger.EFFECT), "A husk has it")).thenSucceed();
	}
}
