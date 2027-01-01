package qualityoflife.test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinGlowBlock;
import qualityoflife.gremlin.GremlinHome;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.JockType;
import qualityoflife.gremlin.OreJock;
import qualityoflife.gremlin.PlacedLights;

/** Looks at all gremlins, and for them: in the caves, a geode and the Nether of a normal world. */
public class GremlinPlaythroughTest extends Playthrough {
	/** High up in the air, where nothing is in the way. */
	private static final int FLOOR = 220;
	private static final BlockPos LICHEN = new BlockPos(0, FLOOR + 40, 0);
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("gremlins")) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
			step("gremlin items", this::photographItems);
			step("gremlins picture", this::photographGremlins);
			step("gremlins in the dark", this::filmInTheDark);
			step("light stays with them", this::watchLight);
			step("ore jocks picture", this::photographJocks);
			step("an ore jock walks", this::filmJockWalking);
			step("an ore jock fights", this::filmJockFighting);
			step("an ore jock against a player", this::fightJock);
			step("killing one by hand", this::killByHand);
			step("gremlins spawn in caves", this::spawnInCaves);
			step("gremlins love structures", this::spawnInStructures);
			step("gremlins love landscapes", this::spawnInLandscapes);
			step("gremlins stay away from lights", this::avoidLights);
			step("gremlins spawn by themselves", this::waitInCave);
			step("ore jocks spawn in caves", this::spawnJocksInCaves);
			step("gremlins spawn around a geode", this::spawnAroundGeode);
			step("gremlins spawn in the nether", this::spawnInNether);
			step("ore jocks spawn in the nether", this::spawnJocksInNether);
			step("getting ready to leave", this::prepareToLeave);
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back", this::comeBack);
		}

		finish();
	}

	// What they look like

	/** A stone floor in the sky. */
	private void arena() {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(20);
		server(level -> {
			arenaGremlins(level).forEach(Entity::discard);
			level.getEntitiesOfClass(Monster.class, ARENA).forEach(Entity::discard);
		});
		command("kill @e[type=item]");
		command("fill -12 " + FLOOR + " -12 12 " + (FLOOR + 9) + " 12 air");
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 smooth_stone");
		server(level -> player().getInventory().clearContent());
		context.waitTicks(10);
	}

	private static List<Gremlin> arenaGremlins(ServerLevel level) {
		return level.getEntitiesOfClass(Gremlin.class, ARENA);
	}

	private static Gremlin put(ServerLevel level, GremlinType type, double x, double z, float yaw) {
		Gremlin gremlin = spawn(level, Gremlins.TYPES.get(type), new Vec3(x, FLOOR, z), yaw);
		gremlin.setPersistenceRequired();
		return gremlin;
	}

	private void photographItems() {
		arena();
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			int i = 0;

			for (GremlinType type : GremlinType.values()) {
				container.setItem(i++, new ItemStack(Gremlins.SPAWN_EGGS.get(type)));
			}

			for (JockType type : JockType.values()) {
				container.setItem(i++, new ItemStack(Gremlins.JOCK_SPAWN_EGGS.get(type)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Gremlins")));
		});
		context.waitTicks(10);
		photographWithHud("gremlin-eggs");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private void photographGremlins() {
		arena();
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 3.1 - type.ordinal() % 5 * 1.3, 5.4 - type.ordinal() / 5 * 1.7, 180.0F).setNoAi(true);
			}
		});
		fly(0.5, FLOOR + 0.2, -0.8, 18.0F);
		photograph("gremlins");

		for (GremlinType type : GremlinType.values()) {
			for (boolean deepslate : new boolean[] {false, true}) {
				if (deepslate && !type.canBeDeepslate()) {
					continue;
				}

				command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 " + (deepslate ? "deepslate" : switch (type.home) {
					case NETHER -> "netherrack";
					case FERRITE_CAVE -> "quality_of_life:ferrite";
					default -> "stone";
				}));
				Gremlin gremlin = onServer(level -> {
					arenaGremlins(level).forEach(Entity::discard);
					Gremlin made = put(level, type, 0.5, 1.9, 205.0F);
					made.finalizeSpawn(level, level.getCurrentDifficultyAt(made.blockPosition()), EntitySpawnReason.SPAWN_ITEM_USE, null);
					made.setNoAi(true);
					return made;
				});
				check(gremlin.isDeepslate() == deepslate, type + " looks wrong");
				fly(0.5, FLOOR - 0.6, 0.3, 24.0F);
				photograph("gremlin-" + type.id() + (deepslate ? "-deepslate" : ""));
			}
		}
	}

	/** A closed room without any other light. */
	private void darkRoom() {
		arena();
		command("fill -9 " + (FLOOR - 1) + " -9 9 " + (FLOOR + 5) + " 9 stone hollow");
		fly(0.5, FLOOR + 0.8, -6.5, 14.0F);
		context.waitTicks(20);
	}

	private void filmInTheDark() {
		darkRoom();
		photograph("dark-room-without-gremlins");
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 5.3 - type.ordinal() % 5 * 2.4, 6.0 - type.ordinal() / 5 * 3.0, 180.0F).setNoAi(true);
			}
		});
		context.waitTicks(20);
		photograph("gremlins-in-the-dark");
		int light = onServer(level -> level.getBrightness(LightLayer.BLOCK, arenaGremlins(level).getFirst().blockPosition()));
		check(light == GremlinGlowBlock.LIGHT, "The light at a gremlin is " + light);
		server(level -> arenaGremlins(level).forEach(gremlin -> gremlin.setNoAi(false)));
		film("gremlins-walking", 100, 1);
	}

	private static OreJock putJock(ServerLevel level, JockType type, double x, double z, float yaw) {
		OreJock jock = spawn(level, Gremlins.JOCKS.get(type), new Vec3(x, FLOOR, z), yaw);
		jock.setPersistenceRequired();
		return jock;
	}

	/** Beside a gremlin and a zombie. */
	private void photographJocks() {
		for (boolean isNether : new boolean[] {false, true}) {
			JockType type = isNether ? JockType.NETHER : JockType.OVERWORLD;

			for (boolean isDark : new boolean[] {false, true}) {
				if (isDark) {
					darkRoom();
				} else {
					arena();
				}

				if (isDark || isNether) {
					command("fill -8 " + (FLOOR - 1) + " -8 8 " + (FLOOR - 1) + " 8 " + (isNether ? "netherrack" : "deepslate"));
				}

				server(level -> {
					OreJock jock = putJock(level, type, 0.5, 2.0, 180.0F);
					jock.finalizeSpawn(level, level.getCurrentDifficultyAt(jock.blockPosition()), EntitySpawnReason.SPAWN_ITEM_USE, null);
					jock.setNoAi(true);
					check(jock.isDeepslate() == (isDark && !isNether), "It looks wrong");
					put(level, isNether ? GremlinType.ANCIENT_DEBRIS : GremlinType.DIAMOND, 2.5, 1.6, 180.0F).setNoAi(true);
					EntityType<? extends Mob> other = isNether ? EntityTypes.ZOMBIFIED_PIGLIN : EntityTypes.HUSK;
					spawn(level, other, new Vec3(-1.6, FLOOR, 2.0), 180.0F).setNoAi(true);
				});
				fly(0.5, FLOOR, -2.8, 5.0F);
				context.waitTicks(10);
				photograph(type.id + (isDark ? "-in-the-dark" : ""));

				if (!isDark) {
					// From the other sides.
					server(level -> {
						level.getEntitiesOfClass(OreJock.class, ARENA).forEach(jock -> {
							jock.setYBodyRot(320.0F);
							jock.setYHeadRot(320.0F);
							jock.setYRot(320.0F);
						});
					});
					context.waitTicks(20);
					photograph(type.id + "-from-behind");
				}
			}
		}
	}

	/** Without the texts on the screen. */
	private void filmCleanly(String name, int ticks, int picturesPerTick, Predicate<ServerLevel> end) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		film(name, ticks, picturesPerTick, end);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	private void filmJockWalking() {
		for (JockType type : JockType.values()) {
			arena();
			OreJock jock = onServer(level -> putJock(level, type, 5.5, 3.0, 90.0F));
			fly(0.5, FLOOR - 0.2, -1.2, 7.0F);
			server(level -> jock.getNavigation().moveTo(-6.0, FLOOR, 3.0, 1.0));
			Vec3 from = onServer(level -> jock.position());
			filmCleanly(type.id + "-walking", 80, 1, level -> {
				// Nothing else comes to its mind.
				jock.getNavigation().moveTo(-6.0, FLOOR, 3.0, 1.0);
				return jock.getX() < -4.5;
			});
			check(onServer(level -> jock.position().distanceTo(from)) > 5.0, type + " did not walk");
		}
	}

	private void filmJockFighting() {
		for (JockType type : JockType.values()) {
			arena();
			OreJock jock = onServer(level -> {
				OreJock made = putJock(level, type, 3.4, 3.0, 90.0F);
				Husk husk = spawn(level, EntityTypes.HUSK, new Vec3(-1.4, FLOOR, 3.0), -90.0F);
				// It stays where it is, so that the camera sees both.
				husk.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
				husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
				husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
				husk.setHealth(200.0F);
				made.setTarget(husk);
				return made;
			});
			fly(-1.0, FLOOR - 0.2, -1.2, 7.0F);
			filmCleanly(type.id + "-fighting", 90, 1, level -> false);
			// Slowly, one blow.
			int id = onServer(level -> jock.getId());
			context.waitFor(client -> client.level.getEntity(id) instanceof OreJock there && there.getSmash(0.0F) < 0.9F, 60);
			context.waitFor(client -> client.level.getEntity(id) instanceof OreJock there && there.getSmash(0.0F) == 1.0F, 40);
			float lost = onServer(level -> level.getEntitiesOfClass(Husk.class, ARENA).stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).findFirst().orElse(0.0F));
			System.out.println("PLAYTHROUGH measured: " + type + " took " + lost + " in 90 ticks");
			check(lost > 0.0F, type + " did not hit");
			filmCleanly(type.id + "-smash", 24, 3, level -> false);
		}
	}

	/** It hunts players that it sees, and they can fight back. */
	private void fightJock() {
		arena();
		OreJock jock = onServer(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().teleportTo(0.5, FLOOR, 1.0);
			player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0);
			player().setHealth(400.0F);
			return putJock(level, JockType.OVERWORLD, 0.5, 10.0, 180.0F);
		});
		context.waitTicks(3);
		context.getInput().lookAt(0.0F, 5.0F);
		waitUntil(level -> jock.distanceTo(player()) < 7.0F, 200, "It does not come");
		filmCleanly("ore-jock-attacks", 90, 1, level -> false);
		float lost = onServer(level -> 400.0F - player().getHealth());
		System.out.println("PLAYTHROUGH measured: it took " + lost + " health from the player in 90 ticks");
		check(lost >= 6.0F && onServer(level -> jock.getTarget() == player()), "It does not attack, the player lost " + lost);

		// With a sword of diamond it takes a while.
		server(level -> {
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
			// Or they would fall off sooner or later.
			player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			player().teleportTo(0.5, FLOOR, 0.5);
		});
		context.waitTicks(20);
		int ticks = 0;

		while (ticks < 1200 && onServer(level -> jock.isAlive())) {
			lookAt(onServer(level -> jock.getEyePosition()));
			context.getInput().pressKey(options -> options.keyAttack);
			context.waitTicks(12);
			ticks += 12;
		}

		float all = onServer(level -> 400.0F - player().getHealth());
		System.out.println("PLAYTHROUGH measured: killing it with a diamond sword took " + ticks + " ticks, and " + (all - lost) + " health");
		check(onServer(level -> !jock.isAlive()), "It is still alive");
		context.waitTicks(5);
		photograph("ore-jock-dies");
		context.waitTicks(20);
		String drops = onServer(level -> level.getEntitiesOfClass(ItemEntity.class, ARENA).stream().map(item -> item.getItem().toString()).toList() + ", experience " + player().totalExperience);
		System.out.println("PLAYTHROUGH measured: it dropped " + drops);
		check(onServer(level -> player().totalExperience >= 20 || !level.getEntitiesOfClass(ExperienceOrb.class, ARENA).isEmpty()), "It gave no experience");
		server(level -> {
			player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
			player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
			player().setHealth(20.0F);
			player().setGameMode(GameType.CREATIVE);
		});
	}

	private static long countLights(ServerLevel level) {
		return BlockPos.betweenClosedStream(-8, FLOOR, -8, 8, FLOOR + 4, 8).filter(pos -> level.getBlockState(pos).is(Gremlins.GLOW)).count();
	}

	private void watchLight() {
		darkRoom();
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 5.3 - type.ordinal() % 5 * 2.4, 6.0 - type.ordinal() / 5 * 3.0, 180.0F);
			}
		});
		long most = 0;

		for (int i = 0; i < 600; i++) {
			context.waitTick();
			int tick = i;
			most = Math.max(most, onServer(level -> {
				List<Gremlin> gremlins = arenaGremlins(level);
				check(gremlins.size() == GremlinType.values().length, "Only " + gremlins.size() + " gremlins are left after " + tick + " ticks");
				check(tick < 5 || gremlins.stream().allMatch(gremlin -> level.getBlockState(gremlin.glowPos()).is(Gremlins.GLOW)), "One has no light after " + tick + " ticks");
				return countLights(level);
			}));
		}

		System.out.println("PLAYTHROUGH measured: " + GremlinType.values().length + " gremlins had up to " + most + " lights at a time");
		check(most <= 30, "There were " + most + " lights");
		server(level -> arenaGremlins(level).forEach(Entity::discard));
		context.waitTicks(20);
		long left = onServer(GremlinPlaythroughTest::countLights);
		int light = onServer(level -> level.getBrightness(LightLayer.BLOCK, new BlockPos(0, FLOOR, 0)));
		check(left == 0 && light == 0, left + " lights stayed, and it is " + light + " bright");
	}

	/** With a sword and real clicks. */
	private void killByHand() {
		arena();
		server(level -> {
			put(level, GremlinType.COPPER, 0.5, 2.2, 180.0F).setNoAi(true);
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(0.5, FLOOR, 0.5);
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		});
		context.waitTicks(20);
		int hits = 0;

		while (hits < 6 && onServer(level -> !arenaGremlins(level).isEmpty() && arenaGremlins(level).getFirst().isAlive())) {
			lookAt(new Vec3(0.5, FLOOR + 0.5, 2.2));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyAttack);
			hits++;
			context.waitTicks(20);
		}

		context.waitTicks(20);
		server(level -> {
			level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, ARENA).forEach(item -> item.teleportTo(0.5, FLOOR, 0.5));
		});
		context.waitTicks(30);
		int copper = onServer(level -> player().getInventory().countItem(Items.RAW_COPPER));
		check(hits == 2 && copper == 2, "It took " + hits + " hits, and gave " + copper + " raw copper");
		check(onServer(level -> player().totalExperience > 0), "It gave no experience");
		server(level -> player().setGameMode(GameType.CREATIVE));
	}

	// Where they live

	private static final class Found {
		private Gremlin first;
		private int count;
		private final Map<GremlinType, Integer> kinds = new EnumMap<>(GremlinType.class);
	}

	/** Lets many spawn, one after another, and checks their places. */
	private Found spawnMany(int rounds) {
		Found found = new Found();

		for (int i = 0; i < rounds; i++) {
			server(level -> {
				ServerLevel there = here();
				near(there).forEach(Entity::discard);
				Gremlin gremlin = GremlinSpawner.spawnNear(there, player().blockPosition());

				if (gremlin != null) {
					BlockPos pos = gremlin.blockPosition();
					found.count++;
					found.kinds.merge(gremlin.ore, 1, Integer::sum);
					check(!there.canSeeSky(pos) && !gremlin.isInWall(), gremlin.ore + " at a wrong place: " + pos);
					GremlinHome home = GremlinHome.landscape(there, pos);
					check(gremlin.ore.amountAt(pos.getY()) > 0 || home != null && home.favorite == gremlin.ore, gremlin.ore + " at the wrong height: " + pos);
					check(gremlin.distanceTo(player()) >= 12.0F, gremlin.ore + " appeared in front of the player");
					check(!gremlin.isDeepslate() || there.getBlockState(pos.below()).is(net.minecraft.tags.BlockTags.DEEPSLATE_ORE_REPLACEABLES), gremlin.ore + " looks wrong");
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		return found;
	}

	private List<Gremlin> near(ServerLevel level) {
		return level.getEntitiesOfClass(Gremlin.class, new AABB(player().blockPosition()).inflate(64.0));
	}

	/** All around the player but those of geodes, which have a limit of their own. */
	private List<String> others() {
		return near(here()).stream().filter(gremlin -> gremlin.ore != GremlinType.AMETHYST).map(gremlin -> gremlin.ore + " at " + gremlin.blockPosition().toShortString()
				+ ", " + (int) gremlin.distanceTo(player()) + " blocks away, sky light " + here().getBrightness(LightLayer.SKY, gremlin.blockPosition())).toList();
	}

	/** Takes a picture of one that appeared by itself. */
	private void photographWild(Mob gremlin, String name) {
		boolean isBig = gremlin instanceof OreJock;
		server(level -> gremlin.setNoAi(true));
		Vec3 eyes = onServer(level -> {
			// From the most open side.
			Vec3 best = gremlin.position().add(0.0, 1.0, 0.0);

			for (int i = 0; i < 16; i++) {
				Vec3 way = Vec3.directionFromRotation(0.0F, i * 22.5F);

				for (double far = 1.0; far <= (isBig ? 5.0 : 3.2); far += 0.2) {
					Vec3 pos = gremlin.position().add(way.scale(far)).add(0.0, 1.0, 0.0);

					if (!gremlin.level().isEmptyBlock(BlockPos.containing(pos))) {
						break;
					}

					if (far > best.distanceTo(gremlin.position().add(0.0, 1.0, 0.0))) {
						best = pos;
					}
				}
			}

			float yaw = (float) Math.toDegrees(Math.atan2(-(best.x - gremlin.getX()), best.z - gremlin.getZ()));
			gremlin.snapTo(gremlin.getX(), gremlin.getY(), gremlin.getZ(), yaw, 0.0F);
			gremlin.setYHeadRot(yaw);
			gremlin.setYBodyRot(yaw);
			player().teleportTo(best.x, best.y - player().getEyeHeight(), best.z);
			return best;
		});
		context.waitTicks(10);
		lookAt(gremlin.position().add(0.0, isBig ? 1.1 : 0.4, 0.0));
		context.waitTicks(10);
		photograph(name);
	}

	private void spawnInCaves() {
		Map<Integer, Found> found = new java.util.TreeMap<>();

		for (int y : new int[] {-52, -20, 12, 40}) {
			Found all = new Found();

			for (int place = 0; place < 6; place++) {
				goTo(Level.OVERWORLD, 200 + place * 96, y, -150 + place % 2 * 200);
				Found some = spawnMany(60);
				all.count += some.count;
				some.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
			}

			found.put(y, all);
			System.out.println("PLAYTHROUGH measured: at " + y + " of 360 tries " + all.count + " worked: " + all.kinds);
			Gremlin[] wild = {null};

			for (int place = 0; place < 6 && wild[0] == null; place++) {
				goTo(Level.OVERWORLD, 200 + place * 96, y, -150 + place % 2 * 200);

				for (int i = 0; i < 40 && wild[0] == null; i++) {
					wild[0] = onServer(level -> GremlinSpawner.spawnNear(here(), player().blockPosition()));
				}
			}

			check(wild[0] != null, "No gremlin around " + y);
			photographWild(wild[0], "wild-gremlin-at-" + y);
		}

		check(found.values().stream().allMatch(all -> all.count > 30), "There are too few places for them");
	}

	/** Lets one appear again and again, and looks at each. */
	private Found spawnMany(int rounds, BiFunction<ServerLevel, BlockPos, Gremlin> spawner, BiConsumer<ServerLevel, Gremlin> look) {
		Found found = new Found();

		for (int i = 0; i < rounds; i++) {
			server(level -> {
				near(here()).forEach(Entity::discard);
				// They don't care about spectators.
				player().setGameMode(GameType.CREATIVE);
				Gremlin gremlin = spawner.apply(here(), player().blockPosition());
				player().setGameMode(GameType.SPECTATOR);

				if (gremlin != null) {
					found.count++;
					found.kinds.merge(gremlin.ore, 1, Integer::sum);
					check(!gremlin.isInWall(), gremlin.ore + " in a wall");
					check(gremlin.distanceTo(player()) >= 12.0F, gremlin.ore + " appeared in front of the player");
					look.accept(here(), gremlin);
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		return found;
	}

	/** Lets one of this kind appear and takes a picture. */
	private void photographOne(GremlinType kind, BiFunction<ServerLevel, BlockPos, Gremlin> spawner, String name) {
		Gremlin wild = onServer(level -> {
			for (int i = 0; i < 2000; i++) {
				near(here()).forEach(Entity::discard);
				Gremlin gremlin = spawner.apply(here(), player().blockPosition());

				if (gremlin != null && gremlin.ore == kind) {
					return gremlin;
				}
			}

			return null;
		});
		check(wild != null, "No " + kind + " came");
		photographWild(wild, name);
		server(level -> near(here()).forEach(Entity::discard));
	}

	private void spawnInStructures() {
		List<String> problems = new ArrayList<>();

		for (GremlinHome home : List.of(GremlinHome.MINESHAFT, GremlinHome.TRIAL_CHAMBERS, GremlinHome.ANCIENT_CITY, GremlinHome.FORTRESS, GremlinHome.BASTION)) {
			ResourceKey<Level> dimension = home.favorite.home == GremlinType.Home.NETHER ? Level.NETHER : Level.OVERWORLD;
			BlockPos start = onServer(level -> level.getServer().getLevel(dimension).findNearestMapStructure(home.structures, new BlockPos(200, 0, 0), 200, false));
			check(start != null, "No " + home + " found");
			goTo(dimension, start.getX(), dimension == Level.NETHER ? 70 : 0, start.getZ());
			// Three of its parts, one after another.
			List<BlockPos> parts = onServer(ignored -> {
				ServerLevel level = here();
				List<BlockPos> centers = new ArrayList<>();
				level.structureManager().getAllStructuresAt(start).forEach((structure, starts) -> {
					if (GremlinHome.ofStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(structure)) == home) {
						level.structureManager().fillStartsForStructure(structure, starts, one -> one.getPieces().forEach(piece -> centers.add(piece.getBoundingBox().getCenter())));
					}
				});
				return centers;
			});
			check(!parts.isEmpty(), "No parts of " + home + " at " + start);
			Found all = new Found();

			for (int i = 0; i < 3; i++) {
				BlockPos part = parts.get(parts.size() * (i * 2 + 1) / 6);
				goTo(dimension, part.getX() + 0.5, part.getY(), part.getZ() + 0.5);
				long[] time = {0};
				Found inside = new Found();
				Found some = spawnMany(60, (level, pos) -> {
					long before = System.nanoTime();
					Gremlin gremlin = GremlinSpawner.spawnInStructure(level, pos);
					time[0] += System.nanoTime() - before;
					return gremlin;
				}, (level, gremlin) -> {
					// There may be a mineshaft right beside an ancient city.
					check(level.structureManager().getStructureWithPieceAt(gremlin.blockPosition(), structure -> GremlinHome.ofStructure(structure) != null).isValid(), gremlin.ore + " is nowhere at home: " + gremlin.blockPosition());

					if (level.structureManager().getStructureWithPieceAt(gremlin.blockPosition(), home.structures).isValid()) {
						inside.count++;
						inside.kinds.merge(gremlin.ore, 1, Integer::sum);
					}

					check(!level.canSeeSky(gremlin.blockPosition()), gremlin.ore + " under the sky");
				});
				all.count += inside.count;
				inside.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
				System.out.println("PLAYTHROUGH measured: " + home + " " + part + " of 60 tries " + some.count + " worked, " + inside.count + " inside, each took " + time[0] / 60000 + " microseconds: " + inside.kinds);

				if (some.count > 5 && all.count >= 30 && i == 1 || i == 2) {
					lightStructure(home);
					photographOne(home.favorite, GremlinSpawner::spawnInStructure, "home-" + home.name().toLowerCase(java.util.Locale.ROOT));
					i = 3;
				}
			}

			// The one in bastions is too rare to count on it.
			if (all.count < 30 || home != GremlinHome.BASTION && all.kinds.getOrDefault(home.favorite, 0) < all.count * home.share / 4) {
				problems.add(home + " of 180 or less tries " + all.count + ": " + all.kinds);
			}
		}

		check(problems.isEmpty(), "Too few at home: " + problems);
	}

	/** Its own lights don't matter, but those that a player places do. */
	private void lightStructure(GremlinHome home) {
		server(level -> {
			BlockPos spot = null;

			for (int i = 0; i < 40 && spot == null; i++) {
				near(here()).forEach(Entity::discard);
				Gremlin gremlin = GremlinSpawner.spawnInStructure(here(), player().blockPosition());
				spot = gremlin == null ? null : gremlin.blockPosition();
			}

			check(spot != null, "No place in " + home);
			near(here()).forEach(Entity::discard);
			BlockState before = here().getBlockState(spot);
			int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
			// Before anything is remembered here, because then every light would count.
			here().setBlock(spot, Blocks.TORCH.defaultBlockState(), quietly);
			check(new PlacedLights(here()).areAround(spot), "A torch in " + home);
			here().setBlock(spot, before, quietly);
			check(!new PlacedLights(here()).areAround(spot), "The torch in " + home + " is gone");

			for (Block light : here().dimension() == Level.NETHER ? List.of(Blocks.GLOWSTONE, Blocks.LANTERN) : List.of(Blocks.SOUL_LANTERN, Blocks.LANTERN)) {
				here().setBlock(spot, light.defaultBlockState(), quietly);
				check(!new PlacedLights(here()).areAround(spot), light + " belongs to " + home);
			}

			BlockState own = here().getBlockState(spot);
			PlacedLights.remember(here(), spot, own);
			check(new PlacedLights(here()).areAround(spot), own + " of a player in " + home);
			here().setBlock(spot, before, quietly);
			check(!new PlacedLights(here()).areAround(spot), own + " in " + home + " is gone");
		});
	}

	private void spawnInLandscapes() {
		// The last structure was in the Nether.
		goTo(Level.OVERWORLD, 0, 200, 0);
		command("time set noon");
		Map<GremlinHome, List<ResourceKey<Biome>>> places = Map.of(GremlinHome.MESA, List.of(Biomes.BADLANDS, Biomes.ERODED_BADLANDS), GremlinHome.MOUNTAIN, List.of(Biomes.JAGGED_PEAKS, Biomes.STONY_PEAKS, Biomes.FROZEN_PEAKS));

		places.forEach((home, biomes) -> {
			var closest = onServer(level -> level.findClosestBiome3d(biome -> biomes.stream().anyMatch(biome::is), new BlockPos(0, 100, 0), 12800, 32, 64));
			check(closest != null, "No " + home + " found");
			BlockPos place = closest.getFirst();
			goTo(Level.OVERWORLD, place.getX(), 200, place.getZ());
			int top = onServer(level -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place.getX(), place.getZ()));
			goTo(Level.OVERWORLD, place.getX(), top + 5, place.getZ());
			Found above = spawnMany(100, (level, pos) -> GremlinSpawner.spawnOnTop(level, pos, any -> true), (level, gremlin) -> {
				BlockPos pos = gremlin.blockPosition();
				check((gremlin.ore == home.onTop || gremlin.ore == home.favorite) && home.isHighEnough(pos.getY()) && level.getBrightness(LightLayer.SKY, pos) > 0, gremlin.ore + " at a wrong place on top: " + pos);
			});
			System.out.println("PLAYTHROUGH measured: on top of " + home + " " + place + " at " + top + " of 100 tries " + above.count + " worked: " + above.kinds);
			check(above.count > 30, "Only " + above.count + " on top of " + home);
			int most = onServer(level -> {
				near(here()).forEach(Entity::discard);

				for (int i = 0; i < 100; i++) {
					GremlinSpawner.spawnOnTop(here(), player().blockPosition(), any -> true);
				}

				return near(here()).size();
			});
			check(most == (home == GremlinHome.MOUNTAIN ? 10 : 3), most + " on top at a time");

			if (home == GremlinHome.MESA) {
				server(level -> {
					// Others that walk out of a cave don't keep the gold ones away.
					List<Vec3> spots = near(here()).stream().map(Entity::position).toList();
					near(here()).forEach(Entity::discard);
					spots.forEach(pos -> spawn(here(), Gremlins.TYPES.get(GremlinType.COAL), pos, 0.0F));
					check(near(here()).stream().noneMatch(Gremlin::isPersistenceRequired), "These don't count anyway");

					for (int i = 0; i < 100; i++) {
						GremlinSpawner.spawnOnTop(here(), player().blockPosition(), any -> true);
					}

					check(near(here()).size() == 6 && near(here()).stream().filter(gremlin -> gremlin.ore == GremlinType.GOLD).count() == 3, "Beside three coal ones there are " + near(here()).size());
				});
				waitOnMesa();
			}

			if (home == GremlinHome.MOUNTAIN) {
				waitOnMountain();
				photographOne(home.favorite, (level, pos) -> GremlinSpawner.spawnOnTop(level, pos, any -> true), "home-emerald-on-top");
			}

			photographOne(home.onTop, (level, pos) -> GremlinSpawner.spawnOnTop(level, pos, any -> true), "home-on-top-of-" + home.name().toLowerCase(java.util.Locale.ROOT));
			Found below = new Found();

			for (int y : new int[] {40, 10, -20}) {
				goTo(Level.OVERWORLD, place.getX(), y, place.getZ());
				spawnMany(100, GremlinSpawner::spawnNear, (level, gremlin) -> {
					// The place is at the edge.
					if (GremlinHome.landscape(level, gremlin.blockPosition()) == home) {
						below.count++;
						below.kinds.merge(gremlin.ore, 1, Integer::sum);
					}
				});
			}

			System.out.println("PLAYTHROUGH measured: below " + home + " of 300 tries " + below.count + " worked and were below it: " + below.kinds);
			check(below.count > 40 && below.kinds.getOrDefault(home.favorite, 0) > below.count * home.share / 5, "Too few at home below " + home + ": " + below.kinds);
		});
	}

	/** What happens there in two hours, without the waiting: about once a minute a gold one comes out into the open. */
	private void waitOnMesa() {
		int came = onServer(level -> {
			int golden = 0;

			for (int i = 0; i < 720; i++) {
				near(here()).forEach(Entity::discard);
				GremlinSpawner.spawnAround(here(), player().blockPosition());
				golden += (int) near(here()).stream().filter(gremlin -> gremlin.ore == GremlinType.GOLD && here().canSeeSky(gremlin.blockPosition())).count();
			}

			near(here()).forEach(Entity::discard);
			return golden;
		});
		System.out.println("PLAYTHROUGH measured: in 120 minutes on a mesa " + came + " gold gremlins came");
		// Chance alone stays within 40 of 120.
		check(came > 80 && came < 160, came + " gold gremlins came in 120 minutes");
	}

	/** Nobody helps here either. It should soon be full of coal ones. */
	private void waitOnMountain() {
		server(level -> {
			near(here()).forEach(Entity::discard);
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = true;
			player().onUpdateAbilities();
		});
		context.waitTicks(900);
		List<Vec3> found = onServer(level -> near(here()).stream().filter(gremlin -> gremlin.ore == GremlinType.COAL && here().canSeeSky(gremlin.blockPosition()))
				.sorted(java.util.Comparator.comparingDouble(gremlin -> gremlin.distanceToSqr(player()))).map(Entity::position).toList());
		System.out.println("PLAYTHROUGH measured: after 900 ticks on a mountain there were " + found.size() + " coal gremlins");
		check(found.size() >= 5, "Only " + found.size() + " coal gremlins on the mountain");
		server(level -> player().setGameMode(GameType.SPECTATOR));
		lookAt(found.getFirst());
		context.waitTicks(10);
		photograph("many-coal-gremlins");
		server(level -> near(here()).forEach(Entity::discard));
	}

	/** Goes to the best of six caves. Returns how many of 30 tries work there. */
	private int goToCave() {
		int best = 0;
		int most = 0;

		for (int place = 0; place < 6 && most < 26; place++) {
			goTo(Level.OVERWORLD, 200 + place * 96, -20, -150 + place % 2 * 200);
			int count = spawnMany(30).count;

			if (count > most) {
				best = place;
				most = count;
			}
		}

		check(most > 15, "No good cave found, only " + most + " of 30 worked");
		goTo(Level.OVERWORLD, 200 + best * 96, -20, -150 + best % 2 * 200);
		return most;
	}

	/** Where they appear in 400 tries. */
	private List<BlockPos> findSpots(BlockPos center) {
		List<BlockPos> spots = new ArrayList<>();
		// The player may be somewhere else, and leftovers would soon be as many as can live there.
		AABB around = new AABB(center).inflate(96.0);
		here().getEntitiesOfClass(Gremlin.class, around).forEach(Entity::discard);

		for (int i = 0; i < 400; i++) {
			Gremlin gremlin = GremlinSpawner.spawnNear(here(), center);

			if (gremlin != null) {
				spots.add(gremlin.blockPosition());
				here().getEntitiesOfClass(Gremlin.class, around).forEach(Entity::discard);
			}
		}

		return spots;
	}

	private static List<BlockPos> around(List<BlockPos> spots, BlockPos place) {
		return spots.stream().filter(spot -> spot.distSqr(place) <= PlacedLights.DISTANCE * PlacedLights.DISTANCE).toList();
	}

	/** Places a torch and pours out lava in a cave, with real clicks. */
	private void avoidLights() {
		goToCave();
		BlockPos center = onServer(level -> player().blockPosition());
		List<BlockPos> before = onServer(level -> findSpots(center));
		// Where most of them live.
		BlockPos place = before.stream().max(java.util.Comparator.comparingInt(spot -> around(before, spot).size())).orElseThrow();
		int usual = around(before, place).size();
		check(usual > 30, "Only " + usual + " of " + before.size() + " live around " + place);

		int besideLava = onServer(level -> {
			BlockState ground = here().getBlockState(place.below());
			here().setBlock(place.below(), Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
			int count = around(findSpots(center), place).size();
			here().setBlock(place.below(), ground, Block.UPDATE_CLIENTS);
			return count;
		});
		check(besideLava > usual / 2, "Beside natural lava there were " + besideLava + " instead of " + usual);

		for (var item : List.of(Items.TORCH, Items.LAVA_BUCKET)) {
			server(level -> {
				player().setGameMode(GameType.CREATIVE);
				player().getAbilities().flying = true;
				player().onUpdateAbilities();
				player().teleportTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);
				player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
			});
			context.waitTicks(10);
			lookAt(Vec3.atBottomCenterOf(place));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(3);
			Block light = item == Items.TORCH ? Blocks.TORCH : Blocks.LAVA;
			check(onServer(level -> here().getBlockState(place).is(light)), "The click placed no " + light + " but " + onServer(level -> here().getBlockState(place)));
			server(level -> player().setGameMode(GameType.SPECTATOR));
			context.waitTicks(20);
			photograph("cave-with-" + (item == Items.TORCH ? "torch" : "lava"));
			long dark = onServer(level -> around(before, place).stream().filter(spot -> here().getBrightness(LightLayer.BLOCK, spot) == 0).count());
			List<BlockPos> after = onServer(level -> findSpots(center));
			System.out.println("PLAYTHROUGH measured: around " + light + " " + around(after, place).size() + " of " + after.size() + " gremlins, before " + usual + " of " + before.size() + ", " + dark + " of them in the dark");
			check(around(after, place).isEmpty(), "Beside " + light + " appeared " + around(after, place));
			check(after.size() > (before.size() - usual) / 2, "Far away from " + light + " there are only " + after.size() + " of " + (before.size() - usual));
			server(level -> here().setBlockAndUpdate(place, Blocks.AIR.defaultBlockState()));
			context.waitTicks(200);
			int again = onServer(level -> around(findSpots(center), place).size());
			check(again > usual / 3, "Without " + light + " there are only " + again + " instead of " + usual);
		}
	}

	/** Nobody helps here. The player waits in a cell of glass in a cave. */
	private void waitInCave() {
		int most = goToCave();
		server(level -> {
			near(here()).forEach(Entity::discard);
			BlockPos cell = player().blockPosition();
			BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 2, 1)).forEach(pos -> here().setBlockAndUpdate(pos, Blocks.GLASS.defaultBlockState()));
			BlockPos.betweenClosed(cell, cell.above()).forEach(pos -> here().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
			player().teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
			player().setGameMode(GameType.CREATIVE);
		});
		int first = 0;

		// One try every 200 ticks.
		while (first < 8000 && onServer(level -> others().isEmpty())) {
			context.waitTicks(20);
			first += 20;
		}

		System.out.println("PLAYTHROUGH measured: in a cave where " + most + " of 30 tries worked, the first gremlin came after " + first + " ticks");
		check(first < 8000, "No gremlin came");
		int all = first;

		// They come one by one, and nobody helps.
		while (all < 12000 && onServer(level -> others().size()) < 7) {
			context.waitTicks(20);
			all += 20;
		}

		System.out.println("PLAYTHROUGH measured: after " + all + " ticks there were " + onServer(level -> others()));
		check(all < 12000, "There are too few gremlins");
		server(level -> {
			for (int i = 0; i < 200; i++) {
				GremlinSpawner.spawnNear(here(), player().blockPosition());
			}

			check(others().size() == 8, "At a time there are " + others());
			// Those that someone keeps don't stop the others from coming.
			near(here()).forEach(Gremlin::setPersistenceRequired);

			for (int i = 0; i < 200; i++) {
				GremlinSpawner.spawnNear(here(), player().blockPosition());
			}

			check(others().size() == 16, "With eight that someone keeps there are " + others());
			near(here()).forEach(Entity::discard);
		});
	}

	private static List<OreJock> jocksNear(ServerLevel level, Vec3 pos) {
		return level.getEntitiesOfClass(OreJock.class, new AABB(pos, pos).inflate(100.0));
	}

	/** Lets them appear one after another, and looks at each. Returns how many tries worked. */
	private int spawnManyJocks(JockType type, int rounds) {
		int[] count = {0};

		for (int i = 0; i < rounds; i++) {
			server(level -> {
				ServerLevel there = here();
				near(there).forEach(Entity::discard);
				jocksNear(there, player().position()).forEach(Entity::discard);
				OreJock jock = GremlinSpawner.spawnJock(there, player().blockPosition());

				if (jock != null) {
					count[0]++;
					check(jock.kind == type && !jock.isInWall() && there.noCollision(jock), jock.kind + " does not fit at " + jock.blockPosition());
					check(type == JockType.NETHER || !there.canSeeSky(jock.blockPosition()), "It appeared out in the open");
					check(jock.distanceTo(player()) >= 12.0F, "It appeared in front of the player");
					check(!jock.isDeepslate() || there.getBlockState(jock.blockPosition().below()).is(net.minecraft.tags.BlockTags.DEEPSLATE_ORE_REPLACEABLES), "It looks wrong");
					check(GremlinSpawner.spawnJock(there, player().blockPosition()) == null, "There are two at a time");
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		return count[0];
	}

	private OreJock letJockAppear() {
		return onServer(level -> {
			near(here()).forEach(Entity::discard);
			jocksNear(here(), player().position()).forEach(Entity::discard);

			for (int i = 0; i < 60; i++) {
				OreJock jock = GremlinSpawner.spawnJock(here(), player().blockPosition());

				if (jock != null) {
					return jock;
				}
			}

			throw new AssertionError("No ore jock appeared");
		});
	}

	private void spawnJocksInCaves() {
		goToCave();
		long start = System.nanoTime();
		int worked = spawnManyJocks(JockType.OVERWORLD, 100);
		System.out.println("PLAYTHROUGH measured: looking for places for ore jocks took " + (System.nanoTime() - start) / 100000000 + " ms per try");
		System.out.println("PLAYTHROUGH measured: in a cave " + worked + " of 100 tries for an ore jock worked");
		// It depends a lot on the cave.
		check(worked > 20, "Only " + worked + " ore jocks appeared");

		// As it happens in the game: every ten seconds for each player.
		int[] jocks = {0};
		int[] gremlins = {0};
		Map<GremlinType, Integer> kinds = new EnumMap<>(GremlinType.class);

		for (int i = 0; i < 300; i++) {
			server(level -> {
				for (int j = 0; j < 10; j++) {
					near(here()).forEach(Entity::discard);
					jocksNear(here(), player().position()).forEach(Entity::discard);
					GremlinSpawner.spawnAround(here(), player().blockPosition());
					jocks[0] += jocksNear(here(), player().position()).size();
					near(here()).stream().filter(gremlin -> gremlin.ore != GremlinType.AMETHYST).forEach(gremlin -> {
						gremlins[0]++;
						kinds.merge(gremlin.ore, 1, Integer::sum);
					});
				}
			});
			context.waitTick();
		}

		System.out.println("PLAYTHROUGH measured: of 3000 tries " + jocks[0] + " gave an ore jock and " + gremlins[0] + " a gremlin: " + kinds);
		check(jocks[0] >= 8 && jocks[0] <= 50, jocks[0] + " ore jocks in 3000 tries");

		OreJock wild = letJockAppear();
		// None comes close to a torch, or in a peaceful world.
		server(level -> {
			ServerLevel there = here();
			BlockPos torch = wild.blockPosition();
			wild.discard();
			there.setBlockAndUpdate(torch, Blocks.TORCH.defaultBlockState());

			for (int i = 0; i < 100; i++) {
				OreJock jock = GremlinSpawner.spawnJock(there, player().blockPosition());

				if (jock != null) {
					check(!jock.blockPosition().closerThan(torch, 16.0), "One appeared beside a torch");
					jock.discard();
				}
			}

			there.setBlockAndUpdate(torch, Blocks.AIR.defaultBlockState());
			level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
			check(GremlinSpawner.spawnJock(there, player().blockPosition()) == null, "One appeared in a peaceful world");
			level.getServer().setDifficulty(Difficulty.NORMAL, true);
		});
		context.waitTicks(3);
		photographWild(letJockAppear(), "wild-ore-jock");
		server(level -> jocksNear(here(), player().position()).forEach(Entity::discard));
	}

	private void spawnJocksInNether() {
		int worked = 0;

		for (int place = 0; place < 4; place++) {
			goTo(Level.NETHER, place * 96, place % 2 == 0 ? 24 : 60, 40);
			worked += spawnManyJocks(JockType.NETHER, 50);
		}

		System.out.println("PLAYTHROUGH measured: in the Nether " + worked + " of 200 tries for an ore jock worked");
		check(worked > 30, "Only " + worked + " appeared in the Nether");

		for (int place = 0; place < 4; place++) {
			goTo(Level.NETHER, place * 96, place % 2 == 0 ? 24 : 60, 40);

			if (spawnManyJocks(JockType.NETHER, 20) > 5) {
				photographWild(letJockAppear(), "wild-nether-ore-jock");
				server(level -> jocksNear(here(), player().position()).forEach(Entity::discard));
				break;
			}
		}

		goTo(Level.OVERWORLD, 0.5, FLOOR, 0.5);
	}

	private BlockPos findBud(int size) {
		return onServer(level -> {
			ServerLevel there = here();
			SectionPos middle = SectionPos.of(player().blockPosition());

			for (int x = -size; x <= size; x++) {
				for (int z = -size; z <= size; z++) {
					LevelChunk chunk = there.getChunk(middle.x() + x, middle.z() + z);

					for (int i = 0; i < chunk.getSectionsCount(); i++) {
						LevelChunkSection section = chunk.getSection(i);

						if (section.maybeHas(state -> state.is(Blocks.BUDDING_AMETHYST))) {
							for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
								if (section.getBlockState(pos.getX(), pos.getY(), pos.getZ()).is(Blocks.BUDDING_AMETHYST)) {
									return SectionPos.of(middle.x() + x, there.getSectionYFromSectionIndex(i), middle.z() + z).origin().offset(pos);
								}
							}
						}
					}
				}
			}

			return null;
		});
	}

	private void spawnAroundGeode() {
		goTo(Level.OVERWORLD, 0, 60, 0);
		BlockPos bud = findBud(6);
		check(bud != null, "No geode found");
		goTo(Level.OVERWORLD, bud.getX() + 18, bud.getY(), bud.getZ() + 8);
		int[] count = {0};
		long[] time = {0};
		Gremlin[] last = {null};

		for (int i = 0; i < 100; i++) {
			server(level -> {
				near(here()).forEach(Entity::discard);
				long start = System.nanoTime();
				Gremlin gremlin = GremlinSpawner.spawnAroundGeode(here(), player().blockPosition());
				time[0] += System.nanoTime() - start;

				if (gremlin != null) {
					count[0]++;
					last[0] = gremlin;
					check(gremlin.ore == GremlinType.AMETHYST && !gremlin.isInWall(), "Wrong gremlin at a geode");
					check(BlockPos.betweenClosedStream(gremlin.blockPosition().offset(-18, -18, -18), gremlin.blockPosition().offset(18, 18, 18))
							.anyMatch(pos -> here().getBlockState(pos).is(Blocks.BUDDING_AMETHYST)), "No geode at " + gremlin.blockPosition());
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		System.out.println("PLAYTHROUGH measured: at a geode " + bud + " of 100 tries " + count[0] + " worked, each took " + time[0] / 100000 + " microseconds");
		check(count[0] > 20, "Only " + count[0] + " amethyst gremlins appeared");
		int most = onServer(level -> {
			near(here()).forEach(Entity::discard);

			for (int i = 0; i < 50; i++) {
				GremlinSpawner.spawnAroundGeode(here(), player().blockPosition());
			}

			return near(here()).size();
		});
		check(most == 4, most + " amethyst gremlins at a time");
		Gremlin one = onServer(level -> near(here()).getFirst());
		photographWild(one, "wild-gremlin-geode");
		server(level -> near(here()).forEach(Entity::discard));
		// Where no geode is.
		goTo(Level.OVERWORLD, bud.getX(), 200, bud.getZ());
		server(level -> check(GremlinSpawner.spawnAroundGeode(here(), player().blockPosition()) == null, "An amethyst gremlin in the sky"));
	}

	private void spawnInNether() {
		Found all = new Found();

		for (int place = 0; place < 6; place++) {
			goTo(Level.NETHER, place * 96, place % 2 == 0 ? 24 : 60, 40);
			Found some = spawnMany(80);
			all.count += some.count;
			some.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
		}

		System.out.println("PLAYTHROUGH measured: in the Nether of 480 tries " + all.count + " worked: " + all.kinds);
		check(all.count > 60, "Only " + all.count + " worked");
		check(all.kinds.keySet().stream().allMatch(type -> type.home == GremlinType.Home.NETHER), "Wrong gremlins in the Nether");
		int most = onServer(level -> {
			near(here()).forEach(Entity::discard);

			for (int i = 0; i < 200; i++) {
				GremlinSpawner.spawnNear(here(), player().blockPosition());
			}

			return near(here()).size();
		});
		check(most == 8, most + " in the Nether at a time");

		for (GremlinType type : List.of(GremlinType.NETHER_GOLD, GremlinType.NETHER_QUARTZ, GremlinType.ANCIENT_DEBRIS)) {
			Gremlin wild = onServer(level -> {
				near(here()).forEach(Entity::discard);

				for (int i = 0; i < 40; i++) {
					Gremlin gremlin = GremlinSpawner.spawnNear(here(), player().blockPosition());

					if (gremlin != null) {
						Vec3 pos = gremlin.position();
						gremlin.discard();
						// The rare one would take hours.
						return spawn(here(), Gremlins.TYPES.get(type), pos, 0.0F);
					}
				}

				return null;
			});
			check(wild != null, "No place for " + type);
			photographWild(wild, "wild-gremlin-" + type.id());
			goTo(Level.NETHER, type.ordinal() * 96, 60, 40);
		}

		goTo(Level.OVERWORLD, 0.5, FLOOR, 0.5);
	}

	// Leaving and coming back

	private void prepareToLeave() {
		darkRoom();
		server(level -> {
			Gremlin stays = put(level, GremlinType.DIAMOND, 2.5, 2.5, 180.0F);
			level.setBlockAndUpdate(new BlockPos(2, FLOOR - 1, 2), Blocks.DEEPSLATE.defaultBlockState());
			stays.finalizeSpawn(level, level.getCurrentDifficultyAt(stays.blockPosition()), EntitySpawnReason.SPAWN_ITEM_USE, null);
			stays.setCustomName(Component.literal("Sparkle"));
			stays.setNoAi(true);
			put(level, GremlinType.GOLD, -2.5, 2.5, 180.0F).setNoAi(true);
		});
		context.waitTicks(10);
		// Lichen from a player, high above the others.
		server(level -> {
			level.setBlock(LICHEN.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(LICHEN, Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(net.minecraft.core.Direction.DOWN), true), Block.UPDATE_CLIENTS);
			check(!new PlacedLights(level).areAround(LICHEN.above(8)), "There is another light");
			PlacedLights.remember(level, LICHEN, level.getBlockState(LICHEN));
			check(new PlacedLights(level).areAround(LICHEN.above(8)), "Nobody remembers the lichen");
		});
		// Its light is still there when the world is saved, because no time passes.
		command("tick freeze");
		context.waitTicks(3);
		server(level -> arenaGremlins(level).stream().filter(gremlin -> gremlin.ore == GremlinType.GOLD).forEach(Entity::discard));
		context.waitTicks(10);
		long lights = onServer(GremlinPlaythroughTest::countLights);
		check(lights == 2, lights + " lights are saved");
	}

	private void comeBack() {
		command("tick unfreeze");
		context.waitTicks(40);
		server(level -> {
			List<Gremlin> gremlins = arenaGremlins(level);
			check(gremlins.size() == 1 && gremlins.getFirst().ore == GremlinType.DIAMOND && gremlins.getFirst().isDeepslate(), "Not the same gremlin: " + gremlins);
			check(countLights(level) == 1 && level.getBlockState(gremlins.getFirst().glowPos()).is(Gremlins.GLOW), countLights(level) + " lights after coming back");
		});
		check(onServer(level -> level.getBlockState(LICHEN).is(Blocks.GLOW_LICHEN) && new PlacedLights(level).areAround(LICHEN.above(8))), "The lichen is forgotten");
		fly(2.5, FLOOR + 0.2, 0.2, 20.0F);
		photograph("gremlin-after-coming-back");
	}
}
