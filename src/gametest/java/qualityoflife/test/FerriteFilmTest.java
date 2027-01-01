package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.katana.Katanas;

/** Films what somebody sees who finds a ferrite cave, goes through it and takes the iron home. */
public class FerriteFilmTest extends CavePlaythrough {
	/** So many pictures of a clip on one sheet, or the computer that puts them together has too little memory. */
	private static final int PART = 120;
	private static final double SPEED = 0.216;
	private static final double EYES = 1.62;
	private int frame;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play("42", () -> {
			step("caves to film", this::findCaves);
			step("a spike, and down beside it", this::filmSpike);
			step("through a big cave", this::filmWalk);
			step("an opening", this::filmOpening);
			step("iron", this::filmIron);
		});
		finish();
	}

	/** One picture of this tick, if it is its turn, and then the next tick. */
	private void roll(String name, int every) {
		if (this.frame % every == 0) {
			int number = this.frame / every;
			filmOne(name + "-" + (char) ('a' + number / PART), number % PART);
		}

		this.frame++;
		context.waitTick();
	}

	/** Without stopping, as if somebody was walking there. */
	private void glide(Vec3 feet, Vec3 target) {
		context.runOnClient(client -> {
			client.player.getAbilities().flying = true;
			client.player.setDeltaMovement(Vec3.ZERO);
			client.player.setPos(feet);
		});
		lookAt(target);
	}

	private void hold(ItemStack stack, GameType mode) {
		server(level -> {
			player().setGameMode(mode);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().setItemInHand(InteractionHand.MAIN_HAND, stack);
		});
		context.waitTicks(3);
		clearToasts();
	}

	/** Goes along a way with soft corners and looks ahead. */
	private void filmWay(String name, List<BlockPos> way, int every) {
		filmWay(name, way.stream().map(Vec3::atBottomCenterOf).toList(), null, every);
	}

	/** @param target what the eyes stay at, or null to look ahead */
	private void filmWay(String name, List<Vec3> points, Vec3 target, int every) {
		double length = points.size() - 1;
		List<Vec3> steps = new ArrayList<>();

		for (double at = 0.0; at < length; at += SPEED) {
			double here = at;
			steps.add(context.computeOnClient(client -> fit(client, points, here)));
		}

		Vec3 eyes = null;

		for (int i = 0; i < steps.size(); i++) {
			Vec3 ahead = smooth(points, Math.min(length, i * SPEED + 6.0), 3.0).add(0.0, 1.2, 0.0);
			eyes = eyes == null ? ahead : eyes.lerp(ahead, 0.12);
			glide(steps.get(i), target == null ? eyes : target);
			roll(name, every);
		}
	}

	/** As soft as it can be without going through the corner of a wall. */
	private static Vec3 fit(Minecraft client, List<Vec3> points, double at) {
		for (double around : new double[] {1.6, 1.0, 0.7, 0.5, 0.35}) {
			for (double up = 0.0; up <= 0.8; up += 0.1) {
				Vec3 feet = smooth(points, at, around).add(0.0, up, 0.0);

				if (client.level.noCollision(new AABB(feet.x - 0.3, feet.y, feet.z - 0.3, feet.x + 0.3, feet.y + 1.8, feet.z + 0.3))) {
					return feet;
				}
			}
		}

		return points.get((int) Math.round(at));
	}

	private static Vec3 smooth(List<Vec3> points, double at, double around) {
		Vec3 sum = Vec3.ZERO;
		double weights = 0.0;

		for (int i = Math.max(0, (int) (at - 3.0 * around)); i <= Math.min(points.size() - 1, at + 3.0 * around + 1.0); i++) {
			double weight = Math.exp(-(i - at) * (i - at) / (2.0 * around * around));
			sum = sum.add(points.get(i).scale(weight));
			weights += weight;
		}

		return sum.scale(1.0 / weights);
	}

	// The spike

	/**
	 * @param side where one digs, and where one comes from
	 * @param good how well one sees the spike on the whole way
	 */
	private record Scene(FerriteCavePiece cave, Direction side, List<Vec3> way, int good) {
	}

	/** The way towards it on which one sees it best: without plants in front of it and without a hill behind it. */
	private static Scene findScene(ServerLevel level, FerriteCavePiece cave) {
		Scene best = null;
		Vec3 top = Vec3.atCenterOf(cave.show()).add(0.0, 0.7, 0.0);

		for (int turn = 0; turn < 48; turn++) {
			Vec3 direction = Vec3.directionFromRotation(0.0F, turn * 7.5F);
			List<Vec3> way = new ArrayList<>();
			int good = 0;

			for (int far = 3; far <= 16; far++) {
				Vec3 column = Vec3.atBottomCenterOf(cave.show()).add(direction.scale(far));
				BlockPos pos = BlockPos.containing(column);
				int y = ground(level, pos);
				Vec3 feet = new Vec3(column.x, y, column.z);
				Vec3 eyes = feet.add(0.0, EYES, 0.0);

				if (!level.getBlockState(pos.atY(y - 1)).is(BlockTags.SUBSTRATE_OVERWORLD) || !way.isEmpty() && Math.abs(way.getLast().y - y) > 1.0 || !reaches(level, eyes, top, ClipContext.Block.COLLIDER)) {
					break;
				}

				Vec3 ahead = top.subtract(eyes).normalize();
				Vec3 behind = top.add(ahead.scale(10.0));
				way.add(feet);
				good += reaches(level, eyes, top, ClipContext.Block.OUTLINE) ? 2 : 0;
				good += reaches(level, top.add(ahead.scale(1.5)), behind, ClipContext.Block.COLLIDER) ? 1 : 0;
			}

			// Right beside a trunk one takes it for a part of the tree.
			if (BlockPos.betweenClosedStream(new BoundingBox(cave.show()).inflatedBy(4)).anyMatch(pos -> level.getBlockState(pos).is(BlockTags.LOGS))) {
				good /= 2;
			}

			if (best == null || good > best.good) {
				best = new Scene(cave, Direction.getApproximateNearest(direction), way.reversed(), good);
			}
		}

		return best;
	}

	/** Above the grass, also below a tree. */
	private static int ground(ServerLevel level, BlockPos pos) {
		int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ());

		while (level.getBlockState(pos.atY(y - 1)).is(BlockTags.LEAVES) || level.getBlockState(pos.atY(y - 1)).is(BlockTags.LOGS) || level.getBlockState(pos.atY(y - 1)).isAir()) {
			y--;
		}

		return y;
	}

	private static boolean reaches(ServerLevel level, Vec3 eyes, Vec3 target, ClipContext.Block what) {
		return level.clip(new ClipContext(eyes, target, what, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceTo(target) <= 1.3;
	}

	private void filmSpike() {
		Scene scene = null;

		for (FerriteCavePiece cave : caves) {
			if (cave.look() == CaveLook.SPIKE && (scene == null || scene.good < 40)) {
				goTo(Level.OVERWORLD, cave.show().getX(), cave.show().getY() + 20, cave.show().getZ());
				Scene found = onServer(level -> findScene(level, cave));
				System.out.println("PLAYTHROUGH note: the spike at " + cave.show().toShortString() + " is seen well: " + found.good + " of 42");
				scene = scene == null || found.good > scene.good ? found : scene;
			}
		}

		check(scene != null && scene.good > 15, "No spike that one can see from far away");
		FerriteCavePiece cave = scene.cave;
		List<Vec3> way = scene.way;
		seen.add(cave);
		Vec3 show = Vec3.atCenterOf(cave.show());
		ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
		server(level -> pickaxe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 3));
		hold(pickaxe, GameType.CREATIVE);
		goTo(Level.OVERWORLD, way.getFirst().x, way.getFirst().y, way.getFirst().z);
		server(level -> player().setGameMode(GameType.CREATIVE));
		glide(way.getFirst(), show);
		context.waitTicks(20);
		photograph("ferrite-spike-far");
		this.frame = 0;
		filmWay("ferrite-spike", way, show, 2);

		photograph("ferrite-spike-near");
		// Right down beside it, through everything that is in the way.
		BlockPos dig = cave.show().relative(scene.side);
		Vec3 edge = new Vec3(-0.2 * scene.side.getStepX(), 0.9, -0.2 * scene.side.getStepZ());
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(dig.getX() + 0.5, ground(level, dig), dig.getZ() + 0.5);
		});
		context.waitTicks(5);
		int top = onServer(level -> player().getBlockY());
		this.frame = 0;
		context.getInput().holdKey(options -> options.keyAttack);

		for (int tick = 0; tick < 900 && !onServer(level -> cave.isHollow(player().blockPosition()) && player().onGround()); tick++) {
			lookAt(Vec3.atBottomCenterOf(dig.atY(onServer(level -> player().getBlockY()) - 1)).add(edge));
			roll("ferrite-down", 3);
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		BlockPos feet = onServer(level -> player().blockPosition());
		System.out.println("PLAYTHROUGH measured: beside the spike at " + cave.show().toShortString() + " one comes into the cave after " + (top - feet.getY()) + " blocks");
		check(cave.isHollow(feet), "The player came to " + feet);
		server(level -> Caves.light(level, cave, 7, Set.of(feet)));
		context.waitTicks(20);
		lookAt(onServer(level -> furthest(level, Vec3.atBottomCenterOf(feet).add(0.0, EYES, 0.0))));
		photograph("ferrite-below-the-spike");
	}

	/** Where one sees the most from here. */
	private static Vec3 furthest(ServerLevel level, Vec3 eyes) {
		return IntStream.range(0, 24).mapToObj(turn -> eyes.add(Vec3.directionFromRotation(0.0F, turn * 15.0F).scale(24.0)))
				.max(Comparator.comparingDouble(target -> level.clip(new ClipContext(eyes, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceToSqr(eyes))).orElseThrow();
	}

	// Through a cave

	/** From its biggest room to a cave of the land, and a bit on in there. */
	private static List<BlockPos> wayOut(ServerLevel level, FerriteCavePiece cave) {
		Caves.load(level, cave.cave().inflatedBy(36));
		Map<BlockPos, BlockPos> before = Caves.walk(level, cave.room(), cave.cave().inflatedBy(20), 1);
		Map<BlockPos, Integer> elsewhere = new HashMap<>();

		for (Map.Entry<BlockPos, BlockPos> step : before.entrySet()) {
			int there = elsewhere.getOrDefault(step.getValue(), 0) + (Caves.isElsewhere(level, cave, step.getKey()) ? 1 : 0);
			elsewhere.put(step.getKey(), there);

			if (there >= 28) {
				return Caves.way(before, step.getKey());
			}
		}

		return List.of();
	}

	private void filmWalk() {
		FerriteCavePiece best = null;
		List<BlockPos> way = List.of();

		for (FerriteCavePiece cave : caves.stream().filter(one -> !seen.contains(one) && !Caves.size(one).equals("small")).limit(6).toList()) {
			List<BlockPos> found = onServer(level -> wayOut(level, cave));

			if (found.size() > way.size() && found.size() < 170) {
				way = found;
				best = cave;
			}
		}

		check(way.size() > 50, "No way that is long enough");
		seen.add(best);
		FerriteCavePiece cave = best;
		List<BlockPos> steps = way;
		goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
		server(level -> Caves.light(level, cave, 8, Set.copyOf(steps)));
		hold(new ItemStack(Items.TORCH, 32), GameType.CREATIVE);
		System.out.println("PLAYTHROUGH measured: the way through the " + Caves.size(cave) + " cave at " + cave.show().toShortString() + " has " + steps.size() + " blocks, of which " + steps.stream().filter(cave::isHollow).count() + " are in it");
		glide(Vec3.atBottomCenterOf(steps.getFirst()), Vec3.atBottomCenterOf(steps.get(5)).add(0.0, 1.2, 0.0));
		context.waitTicks(30);
		world.getConnection().waitForChunksRender();
		this.frame = 0;
		filmWay("ferrite-walk", steps, 3);
	}

	/** From the grass into the first room, and a look back. */
	private void filmOpening() {
		for (FerriteCavePiece cave : caves.stream().filter(one -> one.look() == CaveLook.OPENING && !seen.contains(one)).toList()) {
			teleport(cave);
			List<BlockPos> steps = onServer(level -> {
				Map<BlockPos, BlockPos> before = Caves.walk(level, cave.room(), cave.cave().inflatedBy(20), 3);
				BlockPos feet = player().blockPosition();
				return before.containsKey(feet) ? Caves.way(before, feet).reversed() : List.of();
			});

			if (steps.size() < 14) {
				System.out.println("PLAYTHROUGH note: no way from the grass into the cave at " + cave.show().toShortString());
				continue;
			}

			seen.add(cave);
			photograph("ferrite-opening-outside");
			server(level -> Caves.light(level, cave, 8, Set.copyOf(steps)));
			hold(new ItemStack(Items.TORCH, 32), GameType.CREATIVE);
			context.waitTicks(10);
			this.frame = 0;
			filmWay("ferrite-opening", steps, 3);
			int inside = Math.min(steps.size() - 2, (int) steps.stream().filter(pos -> !cave.isHollow(pos)).count() + 9);
			glide(Vec3.atBottomCenterOf(steps.get(inside)), Vec3.atBottomCenterOf(steps.get(Math.max(0, inside - 7))).add(0.0, 2.2, 0.0));
			context.waitTicks(10);
			photograph("ferrite-opening-inside");
			return;
		}

		check(false, "No opening that one can walk into");
	}

	// The iron

	/** @param feet where somebody stands who can reach it */
	private record Ore(BlockPos pos, BlockPos feet, Direction side) {
	}

	/** At the height of the eyes, where a torch fits below it and where the item falls to the player. */
	private static Ore findOre(ServerLevel level, FerriteCavePiece cave) {
		Caves.load(level, cave.cave().inflatedBy(20));

		for (BlockPos feet : Caves.walk(level, cave.room(), cave.cave(), 1).keySet()) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos front = feet.relative(side);
				BlockPos pos = front.relative(side).above();

				if (level.getBlockState(pos).is(Ferrite.IRON_FERRITE) && level.getBlockState(front).isAir() && level.getBlockState(front.above()).isAir() && level.getFluidState(feet).isEmpty()
						&& Blocks.TORCH.defaultBlockState().canSurvive(level, front) && level.getBlockState(pos.relative(side)).isSolidRender()) {
					return new Ore(pos.immutable(), feet, side);
				}
			}
		}

		return null;
	}

	private void filmIron() {
		FerriteCavePiece there = null;
		Ore found = null;

		for (FerriteCavePiece one : caves.stream().filter(one -> !seen.contains(one) && !Caves.size(one).equals("big")).limit(8).toList()) {
			if (found == null) {
				there = one;
				found = onServer(level -> findOre(level, one));
			}
		}

		check(found != null, "No iron ferrite that one can reach");
		FerriteCavePiece cave = there;
		Ore ore = found;
		seen.add(cave);
		goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
		server(level -> {
			Caves.light(level, cave, 6, Set.of(ore.feet, ore.feet.relative(ore.side)));
			level.setBlockAndUpdate(ore.feet, Blocks.TORCH.defaultBlockState());
			level.setBlockAndUpdate(ore.feet.relative(ore.side), Blocks.TORCH.defaultBlockState());
			player().teleportTo(ore.feet.getX() + 0.5, ore.feet.getY(), ore.feet.getZ() + 0.5);
		});
		hold(new ItemStack(Items.IRON_PICKAXE), GameType.SURVIVAL);
		Vec3 front = Vec3.atCenterOf(ore.pos).relative(ore.side, -0.5);
		lookAt(front);
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		photographWithHud("ferrite-iron-in-the-wall");
		this.frame = 0;
		context.getInput().holdKey(options -> options.keyAttack);

		for (int tick = 0; tick < 60 && onServer(level -> level.getBlockState(ore.pos).is(Ferrite.IRON_FERRITE)); tick++) {
			roll("ferrite-iron", 1);
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		context.getInput().holdKey(options -> options.keyUp);

		for (int tick = 0; tick < 40; tick++) {
			roll("ferrite-iron", 1);
		}

		context.getInput().releaseKey(options -> options.keyUp);
		int mined = onServer(level -> player().getInventory().countItem(Ferrite.IRON_FERRITE.asItem()));
		check(mined == 1, "The player has " + mined + " iron ferrite after " + this.frame + " ticks");

		BlockPos furnace = ore.feet.relative(ore.side.getOpposite()).above();
		server(level -> {
			player().teleportTo(ore.feet.getX() + 0.5, ore.feet.getY(), ore.feet.getZ() + 0.5);
			level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, ore.side));
			AbstractFurnaceBlockEntity oven = (AbstractFurnaceBlockEntity) level.getBlockEntity(furnace);
			oven.setItem(0, new ItemStack(Ferrite.IRON_FERRITE, 2));
			oven.setItem(1, new ItemStack(Items.COAL, 2));
		});
		context.waitTicks(3);
		lookAt(Vec3.atCenterOf(furnace).relative(ore.side, 0.5));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		context.getInput().setCursorPos(5.0, 5.0);
		this.frame = 0;

		for (int tick = 0; tick < 206; tick++) {
			roll("ferrite-smelting", 5);
		}

		photographWithHud("ferrite-ingots");
		ItemStack made = onServer(level -> ((AbstractFurnaceBlockEntity) level.getBlockEntity(furnace)).getItem(2).copy());
		check(made.is(Katanas.PUREST_IRON_INGOT) && made.getCount() == 1, "The furnace made " + made);
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}
}
