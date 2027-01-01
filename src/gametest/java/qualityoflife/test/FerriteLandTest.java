package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.ferrite.FerriteCaveStructure;
import qualityoflife.ferrite.LandCheck;

/** Ferrite caves below pale gardens, the ores in them, and what the game itself puts into them, compared with the same land without them. */
public class FerriteLandTest extends CaveFilms {
	private static final String SEED = "7";
	private static final int CAVES = 14;
	private static final List<Item> TREASURES = List.of(Items.COAL, Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD, Items.REDSTONE, Items.LAPIS_LAZULI, Items.DIAMOND, Items.EMERALD);
	/** What the game has put where each cave is. */
	private final Map<FerriteCavePiece, Map<String, Set<BlockPos>>> made = new LinkedHashMap<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite land".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play(SEED, () -> {
			step("caves of " + SEED, this::findCaves);
			step("below pale gardens from above", () -> photographAbove("ferrite-pale", somePale(CaveLook.OPENING, CaveLook.SPIKE, CaveLook.OPENING, CaveLook.SPIKE, CaveLook.HIDDEN)));
			step("the others from above", () -> arriveEverywhere("ferrite-land", Stream.concat(pale.stream(), caves.stream()).toList()));
			step("below pale gardens from inside", () -> photographInside("ferrite-pale", pale.stream().sorted(Comparator.comparingInt(cave -> -cave.cave().getXSpan() * cave.cave().getZSpan())).limit(3).toList()));
			step("blocks below pale gardens", () -> measure("pale gardens", pale));
			step("blocks below cherries", () -> measure("cherries", caves));
			step("blocks with mineshafts", () -> measure("the ground with mineshafts in it", withMineshafts()));
			step("somebody finds an ore", this::filmOre);
			step("what the game puts into them", this::photographMade);
		});
		WithoutCaves.isOn = true;

		try {
			play(SEED, () -> step("the same land without them", this::compare));
		} finally {
			WithoutCaves.isOn = false;
		}

		finish();
	}

	private List<FerriteCavePiece> somePale(CaveLook... looks) {
		List<FerriteCavePiece> some = new ArrayList<>();
		Stream.of(looks).forEach(look -> pale.stream().filter(cave -> cave.look() == look && !some.contains(cave)).findFirst().ifPresent(some::add));
		return some;
	}

	/** They are rare, so it may have to look further away. */
	private List<FerriteCavePiece> withMineshafts() {
		List<FerriteCavePiece> some = new ArrayList<>();

		for (int square = 0; square < 25 && some.size() < (square < 9 ? 2 : 1); square++) {
			int x = (square * 7 % 25 / 5 - 2) * 2 * RADIUS;
			int z = (square * 7 % 25 % 5 - 2) * 2 * RADIUS;
			some.addAll(onServer(level -> {
				Structures.World world = Caves.world(level);
				return Caves.in(world, x, z, RADIUS).stream().map(FerriteCavePiece::of).filter(cave -> Caves.meetsMineshaft(world, cave)).limit(2).toList();
			}));
		}

		check(!some.isEmpty(), "No cave with a mineshaft");
		return some;
	}

	private void measure(String where, List<FerriteCavePiece> there) {
		Set<String> problems = new HashSet<>();
		Map<String, Integer> sums = new TreeMap<>();
		int joined = 0;
		List<FerriteCavePiece> some = there.stream().limit(CAVES).toList();

		for (FerriteCavePiece cave : some) {
			Caves.Report report = onServer(level -> Caves.report(level, cave));
			System.out.println("PLAYTHROUGH measured: " + report);
			problems.addAll(report.problems());
			report.counts().forEach((name, count) -> sums.merge(name, count, Integer::sum));
			joined += report.isJoined() ? 1 : 0;
			made.put(cave, onServer(level -> Caves.made(level, cave)));
			context.waitTicks(2);
		}

		System.out.println("PLAYTHROUGH measured: below " + where + " " + joined + " of " + some.size() + " caves are joined to others; of 1000 blocks that one sees " + 1000 * sums.get("seen ores") / sums.get("wall")
				+ " are ores, and in the other caves there " + 1000 * sums.getOrDefault("other ores", 0) / sums.getOrDefault("other wall", 1) + "; in all of them " + sums);
		check(problems.isEmpty(), problems.toString());
		check(sums.get("seen ores") > 5 * some.size(), "Too few ores");
	}

	// An ore

	/** @param way to where somebody stands who can reach it */
	private record Find(List<BlockPos> way, BlockPos ore, Direction side, List<BlockPos> vein) {
	}

	/** At the height of the eyes, with others beside it, and not right where one starts. */
	private static Find findOre(ServerLevel level, FerriteCavePiece cave) {
		Caves.load(level, cave.cave().inflatedBy(20));
		Map<BlockPos, BlockPos> before = Caves.walk(level, cave.room(), cave.cave(), 1);
		Find best = null;

		for (BlockPos feet : before.keySet()) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos front = feet.relative(side);
				BlockPos ore = front.relative(side).above();

				if (!Caves.isPatchOre(level, ore) || !level.getBlockState(front).isAir() || !level.getBlockState(front.above()).isAir() || !level.getFluidState(feet).isEmpty()) {
					continue;
				}

				Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0.0, EYES, 0.0);
				List<BlockPos> vein = BlockPos.betweenClosedStream(ore.offset(-2, -2, -2), ore.offset(2, 2, 2)).map(BlockPos::immutable).filter(pos -> level.getBlockState(pos).is(ConventionalBlockTags.ORES)
						&& level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getBlockPos().equals(pos)
						&& Vec3.atCenterOf(pos).distanceTo(eyes) < 4.2).sorted(Comparator.comparingDouble(pos -> pos.distSqr(ore))).toList();
				List<BlockPos> way = Caves.way(before, feet);

				if (way.size() > 16 && (best == null || vein.size() > best.vein.size())) {
					best = new Find(way.subList(Math.max(0, way.size() - 26), way.size()), ore, side, vein);
				}
			}
		}

		return best;
	}

	private void filmOre() {
		FerriteCavePiece there = null;
		Find found = null;

		for (FerriteCavePiece cave : caves.stream().filter(one -> !seen.contains(one) && !Caves.size(one).equals("small")).limit(8).toList()) {
			Find one = onServer(level -> findOre(level, cave));

			if (one != null && (found == null || one.vein.size() > found.vein.size())) {
				there = cave;
				found = one;
			}
		}

		check(found != null && found.vein.size() > 1, "No ore that one can reach");
		FerriteCavePiece cave = there;
		Find ore = found;
		BlockPos feet = ore.way.getLast();
		seen.add(cave);
		goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
		server(level -> {
			Caves.light(level, cave, 5, Set.copyOf(ore.way));
			Direction.Plane.HORIZONTAL.stream().map(feet::relative).filter(pos -> level.getBlockState(pos).isAir() && Blocks.TORCH.defaultBlockState().canSurvive(level, pos) && !ore.way.contains(pos))
					.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.TORCH.defaultBlockState()));
		});
		hold(new ItemStack(Items.IRON_PICKAXE), GameType.CREATIVE);
		glide(Vec3.atBottomCenterOf(ore.way.getFirst()), Vec3.atBottomCenterOf(ore.way.get(5)).add(0.0, 1.2, 0.0));
		context.waitTicks(30);
		world.getConnection().waitForChunksRender();
		this.frame = 0;
		filmWay("ferrite-ore", ore.way, 3);
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
		});
		String kind = onServer(level -> level.getBlockState(ore.ore).getBlock().getName().getString());
		lookAt(Vec3.atCenterOf(ore.ore).relative(ore.side, -0.5));
		context.waitTicks(5);
		photographWithHud("ferrite-ore-in-the-wall");

		for (BlockPos pos : ore.vein.subList(0, Math.min(3, ore.vein.size()))) {
			lookAt(Vec3.atCenterOf(pos));
			context.getInput().holdKey(options -> options.keyAttack);

			for (int tick = 0; tick < 60 && onServer(level -> level.getBlockState(pos).is(ConventionalBlockTags.ORES)); tick++) {
				roll("ferrite-ore", 2);
			}

			context.getInput().releaseKey(options -> options.keyAttack);
		}

		context.getInput().holdKey(options -> options.keyUp);

		for (int tick = 0; tick < 30; tick++) {
			roll("ferrite-ore", 2);
		}

		context.getInput().releaseKey(options -> options.keyUp);
		int mined = onServer(level -> TREASURES.stream().mapToInt(item -> player().getInventory().countItem(item)).sum());
		System.out.println("PLAYTHROUGH measured: " + kind + " in the " + Caves.size(cave) + " cave at " + cave.show().toShortString() + ", of which one sees " + ore.vein.size() + " at once, and the player took " + mined);
		check(mined > 0, "The player has nothing");
	}

	// What the game makes

	/** From where one sees many of these blocks at once. */
	private static Vec3[] viewOf(ServerLevel level, FerriteCavePiece cave, Set<BlockPos> things) {
		Vec3[] best = null;
		int most = 2;
		List<BlockPos> places = Caves.walk(level, cave.room(), cave.cave().inflatedBy(3), 3).keySet().stream().filter(pos -> things.stream().anyMatch(thing -> thing.closerThan(pos, 9.0)))
				.sorted(Comparator.comparingInt(pos -> pos.hashCode() * 31)).limit(300).toList();

		for (BlockPos place : places) {
			Vec3 eyes = Vec3.atBottomCenterOf(place).add(0.0, EYES, 0.0);
			List<Vec3> visible = things.stream().filter(thing -> thing.closerThan(place, 13.0) && !thing.closerThan(place, 3.0)).limit(80)
					.filter(thing -> level.clip(new ClipContext(eyes, Vec3.atCenterOf(thing), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getBlockPos().equals(thing)).map(Vec3::atCenterOf).toList();

			for (Vec3 middle : visible) {
				int here = (int) visible.stream().filter(one -> one.subtract(eyes).normalize().dot(middle.subtract(eyes).normalize()) > 0.85).count();

				if (here > most) {
					most = here;
					best = new Vec3[] {eyes, middle};
				}
			}
		}

		return best;
	}

	private void photographMade() {
		for (String kind : List.of("spawner", "geode", "mineshaft", "dripstone", "lush cave")) {
			int pictures = 0;

			for (Map.Entry<FerriteCavePiece, Map<String, Set<BlockPos>>> entry : made.entrySet()) {
				FerriteCavePiece cave = entry.getKey();
				Set<BlockPos> things = new HashSet<>(entry.getValue().getOrDefault(kind, Set.of()));

				if (things.isEmpty() || pictures == 2) {
					continue;
				}

				goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);

				if (kind.equals("spawner")) {
					// The room around it is easier to see than the spawner.
					things.addAll(onServer(level -> entry.getValue().get(kind).stream().flatMap(spawner -> BlockPos.betweenClosedStream(spawner.offset(-5, -1, -5), spawner.offset(5, 3, 5)).map(BlockPos::immutable))
							.filter(pos -> Caves.isCobble(level.getBlockState(pos))).toList()));
				}

				Vec3[] view = onServer(level -> viewOf(level, cave, things));

				if (view == null) {
					System.out.println("PLAYTHROUGH note: no view of a " + kind + " from the cave at " + cave.show().toShortString());
					continue;
				}

				server(level -> {
					Caves.light(level, cave, 6, Set.of());
					player().teleportTo(view[0].x, view[0].y - EYES, view[0].z);
				});
				context.waitTicks(20);
				lookAt(view[1]);
				world.getConnection().waitForChunksRender();
				photograph("ferrite-with-" + kind.replace(' ', '-') + "-" + ++pictures);
			}
		}
	}

	private void compare() {
		for (Map.Entry<FerriteCavePiece, Map<String, Set<BlockPos>>> entry : made.entrySet()) {
			FerriteCavePiece cave = entry.getKey();
			Map<String, Set<BlockPos>> before = onServer(level -> Caves.made(level, cave));
			Map<String, String> both = new TreeMap<>();
			Stream.concat(before.keySet().stream(), entry.getValue().keySet().stream()).forEach(kind -> {
				Set<BlockPos> without = before.getOrDefault(kind, Set.of());
				Set<BlockPos> with = entry.getValue().getOrDefault(kind, Set.of());
				both.put(kind, without.size() + " without, " + with.size() + " with, " + with.stream().filter(without::contains).count() + " in the same place, " + without.stream().filter(pos -> !with.contains(pos) && cave.isHollow(pos)).count() + " gone in its air");
			});
			System.out.println("PLAYTHROUGH measured: the land of the " + Caves.size(cave) + " cave at " + cave.show().toShortString() + ": " + both);
			System.out.println("PLAYTHROUGH measured: what the " + Caves.size(cave) + " cave at " + cave.show().toShortString() + " knows of it: " + onServer(level ->
					LandCheck.of(level, (FerriteCaveStructure) level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Ferrite.CAVE).value(), cave.cave().inflatedBy(24))));
			context.waitTicks(2);
		}

		check(onServer(level -> Caves.in(Caves.world(level), 0, 0, 120)).isEmpty(), "There are caves");
	}
}
