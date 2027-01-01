package qualityoflife.test;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;
import qualityoflife.goat.TameGoat;
import qualityoflife.goat.TameGoats;

/** Tames a goat on a mountain meadow, takes it for a walk, and lets it deal with husks and a creeper. */
public class GoatPlaythroughTest extends Playthrough {
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	/** Half of how long and wide the level place on the meadow is. */
	private static final int LENGTH = 18;
	private static final int WIDTH = 9;

	/** The middle of the place, on top of the ground. */
	private BlockPos place;
	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("goats")) {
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
			command("gamerule spawn_mobs false");
			command("weather clear");
			context.waitTicks(5);
			step("a meadow", this::findMeadow);
			step("taming a goat", this::tame);
			step("telling it to stay", this::tellToStay);
			step("a walk", this::walk);
			step("husks from the side", this::watchFight);
			step("husks in front", this::beInFight);
			step("a creeper", this::watchCreeper);
		}

		finish();
	}

	// The place

	private void findMeadow() {
		var found = onServer(level -> level.findClosestBiome3d(biome -> biome.is(Biomes.MEADOW), new BlockPos(0, 80, 0), 12800, 32, 64));
		check(found != null, "There is no meadow in this world");
		BlockPos meadow = found.getFirst();
		System.out.println("PLAYTHROUGH measured: a meadow at " + meadow.toShortString());
		goTo(Level.OVERWORLD, meadow.getX() + 0.5, 200.0, meadow.getZ() + 0.5);
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		this.place = onServer(level -> levelPlace(level, meadow));
		System.out.println("PLAYTHROUGH measured: a level place at " + this.place.toShortString());
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, this.place.getY() + 12.0, this.place.getZ() + 0.5);
		clear();
		watch(at(-LENGTH, 9.0, -WIDTH - 6.0), at(0.0, 0.0, 0.0));
		photograph("goat-meadow");
	}

	/** Where the ground is the most level, and after a little work completely. */
	private static BlockPos levelPlace(ServerLevel level, BlockPos middle) {
		BlockPos best = null;
		int least = Integer.MAX_VALUE;

		for (int x = -60; x <= 60; x += 4) {
			for (int z = -60; z <= 60; z += 4) {
				BlockPos pos = middle.offset(x, 0, z);
				List<Integer> heights = BlockPos.betweenClosedStream(pos.offset(-LENGTH, 0, -WIDTH), pos.offset(LENGTH, 0, WIDTH))
						.filter(near -> (near.getX() + near.getZ()) % 3 == 0).map(near -> top(level, near).getY()).sorted().toList();
				int steps = heights.getLast() - heights.getFirst();

				if (steps < least && level.getBiome(top(level, pos)).is(Biomes.MEADOW)) {
					least = steps;
					best = pos.atY(heights.get(heights.size() / 2));
				}
			}
		}

		check(best != null, "There is no meadow here");
		System.out.println("PLAYTHROUGH measured: its ground goes up and down by " + least);

		for (BlockPos column : BlockPos.betweenClosed(best.offset(-LENGTH, 0, -WIDTH), best.offset(LENGTH, 0, WIDTH))) {
			for (int y = 20; y >= 0; y--) {
				BlockState state = level.getBlockState(column.above(y));

				if (!state.isAir() && !(y == 0 && state.is(BlockTags.SMALL_FLOWERS) && level.getBlockState(column.below()).is(Blocks.GRASS_BLOCK))) {
					level.setBlock(column.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}

			level.setBlock(column.below(), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);

			for (int y = 2; y < 12 && !level.getBlockState(column.below(y)).isSolidRender(); y++) {
				level.setBlock(column.below(y), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		return best;
	}

	private static BlockPos top(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
	}

	private Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(this.place).add(x, y, z);
	}

	/** In the afternoon, when the light is the best. */
	private void clear() {
		command("time set 3000");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(this.place).inflate(80.0), entity -> entity != player()).forEach(Entity::discard));
		context.waitTicks(3);
	}

	private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double z, float yaw) {
		T mob = spawn(level, type, at(x, 0.0, z), yaw);
		mob.setPersistenceRequired();
		return mob;
	}

	private Goat goat(ServerLevel level, double x, double z, float yaw) {
		Goat goat = put(level, EntityTypes.GOAT, x, z, yaw);
		// Not now.
		goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, 6000);
		goat.getBrain().setMemory(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, 6000);
		return goat;
	}

	// Who is there, and from where it is seen

	/** In survival mode, with this in the hand, and looking there. */
	private void stand(Vec3 pos, Vec3 target, ItemStack hand) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(20);
			player().getInventory().setItem(0, hand);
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
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	private void filmWithoutHud(String name, int ticks, Predicate<ServerLevel> end) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, 1, end);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** Another player, because nobody can see themselves from the side. */
	private ServerPlayer herder(ServerLevel level, double x, double z, float yaw) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "Herder"), false);
		ServerPlayer herder = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, herder, cookie);
		herder.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		herder.setGameMode(GameType.SURVIVAL);
		Vec3 pos = at(x, 0.0, z);
		herder.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		herder.setYHeadRot(yaw);
		return herder;
	}

	private static void belongTo(Goat goat, ServerPlayer owner) {
		goat.setAttached(TameGoats.TAME, new TameGoat(EntityReference.of((LivingEntity) owner), false));
	}

	// The goat

	private void tame() {
		clear();
		stand(at(0.0, 0.0, -2.0), at(0.0, 0.8, 0.8), new ItemStack(BERRIES, 64));
		Goat goat = onServer(level -> goat(level, 0.0, 0.8, 200.0F));
		context.waitTicks(10);
		this.frames = 0;
		int berries = 0;

		while (!onServer(level -> goat.hasAttached(TameGoats.TAME)) && berries < 12) {
			lookAt(onServer(level -> goat.position().add(0.0, 0.9, 0.0)));
			roll("goat-taming", 6);
			context.getInput().pressKey(options -> options.keyUse);
			roll("goat-taming", 10);
			berries++;
		}

		roll("goat-taming", 24);
		int used = berries;
		System.out.println("PLAYTHROUGH measured: " + berries + " berries tamed a goat");
		server(level -> {
			check(((OwnableEntity) goat).getOwner() == player(), "It doesn't belong to the player");
			check(player().getMainHandItem().getCount() == 64 - used, "There are " + player().getMainHandItem() + " left after " + used);
		});
		check(context.computeOnClient(client -> client.level.getEntity(goat.getId()) instanceof OwnableEntity pet && pet.getOwner() == client.player), "The client doesn't know whose goat it is");
	}

	/** With real clicks, which the client tries with both hands. */
	private void tellToStay() {
		Goat goat = onServer(level -> level.getEntitiesOfClass(Goat.class, new AABB(this.place).inflate(20.0)).getFirst());

		for (boolean stays : new boolean[] {true, false}) {
			server(level -> player().getInventory().clearContent());
			lookAt(onServer(level -> goat.position().add(0.0, 0.9, 0.0)));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(4);
			check(onServer(level -> goat.getAttached(TameGoats.TAME).stays()) == stays, "After the click it is " + onServer(level -> goat.getAttached(TameGoats.TAME)));
			photographWithHud(stays ? "goat-stays" : "goat-follows");
			context.waitTicks(10);
		}
	}

	private void walk() {
		clear();
		stand(at(-LENGTH + 2.0, 0.0, 0.0), at(LENGTH, 1.6, 0.0), ItemStack.EMPTY);
		Goat goat = onServer(level -> {
			Goat follower = goat(level, -LENGTH + 1.0, 2.5, -90.0F);
			belongTo(follower, player());
			return follower;
		});
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		filmWithoutHud("goat-follows-you", 130, level -> player().getX() > at(LENGTH - 3.0, 0.0, 0.0).x);
		context.getInput().releaseKey(options -> options.keyUp);
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);
		roll("goat-arrives", 50);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		double distance = onServer(level -> (double) goat.distanceTo(player()));
		System.out.println("PLAYTHROUGH measured: the goat is " + distance + " blocks behind");
		check(distance < 10.0, "It doesn't follow");
	}

	/** Husks don't burn in daylight. */
	private void watchFight() {
		clear();
		watch(at(0.5, 2.3, -6.8), at(0.5, 0.9, 0.0));
		ServerPlayer herder = onServer(level -> herder(level, -6.0, 0.0, -90.0F));
		Goat goat = onServer(level -> {
			Goat defender = goat(level, -4.5, 1.0, -90.0F);
			belongTo(defender, herder);
			return defender;
		});
		context.waitTicks(20);
		server(level -> {
			attack(level, EntityTypes.HUSK, 9.0, -0.5, herder);
			attack(level, EntityTypes.HUSK, 14.0, 1.5, herder);
		});
		filmWithoutHud("goat-rams-husks", 200, level -> false);
		server(level -> {
			double lost = husks(level).stream().mapToDouble(husk -> husk.getMaxHealth() - husk.getHealth()).sum() + 20.0 * (2 - husks(level).size());
			System.out.println("PLAYTHROUGH measured: the husks lost " + lost + ", their victim " + (herder.getMaxHealth() - herder.getHealth()) + " and the goat " + (goat.getMaxHealth() - goat.getHealth()));
			level.getServer().getPlayerList().remove(herder);
			check(lost > 10.0, "The husks lost only " + lost);
		});
	}

	private List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(this.place).inflate(40.0), mob -> mob.getType() == EntityTypes.HUSK);
	}

	private void attack(ServerLevel level, EntityType<? extends Mob> type, double x, double z, ServerPlayer victim) {
		put(level, type, x, z, 90.0F).setTarget(victim);
	}

	private void beInFight() {
		clear();
		stand(at(-6.0, 0.0, 0.0), at(6.0, 0.6, 0.5), ItemStack.EMPTY);
		server(level -> belongTo(goat(level, -2.5, 1.5, -90.0F), player()));
		context.waitTicks(20);
		server(level -> {
			attack(level, EntityTypes.HUSK, 9.0, 0.0, player());
			attack(level, EntityTypes.HUSK, 15.0, 1.5, player());
		});
		film("goat-protects-you", 160, 1);
		check(onServer(level -> husks(level).stream().anyMatch(husk -> husk.getHealth() < husk.getMaxHealth()) || husks(level).size() < 2), "The goat did nothing");
	}

	private void watchCreeper() {
		clear();
		watch(at(0.0, 2.0, -5.5), at(0.0, 0.9, 0.0));
		ServerPlayer herder = onServer(level -> herder(level, -5.0, 0.0, -90.0F));
		server(level -> belongTo(goat(level, -3.5, 1.0, -90.0F), herder));
		context.waitTicks(20);
		server(level -> attack(level, EntityTypes.CREEPER, 7.0, 0.0, herder));
		filmWithoutHud("goat-rams-creeper", 70, level -> false);
		Mob creeper = onServer(level -> level.getEntitiesOfClass(Mob.class, new AABB(this.place).inflate(40.0), mob -> mob.getType() == EntityTypes.CREEPER)
				.stream().min(Comparator.comparingDouble(herder::distanceToSqr)).orElse(null));
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(creeper != null && creeper.getHealth() < creeper.getMaxHealth(), "The goat didn't ram the creeper");
	}
}
