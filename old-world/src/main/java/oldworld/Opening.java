package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Opens the world that the old version made. Once more with the old version, which shows what the game itself changes when it opens a
 * world, and then with the new one, which may not do anything else.
 */
final class Opening {
	static final BlockPos NEW_GALLERY = new BlockPos(0, 200, 256);
	static final String LEFT = "left.nbt";
	static final String NEW_PLACES = "new-places.txt";
	/** The kinds of differences that there are without any new version. */
	static final String USUAL = "usual.txt";
	/** How much new land comes around each piece of old land, in chunks. */
	private static final int NEW_LAND = 6;
	private static final int LATER = 400;
	/** The players who carry one of everything that is new are called like this, with a number. */
	private static final String OWNER = "Owner";
	/** One spore is enough for a ball now, without an apple or anything else. */
	private static final Set<String> SIMPLER_RECIPES = Set.of("brown_spore_ball", "red_spore_ball", "warped_spore_ball", "crimson_spore_ball");
	/** Those who have something to do before the land is looked at again. */
	private static final List<String> BUSY = List.of("Fighter", "Thrower", "Dead", "Risen");

	private final MinecraftServer server;
	private final ServerLevel level;
	private final Steps steps;
	private final boolean isNew;
	private final Snapshot filled = Snapshot.read(OldWorld.FILES.resolve(Fill.FILLED));
	private final List<Land.Place> places = Land.read(OldWorld.FILES.resolve(Fill.PLACES));
	private final Snapshot opened = Snapshot.empty();
	/** What workers were like before they had time to do anything. */
	private final Map<String, CompoundTag> workers = new TreeMap<>();
	/** Where new land has the buildings and caves of the new version. */
	private final List<Land.Place> buildings = new ArrayList<>();

	Opening(MinecraftServer server, Steps steps, String part) {
		this.server = server;
		this.level = server.overworld();
		this.steps = steps;
		this.isNew = part.equals("open");
	}

	private static java.nio.file.Path file(String name, boolean isNew) {
		return OldWorld.FILES.resolve(name + (isNew ? "-new.nbt" : "-old.nbt"));
	}

	void start() {
		this.steps.then("open the land", this::openLand);
		this.steps.then("open the players", this::openPlayers);
		this.steps.then("what is known", this::compareKnown);

		this.steps.then("new land", this::makeNewLand);

		if (this.isNew) {
			this.steps.then("borders", () -> this.buildings.addAll(Borders.check(this.server, this.places)));
			this.steps.then("pictures", this::drawPictures);
			// Water that begins to flow in there has come to rest when everything is saved.
			this.steps.then("land for the new things", () -> {
				Land.Place place = Gallery.place("new_gallery", NEW_GALLERY);
				Land.hold(this.level, place.chunks());
				place.chunks().forEach(pos -> this.level.setChunkForced(pos.x(), pos.z(), true));
			});
		}

		this.steps.then("go", this::letGo);
		this.steps.until("the thrown hammer is back with its owner", LATER, () -> holdsHammer("Thrower"));
		this.steps.until("the hammers of the dead are back", LATER, () -> holdsHammer("Dead") && holdsHammer("Risen"));
		this.steps.until("the shroomlord goes on fighting", LATER, this::isFighting);
		this.steps.idle(LATER);
		this.steps.then("stop", () -> this.server.tickRateManager().setFrozen(true));
		this.steps.then("what happened", this::lookAround);
		this.steps.then("chests", this::openChests);

		if (this.isNew) {
			this.steps.then("recipes", this::prepareRecipes);
			this.steps.idle(10);
			this.steps.then("recipes", this::compareRecipes);
			this.steps.then("old spores", this::useOldSpores);
			addEverything();
			Journeys.add(this.server, this.steps);
			this.steps.then("new things", this::showNewThings);
		}

		this.steps.then("leave", this::leave);
	}

	private void openLand() {
		this.places.forEach(place -> Land.hold(place.level(this.server), place.chunks()));
		Fill.addLand(this.server, this.places, this.opened);
		compare("land after opening it again", Snapshot::compareChunks, false);
		compare("creatures after opening it again", Snapshot::compareEntities, true);
	}

