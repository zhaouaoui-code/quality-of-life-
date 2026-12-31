package qualityoflife.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.shulker.ShulkerBullets;
import qualityoflife.shulker.ThrownShulkerBullet;

/** Kills a shulker, crafts a bullet out of what it drops, and throws it. */
public class ShulkerPlaythroughTest extends Playthrough {
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("shulkers")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			context.waitTicks(5);
			step("shulker items", this::photographItems);
			step("shulker bullet recipe", this::craft);
			step("holding them", this::hold);
			step("beside a real one", this::compare);
			step("a shulker drops them", this::killShulker);
			step("throwing one", this::throwOne);
			step("it follows a runner", this::filmFollowing);
			step("in slow motion", this::filmSlowly);
			step("a mob floats", this::filmFloating);
			step("no target", this::throwWithoutTarget);
			step("against a player", this::shootPlayer);
		}

		finish();
	}

	private void arena(Block ground) {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(10);
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR - 1) + " -15 15 " + (FLOOR - 1) + " 15 " + BuiltInRegistries.BLOCK.getKey(ground));
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 2) + " 15 stone");
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(17);
		});
		context.waitTicks(10);
	}

	/** A bit of an end city. */
	private void city() {
		arena(Blocks.PURPUR_BLOCK);
		command("fill -8 " + FLOOR + " 8 8 " + (FLOOR + 6) + " 8 end_stone_bricks");
		command("fill -4 " + FLOOR + " 8 -4 " + (FLOOR + 6) + " 8 purpur_pillar");
		command("fill 4 " + FLOOR + " 8 4 " + (FLOOR + 6) + " 8 purpur_pillar");
		command("setblock -4 " + (FLOOR + 3) + " 7 end_rod[facing=north]");
		command("setblock 4 " + (FLOOR + 3) + " 7 end_rod[facing=north]");
		context.waitTicks(5);
	}

	private void clearEntities() {
		server(level -> level.getEntitiesOfClass(Entity.class, ARENA.inflate(20.0), entity -> entity != player()).forEach(Entity::discard));
	}

	private <T extends Entity> List<T> all(ServerLevel level, Class<T> type) {
		return level.getEntitiesOfClass(type, ARENA);
	}

	private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double y, double z, float yaw) {
		T mob = spawn(level, type, new Vec3(x, FLOOR + y, z), yaw);
		mob.setPersistenceRequired();
		return mob;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private void stand(double x, double y, double z, float yaw, float pitch, ItemStack hand) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR + y, z);
			player().setItemInHand(InteractionHand.MAIN_HAND, hand);
		});
		context.waitTicks(5);
		context.getInput().lookAt(yaw, pitch);
		context.waitTicks(8);
	}

	private void filmWithoutHud(String name, int ticks, int picturesPerTick) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, picturesPerTick);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private <T extends Projectile> T launch(ServerLevel level, T ball, double x, double y, double z, Vec3 way, float speed) {
		ball.setPos(x, FLOOR + y, z);
		ball.shoot(way.x, way.y, way.z, speed, 0.0F);
		level.addFreshEntity(ball);
		return ball;
	}

	private void photographItems() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			int i = 10;

			for (Item item : List.of(ShulkerBullets.CARTRIDGE, ShulkerBullets.BULLET, Items.WIND_CHARGE, Items.SHULKER_SHELL, Items.END_ROD)) {
				container.setItem(i++, new ItemStack(item));
			}

			player().setGameMode(GameType.CREATIVE);
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("From shulkers")));
		});
		context.waitTicks(10);
		photographWithHud("shulker-items");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private void craft() {
		arena(Blocks.GRASS_BLOCK);
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(0.5, 0.0, 0.5, 0.0F, 30.0F, ItemStack.EMPTY);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		server(level -> {
			player().containerMenu.getSlot(4).set(new ItemStack(ShulkerBullets.CARTRIDGE));
			player().containerMenu.getSlot(5).set(new ItemStack(Items.WIND_CHARGE));
		});
		context.waitTicks(5);
		photographWithHud("crafting-shulker-bullet");
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(ShulkerBullets.BULLET) && made.getCount() == 1, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		context.waitTicks(3);
		check(onServer(level -> player().getInventory().countItem(ShulkerBullets.BULLET)) == 1, "It did not arrive");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void hold() {
		for (Item item : List.of(ShulkerBullets.CARTRIDGE, ShulkerBullets.BULLET)) {
			String name = BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', '-');
			city();
			stand(0.5, 0.0, 0.5, 0.0F, 5.0F, new ItemStack(item, 16));
			context.waitTicks(15);
			photographWithHud("holding-" + name);
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.waitTicks(5);
			photographWithHud("holding-" + name + "-from-the-front");
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.waitTicks(5);
		}
	}

	/** On the left one of a shulker, on the right a thrown one, and both items on the ground. */
	private void compare() {
		city();
		fly(0.5, FLOOR + 0.2, 1.4, 4.0F);
		server(level -> {
			ShulkerBullet real = new ShulkerBullet(EntityTypes.SHULKER_BULLET, level);
			real.setPos(1.5, FLOOR + 1.6, 4.0);
			real.setNoGravity(true);
			level.addFreshEntity(real);
			launch(level, new ThrownShulkerBullet(level, player(), new ItemStack(ShulkerBullets.BULLET)), -0.5, 1.6, 4.0, new Vec3(0.0, 0.0, 1.0), 0.0001F);
			int side = 1;

			for (Item item : List.of(ShulkerBullets.CARTRIDGE, ShulkerBullets.BULLET)) {
				ItemEntity drop = new ItemEntity(level, 0.5 + side, FLOOR + 0.2, 3.6, new ItemStack(item), 0.0, 0.0, 0.0);
				drop.setNeverPickUp();
				level.addFreshEntity(drop);
				side = -side;
			}
		});
		context.waitTicks(3);
		filmWithoutHud("shulker-bullets-side-by-side", 40, 1);
	}

	private void killShulker() {
		city();
		stand(0.5, 0.0, 3.0, 0.0F, 25.0F, new ItemStack(Items.NETHERITE_SWORD));
		Mob shulker = onServer(level -> {
			// So that one hit is enough.
			player().getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(100.0);
			return put(level, EntityTypes.SHULKER, 0.5, 0.0, 5.5, 180.0F);
		});
		// It shoots after a second.
		context.waitTicks(12);
		context.getInput().pressKey(options -> options.keyAttack);
		film("shulker-drops-cartridges", 45, 1);
		server(level -> player().getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1.0));
		check(onServer(level -> shulker.isRemoved() || shulker.isDeadOrDying()), "The shulker lives");
		int cartridges = onServer(level -> player().getInventory().countItem(ShulkerBullets.CARTRIDGE)
				+ all(level, ItemEntity.class).stream().map(ItemEntity::getItem).filter(stack -> stack.is(ShulkerBullets.CARTRIDGE)).mapToInt(ItemStack::getCount).sum());
		System.out.println("PLAYTHROUGH measured: the shulker dropped " + cartridges + " cartridges");
		check(cartridges == 1 || cartridges == 2, "It dropped " + cartridges);
	}

	/** With the key, at a zombie who comes closer. */
	private void throwOne() {
		city();
		Mob husk = onServer(level -> put(level, EntityTypes.HUSK, 2.0, 0.0, 6.0, 180.0F));
		stand(0.5, 0.0, -7.0, 0.0F, 2.0F, new ItemStack(ShulkerBullets.BULLET, 16));
		context.getInput().pressKey(options -> options.keyUse);
		film("shulker-bullet-through-your-eyes", 80, 1);
		System.out.println("PLAYTHROUGH measured: the husk lost " + onServer(level -> lost(husk)) + " and is " + onServer(level -> husk.getY() - FLOOR) + " blocks up");
		check(onServer(level -> player().getMainHandItem().getCount()) == 15, "It threw the wrong number");
		check(onServer(level -> lost(husk) > 3.0F && husk.getY() > FLOOR + 1.0), "It did not hit, or the husk stays on the ground");
	}

	/** From above: thrown at someone who runs away to the side, faster than any husk. */
	private void filmFollowing() {
		city();
		Mob runner = onServer(level -> {
			Mob mob = put(level, EntityTypes.HUSK, 3.0, 0.0, -3.0, 0.0F);
			mob.setNoAi(true);
			return mob;
		});
		fly(-0.5, FLOOR + 6.5, -7.0, 40.0F);
		ThrownShulkerBullet bullet = onServer(level -> {
			ThrownShulkerBullet thrown = new ThrownShulkerBullet(level, player(), new ItemStack(ShulkerBullets.BULLET));
			follow(thrown, runner);
			return launch(level, thrown, -8.0, 1.3, -3.0, new Vec3(1.0, 0.0, 0.0), ThrownShulkerBullet.SPEED);
		});
		context.getInput().pressKey(InputConstants.KEY_F1);

		// Moves before each picture.
		film("shulker-bullet-follows", 30, 3, level -> {
			if (!bullet.isRemoved()) {
				runner.snapTo(runner.getX(), FLOOR, runner.getZ() + 0.38, 0.0F, 0.0F);
			} else if (runner.isNoAi()) {
				runner.setNoAi(false);
				runner.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
			}

			return false;
		});
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(onServer(level -> lost(runner)) > 3.0F, "It did not catch the runner");
	}

	private static void follow(ThrownShulkerBullet bullet, Entity target) {
		try {
			java.lang.reflect.Field field = ThrownShulkerBullet.class.getDeclaredField("target");
			field.setAccessible(true);
			field.set(bullet, target);
		} catch (ReflectiveOperationException problem) {
			throw new IllegalStateException(problem);
		}
	}

	private void filmSlowly() {
		city();
		fly(0.5, FLOOR + 0.2, -0.2, 0.0F);
		server(level -> launch(level, new ThrownShulkerBullet(level, player(), new ItemStack(ShulkerBullets.BULLET)), 2.6, 1.8, 2.2, new Vec3(-1.0, 0.0, 0.0), 0.22F));
		filmWithoutHud("shulker-bullet-in-slow-motion", 22, 4);
	}

	private void filmFloating() {
		city();
		server(level -> {
			List<EntityType<? extends Mob>> types = List.of(EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.HUSK);

			for (int i = 0; i < 3; i++) {
				Mob mob = put(level, types.get(i), -2.5 + 2.6 * i, 0.0, 5.0, 180.0F);
				mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
				ThrownShulkerBullet bullet = new ThrownShulkerBullet(level, player(), new ItemStack(ShulkerBullets.BULLET));
				follow(bullet, mob);
				launch(level, bullet, -2.5 + 2.6 * i, 1.0, -3.0 - 3.0 * i, new Vec3(0.0, 0.0, 1.0), ThrownShulkerBullet.SPEED);
			}
		});
		fly(0.0, FLOOR + 1.6, -4.0, 0.0F);
		server(level -> check(all(level, Mob.class).size() == 3, "Someone is missing"));
		filmWithoutHud("shulker-bullets-make-them-float", 110, 1);
		System.out.println("PLAYTHROUGH measured: they are " + onServer(level -> all(level, Mob.class).stream().map(mob -> "%.1f".formatted(mob.getY() - FLOOR)).toList()) + " blocks up");
		check(onServer(level -> all(level, Mob.class).stream().allMatch(mob -> mob.getY() > FLOOR + 1.5)), "Not all of them float");
		context.waitTicks(150);
		List<Float> lost = onServer(level -> all(level, Mob.class).stream().map(ShulkerPlaythroughTest::lost).toList());
		System.out.println("PLAYTHROUGH measured: after they fell down again they have lost " + lost);
		check(onServer(level -> all(level, Mob.class).stream().noneMatch(mob -> mob.hasEffect(MobEffects.LEVITATION))), "They float for too long");
	}

	/** Into the wall of the city. */
	private void throwWithoutTarget() {
		city();
		stand(0.5, 0.0, -6.0, 0.0F, -6.0F, new ItemStack(ShulkerBullets.BULLET, 2));
		context.getInput().pressKey(options -> options.keyUse);
		film("shulker-bullet-bursts-at-a-wall", 26, 1);
		check(onServer(level -> all(level, ThrownShulkerBullet.class).isEmpty()), "It is still there");
	}

	/** What the one it hits sees. */
	private void shootPlayer() {
		city();
		stand(0.5, 0.0, -4.0, 0.0F, 0.0F, ItemStack.EMPTY);
		server(level -> {
			// Somebody else, who is not there any more.
			ThrownShulkerBullet bullet = new ThrownShulkerBullet(ShulkerBullets.THROWN_BULLET, level);
			bullet.setOwner(put(level, EntityTypes.VILLAGER, 5.0, 0.0, 6.0, 180.0F));
			follow(bullet, player());
			launch(level, bullet, 3.0, 1.5, 6.0, new Vec3(0.0, 0.0, -1.0), ThrownShulkerBullet.SPEED);
		});
		film("shulker-bullet-hits-you", 60, 1);
		check(onServer(level -> player().hasEffect(MobEffects.LEVITATION) && lost(player()) > 0.0F && player().getY() > FLOOR + 1.0), "The player does not float");
	}
}
