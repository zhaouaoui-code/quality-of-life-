package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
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
final class ColoryFilms extends CaveFilms {
	/** So many blocks of the way to it are enough. */
	private static final int WAY = 24;
	/** From this height on there is no deepslate. */
	private static final int STONE = 8;
	private List<Scene> scenes = List.of();
	/** What the player looks at. */
	private Vec3 eyes;
	/** After so many ticks of the film. */
	private int roared = -1;

	/** A part of {@link ColoryPlaythroughTest}. */
	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		play("42", () -> {
			step("Colories to film", this::findScenes);
			step("walking up to one", () -> filmWalk(scenes.get(0)));
			step("at home", () -> filmHome(scenes.get(0)));
			step("digging and fighting", () -> filmFight(scenes.get(1)));
			step("without a roof", () -> photographOpen(scenes.get(2), true));
			step("cut through", () -> photographOpen(scenes.get(3), false));
		});
		finish();
	}

	/** @param way to right in front of it, all of it with a good view of it */
	private record Scene(ColoryPiece colory, List<BlockPos> way) {
		Vec3 show() {
			return Colories.front(colory, 6.0, 0.0, 1.8);
		}

		/** How much higher or lower the floor in front of it is than the one inside. */
		int step() {
			return Math.abs(way.getLast().getY() - colory.middle().getY());
		}
	}

	private void findScenes() {
		// The film should show everything well.
		context.runOnClient(client -> client.options.gamma().set(1.0));
		List<ColoryPiece> colories = onServer(level -> Colories.in(Caves.world(level), 6).starts().stream().map(ColoryPiece::of).sorted(Comparator.comparingInt((ColoryPiece colory) -> colory.middle().getY()).reversed()).limit(16).toList());
		List<Scene> found = new ArrayList<>();

		for (ColoryPiece colory : colories) {
			Scene scene = onServer(level -> findScene(level, colory));
			System.out.println("PLAYTHROUGH note: one sees the Colory at " + colory.middle().toShortString() + ", which looks to " + colory.way() + ", on " + scene.way.size() + " blocks of the way to it, whose end is " + (scene.way.isEmpty() ? "nowhere" : scene.step() + " blocks higher or lower"));
			found.add(scene);
		}

		// First those without deepslate, which is so dark that one sees little, then those to which one doesn't look up, and then those that one sees from furthest away.
		scenes = new ArrayList<>(found.stream().filter(scene -> scene.way.size() >= 12).sorted(Comparator.comparing((Scene scene) -> scene.colory.middle().getY() < STONE).thenComparing(Scene::step).thenComparing(scene -> -scene.way.size())).toList());
		check(scenes.size() > 3, "One sees none of them from far away");
		// The one for the fight is one into which a hole goes straight, and the jock sees through it who stands outside.
		Scene straight = scenes.stream().filter(scene -> Math.abs(scene.colory.way().x * scene.colory.way().z) < 0.01 && scene.step() < 2).findFirst().orElse(scenes.get(1));
		scenes.remove(straight);
		scenes.add(1, straight);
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
				best = new Scene(colory, way.subList(Math.max(0, way.size() - WAY), way.size()));
			}
		}

		return best;
	}

	private static boolean isSeen(ServerLevel level, ColoryPiece colory, BlockPos feet) {
		Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0.0, EYES, 0.0);
		Vec3 front = Colories.front(colory, 6.5, 0.0, 1.8);
		return level.getFluidState(feet).isEmpty() && Colories.look(level, eyes, front).getLocation().distanceTo(front) < 1.5;
	}

	private void seeInTheDark() {
		server(level -> player().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000, 0, false, false, false)));
	}

	/** Torches beside the way and around it, as if somebody had been there. */
	private static void light(ServerLevel level, Scene scene) {
		List<BlockPos> torches = new ArrayList<>();

		for (BlockPos pos : Caves.walk(level, scene.way.getLast(), scene.colory.getBoundingBox().inflatedBy(30), 3).keySet().stream().sorted().toList()) {
			if (!scene.colory.getBoundingBox().inflatedBy(1).isInside(pos) && scene.way.stream().noneMatch(feet -> feet.closerThan(pos, 2.0)) && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isSolidRender() && torches.stream().noneMatch(other -> other.closerThan(pos, 7.0))) {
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
		seeInTheDark();
		glide(Vec3.atBottomCenterOf(start), scene.show());
		context.waitTicks(30);
		photograph("colory-from-far");
		this.frame = 0;
		filmWay("colory-walk", scene.way.stream().map(Vec3::atBottomCenterOf).toList(), scene.show(), 2);
		photograph("colory-in-front");
	}

	/** What those inside do while nobody disturbs them. */
	private void filmHome(Scene scene) {
		seeInTheDark();

		for (int tick = 0; tick < 1200 && !onServer(level -> ColoryPlaythroughTest.seesAll(level, scene.colory, ColoryPlaythroughTest.bestInside(level, scene.colory))); tick++) {
			context.waitTick();
		}

		command("tick freeze");
		lookInside(scene.colory);
		context.waitTicks(5);
		photograph("colory-inside-with-all");
		command("tick unfreeze");
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frame = 0;

		for (int tick = 0; tick < 160; tick++) {
			// From somewhere else now and then, because they walk around.
			if (tick % 40 == 0 && tick > 0) {
				lookInside(scene.colory);
			}

			roll("colory-inside", 2);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		check(onServer(level -> Colories.wrongInside(level, scene.colory, false)).isEmpty(), "Somebody left");
	}

	private void lookInside(ColoryPiece colory) {
		Vec3[] inside = onServer(level -> ColoryPlaythroughTest.bestInside(level, colory));
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(inside[0].x, inside[0].y - EYES, inside[0].z);
		});
		context.waitTicks(2);
		lookAt(inside[1]);
		// Or the first picture still looks to the side from before.
		context.waitTick();
	}

	/** One block of the wall after the other in front of somebody, from there to the air inside. */
	private static List<BlockPos> wall(ServerLevel level, ColoryPiece colory, double aside, int... heights) {
		List<BlockPos> blocks = new ArrayList<>();

		for (int up : heights) {
			for (double deep = 8.0; deep > 2.5; deep -= 0.4) {
				BlockPos pos = BlockPos.containing(Colories.front(colory, deep, aside, up + 0.5));

				if (colory.isPart(pos) && !colory.isHollow(pos) && !blocks.contains(pos) && level.getBlockState(pos).isSolidRender()) {
					blocks.add(pos);
				}
			}
		}

		return blocks;
	}

	/** Turns the head as somebody does, and not all at once. */
	private void turnTo(Vec3 target) {
		eyes = eyes == null ? target : eyes.lerp(target, 0.3);
		lookAt(eyes);
	}

	private void dig(ColoryPiece colory, OreJock jock, double aside, int... heights) {
		for (BlockPos block : onServer(level -> wall(level, colory, aside, heights))) {
			context.getInput().holdKey(options -> options.keyAttack);

			for (int tick = 0; tick < 60 && onServer(level -> level.getBlockState(block).isSolidRender()); tick++) {
				turnTo(Vec3.atCenterOf(block));
				roll("colory-fight", 2);

				if (roared < 0 && !onServer(level -> jock.isResting())) {
					roared = this.frame;
				}
			}

			context.getInput().releaseKey(options -> options.keyAttack);
			check(!onServer(level -> level.getBlockState(block).isSolidRender()), "The player can't break " + block);
		}
	}

	private void filmFight(Scene scene) {
		ColoryPiece colory = scene.colory;
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		BlockPos feet = onServer(level -> Colories.floor(level, Colories.front(colory, 8.4, 0.0, 0.0)));
		goTo(Level.OVERWORLD, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
		OreJock jock = onServer(level -> Colories.jocks(level, colory).getFirst());
		hold(new ItemStack(Items.DIAMOND_PICKAXE), GameType.SURVIVAL);
		server(level -> {
			light(level, scene);
			sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
			player().getInventory().setItem(1, sword);
			player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
			player().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
			player().setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
			player().setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
			player().teleportTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
		});
		seeInTheDark();
		turnTo(Colories.front(colory, 5.5, 0.0, 1.5));
		// Or the first thing that the jock drops brings a message about them.
		command("recipe give @p *");
		context.waitTicks(50);
		clearToasts();
		context.waitTicks(5);
		check(onServer(level -> jock.isResting()), "It woke up before somebody opened the wall");
		// Where one sees it as soon as there is a hole.
		server(level -> {
			Vec3 place = Colories.front(colory, 0.0, 0.0, 0.0);
			jock.getNavigation().stop();
			jock.snapTo(place.x, place.y, place.z);
		});
		this.frame = 0;
		// A hole to look through.
		dig(colory, jock, 0.0, 1, 2);
		int opened = this.frame;
		check(onServer(level -> Colories.isOpen(level, colory)), "There is no hole yet");

		for (int tick = 0; tick < 200 && roared < 0 || this.frame < roared + 14; tick++) {
			turnTo(onServer(level -> jock.getEyePosition()));
			roll("colory-fight", 2);
			roared = roared < 0 && !onServer(level -> jock.isResting()) ? this.frame : roared;
		}

		// And one that is big enough for it.
		dig(colory, jock, -1.0, 1, 2, 0);
		dig(colory, jock, 0.0, 0);
		System.out.println("PLAYTHROUGH measured: there was a hole after " + opened + " ticks, the jock roared after " + roared + ", and the hole was big enough after " + this.frame);
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.getInput().holdKey(options -> options.keyDown);
		boolean isOut = false;
		float lost = 0.0F;

		for (int tick = 0; tick < 400 && onServer(level -> jock.isAlive()); tick++) {
			turnTo(onServer(level -> jock.getEyePosition()).add(0.0, -0.3, 0.0));
			roll("colory-fight", 2);
			isOut |= onServer(level -> !colory.isHollow(jock.blockPosition()));
			lost = Math.max(lost, onServer(level -> player().getMaxHealth() - player().getHealth()));

			if (onServer(level -> player().position().distanceTo(Vec3.atBottomCenterOf(colory.middle()))) > 12.0) {
				context.getInput().releaseKey(options -> options.keyDown);
			}

			if (tick % 13 == 12 && onServer(level -> jock.distanceTo(player())) < 3.5F) {
				context.getInput().pressKey(options -> options.keyAttack);
			}
		}

		context.getInput().releaseKey(options -> options.keyDown);

		for (int tick = 0; tick < 30; tick++) {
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
		Vec3 eyes = isFromAbove ? Colories.front(colory, 8.0, 0.0, 13.0) : Colories.front(colory, 2.0, 10.0, 3.5);
		server(level -> {
			light(level, scene);
			BlockPos.betweenClosed(middle.offset(-22, isFromAbove ? 2 : 0, -22), middle.offset(22, 24, 22)).forEach(pos -> {
				if (isFromAbove || Vec3.atLowerCornerOf(pos.subtract(middle)).dot(side) > 0.5) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			});
			player().teleportTo(eyes.x, eyes.y - EYES, eyes.z);
		});
		seeInTheDark();
		context.waitTicks(10);
		lookAt(Colories.front(colory, 2.0, 0.0, isFromAbove ? 0.0 : 2.0));
		photograph("colory-cut-" + (isFromAbove ? "from-above" : "through-the-middle"));
	}
}
