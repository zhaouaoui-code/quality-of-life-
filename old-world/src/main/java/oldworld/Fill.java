package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.FilledTntBlock;
import qualityoflife.dynamite.GunpowderFuseBlock;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.SporeChestplate;

/** Makes a world with the old version, and puts everything into it that the old version has. */
final class Fill {
	static final BlockPos GALLERY = new BlockPos(0, 200, 0);
	static final BlockPos ARENA = new BlockPos(256, 250, 0);
	/** The blocks and items of the old version, for everyone who comes later. */
	static final String KNOWN = "known.nbt";
	static final String PLACES = "places.txt";
	static final String BORDERS = "borders.txt";
	/** In which rows a fuse burns. */
	static final String FUSES = "fuses.txt";
	static final String FILLED = "filled.nbt";
	static final int FIGHT_TICKS = 300;
	/** In ticks. A fuse needs five for each block. */
	private static final int BURNING_TICKS = 40;
	private static final int PLACE_RADIUS = 5;
	private static final int SEARCH = 6400;
	/** The players who carry one of everything are called like this, with a number. */
	static final String COLLECTOR = "Collector";
	static final String KNIGHT = "Knight";

	private final MinecraftServer server;
	private final ServerLevel level;
	private final Steps steps;
	private final Gallery gallery;
	private final List<Land.Place> places = new ArrayList<>();
	private final List<Integer> fuses = new ArrayList<>();

	Fill(MinecraftServer server, Steps steps) {
		this.server = server;
		this.level = server.overworld();
		this.steps = steps;
		this.gallery = new Gallery(this.level, GALLERY, Blocks.STONE.defaultBlockState());
	}

	/** Nobody comes along by chance. */
	static void setRules(MinecraftServer server) {
		GameRules rules = server.getGameRules();
		rules.set(GameRules.SPAWN_MOBS, false, server);
		rules.set(GameRules.ADVANCE_TIME, false, server);
		rules.set(GameRules.ADVANCE_WEATHER, false, server);
		rules.set(GameRules.IMMEDIATE_RESPAWN, true, server);
		command(server, "time set 3000");
	}

	static void command(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	void start() {
		this.steps.then("rules", () -> setRules(this.server));
		this.steps.then("places", this::findPlaces);
		this.steps.then("pens", this::buildPens);
		this.steps.then("machines", this::buildMachines);
		this.steps.then("fight", this::startFight);
		this.steps.then("go", () -> this.server.tickRateManager().setFrozen(false));
		this.steps.idle(FIGHT_TICKS / 2);
		this.steps.then("hurt the shroomlord", () -> lords().forEach(lord -> lord.setHealth(lord.getMaxHealth() * 0.45F)));
		this.steps.idle(FIGHT_TICKS / 2 - BURNING_TICKS);
		this.steps.then("light the fuses", this::lightFuses);
		this.steps.idle(BURNING_TICKS);
		this.steps.then("stop", () -> this.server.tickRateManager().setFrozen(true));
		this.steps.then("fuses", this::checkFuses);
		this.steps.then("gallery", this::buildGallery);
		this.steps.then("collectors", this::equipCollectors);
		this.steps.then("knights", this::equipKnights);
		this.steps.then("hammers", this::throwHammers);
		this.steps.then("old friends", this::fillBuckets);
		this.steps.then("snapshot", this::finish);
	}

	static List<LivingEntity> lords(ServerLevel level) {
		List<LivingEntity> lords = new ArrayList<>();
		level.getAllEntities().forEach(entity -> {
			if (entity instanceof LivingEntity living && Goods.isOurs(EntityType.getKey(entity.getType())) && entity.getType().toShortString().equals("shroomlord")) {
				lords.add(living);
			}
		});
		return lords;
	}

	private List<LivingEntity> lords() {
		return lords(this.level);
	}

	/** Land of all kinds that the new version changes, and land that it has nothing to do with. */
	private void findPlaces() {
		addBiome("savanna", biome -> biome.is(BiomeTags.IS_SAVANNA));
		addBiome("cherry_grove", biome -> biome.is(Biomes.CHERRY_GROVE));
		addBiome("jungle", biome -> biome.is(BiomeTags.IS_JUNGLE));
		addBiome("plains", biome -> biome.is(Biomes.PLAINS));
		addBiome("forest", biome -> biome.is(Biomes.FOREST));
		addBiome("ocean", biome -> biome.is(BiomeTags.IS_OCEAN));
		addStructure("plains_village", BuiltinStructures.VILLAGE_PLAINS);
		addStructure("savanna_village", BuiltinStructures.VILLAGE_SAVANNA);
		addStructure("mushroom_hut", ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(Goods.MOD, "mushroom_hut")));
		this.places.add(Land.Place.around("nether", "the_nether", new ChunkPos(0, 0), 3));
		this.places.add(Land.Place.around("end", "the_end", new ChunkPos(0, 0), 3));
		this.places.addAll(Land.read(OldWorld.FILES.resolve(BORDERS)));
		this.places.add(Gallery.place("gallery", GALLERY));
		this.places.add(Gallery.place("arena", ARENA));
		Land.write(OldWorld.FILES.resolve(PLACES), this.places);

		for (Land.Place place : this.places) {
			long start = System.nanoTime();
			Land.hold(place.level(this.server), place.chunks());
			Report.note("old land \"" + place + "\": " + place.chunks().size() + " chunks in " + (System.nanoTime() - start) / 1_000_000 + " ms");
		}

		for (String name : List.of("gallery", "arena")) {
			this.places.stream().filter(place -> place.name().equals(name)).forEach(place -> place.chunks().forEach(pos -> this.level.setChunkForced(pos.x(), pos.z(), true)));
		}
	}

