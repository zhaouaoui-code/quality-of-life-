package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.katana.Katanas;
import qualityoflife.katana.PurestIronBoots;
import qualityoflife.katana.WaterJumps;

/** The purest iron boots as an item, and what the server says to jumps off the water. How high and far they really go is part of the playthrough. */
public class PurestIronBootsTest {
	/** How high the water in the pool is. */
	private static final double SURFACE = 1.0 + 8.0F / 9.0F;
	private static final BlockPos MIDDLE = new BlockPos(3, 1, 3);

	private static ItemStack boots() {
		return new ItemStack(PurestIronBoots.ITEM);
	}

	private static void leave(GameTestHelper helper, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			helper.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	/** One block deep, with a wall around it. */
	private static void pool(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 1, 7).forEach(pos -> {
			boolean inside = pos.getX() > 0 && pos.getX() < 7 && pos.getZ() > 0 && pos.getZ() < 7;
			helper.setBlock(pos.immutable(), pos.getY() == 1 && inside ? Blocks.WATER : Blocks.STONE);
		});
	}

	/** Someone with the boots, whose feet are so high above the water. */
	private static ServerPlayer jumper(GameTestHelper helper, double height) {
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, SURFACE + height, 3.5), ItemStack.EMPTY);
		player.setItemSlot(EquipmentSlot.FEET, boots());
		player.setOnGround(false);
		return player;
	}

	private static void moveTo(GameTestHelper helper, ServerPlayer player, double height) {
		player.setPos(helper.absoluteVec(new Vec3(3.5, SURFACE + height, 3.5)));
	}

	/** Tries it with both jumps left. */
	private static boolean canJump(ServerPlayer player) {
		WaterJumps.land(player);
		return WaterJumps.tryToJump(player, 1);
	}

	// The item

	/** Everything that the game does with iron boots, it has to do with these too. */
	@GameTest
	public void likeIronBoots(GameTestHelper helper) {
		ItemStack boots = boots();
		ItemStack iron = new ItemStack(Items.IRON_BOOTS);

		for (var type : List.of(DataComponents.MAX_DAMAGE, DataComponents.MAX_STACK_SIZE, DataComponents.ENCHANTABLE, DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.RARITY)) {
			helper.assertTrue(iron.get(type).equals(boots.get(type)), type + " is " + boots.get(type) + " instead of " + iron.get(type));
		}

		helper.assertTrue(boots.get(DataComponents.EQUIPPABLE).slot() == EquipmentSlot.FEET && boots.get(DataComponents.EQUIPPABLE).equipSound().equals(iron.get(DataComponents.EQUIPPABLE).equipSound()), "They are put on in another way");
		Set<String> tags = iron.tags().map(tag -> tag.location().toString()).collect(Collectors.toSet());
		Set<String> missing = new HashSet<>(tags);
		boots.tags().forEach(tag -> missing.remove(tag.location().toString()));
		System.out.println("BOOTS iron boots have the tags " + tags + ", and these are missing: " + missing);
		helper.assertTrue(missing.isEmpty(), "These tags are missing: " + missing);
		List<String> enchantments = new ArrayList<>();

		helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(enchantment -> {
			helper.assertTrue(enchantment.value().canEnchant(boots) == enchantment.value().canEnchant(iron) && enchantment.value().isPrimaryItem(boots) == enchantment.value().isPrimaryItem(iron), enchantment + " is different");

			if (enchantment.value().canEnchant(boots)) {
				enchantments.add(enchantment.key().identifier().getPath());
			}
		});
		System.out.println("BOOTS they take " + enchantments);
		helper.assertTrue(enchantments.containsAll(List.of("protection", "feather_falling", "depth_strider", "frost_walker", "soul_speed", "thorns", "unbreaking", "mending")), "They only take " + enchantments);
		helper.assertTrue(boots.isValidRepairItem(new ItemStack(Katanas.PUREST_IRON_INGOT)) && !boots.isValidRepairItem(new ItemStack(Items.IRON_INGOT)), "Something else repairs them");
		helper.succeed();
	}

	@GameTest
	public void takesEveryTrim(GameTestHelper helper) {
		List<Item> templates = BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getPath().endsWith("_armor_trim_smithing_template")).toList();
		List<Item> materials = BuiltInRegistries.ITEM.stream().filter(item -> new ItemStack(item).is(ItemTags.TRIM_MATERIALS)).toList();
		Set<ArmorTrim> trims = new HashSet<>();

		for (Item template : templates) {
			for (Item material : materials) {
				SmithingRecipeInput input = new SmithingRecipeInput(new ItemStack(template), boots(), new ItemStack(material));
				ItemStack trimmed = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.SMITHING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
				helper.assertTrue(trimmed.is(PurestIronBoots.ITEM) && trimmed.has(DataComponents.TRIM), template + " with " + material + " makes " + trimmed);
				trims.add(trimmed.get(DataComponents.TRIM));
			}
		}

		helper.assertTrue(templates.size() >= 18 && materials.size() >= 11 && trims.size() == templates.size() * materials.size(), "Only " + trims.size() + " different trims");
		helper.succeed();
	}

	private static ItemStack craft(GameTestHelper helper, Item ingot) {
		ItemStack i = new ItemStack(ingot);
		CraftingInput input = CraftingInput.of(3, 2, List.of(i, ItemStack.EMPTY, i, i, ItemStack.EMPTY, i));
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void crafting(GameTestHelper helper) {
		helper.assertTrue(craft(helper, Katanas.PUREST_IRON_INGOT).is(PurestIronBoots.ITEM), "Four purest iron ingots make " + craft(helper, Katanas.PUREST_IRON_INGOT));
		helper.assertTrue(craft(helper, Items.IRON_INGOT).is(Items.IRON_BOOTS), "Four iron ingots make " + craft(helper, Items.IRON_INGOT));
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(3.5, 1.0, 3.5), ItemStack.EMPTY);
		var recipe = BuiltInRegistries.ITEM.getKey(PurestIronBoots.ITEM);
		player.getInventory().add(new ItemStack(Items.IRON_INGOT));
		player.inventoryMenu.broadcastChanges();
		helper.assertFalse(player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, recipe)), "Iron unlocks the recipe");
		player.getInventory().add(new ItemStack(Katanas.PUREST_IRON_INGOT));
		player.inventoryMenu.broadcastChanges();
		helper.assertTrue(player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, recipe)), "Purest iron does not unlock the recipe");
		leave(helper, player);
		helper.succeed();
	}

	/** Who puts them on out of a dispenser, and who picks them up from the ground. It is the same as with iron boots. */
	@GameTest(maxTicks = 120)
	public void whoWearsThem(GameTestHelper helper) {
		ThorsHammerTest.ground(helper);
		List<EntityType<? extends LivingEntity>> types = List.of(EntityTypes.ARMOR_STAND, EntityTypes.HUSK, EntityTypes.VILLAGER, EntityTypes.PIGLIN);
		List<LivingEntity> wearers = new ArrayList<>();
		List<Item> items = List.of(PurestIronBoots.ITEM, Items.IRON_BOOTS);

		for (Item item : items) {
			for (boolean baby : new boolean[] {false, true}) {
				for (EntityType<? extends LivingEntity> type : types) {
					int place = wearers.size();
					BlockPos pos = new BlockPos(place % 8, 1, place / 8 * 4 + 1);
					LivingEntity wearer = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);

					if (wearer instanceof Mob mob) {
						mob.removeFreeWill();
						mob.setBaby(baby);
						mob.setCanPickUpLoot(type != EntityTypes.VILLAGER);
					}

					wearer.snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(pos)), 180.0F, 0.0F);
					helper.getLevel().addFreshEntity(wearer);
					wearers.add(wearer);
					BlockPos dispenser = pos.north();
					helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH));
					helper.getBlockEntity(dispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(item));
					helper.setBlock(dispenser.above(), Blocks.REDSTONE_BLOCK);
				}
			}
		}

		helper.runAfterDelay(20, () -> {
			List<String> worn = new ArrayList<>();

			for (int i = 0; i < wearers.size(); i++) {
				LivingEntity wearer = wearers.get(i);
				ItemStack feet = wearer.getItemBySlot(EquipmentSlot.FEET);
				helper.assertTrue(feet.isEmpty() || feet.is(items.get(i / 8)), wearer + " wears " + feet);
				worn.add((wearer.isBaby() ? "baby " : "") + wearer.getType().toShortString() + "=" + !feet.isEmpty());
			}

			System.out.println("BOOTS out of a dispenser: " + worn);
			helper.assertTrue(worn.subList(0, 8).equals(worn.subList(8, 16)), "Iron boots and these differ: " + worn);
			helper.assertTrue(worn.containsAll(List.of("armor_stand=true", "husk=true", "piglin=true", "baby husk=true")), "Somebody doesn't wear them: " + worn);
			wearers.forEach(Entity::discard);
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 7));
			husk.setCanPickUpLoot(true);
			Vec3 near = husk.position();
			helper.getLevel().addFreshEntity(new ItemEntity(helper.getLevel(), near.x, near.y, near.z, boots(), 0.0, 0.0, 0.0));
			helper.succeedWhen(() -> helper.assertTrue(husk.getItemBySlot(EquipmentSlot.FEET).is(PurestIronBoots.ITEM), "The husk does not pick them up"));
		});
	}

	// Jumping off the water

	@GameTest
	public void twoJumpsAndNotThree(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.3);
		player.fallDistance = 30.0;
		int jumps = player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
		helper.assertTrue(WaterJumps.left(player) == 2 && WaterJumps.tryToJump(player, 1) && WaterJumps.left(player) == 1, "The first one did not work");
		helper.assertTrue(player.fallDistance == 0.0, "The player is still falling " + player.fallDistance + " blocks");
		helper.assertTrue(WaterJumps.tryToJump(player, 2) && WaterJumps.left(player) == 0, "The second one did not work");
		player.fallDistance = 7.0;
		helper.assertFalse(WaterJumps.tryToJump(player, 3) || WaterJumps.tryToJump(player, 4), "The third one worked");
		helper.assertTrue(player.fallDistance == 7.0 && player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) == jumps + 2, "The third one did something");
		helper.assertTrue(player.getItemBySlot(EquipmentSlot.FEET).getDamageValue() == 0, "They wear out");

		// The message that says so may be followed by another one within the same tick.
		player.doCheckFallDamage(0.0, -0.1, 0.0, true);
		player.doCheckFallDamage(0.0, 0.4, 0.0, false);
		player.setOnGround(false);
		helper.assertTrue(WaterJumps.left(player) == 2 && WaterJumps.tryToJump(player, 5), "On the ground they don't come back");
		leave(helper, player);
		helper.succeed();
	}

	/** Three seconds in the water, and not one. */
	@GameTest(maxTicks = 140)
	public void comeBackInTheWater(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.3);
		helper.assertTrue(WaterJumps.tryToJump(player, 1) && WaterJumps.tryToJump(player, 2), "They did not work");

		helper.startSequence().thenIdle(WaterJumps.REST_TICKS + 5).thenExecute(() -> {
			helper.assertTrue(WaterJumps.left(player) == 0, "They come back in the air");
			moveTo(helper, player, -0.5);
			player.doTick();
			helper.assertTrue(player.isInWater(), "The player is not in the water");
		}).thenIdle(WaterJumps.REST_TICKS - 3).thenExecute(() -> {
			helper.assertTrue(WaterJumps.left(player) == 0, "They come back too early");
		}).thenIdle(6).thenExecute(() -> {
			helper.assertTrue(WaterJumps.left(player) == 2, "They don't come back");
			leave(helper, player);
		}).thenSucceed();
	}

	@GameTest
	public void needsTheBootsOnTheFeet(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.3);
		player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
		player.getInventory().setItem(3, boots());
		player.setItemSlot(EquipmentSlot.OFFHAND, boots());
		helper.assertFalse(canJump(player), "It works with iron boots");
		player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
		helper.assertFalse(canJump(player), "It works without boots");
		player.setItemSlot(EquipmentSlot.FEET, boots());
		helper.assertTrue(canJump(player), "It doesn't work with them");
		leave(helper, player);
		helper.succeed();
	}

	/** One block more than the client allows, because the server may see the player somewhere else. */
	@GameTest(skyAccess = true)
	public void howFarTheWaterCanBe(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.0);
		Map<Double, Boolean> heights = Map.of(0.0, true, 0.002, true, 0.005, true, 0.01, true, 7.9, true, 9.1, true, 9.2, false, 20.0, false, -0.5, true);

		heights.forEach((height, expected) -> {
			moveTo(helper, player, height);
			helper.assertTrue(canJump(player) == expected, height + " blocks above the water it " + (expected ? "doesn't work" : "works"));
		});
		moveTo(helper, player, 8.1);
		helper.assertTrue(!Double.isNaN(WaterJumps.findSurface(player, 0.0)), "The client finds no water 8.1 blocks below");
		moveTo(helper, player, 8.2);
		helper.assertTrue(Double.isNaN(WaterJumps.findSurface(player, 0.0)), "The client finds water 8.2 blocks below");
		leave(helper, player);
		helper.succeed();
	}

	/** Nobody can know in which millimetre their press comes, so there may be no gaps, for the client and for the server. */
	@GameTest(skyAccess = true)
	public void everyMillimetre(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.0);
		double surface = player.getY();

		for (double room : new double[] {0.0, 1.0}) {
			List<Integer> gaps = new ArrayList<>();

			for (int height = -800; height <= 8100; height++) {
				moveTo(helper, player, height / 1000.0);

				if (!(Math.abs(WaterJumps.findSurface(player, room) - surface) < 0.001)) {
					gaps.add(height);
				}
			}

			System.out.println("BOOTS with room for " + room + " it doesn't work so many millimetres above the water: " + gaps);
			helper.assertTrue(gaps.isEmpty(), "With room for " + room + " it doesn't work " + gaps + " millimetres above the water");
		}

		leave(helper, player);
		helper.succeed();
	}

	/** Swimmers need their head out of the water. */
	@GameTest
	public void notBelowTheWater(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 6, 7).forEach(pos -> {
			boolean inside = pos.getX() > 0 && pos.getX() < 7 && pos.getZ() > 0 && pos.getZ() < 7 && pos.getY() > 0;
			helper.setBlock(pos.immutable(), inside ? Blocks.WATER : Blocks.STONE);
		});
		ServerPlayer player = jumper(helper, 0.0);

		for (double depth : new double[] {0.2, 1.0, 1.75, 1.85, 3.0, 4.5}) {
			moveTo(helper, player, 5.0 - depth);
			double surface = WaterJumps.findSurface(player, 0.0);
			helper.assertTrue(depth > 1.8 ? Double.isNaN(surface) : Math.abs(surface - helper.absoluteVec(new Vec3(0.0, 5.0 + SURFACE, 0.0)).y) < 0.01, depth + " blocks deep the surface is at " + surface);
			helper.assertTrue(canJump(player) == depth < 2.8, depth + " blocks deep the server says something else");
		}

		leave(helper, player);
		helper.succeed();
	}

	private static BlockState waterlogged(BlockState state) {
		return state.setValue(BlockStateProperties.WATERLOGGED, true);
	}

	/** All sorts of water, and things that are in it, on it or above it. */
	@GameTest
	public void kindsOfWater(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 2.0);
		Map<String, BlockState> yes = Map.of(
				"flowing water", Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 5),
				"falling water", Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 8),
				"seagrass", Blocks.SEAGRASS.defaultBlockState(),
				"kelp", Blocks.KELP.defaultBlockState(),
				"a bubble column", Blocks.BUBBLE_COLUMN.defaultBlockState(),
				"a slab under water", waterlogged(Blocks.STONE_SLAB.defaultBlockState()),
				"a ladder under water", waterlogged(Blocks.LADDER.defaultBlockState()));
		Map<String, BlockState> no = Map.of(
				"a slab above the water", waterlogged(Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP)),
				"a fence in the water", waterlogged(Blocks.OAK_FENCE.defaultBlockState()),
				"ice", Blocks.ICE.defaultBlockState(),
				"lava", Blocks.LAVA.defaultBlockState(),
				"stone", Blocks.STONE.defaultBlockState());

		yes.forEach((name, state) -> {
			// Without telling the blocks around it, so that it stays what it is.
			helper.getLevel().setBlock(helper.absolutePos(MIDDLE), state, 18);
			helper.assertTrue(canJump(player), "It doesn't work on " + name);
		});
		no.forEach((name, state) -> {
			helper.getLevel().setBlock(helper.absolutePos(MIDDLE), state, 18);
			helper.assertFalse(canJump(player), "It works on " + name);
		});
		helper.getLevel().setBlock(helper.absolutePos(MIDDLE), Blocks.WATER.defaultBlockState(), 18);
		helper.assertTrue(canJump(player), "It doesn't work on still water");

		for (var between : Map.of("a lily pad", Blocks.LILY_PAD, "a trapdoor", Blocks.OAK_TRAPDOOR, "lava", Blocks.LAVA).entrySet()) {
			helper.getLevel().setBlock(helper.absolutePos(MIDDLE.above()), between.getValue().defaultBlockState(), 18);
			helper.assertFalse(canJump(player), "It works with " + between.getKey() + " on the water");
		}

		helper.getLevel().setBlock(helper.absolutePos(MIDDLE.above()), Blocks.AIR.defaultBlockState(), 18);
		leave(helper, player);
		helper.succeed();
	}

	/** On the ground it is a normal jump, and the others have something else to do. */
	@GameTest
	public void whoCanNotJump(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.5);
		player.setOnGround(true);
		helper.assertFalse(canJump(player), "It works on the ground");
		player.setOnGround(false);

		player.getAbilities().flying = true;
		helper.assertFalse(canJump(player), "It works while flying");
		player.getAbilities().flying = false;

		ServerPlayer ghost = AngryMushlingTest.player(helper, new Vec3(3.5, SURFACE + 0.5, 3.5));
		ghost.setItemSlot(EquipmentSlot.FEET, boots());
		ghost.setOnGround(false);
		ghost.setGameMode(GameType.SPECTATOR);
		ghost.getAbilities().flying = false;
		helper.assertFalse(canJump(ghost), "It works for spectators");
		leave(helper, ghost);
		player.setGameMode(GameType.CREATIVE);
		player.getAbilities().flying = false;
		helper.assertTrue(canJump(player), "It doesn't work in creative mode");
		player.setGameMode(GameType.SURVIVAL);

		player.startFallFlying();
		helper.assertFalse(canJump(player), "It works while gliding");
		player.stopFallFlying();

		BlockPos ladder = player.blockPosition();
		helper.getLevel().setBlock(ladder, Blocks.LADDER.defaultBlockState(), 18);
		// They only look again which block they are in when they come into another one.
		moveTo(helper, player, 2.0);
		moveTo(helper, player, 0.5);
		helper.assertFalse(canJump(player), "It works on a ladder");
		helper.getLevel().setBlock(ladder, Blocks.AIR.defaultBlockState(), 18);
		moveTo(helper, player, 2.0);
		moveTo(helper, player, 0.5);

		helper.assertTrue(canJump(player) && WaterJumps.left(player) == 1, "It should work again");
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(3.5, SURFACE, 3.5));
		helper.assertTrue(player.startRiding(boat), "The player doesn't get into the boat");
		helper.assertFalse(WaterJumps.tryToJump(player, 2), "It works in a boat");

		// A boat is as good as solid ground.
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(WaterJumps.left(player) == 2, "They don't come back in a boat");
			player.stopRiding();
			boat.discard();
			leave(helper, player);
			helper.succeed();
		});
	}

	private static float exhaustion(Player player) {
		TagValueOutput output = TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
		player.getFoodData().addAdditionalSaveData(output);
		return output.buildResult().getFloatOr("foodExhaustionLevel", -1.0F);
	}

	private static float cost(ServerPlayer player, Runnable action) {
		float before = exhaustion(player);
		action.run();
		return exhaustion(player) - before;
	}

	/** As much as a jump from the ground. Running costs more, and nothing with coffee. */
	@GameTest
	public void makesAsHungryAsAJump(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.3);

		for (boolean coffee : new boolean[] {false, true}) {
			for (boolean runs : new boolean[] {false, true}) {
				player.setSprinting(runs);
				float ground = cost(player, player::jumpFromGround);
				float water = cost(player, () -> helper.assertTrue(canJump(player), "It should work"));
				System.out.println("BOOTS " + (runs ? "running" : "walking") + (coffee ? " with" : " without") + " coffee a jump costs " + ground + ", and one off the water " + water);
				helper.assertTrue(Math.abs(water - ground) < 0.0001F && (water == 0.0F) == (coffee && runs), "It costs " + water + " instead of " + ground);
			}

			player.addEffect(new MobEffectInstance(Coffee.COFFEE_RUSH, 600));
		}

		leave(helper, player);
		helper.succeed();
	}

	/** Dying gives new ones, and leaving the world too. */
	@GameTest
	public void startsAgainAfterDeath(GameTestHelper helper) {
		pool(helper);
		ServerPlayer player = jumper(helper, 0.3);
		helper.assertTrue(WaterJumps.tryToJump(player, 1) && WaterJumps.tryToJump(player, 2), "They did not work");
		player.kill(helper.getLevel());
		ServerPlayer again = player.level().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
		int left = WaterJumps.left(again);
		leave(helper, again);
		helper.assertTrue(left == 2, "After death there are " + left);
		helper.succeed();
	}
}
