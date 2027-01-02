package qualityoflife.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeBall;

/** From the mushroom to the ball that is thrown, with real keys, and what somebody does who still has spores. */
public class SporeBallPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	private static final Item BALL = Mushrooms.SPORE_BALLS.get(MushroomType.RED);
	private static final Item SPORES = Mushrooms.SPORES.get(MushroomType.RED);
	private static final List<BlockPos> MUSHROOMS = List.of(new BlockPos(2, FLOOR, 3), new BlockPos(1, FLOOR, 2), new BlockPos(-1, FLOOR, 2), new BlockPos(-2, FLOOR, 3));
	private static final String FILM = "mushroom-to-spore-ball";
	/** Only 1 of 5 mushrooms jumps up, and it should be neither the first one nor none of them. */
	private static final int TAKES = 60;
	/** More don't fit on the sheet of a clip. */
	private static final int MOST_PICTURES = 200;
	/** Of the window that the recipe book opens in. */
	private static final int WINDOW_WIDTH = 176;
	private static final int WINDOW_HEIGHT = 166;

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("balls")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule advance_time false");
			command("gamerule spawn_mobs false");
			command("time set noon");
			command("weather clear");
			context.waitTicks(20);
			step("old spores in the recipe book", this::useOldSpores);
			step("trees behind the meadow", this::plantTrees);
			step("from a mushroom to a ball", this::film);
		}

		finish();
	}

	// Somebody who has spores from an older world

	private void useOldSpores() {
		command("recipe take @a *");
		stand(ItemStack.EMPTY);
		server(level -> level.addFreshEntity(new ItemEntity(level, 0.5, FLOOR + 0.2, 0.5, new ItemStack(SPORES, 5), 0.0, 0.0, 0.0)));
		waitUntil(level -> player().getInventory().countItem(SPORES) == 5, 60, "Nobody picked up the spores");
		context.waitTicks(15);
		photographWithHud("old-spores-picked-up");
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(10);
		// The button beside the grid. With the book the window is further to the right.
		click(114.0, 70.0);
		photographWithHud("old-spores-in-the-recipe-book");
		click(-58.0, 44.0);
		photographWithHud("old-spores-in-the-grid");
		check(onServer(level -> player().inventoryMenu.getSlot(0).getItem().is(BALL)), "The click in the recipe book made no ball");
		server(level -> player().inventoryMenu.clicked(0, 0, ContainerInput.PICKUP, player()));
		// The next one who opens the inventory sees no book again.
		click(114.0 + 77.0, 70.0);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		check(onServer(level -> player().getInventory().countItem(BALL) == 1 && player().getInventory().countItem(SPORES) == 4), "One of the spores should be a ball now");
	}

	private void click(double x, double y) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - WINDOW_WIDTH) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(4);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(6);
	}

	// The film

	private void plantTrees() {
		for (int i = 0; i < 9; i++) {
			command("place feature minecraft:%s %d %d %d".formatted(i % 3 == 1 ? "birch" : "oak", -36 + i * 9, FLOOR, 38 + i * 5 % 9));
		}
	}

	private void film() throws IOException {
		for (int take = 1; take <= TAKES; take++) {
			if (filmTake()) {
				System.out.println("PLAYTHROUGH measured: " + this.frames + " pictures in take " + take);
				return;
			}
		}

		throw new AssertionError("No film in " + TAKES + " takes");
	}

	/** Everything that a player would do. It only counts if it can be seen well. */
	private boolean filmTake() throws IOException {
		forgetPictures();
		prepareMeadow();
		stand(new ItemStack(Items.IRON_SWORD));
		int broken = 0;

		while (broken < MUSHROOMS.size() && mushlings().isEmpty()) {
			BlockPos mushroom = MUSHROOMS.get(broken++);

			for (int i = 0; i < 6; i++) {
				aim(Vec3.atBottomCenterOf(mushroom).add(0.0, 0.25, 0.0), 0.5F);
				roll();
			}

			click();
			roll(3);
			check(onServer(level -> level.getBlockState(mushroom).isAir()), "The mushroom did not break");
		}

		if (broken == 1 || mushlings().isEmpty()) {
			return false;
		}

		Mushling mushling = mushlings().getFirst();

		if (!hunt(mushling) || onServer(level -> drops(level).size() > 1)) {
			return false;
		}

		check(onServer(level -> drops(level).size() == 1 && drops(level).getFirst().getItem().is(BALL) && drops(level).getFirst().getItem().getCount() == 1), "It dropped something else");
		fetchBall();
		throwBall();
		return this.frames <= MOST_PICTURES;
	}

	/** Runs after it and hits it with the sword. */
	private boolean hunt(Mushling mushling) {
		for (int i = 0; i < 8; i++) {
			aim(middle(mushling), 0.4F);
			roll();
		}

		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);

		for (int i = 0; i < 60 && onServer(level -> mushling.isAlive()); i++) {
			aim(middle(mushling), 0.6F);

			if (context.computeOnClient(client -> client.player.getAttackStrengthScale(0.5F) >= 1.0F && client.hitResult instanceof EntityHitResult)) {
				click();
			} else {
				roll();
			}
		}

		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		return onServer(level -> !mushling.isAlive());
	}

	private void fetchBall() {
		Vec3 ball = onServer(level -> drops(level).getFirst().position());

		for (int i = 0; i < 18; i++) {
			aim(ball.add(0.0, 0.2, 0.0), 0.3F);
			roll();
		}

		context.getInput().holdKey(options -> options.keyUp);

		for (int i = 0; i < 60 && onServer(level -> player().getInventory().countItem(BALL) == 0); i++) {
			// Nobody looks straight down for that.
			if (context.computeOnClient(client -> client.player.position().subtract(ball).horizontalDistance()) > 1.5) {
				aim(ball.add(0.0, 0.2, 0.0), 0.3F);
			}

			roll();
		}

		context.getInput().releaseKey(options -> options.keyUp);
		check(onServer(level -> player().getInventory().countItem(BALL)) == 1, "Nobody picked up the ball");
	}

	private void throwBall() {
		int slot = onServer(level -> player().getInventory().findSlotMatchingItem(new ItemStack(BALL)));
		context.getInput().pressKey(options -> options.keyHotbarSlots[slot]);

		for (int i = 0; i < 14; i++) {
			turnTo(context.computeOnClient(client -> client.player.getEyePosition().add(0.0, 0.0, 10.0)), 3.0F, 0.25F);
			roll();
		}

		context.getInput().holdKey(options -> options.keyUse);
		roll();
		context.getInput().releaseKey(options -> options.keyUse);
		roll(14);

		for (int i = 0; i < 40; i++) {
			turnTo(context.computeOnClient(client -> client.player.getEyePosition().add(0.0, 0.0, 10.0)), -6.0F, 0.1F);
			roll();
		}

		server(level -> {
			check(player().getInventory().countItem(BALL) == 0 && level.getEntitiesOfClass(SporeBall.class, around()).isEmpty(), "The ball never landed");
			BlockPos player = player().blockPosition();
			long logs = BlockPos.betweenClosedStream(player.offset(-12, 0, 2), player.offset(12, 8, 20)).filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).count();
			check(logs >= 3, "Nothing grew where it landed");
		});
	}

	/** Grass with some flowers, and mushrooms on a little podzol. */
	private void prepareMeadow() {
		context.setScreen(() -> null);
		server(level -> {
			level.getEntitiesOfClass(Entity.class, around(), entity -> entity != player()).forEach(Entity::discard);
			// The same flowers in every take
			Random random = new Random(5);

			for (BlockPos pos : BlockPos.betweenClosed(-20, FLOOR, -8, 20, FLOOR + 12, 32)) {
				Block block = Blocks.AIR;

				if (pos.getY() == FLOOR) {
					double podzol = Math.pow((pos.getX() + 0.1) / 3.4, 2.0) + Math.pow((pos.getZ() - 3.0) / 2.4, 2.0) + random.nextDouble() * 0.3;
					double chance = random.nextDouble();
					level.setBlock(pos.below(), (podzol < 1.1 ? Blocks.PODZOL : Blocks.GRASS_BLOCK).defaultBlockState(), Block.UPDATE_CLIENTS);

					if (podzol > 1.5 && (Math.abs(pos.getX()) > 1 || pos.getZ() > 4)) {
						block = chance < 0.05 ? Blocks.SHORT_GRASS : chance < 0.06 ? Blocks.DANDELION : chance < 0.07 ? Blocks.AZURE_BLUET : chance < 0.075 ? Blocks.POPPY : Blocks.AIR;
					}
				}

				level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
			}

			MUSHROOMS.forEach(pos -> level.setBlock(pos, Blocks.RED_MUSHROOM.defaultBlockState(), Block.UPDATE_CLIENTS));
		});
	}

	// Who is there

	private static AABB around() {
		return new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(60.0);
	}

	private List<Mushling> mushlings() {
		return onServer(level -> level.getEntitiesOfClass(Mushling.class, around()));
	}

	/** What the mushling left behind, without the mushrooms that were broken before. */
	private static List<ItemEntity> drops(ServerLevel level) {
		return level.getEntitiesOfClass(ItemEntity.class, around(), drop -> !drop.getItem().is(Items.RED_MUSHROOM));
	}

	/** In survival mode, with this in the hand, and looking south. */
	private void stand(ItemStack hand) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(0.5, FLOOR, 0.0);
			player().getInventory().clearContent();
			player().getInventory().setItem(0, hand);
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		context.getInput().lookAt(0.0F, 20.0F);
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
	}

	/** Where the player sees it. */
	private Vec3 middle(Mushling mushling) {
		return context.computeOnClient(client -> client.level.getEntity(mushling.getId()) instanceof Entity entity ? entity.getBoundingBox().getCenter() : mushling.getBoundingBox().getCenter());
	}

	/** Turns the head a part of the way to this place. */
	private void aim(Vec3 target, float part) {
		float pitch = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
		});
		turnTo(target, pitch, part);
	}

	/** With the left button, and the picture of that moment. */
	private void click() {
		context.getInput().holdKey(options -> options.keyAttack);
		roll();
		context.getInput().releaseKey(options -> options.keyAttack);
	}

	private void roll(int ticks) {
		for (int i = 0; i < ticks; i++) {
			roll();
		}
	}

	private void roll() {
		clearToasts();
		filmOne(FILM, this.frames++);
		context.waitTick();
	}

	/** Those of the take before. */
	private void forgetPictures() throws IOException {
		context.waitTicks(10);
		this.frames = 0;
		Path folder = Files.createDirectories(FabricLoader.getInstance().getGameDir().resolve("screenshots"));

		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(file -> file.getFileName().toString().startsWith("clip-" + FILM)).toList()) {
				Files.delete(file);
			}
		}
	}
}
