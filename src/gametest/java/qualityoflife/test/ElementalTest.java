package qualityoflife.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.elemental.Earthquake;
import qualityoflife.elemental.Elementals;
import qualityoflife.elemental.Graze;
import qualityoflife.elemental.GrazeBall;
import qualityoflife.elemental.Wave;
import qualityoflife.elemental.WaveBall;
import qualityoflife.elemental.WaveSplash;
import qualityoflife.metallurgy.Metallurgy;

public class ElementalTest {
	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	/** A tank full of water, as big as the room. */
	private static void tank(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean isWall = pos.getX() == 0 || pos.getX() == 7 || pos.getY() == 0 || pos.getZ() == 0 || pos.getZ() == 7;
			helper.setBlock(pos.immutable(), isWall ? Blocks.GLASS : Blocks.WATER);
		});
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(6.0));
	}

	private static <T extends Mob> T put(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.snapTo(helper.absoluteVec(pos));
		mob.setPersistenceRequired();
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** Someone who stays where they are, and has health to spare. */
	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = put(helper, type, pos);
		mob.setNoAi(true);
		mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
		return mob;
	}

	private static ServerPlayer player(GameTestHelper helper, Vec3 pos) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(pos), 0.0F, 0.0F);
		return player;
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private static Map<BlockPos, BlockState> blocks(GameTestHelper helper) {
		Map<BlockPos, BlockState> blocks = new HashMap<>();
		BlockPos.betweenClosed(-2, -1, -2, 9, 8, 9).forEach(pos -> blocks.put(pos.immutable(), helper.getBlockState(pos)));
		return blocks;
	}

	// What they drop, and what that is good for

	private static void assertDrops(GameTestHelper helper, EntityType<? extends Mob> type, Item item, int least, int most) {
		ServerLevel level = helper.getLevel();
		int fewest = Integer.MAX_VALUE;
		int greatest = 0;

		for (int i = 0; i < 100; i++) {
			Mob mob = dummy(helper, type, new Vec3(3.5, 2.0, 3.5));
			mob.kill(level);
			List<ItemEntity> items = all(helper, ItemEntity.class);
			helper.assertTrue(items.stream().allMatch(drop -> drop.getItem().is(item)), type + " drops " + items);
			int count = items.stream().mapToInt(drop -> drop.getItem().getCount()).sum();
			fewest = Math.min(fewest, count);
			greatest = Math.max(greatest, count);
			items.forEach(Entity::discard);
			mob.discard();
		}

		helper.assertTrue(fewest == least && greatest == most, type + " drops " + fewest + " to " + greatest);
	}

	@GameTest
	public void theyDropRods(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		assertDrops(helper, Elementals.GRAZE, Elementals.GRAZE_ROD, 1, 2);
		assertDrops(helper, Elementals.WAVE, Elementals.WAVE_ROD, 1, 1);
		helper.succeed();
	}

	@GameTest
	public void rodsMakeBalls(GameTestHelper helper) {
		for (Item[] pair : new Item[][] {{Elementals.GRAZE_ROD, Elementals.GRAZE_BALL}, {Elementals.WAVE_ROD, Elementals.WAVE_BALL}}) {
			CraftingInput input = CraftingInput.of(1, 1, List.of(new ItemStack(pair[0])));
			ItemStack made = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
					.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
			helper.assertTrue(made.is(pair[1]) && made.getCount() == 4, pair[0] + " made " + made);
		}

		helper.succeed();
	}

	/** Our sounds are made of those of the game. A wrong name would only be silent. */
	@GameTest
	public void allSoundsExist(GameTestHelper helper) {
		Set<String> named = new HashSet<>();

		try (InputStream file = ElementalTest.class.getResourceAsStream("/assets/quality_of_life/sounds.json")) {
			JsonObject sounds = JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();

			for (Map.Entry<String, JsonElement> sound : sounds.entrySet()) {
				named.add(sound.getKey());

				for (JsonElement part : sound.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
					if (part.isJsonObject() && part.getAsJsonObject().has("type") && part.getAsJsonObject().get("type").getAsString().equals("event")) {
						String name = part.getAsJsonObject().get("name").getAsString();
						helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(Identifier.parse(name)), sound.getKey() + " plays " + name + ", which does not exist");
					}
				}
			}
		} catch (IOException problem) {
			throw new java.io.UncheckedIOException(problem);
		}

		List<String> silent = BuiltInRegistries.SOUND_EVENT.keySet().stream().filter(id -> id.getNamespace().equals("quality_of_life"))
				.map(Identifier::getPath).filter(id -> !named.contains(id)).toList();
		helper.assertTrue(silent.isEmpty(), "Without a sound: " + silent);
		helper.succeed();
	}

	// Where they live

	private static boolean spawnsAt(GameTestHelper helper, BlockPos pos, EntityType<?> type) {
		ServerLevel level = helper.getLevel();
		return level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), MobCategory.MONSTER, helper.absolutePos(pos))
				.unwrap().stream().anyMatch(spawner -> spawner.value().type() == type);
	}

	/** Nowhere in the normal world, not even in dark forests and deep oceans. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void theyLiveNowhereElse(GameTestHelper helper) {
		BlockPos spot = new BlockPos(3, 3, 3);

		for (ResourceKey<Biome> biome : List.of(Biomes.DARK_FOREST, Biomes.PALE_GARDEN, Biomes.DEEP_OCEAN, Biomes.OCEAN, Biomes.PLAINS, Biomes.NETHER_WASTES, Biomes.THE_END)) {
			setBiome(helper, biome);
			helper.assertTrue(helper.getLevel().getBiome(helper.absolutePos(spot)).is(biome), "The test has the wrong biome");
			helper.assertTrue(!spawnsAt(helper, spot, Elementals.GRAZE) && !spawnsAt(helper, spot, Elementals.WAVE), "They live in " + biome.identifier());
		}

		setBiome(helper, Biomes.PLAINS);
		helper.succeed();
	}

	/** Tells the world that such a structure stands here, without building it. */
	private static void pretend(GameTestHelper helper, ResourceKey<Structure> key, boolean stands) {
		ServerLevel level = helper.getLevel();
		Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(key).value();
		BlockPos from = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos to = helper.absolutePos(new BlockPos(6, 6, 6));
		StructurePiece piece = new StructurePiece(StructurePieceType.WOODLAND_MANSION_PIECE, 0, BoundingBox.fromCorners(from, to)) {
			@Override
			protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			}

			@Override
			public void postProcess(WorldGenLevel world, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {
			}
		};
		ChunkPos home = ChunkPos.containing(from);
		level.getChunkAt(from).setStartForStructure(structure, stands ? new StructureStart(structure, home, 0, new PiecesContainer(List.of(piece))) : StructureStart.INVALID_START);

		if (stands) {
			ChunkPos.rangeClosed(home, ChunkPos.containing(to)).forEach(chunk -> level.getChunk(chunk.x(), chunk.z()).addReferenceForStructure(structure, home.pack()));
		} else {
			ChunkPos.rangeClosed(home, ChunkPos.containing(to)).forEach(chunk -> level.getChunk(chunk.x(), chunk.z()).setAllReferences(Map.of()));
		}
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void theyLiveInMansionsAndMonuments(GameTestHelper helper) {
		BlockPos inside = new BlockPos(3, 3, 3);
		BlockPos outside = new BlockPos(3, 7, 3);

		for (ResourceKey<Structure> key : List.of(BuiltinStructures.WOODLAND_MANSION, BuiltinStructures.OCEAN_MONUMENT, BuiltinStructures.STRONGHOLD)) {
			pretend(helper, key, true);
			boolean grazes = spawnsAt(helper, inside, Elementals.GRAZE);
			boolean waves = spawnsAt(helper, inside, Elementals.WAVE);
			boolean others = spawnsAt(helper, inside, key == BuiltinStructures.OCEAN_MONUMENT ? EntityTypes.GUARDIAN : EntityTypes.ZOMBIE);
			ServerLevel level = helper.getLevel();
			var all = level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), MobCategory.MONSTER, helper.absolutePos(inside)).unwrap();
			double guardians = all.stream().filter(spawner -> spawner.value().type() == EntityTypes.GUARDIAN).mapToInt(spawner -> spawner.weight()).sum()
					/ (double) all.stream().mapToInt(spawner -> spawner.weight()).sum();
			boolean anyOutside = spawnsAt(helper, outside, Elementals.GRAZE) || spawnsAt(helper, outside, Elementals.WAVE);
			pretend(helper, key, false);
			helper.assertTrue(grazes == (key == BuiltinStructures.WOODLAND_MANSION), "Grazes in " + key.identifier() + ": " + grazes);
			helper.assertTrue(waves == (key == BuiltinStructures.OCEAN_MONUMENT), "Waves in " + key.identifier() + ": " + waves);
			helper.assertTrue(key != BuiltinStructures.OCEAN_MONUMENT || guardians > 0.8, "Only this share is left for guardians: " + guardians);
			helper.assertTrue(others, "The other monsters are gone from " + key.identifier());
			helper.assertTrue(!anyOutside, "They live around " + key.identifier());
		}

		helper.succeed();
	}

	private static void setBiome(GameTestHelper helper, ResourceKey<Biome> biome) {
		BlockPos from = helper.absolutePos(BlockPos.ZERO);
		BlockPos to = helper.absolutePos(new BlockPos(7, 7, 7));
		helper.getLevel().getServer().getCommands().performPrefixedCommand(helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput(),
				"fillbiome %d %d %d %d %d %d %s".formatted(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(), biome.identifier()));
	}

	/** They look like their forest, and stay like that wherever they go. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void grazesMatchTheirForest(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		ServerLevel level = helper.getLevel();
		BlockPos spot = helper.absolutePos(new BlockPos(3, 2, 3));

		for (ResourceKey<Biome> biome : List.of(Biomes.PALE_GARDEN, Biomes.DARK_FOREST)) {
			setBiome(helper, biome);
			helper.assertTrue(level.getBiome(spot).is(biome), "The test has the wrong forest");
			boolean isPale = biome == Biomes.PALE_GARDEN;
			Graze graze = Elementals.GRAZE.spawn(level, spot, EntitySpawnReason.NATURAL);
			helper.assertTrue(graze.isPale() == isPale, "Wrong colors in " + biome.identifier());
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			graze.saveWithoutId(output);
			Graze loaded = Elementals.GRAZE.create(level, EntitySpawnReason.LOAD);
			loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
			helper.assertTrue(loaded.isPale() == isPale, "Wrong colors after loading in " + biome.identifier());
			graze.discard();
		}

		setBiome(helper, Biomes.PLAINS);
		helper.succeed();
	}

	// The graze

	/** A graze alone in a room with someone it does not like. */
	@GameTest(maxTicks = 300)
	public void grazeJumpsAndTheGroundShakes(GameTestHelper helper) {
		// Grass would spread or die on its own.
		floor(helper, Blocks.MOSS_BLOCK);
		helper.setBlock(new BlockPos(5, 2, 1), Blocks.POPPY);
		Map<BlockPos, BlockState> before = blocks(helper);
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.5, 2.0, 6.5));
		Graze graze = put(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 1.5));
		graze.setTarget(victim);
		double ground = graze.getY();
		double[] highest = {0.0};
		Set<Graze.Stance> seen = new HashSet<>();
		helper.onEachTick(() -> {
			highest[0] = Math.max(highest[0], graze.getY() - ground);
			seen.add(graze.stance());
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!all(helper, Earthquake.class).isEmpty(), "No earthquake")).thenExecute(() -> {
			helper.assertTrue(highest[0] > 3.0 && highest[0] < 4.5, "It jumped " + highest[0] + " blocks high");
			helper.assertTrue(seen.contains(Graze.Stance.CROUCHING) && seen.contains(Graze.Stance.LEAPING), "It only did this: " + seen);
			helper.assertTrue(graze.onGround(), "The ground shakes before it lands");
			double distance = graze.position().subtract(victim.position()).horizontalDistance();
			System.out.println("ELEMENTAL a graze jumped " + highest[0] + " high and landed " + distance + " from its enemy");
			helper.assertTrue(distance < 2.6, "It landed " + distance + " away");
			graze.setNoAi(true);
		}).thenIdle(25).thenExecute(() -> {
			helper.assertTrue(lost(victim) == Earthquake.Size.LARGE.damage, "The ground did " + lost(victim) + " damage");
			helper.assertTrue(lost(graze) == 0.0F, "It hurt itself");
			helper.assertTrue(all(helper, Earthquake.class).isEmpty(), "The ground still shakes");
			Map<BlockPos, BlockState> after = blocks(helper);
			helper.assertTrue(before.equals(after), "It changed the ground");
		}).thenSucceed();
	}

	/** On open ground everyone in reach is thrown up once, and nobody else. */
	@GameTest(maxTicks = 80)
	public void earthquakeThrowsEveryoneUpOnce(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Graze graze = dummy(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 3.5));
		List<Mob> victims = new ArrayList<>();

		for (Vec3 spot : List.of(new Vec3(1.5, 2.0, 1.5), new Vec3(6.5, 2.0, 3.5), new Vec3(3.5, 2.0, 7.0))) {
			victims.add(put(helper, EntityTypes.VILLAGER, spot));
		}

		Mob zombie = dummy(helper, EntityTypes.HUSK, new Vec3(1.5, 2.0, 5.5));
		// It flies over the ring, as if it had jumped.
		Mob jumping = dummy(helper, EntityTypes.VILLAGER, new Vec3(5.5, 2.9, 5.5));
		victims.forEach(victim -> victim.setSpeed(0.0F));
		double ground = helper.absoluteVec(new Vec3(0.0, 2.0, 0.0)).y;
		double[] highest = new double[victims.size()];
		helper.onEachTick(() -> {
			for (int i = 0; i < highest.length; i++) {
				highest[i] = Math.max(highest[i], victims.get(i).getY() - ground);
			}
		});
		Earthquake.start(helper.getLevel(), graze.position(), Earthquake.Size.LARGE, graze);
		helper.startSequence().thenIdle(35).thenExecute(() -> {
			for (int i = 0; i < highest.length; i++) {
				helper.assertTrue(lost(victims.get(i)) == Earthquake.Size.LARGE.damage, "Villager " + i + " lost " + lost(victims.get(i)));
				helper.assertTrue(highest[i] > 0.8 && highest[i] < 2.5, "Villager " + i + " flew " + highest[i] + " high");
			}

			helper.assertTrue(lost(zombie) == 0.0F, "It hurts other monsters");
			helper.assertTrue(lost(jumping) == 0.0F, "It hurts those in the air");
			helper.assertTrue(lost(graze) == 0.0F, "It hurts itself");
		}).thenSucceed();
	}

	@GameTest(maxTicks = 60)
	public void wallsStopAnEarthquake(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(-3, 2, 5, 10, 4, 5).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		Mob behind = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 6.5));
		Mob before = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 4.4));
		helper.setBlock(new BlockPos(1, 2, 2), Blocks.STONE);
		// One block higher.
		Mob above = dummy(helper, EntityTypes.VILLAGER, new Vec3(1.5, 3.0, 2.5));
		Graze graze = dummy(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 2.5));
		Earthquake.start(helper.getLevel(), graze.position(), Earthquake.Size.LARGE, graze);
		helper.startSequence().thenIdle(30).thenExecute(() -> {
			helper.assertTrue(lost(behind) == 0.0F, "It went through the wall");
			helper.assertTrue(lost(before) > 0.0F, "Nothing happened before the wall");
			helper.assertTrue(lost(above) > 0.0F, "It does not get up one block");
		}).thenSucceed();
	}

	/** Someone in a pond is not safe from it, and neither is someone on the bank from one in the pond. */
	@GameTest(maxTicks = 300)
	public void grazeAttacksInShallowWater(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 2, 0, 7, 2, 7).forEach(pos -> {
			boolean isBank = pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7;
			helper.setBlock(pos.immutable(), isBank ? Blocks.STONE : Blocks.WATER);
		});
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(5.5, 2.0, 5.5));
		Graze graze = put(helper, Elementals.GRAZE, new Vec3(2.5, 2.0, 2.5));
		graze.setTarget(victim);
		helper.succeedWhen(() -> helper.assertTrue(lost(victim) >= 2 * Earthquake.Size.LARGE.damage, "It only did " + lost(victim) + " damage"));
	}

	/** On both steps of stairs, on slabs, snow and paths. */
	@GameTest(maxTicks = 60)
	public void earthquakeReachesUnevenGround(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Map<Mob, String> victims = new HashMap<>();
		// The high side of these stairs is in the north.
		helper.setBlock(new BlockPos(1, 2, 3), Blocks.STONE_STAIRS);
		victims.put(dummy(helper, EntityTypes.CHICKEN, new Vec3(1.5, 2.5, 3.79)), "the lower step");
		helper.setBlock(new BlockPos(5, 2, 3), Blocks.STONE_STAIRS);
		victims.put(dummy(helper, EntityTypes.CHICKEN, new Vec3(5.5, 3.0, 3.21)), "the upper step");
		helper.setBlock(new BlockPos(3, 2, 5), Blocks.STONE_SLAB);
		victims.put(dummy(helper, EntityTypes.CHICKEN, new Vec3(3.5, 2.5, 5.5)), "a slab");
		helper.setBlock(new BlockPos(3, 1, 1), Blocks.DIRT_PATH);
		victims.put(dummy(helper, EntityTypes.CHICKEN, new Vec3(3.5, 1.9375, 1.5)), "a path");
		helper.setBlock(new BlockPos(5, 2, 5), Blocks.MOSS_CARPET);
		victims.put(dummy(helper, EntityTypes.CHICKEN, new Vec3(5.5, 2.0625, 5.5)), "a carpet");
		Graze graze = dummy(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 3.5));
		Earthquake.start(helper.getLevel(), graze.position(), Earthquake.Size.LARGE, graze);
		helper.startSequence().thenIdle(30).thenExecute(() -> {
			List<String> safe = victims.entrySet().stream().filter(victim -> lost(victim.getKey()) == 0.0F).map(Map.Entry::getValue).toList();
			helper.assertTrue(safe.isEmpty(), "Nothing happens on " + safe);
		}).thenSucceed();
	}

	/** As in a mansion. It still gets to its enemy, and does not hit its head. */
	@GameTest(maxTicks = 300)
	public void grazeJumpsLowerBelowACeiling(GameTestHelper helper) {
		floor(helper, Blocks.DARK_OAK_PLANKS);
		BlockPos.betweenClosed(0, 5, 0, 7, 5, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.DARK_OAK_PLANKS));
		Mob victim = dummy(helper, EntityTypes.VILLAGER, new Vec3(3.5, 2.0, 6.5));
		Graze graze = put(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 1.5));
		graze.setTarget(victim);
		double ground = graze.getY();
		double[] highest = {0.0};
		boolean[] hitHead = {false};
		helper.onEachTick(() -> {
			highest[0] = Math.max(highest[0], graze.getY() - ground);
			hitHead[0] |= graze.verticalCollision && !graze.onGround();
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(lost(victim) > 0.0F, "It does not get there")).thenExecute(() -> {
			System.out.println("ELEMENTAL below a ceiling 3 blocks high a graze jumped " + highest[0] + " high");
			helper.assertTrue(highest[0] > 0.8 && highest[0] < 1.21 && !hitHead[0], "It jumped " + highest[0] + " high");
		}).thenSucceed();
	}

	/** Falling never hurts it, whether it jumped or not. */
	@GameTest
	public void grazesSurviveFalling(GameTestHelper helper) {
		Graze graze = dummy(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 3.5));
		helper.assertTrue(!graze.causeFallDamage(30.0, 1.0F, helper.getLevel().damageSources().fall()) && lost(graze) == 0.0F, "Falling hurts it");
		helper.succeed();
	}

	// The graze ball

	/** Lets a ball fly until it is gone, all at once. */
	private static Vec3 fly(GameTestHelper helper, Projectile ball, Vec3 from, Vec3 way, float speed) {
		ball.setPos(helper.absoluteVec(from));
		ball.shoot(way.x, way.y, way.z, speed, 0.0F);
		helper.getLevel().addFreshEntity(ball);
		Vec3 last = ball.position();

		for (int i = 0; i < 80 && !ball.isRemoved(); i++) {
			ball.tick();
			ball.tickCount++;
			last = ball.position();
		}

		helper.assertTrue(ball.isRemoved(), "It never stopped");
		return last;
	}

	private static void dropGrazeBall(GameTestHelper helper, LivingEntity thrower, double x, double z) {
		fly(helper, new GrazeBall(helper.getLevel(), thrower, new ItemStack(Elementals.GRAZE_BALL)), new Vec3(x, 5.0, z), new Vec3(0.0, -1.0, 0.0), 1.0F);
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(-2, 0, -2, 9, 7, 9).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	@GameTest(maxTicks = 60)
	public void grazeBallMakesASmallEarthquake(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper, new Vec3(3.5, 2.0, 1.8));
		Mob near = dummy(helper, EntityTypes.HUSK, new Vec3(4.9, 2.0, 3.5));
		Mob far = dummy(helper, EntityTypes.HUSK, new Vec3(7.4, 2.0, 3.5));
		Wolf wolf = dummy(helper, EntityTypes.WOLF, new Vec3(3.5, 2.0, 4.8));
		wolf.tame(player);
		dropGrazeBall(helper, player, 3.5, 3.5);
		helper.assertTrue(all(helper, Earthquake.class).size() == 1 && all(helper, Earthquake.class).getFirst().size() == Earthquake.Size.SMALL, "No small earthquake");
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			helper.assertTrue(lost(near) > Earthquake.Size.SMALL.damage * 0.85F && lost(near) <= Earthquake.Size.SMALL.damage, "The husk lost " + lost(near));
			helper.assertTrue(lost(far) == 0.0F, "It reaches too far");
			helper.assertTrue(lost(player) == 0.0F && lost(wolf) == 0.0F, "It hurt whoever threw it, or their dog");
			player.discard();
		}).thenSucceed();
	}

	/** "Barely mess up the ground": a few blocks get cracks, nothing is lost. */
	@GameTest
	public void grazeBallBarelyChangesTheGround(GameTestHelper helper) {
		ServerPlayer player = player(helper, new Vec3(0.5, 2.0, 0.5));
		int most = 0;
		int sum = 0;

		for (int i = 0; i < 40; i++) {
			floor(helper, Blocks.GRASS_BLOCK);
			dropGrazeBall(helper, player, 3.5, 3.5);
			all(helper, Earthquake.class).forEach(Entity::discard);
			int cracked = count(helper, Blocks.DIRT);
			most = Math.max(most, cracked);
			sum += cracked;
			helper.assertTrue(count(helper, Blocks.DIRT) + count(helper, Blocks.GRASS_BLOCK) == 128, "Blocks are gone");
		}

		System.out.println("ELEMENTAL a graze ball cracks " + sum / 40.0 + " blocks, and never more than " + most);
		helper.assertTrue(sum > 40 && sum < 40 * 7 && most <= 13, "It cracked " + sum + " blocks in 40 tries, and up to " + most);
		player.discard();
		helper.succeed();
	}

	/** What people build and plant stays. */
	@GameTest
	public void grazeBallSparesBuildings(GameTestHelper helper) {
		ServerPlayer player = player(helper, new Vec3(0.5, 2.0, 0.5));

		for (Block ground : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.DIAMOND_BLOCK, Blocks.OBSIDIAN, Blocks.DIRT_PATH, Blocks.GLASS)) {
			floor(helper, ground);

			for (int i = 0; i < 10; i++) {
				dropGrazeBall(helper, player, 3.5, 3.5);
			}

			helper.assertTrue(count(helper, ground) == 128, "It broke " + ground);
		}

		floor(helper, Blocks.GRASS_BLOCK);
		BlockPos.betweenClosed(1, 2, 1, 6, 2, 6).forEach(pos -> helper.setBlock(pos.immutable(), (pos.getX() + pos.getZ()) % 2 == 0 ? Blocks.TORCH : Blocks.OAK_SAPLING));

		for (int i = 0; i < 20; i++) {
			dropGrazeBall(helper, player, 3.5, 3.5);
		}

		helper.assertTrue(count(helper, Blocks.TORCH) == 18 && count(helper, Blocks.OAK_SAPLING) == 18, "It broke torches or saplings");
		floor(helper, Blocks.OAK_PLANKS);
		BlockPos.betweenClosed(1, 2, 1, 6, 2, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.MOSS_CARPET));

		for (int i = 0; i < 20; i++) {
			dropGrazeBall(helper, player, 3.5, 3.5);
		}

		helper.assertTrue(count(helper, Blocks.MOSS_CARPET) == 36, "It broke carpets on a floor");
		all(helper, Earthquake.class).forEach(Entity::discard);
		player.discard();
		helper.succeed();
	}

	/** Those who may not build can't change the ground with it, and neither can those who threw it and left. */
	@GameTest
	public void grazeBallRespectsProtection(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		ServerPlayer visitor = player(helper, new Vec3(0.5, 2.0, 0.5));
		visitor.setGameMode(GameType.ADVENTURE);

		for (int i = 0; i < 20; i++) {
			dropGrazeBall(helper, visitor, 3.5, 3.5);
		}

		helper.assertTrue(count(helper, Blocks.DIRT) == 0, "Someone in adventure mode changed the ground");
		visitor.setGameMode(GameType.SURVIVAL);
		List<GrazeBall> balls = new ArrayList<>();

		for (int i = 0; i < 20; i++) {
			balls.add(new GrazeBall(helper.getLevel(), visitor, new ItemStack(Elementals.GRAZE_BALL)));
		}

		visitor.discard();
		balls.forEach(ball -> fly(helper, ball, new Vec3(3.5, 5.0, 3.5), new Vec3(0.0, -1.0, 0.0), 1.0F));
		helper.assertTrue(count(helper, Blocks.DIRT) == 0, "A ball of someone who left changed the ground");
		all(helper, Earthquake.class).forEach(Entity::discard);
		helper.succeed();
	}

	/** A ball that hits someone, a wall or a tree still shakes the ground below. */
	@GameTest
	public void grazeBallFindsTheGround(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		helper.setBlock(new BlockPos(6, 4, 3), Blocks.OAK_LOG);
		ServerPlayer player = player(helper, new Vec3(0.5, 2.0, 0.5));
		fly(helper, new GrazeBall(helper.getLevel(), player, new ItemStack(Elementals.GRAZE_BALL)), new Vec3(1.5, 4.5, 3.5), new Vec3(1.0, 0.0, 0.0), 1.5F);
		List<Earthquake> quakes = all(helper, Earthquake.class);
		helper.assertTrue(quakes.size() == 1 && Math.abs(quakes.getFirst().getY() - helper.absoluteVec(new Vec3(0.0, 2.0, 0.0)).y) < 0.01, "It should shake the ground: " + quakes);
		quakes.forEach(Entity::discard);
		// Far above the ground there is nothing to shake.
		dropGrazeBallOn(helper, player, new BlockPos(3, 7, 3));
		player.discard();
		helper.succeed();
	}

	private static void dropGrazeBallOn(GameTestHelper helper, LivingEntity thrower, BlockPos pos) {
		Mob target = dummy(helper, EntityTypes.VEX, Vec3.atBottomCenterOf(pos).subtract(0.0, 0.5, 0.0));
		target.setNoGravity(true);
		fly(helper, new GrazeBall(helper.getLevel(), thrower, new ItemStack(Elementals.GRAZE_BALL)), Vec3.atBottomCenterOf(pos).add(0.0, 0.7, 0.0), new Vec3(0.0, -1.0, 0.0), 1.0F);
		helper.assertTrue(all(helper, Earthquake.class).isEmpty(), "An earthquake in the air");
		target.discard();
	}

	// The wave

	/** It floats, is not hurt by water, keeps quiet, and shoots three balls. */
	@GameTest(maxTicks = 400)
	public void waveShootsThreeBalls(GameTestHelper helper) {
		tank(helper);
		Wave wave = put(helper, Elementals.WAVE, new Vec3(1.8, 3.0, 1.8));
		Mob victim = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(5.5, 1.0, 5.5));
		wave.setTarget(victim);
		Set<Integer> balls = new HashSet<>();
		boolean[] charged = {false};
		int[] first = {0};
		helper.onEachTick(() -> {
			charged[0] |= wave.isCharged();
			all(helper, WaveBall.class).forEach(ball -> balls.add(ball.getId()));

			if (!balls.isEmpty()) {
				first[0]++;
			}
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(first[0] > 40, "It does not shoot")).thenExecute(() -> {
			helper.assertTrue(charged[0], "It did not charge");
			helper.assertTrue(balls.size() == 3, "It shot " + balls.size() + " balls");
			helper.assertTrue(lost(victim) >= WaveBall.DAMAGE, "The golem only lost " + lost(victim));
			helper.assertTrue(lost(wave) == 0.0F && wave.isInWater(), "It does not like the water");
			System.out.println("ELEMENTAL three balls of a wave did " + lost(victim) + " damage to a golem");
		}).thenSucceed();
	}

	/** What it needs is the opposite of what a blaze needs. */
	@GameTest(maxTicks = 300)
	public void waveNeedsWater(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 2, 0, 7, 5, 7).forEach(pos -> {
			if (pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7) {
				helper.setBlock(pos.immutable(), Blocks.GLASS);
			}
		});
		Wave wave = put(helper, Elementals.WAVE, new Vec3(3.5, 2.0, 3.5));
		helper.startSequence().thenIdle(35).thenExecute(() -> helper.assertTrue(lost(wave) == 0.0F, "It should last a moment"))
				.thenWaitUntil(() -> helper.assertTrue(lost(wave) >= 3.0F, "It can do without water")).thenSucceed();
	}

	@GameTest
	public void waveKeepsQuiet(GameTestHelper helper) {
		Wave wave = Elementals.WAVE.create(helper.getLevel(), EntitySpawnReason.COMMAND);

		try {
			Class<?> type = Wave.class;
			java.lang.reflect.Method method = null;

			while (method == null) {
				type = type.getSuperclass() == Object.class ? null : type;
				helper.assertTrue(type != null, "No method for the sound");
				method = java.util.Arrays.stream(type.getDeclaredMethods()).filter(one -> one.getName().equals("getAmbientSound")).findFirst().orElse(null);
				type = type.getSuperclass();
			}

			method.setAccessible(true);
			helper.assertTrue(method.invoke(wave) == null, "It hums");
		} catch (ReflectiveOperationException problem) {
			throw new IllegalStateException(problem);
		}

		helper.succeed();
	}

	// The wave ball

	private static WaveBall waveBall(GameTestHelper helper, LivingEntity thrower) {
		return new WaveBall(helper.getLevel(), thrower, new ItemStack(Elementals.WAVE_BALL));
	}

	private static void assertLost(GameTestHelper helper, String who, LivingEntity entity, float damage) {
		// A husk has two points of armor, which take away less than a twelfth.
		helper.assertTrue(damage == 0.0F ? lost(entity) == 0.0F : lost(entity) > damage * 0.85F && lost(entity) <= damage, who + " lost " + lost(entity) + " and not " + damage);
	}

	/** Four in a row: only the first one is hit, and all others get wet, just like whoever threw it. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void waveBallHitsOnlyOne(GameTestHelper helper) {
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, 2.0, 0.4), ItemStack.EMPTY);
		List<Mob> row = new ArrayList<>();

		for (int i = 0; i < 4; i++) {
			row.add(dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 1.8 + i * 1.8)));
		}

		row.forEach(husk -> husk.setNoGravity(true));
		Vec3 end = fly(helper, waveBall(helper, player), new Vec3(3.5, 3.0, 0.6), new Vec3(0.0, 0.0, 1.0), 1.5F);
		helper.assertTrue(end.z < row.get(1).getZ(), "It flew on");
		assertLost(helper, "The first one", row.getFirst(), WaveBall.DAMAGE);
		helper.startSequence().thenIdle(25).thenExecute(() -> {
			assertLost(helper, "The first one", row.getFirst(), WaveBall.DAMAGE);

			for (int i = 1; i < 4; i++) {
				assertLost(helper, "Husk " + i, row.get(i), WaveSplash.Size.LARGE.damage);
			}

			assertLost(helper, "The thrower", player, WaveSplash.Size.LARGE.damage);
			helper.assertTrue(all(helper, WaveSplash.class).isEmpty(), "The water stays");
			player.discard();
		}).thenSucceed();
	}

	/** On the floor it hurts nobody much, but everyone far around, except for those behind walls and the dog of whoever threw it. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void waveBallDrenchesEveryoneAround(GameTestHelper helper) {
		// High above, because it gets farther than the walls of this room.
		int y = 30;
		float reach = WaveSplash.Size.LARGE.radius;
		BlockPos from = new BlockPos(-6, y - 1, -6);
		BlockPos to = new BlockPos(14, y - 1, 13);
		BlockPos.betweenClosed(from, to).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		List<BlockPos> wall = List.of(new BlockPos(2, y, 3), new BlockPos(2, y + 1, 3), new BlockPos(2, y, 2), new BlockPos(2, y + 1, 2));
		wall.forEach(pos -> helper.setBlock(pos, Blocks.STONE));
		// It rolls over a step.
		BlockPos step = new BlockPos(6, y, 3);
		helper.setBlock(step, Blocks.STONE);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, y, 0.8), ItemStack.EMPTY);
		Mob near = dummy(helper, EntityTypes.HUSK, new Vec3(4.5, y, 3.5));
		Mob far = dummy(helper, EntityTypes.HUSK, new Vec3(3.5 + reach, y, 3.0));
		Mob tooFar = dummy(helper, EntityTypes.HUSK, new Vec3(3.5 + reach + 1.0, y, 5.0));
		Mob above = dummy(helper, EntityTypes.HUSK, new Vec3(5.5, y + 5.0, 5.5));
		Mob behindWall = dummy(helper, EntityTypes.HUSK, new Vec3(1.5, y, 3.0));
		Wolf wolf = dummy(helper, EntityTypes.WOLF, new Vec3(4.6, y, 1.4));
		wolf.tame(player);
		List<Mob> mobs = List.of(near, far, tooFar, above, behindWall, wolf);
		mobs.forEach(mob -> mob.setNoGravity(true));
		Vec3 place = near.position();
		int[] ticks = {0};
		int[] reached = {0, 0};
		helper.onEachTick(() -> {
			ticks[0]++;
			reached[0] = reached[0] == 0 && lost(near) > 0.0F ? ticks[0] : reached[0];
			reached[1] = reached[1] == 0 && lost(far) > 0.0F ? ticks[0] : reached[1];
		});
		fly(helper, waveBall(helper, player), new Vec3(3.5, y + 2.0, 3.0), new Vec3(0.0, -1.0, 0.0), 1.5F);
		helper.startSequence().thenIdle(25).thenExecute(() -> {
			System.out.println("ELEMENTAL the water of a wave ball reached someone near after " + reached[0] + " ticks, and someone far away after " + reached[1]);
			assertLost(helper, "The near one", near, WaveSplash.Size.LARGE.damage);
			assertLost(helper, "The far one", far, WaveSplash.Size.LARGE.damage);
			assertLost(helper, "The one above", above, WaveSplash.Size.LARGE.damage);
			assertLost(helper, "The thrower", player, WaveSplash.Size.LARGE.damage);
			assertLost(helper, "The one too far away", tooFar, 0.0F);
			assertLost(helper, "The one behind the wall", behindWall, 0.0F);
			assertLost(helper, "The dog", wolf, 0.0F);
			helper.assertTrue(reached[0] > 0 && reached[1] > reached[0] + 5, "It should spread: " + reached[0] + " and " + reached[1]);
			helper.assertTrue(near.position().distanceTo(place) < 0.01, "It pushed someone");
			mobs.forEach(Entity::discard);
			player.discard();
			wall.forEach(pos -> helper.setBlock(pos, Blocks.AIR));
			helper.setBlock(step, Blocks.AIR);
			BlockPos.betweenClosed(from, to).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
		}).thenSucceed();
	}

	/** The thrower can die from it, and is told so. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void waveBallCanKillItsThrower(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, 2.0, 3.5), ItemStack.EMPTY);
		player.setHealth(1.0F);
		fly(helper, waveBall(helper, player), new Vec3(3.5, 3.0, 4.5), new Vec3(0.0, -1.0, 0.0), 1.0F);
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			helper.assertTrue(player.isDeadOrDying(), "They are still alive");
			String message = player.getCombatTracker().getDeathMessage().getString();
			helper.assertTrue(message.endsWith("was washed away by Wave Ball") || message.contains("wave_ball"), message);
			player.discard();
		}).thenSucceed();
	}

	/** The balls of a wave only splash a little, and never on the wave itself. */
	@GameTest
	public void wavesSplashLess(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Wave wave = dummy(helper, Elementals.WAVE, new Vec3(1.5, 2.0, 2.5));
		Mob hit = dummy(helper, EntityTypes.IRON_GOLEM, new Vec3(3.0, 2.0, 3.0));
		Mob beside = dummy(helper, EntityTypes.VILLAGER, new Vec3(4.4, 2.0, 3.0));
		Mob far = dummy(helper, EntityTypes.VILLAGER, new Vec3(7.5, 2.0, 7.5));
		fly(helper, waveBall(helper, wave), new Vec3(3.0, 6.5, 3.0), new Vec3(0.0, -1.0, 0.0), 1.5F);
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			assertLost(helper, "The golem", hit, WaveBall.DAMAGE);
			assertLost(helper, "The one beside", beside, WaveSplash.Size.SMALL.damage);
			assertLost(helper, "The one far away", far, 0.0F);
			assertLost(helper, "The wave", wave, 0.0F);
			helper.assertTrue(all(helper, WaveSplash.class).isEmpty(), "The water stays");
		}).thenSucceed();
	}

	/** How far it gets in this many ticks. */
	private static Vec3 travel(GameTestHelper helper, Projectile ball, int ticks) {
		Vec3 from = helper.absoluteVec(new Vec3(-10.0, 64.5, 3.5));
		ball.setPos(from);
		ball.shoot(1.0, 0.0, 0.0, 1.5F, 0.0F);

		for (int i = 0; i < ticks; i++) {
			ball.tick();
		}

		helper.assertTrue(!ball.isRemoved(), "Something was in its way");
		return ball.position().subtract(from);
	}

	/** Under water, high above everything else, it is as fast as in the air. Everything else that one can throw is slowed down there. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void waveBallKeepsItsSpeedUnderWater(GameTestHelper helper) {
		ServerPlayer player = player(helper, new Vec3(3.5, 2.0, 3.5));
		BlockPos from = helper.absolutePos(new BlockPos(-12, 61, 1));
		BlockPos to = helper.absolutePos(new BlockPos(9, 67, 6));
		Vec3[] way = new Vec3[2];
		Vec3[] snowball = new Vec3[2];

		for (int i = 0; i < 2; i++) {
			for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
				// Without telling the neighbors, or it would flow away.
				helper.getLevel().setBlock(pos, (i == 0 ? Blocks.AIR : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}

			way[i] = travel(helper, waveBall(helper, player), 10);
			snowball[i] = travel(helper, new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(helper.getLevel(), player, new ItemStack(Items.SNOWBALL)), 8);
		}

		for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
			helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		player.discard();
		System.out.println("ELEMENTAL in 10 ticks a wave ball gets " + way[0] + " in the air and " + way[1] + " in water; a snowball in 8 ticks " + snowball[0] + " and " + snowball[1]);
		helper.assertTrue(way[1].x > 14.9 && way[1].x >= way[0].x - 0.01, "In water it only gets " + way[1].x + " blocks far, and in the air " + way[0].x);
		helper.assertTrue(Math.abs(way[1].y) < 0.01 && way[0].y < -1.0, "It should only sink in the air: " + way[1].y + " and " + way[0].y);
		helper.assertTrue(snowball[1].x < snowball[0].x * 0.8, "The test does not have water");
		helper.succeed();
	}

	/** It flies straight ahead, past those who are not in its way. */
	@GameTest
	public void waveBallDoesNotFollow(GameTestHelper helper) {
		ServerPlayer player = player(helper, new Vec3(0.5, 2.0, 0.5));
		Mob aside = dummy(helper, EntityTypes.HUSK, new Vec3(5.5, 2.0, 5.5));
		aside.setNoGravity(true);
		WaveBall ball = waveBall(helper, player);
		ball.setPos(helper.absoluteVec(new Vec3(1.0, 3.0, 0.5)));
		ball.shoot(0.0, 0.0, 1.0, 1.0F, 0.0F);

		for (int i = 0; i < 10; i++) {
			ball.tick();
		}

		Vec3 movement = ball.getDeltaMovement();
		helper.assertTrue(Math.abs(movement.x) < 1.0E-6 && movement.z > 0.99 && lost(aside) == 0.0F, "It turned: " + movement);
		player.discard();
		helper.succeed();
	}

	/** With a real use of the item, in both hands' ways. */
	@GameTest
	public void ballsAreThrownOneAtATime(GameTestHelper helper) {
		ServerPlayer player = player(helper, new Vec3(3.5, 4.0, 3.5));

		for (Item item : List.of(Elementals.GRAZE_BALL, Elementals.WAVE_BALL)) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 16));
			player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.getMainHandItem().getCount() == 15, "It took " + (16 - player.getMainHandItem().getCount()));
			List<Projectile> balls = all(helper, Projectile.class);
			helper.assertTrue(balls.size() == 1 && balls.getFirst().getOwner() == player && balls.getFirst().getDeltaMovement().length() > 1.4, "It threw " + balls);
			balls.forEach(Entity::discard);
		}

		player.discard();
		helper.succeed();
	}

	/** With real players near, no wave ball and no earthquake may hurt those that nobody can hurt. */
	@GameTest(maxTicks = 40)
	public void creativePlayersAreSafe(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper, new Vec3(3.5, 2.0, 5.0));
		player.setGameMode(GameType.CREATIVE);
		Graze graze = dummy(helper, Elementals.GRAZE, new Vec3(3.5, 2.0, 2.0));
		Earthquake.start(helper.getLevel(), graze.position(), Earthquake.Size.LARGE, graze);
		helper.startSequence().thenIdle(25).thenExecute(() -> {
			helper.assertTrue(lost(player) == 0.0F, "It hurt someone in creative mode");
			player.discard();
		}).thenSucceed();
	}

	@GameTest
	public void seaStoneNeedsAWaveRod(GameTestHelper helper) {
		for (boolean goldfish : new boolean[] {false, true}) {
			CraftingInput input = CraftingInput.of(3, 3, List.of(
					ItemStack.EMPTY, new ItemStack(Items.TRIDENT), ItemStack.EMPTY,
					new ItemStack(Items.SPONGE), new ItemStack(Items.HEART_OF_THE_SEA), new ItemStack(Items.GLOW_INK_SAC),
					ItemStack.EMPTY, new ItemStack(goldfish ? Metallurgy.GOLDFISH : Elementals.WAVE_ROD), ItemStack.EMPTY));
			ItemStack made = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
					.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
			helper.assertTrue(goldfish ? made.isEmpty() : made.is(Metallurgy.SEA_STONE), "With " + input.getItem(7) + " it made " + made);
		}

		helper.succeed();
	}

	// Cave spiders

	/** No poison on any difficulty, but a bite of 3 instead of 2. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void caveSpidersOnlyBite(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();

		for (Difficulty difficulty : List.of(Difficulty.NORMAL, Difficulty.HARD)) {
			level.getServer().setDifficulty(difficulty, true);
			Mob spider = dummy(helper, EntityTypes.CAVE_SPIDER, new Vec3(3.5, 2.0, 3.5));
			Mob victim = dummy(helper, EntityTypes.PIG, new Vec3(4.5, 2.0, 3.5));
			boolean bit = spider.doHurtTarget(level, victim);
			boolean poisoned = victim.hasEffect(MobEffects.POISON);
			float lost = lost(victim);
			spider.discard();
			victim.discard();
			level.getServer().setDifficulty(before, true);
			helper.assertTrue(bit && !poisoned && lost == 3.0F, "On " + difficulty + " it bit: " + bit + ", poisoned: " + poisoned + ", and did " + lost);
		}

		Mob spider = dummy(helper, EntityTypes.SPIDER, new Vec3(3.5, 2.0, 3.5));
		helper.assertTrue(spider.getAttributeValue(Attributes.ATTACK_DAMAGE) == 2.0, "Other spiders changed: " + spider.getAttributeValue(Attributes.ATTACK_DAMAGE));
		spider.discard();
		helper.succeed();
	}
}
