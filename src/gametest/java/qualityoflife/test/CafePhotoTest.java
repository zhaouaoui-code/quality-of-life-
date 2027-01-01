package qualityoflife.test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Puts the plan of the café into a savanna and takes pictures of it. Only until the real one is built. */
public class CafePhotoTest extends Playthrough {
	private record Part(BlockPos pos, String state) {
	}

	private BlockPos floor;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"cafe photo".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.PEACEFUL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1600, 900);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("weather clear");
			step("finding flat savanna", this::find);
			step("building", this::build);
			step("pictures", this::photographAll);
		}

		finish();
	}

	private void find() {
		BlockPos savanna = onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());

			for (BlockPos place : BlockPos.spiralAround(BlockPos.ZERO, 60, Direction.EAST, Direction.SOUTH)) {
				BlockPos middle = place.multiply(128);

				if (BlockPos.betweenClosedStream(-3, 0, -3, 3, 0, 3).allMatch(offset -> biomes.getNoiseBiome(QuartPos.fromBlock(middle.getX() + offset.getX() * 24),
						QuartPos.fromBlock(80), QuartPos.fromBlock(middle.getZ() + offset.getZ() * 24)).is(Biomes.SAVANNA))) {
					return middle;
				}
			}

			return null;
		});
		check(savanna != null, "There is no big savanna");
		goTo(Level.OVERWORLD, savanna.getX() + 0.5, 140.0, savanna.getZ() + 0.5);
		context.waitTicks(200);
		this.floor = onServer(level -> flattest(level, savanna));
		System.out.println("PLAYTHROUGH measured: the cafe stands at " + this.floor.toShortString());
	}

	private static BlockPos flattest(ServerLevel level, BlockPos middle) {
		BlockPos best = null;
		int least = Integer.MAX_VALUE;

		for (BlockPos pos : BlockPos.spiralAround(middle, 50, Direction.EAST, Direction.SOUTH)) {
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) - 1;
			int bumps = 0;

			for (int x = -6; x <= 7; x++) {
				for (int z = -4; z <= 14; z++) {
					BlockPos near = new BlockPos(pos.getX() + x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() + x, pos.getZ() + z) - 1, pos.getZ() + z);
					bumps += Math.abs(near.getY() - y) + (level.getBlockState(near).is(Blocks.GRASS_BLOCK) ? 0 : 20);
				}
			}

			if (bumps < least) {
				least = bumps;
				best = new BlockPos(pos.getX(), y, pos.getZ());
			}
		}

		System.out.println("PLAYTHROUGH measured: " + least + " blocks of bumps");
		return best;
	}

	private void build() throws Exception {
		List<Part> parts = new ArrayList<>();

		try (InputStream file = CafePhotoTest.class.getResourceAsStream("/cafe_photo.txt")) {
			for (String line : new String(file.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
				String[] words = line.split(" ", 4);
				parts.add(new Part(this.floor.offset(Integer.parseInt(words[0]), Integer.parseInt(words[1]), Integer.parseInt(words[2])), words[3]));
			}
		}

		server(level -> {
			for (int x = -6; x <= 7; x++) {
				for (int z = -5; z <= 8; z++) {
					for (int y = 1; y <= 9; y++) {
						level.setBlock(this.floor.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}

					BlockPos ground = this.floor.offset(x, 0, z);

					if (!level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) {
						level.setBlock(ground, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}

			for (Part part : parts) {
				try {
					level.setBlock(part.pos(), BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, part.state(), true).blockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				} catch (com.mojang.brigadier.exceptions.CommandSyntaxException problem) {
					throw new IllegalStateException(part.state(), problem);
				}
			}

			for (Part part : parts) {
				BlockState state = level.getBlockState(part.pos());
				BlockState fitted = Block.updateFromNeighbourShapes(state, level, part.pos());

				if (fitted != state && !fitted.isAir()) {
					level.setBlock(part.pos(), fitted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				} else if (fitted.isAir() && !state.isAir()) {
					System.out.println("PLAYTHROUGH note: this can't stay there: " + part);
				}
			}
		});

		command("data merge block " + at(0, 5, 4) + " {front_text:{messages:[\"\",\"Café\",\"\",\"\"],has_glowing_text:1b,color:\"white\"}}");
		command("data merge block " + at(5, 2, 1) + " {beans:[I;0,0,0,0,0,0,0,0,0]}");
		command("data merge block " + at(5, 2, 0) + " {beans:[I;0,0,0,0,0,-1,-1,-1,-1]}");
		command("summon villager " + (this.floor.getX() - 0.5) + " " + (this.floor.getY() + 1) + " " + (this.floor.getZ() + 2.3)
				+ " {NoAI:1b,Silent:1b,Rotation:[0f,0f],VillagerData:{profession:\"minecraft:leatherworker\",level:1,type:\"minecraft:savanna\"}}");
	}

	private String at(int x, int y, int z) {
		BlockPos pos = this.floor.offset(x, y, z);
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	private void watch(double x, double y, double z, double toX, double toY, double toZ) {
		Vec3 corner = Vec3.atLowerCornerOf(this.floor);
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(corner.x + x, corner.y + y - 1.62, corner.z + z);
		});
		context.waitTicks(4);
		lookAt(corner.add(toX, toY, toZ));
		context.waitTicks(4);
	}

	private void photographAll() {
		command("time set noon");
		watch(8.0, 4.4, 14.5, 0.8, 2.9, 2.0);
		// The smoke needs a while to rise.
		context.waitTicks(200);
		photograph("cafe-1-front");
		watch(-4.5, 2.9, 11.0, 0.9, 2.9, 2.5);
		photograph("cafe-2-from-the-left");
		watch(-0.3, 2.62, 7.2, -0.6, 2.3, 2.0);
		photograph("cafe-3-serving-window");
		watch(2.7, 3.3, 2.75, -1.4, 1.3, -0.6);
		photograph("cafe-4-inside");
		watch(1.4, 3.2, -0.8, -0.9, 1.5, 2.6);
		photograph("cafe-5-behind-the-counter");
		watch(-8.0, 7.0, -9.0, 0.5, 2.5, 1.0);
		photograph("cafe-6-from-behind");
		watch(14.0, 9.0, 24.0, 0.5, 3.5, 1.0);
		photograph("cafe-7-from-far-away");

		context.getInput().pressKey(InputConstants.KEY_F1);

		for (int i = 0; i < 96; i++) {
			double angle = Math.toRadians(-55.0 + 110.0 * i / 95);
			Vec3 corner = Vec3.atLowerCornerOf(this.floor);
			double x = 0.5 + Math.sin(angle) * 12.5;
			double z = 1.5 + Math.cos(angle) * 12.5;
			server(level -> player().teleportTo(corner.x + x, corner.y + 4.2 - 1.62, corner.z + z));
			context.waitTicks(2);
			lookAt(corner.add(0.5, 2.8, 1.5));
			context.waitTick();
			filmOne("coffee-cafe-around", i);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		command("time set night");
		watch(7.5, 3.6, 12.5, 0.8, 2.8, 2.0);
		context.waitTicks(40);
		photograph("cafe-8-night");
	}
}
