package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.GunpowderFuseBlock;
import qualityoflife.ferrite.Ferrite;

/** Films how thermite sets off other thermite, in a real cherry grove. */
public class ThermiteFilmTest extends Playthrough {
	/** So many pictures of a clip on one sheet, or the computer that puts them together has too little memory. */
	private static final int PART = 120;
	private BlockPos base = BlockPos.ZERO;
	private List<BlockPos> longRow = List.of();
	private String clip;
	private int frame;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("weather clear");
			command("recipe give @a *");
			context.waitTicks(150);
			step("a grove", this::findGrove);
			step("the blocks", this::photographBlocks);
			step("only gunpowder lights it", this::clickOnIt);
			step("a row", () -> filmRow("ferrite-row", false));
			step("a row from the side", () -> filmRow("ferrite-side", true));
			step("a vein", this::filmVein);
			step("lava", this::filmLava);
			step("a hill", this::filmHill);
			step("while nobody is there", this::leaveItAlone);
			step("before the world is closed", this::lightLongRow);
			save = singleplayer.getWorldSave();
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("after it was opened again", this::finishLongRow);
		}

		finish();
	}

	private BlockPos at(int x, int y, int z) {
		return base.offset(x, y, z);
	}

	private Vec3 spot(double x, double y, double z) {
		return new Vec3(base.getX() + x, base.getY() + y, base.getZ() + z);
	}

	/** The flattest place of a big grove. */
	private void findGrove() {
		goTo(Level.OVERWORLD, 2870, 160, 4262);
		server(level -> {
			int best = Integer.MAX_VALUE;

			for (int cx = 2870 - 72; cx <= 2870 + 72; cx += 4) {
				for (int cz = 4262 - 72; cz <= 4262 + 72; cz += 4) {
					int low = 999;
					int high = -999;
					int sum = 0;
					int count = 0;

					for (int x = -12; x <= 12; x += 4) {
						for (int z = -8; z <= 20; z += 4) {
							int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, cx + x, cz + z);

							// A trunk or leaves, and not the ground.
							while (!level.getBlockState(new BlockPos(cx + x, y - 1, cz + z)).is(Blocks.GRASS_BLOCK) && y > 60) {
								y--;
							}

							low = Math.min(low, y);
							high = Math.max(high, y);
							sum += y;
							count++;
						}
					}

					BlockPos middle = new BlockPos(cx, Math.round((float) sum / count), cz);

					if (high - low < best && low > 62 && level.getBiome(middle).is(Biomes.CHERRY_GROVE)) {
						best = high - low;
						base = middle;
					}
				}
			}

			System.out.println("PLAYTHROUGH measured: the place is " + base + ", its ground differs by " + best);
		});
		check(!base.equals(BlockPos.ZERO), "No grove");
	}

	private void clear() {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(base.getX() + 0.5, base.getY() + 6.0, base.getZ() - 4.0);

			// First what hangs on other things.
			for (int y = 22; y >= -4; y--) {
				for (int x = -14; x <= 14; x++) {
					for (int z = -12; z <= 22; z++) {
						Block block = y >= 0 ? Blocks.AIR : y == -1 ? Blocks.GRASS_BLOCK : Blocks.DIRT;
						level.setBlock(at(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
					}
				}
			}
		});
		command("kill @e[type=item]");
		context.waitTicks(30);
		world.getConnection().waitForChunksRender();
	}

	private void stand(double x, double y, double z, ItemStack stack) {
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().teleportTo(base.getX() + x, base.getY() + y, base.getZ() + z);
			player().setItemInHand(InteractionHand.MAIN_HAND, stack);
		});
		context.waitTicks(10);
		world.getConnection().waitForChunksRender();
		clearToasts();
	}

	private static void put(ServerLevel level, BlockPos pos, Block block) {
		level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Turns the eyes slowly from one thing to another while it films. */
	private void filmTurning(String name, int ticks, int still, int turn, Vec3 from, Vec3 to) {
		for (int tick = 0; tick < ticks; tick++) {
			double part = Math.clamp((tick - still) / (double) turn, 0.0, 1.0);
			part = part * part * (3.0 - 2.0 * part);
			lookAt(from.lerp(to, part));
			filmTick(name, tick);
		}

		context.waitTicks(20);
	}

	/** Only every other one, because it takes long to save them all. */
	private void filmTick(String name, int tick) {
		if (tick % 2 == 0) {
			filmOne(part(name, tick / 2), tick / 2 % PART);
		}

		context.waitTick();
	}

	private static String part(String name, int number) {
		return name + "-" + (char) ('a' + number / PART);
	}

	/** In the hand, in the inventory and in the grass. */
	private void photographBlocks() {
		command("time set 6000");
		clear();
		List<Block> blocks = List.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Ferrite.THERMITE);

		for (Block block : blocks) {
			stand(0.5, 0.0, 0.5, new ItemStack(block, 16));
			lookAt(spot(0.5, 1.2, 8.0));
			context.waitTicks(10);
			photographWithHud("ferrite-hand-" + BuiltInRegistries.BLOCK.getKey(block).getPath().replace('_', '-'));
		}

		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().getInventory().clearContent();
			List<Item> items = List.of(Ferrite.FERRITE.asItem(), Ferrite.IRON_FERRITE.asItem(), Ferrite.THERMITE.asItem(), Items.TUFF, Items.DEEPSLATE_IRON_ORE, Items.GILDED_BLACKSTONE);

			for (int i = 0; i < items.size(); i++) {
				player().getInventory().setItem(i, new ItemStack(items.get(i), 64));
			}

			// Three walls, and what they look like beside other stones.
			for (int i = 0; i < 36; i++) {
				put(level, at(5 - i % 12, i / 12, 7), i % 12 > 8 ? i % 12 == 9 ? Blocks.TUFF : i % 12 == 10 ? Blocks.DEEPSLATE : Blocks.GILDED_BLACKSTONE : blocks.get(i % 12 / 3));
			}
		});
		context.waitTicks(5);
		clearToasts();
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitForScreen(InventoryScreen.class);
		double[] slot = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + 8 + 2 * 18 + 8) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + 150) * scale};
		});
		context.getInput().setCursorPos(slot[0], slot[1]);
		context.waitTicks(5);
		photographWithHud("ferrite-inventory");
		context.setScreen(() -> null);
		lookAt(spot(0.0, 1.4, 7.0));
		photograph("ferrite-blocks");
		server(level -> player().getInventory().clearContent());
	}

	/** With flint and steel and a fire charge nothing happens but the words. */
	private void clickOnIt() {
		command("time set 6000");
		clear();
		server(level -> put(level, at(0, 0, 2), Ferrite.THERMITE));

		for (Item item : List.of(Items.FLINT_AND_STEEL, Items.FIRE_CHARGE)) {
			ActionBar.text = "";
			stand(0.5, 0.0, 0.3, new ItemStack(item));
			lookAt(spot(0.5, 0.6, 2.0));
			context.waitTicks(5);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			check(ActionBar.text.equals("Only gunpowder, lava or burning thermite lights it"), "With " + item + " it says " + ActionBar.text);
			photographWithHud("ferrite-words-" + BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', '-'));
			check(onServer(level -> level.getBlockState(at(0, 0, 2)).is(Ferrite.THERMITE) && level.getBlockState(at(0, 1, 2)).isAir()), "It burns");
		}
	}

	private void use(ItemStack stack, Vec3 target) {
		server(level -> player().setItemInHand(InteractionHand.MAIN_HAND, stack));
		lookAt(target);
		roll(8);
		context.getInput().pressKey(options -> options.keyUse);
		roll(5);
	}

	private void roll(int ticks) {
		for (int i = 0; i < ticks; i++) {
			filmOne(part(clip, frame), frame % PART);
			frame++;
			context.waitTick();
		}
	}

	/** Somebody pours gunpowder to one end of a row and lights it. Once with their own eyes, and once from the side. */
	private void filmRow(String name, boolean isFromTheSide) {
		command("time set 9000");
		clear();
		List<BlockPos> row = new ArrayList<>();
		server(level -> {
			for (int x = 0; x <= 8; x++) {
				row.add(at(x, 0, x < 5 ? 5 : 6));
			}

			row.add(at(4, 0, 6));
			row.forEach(pos -> put(level, pos, Ferrite.THERMITE));
		});
		clip = name;
		frame = 0;
		stand(-2.2, 0.0, 2.6, new ItemStack(Items.GUNPOWDER, 16));

		if (isFromTheSide) {
			context.runOnClient(client -> SideCamera.put(client, spot(3.4, 2.6, -1.0), spot(3.0, 0.3, 5.0)));
			context.waitTicks(3);
		}

		for (int x = -1; x >= -3; x--) {
			use(new ItemStack(Items.GUNPOWDER, 16 + x), spot(x + 0.5, 0.0, 5.5));
		}

		use(new ItemStack(Items.FLINT_AND_STEEL), spot(-2.5, 0.03, 5.5));

		for (int tick = 0; tick < 215; tick++) {
			if (!isFromTheSide) {
				double part = Math.clamp(tick / 90.0, 0.0, 1.0);
				lookAt(spot(-2.5, 0.0, 5.5).lerp(spot(5.0, 0.4, 5.8), part * part * (3.0 - 2.0 * part)));
			}

			roll(1);
		}

		context.runOnClient(SideCamera::remove);
		context.waitTicks(20);
		long left = onServer(level -> row.stream().filter(pos -> !level.getFluidState(pos).isSource()).count());
		check(left == 0, left + " blocks of the row are no lava");
	}

	/** In a trench, so that the lava stays there. */
	private List<BlockPos> longRow() {
		clear();
		List<BlockPos> row = new ArrayList<>();
		server(level -> {
			for (int x = -13; x <= 13; x++) {
				row.add(at(x, -2, 8));
				row.add(at(x, -2, 10));
			}

			row.add(at(13, -2, 9));
			row.forEach(pos -> put(level, pos, Ferrite.THERMITE));
			level.setBlockAndUpdate(at(-13, -1, 8), Dynamite.GUNPOWDER_FUSE.defaultBlockState());
			GunpowderFuseBlock.ignite(level, at(-13, -1, 8));
		});
		return row;
	}

	private long burned(List<BlockPos> row) {
		return onServer(level -> row.stream().filter(pos -> level.getFluidState(pos).isSource()).count());
	}

	/** So far away that the land is no longer loaded. */
	private void leaveItAlone() {
		List<BlockPos> row = longRow();
		context.waitTicks(100);
		goTo(Level.OVERWORLD, base.getX() + 2000, 200, base.getZ());
		waitUntil(level -> !level.isLoaded(base), 400, "The land is still loaded");
		context.waitTicks(200);
		goTo(Level.OVERWORLD, base.getX(), base.getY() + 6, base.getZ());
		long before = burned(row);
		context.waitTicks(12 * row.size());
		System.out.println("PLAYTHROUGH measured: " + before + " of " + row.size() + " were lava when somebody came back, and then " + burned(row));
		check(before < row.size() && burned(row) == row.size(), "Only " + burned(row) + " of " + row.size() + " are lava");
	}

	private void lightLongRow() {
		longRow = longRow();
		context.waitTicks(100);
		System.out.println("PLAYTHROUGH measured: " + burned(longRow) + " of " + longRow.size() + " are lava when the world is closed");
	}

	private void finishLongRow() {
		long before = burned(longRow);
		context.waitTicks(12 * longRow.size());
		System.out.println("PLAYTHROUGH measured: " + before + " were lava when it was opened again, and then " + burned(longRow));
		check(before < longRow.size() && burned(longRow) == longRow.size(), "Only " + burned(longRow) + " of " + longRow.size() + " are lava");
	}

	private static int front(int x, int y) {
		return 6 + (int) Math.round(0.7 + 0.8 * Math.sin(x * 0.9 + y * 0.7) + y * 0.12);
	}

	private List<BlockPos> vein() {
		List<BlockPos> vein = new ArrayList<>();

		for (String path : List.of("-6,0URRURRURRDRRURRR", "-2,2DRRDRRR", "0,3UURURR")) {
			int letters = path.indexOf(path.contains("U") && path.indexOf('U') < 6 ? 'U' : 'D');
			String[] start = path.substring(0, letters).split(",");
			int x = Integer.parseInt(start[0]);
			int y = Integer.parseInt(start[1]);
			vein.add(at(x, y, front(x, y)));

			for (char way : path.substring(letters).toCharArray()) {
				int oldX = x;
				int oldY = y;
				x += way == 'R' ? 1 : 0;
				y += way == 'U' ? 1 : way == 'D' ? -1 : 0;
				int deeper = Math.max(front(x, y), front(oldX, oldY));
				vein.add(at(oldX, oldY, deeper));
				vein.add(at(x, y, deeper));
				vein.add(at(x, y, front(x, y)));
			}
		}

		return vein;
	}

	/** A vein through a wall of ferrite, lit with gunpowder, flint and steel. */
	private void filmVein() {
		command("time set 9000");
		clear();
		List<BlockPos> vein = vein();
		server(level -> {
			for (int x = -11; x <= 11; x++) {
				int height = (int) Math.round(8.4 - 0.045 * x * x + 0.9 * Math.sin(x * 1.3));

				for (int y = 0; y < height; y++) {
					for (int z = front(x, y); z <= 12; z++) {
						put(level, at(x, y, z), Ferrite.FERRITE);
					}
				}
			}

			vein.forEach(pos -> put(level, pos, Ferrite.THERMITE));

			for (int[] iron : new int[][] {{-9, 2}, {-9, 3}, {-4, 5}, {7, 0}, {8, 1}, {8, 2}}) {
				put(level, at(iron[0], iron[1], front(iron[0], iron[1])), Ferrite.IRON_FERRITE);
			}

			for (int z = 1; z < front(-6, 0); z++) {
				put(level, at(-6, 0, z), Dynamite.GUNPOWDER_FUSE);
			}
		});
		stand(-4.0, 0.0, -2.0, new ItemStack(Items.FLINT_AND_STEEL));
		Vec3 fuse = spot(-5.5, 0.03, 1.5);
		Vec3 wall = spot(-0.5, 2.9, 7.0);
		lookAt(wall);
		photograph("ferrite-wall");
		lookAt(fuse);
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		filmTurning("ferrite-vein", 290, 12, 30, fuse, wall);
		long left = onServer(level -> vein.stream().filter(pos -> !level.getFluidState(pos).is(FluidTags.LAVA)).distinct().count());
		check(left == 0, left + " blocks of the vein are no lava");
		photograph("ferrite-wall-after");
	}

	/** A bucket of lava beside a row of it. */
	private void filmLava() {
		command("time set 9000");
		clear();
		List<BlockPos> row = new ArrayList<>();
		server(level -> {
			for (int x = 1; x <= 9; x++) {
				row.add(at(x, 0, 3));
			}

			for (int y = 1; y <= 3; y++) {
				row.add(at(9, y, 3));
			}

			for (int x = 8; x >= 5; x--) {
				row.add(at(x, 3, 3));
			}

			row.forEach(pos -> put(level, pos, Ferrite.THERMITE));

			for (int x = -2; x <= 0; x++) {
				for (int z = -2; z <= 0; z++) {
					put(level, at(x, 0, z), Ferrite.FERRITE);
				}
			}
		});
		stand(-0.3, 1.0, 0.2, new ItemStack(Items.LAVA_BUCKET));
		Vec3 ground = spot(0.5, 0.0, 3.5);
		lookAt(ground);
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		filmTurning("ferrite-lava", 240, 10, 25, ground, spot(4.6, 1.5, 3.5));
		long left = onServer(level -> row.stream().filter(pos -> !level.getFluidState(pos).is(FluidTags.LAVA)).count());
		check(left == 0, left + " blocks of the row are no lava");
	}

	/** Hundreds at once, at dusk. */
	private void filmHill() {
		command("time set 12600");
		clear();
		List<BlockPos> hill = new ArrayList<>();
		server(level -> {
			for (int x = -7; x <= 7; x++) {
				for (int z = -7; z <= 7; z++) {
					for (int y = 0; y <= 7; y++) {
						if (x * x + z * z + y * y * 1.25 < 44.0 + 5.0 * Math.sin(x * 1.1 + z * 0.8)) {
							hill.add(at(x, y, z + 11));
						}
					}
				}
			}

			hill.forEach(pos -> put(level, pos, Ferrite.THERMITE));

			for (int z = 0; level.getBlockState(at(-3, 0, z)).isAir(); z++) {
				put(level, at(-3, 0, z), Dynamite.GUNPOWDER_FUSE);
			}
		});
		System.out.println("PLAYTHROUGH measured: the hill has " + hill.size() + " blocks");
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(base.getX() - 6.5, base.getY() + 6.5, base.getZ() - 5.0);
		});
		context.waitTicks(10);
		lookAt(spot(0.0, 1.8, 10.0));
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		server(level -> GunpowderFuseBlock.ignite(level, at(-3, 0, 0)));

		for (int tick = 0; tick < 340; tick++) {
			filmTick("ferrite-hill", tick);
		}

		context.waitTicks(20);
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
		long left = onServer(level -> hill.stream().filter(pos -> level.getBlockState(pos).is(Ferrite.THERMITE) || level.getBlockState(pos).is(Ferrite.BURNING_THERMITE)).count());
		check(left == 0, left + " blocks of the hill did not burn");
	}
}
