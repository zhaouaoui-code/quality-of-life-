package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;

/** What is needed to play in the ferrite caves of a real world. */
abstract class CavePlaythrough extends Playthrough {
	protected static final int RADIUS = 480;
	/** So many points of a player's picture are looked at. */
	private static final int WIDE = 129;
	private static final int HIGH = 73;
	/** What one sees in an opening. */
	private static final Set<Block> MADE = Set.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Blocks.MOSS_BLOCK, Blocks.PALE_MOSS_BLOCK, Blocks.PINK_PETALS, Blocks.PALE_MOSS_CARPET);
	/** Below cherry groves. */
	protected List<FerriteCavePiece> caves = List.of();
	/** Below pale gardens. */
	protected List<FerriteCavePiece> pale = List.of();
	/** Those that were shown already. */
	protected final List<FerriteCavePiece> seen = new ArrayList<>();
	/** Those to which somebody has come with the command. */
	private final Set<FerriteCavePiece> shown = new HashSet<>();

	protected void play(String seed, Runnable steps) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed(seed);
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("gamerule advance_time false");
			command("weather clear");
			command("time set 6000");
			context.waitTicks(100);
			steps.run();
		}
	}

	protected void findCaves() {
		long time = System.nanoTime();
		Map<Boolean, List<FerriteCavePiece>> all = onServer(level -> Caves.in(Caves.world(level), 0, 0, RADIUS).stream().map(FerriteCavePiece::of).collect(Collectors.partitioningBy(cave -> Caves.isPale(level, cave))));
		caves = all.get(false);
		pale = all.get(true);
		System.out.println("PLAYTHROUGH measured: " + caves.size() + " caves below cherries " + kinds(caves) + " and " + pale.size() + " below pale oaks " + kinds(pale) + ", found after " + (System.nanoTime() - time) / 1000000 + " ms");
		check(caves.size() > 12, "Too few caves");
	}

	private static Map<String, Integer> kinds(List<FerriteCavePiece> caves) {
		Map<String, Integer> kinds = new HashMap<>();
		caves.forEach(cave -> List.of(Caves.size(cave), cave.look().name()).forEach(kind -> kinds.merge(kind, 1, Integer::sum)));
		return kinds;
	}

	protected FerriteCavePiece next(CaveLook look, String size) {
		FerriteCavePiece cave = caves.stream().filter(one -> Caves.is(one, look, size) && !seen.contains(one)).findFirst().orElse(caves.getFirst());
		seen.add(cave);
		return cave;
	}

	/** With the command, as players do. */
	protected void teleport(FerriteCavePiece cave) {
		String problem = arrive(cave);
		check(problem == null, problem);
	}

	/** Says what is wrong with the place to which the command brings a player, or null. */
	private @Nullable String arrive(FerriteCavePiece cave) {
		goTo(Level.OVERWORLD, cave.show().getX(), cave.show().getY() + 30, cave.show().getZ());
		server(level -> player().setGameMode(GameType.CREATIVE));
		shown.add(cave);
		long start = System.nanoTime();
		command("execute as @p at @s run teleport ferrite_cave");
		long time = System.nanoTime() - start;
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		Vec3 feet = onServer(level -> player().position());
		List<BlockHitResult> picture = onServer(this::picture);
		double sight = onServer(level -> sight(level, cave, picture));
		double hidden = hidden(picture, feet);
		System.out.println("PLAYTHROUGH measured: " + cave.look() + " at " + cave.show().toShortString() + ", the player came to " + feet + " after " + time / 1000000 + " ms, on " + onServer(level -> level.getBlockState(BlockPos.containing(feet).below())) + ", and it takes " + Math.round(1000.0 * sight) / 10.0 + "% of the picture, and what is right in front of the eyes " + Math.round(1000.0 * hidden) / 10.0 + "%");

		// The way into an opening is long.
		if (feet.distanceTo(Vec3.atBottomCenterOf(cave.show())) > (cave.look() == CaveLook.OPENING ? 40.0 : 24.0)) {
			return "The player is at " + feet + " and not at " + cave.show().toShortString();
		}

		boolean isInSight = sight > (cave.look() == CaveLook.OPENING ? 0.03 : 0.004) && hidden < 0.35 || cave.look() == CaveLook.HIDDEN;
		return isInSight ? null : "From " + feet + " one doesn't see the " + cave.look() + " at " + cave.show().toShortString();
	}

	/** What a player who has just arrived looks at, other than the sky. */
	private List<BlockHitResult> picture(ServerLevel level) {
		Vec3 eyes = player().getEyePosition();
		Vec3 ahead = player().getLookAngle();
		Vec3 up = player().getUpVector(1.0F);
		Vec3 aside = ahead.cross(up);
		double edge = Math.tan(Math.toRadians(35.0));
		return IntStream.range(0, WIDE * HIGH).mapToObj(i -> ahead.add(aside.scale(edge * (i % WIDE - WIDE / 2) / (HIGH / 2))).add(up.scale(edge * (i / WIDE - HIGH / 2) / (HIGH / 2))).normalize())
				.map(way -> level.clip(new ClipContext(eyes, eyes.add(way.scale(40.0)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())))
				.filter(hit -> hit.getType() != HitResult.Type.MISS).toList();
	}

	/** What part of it shows the thermite of a spike, or the rock, the moss and the dark of an opening. */
	private static double sight(ServerLevel level, FerriteCavePiece cave, List<BlockHitResult> picture) {
		return (double) picture.stream().filter(hit -> {
			BlockState state = level.getBlockState(hit.getBlockPos());
			BlockPos pos = cave.isHollow(hit.getBlockPos()) ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
			return cave.look() == CaveLook.SPIKE ? state.is(Ferrite.THERMITE) : cave.isHollow(pos) && (MADE.contains(state.getBlock()) || level.getBrightness(LightLayer.SKY, pos) < 12);
		}).count() / (WIDE * HIGH);
	}

	/** What part of it is a trunk, a wall or high grass within three blocks, and not something low over which one looks. */
	private static double hidden(List<BlockHitResult> picture, Vec3 feet) {
		return (double) picture.stream().filter(hit -> hit.getLocation().y > feet.y + 1.0 && hit.getLocation().closerThan(feet.add(0.0, 1.62, 0.0), 3.0)).count() / (WIDE * HIGH);
	}

	/** Every opening and every spike that no other step has shown. */
	protected void arriveEverywhere(String prefix, List<FerriteCavePiece> all) {
		List<String> problems = new ArrayList<>();
		int number = 0;

		for (FerriteCavePiece cave : all) {
			if (cave.look() != CaveLook.HIDDEN && !shown.contains(cave)) {
				Optional.ofNullable(arrive(cave)).ifPresent(problems::add);
				photograph(prefix + "-arrival-" + ++number + "-" + cave.look().name().toLowerCase());
			}
		}

		check(problems.isEmpty(), String.join("; ", problems));
	}

	// Pictures

	protected void photographAbove(String prefix, List<FerriteCavePiece> some) {
		List<String> problems = new ArrayList<>();
		int number = 0;

		for (FerriteCavePiece cave : some) {
			CaveLook look = cave.look();
			Optional.ofNullable(arrive(cave)).ifPresent(problems::add);
			String name = prefix + "-above-" + ++number + "-" + look.name().toLowerCase();
			photograph(name);
			Vec3 show = look == CaveLook.OPENING ? onServer(level -> player().pick(20.0, 1.0F, false).getLocation()) : Vec3.atBottomCenterOf(cave.show());
			server(level -> {
				player().setGameMode(GameType.SPECTATOR);
				Vec3 top = show.add(0.0, 1.5, 0.0);
				// Where no tree is in front of it.
				Vec3 pos = Stream.concat(IntStream.range(0, 96).mapToObj(i -> show.add(Vec3.directionFromRotation(0.0F, i * 15.0F).scale(18.0 - 2.5 * (i / 24))).add(0.0, 10.0 + 3.0 * (i / 24), 0.0)),
						// Or from below the crowns.
						IntStream.range(0, 96).mapToObj(i -> show.add(Vec3.directionFromRotation(0.0F, i * 15.0F).scale(14.0 - 2.0 * (i / 24))).add(0.0, 5.0 - i / 24, 0.0)))
						.max(Comparator.comparingDouble(eyes -> level.clip(new ClipContext(eyes, top, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceToSqr(eyes) - top.distanceToSqr(eyes)
								- 500.0 * BlockPos.betweenClosedStream(AABB.ofSize(eyes, 2.5, 2.5, 2.5)).filter(near -> !level.getBlockState(near).isAir()).count())).orElseThrow();
				player().teleportTo(pos.x, pos.y - 1.62, pos.z);
			});
			context.waitTicks(5);
			lookAt(show);
			photograph(name + "-far");
		}

		check(problems.isEmpty(), String.join("; ", problems));
	}

	/** Where one sees furthest, in caves with torches. */
	protected void photographInside(String prefix, List<FerriteCavePiece> some) {
		int number = 0;

		for (FerriteCavePiece cave : some) {
			goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
			server(level -> {
				Caves.load(level, cave.cave().inflatedBy(20));
				Caves.light(level, cave, 6, Set.of());
			});
			context.waitTicks(20);
			number++;

			Vec3[] first = null;

			for (int view = 1; view <= 2; view++) {
				Vec3[] before = first;
				Vec3[] best = onServer(level -> bestView(level, cave, before));
				first = best;
				server(level -> player().teleportTo(best[0].x, best[0].y - 1.62, best[0].z));
				context.waitTicks(10);
				lookAt(best[1]);
				photograph(prefix + "-cave-" + number + "-" + Caves.size(cave) + "-" + view);
			}
		}
	}

	/**
	 * The eyes and what they look at.
	 *
	 * @param before another view of this cave, which should show something else
	 */
	private static Vec3[] bestView(ServerLevel level, FerriteCavePiece cave, Vec3 @Nullable [] before) {
		List<BlockPos> places = Caves.walk(level, cave.room(), cave.cave(), 1).keySet().stream().filter(cave::isHollow).sorted(Comparator.comparingInt(pos -> pos.hashCode() * 31)).limit(400).toList();
		Vec3[] best = {Vec3.atCenterOf(cave.room()), Vec3.atCenterOf(cave.room()).add(1.0, 0.0, 0.0)};
		double most = 0.0;

		for (BlockPos place : places) {
			Vec3 eyes = Vec3.atBottomCenterOf(place).add(0.0, 1.62, 0.0);

			for (int turn = 0; turn < 12; turn++) {
				double sum = 0.0;

				if (before != null && before[0].distanceTo(eyes) < 16.0 && before[1].subtract(before[0]).dot(Vec3.directionFromRotation(0.0F, turn * 30.0F)) > -0.4) {
					continue;
				}

				for (int i = 0; i < 15; i++) {
					Vec3 way = Vec3.directionFromRotation(-16.0F + 16.0F * (i / 5), turn * 30.0F + 14.0F * (i % 5 - 2));
					BlockHitResult hit = level.clip(new ClipContext(eyes, eyes.add(way.scale(26.0)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
					double distance = hit.getLocation().distanceTo(eyes);
					// Not into the caves of the land.
					boolean isFerrite = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).getNamespace().equals(QualityOfLife.MOD_ID);
					sum += distance < 2.5 ? -6.0 : isFerrite ? Math.sqrt(distance) : 0.0;
				}

				if (sum > most) {
					most = sum;
					best = new Vec3[] {eyes, eyes.add(Vec3.directionFromRotation(0.0F, turn * 30.0F))};
				}
			}
		}

		return best;
	}

	/** Where one sees the most from here. */
	protected static Vec3 furthest(ServerLevel level, Vec3 eyes) {
		return IntStream.range(0, 24).mapToObj(turn -> eyes.add(Vec3.directionFromRotation(0.0F, turn * 15.0F).scale(24.0)))
				.max(Comparator.comparingDouble(target -> level.clip(new ClipContext(eyes, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceToSqr(eyes))).orElseThrow();
	}
}