	private interface Comparison {
		List<Differences.Difference> compare(Snapshot one, Snapshot other);
	}

	/**
	 * What the game does to a world by itself is nobody's fault, and the old version shows what that is.
	 *
	 * @param mayAdd whether the new version may remember more than the old one
	 */
	private void compare(String what, Comparison comparison, boolean mayAdd) {
		if (this.isNew) {
			List<Differences.Difference> all = comparison.compare(Snapshot.read(file("opened", false)), this.opened);
			Predicate<Differences.Difference> isAdded = difference -> mayAdd && difference.before().equals("nothing");
			Report.differences(what + ", compared with the old version", all.stream().filter(isAdded.negate()).toList(), true);

			if (mayAdd) {
				Report.differences(what + ", what the new version added", all.stream().filter(isAdded).toList(), false);
			}
		} else {
			List<Differences.Difference> all = comparison.compare(this.filled, this.opened);
			Report.differences(what + ", compared with what was saved", all, false);

			try {
				Files.write(OldWorld.FILES.resolve(USUAL), all.stream().map(Differences.Difference::kind).distinct().toList(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException problem) {
				throw new UncheckedIOException(problem);
			}
		}
	}

	/** They join one after the other, and what they have is compared before anything can happen to it. */
	private void openPlayers() {
		for (String name : this.filled.part("players").keySet()) {
			ServerPlayer player = People.join(this.server, name);
			this.opened.addPlayer(name, player);

			// These would only get hurt.
			if (!BUSY.contains(name)) {
				People.leave(player);
			}
		}

		compare("players after opening it again", Snapshot::comparePlayers, true);
		this.opened.write(file("opened", this.isNew));
	}

	private void compareKnown() {
		CompoundTag before = Snapshot.read(OldWorld.FILES.resolve(Fill.KNOWN)).all();
		CompoundTag after = Goods.describe(this.server);

		for (String part : before.keySet()) {
			List<Differences.Difference> all = Differences.between(part, part, before.get(part), after.get(part));
			List<Differences.Difference> gone = all.stream().filter(difference -> difference.after().equals("nothing") && !isSimpler(difference)).toList();
			List<Differences.Difference> changed = all.stream().filter(difference -> isSimpler(difference) || !difference.after().equals("nothing") && !difference.before().equals("nothing")).toList();
			Report.differences(part + " that are gone", gone, true);
			Report.differences(part + " that are not as before", changed, false);
			Report.note(all.size() - gone.size() - changed.size() + " new " + part);
		}
	}

	private static boolean isSimpler(Differences.Difference difference) {
		return SIMPLER_RECIPES.stream().anyMatch(recipe -> difference.kind().equals("recipes." + Goods.MOD + ":" + recipe + ".ingredients[]"));
	}

	private boolean isHighUp(Land.Place place) {
		return place.name().equals("gallery") || place.name().equals("arena");
	}

	private Set<ChunkPos> oldChunks(String dimension) {
		return this.places.stream().filter(place -> place.dimension().equals(dimension)).flatMap(place -> place.chunks().stream()).collect(Collectors.toCollection(HashSet::new));
	}

	/** Goes on around all old land, and looks whether anything reaches into it. */
	private void makeNewLand() {
		Map<String, Integer> counts = new TreeMap<>();
		Map<String, Integer> blocks = new TreeMap<>();

		for (Land.Place place : this.places) {
			if (isHighUp(place)) {
				continue;
			}

			ServerLevel level = place.level(this.server);
			Set<ChunkPos> all = place.bigger(NEW_LAND);
			long start = System.nanoTime();
			Land.hold(level, all);
			Report.note("new land around \"" + place.name() + "\": " + (all.size() - place.chunks().size()) + " chunks in " + (System.nanoTime() - start) / 1_000_000 + " ms");
			Set<ChunkPos> old = oldChunks(place.dimension());
			Borders.checkPieces(level, place, NEW_LAND, old, counts);
			all.stream().filter(pos -> !old.contains(pos)).forEach(pos -> Borders.count(level.getChunk(pos.x(), pos.z())).forEach((block, count) -> blocks.merge(block, count, Integer::sum)));
		}

		Report.measured("new land has " + counts + " with these blocks of the mod: " + blocks);
		Snapshot around = Snapshot.empty();
		Fill.addLand(this.server, this.places, around);
		around.write(file("around", this.isNew));
		Report.note("water and sand at the edge of old land begin to move when there is land beside it: " + this.opened.compareChunks(around).size() + " differences");

		if (this.isNew) {
			Report.differences("old land after new land came around it, compared with the old version", Snapshot.read(file("around", false)).compareChunks(around), true);
		}

		this.places.stream().filter(place -> !isHighUp(place))
				.forEach(place -> Land.release(place.level(this.server), place.bigger(NEW_LAND).stream().filter(pos -> !place.chunks().contains(pos)).toList()));
	}

	private void drawPictures() {
		for (Land.Place place : this.places) {
			if (place.dimension().equals("overworld") && !isHighUp(place)) {
				Set<ChunkPos> old = oldChunks(place.dimension());
				boolean isBeside = place.name().endsWith("beside");
				Land.Place shown = isBeside ? Borders.between(place) : place;
				int around = isBeside ? 0 : NEW_LAND;
				Land.hold(this.level, shown.bigger(around));
				Pictures.drawMap(this.level, shown, old, around);

				if (place.name().startsWith("border")) {
					Pictures.drawSlice(this.level, shown, old, around, (place.minZ() + place.maxZ()) * 8 + 8, this.level.getMinY(), 160);
				}

				Land.release(this.level, shown.bigger(around).stream().filter(pos -> !place.chunks().contains(pos)).toList());
			}
		}
	}

	private void letGo() {
		this.level.getAllEntities().forEach(entity -> {
			if (entity instanceof Villager villager && villager.hasCustomName()) {
				this.workers.put(villager.getCustomName().getString(), Snapshot.save(villager));
			}
		});
		this.server.tickRateManager().setFrozen(false);
		ServerPlayer dead = People.find(this.server, "Dead");
		Report.check(dead.isDeadOrDying(), "who was dead is still dead", "they have " + People.health(dead));
		dead.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
		ServerPlayer risen = People.find(this.server, "Dead");
		risen.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
	}

	private boolean holdsHammer(String name) {
		ServerPlayer player = People.find(this.server, name);
		int count = 0;

		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			count += BuiltInRegistries.ITEM.getKey(player.getInventory().getItem(slot).getItem()).getPath().equals("thors_hammer") ? 1 : 0;
		}

		return count >= (name.equals("Thrower") ? 1 : 2);
	}

	private boolean isFighting() {
		return Fill.lords(this.level).stream().anyMatch(lord -> ((Mob) lord).getTarget() == People.find(this.server, "Fighter") && lord.hurtTime == 0 && lord.tickCount > 100);
	}

	private void lookAround() {
		Map<String, Integer> alive = new TreeMap<>();
		Map<String, Villager> now = new HashMap<>();
		this.level.getAllEntities().forEach(entity -> {
			if (entity instanceof LivingEntity && entity.isAlive()) {
				alive.merge(entity.getType().toShortString(), 1, Integer::sum);
			}

			if (entity instanceof Villager villager && villager.hasCustomName()) {
				now.put(villager.getCustomName().getString(), villager);
			}
		});
		Report.note("who is alive later: " + alive);

		for (Map.Entry<String, CompoundTag> worker : this.workers.entrySet()) {
			Villager villager = now.get(worker.getKey());

			if (villager == null) {
				Report.wrong(worker.getKey() + " is gone");
				continue;
			}

			CompoundTag after = Snapshot.save(villager);
			List<Differences.Difference> changed = new ArrayList<>();

			for (String key : List.of("VillagerData", "Offers", "Xp", "CustomName", "Health")) {
				changed.addAll(Differences.between(worker.getKey(), key, worker.getValue().get(key), after.get(key)));
			}

			Report.differences(worker.getKey() + " and the trades", changed, true);
			boolean hadWork = worker.getValue().toString().contains("job_site");

			if (hadWork) {
				Report.check(villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), worker.getKey() + " still has the same work", "it is gone");
			}
		}

		for (int z : Fill.readFuses()) {
			// Flames may still be there.
			String end = BuiltInRegistries.BLOCK.getKey(this.level.getBlockState(Fill.endOfFuse(z)).getBlock()).getPath();
			Report.check(!end.endsWith("_tnt") && !end.equals("gunpowder_fuse"), "the fuse " + z + " burned on until its end", "there is " + end);
		}

		Snapshot later = Snapshot.empty();
		List<Land.Place> shown = this.places.stream().filter(place -> place.name().equals("gallery")).toList();
		Fill.addLand(this.server, shown, later);
		later.write(file("later", this.isNew));

		if (this.isNew) {
			Report.differences("the gallery " + LATER + " ticks later, compared with the old version", Snapshot.read(file("later", false)).compareChunks(later).stream()
					.filter(difference -> Snapshot.isAbove(difference, Fill.GALLERY.getY())).toList(), false);
		}
	}

