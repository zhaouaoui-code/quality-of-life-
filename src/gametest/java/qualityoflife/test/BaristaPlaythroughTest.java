package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;

/** A villager becomes a barista, trades, works, and is carried away in a bucket of the mod "Villagers and Buckets", which the build adds for this. */
public class BaristaPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	/** Where the barista stands, with the press beside it. */
	private static final Vec3 POST = new Vec3(0.5, FLOOR, 2.5);
	private static final BlockPos PRESS = new BlockPos(1, FLOOR, 2);
	private static final List<ResourceKey<VillagerType>> TYPES = List.of(VillagerType.SAVANNA, VillagerType.PLAINS, VillagerType.DESERT, VillagerType.JUNGLE,
			VillagerType.SNOW, VillagerType.SWAMP, VillagerType.TAIGA);
	private static final Item LIGHT_COFFEE = Coffee.DRINKS.get(Roast.LIGHT);

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("barista")) {
			return;
		}

		this.context = context;
		TestWorldSave save;
		String[] carried = {null};

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("fillbiome -24 -64 -24 24 -40 24 savanna");
			command("difficulty normal");
			context.waitTicks(5);
			step("getting the job", this::getTheJob);
			step("from all sides", this::photographBarista);
			step("all villages", this::photographTypes);
			step("zombies and children", this::photographZombies);
			step("trading", this::trade);
			step("the trades of a master", this::photographMaster);
			step("working", this::work);
			step("no raids in a café", this::bringBadOmen);
			step("in a bucket and out again", this::carry);
			step("leaving with a full bucket", () -> carried[0] = fillBucket());
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back with a full bucket", () -> comeBack(carried[0]));
		}

		finish();
	}

	// The place

	/** Savanna grass in the morning, with nothing on it. */
	private void clear() {
		context.setScreen(() -> null);
		command("time set 3000");
		command("weather clear");
		command("fill -14 " + FLOOR + " -12 14 " + (FLOOR + 8) + " 14 air");
		// It turns into dirt below a wall.
		command("fill -14 " + (FLOOR - 1) + " -12 14 " + (FLOOR - 1) + " 14 grass_block");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(BlockPos.ZERO.atY(FLOOR)).inflate(60.0), entity -> entity != player()).forEach(Entity::discard));
		context.waitTicks(3);
	}

	/** A wall of coffee wood behind the place, and the press on a log. */
	private void stall() {
		clear();
		command("fill -3 " + FLOOR + " 5 4 " + (FLOOR + 2) + " 5 quality_of_life:coffee_planks");
		command("fill -3 " + FLOOR + " 5 -3 " + (FLOOR + 2) + " 5 quality_of_life:coffee_log");
		command("fill 4 " + FLOOR + " 5 4 " + (FLOOR + 2) + " 5 quality_of_life:coffee_log");
		command("fill -3 " + (FLOOR + 3) + " 5 4 " + (FLOOR + 3) + " 5 quality_of_life:coffee_slab");
		command("setblock 1 " + FLOOR + " 2 quality_of_life:stripped_coffee_log");
		command("setblock 1 " + (FLOOR + 1) + " 2 quality_of_life:french_press[facing=north]");
	}

	/** Walls that nobody sees, around these blocks. */
	private void pen(int fromX, int toX, int z) {
		command("fill " + (fromX - 1) + " " + FLOOR + " " + (z - 1) + " " + (toX + 1) + " " + (FLOOR + 1) + " " + (z + 1) + " barrier keep");
		command("fill " + fromX + " " + FLOOR + " " + z + " " + toX + " " + (FLOOR + 1) + " " + z + " air replace barrier");
	}

	/** In survival mode, with these in the first places of the hotbar. */
	private void stand(double x, double z, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR, z);
			player().getInventory().clearContent();

			for (int i = 0; i < hotbar.length; i++) {
				player().getInventory().setItem(i, hotbar[i]);
			}
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(10);
	}

	private void watch(Vec3 camera, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(camera.x, camera.y - 1.62, camera.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(5);
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			clearToasts();
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	/** New recipes and advancements would cover the pictures. */
	private void clearToasts() {
		context.runOnClient(client -> client.gui.toastManager().clear());
	}

	/** Looks to the north, and does nothing by itself. */
	private Villager barista(ServerLevel level, Vec3 pos, int villagerLevel) {
		Villager barista = Barista.create(level, BlockPos.containing(pos), Direction.NORTH);
		barista.setVillagerData(barista.getVillagerData().withLevel(villagerLevel));
		barista.setNoAi(true);
		level.addFreshEntityWithPassengers(barista);
		return barista;
	}

	private static List<Villager> villagers(ServerLevel level) {
		return level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.ZERO.atY(FLOOR)).inflate(60.0));
	}

	private static boolean worksAt(ServerLevel level, Villager villager, BlockPos press) {
		return villager.getVillagerData().profession().is(Barista.PROFESSION)
				&& villager.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), press));
	}

	private void waitFor(Villager villager, Predicate<ServerLevel> condition, int ticks, String problem) {
		try {
			waitUntil(condition, ticks, problem);
		} catch (AssertionError wrong) {
			throw new AssertionError(problem + ": " + onServer(level -> villager.getVillagerData() + " at " + villager.position() + ", " + villager.getBrain().getActiveActivities() + ", job at "
					+ villager.getBrain().getMemory(MemoryModuleType.JOB_SITE) + ", worked " + villager.getBrain().getMemory(MemoryModuleType.LAST_WORKED_AT_POI) + ", removed " + villager.isRemoved()));
		}
	}

	// How it looks

	/** Someone puts a press down, and a villager without a job takes it. */
	private void getTheJob() {
		stall();
		command("setblock 1 " + (FLOOR + 1) + " 2 air");
		pen(-3, 0, 2);
		Villager villager = onServer(level -> {
			Villager jobless = spawn(level, EntityTypes.VILLAGER, new Vec3(-2.0, FLOOR, 2.5), 180.0F);
			jobless.setVillagerData(jobless.getVillagerData().withType(level.registryAccess(), VillagerType.SAVANNA));
			return jobless;
		});
		watch(new Vec3(-0.4, FLOOR + 1.9, -1.1), new Vec3(-0.4, FLOOR + 1.0, 2.5));
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;
		String clip = "barista-gets-the-job";
		roll(clip, 16);
		command("setblock 1 " + (FLOOR + 1) + " 2 quality_of_life:french_press[facing=north]");
		boolean works = false;

		for (int i = 0; i < 300 && !works; i++) {
			roll(clip, 1);
			context.waitTick();
			works = onServer(level -> worksAt(level, villager, PRESS.above()));
		}

		roll(clip, 50);
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(works, "It is still " + onServer(level -> villager.getVillagerData().toString()));
		// Until the green stars are gone.
		context.waitTicks(40);
	}

	private void photographBarista() {
		stall();
		server(level -> barista(level, POST, 1));
		Vec3 middle = POST.add(0.3, 1.1, 0.0);

		for (Map.Entry<String, Vec3> side : Map.of("front", new Vec3(0.3, 1.6, -2.3), "side", new Vec3(-2.3, 1.5, -0.3), "half-side", new Vec3(-1.5, 1.8, -1.8)).entrySet()) {
			watch(POST.add(side.getValue()), middle);
			photograph("barista-" + side.getKey());
		}

		watch(POST.add(0.0, 1.75, -1.2), POST.add(0.0, 1.65, 0.0));
		photograph("barista-face");
		clear();
		server(level -> barista(level, POST, 1));
		watch(POST.add(0.8, 1.8, 2.1), POST.add(0.0, 1.0, 0.0));
		photograph("barista-back");
	}

	/** They wear what is usual in their village below the apron. */
	private void photographTypes() {
		clear();
		server(level -> {
			for (int i = 0; i < TYPES.size(); i++) {
				Villager barista = barista(level, new Vec3(-3.5 + i * 1.3, FLOOR, 2.5), i % 5 + 1);
				barista.setPos(-3.5 + i * 1.3, FLOOR, 2.5);
				barista.setVillagerData(barista.getVillagerData().withType(level.registryAccess(), TYPES.get(i)));
			}
		});
		watch(new Vec3(0.4, FLOOR + 1.9, -1.9), new Vec3(0.4, FLOOR + 1.0, 2.5));
		photograph("barista-of-all-villages");
	}

	private void photographZombies() {
		clear();
		// Little roofs, because they burn in the sun.
		command("fill -4 " + (FLOOR + 6) + " 1 5 " + (FLOOR + 6) + " 4 oak_slab");
		server(level -> {
			VillagerData data = Barista.create(level, BlockPos.containing(POST), Direction.NORTH).getVillagerData();

			for (boolean baby : new boolean[] {false, true}) {
				ZombieVillager zombie = spawn(level, EntityTypes.ZOMBIE_VILLAGER, new Vec3(baby ? 0.9 : -0.9, FLOOR, 2.5), 180.0F);
				zombie.setVillagerData(data);
				zombie.setBaby(baby);
				zombie.setNoAi(true);
				Villager villager = barista(level, POST, 1);
				villager.setPos(baby ? 1.9 : -2.3, FLOOR, 2.5);
				villager.setBaby(baby);
			}
		});
		watch(new Vec3(0.0, FLOOR + 1.6, -0.9), new Vec3(0.0, FLOOR + 1.0, 2.5));
		photograph("barista-zombies-and-children");
	}

	// Trading

	/** Moves the mouse to a place of the trading window. */
	private void pointAt(double x, double y) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 276) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
	}

	private void click(String clip, double x, double y) {
		pointAt(x, y);
		roll(clip, 5);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		roll(clip, 9);
	}

	private static List<String> names(List<MerchantOffer> offers) {
		return offers.stream().map(offer -> offer.getCostA() + " for " + offer.getResult()).toList();
	}

	private void openTrades() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(MerchantScreen.class);
		context.waitTicks(5);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
		String title = context.computeOnClient(client -> client.gui.screen().getTitle().getString());
		check(title.equals("Barista"), "The window says " + title);
	}

	private void closeTrades() {
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	/** With the mouse: sells berries and buys a coffee. */
	private void trade() {
		stall();
		Villager barista = onServer(level -> barista(level, POST, 1));
		stand(0.5, 0.1, POST.add(0.0, 1.35, 0.0), new ItemStack(Coffee.BEANS.get(Roast.BERRY), 24), new ItemStack(Items.EMERALD, 3));
		clearToasts();
		photographWithHud("barista-from-the-customer");
		openTrades();
		photographWithHud("barista-trading-window");
		int coffee = onServer(level -> barista.getOffers().stream().map(offer -> offer.getResult().getItem()).toList().indexOf(LIGHT_COFFEE));
		check(coffee >= 0, "There is no coffee among " + onServer(level -> names(barista.getOffers())));
		this.frames = 0;
		String clip = "barista-trading";
		roll(clip, 8);

		// Everything at once: 24 berries are 2 emeralds, and with the 3 that is enough for 2 coffees.
		for (int offer : new int[] {1 - coffee, coffee}) {
			click(clip, 40.0, 28.0 + 20.0 * offer);
			click(clip, 228.0, 45.0);
			click(clip, 228.0, 45.0);
			// The first places of the inventory.
			click(clip, offer == coffee ? 134.0 : 116.0, 92.0);
		}

		pointAt(0.0, -20.0);
		roll(clip, 12);
		photographWithHud("barista-after-trading");
		server(level -> check(player().getInventory().countItem(LIGHT_COFFEE) == 2 && player().getInventory().countItem(Coffee.BEANS.get(Roast.BERRY)) == 0,
				"They have " + player().getInventory().countItem(LIGHT_COFFEE) + " coffees and " + player().getInventory().countItem(Coffee.BEANS.get(Roast.BERRY)) + " berries"));
		closeTrades();
	}

	private void photographMaster() {
		stall();
		Villager barista = onServer(level -> {
			Villager master = barista(level, POST, 1);
			var offers = master.getOffers();

			for (int villagerLevel = 2; villagerLevel <= 5; villagerLevel++) {
				Villager other = barista(level, POST, villagerLevel);
				offers.addAll(other.getOffers());
				other.discard();
			}

			master.setVillagerData(master.getVillagerData().withLevel(5));
			master.setVillagerXp(250);
			return master;
		});
		context.waitTicks(5);
		stand(0.5, 0.1, POST.add(0.0, 1.35, 0.0), new ItemStack(Items.EMERALD, 64));
		openTrades();
		photographWithHud("barista-master-trading-window");
		pointAt(40.0, 60.0);

		for (int i = 0; i < 8; i++) {
			context.getInput().scroll(-1.0);
		}

		pointAt(-20.0, -20.0);
		photographWithHud("barista-master-trading-window-below");
		System.out.println("PLAYTHROUGH measured: a master trades " + onServer(level -> names(barista.getOffers())));
		closeTrades();
	}

	/** In the morning they work, and have everything again. */
	private void work() {
		stall();
		pen(0, 0, 2);
		Villager barista = onServer(level -> {
			Villager worker = barista(level, POST, 1);
			worker.setNoAi(false);
			worker.getOffers().forEach(MerchantOffer::setToOutOfStock);
			return worker;
		});
		watch(POST.add(-1.0, 1.9, -2.3), POST.add(0.4, 1.0, 0.0));
		waitFor(barista, level -> worksAt(level, barista, PRESS.above()), 400, "It doesn't find the press");
		waitFor(barista, level -> barista.getBrain().hasMemoryValue(MemoryModuleType.LAST_WORKED_AT_POI), 3000, "It doesn't work");
		context.getInput().pressKey(InputConstants.KEY_F1);
		film("barista-at-work", 60, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		waitFor(barista, level -> barista.getOffers().stream().noneMatch(MerchantOffer::isOutOfStock), 1000, "It doesn't restock");
	}

	private void bringBadOmen() {
		clear();
		command("setblock 1 " + FLOOR + " 2 quality_of_life:french_press");
		pen(0, 0, 2);
		Villager barista = onServer(level -> {
			Villager worker = barista(level, POST, 1);
			worker.setNoAi(false);
			return worker;
		});
		stand(0.5, -1.5, POST);
		waitFor(barista, level -> worksAt(level, barista, PRESS), 400, "It doesn't find the press");
		command("effect give @p bad_omen 1000");
		context.waitTicks(60);
		check(onServer(level -> player().hasEffect(MobEffects.BAD_OMEN) && !player().hasEffect(MobEffects.RAID_OMEN)), "A raid would start in a café");
		// To be sure that this finds raids at all.
		command("setblock -3 " + FLOOR + " 2 lectern");
		pen(-2, -2, 2);
		Villager librarian = onServer(level -> spawn(level, EntityTypes.VILLAGER, new Vec3(-1.5, FLOOR, 2.5), 180.0F));
		waitFor(librarian, level -> librarian.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) && player().hasEffect(MobEffects.RAID_OMEN), 600, "There is no raid in a village either");
		command("effect clear @p");
	}

	// In a bucket

	private static String describe(Villager villager) {
		return villager.getUUID() + " " + villager.getVillagerData().profession().getRegisteredName() + " " + villager.getVillagerData().level() + " " + villager.getVillagerXp() + " "
				+ villager.getOffers().stream().map(offer -> offer.getCostA() + " for " + offer.getResult() + " " + offer.getUses()).collect(Collectors.joining(", "));
	}

	/** One that has traded already. */
	private String traded() {
		return onServer(level -> {
			Villager barista = barista(level, POST, 2);
			barista.setVillagerXp(25);
			barista.getOffers().getFirst().increaseUses();
			return describe(barista);
		});
	}

	private void checkHolding(String name) {
		String seen = context.computeOnClient(client -> client.player.getMainHandItem().getHoverName().getString());
		check(seen.equals(name), "They hold a " + seen + " instead of a " + name);
	}

	private void checkOut(String before) {
		server(level -> {
			check(villagers(level).size() == 1, "There are " + villagers(level).size() + " villagers");
			check(describe(villagers(level).getFirst()).equals(before), "It changed from " + before + " to " + describe(villagers(level).getFirst()));
		});
	}

	private void carry() {
		check(FabricLoader.getInstance().isModLoaded("villagers_and_buckets"), "The mod with the buckets is not there");
		check(BuiltInRegistries.ITEM.getValue(QualityOfLife.id("villager_bucket")) != Items.AIR, "The old bucket is gone");
		stall();
		String before = traded();
		stand(0.5, -0.1, POST.add(0.0, 1.3, 0.0), new ItemStack(Items.BUCKET));
		this.frames = 0;
		clearToasts();
		String clip = "barista-in-a-bucket";
		roll(clip, 14);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 24);
		photographWithHud("barista-in-the-bucket");
		checkHolding("Barista Villager Bucket");
		check(onServer(level -> villagers(level).isEmpty()), "It is still there");
		lookAt(new Vec3(-0.7, FLOOR, 2.3));
		roll(clip, 10);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 10);
		lookAt(new Vec3(-0.5, FLOOR + 1.3, 2.5));
		roll(clip, 24);
		checkHolding("Bucket");
		checkOut(before);
		// It looks for a press again when it can think.
		Villager barista = onServer(level -> villagers(level).getFirst());
		server(level -> barista.setNoAi(false));
		waitFor(barista, level -> worksAt(level, barista, PRESS.above()), 600, "It doesn't go back to work");
	}

	private String fillBucket() {
		stall();
		String before = traded();
		stand(0.5, -0.1, POST.add(0.0, 1.3, 0.0), new ItemStack(Items.BUCKET));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		checkHolding("Barista Villager Bucket");
		return before;
	}

	private void comeBack(String before) {
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		checkHolding("Barista Villager Bucket");
		photographWithHud("barista-in-the-bucket-after-loading");
		lookAt(new Vec3(0.5, FLOOR, 2.3));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		checkHolding("Bucket");
		checkOut(before);
		photographWithHud("barista-out-of-the-bucket-after-loading");
	}
}
