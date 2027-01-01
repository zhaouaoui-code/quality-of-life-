package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.colory.ColoryPiece;
import qualityoflife.gremlin.OreJock;

/** Films what somebody sees who finds a Colory, digs into it and fights the jock. */
public class ColoryFilmTest extends CaveFilms {
	private List<Scene> scenes = List.of();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"colory".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;
		play("42", () -> {
			step("Colories to film", this::findScenes);
			step("walking up to one", () -> filmWalk(scenes.get(0)));
			step("at home", () -> filmHome(scenes.get(0)));
			step("digging and fighting", () -> filmFight(scenes.get(0)));
			step("without a roof", () -> photographOpen(scenes.get(1), true));
			step("cut through", () -> photographOpen(scenes.get(2), false));
		});
		finish();
	}

	/** @param way to right in front of it, all of it with a good view of it */
	private record Scene(ColoryPiece colory, List<BlockPos> way) {
		Vec3 show() {
			return Colories.front(colory, 6.0, 0.0, 1.8);
		}
	}

	private void findScenes() {
		List<ColoryPiece> colories = onServer(level -> Colories.in(Caves.world(level), 4).starts().stream().map(ColoryPiece::of).sorted(Comparator.comparingDouble(colory -> colory.middle().distSqr(BlockPos.ZERO))).limit(14).toList());
		List<Scene> found = new ArrayList<>();

		for (ColoryPiece colory : colories) {
			Scene scene = onServer(level -> findScene(level, colory));
			System.out.println("PLAYTHROUGH note: one sees the Colory at " + colory.middle().toShortString() + " on " + scene.way.size() + " blocks of the way to it");
			found.add(scene);
		}

		scenes = found.stream().sorted(Comparator.comparingInt((Scene scene) -> scene.way.size()).reversed()).toList();
		check(scenes.getFirst().way.size() > 9, "One sees none of them from far away");
	}

	private static Scene findScene(ServerLevel level, ColoryPiece colory) {
		Caves.load(level, colory.getBoundingBox().inflatedBy(40));
		BlockPos start = Colories.floor(level, Colories.front(colory, 9.5, 0.0, 0.0));
		Scene best = new Scene(colory, List.of());

		if (start == null) {
			return best;
		}

		Map<BlockPos, BlockPos> before = Caves.walk(level, start, colory.getBoundingBox().inflatedBy(30), 1);

		for (BlockPos end : before.keySet()) {
			List<BlockPos> way = Caves.way(before, end).reversed();

			// No longer than it has to be.
			if (way.size() > best.way.size() && way.size() < 1.5 * Math.sqrt(end.distSqr(start)) + 2.0 && way.stream().allMatch(feet -> isSeen(level, colory, feet))) {
				best = new Scene(colory, way);
			}
		}

		return best;
	}

	private static boolean isSeen(ServerLevel level, ColoryPiece colory, BlockPos feet) {
		Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0.0, EYES, 0.0);
		Vec3 front = Colories.front(colory, 6.5, 0.0, 1.8);
		return level.getFluidState(feet).isEmpty() && Colories.look(level, eyes, front).getLocation().distanceTo(front) < 1.5;
	}

	private void see(boolean isBright) {
		server(level -> {
			player().removeAllEffects();

			if (isBright) {
				player().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000, 0, false, false, false));
			}
		});
	}

	/** Torches beside the way and around it, as if somebody had been there. */
	private static void light(ServerLevel level, Scene scene) {
		List<BlockPos> torches = new ArrayList<>();

		for (BlockPos pos : Caves.walk(level, scene.way.getLast(), scene.colory.getBoundingBox().inflatedBy(30), 3).keySet().stream().sorted().toList()) {
			if (scene.way.stream().noneMatch(feet -> feet.closerThan(pos, 2.0)) && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isSolidRender() && torches.stream().noneMatch(other -> other.closerThan(pos, 7.0))) {
				level.setBlockAndUpdate(pos, Blocks.TORCH.defaultBlockState());
				torches.add(pos);
			}
		}
	}

	private void filmWalk(Scene scene) {
		BlockPos start = scene.way.getFirst();
		goTo(Level.OVERWORLD, start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
		server(level -> light(level, scene));
		hold(new ItemStack(Items.TORCH, 32), GameType.CREATIVE);
		see(true);
		glide(Vec3.atBottomCenterOf(start), scene.show());
		context.waitTicks(30);
		photograph("colory-from-far");
		see(false);
		photograph("colory-from-far-torches");
		see(true);
		context.waitTicks(10);
		this.frame = 0;
		filmWay("colory-walk", scene.way.stream().map(Vec3::atBottomCenterOf).toList(), scene.show(), 2);
		photograph("colory-in-front");
	}

	/** What those inside do while nobody disturbs them. */
	private void filmHome(Scene scene) {
		Vec3[] inside = onServer(level -> ColoryPlaythroughTest.bestInside(level, scene.colory));
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(inside[0].x, inside[0].y - EYES, inside[0].z);
		});
		context.waitTicks(5);
		lookAt(inside[1]);
		see(true);
		photograph("colory-inside-with-all");
		film("colory-inside", 100, 1);
		check(onServer(level -> Colories.wrongInside(level, scene.colory, false)).isEmpty(), "Somebody left");
	}

	/** The blocks of the wall in front of somebody, those at the height of the eyes first. */
	private static List<BlockPos> wall(ServerLevel level, ColoryPiece colory) {
		List<BlockPos> blocks = new ArrayList<>();

		for (int up : new int[] {1, 2, 0}) {
			for (double aside : new double[] {0.0, -1.0, 1.0}) {
				for (double deep = 8.0; deep > 2.5; deep -= 0.4) {
					BlockPos pos = BlockPos.containing(Colories.front(colory, deep, aside, up + 0.5));

					if (colory.isPart(pos) && !colory.isHollow(pos) && !blocks.contains(pos) && level.getBlockState(pos).isSolidRender()) {
						blocks.add(pos);
					}
				}
			}
		}

		return blocks;
	}

	private void filmFight(Scene scene) {
		ColoryPiece colory = scene.colory;
		OreJock jock = onServer(level -> Colories.jocks(level, colory).getFirst());
		ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		BlockPos feet = onServer(level -> Colories.floor(level, Colories.front(colory, 7.6, 0.0, 0.0)));
		hold(pickaxe, GameType.SURVIVAL);
		server(level -> {
			sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
			player().getInventory().setItem(1, sword);
			player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
			player().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
			player().setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
			player().setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
			player().teleportTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
		});
		see(true);
		lookAt(Colories.front(colory, 5.5, 0.0, 1.5));
		context.waitTicks(20);
		check(onServer(level -> jock.isResting()), "It woke up before somebody opened the wall");
		this.frame = 0;
		int opened = -1;
		int roared = -1;

		while (this.frame < 300) {
			List<BlockPos> wall = onServer(level -> wall(level, colory));

			if (wall.isEmpty()) {
				break;
			}

			BlockPos block = wall.getFirst();
			lookAt(Vec3.atCenterOf(block));
			context.getInput().holdKey(options -> options.keyAttack);

			for (int i = 0; i < 40 && onServer(level -> level.getBlockState(block).isSolidRender()); i++) {
				roll("colory-fight", 2);
				roared = roared < 0 && !onServer(level -> jock.isResting()) ? this.frame : roared;
			}

			opened = opened < 0 && onServer(level -> Colories.isOpen(level, colory)) ? this.frame : opened;
			// What lies in front of it is in the way.
			check(!onServer(level -> level.getBlockState(block).isSolidRender()) || this.frame < 300, "The player can't break " + block);
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		System.out.println("PLAYTHROUGH measured: the wall was open after " + opened + " ticks, the jock roared after " + roared + ", the hole was big enough after " + this.frame);
		check(roared >= opened && roared < opened + 60, "It did not roar");
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.getInput().holdKey(options -> options.keyDown);
		boolean isOut = false;
		float lost = 0.0F;

		for (int tick = 0; tick < 400 && onServer(level -> jock.isAlive()); tick++) {
			lookAt(onServer(level -> jock.getEyePosition()).add(0.0, -0.4, 0.0));
			roll("colory-fight", 2);
			isOut |= onServer(level -> !colory.isHollow(jock.blockPosition()));
			lost = Math.max(lost, onServer(level -> player().getMaxHealth() - player().getHealth()));

			if (onServer(level -> player().position().distanceTo(Vec3.atBottomCenterOf(colory.middle()))) > 11.0) {
				context.getInput().releaseKey(options -> options.keyDown);
			}

			if (tick % 13 == 12 && onServer(level -> jock.distanceTo(player())) < 3.5F) {
				context.getInput().pressKey(options -> options.keyAttack);
			}
		}

		context.getInput().releaseKey(options -> options.keyDown);

		for (int i = 0; i < 30; i++) {
			roll("colory-fight", 2);
		}

		System.out.println("PLAYTHROUGH measured: the jock " + (isOut ? "came out" : "stayed inside") + ", the player lost " + lost + ", and it was over after " + this.frame + " ticks");
		check(isOut && onServer(level -> !jock.isAlive()), "It did not come out or is still alive with " + onServer(level -> jock.getHealth()));
	}

	/** Without everything above the height of a player, or without everything on one side. */
	private void photographOpen(Scene scene, boolean isFromAbove) {
		ColoryPiece colory = scene.colory;
		BlockPos middle = colory.middle();
		goTo(Level.OVERWORLD, middle.getX(), middle.getY() + 3, middle.getZ());
		Vec3 side = new Vec3(-colory.way().z, 0.0, colory.way().x);
		Vec3 eyes = isFromAbove ? Colories.front(colory, 9.0, 0.0, 15.0) : Colories.front(colory, 2.0, 17.0, 4.0);
		server(level -> {
			light(level, scene);
			BlockPos.betweenClosed(middle.offset(-22, isFromAbove ? 2 : -3, -22), middle.offset(22, 24, 22)).forEach(pos -> {
				if (isFromAbove || Vec3.atLowerCornerOf(pos.subtract(middle)).dot(side) > 0.5) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			});
			player().teleportTo(eyes.x, eyes.y - EYES, eyes.z);
		});
		see(true);
		context.waitTicks(10);
		lookAt(Colories.front(colory, 2.0, 0.0, isFromAbove ? 0.0 : 2.0));
		photograph("colory-cut-" + (isFromAbove ? "from-above" : "through-the-middle"));
	}
}
