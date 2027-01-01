package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.building.TeleportCommand;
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
			step("the blocks", this::photographBlocks);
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
			player().setItemInHand(InteractionHand.MAIN_HAND, stack);
		});
		context.waitTicks(3);
		clearToasts();
	}

	/** Goes along a way with soft corners and looks ahead. */
	private void filmWay(String name, List<BlockPos> way, int every) {
		List<Vec3> points = way.stream().map(Vec3::atBottomCenterOf).toList();
		double length = points.size() - 1;
		Vec3 eyes = null;

		for (double at = 0.0; at < length; at += SPEED) {
			Vec3 feet = smooth(points, at, 1.6);
			Vec3 ahead = smooth(points, Math.min(length, at + 6.0), 3.0).add(0.0, 1.2, 0.0);
			eyes = eyes == null ? ahead : eyes.lerp(ahead, 0.12);
			glide(feet, eyes);
			roll(name, every);
		}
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

	/** @param from where one starts to walk towards it */
	private record Scene(FerriteCavePiece cave, Direction side, List<Vec3> way) {
	}

	/** Where nothing stands between the eyes and the spike, all the way from 18 blocks away. */
	private static Scene findScene(ServerLevel level, FerriteCavePiece cave) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (int aside = -3; aside <= 3; aside++) {
				List<Vec3> way = new ArrayList<>();
				Vec3 top = Vec3.atCenterOf(cave.show()).add(0.0, 0.7, 0.0);

				for (int far = 18; far >= 1; far--) {
					BlockPos column = cave.show().relative(side, far).relative(side.getClockWise(), Math.round(aside * (far - 1) / 6.0F));
					int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, column.getX(), column.getZ());
					Vec3 feet = new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5);

					if (!way.isEmpty() && Math.abs(way.getLast().y - y) > 1.0 || level.getBlockState(column.atY(y - 1)).is(BlockTags.LOGS) || far > 2 && !TeleportCommand.isOpen(level, feet.add(0.0, EYES, 0.0), top)) {
						break;
					}

					way.add(feet);
				}

				if (way.size() == 18) {
					return new Scene(cave, side, way);
				}
			}
		}

		return null;
	}

	private void filmSpike() {
		Scene scene = null;

		for (FerriteCavePiece cave : caves) {
			if (scene == null && cave.look() == CaveLook.SPIKE) {
				goTo(Level.OVERWORLD, cave.show().getX(), cave.show().getY() + 20, cave.show().getZ());
				scene = onServer(level -> findScene(level, cave));
			}
		}

		check(scene != null, "No spike that one can see from far away");
		FerriteCavePiece cave = scene.cave;
		List<Vec3> way = scene.way;
		seen.add(cave);
		Vec3 show = Vec3.atCenterOf(cave.show());
		ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
		server(level -> pickaxe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 3));
		hold(pickaxe, GameType.CREATIVE);
		glide(way.getFirst(), show);
		context.waitTicks(20);
		photograph("ferrite-spike-far");
		this.frame = 0;

		for (double at = 0.0; at < way.size() - 1.0; at += SPEED) {
			glide(smooth(way, at, 0.9), show);
			roll("ferrite-spike", 2);
		}

		photograph("ferrite-spike-near");
		// Right down beside it, through everything that is in the way.
		BlockPos dig = cave.show().relative(scene.side);
		Vec3 edge = new Vec3(-0.2 * scene.side.getStepX(), 0.9, -0.2 * scene.side.getStepZ());
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(dig.getX() + 0.5, level.getHeight(Heightmap.Types.OCEAN_FLOOR, dig.getX(), dig.getZ()), dig.getZ() + 0.5);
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

	private static Ore findOre(ServerLevel level, FerriteCavePiece cave) {
		for (BlockPos feet : Caves.walk(level, cave.room(), cave.cave(), 1).keySet()) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				for (int far = 2; far <= 3; far++) {
					for (int up = 0; up <= 2; up++) {
						BlockPos pos = feet.relative(side, far).above(up);

						if (level.getBlockState(pos).is(Ferrite.IRON_FERRITE) && level.getBlockState(feet.relative(side)).isAir() && level.getFluidState(feet).isEmpty()
								&& TeleportCommand.isOpen(level, Vec3.atBottomCenterOf(feet).add(0.0, EYES, 0.0), Vec3.atCenterOf(pos).relative(side, -0.52))) {
							return new Ore(pos.immutable(), feet, side);
						}
					}
				}
			}
		}

		return null;
	}

	private void filmIron() {
		FerriteCavePiece cave = caves.stream().filter(one -> !seen.contains(one) && Caves.size(one).equals("middle")).findFirst().orElse(caves.getFirst());
		seen.add(cave);
		goTo(Level.OVERWORLD, cave.room().getX() + 0.5, cave.room().getY(), cave.room().getZ() + 0.5);
		Ore ore = onServer(level -> {
			Caves.load(level, cave.cave().inflatedBy(20));
			return findOre(level, cave);
		});
		check(ore != null, "No iron ferrite that one can reach");
		server(level -> {
			Caves.light(level, cave, 6, Set.of(ore.feet, ore.feet.relative(ore.side)));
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

		for (int tick = 0; tick < 25; tick++) {
			roll("ferrite-iron", 1);
		}

		context.getInput().releaseKey(options -> options.keyUp);
		int mined = onServer(level -> player().getInventory().countItem(Ferrite.IRON_FERRITE.asItem()));
		boolean isLying = onServer(level -> level.getBlockState(ore.pos).isAir());
		check(isLying, "The ore is still there");
		System.out.println("PLAYTHROUGH measured: the player has " + mined + " iron ferrite after " + this.frame + " ticks");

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

	/** In the hand, in the inventory and in the grass. */
	private void photographBlocks() {
		FerriteCavePiece cave = caves.stream().filter(one -> one.look() != CaveLook.OPENING).findFirst().orElseThrow();
		teleport(cave);
		List<Block> blocks = List.of(Ferrite.FERRITE, Ferrite.IRON_FERRITE, Ferrite.THERMITE);

		for (Block block : blocks) {
			hold(new ItemStack(block, 16), GameType.SURVIVAL);
			context.getInput().lookAt(0.0F, 5.0F);
			context.waitTicks(15);
			photographWithHud("ferrite-hand-" + BuiltInRegistries.BLOCK.getKey(block).getPath().replace('_', '-'));
		}

		server(level -> {
			player().getInventory().clearContent();

			for (int i = 0; i < blocks.size(); i++) {
				player().getInventory().setItem(i, new ItemStack(blocks.get(i), 64));
			}

			player().getInventory().setItem(3, new ItemStack(Items.TUFF, 64));
			player().getInventory().setItem(4, new ItemStack(Items.DEEPSLATE_IRON_ORE, 64));
			player().getInventory().setItem(5, new ItemStack(Items.GILDED_BLACKSTONE, 64));
		});
		context.waitTicks(5);
		clearToasts();
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitForScreen(InventoryScreen.class);
		double[] slot = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + 8 + 2 * 18 + 8) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + 150) * scale};
		});
		context.getInput().setCursorPos(slot[0], slot[1]);
		context.waitTicks(5);
		photographWithHud("ferrite-inventory");
		context.setScreen(() -> null);

		Vec3 eyes = onServer(level -> player().getEyePosition());
		server(level -> {
			for (int i = 0; i < 9; i++) {
				BlockPos pos = player().blockPosition().offset(i % 3 * 2 - 2, 0, 4 + i / 3 * 2);
				int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ());
				level.setBlockAndUpdate(pos.atY(y), blocks.get(i % 3).defaultBlockState());
			}
		});
		lookAt(eyes.add(0.0, -1.4, 5.0));
		photograph("ferrite-blocks");
	}
}