	private void addBiome(String name, Predicate<Holder<Biome>> isRight) {
		var found = this.level.findClosestBiome3d(isRight, BlockPos.ZERO.atY(64), SEARCH, 32, 64);
		add(name, found == null ? null : found.getFirst());
	}

	private void addStructure(String name, ResourceKey<Structure> structure) {
		add(name, this.level.findNearestMapStructure(net.minecraft.core.HolderSet.direct(this.server.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(structure)), BlockPos.ZERO, 100, false));
	}

	private void add(String name, BlockPos pos) {
		if (pos == null) {
			Report.wrong("there is no " + name + " in this world");
		} else {
			this.places.add(Land.Place.around(name, "overworld", ChunkPos.containing(pos), PLACE_RADIUS));
		}
	}

	/** Everybody who lives. They have some time to do whatever they do. */
	private void buildPens() {
		ServerPlayer fighter = People.join(this.server, "Fighter", this.level, Vec3.atBottomCenterOf(ARENA.offset(32, 1, 32)));
		fighter.setGameMode(GameType.SURVIVAL);
		Report.measured(this.gallery.showCreatures(Goods::isOurs, fighter, true) + " creatures of the mod and " + this.gallery.showOthers(fighter) + " others are in the pens");
	}

	/** Lets a player use an item on the top of a block. */
	static InteractionResult use(ServerPlayer player, BlockPos ground, ItemStack stack) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player.gameMode.useItemOn(player, player.level(), stack, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(ground).add(0.0, 0.5, 0.0), Direction.UP, ground, false));
	}

	private ItemStack item(String name) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(Goods.MOD, name)));
	}

	/** Lightning that flows, lights that people placed, and fuses that will burn when the server stops. */
	private void buildMachines() {
		ServerPlayer builder = People.join(this.server, "Builder", this.level, Vec3.atBottomCenterOf(ARENA.offset(70, 1, 20)));
		builder.setGameMode(GameType.CREATIVE);
		BlockPos.betweenClosed(ARENA.offset(64, 0, 0), ARENA.offset(127, 0, 63)).forEach(pos -> this.level.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS));
		BlockPos line = ARENA.offset(68, 0, 4);
		List<String> tnts = BuiltInRegistries.ITEM.keySet().stream().filter(id -> Goods.isOurs(id) && id.getPath().endsWith("_tnt")).map(Identifier::getPath).sorted().toList();

		for (String tnt : tnts) {
			for (int i = 0; i < 20; i++) {
				move(builder, line.offset(i, 1, 1));
				use(builder, line.offset(i, 0, 0), new ItemStack(Items.GUNPOWDER));
			}

			move(builder, line.offset(20, 1, 1));
			use(builder, line.offset(20, 0, 0), item(tnt));
			this.fuses.add(line.getZ() - ARENA.getZ());
			line = line.offset(0, 0, 8);
		}

		BlockPos power = ARENA.offset(100, 0, 4);

		for (int i = 0; i < 3; i++) {
			move(builder, power.offset(0, 1, 2));
			use(builder, power, Goods.special(this.server.registryAccess()).get(2 + i));

			for (int x = 1; x < 6; x++) {
				move(builder, power.offset(x, 1, 1));
				use(builder, power.offset(x, 0, 0), item(x == 3 ? "resistor" : "copper_wire"));
			}

			move(builder, power.offset(6, 1, 1));
			use(builder, power.offset(6, 0, 0), item("tesla_coil"));
			use(builder, power.offset(0, 0, 1), new ItemStack(Items.REDSTONE_BLOCK));
			use(builder, power.offset(3, 0, 1), new ItemStack(Items.LEVER));
			use(builder, power.offset(6, 0, 1), i == 1 ? Goods.special(this.server.registryAccess()).get(1) : item("thors_hammer"));
			power = power.offset(0, 0, 8);
		}

		// That someone placed the last two is remembered with the land, because they could also have grown there.
		List<Item> lights = List.of(Items.TORCH, Items.LANTERN, Items.GLOWSTONE, Items.SHROOMLIGHT, Items.CRYING_OBSIDIAN, Items.AMETHYST_CLUSTER);

		for (int i = 0; i < lights.size(); i++) {
			move(builder, ARENA.offset(68 + i * 4, 1, 60));
			use(builder, ARENA.offset(68 + i * 4, 0, 61), new ItemStack(lights.get(i)));
		}

		People.leave(builder);
	}

	static void move(ServerPlayer player, BlockPos pos) {
		player.snapTo(Vec3.atBottomCenterOf(pos));
	}

	private void lightFuses() {
		ServerPlayer builder = People.join(this.server, "Builder");

		for (int z : this.fuses) {
			BlockPos first = ARENA.offset(68, 1, z);
			move(builder, first.offset(-1, 0, 1));
			use(builder, first, new ItemStack(Items.FLINT_AND_STEEL));
		}

		People.leave(builder);
	}

	/** Each of them has to be on its way to its TNT when everything is saved. */
	private void checkFuses() {
		for (int z : this.fuses) {
			long burning = BlockPos.betweenClosedStream(ARENA.offset(68, 1, z), ARENA.offset(87, 1, z)).map(this.level::getBlockState)
					.filter(state -> state.is(Dynamite.GUNPOWDER_FUSE) && state.getValue(GunpowderFuseBlock.BURNING) > 0).count();
			BlockState end = this.level.getBlockState(endOfFuse(z));
			Report.check(burning > 0 && end.getBlock() instanceof FilledTntBlock, "the fuse " + z + " burns and leads to " + end.getBlock(), burning + " of its blocks burn, and it leads to " + end);
		}

		try {
			Files.write(OldWorld.FILES.resolve(FUSES), this.fuses.stream().map(String::valueOf).toList());
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	static List<Integer> readFuses() {
		try {
			return Files.readAllLines(OldWorld.FILES.resolve(FUSES)).stream().map(Integer::valueOf).toList();
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	static BlockPos endOfFuse(int z) {
		return ARENA.offset(88, 1, z);
	}

	/** The boss and one of each enemy around a player whom they can't kill. */
	private void startFight() {
		ServerPlayer fighter = People.find(this.server, "Fighter");
		BlockPos.betweenClosed(ARENA, ARENA.offset(63, 0, 63)).forEach(pos -> this.level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS));
		BlockPos.betweenClosed(ARENA, ARENA.offset(63, 12, 63)).forEach(pos -> {
			if (pos.getX() == ARENA.getX() || pos.getZ() == ARENA.getZ() || pos.getX() == ARENA.getX() + 63 || pos.getZ() == ARENA.getZ() + 63) {
				this.level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		});
		BlockPos middle = ARENA.offset(32, 1, 32);
		move(fighter, middle);
		fighter.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 1_000_000, 4));
		List<EntityType<?>> enemies = BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(Goods::isOurs).sorted().<EntityType<?>>map(BuiltInRegistries.ENTITY_TYPE::getValue)
				.filter(type -> type.canSerialize() && !type.toShortString().equals("shroomlord") && type.create(this.level, EntitySpawnReason.LOAD) instanceof Mob).toList();
		List<Vec3> spots = Gallery.spots(middle, enemies.size(), 20.0);

		for (int i = 0; i < enemies.size(); i++) {
			Mob mob = (Mob) enemies.get(i).spawn(this.level, BlockPos.containing(spots.get(i)), EntitySpawnReason.COMMAND);
			mob.setPersistenceRequired();
			mob.setTarget(fighter);
		}

		if (!Shroomlord.awaken(this.level, middle.offset(9, 0, 0), 90.0F, fighter)) {
			Report.wrong("the shroomlord has no room");
		}
	}

	/** Everything that must not move: it stays like that until the world is opened again. */
	private void buildGallery() {
		var registries = this.server.registryAccess();
		ServerPlayer fighter = People.find(this.server, "Fighter");
		List<LivingEntity> lords = lords();
		Report.check(lords.size() == 1, "the fight with the shroomlord is not over", lords.size() + " of them");
		lords.forEach(lord -> Report.note("he is at " + Snapshot.save(lord)));
		Report.measured(this.gallery.showCreatures(Goods::isOurs, fighter, false) + " things that fly");
		Report.measured(this.gallery.showBlocks(Goods::isOurs) + " states of blocks");
		List<ItemStack> goods = allGoods();
		Report.measured(this.gallery.showItems(goods) + " kinds of stacks in chests");

		// In all other places where the game keeps items.
		BlockPos shelf = ARENA.offset(64, 0, 64);
		BlockPos.betweenClosed(shelf, shelf.offset(40, 0, 30)).forEach(pos -> this.level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
		int x = 0;

		for (String alloy : Goods.ALLOYS) {
			List<ItemStack> suit = Goods.suit(this.server, "diamond", alloy);
			ArmorStand stand = EntityTypes.ARMOR_STAND.create(this.level, EntitySpawnReason.COMMAND);
			Mob zombie = EntityTypes.ZOMBIE.create(this.level, EntitySpawnReason.COMMAND);
			stand.snapTo(Vec3.atBottomCenterOf(shelf.offset(x, 1, 2)));
			zombie.snapTo(Vec3.atBottomCenterOf(shelf.offset(x, 1, 5)));
			zombie.setPersistenceRequired();
			wear(stand, suit);
			wear(zombie, suit);
			this.level.addFreshEntity(stand);
			this.level.addFreshEntity(zombie);
			this.level.setBlock(shelf.offset(x, 1, 8), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			ItemFrame frame = new ItemFrame(this.level, shelf.offset(x, 1, 9), Direction.SOUTH);
			frame.setItem(suit.getFirst(), false);
			this.level.addFreshEntity(frame);
			ItemEntity item = new ItemEntity(this.level, shelf.getX() + x + 0.5, shelf.getY() + 1.0, shelf.getZ() + 12.5, suit.getLast().copy(), 0.0, 0.0, 0.0);
			this.level.addFreshEntity(item);
			x += 3;
		}

		// Chests that nobody has opened.
		x = 0;

		for (String table : List.of(Goods.MOD + ":chests/mushroom_hut", "minecraft:chests/simple_dungeon", "minecraft:chests/abandoned_mineshaft", "minecraft:chests/desert_pyramid",
				"minecraft:chests/ruined_portal", "minecraft:chests/bastion_treasure", "minecraft:chests/ancient_city", "minecraft:chests/woodland_mansion", "minecraft:chests/igloo_chest")) {
			BlockPos pos = shelf.offset(x, 1, 20);
			this.level.setBlock(pos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
			ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(table));
			((RandomizableContainerBlockEntity) this.level.getBlockEntity(pos)).setLootTable(key, 12345L + x);
			x += 3;
		}

		new Snapshot(Goods.describe(this.server)).write(OldWorld.FILES.resolve(KNOWN));
	}

	static BlockPos lootChests() {
		return ARENA.offset(64, 1, 84);
	}

	private List<ItemStack> allGoods() {
		List<ItemStack> goods = Goods.all(this.server, Goods::isOurs);
		goods.addAll(Goods.special(this.server.registryAccess()));
		return goods;
	}

	private static void wear(LivingEntity entity, List<ItemStack> suit) {
		List<EquipmentSlot> slots = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

		for (int i = 0; i < slots.size(); i++) {
			entity.setItemSlot(slots.get(i), suit.get(i).copy());
		}
	}

	private void equipCollectors() {
		List<ItemStack> goods = allGoods();
		List<ServerPlayer> collectors = equip(this.server, COLLECTOR, goods, Goods::isOurs);
		Report.measured(goods.size() + " stacks with " + collectors.size() + " players");
		// Like someone who has held all kinds of spores, no matter who of them got them.
		Report.measured("the first of them learned " + collectors.getFirst().awardRecipes(this.server.getRecipeManager().getRecipes().stream()
				.filter(recipe -> Goods.isOurs(recipe.id().identifier()) && recipe.id().identifier().getPath().endsWith("_spore_ball")).toList()) + " recipes for spore balls");
	}

	/**
	 * Lets players join who carry all of this in their inventories and ender chests.
	 *
	 * @param name what they are called, with a number behind it
	 * @param isUsed what they have used and killed
	 */
	static List<ServerPlayer> equip(MinecraftServer server, String name, List<ItemStack> goods, Predicate<Identifier> isUsed) {
		List<ServerPlayer> players = new ArrayList<>();
		int taken = 0;

		while (taken < goods.size()) {
			ServerPlayer player = People.join(server, name + players.size(), server.overworld(), Vec3.atBottomCenterOf(ARENA.offset(71 + players.size(), 1, 50)));
			players.add(player);
			player.setGameMode(GameType.SURVIVAL);

			for (int slot = 0; slot < 36 && taken < goods.size(); slot++) {
				player.getInventory().setItem(slot, goods.get(taken++).copy());
			}

			for (int slot = 0; slot < player.getEnderChestInventory().getContainerSize() && taken < goods.size(); slot++) {
				player.getEnderChestInventory().setItem(slot, goods.get(taken++).copy());
			}

			// Like someone who just picked it all up.
			player.inventoryMenu.broadcastChanges();
			BuiltInRegistries.ITEM.keySet().stream().filter(isUsed).forEach(id -> player.awardStat(Stats.ITEM_USED.get(BuiltInRegistries.ITEM.getValue(id)), 3));
			BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(isUsed).forEach(id -> player.awardStat(Stats.ENTITY_KILLED.get(BuiltInRegistries.ENTITY_TYPE.getValue(id)), 2));
		}

		return players;
	}

	/** One for each alloy, and one with the spore chestplate. All effects of the mod are on them. */
	private void equipKnights() {
		for (int i = 0; i <= Goods.ALLOYS.size(); i++) {
			ServerPlayer player = People.join(this.server, KNIGHT + i, this.level, Vec3.atBottomCenterOf(ARENA.offset(70 + i, 1, 55)));
			player.setGameMode(GameType.SURVIVAL);

			if (i < Goods.ALLOYS.size()) {
				wear(player, Goods.suit(this.server, "iron", Goods.ALLOYS.get(i)).stream().map(stack -> Goods.adorn(this.server.registryAccess(), stack)).toList());
			} else {
				player.setItemSlot(EquipmentSlot.CHEST, Goods.adorn(this.server.registryAccess(), item("spore_chestplate")));
				// It has just helped, and remembers that.
				player.setHealth(1.5F);
				SporeChestplate.update(player);
			}

			BuiltInRegistries.MOB_EFFECT.listElements().filter(effect -> Goods.isOurs(effect.key().identifier())).forEach(effect -> player.addEffect(new MobEffectInstance(effect, 1234, 1)));
			player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 555, 0));
			// What the armor does to them begins at once, and is saved with them.
			player.doTick();
			player.setItemInHand(InteractionHand.MAIN_HAND, item("thors_hammer"));
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		}
	}

	/** In the air while its owner is away, and with people who died. */
	private void throwHammers() {
		ServerPlayer thrower = People.join(this.server, "Thrower", this.level, Vec3.atBottomCenterOf(ARENA.offset(66, 1, 40)));
		thrower.setGameMode(GameType.SURVIVAL);
		ItemStack flying = Goods.adorn(this.server.registryAccess(), item("thors_hammer"));
		ThrownHammer hammer = new ThrownHammer(this.level, thrower, flying, 4);
		hammer.setPos(Vec3.atCenterOf(ARENA.offset(90, 6, 40)));
		hammer.setDeltaMovement(0.5, 0.1, 0.0);
		this.level.addFreshEntity(hammer);

		for (String name : List.of("Dead", "Risen")) {
			ServerPlayer player = People.join(this.server, name, this.level, Vec3.atBottomCenterOf(ARENA.offset(name.equals("Dead") ? 74 : 80, 1, 44)));
			player.setGameMode(GameType.SURVIVAL);
			player.getInventory().setItem(3, Goods.adorn(this.server.registryAccess(), item("thors_hammer")));
			player.getInventory().setItem(17, Goods.special(this.server.registryAccess()).get(1));
			player.getInventory().setItem(5, item("dynamite"));
			player.kill(this.level);

			if (name.equals("Risen")) {
				this.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
			}
		}
	}

	/** Somebody carries villagers around, with the villager buckets and with one from the time before them. */
	private void fillBuckets() {
		ServerPlayer player = People.join(this.server, Buckets.CARRIER, this.level, Vec3.atBottomCenterOf(ARENA.offset(70, 1, 80)));
		player.setGameMode(GameType.SURVIVAL);
		List<Villager> villagers = new ArrayList<>();
		this.level.getAllEntities().forEach(entity -> {
			if (entity instanceof Villager villager && villager.hasCustomName()) {
				villagers.add(villager);
			}
		});
		villagers.sort(java.util.Comparator.comparing(villager -> villager.getCustomName().getString()));
		CompoundTag carried = new CompoundTag();

		for (int slot = 0; slot < (Buckets.arePresent() ? 4 : 1); slot++) {
			Villager villager = villagers.get(slot);
			move(player, villager.blockPosition());
			player.getInventory().setSelectedSlot(slot);
			carried.put("" + slot, slot == 0 ? Buckets.fillOldOne(player, villager) : Buckets.pickUp(player, villager));
		}

		new Snapshot(carried).write(Buckets.file());

		if (Buckets.arePresent()) {
			// The world remembers who came out of a bucket, so that nobody comes out twice.
			player.getInventory().setSelectedSlot(carried.size());
			// Some have climbed onto the block where they work.
			Buckets.carry(player, villagers.stream().filter(villager -> !villager.isRemoved() && this.level.getBlockState(villager.blockPosition()).isAir()
					&& this.level.getBlockState(villager.blockPosition().below()).is(Blocks.STONE)).findFirst().orElseThrow());
		}

		move(player, ARENA.offset(70, 1, 80));
	}

	static CommandSourceStack operator(ServerPlayer player) {
		return player.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS);
	}

	private void finish() {
		Snapshot snapshot = Snapshot.empty();
		this.server.getPlayerList().getPlayers().forEach(player -> snapshot.addPlayer(player.getScoreboardName(), player));
		People.leaveAll(this.server);
		addLand(this.server, this.places, snapshot);
		CompoundTag ids = Snapshot.read(OldWorld.FILES.resolve(KNOWN)).part("ids");
		snapshot.reportNames(ids);
		snapshot.reportAttachments(ids.getCompoundOrEmpty(Goods.ATTACHMENTS).keySet());
		CompoundTag progress = Progress.read(this.server);
		Report.measured("the players have " + Progress.describe(progress));
		snapshot.all().put(Snapshot.PROGRESS, progress);
		snapshot.write(OldWorld.FILES.resolve(FILLED));
	}

	static void addLand(MinecraftServer server, List<Land.Place> places, Snapshot snapshot) {
		for (Land.Place place : places) {
			Set<ChunkPos> chunks = place.chunks();
			chunks.forEach(pos -> snapshot.addChunk(place.level(server), pos));
			snapshot.addEntities(place.level(server), chunks);
		}

		server.getAllLevels().forEach(snapshot::addLevel);
	}
}
