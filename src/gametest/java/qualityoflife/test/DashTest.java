package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.elemental.Elementals;
import qualityoflife.katana.Bleeding;
import qualityoflife.katana.Dash;
import qualityoflife.katana.DashMessage;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.Shrooms;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.GuardTest.heard;
import static qualityoflife.test.KatanaTest.PROTECTED;
import static qualityoflife.test.KatanaTest.click;
import static qualityoflife.test.KatanaTest.enchanted;
import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.heal;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.keepGoing;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.lost;
import static qualityoflife.test.KatanaTest.measured;
import static qualityoflife.test.KatanaTest.target;

/** What the Dash Katana does: how far it goes, what stops it, whom it cuts, what it costs, and that nothing hurts on the way. */
public class DashTest {
	static final String LONG_ROOM = "quality_of_life_test:long_room";
	private static final int LENGTH = 30;
	private static final int WIDTH = 11;
	/** Where everybody starts, looking to the east. */
	private static final double X = 2.5;
	private static final double Z = 5.5;

	/** Does what the client of somebody does who dashes. */
	static final class Client {
		private final ServerPlayer player;
		private DashWay way;
		private Vec3 start;

		Client(ServerPlayer player) {
			this.player = player;
		}

		boolean press() {
			if (this.way != null) {
				return false;
			}

			this.start = this.player.position();
			say(DashMessage.Kind.CROSSES);
			this.way = this.player.getAttached(Dash.WAY);
			return this.way != null;
		}

		void tick() {
			if (this.way == null) {
				return;
			}

			if (!this.way.isRushing()) {
				if (!this.way.cross()) {
					return;
				}

				say(DashMessage.Kind.RUSHES);
			}

			this.way.move(this.player);

			if (this.way.isOver()) {
				this.way = null;
				say(DashMessage.Kind.ARRIVES);
			}
		}

		private void say(DashMessage.Kind kind) {
			Dash.hear(this.player, new DashMessage(kind, 0, this.player.getYRot()));
		}

		/** All of it before anything else happens. Returns how far they got. */
		private Vec3 dashNow(GameTestHelper helper) {
			helper.assertTrue(press(), "They don't dash");

			while (this.way != null) {
				tick();
			}

			return this.player.position().subtract(this.start);
		}
	}

	static ItemStack dashKatana() {
		return new ItemStack(Katanas.DASH_KATANA);
	}