	/** Chests that nobody has opened yet, in the gallery and in all old land. */
	private void openChests() {
		ServerPlayer player = People.find(this.server, "Risen");
		CompoundTag loot = new CompoundTag();

		for (Land.Place place : this.places) {
			for (ChunkPos pos : place.chunks()) {
				for (BlockEntity entity : List.copyOf(place.level(this.server).getChunk(pos.x(), pos.z()).getBlockEntities().values())) {
					if (entity instanceof RandomizableContainerBlockEntity chest && chest.getLootTable() != null) {
						String table = chest.getLootTable().identifier().toString();
						chest.unpackLootTable(player);
						CompoundTag stacks = new CompoundTag();

						for (int slot = 0; slot < chest.getContainerSize(); slot++) {
							if (!chest.getItem(slot).isEmpty()) {
								stacks.put("" + slot, Goods.save(this.server.registryAccess(), chest.getItem(slot)));
							}
						}

						loot.put(table + " at " + entity.getBlockPos().toShortString(), stacks);
						Report.check(!stacks.isEmpty(), "a chest of " + table, "it is empty");
					}
				}
			}
		}

		Report.measured(loot.size() + " chests opened for the first time");
		new Snapshot(loot).write(file("loot", this.isNew));

		if (this.isNew) {
			compareLoot(Snapshot.read(file("loot", false)).all(), loot);
		}
	}

