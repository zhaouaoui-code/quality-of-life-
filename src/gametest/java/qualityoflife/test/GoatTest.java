package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.AnimalMakeLove;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.Foes;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;
import qualityoflife.goat.TameGoat;
import qualityoflife.goat.TameGoats;

public class GoatTest {
	/** 30 blocks long, 7 high and 11 wide. */
	private static final String LONG_ROOM = "quality_of_life_test:long_room";
	private static final int LENGTH = 30;
	private static final int WIDTH = 11;
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);

	/** Someone who remembers what they were told. */
	private static class Herder extends ServerPlayer {
		private final List<String> messages = new ArrayList<>();
		private String overlay;
		private boolean fights = true;

		Herder(ServerLevel level, GameProfile profile, ClientInformation information) {
			super(level.getServer(), level, profile, information);
		}

		@Override
		public void sendOverlayMessage(Component message) {
			this.overlay = message.getString();
			super.sendOverlayMessage(message);
		}

		@Override
		public void sendSystemMessage(Component message) {
			this.messages.add(message.getString());
			super.sendSystemMessage(message);
		}

		/** Whether players can hurt each other is a rule for the whole world, and other tests need it. */
		@Override
		public boolean canHarmPlayer(Player other) {
			return this.fights && super.canHarmPlayer(other);
		}
	}

	private static Herder player(GameTestHelper helper, double x, double z, ItemStack stack) {
		ServerLevel level = helper.getLevel();
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "herder"), false);
		Herder player = new Herder(level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		// Nothing can hurt them before.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(x, 1.0, z)), 0.0F, 0.0F);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player;
	}

	/** Everything in the room goes when the test is over, and the players leave. */
	private static void finish(GameTestHelper helper, ServerPlayer... players) {
		helper.getLevel().getEntitiesOfClass(Entity.class, helper.getBounds().inflate(1.0), entity -> !(entity instanceof Player)).forEach(Entity::discard);
		Stream.of(players).forEach(player -> player.level().getServer().getPlayerList().remove(player));
		helper.succeed();
	}

	private static void ground(GameTestHelper helper, int length, int width) {
		BlockPos.betweenClosed(0, 0, 0, length - 1, 0, width - 1).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.GRASS_BLOCK));
	}

	private static void longRoom(GameTestHelper helper) {
		ground(helper, LENGTH, WIDTH);
	}

	private static <T extends Entity> T put(GameTestHelper helper, EntityType<T> type, double x, double y, double z) {
		T entity = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		entity.snapTo(helper.absoluteVec(new Vec3(x, y, z)), 0.0F, 0.0F);

		if (entity instanceof Mob mob) {
			mob.setPersistenceRequired();
		}

		helper.getLevel().addFreshEntity(entity);
		return entity;
	}

	/** One who has no will of its own, but can be pushed around. */
	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, double x, double y, double z) {
		T mob = put(helper, type, x, y, z);
		mob.removeFreeWill();
		return mob;
	}

	/** A wild goat that doesn't ram anyone for a while. */
	private static Goat wildGoat(GameTestHelper helper, double x, double z) {
		Goat goat = put(helper, EntityTypes.GOAT, x, 1.0, z);

		if (probeOld) {
			goat.addTag("probe_old");
		}

		goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, 6000);
		goat.getBrain().setMemory(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, 6000);
		return goat;
	}

	private static Goat tameGoat(GameTestHelper helper, ServerPlayer owner, double x, double z) {
		Goat goat = wildGoat(helper, x, z);
		tame(goat, owner);
		return goat;
	}

	/** With as many berries as it takes. */
	private static void tame(Goat goat, ServerPlayer owner) {
		ItemStack hand = owner.getMainHandItem();

		for (int i = 0; i < 200 && !goat.hasAttached(TameGoats.TAME); i++) {
			owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BERRIES));
			use(owner, goat);
		}

		owner.setItemInHand(InteractionHand.MAIN_HAND, hand);
	}

	private static InteractionResult use(ServerPlayer player, Entity entity) {
		return player.interactOn(entity, InteractionHand.MAIN_HAND, Vec3.ZERO);
	}

	private static boolean belongsTo(Goat goat, Player player) {
		EntityReference<LivingEntity> owner = ((OwnableEntity) goat).getOwnerReference();
		return owner != null && owner.matches(player);
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	/** Lets this player hit someone with their fist, as if nothing had happened to the victim just before. */
	private static void hit(ServerPlayer player, LivingEntity victim) {
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.attack(victim);
		victim.setHealth(victim.getMaxHealth());
		victim.setDeltaMovement(Vec3.ZERO);
	}

	// Taming

	@GameTest
	public void oneInThreeBerriesTamesAGoat(GameTestHelper helper) {
		Herder player = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		int tries = 1500;
		int tamed = 0;

		for (int i = 0; i < tries; i++) {
			Goat goat = EntityTypes.GOAT.create(helper.getLevel(), EntitySpawnReason.COMMAND);
			goat.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
			goat.setBaby(i % 2 == 0);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BERRIES, 2));
			InteractionResult result = use(player, goat);
			helper.assertTrue(result.consumesAction() && player.getMainHandItem().getCount() == 1, "It took " + player.getMainHandItem() + " and said " + result);

			if (goat.hasAttached(TameGoats.TAME)) {
				tamed++;
				helper.assertTrue(belongsTo(goat, player) && goat.getMaxHealth() == 30.0F && goat.getHealth() == 30.0F, "A tame goat has " + goat.getHealth() + " of " + goat.getMaxHealth());
			} else {
				helper.assertTrue(goat.getMaxHealth() == 10.0F && ((OwnableEntity) goat).getOwner() == null, "A wild goat has " + goat.getMaxHealth());
			}
		}

		helper.assertTrue(tamed > 410 && tamed < 590, "Of " + tries + " goats " + tamed + " were tamed");
		finish(helper, player);
	}

	@GameTest
	public void berriesAreNotWasted(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, new ItemStack(BERRIES, 10));
		Herder other = player(helper, 2.5, 1.5, new ItemStack(BERRIES, 10));
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		helper.assertFalse(use(owner, goat).consumesAction(), "It eats berries although it is well");
		helper.assertValueEqual(owner.getMainHandItem().getCount(), 10, "berries of the owner");
		goat.setHealth(5.0F);
		helper.assertFalse(use(other, goat).consumesAction(), "It eats berries of a stranger");
		helper.assertValueEqual(other.getMainHandItem().getCount(), 10, "berries of the stranger");
		helper.assertTrue(belongsTo(goat, owner) && goat.getHealth() == 5.0F, "The stranger changed something");

		for (int i = 1; i <= 7; i++) {
			helper.assertTrue(use(owner, goat).consumesAction(), "It refuses berry " + i);
			helper.assertTrue(goat.getHealth() == Math.min(5.0F + 4.0F * i, 30.0F) && owner.getMainHandItem().getCount() == 10 - i,
					"After " + i + " berries it has " + goat.getHealth() + " and there are " + owner.getMainHandItem());
		}

		helper.assertFalse(use(owner, goat).consumesAction(), "It eats another one");
		owner.setGameMode(GameType.CREATIVE);
		goat.setHealth(5.0F);
		use(owner, goat);
		helper.assertTrue(goat.getHealth() == 9.0F && owner.getMainHandItem().getCount() == 3, "In creative mode it took a berry");
		finish(helper, owner, other);
	}

	@GameTest
	public void onlyTheOwnerTellsItToStay(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		Herder other = player(helper, 2.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		Goat wild = wildGoat(helper, 5.5, 3.5);
		helper.assertFalse(use(other, goat).consumesAction(), "A stranger can tell it something");
		helper.assertFalse(use(owner, wild).consumesAction(), "A wild goat listens");
		helper.assertFalse(owner.interactOn(goat, InteractionHand.OFF_HAND, Vec3.ZERO).consumesAction(), "It listens to the other hand");
		helper.assertTrue(!goat.getAttached(TameGoats.TAME).stays() && owner.overlay == null && other.overlay == null, "It stays already");
		helper.assertTrue(use(owner, goat).consumesAction() && goat.getAttached(TameGoats.TAME).stays(), "It doesn't stay");
		helper.assertValueEqual(owner.overlay, "Goat stays", "message");
		helper.assertTrue(use(owner, goat).consumesAction() && !goat.getAttached(TameGoats.TAME).stays(), "It doesn't follow");
		helper.assertValueEqual(owner.overlay, "Goat follows you", "message");
		finish(helper, owner, other);
	}

	@GameTest
	public void bucketsLeadsAndNameTagsStillWork(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, new ItemStack(Items.BUCKET));
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		use(owner, goat);
		helper.assertTrue(owner.getMainHandItem().is(Items.MILK_BUCKET), "There is no milk: " + owner.getMainHandItem());
		ItemStack tag = new ItemStack(Items.NAME_TAG);
		tag.set(DataComponents.CUSTOM_NAME, Component.literal("Billy"));
		owner.setItemInHand(InteractionHand.MAIN_HAND, tag);
		use(owner, goat);
		helper.assertTrue(goat.hasCustomName() && goat.getCustomName().getString().equals("Billy"), "It has no name");
		owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
		use(owner, goat);
		helper.assertTrue(goat.getLeashHolder() == owner, "It is not on the lead");
		owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		use(owner, goat);
		helper.assertTrue(!goat.isLeashed() && !goat.getAttached(TameGoats.TAME).stays(), "Taking the lead off does something else as well");
		finish(helper, owner);
	}

	@GameTest
	public void theRestOfTheGameSparesIt(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		Herder other = player(helper, 2.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		Goat wild = wildGoat(helper, 5.5, 3.5);
		Wolf wolf = dummy(helper, EntityTypes.WOLF, 6.5, 1.0, 6.5);
		wolf.tame(owner);
		// The hammer, shuriken, shulker bullets, earthquakes and the like ask this.
		helper.assertTrue(!Foes.isFoe(owner, goat) && Foes.isFoe(other, goat) && Foes.isFoe(owner, wild), "The wrong goats are foes");
		// And a sword that hits everyone around asks this.
		helper.assertTrue(owner.isAlliedTo(goat) && goat.isAlliedTo(owner) && goat.isAlliedTo(wolf) && !other.isAlliedTo(goat) && !owner.isAlliedTo(wild), "The wrong goats are friends");
		helper.assertTrue(!wolf.wantsToAttack(goat, owner) && wolf.wantsToAttack(wild, owner), "The wolf wants the wrong goats");
		finish(helper, owner, other);
	}

	// Following

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void followsItsOwnerUnlessItStays(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 5.5);
		use(owner, goat);
		owner.snapTo(helper.absoluteVec(new Vec3(17.0, 1.0, 5.5)));
		Vec3 place = goat.position();
		// Without teleporting, which needs more than 16 blocks.
		double[] last = {goat.getX()};
		helper.onEachTick(() -> {
			if (helper.getTick() <= 100) {
				helper.assertTrue(goat.position().distanceTo(place) < 0.5, "It went to " + helper.relativeVec(goat.position()));

				if (helper.getTick() == 100) {
					use(owner, goat);
				}
			} else if (goat.closerThan(owner, 3.5)) {
				finish(helper, owner);
			}

			helper.assertTrue(goat.getX() - last[0] < 1.0, "It teleported from there");
			last[0] = goat.getX();
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 200)
	public void teleportsToItsOwner(GameTestHelper helper) {
		longRoom(helper);
		BlockPos.betweenClosed(12, 1, 0, 12, 6, WIDTH - 1).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		Goat staying = tameGoat(helper, owner, 3.5, 7.5);
		Goat riding = tameGoat(helper, owner, 5.5, 5.5);
		Goat wild = wildGoat(helper, 2.5, 5.5);
		use(owner, staying);
		Entity boat = put(helper, EntityTypes.OAK_BOAT, 5.5, 1.0, 5.5);
		helper.assertTrue(riding.startRiding(boat), "It doesn't get into the boat");
		owner.snapTo(helper.absoluteVec(new Vec3(25.5, 1.0, 5.5)));
		boolean[] came = {false};
		helper.onEachTick(() -> {
			if (!came[0] && goat.closerThan(owner, 6.0)) {
				came[0] = true;
				helper.assertTrue(helper.getLevel().noCollision(goat), "It is inside something at " + helper.relativeVec(goat.position()));
			}
		});
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(came[0], "It is at " + helper.relativeVec(goat.position()));
			helper.assertFalse(staying.closerThan(owner, 15.0), "The one that stays came as well");
			helper.assertTrue(riding.getVehicle() == boat, "The one in the boat got out");
			helper.assertFalse(wild.closerThan(owner, 13.0), "The wild one came as well");
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 200)
	public void remembersEverythingAfterLoading(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		Goat first = tameGoat(helper, owner, 3.5, 3.5);
		Goat second = tameGoat(helper, owner, 3.5, 7.5);
		use(owner, second);
		second.setHealth(25.0F);
		helper.runAfterDelay(5, () -> {
			Goat follower = reload(helper, first);
			Goat staying = reload(helper, second);
			helper.assertTrue(first.getAttached(TameGoats.TAME).equals(follower.getAttached(TameGoats.TAME)) && belongsTo(follower, owner), "The first one forgot its owner");
			helper.assertTrue(staying.getAttached(TameGoats.TAME).stays() && staying.getHealth() == 25.0F && staying.getMaxHealth() == 30.0F,
					"The second one is " + staying.getAttached(TameGoats.TAME) + " with " + staying.getHealth() + " of " + staying.getMaxHealth());
			owner.snapTo(helper.absoluteVec(new Vec3(17.0, 1.0, 5.5)));
			Vec3 place = staying.position();
			helper.succeedWhen(() -> {
				helper.assertTrue(follower.closerThan(owner, 3.5), "The first one doesn't come");
				helper.assertTrue(staying.position().distanceTo(place) < 0.5, "The second one left");
				finish(helper, owner);
			});
		});
	}

	/** What the game does when a chunk is saved, unloaded and loaded again. */
	private static Goat reload(GameTestHelper helper, Goat goat) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		goat.saveWithoutId(output);
		goat.discard();
		Goat loaded = EntityTypes.GOAT.create(helper.getLevel(), EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		helper.getLevel().addFreshEntity(loaded);
		return loaded;
	}

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 200)
	public void staysTameInTheNether(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		use(owner, goat);
		ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
		Entity there = goat.teleport(new TeleportTransition(nether, new Vec3(0.5, 64.0, 0.5), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
		helper.assertTrue(there instanceof Goat other && other != goat && belongsTo(other, owner) && other.getAttached(TameGoats.TAME).stays() && other.getMaxHealth() == 30.0F,
				"In the Nether there is " + there);
		there.discard();
		finish(helper, owner);
	}

	/** The owner is where the other end of the room would be in the Nether. */
	@GameTest(structure = LONG_ROOM, environment = QualityOfLifeTests.ALONE, maxTicks = 300)
	public void waitsWhileItsOwnerIsInTheNether(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 5.5);
		ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
		owner.teleport(new TeleportTransition(nether, helper.absoluteVec(new Vec3(25.5, 1.0, 5.5)), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
		helper.assertTrue(owner.level() == nether, "The owner is still here");
		helper.onEachTick(() -> helper.assertTrue(helper.relativeVec(goat.position()).x < 18.0, "It went to where its owner would be at tick " + helper.getTick()));
		Mob[] husk = {null};
		helper.runAfterDelay(60, () -> husk[0] = dummy(helper, EntityTypes.HUSK, 7.5, 1.0, 5.5));
		helper.onEachTick(() -> {
			if (husk[0] != null && lost(husk[0]) > 0.0F) {
				finish(helper, owner);
			}
		});
	}

	// Kids

	@GameTest
	public void kidsBelongToTheOwnerOfBothParents(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		Herder other = player(helper, 2.5, 1.5, ItemStack.EMPTY);
		Goat mother = tameGoat(helper, owner, 3.5, 3.5);
		Goat father = tameGoat(helper, owner, 4.5, 3.5);
		Goat strange = tameGoat(helper, other, 5.5, 3.5);
		Goat wild = wildGoat(helper, 6.5, 3.5);
		ServerLevel level = helper.getLevel();
		Goat kid = mother.getBreedOffspring(level, father);
		helper.assertTrue(belongsTo(kid, owner) && kid.getMaxHealth() == 30.0F && !kid.getAttached(TameGoats.TAME).stays(), "The kid is not tame");
		helper.assertFalse(mother.getBreedOffspring(level, strange).hasAttached(TameGoats.TAME), "The kid of two owners belongs to somebody");
		helper.assertFalse(mother.getBreedOffspring(level, wild).hasAttached(TameGoats.TAME), "The kid of a wild father belongs to somebody");
		helper.assertFalse(wild.getBreedOffspring(level, mother).hasAttached(TameGoats.TAME), "The kid of a wild mother belongs to somebody");
		finish(helper, owner, other);
	}

	@GameTest(maxTicks = 400)
	public void wheatStillBreedsThem(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 0.5, new ItemStack(Items.WHEAT, 4));
		// One that follows and one that stays.
		Goat first = tameGoat(helper, owner, 1.5, 5.5);
		Goat second = tameGoat(helper, owner, 6.5, 5.5);
		owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		use(owner, second);
		owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 4));
		use(owner, first);
		use(owner, second);
		helper.assertTrue(first.isInLove() && second.isInLove() && owner.getMainHandItem().getCount() == 2, "They don't eat wheat");
		owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.succeedWhen(() -> {
			List<Goat> kids = helper.getLevel().getEntitiesOfClass(Goat.class, helper.getBounds(), Goat::isBaby);
			helper.assertTrue(kids.size() == 1, "There are " + kids.size() + " kids");
			helper.assertTrue(belongsTo(kids.getFirst(), owner) && kids.getFirst().getHealth() == 30.0F, "The kid is not tame");
			finish(helper, owner);
		});
	}

	/** They look for each other at once. Which one of them starts it is chance. */
	private static List<Goat> inLove(GameTestHelper helper, Herder owner) {
		List<Goat> goats = List.of(tameGoat(helper, owner, 2.5, 5.5), tameGoat(helper, owner, 9.5, 5.5));
		owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 2));
		goats.forEach(goat -> use(owner, goat));
		owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return goats;
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 400)
	public void followAgainWhenFencesWereBetweenThem(GameTestHelper helper) {
		longRoom(helper);
		// Over a single one they would be near enough.
		Stream.of(5, 7).flatMap(x -> BlockPos.betweenClosedStream(x, 1, 0, x, 1, WIDTH - 1).map(BlockPos::immutable)).toList()
				.forEach(pos -> helper.setBlock(pos, Blocks.OAK_FENCE));
		Herder owner = player(helper, 9.5, 5.5, ItemStack.EMPTY);
		List<Goat> goats = inLove(helper, owner);
		goats.forEach(goat -> goat.setInLoveTime(100));
		helper.runAfterDelay(50, () -> helper.assertTrue(goats.stream().allMatch(goat -> goat.getBrain().hasMemoryValue(MemoryModuleType.BREED_TARGET)), "They don't look for each other"));
		helper.runAfterDelay(120, () -> {
			helper.assertTrue(helper.getLevel().getEntitiesOfClass(Goat.class, helper.getBounds()).size() == 2, "They have a kid");
			owner.snapTo(helper.absoluteVec(new Vec3(25.5, 1.0, 5.5)));
			helper.succeedWhen(() -> {
				helper.assertTrue(goats.stream().allMatch(goat -> goat.closerThan(owner, 6.0)), "One of them doesn't come");
				finish(helper, owner);
			});
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 400)
	public void followsAgainWhenTheOtherOneIsGone(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 9.5, 5.5, ItemStack.EMPTY);
		List<Goat> goats = inLove(helper, owner);
		helper.runAfterDelay(40, () -> {
			Goat first = goats.getFirst().getBrain().getRunningBehaviors().stream().anyMatch(AnimalMakeLove.class::isInstance) ? goats.getFirst() : goats.getLast();
			Goat second = first == goats.getFirst() ? goats.getLast() : goats.getFirst();
			helper.assertTrue(second.getBrain().isMemoryValue(MemoryModuleType.BREED_TARGET, first), "They don't look for each other");
			first.discard();
			owner.snapTo(helper.absoluteVec(new Vec3(25.5, 1.0, 5.5)));
			helper.succeedWhen(() -> {
				helper.assertTrue(second.closerThan(owner, 6.0), "It doesn't come");
				finish(helper, owner);
			});
		});
	}

	// Ramming

	/** Waits until the goat hit this one, and looks what happened a little later. */
	private static void whenRammed(GameTestHelper helper, LivingEntity victim, int ticksLater, Consumer<Float> check) {
		float[] damage = {0.0F};
		long[] checkAt = {Long.MAX_VALUE};
		// Without runAfterDelay: planning something from here can crash the test server, which is going through its plans at that moment.
		helper.onEachTick(() -> {
			if (damage[0] == 0.0F && lost(victim) > 0.0F) {
				damage[0] = lost(victim);
				checkAt[0] = helper.getTick() + ticksLater;
			} else if (helper.getTick() >= checkAt[0]) {
				checkAt[0] = Long.MAX_VALUE;
				check.accept(damage[0]);
			}
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void ramsCreepersAway(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 2.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 4.5, 5.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 11.5, 1.0, 5.5);
		whenRammed(helper, creeper, 30, damage -> {
			double flown = helper.relativeVec(creeper.position()).x - 11.5;
			System.out.println("GOATS measured: a creeper lost " + damage + " and flew " + flown + " blocks");
			helper.assertTrue(damage == 6.0F, "It lost " + damage);
			helper.assertTrue(flown > 4.0, "It flew only " + flown + " blocks");
			helper.assertTrue(goat.getHealth() == 30.0F, "The goat hurt itself");
			helper.assertTrue(goat.hasLeftHorn() && goat.hasRightHorn(), "It lost a horn");
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void kidsRamHalfAsHard(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 2.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 4.5, 5.5);
		goat.setBaby(true);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 9.5, 1.0, 5.5);
		whenRammed(helper, creeper, 1, damage -> {
			helper.assertTrue(damage == 3.0F, "It lost " + damage);
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 700)
	public void restsBetweenRams(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		tameGoat(helper, owner, 4.5, 3.5);
		Mob enemy = dummy(helper, EntityTypes.RAVAGER, 11.5, 1.0, 5.5);
		enemy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		List<Long> times = new ArrayList<>();
		float[] last = {enemy.getHealth()};
		helper.onEachTick(() -> {
			if (enemy.getHealth() < last[0]) {
				last[0] = enemy.getHealth();
				times.add(helper.getTick());

				if (times.size() == 4) {
					System.out.println("GOATS measured: rams at " + times);

					for (int i = 1; i < 4; i++) {
						long pause = times.get(i) - times.get(i - 1);
						helper.assertTrue(pause >= 80 && pause <= 160, "It rammed at " + times);
					}

					finish(helper, owner);
				}
			}
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void comesBackBetweenRams(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 3.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 5.5, 5.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 11.5, 1.0, 5.5);
		long[] hit = {0L};
		// Once it is there, it may walk about again.
		helper.onEachTick(() -> {
			if (hit[0] == 0L) {
				if (lost(creeper) > 0.0F) {
					helper.assertFalse(goat.closerThan(owner, 5.0), "It didn't run far enough to come back");
					hit[0] = helper.getTick();
				}
			} else if (goat.closerThan(owner, 3.5)) {
				finish(helper, owner);
			} else {
				helper.assertTrue(helper.getTick() - hit[0] <= 60, "It is still at " + helper.relativeVec(goat.position()));
			}
		});
	}

	/** Without the lead it rams a creeper at the same place, see above. */
	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void ramsOnlyWhatIsNearWhenOnALead(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 3.5, 5.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 5.5, 5.5);
		goat.setLeashedTo(owner, true);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 11.5, 1.0, 5.5);
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(lost(creeper) == 0.0F, "It rammed something far away");
			creeper.snapTo(helper.absoluteVec(new Vec3(8.5, 1.0, 5.5)));
		});
		whenRammed(helper, creeper, 1, damage -> {
			helper.assertTrue(helper.getTick() > 100, "It rammed something far away");
			helper.assertTrue(goat.getLeashHolder() == owner, "The lead is gone");
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void hitsEnemiesThatMove(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 2.5, 5.5, ItemStack.EMPTY);
		tameGoat(helper, owner, 3.5, 4.5);
		Mob husk = put(helper, EntityTypes.HUSK, 14.5, 1.0, 5.5);
		husk.setTarget(owner);
		whenRammed(helper, husk, 15, damage -> {
			double distance = husk.distanceTo(owner);
			System.out.println("GOATS measured: a husk lost " + damage + " and is " + distance + " blocks away");
			helper.assertTrue(damage > 4.0F && damage <= 6.0F, "It lost " + damage);
			helper.assertTrue(distance > 6.0 && lost(owner) == 0.0F, "It came too near");
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void doesNotThrowEnemiesAtItsOwner(GameTestHelper helper) {
		longRoom(helper);
		Herder owner = player(helper, 3.5, 5.5, ItemStack.EMPTY);
		tameGoat(helper, owner, 13.0, 5.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 8.0, 1.0, 5.5);
		whenRammed(helper, creeper, 20, damage -> {
			helper.assertTrue(creeper.distanceTo(owner) > 4.0, "It landed " + creeper.distanceTo(owner) + " blocks from the owner");
			finish(helper, owner);
		});
	}

	@GameTest(maxTicks = 200)
	public void killsCountForTheOwner(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		tameGoat(helper, owner, 1.5, 3.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 6.5, 1.0, 4.5);
		creeper.setHealth(4.0F);
		helper.succeedWhen(() -> {
			helper.assertFalse(creeper.isAlive(), "It lives");
			helper.assertFalse(helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, helper.getBounds().inflate(2.0)).isEmpty(), "It leaves no experience");
			finish(helper, owner);
		});
	}

	/** Puts somebody in front of a goat and its owner, lets something happen, and looks whether the goat rams them. */
	private static void check(GameTestHelper helper, Function<GameTestHelper, LivingEntity> other, Situation situation, boolean rams) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 1.5, 3.5);
		LivingEntity victim = other.apply(helper);
		situation.happens(owner, goat, victim);
		float health = victim.getHealth();

		if (rams) {
			helper.succeedWhen(() -> {
				helper.assertTrue(victim.getHealth() < health, "It doesn't ram " + victim.getName().getString());
				leave(helper);
			});
		} else {
			helper.onEachTick(() -> {
				helper.assertTrue(victim.getHealth() >= health, "It rams " + victim.getName().getString());
				helper.assertFalse(goat.getBrain().isActive(Activity.RAM), "It tries to ram " + victim.getName().getString());
			});
			helper.runAfterDelay(130, () -> leave(helper));
		}
	}

	private static void leave(GameTestHelper helper) {
		finish(helper, helper.getLevel().getEntitiesOfClass(Herder.class, helper.getBounds().inflate(1.0)).toArray(ServerPlayer[]::new));
	}

	private interface Situation {
		void happens(Herder owner, Goat goat, LivingEntity other);
	}

	private static Function<GameTestHelper, LivingEntity> a(EntityType<? extends Mob> type) {
		return helper -> dummy(helper, type, 5.5, 1.0, 5.5);
	}

	private static Function<GameTestHelper, LivingEntity> anotherPlayer() {
		return helper -> player(helper, 5.5, 5.5, ItemStack.EMPTY);
	}

	private static void nothing(Herder owner, Goat goat, LivingEntity other) {
	}

	private static void ownerHits(Herder owner, Goat goat, LivingEntity other) {
		hit(owner, other);
	}

	private static void hitsOwner(Herder owner, Goat goat, LivingEntity other) {
		owner.hurtServer(owner.level(), owner.damageSources().mobAttack(other), 1.0F);
	}

	private static void hitsGoat(Herder owner, Goat goat, LivingEntity other) {
		goat.hurtServer(owner.level(), owner.damageSources().mobAttack(other), 1.0F);
	}

	private static void isAfterOwner(Herder owner, Goat goat, LivingEntity other) {
		((Mob) other).setTarget(owner);
	}

	@GameTest(maxTicks = 200)
	public void ramsZombiesNearby(GameTestHelper helper) {
		check(helper, a(EntityTypes.HUSK), GoatTest::nothing, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesZombifiedPiglins(GameTestHelper helper) {
		check(helper, a(EntityTypes.ZOMBIFIED_PIGLIN), GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsZombifiedPiglinsThatHitTheOwner(GameTestHelper helper) {
		check(helper, a(EntityTypes.ZOMBIFIED_PIGLIN), GoatTest::hitsOwner, true);
	}

	@GameTest(maxTicks = 200)
	public void ramsZombifiedPiglinsThatHitTheGoat(GameTestHelper helper) {
		check(helper, a(EntityTypes.ZOMBIFIED_PIGLIN), GoatTest::hitsGoat, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesEndermen(GameTestHelper helper) {
		check(helper, a(EntityTypes.ENDERMAN), GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesWolves(GameTestHelper helper) {
		check(helper, a(EntityTypes.WOLF), GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsWolvesThatHitTheOwner(GameTestHelper helper) {
		check(helper, a(EntityTypes.WOLF), GoatTest::hitsOwner, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesSpidersInTheLight(GameTestHelper helper) {
		check(helper, test -> {
			LivingEntity spider = dummy(test, EntityTypes.SPIDER, 5.5, 1.0, 5.5);
			test.setBlock(new BlockPos(5, 0, 5), Blocks.GLOWSTONE);
			test.setBlock(new BlockPos(4, 0, 5), Blocks.GLOWSTONE);
			return spider;
		}, GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsSpidersThatAreAfterTheOwner(GameTestHelper helper) {
		check(helper, a(EntityTypes.SPIDER), GoatTest::isAfterOwner, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesBystanders(GameTestHelper helper) {
		check(helper, a(EntityTypes.PIG), GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsWhomTheOwnerHits(GameTestHelper helper) {
		check(helper, a(EntityTypes.PIG), GoatTest::ownerHits, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesVillagers(GameTestHelper helper) {
		check(helper, a(EntityTypes.VILLAGER), GoatTest::ownerHits, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesIronGolems(GameTestHelper helper) {
		check(helper, a(EntityTypes.IRON_GOLEM), (owner, goat, golem) -> {
			ownerHits(owner, goat, golem);
			hitsOwner(owner, goat, golem);
		}, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesOtherPets(GameTestHelper helper) {
		check(helper, a(EntityTypes.WOLF), (owner, goat, wolf) -> {
			((Wolf) wolf).tame(owner);
			ownerHits(owner, goat, wolf);
		}, false);
	}

	/** The owner hit it by mistake. A pet of somebody who left is nobody's for the game. */
	@GameTest(maxTicks = 200)
	public void sparesWolvesOfPlayersWhoLeft(GameTestHelper helper) {
		check(helper, test -> {
			Herder other = player(test, 5.5, 3.5, ItemStack.EMPTY);
			Wolf wolf = dummy(test, EntityTypes.WOLF, 5.5, 1.0, 5.5);
			wolf.tame(other);
			other.level().getServer().getPlayerList().remove(other);
			test.assertTrue(wolf.getOwner() == null && wolf.getOwnerReference() != null, "Its owner is still there");
			return wolf;
		}, GoatTest::ownerHits, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesHorsesOfPlayersWhoLeft(GameTestHelper helper) {
		check(helper, test -> {
			Herder other = player(test, 5.5, 3.5, ItemStack.EMPTY);
			AbstractHorse horse = dummy(test, EntityTypes.HORSE, 5.5, 1.0, 5.5);
			horse.tameWithName(other);
			other.level().getServer().getPlayerList().remove(other);
			return horse;
		}, GoatTest::ownerHits, false);
	}

	private static LivingEntity wolfOfSomebody(GameTestHelper helper) {
		Wolf wolf = dummy(helper, EntityTypes.WOLF, 5.5, 1.0, 5.5);
		wolf.tame(player(helper, 6.5, 2.5, ItemStack.EMPTY));
		return wolf;
	}

	@GameTest(maxTicks = 200)
	public void sparesWolvesOfOthers(GameTestHelper helper) {
		check(helper, GoatTest::wolfOfSomebody, GoatTest::ownerHits, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsWolvesOfOthersThatHitTheOwner(GameTestHelper helper) {
		check(helper, GoatTest::wolfOfSomebody, GoatTest::hitsOwner, true);
	}

	@GameTest(maxTicks = 200)
	public void ramsWolvesOfOthersThatHitTheGoat(GameTestHelper helper) {
		check(helper, GoatTest::wolfOfSomebody, GoatTest::hitsGoat, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesWolvesOfOthersWithoutPvp(GameTestHelper helper) {
		check(helper, GoatTest::wolfOfSomebody, (owner, goat, wolf) -> {
			hitsOwner(owner, goat, wolf);
			owner.fights = false;
		}, false);
	}

	private static LivingEntity zombieVillager(GameTestHelper helper) {
		Mob zombie = dummy(helper, EntityTypes.ZOMBIE_VILLAGER, 5.5, 1.0, 5.5);
		// Or the sun would hurt it.
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
		return zombie;
	}

	@GameTest(maxTicks = 200)
	public void ramsZombieVillagers(GameTestHelper helper) {
		check(helper, GoatTest::zombieVillager, GoatTest::nothing, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesWeakZombieVillagers(GameTestHelper helper) {
		check(helper, GoatTest::zombieVillager, (owner, goat, zombie) -> zombie.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1800)), false);
	}

	/** Even if it attacks somebody meanwhile. */
	@GameTest(maxTicks = 200)
	public void sparesZombieVillagersThatAreBeingCured(GameTestHelper helper) {
		check(helper, GoatTest::zombieVillager, (owner, goat, zombie) -> {
			zombie.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1800));
			owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_APPLE));
			use(owner, zombie);
			helper.assertTrue(((ZombieVillager) zombie).isConverting() && !zombie.hasEffect(MobEffects.WEAKNESS), "It is not being cured");
			hitsOwner(owner, goat, zombie);
		}, false);
	}

	private static Function<GameTestHelper, LivingEntity> huskIn(EntityType<?> vehicle) {
		return helper -> {
			Mob husk = dummy(helper, EntityTypes.HUSK, 5.5, 1.0, 5.5);
			helper.assertTrue(husk.startRiding(put(helper, vehicle, 5.5, 1.0, 5.5)), "It doesn't get in");
			return husk;
		};
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersInBoats(GameTestHelper helper) {
		check(helper, huskIn(EntityTypes.OAK_BOAT), GoatTest::isAfterOwner, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersInMinecarts(GameTestHelper helper) {
		check(helper, huskIn(EntityTypes.MINECART), GoatTest::isAfterOwner, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		check(helper, huskIn(EntityTypes.OAK_BOAT), GoatTest::hitsOwner, true);
	}

	/**
	 * Boats pick up whoever touches them. From some sides the goat touched this one before it hit, got in and sat next to the husk, and from
	 * others it did so right after its first ram.
	 */
	@GameTest(maxTicks = 1000)
	public void keepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 7.2, 4.0);
		Mob husk = dummy(helper, EntityTypes.HUSK, 4.0, 1.0, 4.0);
		helper.assertTrue(husk.startRiding(put(helper, EntityTypes.OAK_BOAT, 4.0, 1.0, 4.0)), "It doesn't get in");
		hitsOwner(owner, goat, husk);
		int[] side = {0};
		long[] start = {5L};
		helper.onEachTick(() -> {
			long ticks = helper.getTick() - start[0];

			if (ticks == 0L) {
				double angle = side[0] * Math.PI / 4.0;
				husk.setHealth(husk.getMaxHealth());
				goat.getNavigation().stop();
				goat.setDeltaMovement(Vec3.ZERO);
				goat.snapTo(helper.absoluteVec(new Vec3(4.0 + 3.2 * Math.cos(angle), 1.0, 4.0 + 3.2 * Math.sin(angle))));
				goat.getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS);
				goat.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
			} else if (ticks > 0L) {
				helper.assertFalse(goat.isPassenger(), "From side " + side[0] + " it got in after " + ticks + " ticks, and the husk lost " + lost(husk));
				helper.assertTrue(ticks < 100L, "From side " + side[0] + " it doesn't ram the husk");

				if (lost(husk) > 0.0F) {
					// The boat has some time to pick it up.
					start[0] = helper.getTick() + 20L;
					side[0]++;
				}
			} else if (side[0] > 0) {
				helper.assertFalse(goat.isPassenger(), "After the ram from side " + (side[0] - 1) + " it got in");

				if (side[0] == 8 && ticks == -1L) {
					finish(helper, owner);
				}
			}
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void ramsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		lake(helper);
		Herder owner = player(helper, 0.5, 5.5, ItemStack.EMPTY);
		owner.snapTo(helper.absoluteVec(new Vec3(0.5, 4.0, 5.5)));
		Goat goat = tameGoat(helper, owner, 2.5, 5.5);
		goat.snapTo(helper.absoluteVec(new Vec3(2.5, 3.0, 5.5)));
		Mob husk = dummy(helper, EntityTypes.HUSK, 7.5, 3.95, 5.5);
		helper.assertTrue(husk.startRiding(put(helper, EntityTypes.OAK_BOAT, 7.5, 3.95, 5.5)), "It doesn't get in");
		hitsOwner(owner, goat, husk);
		helper.onEachTick(() -> helper.assertFalse(goat.isPassenger(), "It got into the boat, and the husk lost " + lost(husk)));
		whenRammed(helper, husk, 20, damage -> finish(helper, owner));
	}

	/** One boat is in its way and could pick it up as well. When there is nobody to ram, it gets in like every animal. */
	@GameTest(maxTicks = 300)
	public void getsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 1.5, 4.5);
		Entity boat = put(helper, EntityTypes.OAK_BOAT, 4.0, 1.0, 4.5);
		Mob husk = dummy(helper, EntityTypes.HUSK, 6.5, 1.0, 4.5);
		helper.onEachTick(() -> {
			if (!husk.isRemoved()) {
				helper.assertFalse(goat.isPassenger(), "It got in, and the husk lost " + lost(husk));

				if (lost(husk) > 0.0F) {
					husk.discard();
				}
			} else if (goat.getVehicle() == boat) {
				finish(helper, owner);
			} else {
				// As if somebody held it there.
				goat.snapTo(boat.position().add(-1.2, 0.0, 0.0));
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void sparesItsOwner(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 4.5, 2.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 1.5, 5.5);
		hit(owner, goat);
		helper.onEachTick(() -> helper.assertTrue(lost(owner) == 0.0F, "It rams its owner"));
		helper.runAfterDelay(130, () -> finish(helper, owner));
	}

	@GameTest(maxTicks = 200)
	public void sparesPlayers(GameTestHelper helper) {
		check(helper, anotherPlayer(), GoatTest::hitsOwner, false);
	}

	@GameTest(maxTicks = 200)
	public void ramsPlayersWhomTheOwnerHits(GameTestHelper helper) {
		check(helper, anotherPlayer(), GoatTest::ownerHits, true);
	}

	@GameTest(maxTicks = 200)
	public void sparesPlayersWithoutPvp(GameTestHelper helper) {
		check(helper, anotherPlayer(), (owner, goat, other) -> {
			ownerHits(owner, goat, other);
			owner.fights = false;
		}, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersWithNames(GameTestHelper helper) {
		check(helper, a(EntityTypes.HUSK), (owner, goat, husk) -> {
			husk.setCustomName(Component.literal("Dusty"));
			// Or it would want to attack the owner.
			((Mob) husk).setNoAi(true);
		}, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersItCannotReach(GameTestHelper helper) {
		check(helper, test -> {
			BlockPos.betweenClosed(5, 1, 5, 5, 4, 5).forEach(pos -> test.setBlock(pos.immutable(), Blocks.STONE));
			return dummy(test, EntityTypes.HUSK, 5.5, 5.0, 5.5);
		}, GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersBehindWalls(GameTestHelper helper) {
		check(helper, test -> {
			BlockPos.betweenClosed(3, 1, 0, 3, 7, 7).forEach(pos -> test.setBlock(pos.immutable(), Blocks.STONE));
			return dummy(test, EntityTypes.HUSK, 5.5, 1.0, 5.5);
		}, GoatTest::nothing, false);
	}

	@GameTest(maxTicks = 200)
	public void sparesMonstersThatFlyTooHigh(GameTestHelper helper) {
		check(helper, test -> {
			Mob blaze = dummy(test, EntityTypes.BLAZE, 5.5, 4.0, 5.5);
			blaze.setNoGravity(true);
			return blaze;
		}, GoatTest::nothing, false);
	}

	/** It sees the husk over the fence, and has somewhere else to go meanwhile. */
	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void doesNotRunAgainstFences(GameTestHelper helper) {
		longRoom(helper);
		BlockPos.betweenClosed(8, 1, 7, 10, 1, 9).forEach(pos -> helper.setBlock(pos.immutable(), pos.getX() == 9 && pos.getZ() == 8 ? Blocks.AIR : Blocks.OAK_FENCE));
		Herder owner = player(helper, 17.5, 3.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		dummy(helper, EntityTypes.HUSK, 9.5, 1.0, 8.5);
		boolean[] came = {false};
		helper.onEachTick(() -> {
			helper.assertFalse(goat.getBrain().isActive(Activity.RAM), "It tries to ram the husk from " + helper.relativeVec(goat.position()));
			came[0] |= goat.closerThan(owner, 3.5);
		});
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(came[0], "It didn't come to its owner");
			finish(helper, owner);
		});
	}

	/** It can't walk about, or the creeper would be one of the three nearest sooner or later. */
	@GameTest(structure = LONG_ROOM, maxTicks = 100)
	public void looksPastMonstersItCannotReach(GameTestHelper helper) {
		longRoom(helper);

		for (int z = 3; z <= 7; z += 2) {
			BlockPos.betweenClosed(17, 1, z, 17, 4, z).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
			dummy(helper, EntityTypes.HUSK, 17.5, 5.0, z + 0.5);
		}

		Herder owner = player(helper, 12.5, 4.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 14.5, 5.5);
		goat.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 6.5, 1.0, 5.5);
		helper.succeedWhen(() -> {
			helper.assertTrue(goat.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, creeper), "It doesn't think of the creeper");
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 1200)
	public void runsAroundLava(GameTestHelper helper) {
		runsAround(helper, Blocks.LAVA, 1);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 1200)
	public void runsAroundWideLava(GameTestHelper helper) {
		runsAround(helper, Blocks.LAVA, 2);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 1200)
	public void runsAroundPowderSnow(GameTestHelper helper) {
		runsAround(helper, Blocks.POWDER_SNOW, 1);
	}

	/** Something in the ground right between it and a creeper, with a way around at one side. Several times, from different places. */
	private static void runsAround(GameTestHelper helper, Block danger, int width) {
		BlockPos.betweenClosed(0, 0, 0, LENGTH - 1, 1, WIDTH - 1).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		BlockPos.betweenClosed(7, 1, 0, 6 + width, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), danger));
		Herder owner = player(helper, 2.5, 5.5, ItemStack.EMPTY);
		owner.snapTo(helper.absoluteVec(new Vec3(2.5, 2.0, 5.5)));
		Goat goat = tameGoat(helper, owner, 6.4, 4.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 9.35, 2.0, 4.5);
		List<Long> times = new ArrayList<>();
		long[] start = {5L};
		helper.onEachTick(() -> {
			if (helper.getTick() < start[0] && times.isEmpty()) {
				return;
			}

			if (helper.getTick() == start[0]) {
				// It finds no way around from much further away.
				double z = 6.9 - times.size() * 0.4;
				creeper.setHealth(creeper.getMaxHealth());
				creeper.setDeltaMovement(Vec3.ZERO);
				creeper.snapTo(helper.absoluteVec(new Vec3(9.35, 2.0, z)));
				goat.getNavigation().stop();
				goat.setDeltaMovement(Vec3.ZERO);
				goat.snapTo(helper.absoluteVec(new Vec3(6.4, 2.0, z)));
				goat.getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS);
				goat.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
				return;
			}

			Vec3 pos = helper.relativeVec(goat.position());
			helper.assertTrue(pos.y > 1.95 && !goat.isOnFire() && goat.getHealth() == goat.getMaxHealth(), "It fell in at " + pos);
			helper.assertTrue(helper.getTick() - start[0] < 180, "After rams at " + times + " it is at " + pos + " and the creeper at " + helper.relativeVec(creeper.position()));

			if (helper.getTick() > start[0] && lost(creeper) > 0.0F) {
				times.add(helper.getTick() - start[0]);
				start[0] = helper.getTick() + 10;

				if (times.size() == 6) {
					System.out.println("GOATS measured: around " + width + " " + danger + " it took " + times + " ticks");
					finish(helper, owner);
				}
			}
		});
	}

	/** 3 blocks deep, with a rim around it. */
	private static void lake(GameTestHelper helper) {
		longRoom(helper);
		BlockPos.betweenClosed(0, 1, 0, 13, 3, WIDTH - 1).forEach(pos -> {
			boolean rim = pos.getX() == 0 || pos.getX() == 13 || pos.getZ() == 0 || pos.getZ() == WIDTH - 1;
			helper.setBlock(pos.immutable(), rim ? Blocks.STONE : Blocks.WATER);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void ramsInDeepWater(GameTestHelper helper) {
		lake(helper);
		Herder owner = player(helper, 0.5, 5.5, ItemStack.EMPTY);
		owner.snapTo(helper.absoluteVec(new Vec3(0.5, 4.0, 5.5)));
		Goat goat = tameGoat(helper, owner, 2.5, 5.5);
		goat.snapTo(helper.absoluteVec(new Vec3(2.5, 3.0, 5.5)));
		// Otherwise it would sink to the ground.
		helper.setBlock(new BlockPos(7, 1, 5), Blocks.STONE);
		Mob drowned = dummy(helper, EntityTypes.DROWNED, 7.5, 2.0, 5.5);
		whenRammed(helper, drowned, 20, damage -> {
			System.out.println("GOATS measured: a drowned in a lake lost " + damage + " at tick " + helper.getTick() + " and is at " + helper.relativeVec(drowned.position()));
			finish(helper, owner);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void sparesMonstersThatAreTooDeep(GameTestHelper helper) {
		lake(helper);
		Herder owner = player(helper, 0.5, 5.5, ItemStack.EMPTY);
		owner.snapTo(helper.absoluteVec(new Vec3(0.5, 4.0, 5.5)));
		Goat goat = tameGoat(helper, owner, 2.5, 5.5);
		goat.snapTo(helper.absoluteVec(new Vec3(2.5, 3.0, 5.5)));
		dummy(helper, EntityTypes.DROWNED, 5.5, 1.0, 5.5);
		helper.onEachTick(() -> helper.assertFalse(goat.getBrain().isActive(Activity.RAM), "It tries to ram a drowned below it from " + helper.relativeVec(goat.position())));
		helper.runAfterDelay(200, () -> finish(helper, owner));
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 400)
	public void protectsSwimmers(GameTestHelper helper) {
		lake(helper);
		Herder owner = player(helper, 4.5, 5.5, ItemStack.EMPTY);
		owner.snapTo(helper.absoluteVec(new Vec3(4.5, 2.4, 5.5)));
		// Nobody else would notice that they are in the water.
		helper.onEachTick(owner::doTick);
		Goat goat = tameGoat(helper, owner, 3.5, 4.5);
		goat.snapTo(helper.absoluteVec(new Vec3(3.5, 3.0, 4.5)));
		Mob drowned = put(helper, EntityTypes.DROWNED, 10.5, 1.5, 5.5);
		drowned.setTarget(owner);
		whenRammed(helper, drowned, 20, damage -> {
			System.out.println("GOATS measured: a drowned that swam at somebody lost " + damage + " at tick " + helper.getTick() + " and the swimmer " + lost(owner));
			finish(helper, owner);
		});
	}

	@GameTest(maxTicks = 200)
	public void staysOutOfFightsWhenToldToStay(GameTestHelper helper) {
		Vec3[] place = {null};
		Goat[] goats = {null};
		check(helper, a(EntityTypes.HUSK), (owner, goat, husk) -> {
			use(owner, goat);
			hitsOwner(owner, goat, husk);
			goats[0] = goat;
			place[0] = goat.position();
		}, false);
		helper.runAfterDelay(120, () -> helper.assertTrue(goats[0].position().distanceTo(place[0]) < 0.5, "It left its place"));
	}

	/** Within half a second it lowers its head, and then it has to get there. */
	@GameTest(maxTicks = 200)
	public void joinsFightsWhenToldToFollow(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 1.5, 3.5);
		Mob creeper = dummy(helper, EntityTypes.CREEPER, 6.5, 1.0, 4.5);
		use(owner, goat);
		helper.onEachTick(() -> {
			if (helper.getTick() == 60) {
				helper.assertTrue(lost(creeper) == 0.0F, "It fights although it stays");
				use(owner, goat);
			} else if (lost(creeper) > 0.0F) {
				helper.assertTrue(helper.getTick() <= 110, "It took " + (helper.getTick() - 60) + " ticks");
				finish(helper, owner);
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void doesNotRunAwayFromAttackers(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		Mob husk = dummy(helper, EntityTypes.HUSK, 6.5, 1.0, 6.5);
		helper.runAfterDelay(5, () -> hitsGoat(owner, goat, husk));
		helper.onEachTick(() -> helper.assertFalse(goat.isPanicking(), "It panics"));
		whenRammed(helper, husk, 1, damage -> finish(helper, owner));
	}

	// The rest

	@GameTest
	public void itsDeathIsToldToTheOwner(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 3.5, 1.5, ItemStack.EMPTY);
		Goat goat = tameGoat(helper, owner, 3.5, 3.5);
		Goat wild = wildGoat(helper, 5.5, 3.5);
		Mob husk = dummy(helper, EntityTypes.HUSK, 1.5, 1.0, 5.5);
		owner.messages.clear();
		wild.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(husk), 100.0F);
		helper.assertTrue(wild.isDeadOrDying() && owner.messages.isEmpty(), "The death of a wild goat is told: " + owner.messages);
		goat.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(husk), 100.0F);
		helper.assertTrue(goat.isDeadOrDying() && owner.messages.equals(List.of("Goat was slain by Husk")), "The owner heard " + owner.messages);
		finish(helper, owner);
	}

	@GameTest(maxTicks = 200)
	public void wildGoatsLeaveMonstersAlone(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder player = player(helper, 1.5, 1.5, ItemStack.EMPTY);
		Goat goat = wildGoat(helper, 2.5, 3.5);
		Mob husk = dummy(helper, EntityTypes.HUSK, 5.5, 1.0, 5.5);
		husk.setTarget(player);
		helper.onEachTick(() -> helper.assertTrue(lost(husk) == 0.0F, "A wild goat helps"));
		helper.runAfterDelay(150, () -> {
			int cooldown = goat.getBrain().getMemory(MemoryModuleType.RAM_COOLDOWN_TICKS).orElse(0);
			helper.assertTrue(cooldown > 5800 && cooldown < 5900, "Its next ram is in " + cooldown + " ticks");
			finish(helper, player);
		});
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 600)
	public void wildGoatsStillRamAsInTheGame(GameTestHelper helper) {
		longRoom(helper);
		Goat goat = wildGoat(helper, 4.5, 5.5);
		Mob pig = dummy(helper, EntityTypes.PIG, 11.5, 1.0, 5.5);
		// When it misses, it would only try again after half a minute or more.
		helper.onEachTick(() -> {
			if (lost(pig) == 0.0F) {
				goat.getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS);
			}
		});
		whenRammed(helper, pig, 30, damage -> {
			System.out.println("GOATS measured: a wild goat threw a pig " + (helper.relativeVec(pig.position()).x - 11.5) + " blocks");
			helper.assertTrue(damage == 2.0F, "The pig lost " + damage);
			int cooldown = goat.getBrain().getMemory(MemoryModuleType.RAM_COOLDOWN_TICKS).orElse(0);
			helper.assertTrue(cooldown > 500, "Its next ram is in " + cooldown + " ticks");
			finish(helper);
		});
	}

	@GameTest(maxTicks = 100)
	public void aGoatThatIsAboutToRamCalmsDown(GameTestHelper helper) {
		ground(helper, 8, 8);
		Herder owner = player(helper, 5.5, 5.5, ItemStack.EMPTY);
		Goat goat = wildGoat(helper, 1.5, 1.5);
		goat.getBrain().setMemory(MemoryModuleType.RAM_TARGET, owner.position());
		goat.getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS);
		tame(goat, owner);
		helper.onEachTick(() -> helper.assertTrue(lost(owner) == 0.0F, "It rams its new owner"));
		helper.runAfterDelay(80, () -> finish(helper, owner));
	}

	// PROBE: copies for one build

	private static boolean probeOld;

	private static void asBefore(GameTestHelper helper, Consumer<GameTestHelper> test) {
		probeOld = true;

		try {
			test.accept(helper);
		} finally {
			probeOld = false;
		}
	}

	@GameTest(maxTicks = 200)
	public void copy0RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy1RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy2RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy3RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy4RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy5RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy6RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy7RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy8RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy9RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy10RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy11RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy12RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy13RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy14RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy15RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy16RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy17RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy18RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy19RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy20RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy21RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy22RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy23RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy24RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy25RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy26RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy27RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy28RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy29RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy30RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy31RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy32RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy33RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy34RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy35RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy36RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy37RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy38RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy39RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy40RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy41RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy42RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy43RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy44RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy45RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy46RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy47RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		ramsMonstersInBoatsThatHitTheOwner(helper);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before0RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before1RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before2RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before3RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before4RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before5RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before6RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before7RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before8RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before9RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before10RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 200, required = false)
	public void before11RamsMonstersInBoatsThatHitTheOwner(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsThatHitTheOwner);
	}

	@GameTest(maxTicks = 1000)
	public void copy0KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy1KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy2KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy3KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy4KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy5KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy6KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy7KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy8KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000)
	public void copy9KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		keepsOutOfTheBoatOfItsEnemy(helper);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before0KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before1KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before2KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before3KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before4KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(maxTicks = 1000, required = false)
	public void before5KeepsOutOfTheBoatOfItsEnemy(GameTestHelper helper) {
		asBefore(helper, this::keepsOutOfTheBoatOfItsEnemy);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy0RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy1RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy2RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy3RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy4RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy5RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy6RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy7RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy8RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void copy9RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		ramsMonstersInBoatsOnTheWater(helper);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before0RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before1RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before2RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before3RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before4RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 300, required = false)
	public void before5RamsMonstersInBoatsOnTheWater(GameTestHelper helper) {
		asBefore(helper, this::ramsMonstersInBoatsOnTheWater);
	}

	@GameTest(maxTicks = 300)
	public void copy0GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy1GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy2GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy3GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy4GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy5GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy6GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy7GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy8GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300)
	public void copy9GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		getsIntoBoatsOnlyWithoutAnEnemy(helper);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before0GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before1GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before2GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before3GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before4GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 300, required = false)
	public void before5GetsIntoBoatsOnlyWithoutAnEnemy(GameTestHelper helper) {
		asBefore(helper, this::getsIntoBoatsOnlyWithoutAnEnemy);
	}

	@GameTest(maxTicks = 200)
	public void copy0SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy1SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy2SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy3SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy4SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy5SparesMonstersInBoats(GameTestHelper helper) {
		sparesMonstersInBoats(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy0SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy1SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy2SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy3SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy4SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}

	@GameTest(maxTicks = 200)
	public void copy5SparesMonstersInMinecarts(GameTestHelper helper) {
		sparesMonstersInMinecarts(helper);
	}
}
