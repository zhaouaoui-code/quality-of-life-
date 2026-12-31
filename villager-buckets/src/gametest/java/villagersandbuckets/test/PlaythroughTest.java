package villagersandbuckets.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import villagersandbuckets.VillagerBucketItem;

/** Uses the buckets the way a player would, with real keys in a real client, and takes the pictures for the project page. */
public class PlaythroughTest implements FabricClientGameTest {
	/** Where the feet are in the flat world of the tests. */
	private static final int FLOOR = -60;
	private static final Vec3 IN_FRONT = new Vec3(0.5, FLOOR, 2.9);
	private static final Vec3 GROUND = new Vec3(0.5, FLOOR, 2.5);

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	private interface Step {
		void run() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		TestWorldSave save;
		String[] saved = {null};
		// The workflow plays a second time together with it.
		FabricLoader.getInstance().getModContainer("quality_of_life").ifPresent(bigMod ->
				System.out.println("PLAYTHROUGH note: together with the big mod " + bigMod.getMetadata().getVersion()));

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			world = singleplayer;
			save = singleplayer.getWorldSave();
			singleplayer.getConnection().waitForChunksRender();
			context.getInput().resizeWindow(1280, 720);
			// Messages and advancements would be in the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			context.waitTicks(5);

			step("one bucket", this::oneBucket);
			step("stack of buckets", this::stackOfBuckets);
			step("holding the button", this::holdingTheButton);
			step("double click", this::doubleClick);
			step("quick clicks", this::quickClicks);
			step("creative", this::creative);
			step("onto a slab", this::ontoSlab);
			step("against a wall", this::againstWall);
			step("too little room", this::tooLittleRoom);
			step("in the middle of a trade", this::middleOfTrade);
			step("old bucket", this::oldBucket);
			step("chest", this::chest);
			step("village pictures", this::photographVillage);
			step("bucket pictures", this::photographBuckets);
			step("saving", () -> saved[0] = fillBeforeLeaving());
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			world = singleplayer;
			singleplayer.getConnection().waitForChunksRender();
			step("coming back with a full bucket", () -> comeBack(saved[0]));
		}