	/** The same chest with the same luck. Where purest iron apples can be, the dice fall in another way. */
	private static void compareLoot(CompoundTag before, CompoundTag after) {
		Map<String, int[]> counts = new TreeMap<>();
		Set<String> added = new TreeSet<>();

		for (String chest : after.keySet()) {
			int[] count = counts.computeIfAbsent(chest.substring(0, chest.indexOf(' ')), table -> new int[2]);
			count[before.getCompoundOrEmpty(chest).equals(after.getCompoundOrEmpty(chest)) ? 0 : 1]++;
			CompoundTag stacks = after.getCompoundOrEmpty(chest);
			stacks.keySet().stream().map(slot -> stacks.getCompoundOrEmpty(slot).getStringOr("id", "")).filter(id -> id.startsWith(Goods.MOD)).forEach(added::add);
		}

		counts.forEach((table, count) -> Report.note("chests of " + table + ": " + count[0] + " with the same things as in the old version, " + count[1] + " with others"));
		Report.measured("things of the mod in these chests: " + added);
	}

	private static String newcomer(String name) {
		return name.replace(Fill.COLLECTOR, "Newcomer");
	}

	private List<String> collectors() {
		return this.filled.part("players").keySet().stream().filter(name -> name.startsWith(Fill.COLLECTOR)).sorted().toList();
	}

	/** Someone who plays for the first time gets the same things as someone who has played before. */
	private void prepareRecipes() {
		for (String name : collectors()) {
			ServerPlayer old = People.join(this.server, name);
			ServerPlayer young = People.join(this.server, newcomer(name));

			for (int slot = 0; slot < 36; slot++) {
				young.getInventory().setItem(slot, old.getInventory().getItem(slot).copy());
			}
		}
	}

	/** Both of them get everything that there is, 36 things at a time. */
	private void addEverything() {
		List<Item> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).toList();