	static void floor(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, LENGTH - 1, 0, WIDTH - 1).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
	}

	private static Fighter dasher(GameTestHelper helper) {
		return fighter(helper, X, Z, dashKatana(), dashKatana());
	}

	/** As if they had never dashed. */
	private static void rest(GameTestHelper helper, Fighter player) {
		player.removeAttached(Dash.RESTS);
		player.removeAttached(Dash.IN_THE_AIR);
		player.getFoodData().setFoodLevel(20);
		player.snapTo(helper.absoluteVec(new Vec3(X, 1.0, Z)), -90.0F, 0.0F);
		player.setOnGround(true);
	}

	private static Mob husk(GameTestHelper helper, double x, double z) {
		return target(helper, EntityTypes.HUSK, x, z);
	}

	private static int wear(ServerPlayer player, InteractionHand hand) {
		return player.getItemInHand(hand).getDamageValue();
	}

	private static boolean bleeds(LivingEntity entity) {
		return entity.hasEffect(Bleeding.EFFECT);
	}

	// The item

	@GameTest
	public void likeTheSlashKatana(GameTestHelper helper) {
		ItemStack dash = dashKatana();
		dash.getComponents().keySet().stream().filter(type -> type != DataComponents.ITEM_NAME && type != DataComponents.ITEM_MODEL)
				.forEach(type -> helper.assertTrue(dash.get(type).equals(katana().get(type)), type + " is " + dash.get(type)));
		Set<String> tags = dash.typeHolder().tags().map(tag -> tag.location().toString()).collect(Collectors.toCollection(TreeSet::new));
		helper.assertTrue(tags.equals(katana().typeHolder().tags().map(tag -> tag.location().toString()).collect(Collectors.toSet())) && tags.contains("quality_of_life:katanas"), "It is in " + tags);
		helper.assertTrue(dash.isValidRepairItem(new ItemStack(Katanas.PUREST_IRON_INGOT)), "Purest iron doesn't repair it");
		ItemStack ingot = new ItemStack(Katanas.PUREST_IRON_INGOT);
		ItemStack none = ItemStack.EMPTY;

		for (int column = 0; column < 3; column++) {
			ItemStack[] grid = {none, none, none, none, none, none, none, none, none};
			grid[column] = ingot;
			grid[column + 3] = ingot;
			grid[column + 6] = new ItemStack(Elementals.GRAZE_ROD);
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).is(Katanas.DASH_KATANA), "A graze rod makes " + CoffeeTest.craft(helper, 3, 3, grid));
			grid[column + 6] = new ItemStack(Elementals.WAVE_ROD);
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).is(Katanas.KATANA), "A wave rod makes " + CoffeeTest.craft(helper, 3, 3, grid));
		}

		for (Item item : List.of(Katanas.PUREST_IRON_INGOT, Elementals.GRAZE_ROD, Elementals.WAVE_ROD)) {
			Fighter player = fighter(helper, 1.5, 1.5, none, none);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();
			boolean knows = player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id("dash_katana")));
			leave(player);
			helper.assertTrue(knows == (item != Elementals.WAVE_ROD), "With " + item + " they know it: " + knows);
		}

		helper.succeed();
	}

	/** Whoever takes two Dash Katanas out of a block and dashes at once doesn't throw anybody back, and has to rest from both. */
	@GameTest(structure = LONG_ROOM, maxTicks = 40)
	public void outOfABlock(GameTestHelper helper) {
		floor(helper);
		Fighter player = fighter(helper, X, Z, katana(), katana());
		GuardTest.guard(player);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			player.setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
			player.setItemInHand(InteractionHand.OFF_HAND, dashKatana());
			helper.assertTrue(Dash.start(player) && !player.hasAttached(Guard.CROSSED) && !Guard.isOn(player), "They do both");
			helper.assertTrue(player.getAttachedOrElse(Guard.RESTS, 0) == Guard.REST, "They don't rest from the block");
			player.removeAttached(Guard.RESTS);
			player.setItemInHand(InteractionHand.MAIN_HAND, katana());
			player.setItemInHand(InteractionHand.OFF_HAND, katana());
			helper.assertFalse(Guard.start(player), "They block in the middle of a dash");
			leave(player);
		}).thenSucceed();
	}

	// The way

	private static void box(GameTestHelper helper, int fromX, int fromY, int fromZ, int toX, int toY, int toZ, BlockState state) {
		BlockPos.betweenClosed(fromX, fromY, fromZ, toX, toY, toZ).forEach(pos -> helper.getLevel().setBlock(helper.absolutePos(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
	}

	/** An obstacle, and where somebody ends up who dashes at it: how far, and how much higher or lower. */
	private record Obstacle(String name, double least, double most, double height, Consumer<GameTestHelper> builder) {
		private Obstacle(String name, double distance, double height, Consumer<GameTestHelper> builder) {
			this(name, distance - 0.01, distance + 0.01, height, builder);
		}
	}

	private static BlockState stairs(Direction direction) {
		return Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, direction);
	}

	@GameTest(structure = LONG_ROOM)
	public void whatIsInTheWay(GameTestHelper helper) {
		BlockState stone = Blocks.STONE.defaultBlockState();
		BlockState air = Blocks.AIR.defaultBlockState();
		// The wall begins at 6, and half of a player is in front of it.
		double stopped = 6.0 - 0.3 - X;
		List<Obstacle> obstacles = List.of(
				new Obstacle("nothing", DashWay.LENGTH, 0.0, all -> {
				}),
				new Obstacle("a wall", stopped, 0.0, all -> box(all, 6, 1, 0, 6, 3, 10, stone)),
				new Obstacle("a wall with a gap of one block", stopped, 0.0, all -> {
					box(all, 6, 1, 0, 6, 5, 10, stone);
					box(all, 6, 1, 5, 6, 1, 5, air);
				}),
				new Obstacle("a low ceiling", stopped, 0.0, all -> box(all, 6, 2, 0, 9, 2, 10, stone)),
				new Obstacle("a wall with a door frame", DashWay.LENGTH, 0.0, all -> {
					box(all, 6, 1, 0, 6, 5, 10, stone);
					box(all, 6, 1, 5, 6, 2, 5, air);
				}),
				new Obstacle("two blocks", stopped, 0.0, all -> box(all, 6, 1, 0, 6, 2, 10, stone)),
				new Obstacle("one block", DashWay.LENGTH, 0.0, all -> box(all, 6, 1, 0, 6, 1, 10, stone)),
				new Obstacle("one block under a ceiling", stopped, 0.0, all -> {
					box(all, 6, 1, 0, 6, 1, 10, stone);
					box(all, 3, 3, 0, 12, 3, 10, stone);
				}),
				new Obstacle("a slab", DashWay.LENGTH, 0.5, all -> box(all, 6, 1, 0, 12, 1, 10, Blocks.STONE_SLAB.defaultBlockState())),
				new Obstacle("snow", DashWay.LENGTH, 0.25, all -> box(all, 6, 1, 0, 12, 1, 10, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3))),
				new Obstacle("a closed door", 3.0, 4.2, 0.0, all -> door(all, false)),
				new Obstacle("an open door", DashWay.LENGTH, 0.0, all -> door(all, true)),
				new Obstacle("a fence", 6.375 - 0.3 - X, 0.0, all -> box(all, 6, 1, 0, 6, 1, 10, fence())),
				new Obstacle("a glass pane", 3.2, 3.8, 0.0, all -> {
					box(all, 6, 1, 0, 6, 3, 10, stone);
					box(all, 6, 1, 5, 6, 2, 5, Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true));
				}),
				new Obstacle("stairs up", DashWay.LENGTH, 4.0, all -> {
					for (int i = 0; i < 4; i++) {
						box(all, 5 + i, 1 + i, 0, 29, 1 + i, 10, stone);
						box(all, 5 + i, 1 + i, 0, 5 + i, 1 + i, 10, stairs(Direction.EAST));
					}
				}),
				new Obstacle("stairs down", DashWay.LENGTH, -3.0, all -> {
					box(all, 0, 1, 0, 4, 3, 10, stone);

					for (int i = 0; i < 3; i++) {
						box(all, 5 + i, 1, 0, 5 + i, 3 - i, 10, stone);
						box(all, 5 + i, 3 - i, 0, 5 + i, 3 - i, 10, stairs(Direction.WEST));
					}
				}),
				new Obstacle("steps down", DashWay.LENGTH, -3.0, all -> {
					box(all, 0, 1, 0, 4, 3, 10, stone);
					box(all, 5, 1, 0, 5, 2, 10, stone);
					box(all, 6, 1, 0, 6, 1, 10, stone);
				}),
				new Obstacle("a hole of one block", DashWay.LENGTH, 0.0, all -> box(all, 6, 0, 0, 6, 0, 10, air)),
				new Obstacle("an abyss", DashWay.LENGTH, 0.0, all -> {
					box(all, 0, 1, 0, 4, 3, 10, stone);
				}),
				new Obstacle("ice", DashWay.LENGTH, 0.0, all -> box(all, 0, 0, 0, 20, 0, 10, Blocks.BLUE_ICE.defaultBlockState())),
				new Obstacle("slime", DashWay.LENGTH, 0.0, all -> box(all, 0, 0, 0, 20, 0, 10, Blocks.SLIME_BLOCK.defaultBlockState())),
				new Obstacle("soul sand", DashWay.LENGTH, -0.125, all -> box(all, 4, 0, 0, 20, 0, 10, Blocks.SOUL_SAND.defaultBlockState())),
				new Obstacle("honey", DashWay.LENGTH, -0.0625, all -> box(all, 4, 0, 0, 20, 0, 10, Blocks.HONEY_BLOCK.defaultBlockState())),
				new Obstacle("berry bushes", DashWay.LENGTH, 0.0, all -> box(all, 4, 1, 0, 20, 1, 10, Blocks.SWEET_BERRY_BUSH.defaultBlockState())),
				new Obstacle("powder snow", DashWay.LENGTH, 0.0, all -> box(all, 4, 1, 0, 20, 2, 10, Blocks.POWDER_SNOW.defaultBlockState())),
				new Obstacle("fire", DashWay.LENGTH, 0.0, all -> box(all, 4, 1, 0, 8, 1, 10, Blocks.FIRE.defaultBlockState())),
				new Obstacle("a cobweb", stopped, stopped + 0.4, 0.0, all -> box(all, 6, 1, 0, 6, 3, 10, Blocks.COBWEB.defaultBlockState())),
				new Obstacle("roots", stopped, stopped + 0.4, 0.0, all -> box(all, 6, 1, 0, 6, 1, 10, Mushrooms.THORNY_ROOTS.defaultBlockState())));
		Fighter player = dasher(helper);
		Client client = new Client(player);
		Map<String, String> ends = new TreeMap<>();
		List<String> wrong = new ArrayList<>();

		for (Obstacle obstacle : obstacles) {
			box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, air);
			floor(helper);
			obstacle.builder.accept(helper);
			rest(helper, player);

			if (obstacle.height < -0.5 || obstacle.name.equals("an abyss")) {
				player.snapTo(helper.absoluteVec(new Vec3(X, 4.0, Z)), -90.0F, 0.0F);
			}

			Vec3 way = client.dashNow(helper);
			ends.put(obstacle.name, "%.2f blocks far and %.2f up".formatted(way.horizontalDistance(), way.y));

			if (way.horizontalDistance() < obstacle.least || way.horizontalDistance() > obstacle.most || Math.abs(way.y - obstacle.height) > 0.02 || !isFree(player) || Math.abs(way.z) > 0.01) {
				wrong.add(obstacle.name + ": " + way);
			}

			helper.assertTrue(player.isAlive() && lost(player) == 0.0F && !player.isOnFire(), obstacle.name + " hurt them");
		}

		box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, air);
		measured("dashing ends like this: " + ends);
		leave(player);
		helper.assertTrue(wrong.isEmpty(), "Wrong: " + wrong);
		helper.succeed();
	}

	/** A jump doesn't help them over a fence. They climb a little less than from the ground, also where there is nothing below them. */
	@GameTest(structure = LONG_ROOM)
	public void outOfAJump(GameTestHelper helper) {
		BlockState stone = Blocks.STONE.defaultBlockState();
		BlockState wall = Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.NORTH, WallSide.LOW).setValue(WallBlock.SOUTH, WallSide.LOW);
		double stopped = 6.0 - 0.3 - X;
		List<Obstacle> obstacles = List.of(
				new Obstacle("nothing", DashWay.LENGTH, 0.0, all -> {
				}),
				new Obstacle("a fence", stopped + 0.375, 0.0, all -> box(all, 6, 1, 0, 6, 1, 10, fence())),
				new Obstacle("a cobblestone wall", stopped + 0.25, 0.0, all -> box(all, 6, 1, 0, 6, 1, 10, wall)),
				new Obstacle("two blocks", stopped, 0.0, all -> box(all, 6, 1, 0, 6, 2, 10, stone)),
				new Obstacle("one block", DashWay.LENGTH, 1.0, all -> box(all, 6, 1, 0, 29, 1, 10, stone)),
				new Obstacle("one block behind a gap", DashWay.LENGTH, 1.0, all -> {
					box(all, 0, 0, 0, 5, 0, 10, Blocks.AIR.defaultBlockState());
					box(all, 6, 1, 0, 29, 1, 10, stone);
				}),
				new Obstacle("a fence behind a gap", stopped + 0.375, 0.0, all -> {
					box(all, 0, 0, 0, 5, 0, 10, Blocks.AIR.defaultBlockState());
					box(all, 6, 1, 0, 6, 1, 10, fence());
				}),
				new Obstacle("stairs up", DashWay.LENGTH, 4.0, all -> {
					for (int i = 0; i < 4; i++) {
						box(all, 5 + i, 1 + i, 0, 29, 1 + i, 10, stone);
						box(all, 5 + i, 1 + i, 0, 5 + i, 1 + i, 10, stairs(Direction.EAST));
					}
				}));
		Fighter player = dasher(helper);
		Client client = new Client(player);
		Map<String, String> ends = new TreeMap<>();
		List<String> wrong = new ArrayList<>();

		for (Obstacle obstacle : obstacles) {
			box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, Blocks.AIR.defaultBlockState());
			floor(helper);
			obstacle.builder.accept(helper);

			// As high as they are in each tick of a jump.
			for (double height : new double[] {0.42, 0.75, 1.0, 1.17, 1.25}) {
				rest(helper, player);
				player.snapTo(helper.absoluteVec(new Vec3(X, 1.0 + height, Z)), -90.0F, 0.0F);
				player.setOnGround(false);
				Vec3 way = client.dashNow(helper);
				// Nobody climbs anything if they are above it already.
				double end = obstacle.height == 0.0 ? height : Math.max(height > 1.0 && obstacle.name.startsWith("one block") ? height : 0.0, obstacle.height);
				ends.merge(obstacle.name, "%.2f far and %.2f high".formatted(way.horizontalDistance(), height + way.y), (first, second) -> first.equals(second) ? first : first + ", " + second);

				if (way.horizontalDistance() < obstacle.least || way.horizontalDistance() > obstacle.most || Math.abs(height + way.y - end) > 0.02 || !isFree(player)) {
					wrong.add(obstacle.name + " from " + height + " above the ground: " + way);
				}
			}
		}

		box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, Blocks.AIR.defaultBlockState());
		measured("out of a jump dashing ends like this: " + ends);
		leave(player);
		helper.assertTrue(wrong.isEmpty(), "Wrong: " + wrong);
		helper.succeed();
	}

	/** Somebody who climbs out of a jump can be a hair lower than the top of the block, because the game rounds the height of a step. */
	private static boolean isFree(Fighter player) {
		return player.level().noCollision(player, player.getBoundingBox().deflate(1.0E-6));
	}

	private static BlockState fence() {
		return Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.NORTH, true).setValue(FenceBlock.SOUTH, true);
	}

	private static void door(GameTestHelper helper, boolean isOpen) {
		box(helper, 6, 1, 0, 6, 5, 10, Blocks.STONE.defaultBlockState());

		for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
			int y = half == DoubleBlockHalf.LOWER ? 1 : 2;
			box(helper, 6, y, 5, 6, y, 5, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, half).setValue(DoorBlock.OPEN, isOpen));
		}
	}

	/** In all directions, into corners and along walls. Nobody gets inside or behind anything. */
	@GameTest(structure = LONG_ROOM)
	public void corners(GameTestHelper helper) {
		floor(helper);
		// A room from 1 to 8 with a pillar in it, and nothing between its walls.
		box(helper, 0, 1, 1, 9, 4, 10, Blocks.STONE.defaultBlockState());
		box(helper, 1, 1, 2, 8, 4, 9, Blocks.AIR.defaultBlockState());
		box(helper, 6, 1, 4, 6, 4, 4, Blocks.STONE.defaultBlockState());
		Fighter player = dasher(helper);
		Client client = new Client(player);
		double least = 100.0;
		double most = 0.0;

		for (int angle = -180; angle < 180; angle += 3) {
			rest(helper, player);
			player.snapTo(helper.absoluteVec(new Vec3(4.5, 1.0, 5.5)), angle, angle % 2 == 0 ? -80.0F : 60.0F);
			double way = client.dashNow(helper).horizontalDistance();
			Vec3 end = helper.relativeVec(player.position());
			least = Math.min(least, way);
			most = Math.max(most, way);
			helper.assertTrue(isFree(player) && end.x >= 1.3 - 1.0E-5 && end.x <= 8.7 + 1.0E-5 && end.z >= 2.3 - 1.0E-5 && end.z <= 9.7 + 1.0E-5 && Math.abs(end.y - 1.0) < 1.0E-5, "With " + angle + " degrees they end at " + end);
		}

		measured("in a room of 8 by 8 blocks a dash ends after %.1f to %.1f blocks".formatted(least, most));
		box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, Blocks.AIR.defaultBlockState());
		leave(player);
		helper.succeed();
	}

	/** Where nobody knows what is there, they don't go. */
	@GameTest
	public void unloadedLand(GameTestHelper helper) {
		Fighter player = dasher(helper);
		// The game loads the chunk in which they are, but not the next one.
		player.snapTo(16.0 * Math.floor(player.getX() / 16.0) + 50000.0 + 13.5, 100.0, player.getZ(), -90.0F, 0.0F);
		double way = new Client(player).dashNow(helper).horizontalDistance();
		leave(player);
		helper.assertTrue(way > 2.0 && way <= 2.5, "They get " + way + " blocks far");
		helper.succeed();
	}

	/** Half as far, if they stand in it. Lava burns them as always as soon as it is over. */
	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void throughWaterAndLava(GameTestHelper helper) {
		floor(helper);
		box(helper, 0, 1, 1, 20, 1, 1, Blocks.STONE.defaultBlockState());
		box(helper, 0, 1, 5, 20, 1, 5, Blocks.STONE.defaultBlockState());
		box(helper, 0, 1, 9, 20, 1, 9, Blocks.STONE.defaultBlockState());
		box(helper, 0, 1, 2, 20, 1, 4, Blocks.WATER.defaultBlockState());
		box(helper, 0, 1, 6, 20, 1, 8, Blocks.LAVA.defaultBlockState());
		Fighter swimmer = fighter(helper, X, 3.5, dashKatana(), dashKatana());
		Fighter burning = fighter(helper, X, 7.5, dashKatana(), dashKatana());
		burning.setPermanentlyInvulnerable(true);
		Client first = new Client(swimmer);
		Client second = new Client(burning);
		float[] health = {0.0F};
		helper.onEachTick(() -> {
			first.tick();
			second.tick();
		});
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			helper.assertTrue(swimmer.isInWater() && burning.isInLava(), "They are not in it");
			burning.setPermanentlyInvulnerable(false);
			burning.clearFire();
			heal(burning);
			helper.assertTrue(first.press() && second.press(), "They don't dash");
		}).thenIdle(DashWay.TICKS).thenExecute(() -> {
			double inWater = swimmer.position().subtract(first.start).horizontalDistance();
			double inLava = burning.position().subtract(second.start).horizontalDistance();
			measured("in water a dash is %.1f blocks long, and in lava %.1f".formatted(inWater, inLava));
			helper.assertTrue(Math.abs(inWater - 3.5) < 0.3 && Math.abs(inLava - 3.5) < 0.3, "In water it is " + inWater + " and in lava " + inLava);
			helper.assertTrue(lost(burning) == 0.0F && !burning.isOnFire(), "They burn on the way");
		}).thenIdle(Dash.SAFE + 2).thenExecute(() -> {
			helper.assertTrue(lost(burning) > 0.0F && burning.isOnFire(), "The lava doesn't burn them afterwards");
			box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, Blocks.AIR.defaultBlockState());
			leave(swimmer, burning);
		}).thenSucceed();
	}

	/** Only once until they have been on the ground, also if the katanas have rested. */
	@GameTest(structure = LONG_ROOM, maxTicks = 40)
	public void onceInTheAir(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Client client = new Client(player);
		player.snapTo(helper.absoluteVec(new Vec3(X, 4.0, Z)), -90.0F, 0.0F);
		player.setOnGround(false);
		Vec3 way = client.dashNow(helper);
		measured("in the air a dash is %.2f blocks long and goes %.2f up".formatted(way.horizontalDistance(), way.y));
		helper.assertTrue(Math.abs(way.horizontalDistance() - DashWay.LENGTH) < 0.01 && way.y == 0.0, "It goes " + way);
		heard(player);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			player.removeAttached(Dash.RESTS);
			heard(player);
			helper.assertFalse(client.press(), "They dash again in the air");
			helper.assertTrue(heard(player).equals(List.of("in_the_air")), "They don't read why");
			player.setOnGround(true);
		}).thenIdle(2).thenExecute(() -> {
			helper.assertTrue(client.press(), "They can't dash again on the ground");
			leave(player);
		}).thenSucceed();
	}

	/** What they fell before counts, and the way itself doesn't. */
	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void falling(GameTestHelper helper) {
		floor(helper);
		Fighter landing = dasher(helper);
		Fighter flying = fighter(helper, X, 2.5, dashKatana(), dashKatana());
		landing.fallDistance = 10.0;
		flying.fallDistance = 10.0;
		landing.setOnGround(false);
		helper.assertTrue(Dash.start(landing), "They don't dash");
		landing.causeFallDamage(10.0, 1.0F, helper.getLevel().damageSources().fall());
		helper.assertTrue(lost(landing) == 0.0F, "Landing in the middle of it costs " + lost(landing));
		flying.snapTo(helper.absoluteVec(new Vec3(X, 4.0, 2.5)), -90.0F, 0.0F);
		flying.setOnGround(false);
		new Client(flying).dashNow(helper);
		helper.assertTrue(flying.fallDistance == 10.0, "After the dash they have fallen for " + flying.fallDistance);
		helper.startSequence().thenIdle(Dash.SAFE + 2).thenExecute(() -> {
			flying.causeFallDamage(flying.fallDistance, 1.0F, helper.getLevel().damageSources().fall());
			helper.assertTrue(lost(flying) == 7.0F, "Landing afterwards costs " + lost(flying));
			leave(landing, flying);
		}).thenSucceed();
	}

	// Whom it cuts

	@GameTest(structure = LONG_ROOM, maxTicks = 120)
	public void fiveInARow(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Mob behind = husk(helper, X - 1.0, Z);
		// In another order than on the way.
		double[] places = {7.6, 3.6, 4.6, 8.6, 5.6, 6.6, 9.4};
		List<Mob> row = Arrays.stream(places).sorted().mapToObj(x -> husk(helper, x, Z)).toList();
		Mob beside = husk(helper, 5.0, Z + 1.05);
		Mob away = husk(helper, 5.0, Z - 1.25);
		beside.discard();
		Client client = new Client(player);
		helper.onEachTick(client::tick);
		helper.startSequence().thenIdle(3).thenExecute(client::press).thenIdle(DashWay.TICKS + 1).thenExecute(() -> {
			double way = player.position().subtract(client.start).horizontalDistance();
			helper.assertTrue(Math.abs(way - DashWay.LENGTH) < 0.01, "The husks stop them after " + way);

			for (int i = 0; i < row.size(); i++) {
				helper.assertTrue(lost(row.get(i)) == (i < Dash.MOST_VICTIMS ? Dash.DAMAGE : 0.0F) && bleeds(row.get(i)) == i < Dash.MOST_VICTIMS, "Husk " + i + " lost " + lost(row.get(i)));
			}

			helper.assertTrue(lost(behind) == 0.0F && lost(away) == 0.0F, "Somebody else lost something");
			helper.assertTrue(wear(player, InteractionHand.MAIN_HAND) == 7 && wear(player, InteractionHand.OFF_HAND) == 7, "They wore out by " + wear(player, InteractionHand.MAIN_HAND) + " and " + wear(player, InteractionHand.OFF_HAND));
			helper.assertTrue(player.getFoodData().getFoodLevel() == 19, "They have " + player.getFoodData().getFoodLevel() + " food");
			helper.assertTrue(row.stream().allMatch(husk -> husk.getDeltaMovement().horizontalDistance() < 0.05), "They are pushed");
		}).thenIdle(Bleeding.TICKS + 2).thenExecute(() -> {
			double all = row.stream().mapToDouble(KatanaTest::lost).sum();
			measured("one dash through seven husks takes %.0f health, %.0f from each of the first five".formatted(all, lost(row.getFirst())));
			helper.assertTrue(all == 50.0 && lost(row.getFirst()) == 10.0F && !bleeds(row.getFirst()), "They lost " + all);
			leave(player);
		}).thenSucceed();
	}

	/** Their body and half a block to each side of it. Somebody behind a pane is safe. */
	@GameTest(structure = LONG_ROOM, maxTicks = 40)
	public void howWide(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Map<Double, Mob> husks = new TreeMap<>();
		double x = 3.5;

		for (double side : new double[] {0.9, -1.0, 1.05, -1.15, 1.3}) {
			husks.put(side, husk(helper, x, Z + side));
			x += 1.0;
		}

		new Client(player).dashNow(helper);
		husks.forEach((side, husk) -> helper.assertTrue(lost(husk) == (Math.abs(side) < 1.1 ? Dash.DAMAGE : 0.0F), side + " blocks beside the way a husk loses " + lost(husk)));
		husks.values().forEach(Entity::discard);
		rest(helper, player);
		box(helper, 2, 1, 6, 12, 2, 6, Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true));
		player.snapTo(helper.absoluteVec(new Vec3(X, 1.0, 6.1)), -90.0F, 0.0F);
		Mob behind = husk(helper, 5.5, 6.9);
		new Client(player).dashNow(helper);
		helper.assertTrue(lost(behind) == 0.0F, "The blades cut through a pane");
		leave(player);
		helper.succeed();
	}

	/** Who is no enemy doesn't notice anything, and stays calm. */
	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void whoIsSpared(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Fighter creative = fighter(helper, 4.0, Z, ItemStack.EMPTY, ItemStack.EMPTY);
		creative.setGameMode(GameType.CREATIVE);
		Fighter peaceful = fighter(helper, 4.0, Z, ItemStack.EMPTY, ItemStack.EMPTY);
		player.fights = false;
		Wolf wolf = target(helper, EntityTypes.WOLF, 5.0, Z);
		wolf.tame(peaceful);
		Mob neutral = target(helper, EntityTypes.WOLF, 5.5, Z);
		Mob leashed = husk(helper, 6.0, Z);
		leashed.setLeashedTo(creative, true);
		Mob protectedHusk = husk(helper, 6.5, Z);
		protectedHusk.addTag(PROTECTED);
		List<LivingEntity> spared = new ArrayList<>(List.of(creative, peaceful, wolf, neutral, leashed, protectedHusk));

		for (EntityType<? extends Mob> type : List.of(EntityTypes.VILLAGER, EntityTypes.IRON_GOLEM, EntityTypes.COW, EntityTypes.SNOW_GOLEM, EntityTypes.BEE)) {
			spared.add(target(helper, type, 7.0, Z));
		}

		spared.add(helper.spawn(EntityTypes.ARMOR_STAND, new Vec3(7.5, 1.0, Z)));

		// Monsters, but they only attack those who have done something to them.
		for (EntityType<? extends Mob> type : List.of(EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.PIGLIN, EntityTypes.ENDERMAN)) {
			spared.add(target(helper, type, 8.0, Z));
		}

		List<Entity> seen = Dash.findPassed(player, player.position(), player.position().add(DashWay.LENGTH, 0.0, 0.0));
		helper.assertTrue(seen.equals(List.of(protectedHusk)), "Their client shows a cut at " + seen);
		player.messages(Packet.class);
		new Client(player).dashNow(helper);
		helper.assertTrue(cutsShownTo(player) == 0, "The server shows them a cut");

		for (LivingEntity entity : spared) {
			helper.assertTrue(lost(entity) == 0.0F && !bleeds(entity) && entity.getLastHurtByMob() == null && !(entity instanceof Mob mob && mob.getTarget() != null), entity + " lost " + lost(entity));
		}

		helper.assertTrue(wear(player, InteractionHand.MAIN_HAND) == Dash.WEAR, "They wore out the katanas");
		leave(player, creative, peaceful);
		helper.succeed();
	}

	/** Since the last time, and only those that the server showed them. */
	private static int cutsShownTo(Fighter player) {
		return (int) player.messages(ClientboundLevelParticlesPacket.class).stream().filter(packet -> packet.particle() == Dash.CROSS).count();
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void whoIsNotSpared(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Fighter other = fighter(helper, 4.0, Z, ItemStack.EMPTY, ItemStack.EMPTY);
		Mob angry = target(helper, EntityTypes.WOLF, 5.5, Z);
		angry.setTarget(player);
		Mob horse = target(helper, EntityTypes.ZOMBIE_HORSE, 7.0, Z);
		Mob rider = husk(helper, 7.0, Z);
		rider.startRiding(horse, true, false);
		Vec3 end = player.position().add(DashWay.LENGTH, 0.0, 0.0);
		helper.assertTrue(Set.copyOf(Dash.findPassed(player, player.position(), end)).equals(Set.of(rider)), "Their client shows the wrong cuts at once");
		player.messages(Packet.class);
		new Client(player).dashNow(helper);
		helper.assertTrue(cutsShownTo(player) == 2, "The server doesn't show them what their client didn't know");
		helper.assertTrue(lost(other) == Dash.DAMAGE && bleeds(other) && other.getLastHurtByMob() == player, "Another player lost " + lost(other));
		helper.assertTrue(lost(angry) == Dash.DAMAGE && bleeds(angry), "Somebody who attacks lost " + lost(angry));
		helper.assertTrue(lost(rider) == Dash.DAMAGE && bleeds(rider), "A rider lost " + lost(rider));
		helper.assertTrue(player.getLastHurtMob() != null, "Wolves don't help");
		measured("the horse below a husk lost " + lost(horse));
		List.of(angry, horse, rider).forEach(Entity::discard);
		leave(other);
		rest(helper, player);
		Mob zombified = target(helper, EntityTypes.ZOMBIFIED_PIGLIN, 4.5, Z);
		zombified.setTarget(player);
		Mob piglin = target(helper, EntityTypes.PIGLIN, 6.0, Z);
		piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, player);
		Mob enderman = target(helper, EntityTypes.ENDERMAN, 7.5, Z);
		enderman.setTarget(player);

		for (Mob mob : List.of(zombified, piglin, enderman)) {
			mob.setAggressive(true);
		}

		helper.assertTrue(Dash.findPassed(player, player.position(), end).equals(List.of(zombified, piglin, enderman)), "Their client doesn't see who is angry");
		new Client(player).dashNow(helper);

		for (Mob mob : List.of(zombified, piglin, enderman)) {
			helper.assertTrue(lost(mob) == Dash.DAMAGE && bleeds(mob), mob + " is angry and lost " + lost(mob));
		}

		helper.assertTrue(cutsShownTo(player) == 0, "They see a cut twice");
		leave(player);
		helper.succeed();
	}

	/** They lose as much as the others, and don't bleed. */
	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void bosses(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Client client = new Client(player);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.WITHER, EntityTypes.WARDEN, EntityTypes.ELDER_GUARDIAN, Shrooms.SHROOMLORD)) {
			Mob boss = target(helper, type, 6.0, Z);
			rest(helper, player);
			client.dashNow(helper);
			helper.assertTrue(lost(boss) > 0.0F && lost(boss) <= Dash.DAMAGE && !bleeds(boss), boss + " lost " + lost(boss) + " and bleeds: " + bleeds(boss));
			boss.discard();
		}

		EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		dragon.snapTo(helper.absoluteVec(new Vec3(6.0, 1.0, Z)));
		dragon.setNoAi(true);
		helper.getLevel().addFreshEntity(dragon);

		for (EnderDragonPart part : dragon.getSubEntities()) {
			part.setPos(helper.absoluteVec(new Vec3(6.0, 1.0, Z)));
		}

		rest(helper, player);
		client.dashNow(helper);
		float lost = lost(dragon);
		dragon.discard();
		measured("a dash takes " + lost + " health from a dragon");
		helper.assertTrue(lost > 0.0F && lost <= Dash.DAMAGE && !bleeds(dragon) && wear(player, InteractionHand.MAIN_HAND) >= Dash.WEAR, "The dragon lost " + lost);

		Slime slime = EntityTypes.SLIME.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		slime.setSize(4, true);
		slime.snapTo(helper.absoluteVec(new Vec3(6.0, 1.0, Z)));
		slime.setNoAi(true);
		helper.getLevel().addFreshEntity(slime);
		rest(helper, player);
		double way = client.dashNow(helper).horizontalDistance();
		helper.assertTrue(lost(slime) == Dash.DAMAGE && Math.abs(way - DashWay.LENGTH) < 0.01, "A big slime lost " + lost(slime) + " and stopped them after " + way);
		leave(player);
		helper.succeed();
	}

	// Enchantments

	/** What somebody loses by a dash through them. Nobody is there any more afterwards. */
	private static float lostTo(GameTestHelper helper, Fighter player, EntityType<? extends Mob> type, ResourceKey<Enchantment> enchantment, int level) {
		player.setItemInHand(InteractionHand.MAIN_HAND, enchanted(helper, dashKatana(), enchantment, level));
		rest(helper, player);
		Mob mob = target(helper, type, 5.0, Z);
		new Client(player).dashNow(helper);
		mob.discard();
		return lost(mob);
	}

	/** As much more as a hit of a sword does, and only those of the katana in the main hand. */
	@GameTest(structure = LONG_ROOM)
	public void enchantmentsForDamage(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		ItemStack strong = enchanted(helper, enchanted(helper, dashKatana(), Enchantments.SHARPNESS, 5), Enchantments.FIRE_ASPECT, 2);
		player.setItemInHand(InteractionHand.OFF_HAND, enchanted(helper, strong, Enchantments.KNOCKBACK, 2));
		List<Float> sharp = List.of(lostTo(helper, player, EntityTypes.HUSK, Enchantments.SHARPNESS, 1), lostTo(helper, player, EntityTypes.HUSK, Enchantments.SHARPNESS, 5));
		List<Float> smite = List.of(lostTo(helper, player, EntityTypes.HUSK, Enchantments.SMITE, 5), lostTo(helper, player, EntityTypes.SPIDER, Enchantments.SMITE, 5));
		List<Float> bane = List.of(lostTo(helper, player, EntityTypes.SPIDER, Enchantments.BANE_OF_ARTHROPODS, 5), lostTo(helper, player, EntityTypes.HUSK, Enchantments.BANE_OF_ARTHROPODS, 5));
		measured("a dash takes " + sharp + " with Sharpness I and V, " + smite + " of a husk and a spider with Smite V, and " + bane + " of a spider and a husk with Bane of Arthropods V");
		helper.assertTrue(sharp.equals(List.of(7.0F, 9.0F)) && smite.equals(List.of(18.5F, 6.0F)) && bane.equals(List.of(18.5F, 6.0F)), "It is something else");

		rest(helper, player);
		player.setItemInHand(InteractionHand.MAIN_HAND, enchanted(helper, dashKatana(), Enchantments.BANE_OF_ARTHROPODS, 1));
		Mob spider = target(helper, EntityTypes.SPIDER, 5.0, Z);
		spider.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		new Client(player).dashNow(helper);
		helper.assertTrue(spider.hasEffect(MobEffects.SLOWNESS) && !spider.isOnFire() && spider.getDeltaMovement().horizontalDistance() < 0.05, "The wrong katana counts");
		leave(player);
		helper.succeed();
	}

	/** They change a dash as they change a hit with the katana, whatever the player holds in the middle of it. */
	@GameTest(structure = LONG_ROOM)
	public void strengthAndWeakness(GameTestHelper helper) {
		floor(helper);
		Map<String, Float> lost = new LinkedHashMap<>();

		for (Holder<MobEffect> effect : List.of(MobEffects.STRENGTH, MobEffects.WEAKNESS)) {
			for (int level = 1; level <= 2; level++) {
				// For a moment after a dash nothing bad can happen to them, and that would be a potion too.
				Fighter player = dasher(helper);
				player.addEffect(new MobEffectInstance(effect, 1000, level - 1));
				String name = effect == MobEffects.STRENGTH ? "Strength " + level : "Weakness " + level;
				lost.put(name, lostTo(helper, player, EntityTypes.HUSK, Enchantments.UNBREAKING, 1));
				lost.put(name + " and Sharpness V", lostTo(helper, player, EntityTypes.HUSK, Enchantments.SHARPNESS, 5));
				player.setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
				player.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 5.0, AttributeModifier.Operation.ADD_VALUE));
				rest(helper, player);
				Mob husk = husk(helper, 5.0, Z);
				Client client = new Client(player);
				client.press();
				client.tick();
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_AXE));
				// As the game does it at the end of a tick.
				player.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 9.0, AttributeModifier.Operation.ADD_VALUE));

				while (client.way != null) {
					client.tick();
				}

				lost.put(name + " and an axe in the middle of it", lost(husk));
				helper.assertTrue(bleeds(husk) == lost(husk) > 0.0F, "With " + name + " they bleed: " + bleeds(husk));
				husk.discard();
				leave(player);
			}
		}

		measured("a dash takes " + lost);
		helper.assertTrue(List.copyOf(lost.values()).equals(List.of(9.0F, 12.0F, 9.0F, 12.0F, 15.0F, 12.0F, 2.0F, 5.0F, 2.0F, 0.0F, 3.0F, 0.0F)), "It takes " + lost);
		helper.succeed();
	}

	/** Whom a totem saves from the cut doesn't burn. */
	@GameTest(structure = LONG_ROOM)
	public void totems(GameTestHelper helper) {
		floor(helper);
		Fighter player = fighter(helper, X, Z, enchanted(helper, dashKatana(), Enchantments.FIRE_ASPECT, 2), dashKatana());
		Mob saved = husk(helper, 4.5, Z);
		Mob unused = husk(helper, 6.0, Z);
		saved.setHealth(3.0F);

		for (Mob husk : List.of(saved, unused)) {
			husk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
			husk.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		}

		new Client(player).dashNow(helper);
		helper.assertTrue(saved.isAlive() && saved.getMainHandItem().isEmpty() != saved.getOffhandItem().isEmpty() && !saved.isOnFire(), "The totem doesn't save them from the fire");
		helper.assertTrue(lost(unused) == Dash.DAMAGE && !unused.getMainHandItem().isEmpty() && unused.isOnFire(), "Somebody with a totem doesn't burn");
		leave(player);
		helper.succeed();
	}

	/** They burn and bleed at the same time. */
	@GameTest(structure = LONG_ROOM, maxTicks = 80)
	public void fireAspect(GameTestHelper helper) {
		floor(helper);
		Fighter player = fighter(helper, X, Z, enchanted(helper, dashKatana(), Enchantments.FIRE_ASPECT, 2), dashKatana());
		Mob husk = husk(helper, 5.0, Z);
		new Client(player).dashNow(helper);
		helper.assertTrue(lost(husk) == Dash.DAMAGE && husk.getRemainingFireTicks() > 140, "They burn for " + husk.getRemainingFireTicks() + " ticks");
		helper.startSequence().thenIdle(Bleeding.TICKS + 5).thenExecute(() -> {
			measured("with Fire Aspect II a husk loses " + lost(husk) + " in " + (Bleeding.TICKS + 5) + " ticks");
			helper.assertTrue(lost(husk) >= Dash.DAMAGE + 4 * Bleeding.DAMAGE + 1.0F && husk.isOnFire() && !bleeds(husk), "It lost " + lost(husk));
			leave(player);
		}).thenSucceed();
	}

	/** To both sides, out of the way. */
	@GameTest(structure = LONG_ROOM, maxTicks = 80)
	public void knockback(GameTestHelper helper) {
		floor(helper);
		Fighter player = fighter(helper, X, Z, enchanted(helper, dashKatana(), Enchantments.KNOCKBACK, 2), dashKatana());
		List<Mob> husks = List.of(husk(helper, 4.0, Z - 0.6), husk(helper, 5.3, Z), husk(helper, 6.6, Z), husk(helper, 7.9, Z + 0.6));
		husks.forEach(husk -> husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0));
		List<Vec3> before = husks.stream().map(Mob::position).toList();
		new Client(player).dashNow(helper);
		helper.startSequence().thenIdle(25).thenExecute(() -> {
			List<Vec3> ways = new ArrayList<>();

			for (int i = 0; i < husks.size(); i++) {
				Vec3 way = husks.get(i).position().subtract(before.get(i));
				ways.add(way);
				helper.assertTrue(Math.abs(way.x) < 0.3 && Math.abs(way.z) > 0.8 && Math.abs(way.z) < 4.0 && lost(husks.get(i)) > Dash.DAMAGE, "One of them goes " + way);
			}

			measured("with Knockback II husks go " + ways.stream().map(way -> "%.1f".formatted(way.z)).toList() + " blocks to the side");
			helper.assertTrue(ways.getFirst().z < 0.0 && ways.getLast().z > 0.0 && ways.get(1).z * ways.get(2).z < 0.0, "They go to the wrong side");
			leave(player);
		}).thenSucceed();
	}

	/** Of both katanas, whichever has more. All the others still come from the one in the main hand, and both stay what they are. */
	@GameTest(structure = LONG_ROOM)
	public void looting(GameTestHelper helper) {
		floor(helper);

		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack main = enchanted(helper, dashKatana(), Enchantments.FIRE_ASPECT, 1);
			ItemStack off = enchanted(helper, dashKatana(), Enchantments.LOOTING, 1);
			enchanted(helper, hand == InteractionHand.MAIN_HAND ? main : off, Enchantments.LOOTING, 200);
			ItemStack mainBefore = main.copy();
			ItemStack offBefore = off.copy();
			Fighter player = fighter(helper, X, Z, main, off);
			Mob hoglin = target(helper, EntityTypes.HOGLIN, 5.0, Z);
			hoglin.setHealth(5.0F);
			new Client(player).dashNow(helper);
			int cooked = drops(helper, Items.COOKED_PORKCHOP);
			int raw = drops(helper, Items.PORKCHOP);
			measured("with Fire Aspect, and Looting 200 in the " + hand + ", a hoglin drops " + cooked + " cooked pork chops and " + raw + " raw ones");
			helper.assertTrue(hoglin.isDeadOrDying() && hoglin.getKillCredit() == player && cooked > 10 && raw == 0, "The drops are wrong");
			mainBefore.setDamageValue(main.getDamageValue());
			offBefore.setDamageValue(off.getDamageValue());
			helper.assertTrue(player.getMainHandItem() == main && player.getOffhandItem() == off && ItemStack.matches(main, mainBefore) && ItemStack.matches(off, offBefore), "They hold something else now");
			helper.killAllEntitiesOfClass(ItemEntity.class);
			leave(player);
		}

		helper.succeed();
	}

	private static int drops(GameTestHelper helper, Item item) {
		return helper.getEntities(EntityTypes.ITEM).stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}

	/** The experience of whom they cut down repairs it. */
	@GameTest(structure = LONG_ROOM)
	public void mending(GameTestHelper helper) {
		floor(helper);
		Fighter player = fighter(helper, X, Z, enchanted(helper, dashKatana(), Enchantments.MENDING, 1), dashKatana());
		player.getMainHandItem().setDamageValue(100);
		Mob husk = husk(helper, 5.0, Z);
		husk.setHealth(5.0F);
		new Client(player).dashNow(helper);
		int before = wear(player, InteractionHand.MAIN_HAND);
		List<ExperienceOrb> orbs = helper.getEntities(EntityTypes.EXPERIENCE_ORB);

		for (ExperienceOrb orb : orbs) {
			player.takeXpDelay = 0;
			orb.playerTouch(player);
		}

		helper.assertTrue(before == 100 + Dash.WEAR + Dash.WEAR_PER_HIT && !orbs.isEmpty() && wear(player, InteractionHand.MAIN_HAND) < before, orbs.size() + " orbs make " + wear(player, InteractionHand.MAIN_HAND) + " out of " + before);
		leave(player);
		helper.succeed();
	}

	// Bleeding

	/** Half a heart every half a second, and no armor helps. The next hit is as strong as ever. */
	@GameTest(structure = LONG_ROOM, maxTicks = 120)
	public void bleeding(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Mob naked = husk(helper, 4.0, Z);
		Mob armored = husk(helper, 6.0, Z);
		armored.getAttribute(Attributes.ARMOR).setBaseValue(20.0);
		armored.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8.0);
		new Client(player).dashNow(helper);
		float first = lost(armored);
		helper.assertTrue(lost(naked) == Dash.DAMAGE && first > 0.5F && first < 4.0F, "Armor leaves " + first);
		List<Integer> times = new ArrayList<>();
		float[] last = {lost(naked)};
		long start = helper.getTick();
		helper.onEachTick(() -> {
			if (lost(naked) > last[0]) {
				times.add((int) (helper.getTick() - start));
				helper.assertTrue(Math.abs(lost(naked) - last[0] - Bleeding.DAMAGE) < 0.01, "It lost " + (lost(naked) - last[0]) + " at once");
				last[0] = lost(naked);
			}
		});
		helper.startSequence().thenIdle(Bleeding.TICKS + 10).thenExecute(() -> {
			measured("a husk in full diamond armor loses %.2f by the blades and %.2f by bleeding, %s ticks after the dash".formatted(first, lost(armored) - first, times));
			helper.assertTrue(times.size() == 4 && times.getLast() - times.getFirst() == 30 && Math.abs(lost(armored) - first - 4.0F) < 0.01, "They bleed at " + times);
			helper.assertTrue(naked.getDeltaMovement().horizontalDistance() < 0.05, "Bleeding pushes");
			leave(player);
		}).thenSucceed();
	}

	/** A second dash begins it anew, and doesn't add to it. And a hit right after the blood does all that it can. */
	@GameTest(structure = LONG_ROOM, maxTicks = 120)
	public void bleedingAgain(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Client client = new Client(player);
		Mob husk = husk(helper, 5.0, Z);
		client.dashNow(helper);
		helper.startSequence().thenIdle(25).thenExecute(() -> {
			helper.assertTrue(lost(husk) == 8.0F, "After 25 ticks it lost " + lost(husk));
			rest(helper, player);
			client.dashNow(helper);
			helper.assertTrue(lost(husk) == 14.0F && husk.getEffect(Bleeding.EFFECT).getDuration() == Bleeding.TICKS && husk.getEffect(Bleeding.EFFECT).getAmplifier() == 0, "After the second dash it lost " + lost(husk));
		}).thenIdle(21).thenExecute(() -> {
			helper.assertTrue(lost(husk) == 16.0F, "20 ticks later it lost " + lost(husk));
			helper.assertTrue(husk.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 5.0F) && lost(husk) == 21.0F, "The next hit does " + (lost(husk) - 16.0F));
		}).thenIdle(25).thenExecute(() -> {
			helper.assertTrue(lost(husk) == 23.0F && !bleeds(husk), "In the end it lost " + lost(husk));
			leave(player);
		}).thenSucceed();
	}

	/** It is still the player who killed them, and Looting counts on whichever katana it is, as long as they hold both. */
	@GameTest(structure = LONG_ROOM, maxTicks = 120)
	public void bleedingToDeath(GameTestHelper helper) {
		floor(helper);
		var sequence = helper.startSequence();

		for (String looting : List.of("main hand", "off hand", "hand that puts it away")) {
			Fighter[] player = {null};
			Mob[] husk = {null};
			ItemStack lucky = enchanted(helper, dashKatana(), Enchantments.LOOTING, 200);
			ItemStack before = lucky.copy();
			boolean isMain = looting.equals("main hand");
			sequence.thenExecute(() -> {
				player[0] = fighter(helper, X, Z, isMain ? lucky : dashKatana(), isMain ? dashKatana() : lucky);
				husk[0] = husk(helper, 5.0, Z);
				husk[0].setHealth(Dash.DAMAGE + 1.0F);
				new Client(player[0]).dashNow(helper);
				helper.assertTrue(husk[0].isAlive(), "It died too soon");

				if (looting.endsWith("away")) {
					player[0].setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				}
			}).thenIdle(12).thenExecute(() -> {
				int drops = helper.getEntities(EntityTypes.ITEM).stream().mapToInt(item -> item.getItem().getCount()).sum();
				int experience = player[0].totalExperience + helper.getEntities(EntityTypes.EXPERIENCE_ORB).size();
				measured("with Looting 200 in the " + looting + " a husk that bleeds to death drops " + drops + " things");
				helper.assertTrue(husk[0].isDeadOrDying() && husk[0].getKillCredit() == player[0] && experience > 0 && drops > 10 != looting.endsWith("away"), "It has " + husk[0].getHealth() + " health, " + drops + " drops and " + experience + " experience");
				before.setDamageValue(lucky.getDamageValue());
				helper.assertTrue(ItemStack.matches(lucky, before) && (looting.endsWith("away") || player[0].getItemInHand(isMain ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND) == lucky), "They hold something else now");
				helper.killAllEntitiesOfClass(ItemEntity.class);
				helper.killAllEntitiesOfClass(ExperienceOrb.class);
				leave(player[0]);
			});
		}

		sequence.thenSucceed();
	}

	/** Players: yellow hearts go first, milk ends it, and so does a totem. */
	@GameTest(maxTicks = 100)
	public void playersBleed(GameTestHelper helper) {
		KatanaTest.ground(helper);
		ServerLevel level = helper.getLevel();
		Fighter golden = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Fighter drinking = fighter(helper, 3.5, 1.5, new ItemStack(Items.MILK_BUCKET), ItemStack.EMPTY);
		Fighter dying = fighter(helper, 5.5, 1.5, new ItemStack(Items.TOTEM_OF_UNDYING), ItemStack.EMPTY);
		List<Fighter> all = List.of(golden, drinking, dying);

		for (Fighter player : all) {
			player.getFoodData().setFoodLevel(10);
		}

		golden.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 1000, 0));
		golden.setAbsorptionAmount(4.0F);
		dying.setHealth(1.0F);
		all.forEach(player -> player.addEffect(new MobEffectInstance(Bleeding.EFFECT, Bleeding.TICKS)));
		helper.startSequence().thenIdle(13).thenExecute(() -> {
			helper.assertTrue(golden.getAbsorptionAmount() == 3.0F && lost(golden) == 0.0F && lost(drinking) == 1.0F, "They lost " + golden.getAbsorptionAmount() + " and " + lost(drinking));
			helper.assertTrue(dying.isAlive() && dying.getMainHandItem().isEmpty() && !bleeds(dying), "The totem doesn't stop it");
			drinking.getMainHandItem().finishUsingItem(level, drinking);
			helper.assertFalse(bleeds(drinking), "Milk doesn't help");
			drinking.setHealth(19.0F);
		}).thenIdle(40).thenExecute(() -> {
			helper.assertTrue(golden.getAbsorptionAmount() == 0.0F && lost(golden) == 0.0F && lost(drinking) == 1.0F && dying.isAlive(), "In the end they lost " + golden.getAbsorptionAmount() + " and " + lost(drinking));
			leave(golden, drinking, dying);
		}).thenSucceed();
	}

	// What can happen to them on the way

	/** If somebody takes them somewhere else in the middle of it, it is over, and nobody in between is cut. */
	@GameTest(structure = LONG_ROOM)
	public void takenAway(GameTestHelper helper) {
		floor(helper);

		for (boolean arrives : new boolean[] {false, true}) {
			// Back to where they came from, and further ahead, but not further than a dash can be.
			for (double to : new double[] {X - 1.0, X + 6.5}) {
				Fighter player = dasher(helper);
				Client client = new Client(player);
				helper.assertTrue(client.press(), "They don't dash");

				for (int i = 0; i < 5; i++) {
					client.tick();
				}

				Dash.tick(player);
				double x = helper.relativeVec(player.position()).x;
				helper.assertTrue(x > X + 4.0 && x < X + 4.5 && Dash.isOn(player), "They are at " + x);
				Mob husk = husk(helper, 0.5 * (x + to), Z);
				player.snapTo(helper.absoluteVec(new Vec3(to, 1.0, Z)), -90.0F, 0.0F);

				if (arrives) {
					Dash.hear(player, new DashMessage(DashMessage.Kind.ARRIVES));
				} else {
					Dash.tick(player);
				}

				helper.assertTrue(lost(husk) == 0.0F && !bleeds(husk), "On the way to " + to + " a husk lost " + lost(husk));
				helper.assertTrue(!Dash.isOn(player) && player.getAttachedOrElse(Dash.RESTS, 0) >= Dash.REST - 1, "It goes on at " + to);
				husk.discard();
				leave(player);
			}
		}

		helper.succeed();
	}

	/** Every kind of damage, from the moment when the blades cross until two ticks after the dash, and not any longer. */
	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void nothingHurts(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Fighter player = dasher(helper);
		Client client = new Client(player);
		List<Holder.Reference<DamageType>> types = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).listElements().toList();
		List<Integer> safe = new ArrayList<>();
		Set<String> passes = new TreeSet<>();
		int[] ticks = {-1};
		helper.onEachTick(() -> {
			if (ticks[0] < 0) {
				return;
			}

			ticks[0]++;
			client.tick();
			boolean isSafe = player.isInvulnerableTo(level, GuardTest.arrow(helper, player, 1.5));

			if (isSafe) {
				safe.add(ticks[0]);

				for (Holder<DamageType> type : types) {
					heal(player);
					player.hurtServer(level, new DamageSource(type), 3.0F);

					if (lost(player) > 0.0F) {
						passes.add(type.unwrapKey().orElseThrow().identifier().getPath());
						helper.assertTrue(type.is(DamageTypeTags.BYPASSES_INVULNERABILITY), type + " hurts");
					}
				}

				heal(player);
				player.igniteForSeconds(5.0F);
				player.knockback(1.0, 1.0, 0.0, level.damageSources().generic(), 1.0F);
				player.push(0.5, 0.5, 0.5);
				player.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
				player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 200));
				player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 1));
				helper.assertTrue(!player.isOnFire() && !player.hasEffect(MobEffects.POISON) && !player.hasEffect(Lightning.SHOCKED) && player.hasEffect(MobEffects.REGENERATION), "Something else reaches them");
				helper.assertFalse(player.isPushable() || player.canBeHitByProjectile(), "Something can hit them");
			}
		});
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			helper.assertFalse(player.isInvulnerableTo(level, GuardTest.arrow(helper, player, 1.5)), "Nothing hurts them at all");
			client.press();
			ticks[0] = 0;
		}).thenIdle(25).thenExecute(() -> {
			measured("nothing hurts them for " + safe.size() + " ticks, except for " + passes);
			helper.assertTrue(Math.abs(safe.size() - DashWay.TICKS - Dash.SAFE) <= 1 && safe.getLast() - safe.getFirst() == safe.size() - 1, "They are safe in the ticks " + safe);
			helper.assertTrue(passes.containsAll(List.of("out_of_world", "generic_kill")), "Only " + passes + " reach them");
			heal(player);
			player.hurtServer(level, GuardTest.arrow(helper, player, 1.5), 3.0F);
			player.igniteForSeconds(1.0F);
			player.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
			helper.assertTrue(lost(player) > 0.0F && player.isOnFire() && player.hasEffect(MobEffects.POISON) && player.isPushable() && player.canBeHitByProjectile(), "Nothing hurts them afterwards");
			leave(player);
		}).thenSucceed();
	}

	/** Everything that flies goes right through them, for real. */
	@GameTest(maxTicks = 900, padding = 8)
	public void everythingThatFlies(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.BEDROCK));
		BlockPos.betweenClosed(0, 1, 0, 7, 4, 7).forEach(pos -> {
			if (pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7) {
				helper.setBlock(pos.immutable(), Blocks.BEDROCK);
			}
		});
		Fighter player = fighter(helper, 2.5, 3.5, dashKatana(), dashKatana());
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
		var sequence = helper.startSequence();
		int[] thrown = {0};

		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (type == EntityTypes.FISHING_BOBBER || type == EntityTypes.LINGERING_POTION || type == Dynamite.THROWN_GAS_BOMB || !(type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Projectile)) {
				continue;
			}

			sequence.thenExecute(() -> {
				BlockPos.betweenClosed(1, 1, 1, 6, 4, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
				player.removeAttached(Dash.RESTS);
				player.removeAttached(Dash.IN_THE_AIR);
				player.removeAttached(Dash.DASHES);
				player.snapTo(helper.absoluteVec(new Vec3(2.5, 1.0, 3.5)), -90.0F, 0.0F);
				player.setDeltaMovement(Vec3.ZERO);
				player.clearFire();
				heal(player);
				player.getFoodData().setFoodLevel(20);
				// Nobody moves them, and the server waits for that.
				helper.assertTrue(Dash.start(player), type + " keeps them from it");
				throwAt(helper, type, player);
				thrown[0]++;
			}).thenIdle(12).thenExecute(() -> {
				helper.assertTrue(lost(player) == 0.0F && player.getActiveEffects().isEmpty() && !player.isOnFire() && player.getDeltaMovement().horizontalDistance() < 0.01 && player.getDeltaMovement().y <= 0.0 && player.getArrowCount() == 0,
						type + " takes " + lost(player) + " health and does " + player.getActiveEffects() + " and " + player.getDeltaMovement());
				helper.getLevel().getEntitiesOfClass(Entity.class, helper.getBounds().inflate(1.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
			}).thenIdle(12);
		}

		sequence.thenExecute(() -> {
			measured(thrown[0] + " different things flew at somebody who dashes, and none of them did anything");
			BlockPos.betweenClosed(0, 1, 0, 7, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
			leave(player);
		}).thenSucceed();
	}

	private static void throwAt(GameTestHelper helper, EntityType<?> type, Fighter player) {
		ServerLevel level = helper.getLevel();
		Projectile projectile = (Projectile) type.create(level, EntitySpawnReason.COMMAND);
		projectile.setOwner(helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(5.5, 1.0, 5.5)));
		projectile.setPos(player.getEyePosition().add(2.0, -0.3, 0.0));
		projectile.shoot(-1.0, 0.0, 0.0, 1.5F, 0.0F);

		if (projectile instanceof AbstractHurtingProjectile) {
			projectile.setDeltaMovement(-1.0, 0.0, 0.0);
		}

		level.addFreshEntity(projectile);
	}

	// What it costs

	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void costs(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Client client = new Client(player);
		player.getFoodData().setFoodLevel(0);
		heard(player);
		helper.assertTrue(!client.press() && !player.hasAttached(Dash.RESTS) && heard(player).equals(List.of("hungry")), "They dash without any food");
		player.getFoodData().setFoodLevel(1);
		client.dashNow(helper);
		helper.assertTrue(player.getFoodData().getFoodLevel() == 0 && player.getFoodData().getSaturationLevel() >= 0.0F && wear(player, InteractionHand.MAIN_HAND) == 2 && wear(player, InteractionHand.OFF_HAND) == 2, "It costs something else");

		rest(helper, player);
		player.setGameMode(GameType.CREATIVE);
		client.dashNow(helper);
		helper.assertTrue(player.getFoodData().getFoodLevel() == 20 && wear(player, InteractionHand.MAIN_HAND) == 2, "It costs something in creative mode");
		player.setGameMode(GameType.SURVIVAL);

		player.setItemInHand(InteractionHand.OFF_HAND, enchanted(helper, dashKatana(), Enchantments.UNBREAKING, 3));

		for (int i = 0; i < 40; i++) {
			rest(helper, player);
			client.dashNow(helper);
		}

		measured("40 dashes wear a katana out by " + wear(player, InteractionHand.MAIN_HAND) + ", and one with Unbreaking III by " + wear(player, InteractionHand.OFF_HAND));
		helper.assertTrue(wear(player, InteractionHand.MAIN_HAND) == 82 && wear(player, InteractionHand.OFF_HAND) > 5 && wear(player, InteractionHand.OFF_HAND) < 45, "Unbreaking doesn't work");
		leave(player);
		helper.succeed();
	}

	@GameTest(structure = LONG_ROOM, environment = QualityOfLifeTests.PEACEFUL)
	public void noHungerInPeace(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		Fighter player = dasher(helper);
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);

		try {
			player.getFoodData().setFoodLevel(0);
			new Client(player).dashNow(helper);
			helper.assertTrue(player.getFoodData().getFoodLevel() == 0 && wear(player, InteractionHand.MAIN_HAND) == 2, "It costs food in peace");
		} finally {
			level.getServer().setDifficulty(before, true);
		}

		leave(player);
		helper.succeed();
	}

	/** The dash goes on to its end, whichever of them breaks, at the beginning and at the first enemy. */
	@GameTest(structure = LONG_ROOM, maxTicks = 40)
	public void breaking(GameTestHelper helper) {
		floor(helper);

		for (InteractionHand hand : InteractionHand.values()) {
			for (int left = 1; left <= 3; left++) {
				Fighter player = dasher(helper);
				player.getItemInHand(hand).setDamageValue(katana().getMaxDamage() - left);
				Mob husk = husk(helper, 4.5, Z);
				Mob second = husk(helper, 7.0, Z);
				Vec3 way = new Client(player).dashNow(helper);
				helper.assertTrue(Math.abs(way.horizontalDistance() - DashWay.LENGTH) < 0.01 && lost(husk) == Dash.DAMAGE && lost(second) == Dash.DAMAGE, "With " + left + " uses left they get " + way + " far, and a husk loses " + lost(husk));
				helper.assertTrue(player.getItemInHand(hand).isEmpty() && !Dash.isOn(player) && player.getAttachedOrElse(Dash.RESTS, 0) == Dash.REST, "They still hold " + player.getItemInHand(hand));
				husk.discard();
				second.discard();
				leave(player);
			}
		}

		helper.succeed();
	}

	// The rest

	@GameTest(structure = LONG_ROOM, maxTicks = 300)
	public void time(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Client client = new Client(player);
		int[] ticks = {0, 0};
		boolean[] pressed = {false};
		List<String> said = new ArrayList<>();
		helper.onEachTick(() -> {
			client.tick();

			if (pressed[0] && client.way != null) {
				ticks[0]++;
			} else if (player.hasAttached(Dash.RESTS)) {
				ticks[1]++;

				if (ticks[1] % 50 == 1) {
					heard(player);
					int left = player.getAttachedOrThrow(Dash.RESTS);
					client.press();
					List<String> heard = heard(player);
					helper.assertTrue(client.way == null && heard.equals(List.of(left <= 20 ? "rests_one" : "rests " + (left + 19) / 20)), "With " + left + " ticks left they read " + heard);
					said.addAll(heard);
				}

				helper.assertTrue(player.getCooldowns().isOnCooldown(dashKatana()) && !player.getCooldowns().isOnCooldown(katana()), "The wrong katana rests");
			}
		});
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			heard(player);
			pressed[0] = true;
			client.press();
		}).thenWaitUntil(() -> helper.assertTrue(ticks[1] > 10 && !player.hasAttached(Dash.RESTS), "They still rest")).thenExecute(() -> {
			measured("a dash takes " + ticks[0] + " ticks and the rest after it " + ticks[1] + ". In between they read " + said);
			helper.assertTrue(Math.abs(ticks[1] - Dash.REST) <= 2, "They rest for " + ticks[1]);
			helper.assertTrue(heard(player).contains("item.katana.ready"), "They don't hear when it is over");
		}).thenIdle(4).thenExecute(() -> {
			helper.assertFalse(player.getCooldowns().isOnCooldown(dashKatana()), "They still see it");
			helper.assertTrue(client.press(), "They can't do it again");
			leave(player);
		}).thenSucceed();
	}

	/** If their client never says that they have arrived, or says that they are somewhere else, it is over soon. */
	@GameTest(structure = LONG_ROOM, maxTicks = 80)
	public void clientsThatLie(GameTestHelper helper) {
		floor(helper);
		Fighter silent = fighter(helper, X, 2.5, dashKatana(), dashKatana());
		Fighter far = fighter(helper, X, Z, dashKatana(), dashKatana());
		Mob husk = husk(helper, 12.0, Z);
		int[] ticks = {0};
		helper.onEachTick(() -> ticks[0] += Dash.isUntouchable(silent) ? 1 : 0);
		helper.startSequence().thenIdle(2).thenExecute(() -> {
			Dash.hear(silent, new DashMessage(DashMessage.Kind.RUSHES));
			Dash.hear(silent, new DashMessage(DashMessage.Kind.ARRIVES));
			helper.assertFalse(Dash.isOn(silent), "They dash without asking");
			Dash.start(silent);
			Dash.start(far);
		}).thenIdle(3).thenExecute(() -> {
			Dash.hear(far, new DashMessage(DashMessage.Kind.RUSHES));
			far.snapTo(helper.absoluteVec(new Vec3(16.0, 1.0, Z)), -90.0F, 0.0F);
		}).thenIdle(2).thenExecute(() -> helper.assertTrue(!Dash.isOn(far) && lost(husk) == 0.0F, "They cut somebody 9 blocks away")).thenIdle(30).thenExecute(() -> {
			measured("whoever never arrives is safe for " + ticks[0] + " ticks");
			helper.assertTrue(!Dash.isOn(silent) && ticks[0] < 25, "They are safe for " + ticks[0]);
			leave(silent, far);
		}).thenSucceed();
	}

	/** Other katanas, leaving, dying and another dimension don't help. */
	@GameTest(structure = LONG_ROOM, environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void nobodyGetsAroundTheRest(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		ServerLevel nether = level.getServer().getLevel(Level.NETHER);
		Fighter player = dasher(helper);
		Fighter traveler = fighter(helper, X, 2.5, dashKatana(), dashKatana());
		new Client(player).dashNow(helper);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			int left = player.getAttachedOrThrow(Dash.RESTS);
			player.setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
			player.setItemInHand(InteractionHand.OFF_HAND, dashKatana());
			helper.assertFalse(Dash.start(player), "They do it with others");
			TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			player.saveWithoutId(saved);
			Fighter later = fighter(helper, 5.5, 8.5, dashKatana(), dashKatana());
			later.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
			helper.assertTrue(later.getAttachedOrElse(Dash.RESTS, 0) == left && !Dash.start(later), "After leaving they rest for " + later.getAttachedOrElse(Dash.RESTS, 0));
			leave(later);
			player.kill(level);
			helper.assertFalse(Dash.start(player), "The dead do it");
			player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			ServerPlayer back = player.connection.player;
			back.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			back.snapTo(helper.absoluteVec(new Vec3(X, 1.0, Z)), -90.0F, 0.0F);
			keepGoing(helper, back);
			back.setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
			back.setItemInHand(InteractionHand.OFF_HAND, dashKatana());
			helper.assertFalse(Dash.start(back), "They do it after dying");

			// In the middle of it.
			helper.assertTrue(Dash.start(traveler), "They don't dash");
			traveler.setPermanentlyInvulnerable(true);
			traveler.teleport(new TeleportTransition(nether, traveler.position(), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			traveler.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		}).thenIdle(5).thenExecute(() -> {
			ServerPlayer back = player.connection.player;
			helper.assertTrue(back.getCooldowns().isOnCooldown(dashKatana()), "They don't see it after dying");
			helper.assertTrue(!Dash.isOn(traveler) && traveler.getAttachedOrElse(Dash.RESTS, 0) > Dash.REST - 10 && !Dash.start(traveler), "It goes on in the Nether");
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			traveler.teleport(new TeleportTransition(level, helper.absoluteVec(new Vec3(X, 1.0, 2.5)), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			leave(back, traveler);
		}).thenSucceed();
	}

	// What they can't do

	private record Busy(String name, Consumer<Fighter> begin) {
	}

	@GameTest(structure = LONG_ROOM, maxTicks = 60)
	public void whenItDoesNotWork(GameTestHelper helper) {
		floor(helper);
		box(helper, 2, 1, 2, 2, 2, 2, Blocks.COBWEB.defaultBlockState());
		box(helper, 2, 1, 8, 2, 1, 8, Mushrooms.THORNY_ROOTS.defaultBlockState());
		helper.setBlock(6, 1, 5, Blocks.STRAW_BED);
		List<Busy> all = List.of(
				new Busy("riding", player -> player.startRiding(helper.spawn(EntityTypes.OAK_BOAT, new Vec3(X, 1.0, Z)), true, true)),
				new Busy("gliding", Player::startFallFlying),
				new Busy("flying", player -> {
					player.setGameMode(GameType.CREATIVE);
					player.getAbilities().flying = true;
				}),
				new Busy("being a spectator", player -> player.setGameMode(GameType.SPECTATOR)),
				new Busy("sleeping", player -> player.startSleeping(helper.absolutePos(new BlockPos(6, 1, 5)))),
				new Busy("being stunned", player -> player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 20))),
				new Busy("being in a cobweb", player -> player.snapTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)))),
				new Busy("being in roots", player -> player.snapTo(helper.absoluteVec(new Vec3(2.5, 1.0, 8.5)))),
				new Busy("being dead", player -> player.kill(player.level())));

		for (Busy busy : all) {
			Fighter player = dasher(helper);
			busy.begin.accept(player);
			boolean dashes = Dash.start(player);
			player.stopRiding();
			leave(player);
			helper.assertFalse(dashes || player.hasAttached(Dash.RESTS), busy.name + " doesn't keep them from it");
		}

		helper.getEntities(EntityTypes.OAK_BOAT).forEach(Entity::discard);
		helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
		box(helper, 0, 1, 0, LENGTH - 1, 6, WIDTH - 1, Blocks.AIR.defaultBlockState());
		helper.succeed();
	}

	/** Whatever a changed client says, clicks do nothing on the way, and a cut that was still to come doesn't come. */
	@GameTest(structure = LONG_ROOM, maxTicks = 80)
	public void handsAreBusy(GameTestHelper helper) {
		floor(helper);
		Fighter player = dasher(helper);
		Mob cow = target(helper, EntityTypes.COW, X + 2.0, Z);
		helper.startSequence().thenIdle(KatanaTest.READY).thenExecute(() -> KatanaTest.strike(helper, player, cow)).thenIdle(KatanaTest.PAUSE).thenExecute(() -> {
			click(player, cow);
			helper.assertTrue(lost(cow) == KatanaTest.DAMAGE && Dash.start(player), "The first cut does " + lost(cow));
			click(player, cow);
		}).thenIdle(KatanaTest.LANDED + 2).thenExecute(() -> {
			click(player, cow);
			helper.assertTrue(Dash.isOn(player) && lost(cow) == KatanaTest.DAMAGE, "On the way they do " + (lost(cow) - KatanaTest.DAMAGE));
			Dash.hear(player, new DashMessage(DashMessage.Kind.RUSHES));
			Dash.hear(player, new DashMessage(DashMessage.Kind.ARRIVES));
			heal(cow);
			click(player, cow);
			helper.assertTrue(lost(cow) > 0.0F, "Afterwards a click does nothing");
			leave(player);
		}).thenSucceed();
	}

	/** Two who dash at each other do nothing to each other, and two who dash side by side don't share anything. */
	@GameTest(structure = LONG_ROOM, maxTicks = 40)
	public void twoAtOnce(GameTestHelper helper) {
		floor(helper);
		Fighter first = dasher(helper);
		Fighter second = fighter(helper, 9.0, Z, dashKatana(), dashKatana());
		second.snapTo(second.position(), 90.0F, 0.0F);
		Mob husk = husk(helper, 6.0, Z);
		List<Client> clients = List.of(new Client(first), new Client(second));
		helper.onEachTick(() -> clients.forEach(Client::tick));
		helper.startSequence().thenIdle(3).thenExecute(() -> clients.forEach(Client::press)).thenIdle(DashWay.TICKS + 1).thenExecute(() -> {
			helper.assertTrue(lost(first) == 0.0F && lost(second) == 0.0F && !bleeds(first) && !bleeds(second), "They lost " + lost(first) + " and " + lost(second));
			helper.assertTrue(lost(husk) == 2.0F * Dash.DAMAGE, "The husk between them lost " + lost(husk));
			helper.assertTrue(IntStream.range(0, 2).allMatch(i -> Math.abs(clients.get(i).player.position().subtract(clients.get(i).start).horizontalDistance() - DashWay.LENGTH) < 0.01), "One stops the other");
			leave(first, second);
		}).thenSucceed();
	}
}
