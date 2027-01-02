package qualityoflife.test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerSpawner;
import qualityoflife.sapling.SaplingerType;

/** Waits for mangrove, acacia and coffee saplingers in a real swamp, savanna and jungle, and lets their trees grow there. */
public class SaplingerLandPlaythroughTest extends Playthrough {
	/** How often a new one may come. The game tries it once a minute. */
	private static final int MINUTES = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("trees")) {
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
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("weather clear");
			step("saplingers in a mangrove swamp", () -> visit("mangrove-swamp", biome -> biome.is(Biomes.MANGROVE_SWAMP), List.of(SaplingerType.MANGROVE), List.of(SaplingerType.MANGROVE)));
			step("saplingers in a savanna", () -> visit("savanna", biome -> biome.is(BiomeTags.IS_SAVANNA), List.of(SaplingerType.ACACIA, SaplingerType.COFFEE), List.of(SaplingerType.ACACIA, SaplingerType.COFFEE)));
			step("saplingers in a jungle", () -> visit("jungle", biome -> biome.is(Biomes.JUNGLE), List.of(SaplingerType.JUNGLE, SaplingerType.COFFEE), List.of()));
		}

		finish();
	}

	private void visit(String name, Predicate<Holder<Biome>> biome, List<SaplingerType> living, List<SaplingerType> growing) {
		BlockPos middle = onServer(level -> findMiddle(level, biome));
		check(middle != null, "There is no " + name + " in this world");
		goTo(Level.OVERWORLD, middle.getX() + 0.5, 140.0, middle.getZ() + 0.5);
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		command("time set noon");
		Map<SaplingerType, Integer> met = new EnumMap<>(SaplingerType.class);
		List<BlockPos> looseRoots = new ArrayList<>();

		for (int i = 0; i < MINUTES; i++) {
			Saplinger saplinger = next(middle);

			if (saplinger != null) {
				met.merge(saplinger.sapling, 1, Integer::sum);
				looseRoots.addAll(onServer(level -> looseRoots(level, saplinger)));
			}
		}

		int all = met.values().stream().mapToInt(Integer::intValue).sum();
		System.out.println("PLAYTHROUGH measured: in " + MINUTES + " minutes in a " + name + " at " + middle.toShortString() + " there came " + all + " saplingers: " + met);
		check(all >= MINUTES / 4, "Only " + all + " saplingers came");
		check(met.keySet().containsAll(living) && onServer(level -> met.keySet().stream().allMatch(type -> living.contains(type) || level.getBiome(middle).is(type.biomes))), "There live " + met);
		long lilyPads = onServer(level -> BlockPos.betweenClosedStream(middle.offset(-48, 62 - middle.getY(), -48), middle.offset(48, 64 - middle.getY(), 48)).filter(pos -> level.getBlockState(pos).is(Blocks.LILY_PAD)).count());
		System.out.println("PLAYTHROUGH measured: " + lilyPads + " lily pads in the " + name + ", and " + looseRoots.size() + " roots that would not reach the ground");
		check(looseRoots.isEmpty(), "Roots end in the air at " + looseRoots);
		growing.forEach(type -> grow(name, middle, type));
	}

	/** Of the tree that it would become here. */
	private static List<BlockPos> looseRoots(ServerLevel level, Saplinger saplinger) {
		List<GrowingPlant.Growth> plan = saplinger.sapling.plan(level, saplinger.blockPosition());
		return plan == null ? List.of() : WarmTreesTest.looseRoots(level, plan.stream().collect(Collectors.toMap(GrowingPlant.Growth::pos, GrowingPlant.Growth::after)));
	}

	/** The place in the nearest land of this kind with the most of it around. */
	private static BlockPos findMiddle(ServerLevel level, Predicate<Holder<Biome>> biome) {
		var found = level.findClosestBiome3d(biome, new BlockPos(0, 80, 0), 6400, 64, 64);

		if (found == null) {
			return null;
		}

		BlockPos best = null;
		long most = 0;

		for (BlockPos offset : BlockPos.betweenClosed(-5, 0, -5, 5, 0, 5)) {
			BlockPos place = found.getFirst().offset(offset.getX() * 32, 0, offset.getZ() * 32);
			long size = BlockPos.betweenClosedStream(-3, 0, -3, 3, 0, 3).filter(near ->
					biome.test(level.getUncachedNoiseBiome(QuartPos.fromBlock(place.getX() + near.getX() * 20), QuartPos.fromBlock(80), QuartPos.fromBlock(place.getZ() + near.getZ() * 20)))).count();

			if (size > most) {
				best = place;
				most = size;
			}
		}

		return best;
	}

	/** Whoever comes in the next minute, if anyone does. */
	private Saplinger next(BlockPos middle) {
		return onServer(level -> {
			level.getEntitiesOfClass(Saplinger.class, player().getBoundingBox().inflate(150.0)).forEach(Saplinger::discard);
			return SaplingerSpawner.spawnNear(level, middle) ? level.getEntitiesOfClass(Saplinger.class, player().getBoundingBox().inflate(150.0)).getFirst() : null;
		});
	}

	private void grow(String name, BlockPos middle, SaplingerType type) {
		Saplinger saplinger = null;
		List<GrowingPlant.Growth> plan = null;
		int refused = 0;
		Vec3 near = null;
		Vec3 far = null;

		for (int i = 0; i < 200 && (near == null || far == null); i++) {
			saplinger = next(middle);

			if (saplinger == null || saplinger.sapling != type) {
				continue;
			}

			Saplinger found = saplinger;
			plan = onServer(level -> type.plan(level, found.blockPosition()));

			if (plan == null) {
				refused++;
			} else {
				// The longer it takes, the less of it has to be seen.
				int enough = 10 - i / 20;
				near = onServer(level -> standBeside(level, found));
				far = onServer(level -> standAbove(level, found.position(), enough));
			}
		}

		check(near != null && far != null, "No " + type + " to see in this " + name);
		System.out.println("PLAYTHROUGH measured: " + refused + " of the " + type.id() + " saplingers in a " + name + " had no room to grow, then one grew " + plan.size() + " blocks");
		Saplinger chosen = saplinger;
		List<GrowingPlant.Growth> blocks = plan;
		Vec3 camera = near;
		Vec3 foot = onServer(level -> {
			Vec3 to = camera.subtract(chosen.position());
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)) + 20.0F;
			chosen.setNoAi(true);
			chosen.snapTo(chosen.getX(), chosen.getY(), chosen.getZ(), yaw, 0.0F);
			chosen.setYHeadRot(yaw);
			chosen.setYBodyRot(yaw);
			return chosen.position();
		});
		watch(camera, foot.add(0.0, 0.9, 0.0));
		photograph(type.id() + "-saplinger-in-its-" + name);

		watch(far, foot.add(0.0, 10.0, 0.0));
		world.getConnection().waitForChunksRender();
		server(level -> {
			BlockPos base = chosen.blockPosition();
			chosen.discard();
			GrowingPlant.grow(level, base, blocks);
		});
		film("growing-" + type.id() + "-tree-in-its-" + name, 80, 1);
		context.waitTicks(20);
		check(onServer(level -> SaplingerType.isTrunk(level.getBlockState(BlockPos.containing(foot)))), "It did not grow");
		photograph("grown-" + type.id() + "-in-its-" + name);
	}

	/** Where a camera can look at it from close by, with its feet in the picture. */
	private static Vec3 standBeside(ServerLevel level, Saplinger saplinger) {
		for (int angle = 0; angle < 360; angle += 30) {
			Vec3 place = saplinger.position().add(new Vec3(0.0, 1.5, 3.2).yRot((float) Math.toRadians(angle)));
			boolean isOpen = level.getBlockState(BlockPos.containing(place)).isAir() && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(place)).getY() <= place.y;

			if (isOpen && isSeen(level, place, saplinger.position().add(0.0, 0.1, 0.0)) && isSeen(level, place, saplinger.position().add(0.0, 1.5, 0.0))) {
				return place;
			}
		}

		return null;
	}

	/** Above the trees around it, on the side from where most of its place can be seen, if that is enough. */
	private static Vec3 standAbove(ServerLevel level, Vec3 foot, int enough) {
		Vec3 best = null;
		int most = enough - 1;

		for (int angle = 0; angle < 360; angle += 30) {
			Vec3 place = foot.add(new Vec3(0.0, 15.0, 27.0).yRot((float) Math.toRadians(angle)));
			int seen = 0;

			for (int y = 0; y <= 20; y += 2) {
				seen += isSeen(level, place, foot.add(0.0, y + 0.5, 0.0)) ? 1 : 0;
			}

			if (seen > most) {
				best = place;
				most = seen;
			}
		}

		return best;
	}

	private static boolean isSeen(ServerLevel level, Vec3 camera, Vec3 target) {
		return level.clip(new ClipContext(camera, target, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, CollisionContext.empty())).getType() == HitResult.Type.MISS;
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
}
