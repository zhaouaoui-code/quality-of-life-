package qualityoflife.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinHome;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.OreJock;
import qualityoflife.katana.Katanas;

/** The gremlins in the ferrite caves of a real world, and above all the kind that lives nowhere else: where they come, and how they look there. */
public class PurestIronGremlinPlaythroughTest extends CavePlaythrough {
	/** High above the land. */
	private static final int FLOOR = 260;
	private static final double EYES = 1.62;
	/** So many pictures of a clip on one sheet, or the computer that puts them together has too little memory. */
	private static final int PART = 120;
	private static final String PACK = "other_gremlins";
	/** The cave where the most of them came. */
	private FerriteCavePiece fullest;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"gremlins".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play("42", () -> {
			step("purest iron beside iron", this::photographBeside);
			step("caves with gremlins", this::findCaves);
			step("kinds in ferrite caves", this::countInCaves);
			step("kinds elsewhere", this::countElsewhere);
			step("two hours in a ferrite cave", this::waitInCave);
			step("jocks in ferrite caves", this::countJocks);
			step("data packs with other gremlins", this::changeTags);
			step("one runs through a ferrite cave", this::filmRunning);
			step("one is caught", this::filmCatching);
		});
		finish();
	}

	// What it looks like

	private static Gremlin put(ServerLevel level, GremlinType type, Vec3 pos, float yaw) {
		Gremlin gremlin = spawn(level, Gremlins.TYPES.get(type), pos, yaw);
		gremlin.setPersistenceRequired();
		return gremlin;
	}

	private void photographBeside() {
		goTo(Level.OVERWORLD, 0.5, FLOOR, 0.5);
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 stone");
		Map.of("front", 180.0F, "side", 90.0F, "other-side", 215.0F, "back", 0.0F).forEach((name, yaw) -> {
			server(level -> {
				discardAll(level);
				put(level, GremlinType.IRON, new Vec3(1.05, FLOOR, 2.0), yaw).setNoAi(true);
				put(level, GremlinType.PUREST_IRON, new Vec3(-0.05, FLOOR, 2.0), yaw).setNoAi(true);
			});
			fly(0.5, FLOOR - 0.75, 0.15, 17.0F);
			photograph("purest-iron-gremlin-" + name);
		});
		command("fill -6 " + (FLOOR - 1) + " -6 6 " + (FLOOR + 5) + " 6 quality_of_life:ferrite hollow");
		server(level -> {
			discardAll(level);
			put(level, GremlinType.IRON, new Vec3(1.05, FLOOR, 2.0), 180.0F).setNoAi(true);
			put(level, GremlinType.PUREST_IRON, new Vec3(-0.05, FLOOR, 2.0), 180.0F).setNoAi(true);
		});
		fly(0.5, FLOOR - 0.75, 0.15, 17.0F);
		context.waitTicks(20);
		photograph("purest-iron-gremlin-in-the-dark");
		server(PurestIronGremlinPlaythroughTest::discardAll);
	}

	private static void discardAll(ServerLevel level) {
		List<Entity> all = new ArrayList<>();
		level.getAllEntities().forEach(entity -> {
			if (entity instanceof Gremlin || entity instanceof OreJock) {
				all.add(entity);
			}
		});
		all.forEach(Entity::discard);
	}

	// Where it lives

	/** Who came, and who should have come. */
	private static final class Found {
		private int tries;
		private long time;
		private int count;
		private int lowest = Integer.MAX_VALUE;
		private int highest = Integer.MIN_VALUE;
		private final Map<GremlinType, Integer> kinds = new EnumMap<>(GremlinType.class);
		/** As in any other cave at this height and below this landscape. */
		private final Map<GremlinType, Double> usual = new EnumMap<>(GremlinType.class);
		private final Map<String, Integer> grounds = new TreeMap<>();

		private int of(GremlinType type) {
			return kinds.getOrDefault(type, 0);
		}

		private void add(ServerLevel level, Gremlin gremlin) {
			BlockPos pos = gremlin.blockPosition();
			count++;
			lowest = Math.min(lowest, pos.getY());
			highest = Math.max(highest, pos.getY());
			kinds.merge(gremlin.ore, 1, Integer::sum);
			grounds.merge(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.below()).getBlock()).getPath(), 1, Integer::sum);
			GremlinHome home = GremlinHome.landscape(level, pos);
			double rest = 1.0;

			if (gremlin.ore == GremlinType.PUREST_IRON) {
				return;
			}

			if (home != null) {
				usual.merge(home.favorite, (double) home.share, Double::sum);
				rest -= home.share;
			}

			int all = Stream.of(GremlinType.values()).filter(type -> type.home == GremlinType.Home.CAVES).mapToInt(type -> type.amountAt(pos.getY())).sum();

			for (GremlinType type : GremlinType.values()) {
				if (type.home == GremlinType.Home.CAVES && type.amountAt(pos.getY()) > 0) {
					usual.merge(type, rest * type.amountAt(pos.getY()) / all, Double::sum);
				}
			}
		}

		private void add(Found other) {
			tries += other.tries;
			time += other.time;
			count += other.count;
			lowest = Math.min(lowest, other.lowest);
			highest = Math.max(highest, other.highest);
			other.kinds.forEach((type, amount) -> kinds.merge(type, amount, Integer::sum));
			other.usual.forEach((type, amount) -> usual.merge(type, amount, Double::sum));
			other.grounds.forEach((name, amount) -> grounds.merge(name, amount, Integer::sum));
		}

		@Override
		public String toString() {
			String speed = tries == 0 ? "" : " in %d tries of %d microseconds".formatted(tries, time / tries / 1000);
			return "%d came%s, from %d to %d: %s on %s, purest iron %.1f of 100".formatted(count, speed, lowest, highest, kinds, grounds, count == 0 ? 0.0 : 100.0 * of(GremlinType.PUREST_IRON) / count);
		}
	}

	private boolean isInACave(BlockPos pos) {
		return Stream.concat(caves.stream(), pale.stream()).anyMatch(cave -> cave.isHollow(pos));
	}

	/** The places of a cave where somebody can stand on its own ground. */
	private static List<BlockPos> floors(ServerLevel level, FerriteCavePiece cave) {
		return BlockPos.betweenClosedStream(cave.cave()).filter(pos -> cave.isHollow(pos) && !cave.isHollow(pos.below()) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()) && level.getBlockState(pos.below()).isSolidRender())
				.map(BlockPos::immutable).toList();
	}

	/** Lets one after another appear around such a place, as for a player who stands a little away from it. */
	private void spawnMany(List<BlockPos> places, int tries, Found inside, Found outside) {
		RandomSource random = RandomSource.create(places.size());

		for (int done = 0; done < tries; done += 20) {
			server(level -> {
				for (int i = 0; i < 20; i++) {
					BlockPos center = away(places.get(random.nextInt(places.size())), random);
					long before = System.nanoTime();
					Gremlin gremlin = GremlinSpawner.spawnNear(level, center);
					inside.time += System.nanoTime() - before;
					inside.tries++;

					if (gremlin != null) {
						BlockPos pos = gremlin.blockPosition();
						boolean isInside = isInACave(pos);
						check(!level.canSeeSky(pos) && !gremlin.isInWall(), gremlin.ore + " at a wrong place: " + pos);

						if (gremlin.ore == GremlinType.PUREST_IRON) {
							check(isInside, "One of purest iron outside of all ferrite caves: " + pos);
							check(BlockPos.betweenClosedStream(pos.offset(-3, -3, -3), pos.offset(3, 3, 3)).filter(near -> level.getBlockState(near).is(Ferrite.FERRITE)).count() >= 12, "No ferrite around " + pos);
						}

						(isInside ? inside : outside).add(level, gremlin);
						gremlin.discard();
					}
				}
			});
			context.waitTick();
		}
	}

	private static BlockPos away(BlockPos place, RandomSource random) {
		float angle = random.nextFloat() * Mth.TWO_PI;
		return place.offset(Math.round(Mth.cos(angle) * 28), 0, Math.round(Mth.sin(angle) * 28));
	}

	private List<FerriteCavePiece> some(Predicate<FerriteCavePiece> which, int count) {
		return caves.stream().filter(which).limit(count).toList();
	}

	private void visit(FerriteCavePiece cave) {
		goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
		server(level -> Caves.load(level, cave.cave().inflatedBy(48)));
		context.waitTicks(20);
		server(PurestIronGremlinPlaythroughTest::discardAll);
	}

	private void countInCaves() {
		List<FerriteCavePiece> those = new ArrayList<>();

		for (String size : List.of("small", "middle", "big")) {
			those.addAll(some(cave -> Caves.size(cave).equals(size), 3));
		}

		those.addAll(pale.subList(0, 3));
		Found all = new Found();
		Found around = new Found();
		Found below = new Found();
		int most = -1;

		for (FerriteCavePiece cave : those) {
			visit(cave);
			List<BlockPos> places = onServer(level -> floors(level, cave));
			Found inside = new Found();
			Found outside = new Found();
			spawnMany(places, 900, inside, outside);
			System.out.println("PLAYTHROUGH measured: in a " + Caves.size(cave) + " ferrite cave below " + (pale.contains(cave) ? "pale oaks" : "cherries") + " at " + cave.show().toShortString() + " " + inside + "; in the caves beside it " + outside);
			all.add(inside);
			around.add(outside);

			if (pale.contains(cave)) {
				below.add(inside);
			}

			if (inside.count > most) {
				most = inside.count;
				fullest = cave;
			}
		}

		System.out.println("PLAYTHROUGH measured: in " + those.size() + " ferrite caves " + all + ", usual besides them " + all.usual);
		System.out.println("PLAYTHROUGH measured: in the caves beside them " + around);
		double share = (double) all.of(GremlinType.PUREST_IRON) / all.count;
		check(all.count > 1500 && Math.abs(share - 0.1) < 4.0 * Math.sqrt(0.09 / all.count), "Of purest iron are " + all.of(GremlinType.PUREST_IRON) + " of " + all.count);
		check(around.count > 100 && around.of(GremlinType.PUREST_IRON) == 0, "Beside them came " + around);
		all.usual.forEach((type, count) -> check(Math.abs(all.of(type) - count) < 5.0 * Math.sqrt(count + 1.0), type + " should come about " + count + " times: " + all));
		check(all.of(GremlinType.EMERALD) > 0, "Nobody of emerald below cherry groves");
		check(all.grounds.containsKey("cobblestone") && !around.grounds.containsKey("cobblestone"), "On cobblestone they should live in ferrite caves, and only there");
		System.out.println("PLAYTHROUGH measured: below pale gardens " + below);
		check(below.of(GremlinType.PUREST_IRON) > 0 && below.of(GremlinType.EMERALD) == 0, "Below pale gardens came " + below);
	}

	/** In the caves of the land further away, and on top of the groves. */
	private void countElsewhere() {
		Found below = new Found();
		Found above = new Found();

		for (FerriteCavePiece cave : some(one -> true, 6)) {
			BlockPos show = cave.show();

			for (int y : new int[] {-30, 20}) {
				goTo(Level.OVERWORLD, show.getX() + 130.0, y, show.getZ() - 130.0);
				BlockPos here = onServer(level -> player().blockPosition());
				spawnMany(List.of(here, here.offset(20, 8, 0), here.offset(0, -8, 20)), 100, below, below);
			}

			goTo(Level.OVERWORLD, show.getX(), show.getY() + 10.0, show.getZ());
			server(level -> {
				for (int i = 0; i < 100; i++) {
					Gremlin gremlin = GremlinSpawner.spawnOnTop(level, player().blockPosition(), any -> true);
					above.tries++;

					if (gremlin != null) {
						above.add(level, gremlin);
						gremlin.discard();
					}
				}
			});
		}

		System.out.println("PLAYTHROUGH measured: in other caves " + below);
		System.out.println("PLAYTHROUGH measured: on top of ferrite caves " + above);
		check(below.count > 300 && below.of(GremlinType.PUREST_IRON) == 0 && above.of(GremlinType.PUREST_IRON) == 0, "Outside of ferrite caves came " + below + " and " + above);
	}

	/** What a player gets who stays there, and takes away every gremlin at once. */
	private void waitInCave() {
		FerriteCavePiece cave = fullest;
		visit(cave);
		Map<GremlinType, Integer> came = new EnumMap<>(GremlinType.class);

		for (int i = 0; i < 72; i++) {
			server(level -> {
				for (int j = 0; j < 10; j++) {
					GremlinSpawner.spawnAround(level, cave.room());
					AABB around = new AABB(cave.room()).inflate(100.0);
					level.getEntitiesOfClass(Gremlin.class, around).forEach(gremlin -> {
						if (gremlin.ore != GremlinType.AMETHYST) {
							came.merge(gremlin.ore, 1, Integer::sum);
						}

						gremlin.discard();
					});
					level.getEntitiesOfClass(OreJock.class, around).forEach(Entity::discard);
				}
			});
			context.waitTick();
		}

		int purest = came.getOrDefault(GremlinType.PUREST_IRON, 0);
		System.out.println("PLAYTHROUGH measured: in 120 minutes in a ferrite cave came " + came + ", so at most " + purest * 4.5 / 9.0 / 2.0 + " purest iron ingots an hour");
		check(purest > 3 && purest < 110, purest + " of purest iron came in 120 minutes");

		int[] most = onServer(level -> {
			for (int i = 0; i < 400; i++) {
				GremlinSpawner.spawnNear(level, cave.room());
			}

			List<Gremlin> gremlins = level.getEntitiesOfClass(Gremlin.class, new AABB(cave.room()).inflate(100.0));
			int[] counts = {gremlins.size(), (int) gremlins.stream().filter(gremlin -> gremlin.ore == GremlinType.PUREST_IRON).count()};
			discardAll(level);
			return counts;
		});
		System.out.println("PLAYTHROUGH measured: at most " + most[0] + " at a time in a ferrite cave, " + most[1] + " of them of purest iron");
		check(most[0] == 8, most[0] + " at a time");
	}

	/** They are as they were, also on the ground that only these caves have. */
	private void countJocks() {
		FerriteCavePiece cave = some(one -> Caves.size(one).equals("big"), 1).getFirst();
		visit(cave);
		List<BlockPos> places = onServer(level -> floors(level, cave));
		RandomSource random = RandomSource.create(3L);
		Map<String, Integer> grounds = new TreeMap<>();
		int[] count = {0};

		for (int i = 0; i < 20; i++) {
			server(level -> {
				for (int j = 0; j < 10; j++) {
					OreJock jock = GremlinSpawner.spawnJock(level, away(places.get(random.nextInt(places.size())), random));

					if (jock != null) {
						check(!jock.isInWall() && level.noCollision(jock), "A jock does not fit at " + jock.blockPosition());

						if (isInACave(jock.blockPosition())) {
							count[0]++;
							grounds.merge(BuiltInRegistries.BLOCK.getKey(level.getBlockState(jock.blockPosition().below()).getBlock()).getPath(), 1, Integer::sum);
						}

						jock.discard();
					}
				}
			});
			context.waitTick();
		}

		System.out.println("PLAYTHROUGH measured: of 200 tries for an ore jock " + count[0] + " worked in a ferrite cave, on " + grounds);
		check(count[0] > 5, "Only " + count[0] + " ore jocks in a ferrite cave");
	}

	// Data packs

	private static void write(Path folder, String file, String text) {
		try {
			Path path = folder.resolve(file);
			Files.createDirectories(path.getParent());
			Files.writeString(path, text);
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	/** Puts tags of a data pack into the world. */
	private void usePack(Map<String, String> tags) {
		server(level -> {
			Path pack = level.getServer().getWorldPath(LevelResource.DATAPACK_DIR).resolve(PACK);
			var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
			String version = "[" + format.major() + ", " + format.minor() + "]";
			write(pack, "pack.mcmeta", "{\"pack\": {\"description\": \"Other gremlins\", \"min_format\": " + version + ", \"max_format\": " + version + "}}");

			for (String tag : List.of("block/cave_gremlins_spawn_on", "block/ferrite_cave_gremlins_spawn_on", "worldgen/structure/gremlins_love/ferrite_caves")) {
				Path file = pack.resolve("data/quality_of_life/tags/" + tag + ".json");

				try {
					Files.deleteIfExists(file);
				} catch (IOException problem) {
					throw new UncheckedIOException(problem);
				}

				if (tags.containsKey(tag)) {
					write(pack, "data/quality_of_life/tags/" + tag + ".json", "{\"replace\": true, \"values\": [" + tags.get(tag) + "]}");
				}
			}
		});
		command("reload");
		context.waitTicks(100);
	}

	private void changeTags() {
		FerriteCavePiece cave = some(one -> Caves.size(one).equals("middle"), 1).getFirst();
		visit(cave);
		List<BlockPos> places = onServer(level -> floors(level, cave));
		usePack(Map.of("worldgen/structure/gremlins_love/ferrite_caves", ""));
		Found without = new Found();
		spawnMany(places, 400, without, without);
		usePack(Map.of("block/cave_gremlins_spawn_on", "\"minecraft:gravel\"", "block/ferrite_cave_gremlins_spawn_on", "\"quality_of_life:ferrite\""));
		Found onFerrite = new Found();
		spawnMany(places, 400, onFerrite, onFerrite);
		usePack(Map.of());
		command("datapack disable \"file/" + PACK + "\"");
		context.waitTicks(100);
		Found again = new Found();
		spawnMany(places, 400, again, again);
		System.out.println("PLAYTHROUGH measured: a data pack without a home for them: " + without + "; one that only lets them onto ferrite: " + onFerrite + "; and without the pack: " + again);
		check(without.count > 100 && without.of(GremlinType.PUREST_IRON) == 0, "A data pack can't take their home away: " + without);
		check(onFerrite.count > 100 && onFerrite.of(GremlinType.PUREST_IRON) > 0 && Set.of("ferrite", "gravel").containsAll(onFerrite.grounds.keySet()), "A data pack can't change their ground: " + onFerrite);
		check(again.of(GremlinType.PUREST_IRON) > 0 && again.grounds.size() > 1, "They don't come back: " + again);
	}

	// Films

	/** A part of a cave that one sees well from one place, and where one can walk around. */
	private record Stage(FerriteCavePiece cave, Vec3 eyes, float yaw, List<BlockPos> floor) {
		private double left(BlockPos pos) {
			Vec3 way = Vec3.atBottomCenterOf(pos).subtract(eyes);
			Vec3 ahead = Vec3.directionFromRotation(0.0F, yaw);
			return way.x * ahead.z - way.z * ahead.x;
		}

		private double ahead(BlockPos pos) {
			return Vec3.atBottomCenterOf(pos).subtract(eyes).dot(Vec3.directionFromRotation(0.0F, yaw));
		}

		private BlockPos nearest(double left, double ahead) {
			return floor.stream().min(Comparator.comparingDouble(pos -> Math.hypot(left(pos) - left, ahead(pos) - ahead))).orElseThrow();
		}

		/** How much is right in front of these eyes. */
		private int rocks(ServerLevel level) {
			Vec3 ahead = Vec3.directionFromRotation(0.0F, yaw);
			int rocks = 0;

			for (int i = 1; i <= 4; i++) {
				for (int side = -3; side <= 3; side++) {
					BlockPos pos = BlockPos.containing(eyes.add(ahead.x * i + ahead.z * side, -EYES + 0.1, ahead.z * i - ahead.x * side));
					rocks += level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() ? 0 : 1;
					rocks += level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty() ? 0 : 1;
				}
			}

			return rocks;
		}

		/** Where somebody looks who stands there. */
		private Vec3 ahead() {
			return eyes.add(Vec3.directionFromRotation(14.0F, yaw).scale(6.0));
		}
	}

	private static Stage findStage(ServerLevel level, FerriteCavePiece cave) {
		Stage best = null;
		double most = 0.0;
		List<BlockPos> places = floors(level, cave);

		for (int i = 0; i < places.size(); i += Math.max(1, places.size() / 300)) {
			Vec3 eyes = Vec3.atBottomCenterOf(places.get(i)).add(0.0, EYES, 0.0);
			List<BlockPos> near = places.stream().filter(pos -> pos.distToCenterSqr(eyes) < 100.0 && Math.abs(pos.getY() - eyes.y + EYES) <= 1.1
					&& level.clip(new ClipContext(eyes, Vec3.atBottomCenterOf(pos).add(0.0, 0.4, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceTo(Vec3.atBottomCenterOf(pos).add(0.0, 0.4, 0.0)) < 0.1).toList();

			for (int turn = 0; turn < 24; turn++) {
				Stage stage = new Stage(cave, eyes, turn * 15.0F, near);
				List<BlockPos> floor = connected(near.stream().filter(pos -> stage.ahead(pos) > 1.6 && stage.ahead(pos) < 7.5 && Math.abs(stage.left(pos)) < stage.ahead(pos) * 0.85).toList());
				double flat = floor.stream().filter(pos -> Math.abs(pos.getY() - eyes.y + EYES) < 0.1).count();
				double score = floor.size() + flat - 25.0 * stage.rocks(level);

				if (score > most) {
					most = score;
					best = new Stage(cave, eyes, turn * 15.0F, floor);
				}
			}
		}

		return best;
	}

	/** The largest part on which one can walk from everywhere to everywhere. */
	private static List<BlockPos> connected(List<BlockPos> places) {
		Set<BlockPos> left = new HashSet<>(places);
		List<BlockPos> best = List.of();

		for (BlockPos first : places) {
			if (!left.remove(first)) {
				continue;
			}

			List<BlockPos> part = new ArrayList<>(List.of(first));

			for (int i = 0; i < part.size(); i++) {
				BlockPos pos = part.get(i);

				for (Direction direction : Direction.Plane.HORIZONTAL) {
					for (int y = -1; y <= 1; y++) {
						BlockPos next = pos.relative(direction).above(y);

						if (left.remove(next)) {
							part.add(next);
						}
					}
				}
			}

			best = part.size() > best.size() ? part : best;
		}

		return best;
	}

	/** Goes there and makes it bright, with torches that one sees and some light from above. */
	private Stage setStage(List<FerriteCavePiece> those) {
		Stage best = null;

		for (FerriteCavePiece cave : those) {
			visit(cave);
			Stage found = onServer(level -> findStage(level, cave));
			best = found != null && (best == null || found.floor.size() > best.floor.size()) ? found : best;
		}

		check(best != null && best.floor.size() > 25, "No part of a cave is large enough");
		Stage stage = best;
		System.out.println("PLAYTHROUGH note: " + stage.floor.size() + " places to walk in front of " + stage.eyes + " in the cave at " + stage.cave.show().toShortString());
		visit(stage.cave);
		server(level -> {
			BlockPos eyes = BlockPos.containing(stage.eyes);
			// No torch right in front of the camera.
			Caves.light(level, stage.cave, 7, BlockPos.betweenClosedStream(eyes.offset(-7, -3, -7), eyes.offset(7, 3, 7)).map(BlockPos::immutable).collect(Collectors.toSet()));

			for (BlockPos pos : BlockPos.betweenClosed(eyes.offset(-15, -2, -15), eyes.offset(15, 7, 15))) {
				if (pos.getX() % 3 == 0 && pos.getZ() % 3 == 0 && pos.getY() % 3 == 0 && level.isEmptyBlock(pos) && stage.cave.isHollow(pos)) {
					level.setBlockAndUpdate(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13));
				}
			}

			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().getInventory().clearContent();
			player().teleportTo(stage.eyes.x, stage.eyes.y - EYES, stage.eyes.z);
			player().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
		});
		context.runOnClient(client -> client.options.gamma().set(1.0));
		context.waitTicks(10);
		lookAt(stage.ahead());
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		return stage;
	}

	/** One picture of every other tick, and then the next tick. */
	private void roll(String name, int tick) {
		if (tick % 2 == 0) {
			filmOne(name + "-" + (char) ('a' + tick / 2 / PART), tick / 2 % PART);
		}

		context.waitTick();
	}

	/** To and fro between the others, and then up to the player. */
	private void filmRunning() {
		Stage stage = setStage(Stream.concat(some(one -> Caves.size(one).equals("big"), 4).stream(), some(one -> Caves.size(one).equals("middle"), 4).stream()).toList());
		List<BlockPos> way = List.of(stage.nearest(3.2, 4.2), stage.nearest(-1.8, 2.6), stage.nearest(-3.4, 4.6), stage.nearest(2.0, 2.8), stage.nearest(3.4, 5.0), stage.nearest(-0.8, 3.4), stage.nearest(0.0, 1.9));
		Gremlin runner = onServer(level -> {
			List<BlockPos> taken = new ArrayList<>(way);

			for (GremlinType type : List.of(GremlinType.IRON, GremlinType.COAL, GremlinType.COPPER, GremlinType.EMERALD)) {
				// As far from each other as there is room.
				BlockPos place = stage.floor.stream().filter(pos -> stage.ahead(pos) > 3.0 && stage.ahead(pos) < 6.0).max(Comparator.comparingDouble(pos -> taken.stream().mapToDouble(pos::distSqr).min().orElseThrow())).orElseThrow();
				taken.add(place);
				// They stay there, so that none of them walks in front of the camera.
				put(level, type, Vec3.atBottomCenterOf(place), stage.yaw + 180.0F).removeAllGoals(goal -> goal instanceof RandomStrollGoal);
			}

			Gremlin gremlin = put(level, GremlinType.PUREST_IRON, Vec3.atBottomCenterOf(way.getFirst()), stage.yaw + 180.0F);
			gremlin.removeAllGoals(goal -> true);
			return gremlin;
		});
		context.waitTicks(10);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		int reached = 1;
		int after = 0;
		Vec3 look = onServer(level -> runner.position().add(0.0, 0.5, 0.0));

		for (int tick = 0; tick < 300 && after < 30; tick++) {
			BlockPos target = way.get(Math.min(reached, way.size() - 1));
			boolean isThere = onServer(level -> {
				if (runner.getNavigation().isDone()) {
					runner.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0, 1.6);
				}

				return runner.position().distanceTo(Vec3.atBottomCenterOf(target)) < 0.8;
			});

			if (reached == way.size()) {
				after++;
				server(level -> runner.getLookControl().setLookAt(player()));
			} else if (isThere) {
				reached++;
				server(level -> runner.getNavigation().stop());
			}

			look = look.lerp(onServer(level -> runner.position().add(0.0, 0.5, 0.0)), 0.25);
			lookAt(look);
			roll("purest-iron-gremlin-runs", tick);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		System.out.println("PLAYTHROUGH measured: the gremlin of purest iron reached " + reached + " of " + way.size() + " places in the cave");
		photograph("purest-iron-gremlin-in-its-cave");
		server(PurestIronGremlinPlaythroughTest::discardAll);
		check(reached == way.size(), "It only reached " + reached + " places");
	}

	/** With real keys and clicks: two hits of an iron sword, and it runs away in between. */
	private void filmCatching() {
		List<FerriteCavePiece> those = some(one -> !Caves.size(one).equals("small"), 9);
		// Otherwise the nuggets show new recipes in the corner.
		command("recipe give @a *");

		for (int i = 0; i < those.size(); i += 3) {
			if (isCaught(setStage(those.subList(i, Math.min(those.size(), i + 3))))) {
				return;
			}
		}

		check(false, "It got away every time");
	}

	private boolean isCaught(Stage stage) {
		String name = "purest-iron-gremlin-is-caught";
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		});
		context.runOnClient(client -> client.options.autoJump().set(true));
		// Until the name of the sword is gone.
		context.waitTicks(50);
		clearToasts();
		Gremlin gremlin = onServer(level -> put(level, GremlinType.PUREST_IRON, Vec3.atBottomCenterOf(stage.nearest(0.0, 5.0)), stage.yaw + 180.0F));
		context.waitTicks(5);
		int hits = 0;
		int after = 0;
		int picked = 0;
		Vec3 look = onServer(level -> gremlin.position().add(0.0, 0.45, 0.0));
		Vec3 around = look;
		float health = 12.0F;

		for (int tick = 0; tick < 400 && picked < 50; tick++) {
			boolean isAlive = onServer(level -> gremlin.isAlive());
			after += isAlive ? 0 : 1;

			if (onServer(level -> player().getInventory().countItem(Katanas.PUREST_IRON_NUGGET)) > 0 && picked++ == 0) {
				around = onServer(level -> player().getEyePosition().lerp(furthest(level, player().getEyePosition()), 0.2));
			}

			Vec3 target = onServer(level -> isAlive ? gremlin.position().add(0.0, 0.45, 0.0)
					: level.getEntitiesOfClass(ItemEntity.class, gremlin.getBoundingBox().inflate(4.0)).stream().findFirst().map(Entity::position).orElse(null));
			look = look.lerp(picked > 0 ? around : target == null ? look : target, 0.35);
			lookAt(look);
			double far = target == null ? 0.0 : context.computeOnClient(client -> client.player.position().subtract(target).horizontalDistance());
			context.getInput().releaseKey(options -> options.keyUp);
			context.getInput().releaseKey(options -> options.keyDown);

			// It stays away for a moment, so that one sees what the gremlin dropped.
			if (!isAlive && after < 40 && picked == 0 && far < 2.2) {
				context.getInput().holdKey(options -> options.keyDown);
			}

			if (tick > 12 && picked == 0 && (isAlive ? far > 2.4 : after > 50 && far > 0.3)) {
				context.getInput().holdKey(options -> options.keyUp);
			}

			if (isAlive && context.computeOnClient(client -> client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Gremlin && client.player.getAttackStrengthScale(0.5F) >= 1.0F)) {
				context.getInput().pressKey(options -> options.keyAttack);
			}

			roll(name, tick);
			float now = onServer(level -> gremlin.getHealth());
			hits += now < health ? 1 : 0;
			health = now;
		}

		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyDown);
		context.runOnClient(client -> client.options.autoJump().set(false));
		int nuggets = onServer(level -> player().getInventory().countItem(Katanas.PUREST_IRON_NUGGET));
		System.out.println("PLAYTHROUGH measured: after " + hits + " hits the player has " + nuggets + " purest iron nuggets, and " + onServer(level -> player().totalExperience) + " experience");

		if (nuggets == 0) {
			server(PurestIronGremlinPlaythroughTest::discardAll);
			deleteFilm(name);
			return false;
		}

		photographWithHud("purest-iron-nuggets");
		check(hits == 2 && nuggets >= 3 && nuggets <= 6, hits + " hits gave " + nuggets + " nuggets");
		return true;
	}

	private static void deleteFilm(String name) {
		Path folder = FabricLoader.getInstance().getGameDir().resolve("screenshots");

		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(path -> path.getFileName().toString().startsWith("clip-" + name)).toList()) {
				Files.delete(file);
			}
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}
}