		for (int i = 0; i < items.size(); i += 36) {
			List<Item> some = items.subList(i, Math.min(i + 36, items.size()));
			this.steps.then("give things", () -> {
				for (String name : List.of(collectors().getFirst(), newcomer(collectors().getFirst()))) {
					ServerPlayer player = People.find(this.server, name);
					player.getInventory().clearContent();

					for (int slot = 0; slot < some.size(); slot++) {
						player.getInventory().setItem(slot, new ItemStack(some.get(slot)));
					}
				}
			});
			this.steps.idle(1);
		}

		this.steps.then("recipes of everything", () -> {
			Set<String> old = recipesOf(collectors().getFirst());
			Set<String> young = recipesOf(newcomer(collectors().getFirst()));
			Set<String> missing = new TreeSet<>(young);
			missing.removeAll(old);
			Report.check(missing.isEmpty(), "whoever played before and has held everything knows " + old.size() + " recipes, a new player " + young.size(), "these are missing: " + missing);
			Set<String> never = this.server.getRecipeManager().getRecipes().stream().filter(recipe -> Goods.isOurs(recipe.id().identifier()) && !recipe.value().isSpecial())
					.map(recipe -> recipe.id().identifier().toString()).collect(Collectors.toCollection(TreeSet::new));
			never.removeAll(old);
			Report.note(never.size() + " recipes of the mod are never told to anybody: " + never);
			collectors().forEach(name -> {
				People.leave(People.find(this.server, name));
				People.leave(People.find(this.server, newcomer(name)));
			});
		});
	}

	private Set<String> recipesOf(String name) {
		ServerPlayer player = People.find(this.server, name);
		return this.server.getRecipeManager().getRecipes().stream().filter(recipe -> player.getRecipeBook().contains(recipe.id()))
				.map(recipe -> recipe.id().identifier().toString()).collect(Collectors.toCollection(TreeSet::new));
	}

	private void compareRecipes() {
		CompoundTag known = Snapshot.read(OldWorld.FILES.resolve(Fill.KNOWN)).all().getCompoundOrEmpty("recipes");
		Set<String> unlocked = new TreeSet<>();

		for (String name : collectors()) {
			Set<String> old = recipesOf(name);
			Set<String> missing = recipesOf(newcomer(name));
			unlocked.addAll(old);
			missing.removeAll(old);
			Report.check(missing.isEmpty(), name + " knows " + old.size() + " recipes, at least as many as a new player with the same things", "these are missing: " + missing);
		}

		unlocked.removeIf(known::contains);
		Report.measured(unlocked.size() + " new recipes are unlocked at once for those who played before: " + unlocked);
	}

	/** Nothing drops spores any more. Those from before are still in the chests, and each of them becomes a ball. */
	private void useOldSpores() {
		ServerPlayer player = People.find(this.server, collectors().getFirst());
		Set<String> known = recipesOf(collectors().getFirst());

		// Looking into a chest that nobody has opened yet would fill it.
		List<ItemStack> stacks = this.places.stream().filter(place -> place.name().equals("gallery")).flatMap(place -> place.chunks().stream())
				.flatMap(pos -> this.level.getChunk(pos.x(), pos.z()).getBlockEntities().values().stream())
				.filter(chest -> chest instanceof RandomizableContainer container && container.getLootTable() == null).map(RandomizableContainer.class::cast)
				.flatMap(chest -> IntStream.range(0, chest.getContainerSize()).mapToObj(chest::getItem)).toList();

		for (String recipe : SIMPLER_RECIPES) {
			String ball = Goods.MOD + ":" + recipe;
			String old = ball.replace("_spore_ball", "_spores");
			ItemStack spores = stacks.stream().filter(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(old)).max(Comparator.comparingInt(ItemStack::getCount)).orElse(ItemStack.EMPTY).copy();
			player.getInventory().clearContent();
			player.inventoryMenu.getSlot(InventoryMenu.CRAFT_SLOT_START).set(spores.copy());
			player.inventoryMenu.clicked(InventoryMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, player);
			Item made = BuiltInRegistries.ITEM.getValue(Identifier.parse(ball));
			Report.check(known.contains(ball) && spores.getCount() == 64 && player.getInventory().countItem(made) == 64 && player.inventoryMenu.getCraftSlots().isEmpty(),
					spores + " from a chest become 64 balls, and the recipe is still known", "there are " + player.getInventory().countItem(made) + " balls, known is " + known.contains(ball));
		}
	}

	/** Everything that only the new version has, for the next time that the world is opened. */
	private void showNewThings() {
		CompoundTag known = Snapshot.read(OldWorld.FILES.resolve(Fill.KNOWN)).all().getCompoundOrEmpty("ids");
		Land.Place place = Gallery.place("new_gallery", NEW_GALLERY);
		Gallery gallery = new Gallery(this.level, NEW_GALLERY, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		ServerPlayer fighter = People.find(this.server, "Fighter");
		Predicate<Identifier> isNewItem = isNew(known, "minecraft:item");
		// The first of them have metal in their pans.
		List<ItemStack> goods = new ArrayList<>(Goods.newSpecial(this.server.registryAccess()));
		goods.addAll(Goods.all(this.server, isNewItem));
		List<ServerPlayer> owners = Fill.equip(this.server, OWNER, goods, id -> isNewItem.test(id) || isNew(known, "minecraft:entity_type").test(id));
		Report.measured(goods.size() + " new kinds of stacks with " + owners.size() + " players");
		strengthen(owners.getFirst(), isNew(known, "minecraft:mob_effect"));
		Report.measured(gallery.showWorkers(isNew(known, "minecraft:villager_profession")) + " new kinds of workers");
		tame(gallery.showGoat(), owners.getFirst());
		Report.measured(gallery.showCreatures(isNew(known, "minecraft:entity_type"), fighter, true) + " new creatures");
		Report.measured(gallery.showCreatures(isNew(known, "minecraft:entity_type"), fighter, false) + " new things that fly");
		Report.measured(gallery.showBlocks(isNew(known, "minecraft:block")) + " states of new blocks");
		Report.measured(gallery.showItems(goods) + " new kinds of stacks");
		BlockPos ground = gallery.ground();
		Fill.move(owners.getFirst(), ground.offset(0, 1, 1));
		Fill.use(owners.getFirst(), ground, goods.getFirst().copy());
		String pan = String.valueOf(this.level.getBlockEntity(ground.above()) == null ? null : this.level.getBlockEntity(ground.above()).saveWithoutMetadata(this.server.registryAccess()));
		Report.check(pan.contains("gold_ingot"), "a pan with gold in it is put down", "there is " + pan);
		owners.getFirst().setItemInHand(InteractionHand.MAIN_HAND, goods.getFirst().copy());
		panNear(ground);
		// As if they had blocked and dashed a moment ago.
		attach(owners.getFirst(), "katana_guard_rest", IntTag.valueOf(250));
		attach(owners.getFirst(), "dash_rest", IntTag.valueOf(150));
		List<Land.Place> all = new ArrayList<>(this.places);
		all.add(place);
		all.addAll(this.buildings);
		Land.write(OldWorld.FILES.resolve(NEW_PLACES), all);
	}

	/** Somebody with boots and two katanas, full of coffee, who ate an apple and has already used up some of the silver hunger that it gave. */
	private static void strengthen(ServerPlayer owner, Predicate<Identifier> isNewEffect) {
		owner.setItemSlot(EquipmentSlot.FEET, item("purest_iron_boots"));
		owner.setItemInHand(InteractionHand.OFF_HAND, item("katana"));
		BuiltInRegistries.MOB_EFFECT.listElements().filter(effect -> isNewEffect.test(effect.key().identifier())).forEach(effect -> owner.addEffect(new MobEffectInstance(effect, 2345, 1)));
		owner.causeFoodExhaustion(14.0F);
		owner.doTick();
		String attached = String.valueOf(Snapshot.save(owner).get(AttachmentTarget.NBT_ATTACHMENT_KEY));
		Report.check(attached.contains("silver_hunger\":5"), "3 of 8 points of silver hunger are used up", "there is " + attached);
	}

	private static ItemStack item(String name) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(Goods.MOD, name)));
	}

	/** With coffee berries, as players do it. Then it is told to stay. */
	private static void tame(Goat goat, ServerPlayer owner) {
		ItemStack held = owner.getMainHandItem();
		owner.setItemInHand(InteractionHand.MAIN_HAND, item("coffee_berries").copyWithCount(64));

		while (!isTame(goat) && !owner.getMainHandItem().isEmpty()) {
			owner.interactOn(goat, InteractionHand.MAIN_HAND, Vec3.ZERO);
		}

		owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		owner.interactOn(goat, InteractionHand.MAIN_HAND, Vec3.ZERO);
		owner.setItemInHand(InteractionHand.MAIN_HAND, held);
		Report.check(isTame(goat), "a goat is tame", "64 berries were not enough");
		Report.note("the goat remembers " + Snapshot.save(goat).get(AttachmentTarget.NBT_ATTACHMENT_KEY));
	}

	private static boolean isTame(Goat goat) {
		return Snapshot.save(goat).getCompoundOrEmpty(AttachmentTarget.NBT_ATTACHMENT_KEY).contains(Goods.MOD + ":tame_goat");
	}

	/** As if somebody had panned there. The land remembers how much is left. */
	private void panNear(BlockPos pos) {
		attach(this.level.getChunkAt(pos), "river_stretch", Goods.parse("{taken:17,empty:0b,clock:2950L,time:" + this.level.getGameTime() + "L}"));
	}

	private void attach(AttachmentTarget target, String name, Tag saved) {
		attach(target, AttachmentRegistryImpl.get(Identifier.fromNamespaceAndPath(Goods.MOD, name)), saved);
	}

	private <T> void attach(AttachmentTarget target, AttachmentType<T> type, Tag saved) {
		target.setAttached(type, type.persistenceCodec().parse(RegistryOps.create(NbtOps.INSTANCE, this.server.registryAccess()), saved).getOrThrow());
	}

	private static Predicate<Identifier> isNew(CompoundTag known, String registry) {
		CompoundTag names = known.getCompoundOrEmpty(registry);
		return id -> Goods.isOurs(id) && !names.contains(id.toString());
	}

	private void leave() {
		Snapshot left = Snapshot.empty();

		if (this.isNew) {
			// Everybody is saved by the new version at least once.
			this.filled.part("players").keySet().stream().filter(name -> People.find(this.server, name) == null).forEach(name -> People.join(this.server, name));
		}

		this.server.getPlayerList().getPlayers().forEach(player -> left.addPlayer(player.getScoreboardName(), player));
		People.leaveAll(this.server);
		CompoundTag progress = Progress.read(this.server);
		Report.measured("the players have " + Progress.describe(progress));
		compareProgress(progress);

		if (this.isNew) {
			// Some of it was let go after the pictures.
			this.buildings.forEach(place -> Land.hold(this.level, place.chunks()));
			Fill.addLand(this.server, Land.read(OldWorld.FILES.resolve(NEW_PLACES)), left);
			CompoundTag ids = Goods.describe(this.server).getCompoundOrEmpty("ids");
			left.reportNames(ids);
			Set<String> attachments = new TreeSet<>(ids.getCompoundOrEmpty(Goods.ATTACHMENTS).keySet());
			attachments.removeAll(Snapshot.read(OldWorld.FILES.resolve(Fill.KNOWN)).part("ids").getCompoundOrEmpty(Goods.ATTACHMENTS).keySet());
			left.reportAttachments(attachments);
			left.all().put(Snapshot.PROGRESS, progress);
			left.write(OldWorld.FILES.resolve(LEFT));
		}
	}

	/** Nobody forgets what they have done. What the busy ones did since then depends on luck, so they are only compared with the time before. */
	private void compareProgress(CompoundTag progress) {
		new Snapshot(progress).write(file("progress", this.isNew));
		Report.differences("statistics and advancements that got lost since they were saved", Progress.findLost(this.filled.part(Snapshot.PROGRESS), progress), this.isNew);

		if (this.isNew) {
			CompoundTag old = Snapshot.read(file("progress", false)).all();
			BUSY.forEach(name -> old.keySet().removeIf(file -> file.contains(UUIDUtil.createOfflinePlayerUUID(name).toString())));
			// When somebody got something only now, it is at another time.
			Report.differences("statistics and advancements that the old version has and the new one not", Progress.findLost(old, progress).stream()
					.filter(difference -> !difference.kind().contains(".criteria.") || difference.after().equals("nothing")).toList(), true);
		}
	}
}