		if (!failures.isEmpty()) {
			throw new AssertionError("Playthrough problems:\n" + String.join("\n", failures));
		}
	}

	/** One problem should not hide the others. */
	private void step(String name, Step step) {
		try {
			step.run();
			System.out.println("PLAYTHROUGH ok: " + name);
		} catch (Throwable problem) {
			System.out.println("PLAYTHROUGH wrong: " + name + ": " + problem);
			StackTraceElement[] trace = problem.getStackTrace();

			for (int i = 0; i < Math.min(trace.length, 12); i++) {
				System.out.println("PLAYTHROUGH wrong at " + trace[i]);
			}

			failures.add(name + ": " + problem);
			context.takeScreenshot("problem-" + name.replaceAll("[^a-z]+", "-"));
			context.setScreen(() -> null);
		}
	}

	// Playing

	private void oneBucket() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		checkHolding("Cleric Villager Bucket");
		putDown(GROUND);
		checkOut(before, 0.0);
		checkHolding("Bucket");
	}

	private void stackOfBuckets() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET, 16));
		pickUp();
		checkHolding("Bucket");
		check(context.computeOnClient(client -> client.player.getMainHandItem().getCount()) == 15, "One bucket should be used");
		check(context.computeOnClient(client -> client.player.getInventory().getItem(1).is(VillagerBucketItem.VILLAGER_BUCKET)), "The full bucket is not in the next slot");
		select(1);
		putDown(GROUND);
		checkOut(before, 0.0);
	}

	private void holdingTheButton() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		// At its feet, so that the next clicks of the same press hit the ground behind it.
		lookAt(IN_FRONT.add(0.0, 0.2, 0.0));
		context.getInput().holdKeyFor(options -> options.keyUse, 30);
		context.waitTicks(10);
		check(villagers().isEmpty(), "It was put down again by the same press");
		checkHolding("Cleric Villager Bucket");
		lookAt(GROUND);
		context.getInput().holdKeyFor(options -> options.keyUse, 30);
		context.waitTicks(10);
		checkOut(before, 0.0);
		checkHolding("Bucket");
	}

	private void doubleClick() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		// At its feet, so that the second click hits the ground behind it.
		lookAt(IN_FRONT.add(0.0, 0.2, 0.0));

		for (int pause = 0; pause <= 2; pause += 2) {
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(pause);
			use();
			check(villagers().isEmpty(), "It was put down again by the second click");
			checkHolding("Cleric Villager Bucket");
			lookAt(GROUND);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(pause);
			use();
			checkOut(before, 0.0);
			checkHolding("Bucket");
			lookAt(new Vec3(0.5, FLOOR + 0.2, 2.5));
		}
	}

	/** Five clicks a second, as somebody does it who empties a trading hall. */
	private void quickClicks() {
		arena();
		double[] places = {-1.0, 0.5, 2.0};
		server(level -> {
			for (double x : places) {
				spawn(level, VillagerProfession.CLERIC, new Vec3(x, FLOOR, 2.9));
			}
		});
		hold(new ItemStack(Items.BUCKET, 16));

		for (double x : places) {
			lookAt(new Vec3(x, FLOOR + 1.0, 2.9));
			context.getInput().pressKey(options -> options.keyUse);
		}

		context.waitTicks(10);
		check(villagers().isEmpty(), villagers().size() + " villagers are still there");
		check(context.computeOnClient(client -> client.player.getInventory().countItem(VillagerBucketItem.VILLAGER_BUCKET)) == 3, "Not all of them are in buckets");
		checkHolding("Bucket");
	}

	private void creative() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		server(level -> player().setGameMode(GameType.CREATIVE));
		context.waitTicks(3);
		pickUp();
		checkHolding("Cleric Villager Bucket");
		putDown(GROUND);
		checkOut(before, 0.0);
		checkHolding("Bucket");
	}

	private void ontoSlab() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		command("setblock 0 " + FLOOR + " 2 smooth_stone_slab");
		context.waitTicks(3);
		putDown(GROUND.add(0.0, 0.5, 0.0));
		checkOut(before, 0.5);
	}

	private void againstWall() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		command("fill -2 " + FLOOR + " 4 2 " + (FLOOR + 3) + " 4 stone");
		context.waitTicks(3);
		putDown(new Vec3(0.5, FLOOR + 1.5, 4.0));
		checkOut(before, 0.0);
		check(onServer(level -> villagers(level).getFirst().getZ()) < 3.8, "It is in the wall");
	}

	private void tooLittleRoom() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		command("fill -1 " + (FLOOR + 1) + " 2 1 " + (FLOOR + 2) + " 4 stone");
		context.waitTicks(3);
		putDown(GROUND);
		check(villagers().isEmpty(), "It came out where it does not fit");
		checkHolding("Cleric Villager Bucket");
		command("fill -1 " + (FLOOR + 1) + " 2 1 " + (FLOOR + 2) + " 4 air");
		context.waitTicks(3);
		putDown(GROUND);
		checkOut(before, 0.0);
	}

	/** Someone else would do this, or the same player with a slow connection. */
	private void middleOfTrade() {
		arena();
		spawnCleric();
		hold(ItemStack.EMPTY);
		lookAt(IN_FRONT.add(0.0, 1.0, 0.0));
		use();
		context.waitForScreen(MerchantScreen.class);
		server(level -> {
			player().containerMenu.getSlot(0).set(new ItemStack(Items.ROTTEN_FLESH, 7));
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		});
		context.waitTicks(5);
		context.runOnClient(client -> {
			Villager villager = client.level.getEntitiesOfClass(Villager.class, client.player.getBoundingBox().inflate(10.0)).getFirst();
			client.gameMode.interact(client.player, villager, new EntityHitResult(villager), InteractionHand.MAIN_HAND);
		});
		context.waitTicks(5);
		check(context.computeOnClient(client -> client.gui.screen() == null), "The trades are still open");
		check(villagers().isEmpty(), "The villager is still there");
		checkHolding("Cleric Villager Bucket");
		check(context.computeOnClient(client -> client.player.getInventory().countItem(Items.ROTTEN_FLESH)) == 7, "The payment is lost");
	}

	/** A bucket the way the big mod saved it, loaded like everything in an inventory. */
	private void oldBucket() {
		arena();
		String before = spawnCleric();
		server(level -> {
			CompoundTag name = new CompoundTag();
			name.putString("translate", "item.quality_of_life.villager_bucket.profession");
			CompoundTag cleric = new CompoundTag();
			cleric.putString("translate", "entity.minecraft.villager.cleric");
			ListTag with = new ListTag();
			with.add(cleric);
			name.put("with", with);
			CompoundTag data = VillagerBucketItem.fill(level, villagers(level).getFirst()).get(DataComponents.CUSTOM_DATA).copyTag();
			data.remove("DataVersion");
			CompoundTag components = new CompoundTag();
			components.put("minecraft:item_name", name);
			components.put("minecraft:custom_data", data);
			CompoundTag old = new CompoundTag();
			old.putString("id", "quality_of_life:villager_bucket");
			old.putInt("count", 1);
			old.put("components", components);
			player().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), old).getOrThrow());
		});
		context.waitTicks(10);
		check(onServer(level -> player().getMainHandItem().is(VillagerBucketItem.VILLAGER_BUCKET)), "It is still an item of the big mod");
		checkHolding("Cleric Villager Bucket");
		putDown(GROUND);
		checkOut(before, 0.0);
		checkHolding("Bucket");
	}

	private void chest() {
		arena();
		spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		command("setblock 0 " + FLOOR + " 2 chest");
		context.waitTicks(10);
		lookAt(GROUND.add(0.0, 0.5, 0.0));
		use();
		context.waitForScreen(ContainerScreen.class);
		server(level -> player().closeContainer());
		context.waitTicks(5);
		check(villagers().isEmpty(), "It came out instead of the chest opening");
		checkHolding("Cleric Villager Bucket");
	}

	private String fillBeforeLeaving() {
		arena();
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		pickUp();
		checkHolding("Cleric Villager Bucket");
		return before;
	}

	private void comeBack(String before) {
		context.waitTicks(20);
		checkHolding("Cleric Villager Bucket");
		placePlayer();
		putDown(GROUND);
		checkOut(before, 0.0);
	}

	// Pictures

	private void photographVillage() {
		arena();
		context.getInput().resizeWindow(1920, 1080);
		server(level -> {
			VillageScene.build(level, FLOOR);
			spawn(level, VillagerProfession.LIBRARIAN, new Vec3(3.4, FLOOR, 5.7));
			spawn(level, VillagerProfession.WEAPONSMITH, new Vec3(-1.9, FLOOR, 5.7));
		});
		String before = spawnCleric();
		hold(new ItemStack(Items.BUCKET));
		context.getInput().lookAt(0.0F, 10.0F);
		context.waitTicks(40);
		photograph("villager-before");
		use();
		context.waitTicks(10);
		checkHolding("Cleric Villager Bucket");
		photograph("villager-in-bucket");
		putDown(new Vec3(0.5, FLOOR, 3.4));
		check(onServer(level -> villagers(level).stream().anyMatch(villager -> describe(villager).equals(before))), "The cleric is another one than before");
		context.getInput().lookAt(0.0F, 10.0F);
		context.waitTicks(40);
		photograph("villager-after");
	}

	private void photographBuckets() {
		List<ResourceKey<VillagerProfession>> professions = List.of(VillagerProfession.CLERIC, VillagerProfession.LIBRARIAN, VillagerProfession.WEAPONSMITH,
				VillagerProfession.FARMER, VillagerProfession.TOOLSMITH, VillagerProfession.ARMORER, VillagerProfession.CARTOGRAPHER,
				VillagerProfession.FLETCHER, VillagerProfession.MASON);
		context.setScreen(() -> null);
		server(level -> {
			player().getInventory().clearContent();

			for (int slot = 0; slot < professions.size(); slot++) {
				Villager villager = spawn(level, professions.get(slot), new Vec3(0.5, FLOOR, -5.0));
				player().getInventory().setItem(slot, VillagerBucketItem.fill(level, villager));
			}
		});
		context.waitTicks(20);

		for (int slot : new int[] {1, 2, 3, 0}) {
			select(slot);
			// The hand needs a moment to come up with the next bucket, and the name is gone after two seconds.
			context.waitTicks(12);
			withoutMessages("buckets-" + professions.get(slot).identifier().getPath());
		}

		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(10);
		withoutMessages("buckets-in-inventory");
		context.setScreen(() -> null);
	}

	/** With everything on the screen, and once more without. */
	private void photograph(String name) {
		world.getConnection().waitForChunksRender();
		withoutMessages(name);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		context.takeScreenshot(TestScreenshotOptions.of(name + "-clean").disableCounterPrefix());
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	private void withoutMessages(String name) {
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.waitTick();
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
	}

	// Helpers

	/** Empty grass by day, with nothing left from the step before. */
	private void arena() {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		command("fill -15 " + FLOOR + " -8 15 " + (FLOOR + 14) + " 24 air");
		command("fill -15 " + (FLOOR - 1) + " -8 15 " + (FLOOR - 1) + " 24 grass_block");
		server(level -> {
			level.getEntitiesOfClass(Entity.class, new AABB(BlockPos.ZERO).inflate(100.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
			player().getInventory().clearContent();
			player().setGameMode(GameType.SURVIVAL);
		});
		select(0);
		placePlayer();
		context.waitTicks(10);
	}

	private void placePlayer() {
		server(level -> player().teleportTo(0.5, FLOOR, 0.5));
		context.waitTicks(3);
		context.getInput().lookAt(0.0F, 10.0F);
		context.waitTicks(3);
	}

	private void hold(ItemStack stack) {
		server(level -> player().setItemInHand(InteractionHand.MAIN_HAND, stack));
		context.waitTicks(3);
	}

	private void select(int slot) {
		context.getInput().pressKey(options -> options.keyHotbarSlots[slot]);
		context.waitTicks(3);
	}

	private void use() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
	}

	private void pickUp() {
		lookAt(IN_FRONT.add(0.0, 1.0, 0.0));
		use();
		check(villagers().isEmpty(), "The villager is still there");
	}

	private void putDown(Vec3 target) {
		lookAt(target);
		use();
	}

	private void lookAt(Vec3 target) {
		float[] angles = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
		});
		context.getInput().lookAt(angles[0], angles[1]);
		context.waitTicks(3);
	}

	private String spawnCleric() {
		String description = onServer(level -> describe(spawn(level, VillagerProfession.CLERIC, IN_FRONT)));
		context.waitTicks(5);
		return description;
	}

	/** Looks to the north, where the player stands. */
	private static Villager spawn(ServerLevel level, ResourceKey<VillagerProfession> profession, Vec3 pos) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		villager.snapTo(pos.x, pos.y, pos.z, 180.0F, 0.0F);
		villager.setYHeadRot(180.0F);
		villager.setYBodyRot(180.0F);
		villager.setVillagerData(villager.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(profession)).withLevel(2));
		villager.setVillagerXp(20);
		villager.setNoAi(true);
		level.addFreshEntity(villager);
		return villager;
	}

	private static String describe(Villager villager) {
		StringBuilder text = new StringBuilder(villager.getUUID() + " " + villager.getVillagerData().profession().getRegisteredName()
				+ " " + villager.getVillagerData().level() + " " + villager.getVillagerXp());
		villager.getOffers().forEach(offer -> text.append("; ").append(offer.getCostA()).append(" for ").append(offer.getResult()));
		return text.toString();
	}

	/** What the player sees and what the server knows have to be the same, or there is a ghost item. */
	private void checkHolding(String name) {
		String seen = context.computeOnClient(client -> client.player.getMainHandItem().getHoverName().getString());
		check(seen.equals(name), "The player sees " + seen + " instead of " + name);
		ItemStack onClient = context.computeOnClient(client -> client.player.getMainHandItem().copy());
		check(onServer(level -> ItemStack.matches(onClient, player().getMainHandItem())), "The server has " + onServer(level -> player().getMainHandItem().toString()));
	}

	private void checkOut(String before, double height) {
		List<Villager> villagers = villagers();
		check(villagers.size() == 1, "There are " + villagers.size() + " villagers instead of one");
		String after = onServer(level -> describe(villagers.getFirst()));
		check(before.equals(after), "The villager changed from " + before + " to " + after);
		double y = onServer(level -> villagers.getFirst().getY()) - FLOOR;
		check(Math.abs(y - height) < 0.01, "It stands at " + y + " instead of " + height);
	}

	private List<Villager> villagers() {
		return onServer(PlaythroughTest::villagers);
	}

	private static List<Villager> villagers(ServerLevel level) {
		return level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.ZERO).inflate(100.0));
	}

	private ServerPlayer player() {
		return world.getConnection().getServerPlayer();
	}

	private void server(Consumer<ServerLevel> action) {
		world.getServer().runOnServer(server -> action.accept(world.getConnection().getServerLevel()));
	}

	private <T> T onServer(Function<ServerLevel, T> action) {
		return world.getServer().computeOnServer(server -> action.apply(world.getConnection().getServerLevel()));
	}

	private void command(String command) {
		world.getServer().runCommand(command);
	}

	private static void check(boolean condition, String problem) {
		if (!condition) {
			throw new AssertionError(problem);
		}
	}
}
