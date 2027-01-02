package qualityoflife.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.apple.SilverHunger;
import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanMetal;
import qualityoflife.katana.Katanas;

/** Somebody who plays alone opens a world that the last release made, and looks at everything in it. The world comes from old-world/run.sh, which says what is where. */
public class OldWorldPlaythroughTest extends Playthrough {
	/** Somebody in this world who carries all kinds of things. */
	private static final String OWNER = "Collector0";
	private static final int LOWEST_FLOOR = 200;
	private static final int WIDTH = 128;

	/** To each side of somebody in a café, which is then completely inside. */
	private static final int CAFE_RADIUS = 36;
	/** Plants may grow while nobody looks. */
	private static final int GROWN = 30;

	private Path oldWorld;
	private int carried;
	private Vec3 cafe;
	private List<BlockState> cafeBlocks;
	private UUID barista;
	private ItemStack pan;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"old world".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		this.oldWorld = Path.of(System.getenv("OLD_WORLD"));
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
		}

		step("the old world is put in its place", () -> replace(save.getSaveDirectory()));
		List<String> screens = new ArrayList<>();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			String screen = client.gui.screen() == null ? "none" : client.gui.screen().getClass().getSimpleName();

			if (screens.isEmpty() || !screens.getLast().equals(screen)) {
				screens.add(screen);
			}
		});

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			System.out.println("PLAYTHROUGH measured: the screens until one is in the old world: " + List.copyOf(screens));
			step("everything is still in the inventory", this::lookAtInventory);
			step("old blocks", this::photographBlocks);
			step("old creatures", this::photographCreatures);
			step("old armor", this::photographArmor);
			step("old villages", this::photographVillages);
			step("the way to a cafe", this::visitCafe);
			step("new things in the inventory", this::takeNewThings);
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("the cafe is still there the second time", this::visitCafeAgain);
			step("everything is still there the second time", this::countThingsAgain);
		}

		finish();
	}

	/** What a server calls by the name of its owner belongs to whoever plays alone now, a little away from everything that burns there. */
	private void replace(Path save) throws IOException {
		try (Stream<Path> files = Files.walk(save)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(file);
			}
		}

		try (Stream<Path> files = Files.walk(this.oldWorld)) {
			for (Path file : files.toList()) {
				Files.copy(file, save.resolve(this.oldWorld.relativize(file)));
			}
		}

		UUID self = context.computeOnClient(client -> client.getGameProfile().id());
		String owner = UUIDUtil.createOfflinePlayerUUID(OWNER).toString();

		for (LevelResource folder : List.of(LevelResource.PLAYER_ADVANCEMENTS_DIR, LevelResource.PLAYER_STATS_DIR)) {
			Files.move(save.resolve(folder.id()).resolve(owner + ".json"), save.resolve(folder.id()).resolve(self + ".json"));
		}

		Path players = save.resolve(LevelResource.PLAYER_DATA_DIR.id());
		CompoundTag player = NbtIo.readCompressed(players.resolve(owner + ".dat"), NbtAccounter.unlimitedHeap());
		this.carried = player.getListOrEmpty("Inventory").size();
		ListTag pos = new ListTag();
		Stream.of(64.5, 260.0, 64.5).map(DoubleTag::valueOf).forEach(pos::add);
		player.put("Pos", pos);
		player.putInt("playerGameType", GameType.SPECTATOR.getId());
		NbtIo.writeCompressed(player, players.resolve(self + ".dat"));
	}

	private void countThings() {
		int count = onServer(level -> {
			Inventory inventory = player().getInventory();
			int things = 0;

			for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
				things += inventory.getItem(slot).isEmpty() ? 0 : 1;
			}

			return things;
		});
		check(count == this.carried && count > 30, count + " things of " + this.carried + " are there");
	}

	private void countThingsAgain() {
		countThings();
		check(onServer(level -> ItemStack.matches(player().getInventory().getItem(0), this.pan) && player().getInventory().getItem(1).is(Katanas.KATANA)), "The pan with gold or the katana is gone");
		check(onServer(level -> SilverHunger.left(player())) == SilverHunger.POINTS, "The silver hunger is gone");
	}

	/** In the place of two old things, because there is no room for more. */
	private void takeNewThings() {
		server(level -> {
			this.pan = new ItemStack(Coffee.PAN);
			this.pan.set(Coffee.PAN_METAL, new PanMetal(Map.of(Metal.GOLD_NUGGET, 12, Metal.FERRITE_DUST, 3)));
			player().getInventory().setItem(0, this.pan.copy());
			player().getInventory().setItem(1, new ItemStack(Katanas.KATANA));
			player().addEffect(new MobEffectInstance(SilverHunger.EFFECT, 100_000));
		});
	}

	private void lookAtInventory() {
		countThings();
		clearToasts();
		server(level -> player().setGameMode(GameType.SURVIVAL));
		server(level -> player().setNoGravity(true));
		context.waitTicks(5);
		context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		context.waitTicks(10);
		photographWithHud("old-world-inventory");
		context.setScreen(() -> null);
		server(level -> player().setGameMode(GameType.SPECTATOR));
	}

	private void photograph(String name, Vec3 from, Vec3 target) {
		goTo(Level.OVERWORLD, from.x, from.y, from.z);
		lookAt(target);
		clearToasts();
		photograph(name);
	}

	/** How many blocks of the mod stand in this layer of the gallery. */
	private static long count(ServerLevel level, int y) {
		return BlockPos.betweenClosedStream(0, y, 0, WIDTH - 1, y, WIDTH - 1)
				.filter(pos -> BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getNamespace().equals(QualityOfLife.MOD_ID)).count();
	}

	private void photographBlocks() {
		goTo(Level.OVERWORLD, 64.5, 260.0, 64.5);
		int y = onServer(level -> {
			for (int layer = LOWEST_FLOOR; layer < LOWEST_FLOOR + 100; layer++) {
				if (count(level, layer) > 1000) {
					return layer;
				}
			}

			throw new AssertionError("The blocks are gone");
		});
		System.out.println("PLAYTHROUGH measured: " + onServer(level -> count(level, y)) + " blocks of the mod in the gallery at " + y);

		for (int i = 0; i < 4; i++) {
			photograph("old-world-blocks-" + i, new Vec3(16 + i * 32, y + 11, -5), new Vec3(16 + i * 32, y, 9));
		}
	}

	/** The floors above them make it dark there. */
	private void photographCreatures() {
		command("effect give @p minecraft:night_vision infinite 0 true");

		for (int i = 0; i < 4; i++) {
			photograph("old-world-creatures-" + i, new Vec3(16 + i * 32, LOWEST_FLOOR + 5.5, 34), new Vec3(16 + i * 32, LOWEST_FLOOR, 22));
		}

		photograph("old-world-villagers", new Vec3(104, LOWEST_FLOOR + 12, 15), new Vec3(104, LOWEST_FLOOR + 9, 3));
		command("effect clear @p minecraft:night_vision");
	}

	private void photographArmor() {
		photograph("old-world-armor", new Vec3(332, 254, 79), new Vec3(332, 251, 67));
	}

	private void photographVillages() throws IOException {
		for (String line : Files.readAllLines(this.oldWorld.resolveSibling("files").resolve("places.txt"))) {
			String[] words = line.split(" ");

			if (words[0].endsWith("_village")) {
				int x = (Integer.parseInt(words[2]) + Integer.parseInt(words[4])) * 8 + 8;
				int z = (Integer.parseInt(words[3]) + Integer.parseInt(words[5])) * 8 + 8;
				goTo(Level.OVERWORLD, x, 200.0, z - 40);
				int ground = onServer(level -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
				photograph("old-world-" + words[0].replace('_', '-'), new Vec3(x, ground + 24, z - 34), new Vec3(x, ground, z));
			}
		}
	}

	private void visitCafe() {
		Vec3 from = onServer(level -> player().position());
		command("execute as @p at @s run teleport cafe");
		waitUntil(level -> player().position().distanceTo(from) > 100.0, 200, "Nobody came to a café");
		context.waitTicks(60);
		clearToasts();
		photograph("old-world-cafe");
		server(level -> {
			this.cafe = player().position();
			this.cafeBlocks = cafeBlocks(level);
			List<UUID> baristas = baristas(level);
			check(baristas.size() == 1, baristas.size() + " baristas work in the café");
			this.barista = baristas.getFirst();
		});
	}

	private void visitCafeAgain() {
		goTo(Level.OVERWORLD, this.cafe.x, this.cafe.y, this.cafe.z);
		clearToasts();
		photograph("old-world-cafe-again");
		int changed = onServer(level -> {
			check(baristas(level).equals(List.of(this.barista)), "The barista is gone");
			List<BlockState> blocks = cafeBlocks(level);
			return (int) IntStream.range(0, blocks.size()).filter(i -> blocks.get(i) != this.cafeBlocks.get(i)).count();
		});
		System.out.println("PLAYTHROUGH measured: " + changed + " of " + this.cafeBlocks.size() + " blocks around the café are not as before");
		check(changed <= GROWN, changed + " blocks of the café are not as before");
	}

	private List<BlockState> cafeBlocks(ServerLevel level) {
		BlockPos middle = BlockPos.containing(this.cafe);
		return BlockPos.betweenClosedStream(middle.offset(-CAFE_RADIUS, -4, -CAFE_RADIUS), middle.offset(CAFE_RADIUS, 24, CAFE_RADIUS)).map(level::getBlockState).toList();
	}

	private List<UUID> baristas(ServerLevel level) {
		return level.getEntitiesOfClass(Villager.class, AABB.ofSize(this.cafe, CAFE_RADIUS * 2, 60, CAFE_RADIUS * 2), villager -> villager.getVillagerData().profession().is(Barista.PROFESSION))
				.stream().map(Villager::getUUID).toList();
	}
}
