package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.Sensing;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.FilledTntBlock;
import qualityoflife.dynamite.Gas;
import qualityoflife.dynamite.GasCloud;
import qualityoflife.dynamite.ThrownDynamite;
import qualityoflife.dynamite.ThrownGasBomb;
import qualityoflife.shroom.Shrooms;

/** Smoke that nobody can see through, and fumes that make dizzy. */
public class GasTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final Vec3 MIDDLE = new Vec3(3.5, 1.5, 3.5);

	/** A closed room, so that nothing reaches the other tests. */
	private static void room(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() % 7 == 0 || pos.getY() % 7 == 0 || pos.getZ() % 7 == 0;
			helper.setBlock(pos.immutable(), wall ? Blocks.BEDROCK : Blocks.AIR);
		});
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(4.5));
	}

	private static GasCloud onlyCloud(GameTestHelper helper, Gas gas, String what) {
		List<GasCloud> clouds = all(helper, GasCloud.class);
		helper.assertTrue(clouds.size() == 1 && clouds.getFirst().gas() == gas, what + " left " + clouds.stream().map(cloud -> cloud.gas() + " with radius " + cloud.radius()).toList());
		return clouds.getFirst();
	}

	private static GasCloud release(GameTestHelper helper, Gas gas, Vec3 spot, float radius, int duration) {
		GasCloud.release(helper.getLevel(), helper.absoluteVec(spot), gas, radius, duration);
		return onlyCloud(helper, gas, "Letting it out");
	}

	private static GasCloud reload(GameTestHelper helper, GasCloud cloud) {
		ServerLevel level = helper.getLevel();
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		cloud.saveWithoutId(output);
		cloud.discard();
		GasCloud loaded = Dynamite.GAS_CLOUD.create(level, EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
		return loaded;
	}

	private static boolean fills(GameTestHelper helper, GasCloud cloud, BlockPos pos) {
		return cloud.fills(helper.absolutePos(pos));
	}

	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.snapTo(helper.absoluteVec(pos));
		mob.setPersistenceRequired();
		mob.setNoAi(true);
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** Mobs remember for a tick what they have seen, so this looks with fresh eyes. */
	private static boolean sees(Mob mob, Entity target) {
		return new Sensing(mob).hasLineOfSight(target);
	}

	private static boolean isDizzy(LivingEntity entity) {
		return entity.hasEffect(MobEffects.NAUSEA);
	}

	private static ItemStack craft(GameTestHelper helper, int size, Item... items) {
		CraftingInput input = CraftingInput.of(size, size, List.of(items).stream().map(item -> item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item)).toList());
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	private static void assertMade(GameTestHelper helper, ItemStack made, Item what, int count) {
		helper.assertTrue(made.is(what) && made.getCount() == count, "Instead of " + count + " " + what + " it made " + made);
	}

	@GameTest
	public void recipes(GameTestHelper helper) {
		Item none = Items.AIR;
		assertMade(helper, craft(helper, 1, Items.BASALT), Dynamite.BASALT_DUST, 4);
		assertMade(helper, craft(helper, 1, Items.SULFUR), Dynamite.SULFUR_POWDER, 4);

		for (boolean smoke : new boolean[] {true, false}) {
			Item dust = smoke ? Dynamite.BASALT_DUST : Dynamite.SULFUR_POWDER;
			Item tnt = (smoke ? Dynamite.SMOKE_TNT : Dynamite.NAUSEA_TNT).asItem();
			Item bomb = smoke ? Dynamite.SMOKE_BOMB : Dynamite.NAUSEA_BOMB;
			assertMade(helper, craft(helper, 3, none, dust, none, dust, Items.TNT, dust, none, dust, none), tnt, 1);
			assertMade(helper, craft(helper, 1, tnt), smoke ? Dynamite.SMOKE_DYNAMITE : Dynamite.NAUSEA_DYNAMITE, 4);
			assertMade(helper, craft(helper, 3, dust, dust, dust, Items.GUNPOWDER, Items.SAND, none, none, none, none), bomb, 1);
			assertMade(helper, craft(helper, 3, Items.RED_SAND, none, dust, none, dust, Items.GUNPOWDER, dust, none, none), bomb, 1);
			helper.assertTrue(craft(helper, 2, dust, Items.GUNPOWDER, Items.SAND, none).isEmpty(), "A bomb should take more powder");
			helper.assertTrue(craft(helper, 3, none, dust, none, dust, Dynamite.FIRE_TNT.asItem(), dust, none, dust, none).isEmpty(), "It should take normal TNT");
			helper.assertTrue(craft(helper, 3, dust, dust, dust, Items.GUNPOWDER, none, none, none, none, none).isEmpty(), "A bomb should take sand");
		}

		helper.succeed();
	}

	/** The same explosion as ever, and then the cloud. It fills the room, but stays in it. */
	private static void explode(GameTestHelper helper, FilledTntBlock kind, Gas gas) {
		room(helper);
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.DIRT);
		helper.setBlock(PLACE.east(), Blocks.DIRT);
		kind.light(helper.getLevel(), helper.absolutePos(PLACE), GameEvent.PRIME_FUSE);
		PrimedTnt lit = all(helper, PrimedTnt.class).getFirst();
		lit.setFuse(1);
		lit.tick();
		helper.assertBlockPresent(Blocks.AIR, PLACE.east());
		GasCloud cloud = onlyCloud(helper, gas, kind.toString());
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(!cloud.isRemoved() && cloud.thickness() == 1.0F, "It is already gone");
			int filled = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-3, -2, -3, 10, 10, 10)) {
				boolean inside = pos.getX() > 0 && pos.getX() < 7 && pos.getY() > 0 && pos.getY() < 7 && pos.getZ() > 0 && pos.getZ() < 7;
				helper.assertTrue(inside || !fills(helper, cloud, pos), "It got through the wall to " + pos);
				filled += fills(helper, cloud, pos) ? 1 : 0;
			}

			helper.assertTrue(filled > 190, "It only filled " + filled + " of 216 blocks");
			cloud.discard();
			room(helper);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void smokeTntFillsTheRoom(GameTestHelper helper) {
		explode(helper, Dynamite.SMOKE_TNT, Gas.SMOKE);
	}

	@GameTest(maxTicks = 60)
	public void nauseaTntFillsTheRoom(GameTestHelper helper) {
		explode(helper, Dynamite.NAUSEA_TNT, Gas.SULFUR);
	}

	@GameTest
	public void dynamiteLeavesCloudsToo(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (Map.Entry<Item, Gas> kind : Map.of(Dynamite.SMOKE_DYNAMITE, Gas.SMOKE, Dynamite.NAUSEA_DYNAMITE, Gas.SULFUR).entrySet()) {
			room(helper);
			helper.setBlock(PLACE, Blocks.DIRT);
			Vec3 start = helper.absoluteVec(new Vec3(3.5, 3.5, 3.5));
			ThrownDynamite thrown = new ThrownDynamite(level, start.x, start.y, start.z, new ItemStack(kind.getKey()));
			thrown.setDeltaMovement(0.0, -1.0, 0.0);
			level.addFreshEntity(thrown);

			for (int tick = 0; tick < 10 && !thrown.isRemoved(); tick++) {
				thrown.tick();
			}

			helper.assertTrue(thrown.isRemoved(), "It did not explode");
			helper.assertBlockPresent(Blocks.AIR, PLACE);
			onlyCloud(helper, kind.getValue(), kind.getKey().toString()).discard();
		}

		room(helper);
		helper.succeed();
	}

	/** Bombs don't explode, so not even glass breaks, nobody gets hurt, and the rule for TNT has nothing to do with them. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void bombsBreakNothing(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		level.getGameRules().set(GameRules.TNT_EXPLODES, false, level.getServer());

		try {
			for (Map.Entry<Item, Gas> kind : Map.of(Dynamite.SMOKE_BOMB, Gas.SMOKE, Dynamite.NAUSEA_BOMB, Gas.SULFUR).entrySet()) {
				room(helper);
				helper.setBlock(PLACE, Blocks.GLASS);
				Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(4.6, 1.0, 3.5));
				float health = husk.getHealth();
				Vec3 start = helper.absoluteVec(new Vec3(3.5, 3.5, 3.5));
				ThrownGasBomb thrown = new ThrownGasBomb(level, start.x, start.y, start.z, new ItemStack(kind.getKey()));
				thrown.setDeltaMovement(0.0, -1.0, 0.0);
				level.addFreshEntity(thrown);

				for (int tick = 0; tick < 10 && !thrown.isRemoved(); tick++) {
					thrown.tick();
				}

				helper.assertTrue(thrown.isRemoved(), "It did not burst");
				helper.assertBlockPresent(Blocks.GLASS, PLACE);
				helper.assertTrue(husk.getHealth() == health && husk.getDeltaMovement().horizontalDistance() < 0.01, "It hurt somebody");
				onlyCloud(helper, kind.getValue(), kind.getKey().toString()).discard();
				husk.discard();
			}
		} finally {
			level.getGameRules().set(GameRules.TNT_EXPLODES, true, level.getServer());
		}

		room(helper);
		helper.succeed();
	}

	@GameTest
	public void bombsAreThrown(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(1.5, 1.0, 3.5), new ItemStack(Dynamite.SMOKE_BOMB, 2));
		player.setGameMode(GameType.ADVENTURE);
		player.setYRot(-90.0F);
		player.setXRot(0.0F);
		player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
		List<ThrownGasBomb> thrown = all(helper, ThrownGasBomb.class);
		helper.assertTrue(thrown.size() == 1 && thrown.getFirst().getItem().is(Dynamite.SMOKE_BOMB), "Thrown: " + thrown);
		helper.assertTrue(thrown.getFirst().getOwner() == player && player.getCooldowns().isOnCooldown(new ItemStack(Dynamite.SMOKE_BOMB)), "There should be a short pause");
		player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
		helper.assertTrue(all(helper, ThrownGasBomb.class).size() == 1, "It threw two at once");
		thrown.getFirst().discard();
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void dispensersThrowThem(GameTestHelper helper) {
		room(helper);
		BlockPos place = new BlockPos(1, 1, 3);
		helper.setBlock(place, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
		helper.getBlockEntity(place, DispenserBlockEntity.class).setItem(0, new ItemStack(Dynamite.NAUSEA_BOMB, 2));
		helper.setBlock(place.above(), Blocks.REDSTONE_BLOCK);
		helper.succeedWhen(() -> {
			GasCloud cloud = onlyCloud(helper, Gas.SULFUR, "The dispenser");
			helper.assertTrue(helper.getBlockEntity(place, DispenserBlockEntity.class).getItem(0).getCount() == 1, "It should use one");
			cloud.discard();
		});
	}

	/** Closed doors and leaves have gaps, and stone has none. When a wall falls, the gas gets out. */
	@GameTest(maxTicks = 100)
	public void onlyFillsOpenSpace(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(4, 1, 1, 4, 6, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		GasCloud cloud = release(helper, Gas.SMOKE, new Vec3(2.5, 1.5, 3.5), 6.0F, 1000);
		BlockPos behind = new BlockPos(5, 1, 3);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(fills(helper, cloud, new BlockPos(1, 5, 5)), "It should fill all of its own half");
			helper.assertTrue(!fills(helper, cloud, behind), "It got through stone");
			helper.setBlock(new BlockPos(4, 1, 3), Blocks.OAK_LEAVES);
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(fills(helper, cloud, behind), "It should get through leaves");
			helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
		});
		helper.runAfterDelay(55, () -> {
			helper.assertTrue(!fills(helper, cloud, behind), "It should not stay behind the wall");
			helper.setBlock(new BlockPos(4, 1, 3), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST));
		});
		helper.runAfterDelay(70, () -> {
			helper.assertTrue(fills(helper, cloud, behind), "It should get past a door");
			// Water that runs over the place where it came from is no reason to vanish.
			helper.setBlock(new BlockPos(4, 1, 3), Blocks.WATER);
		});
		helper.runAfterDelay(90, () -> {
			helper.assertTrue(!helper.getBlockState(new BlockPos(2, 1, 3)).getFluidState().isEmpty(), "The water should be there by now");
			helper.assertTrue(!fills(helper, cloud, new BlockPos(4, 1, 3)) && !fills(helper, cloud, new BlockPos(2, 1, 3)), "It should not get into water");
			helper.assertTrue(fills(helper, cloud, new BlockPos(1, 5, 5)) && cloud.filled().size() > 60, "It vanished, and only fills " + cloud.filled().size());
			cloud.discard();
			room(helper);
			helper.succeed();
		});
	}

	/** Somebody puts a block on the spot where it came from, and mud and soul sand are as good as whole blocks. */
	@GameTest(maxTicks = 80)
	public void staysWithoutItsSource(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(1, 1, 1, 6, 1, 6).forEach(pos -> helper.setBlock(pos.immutable(), pos.getX() < 4 ? Blocks.MUD : Blocks.SOUL_SAND));
		// Bombs burst a little above what they hit, which is still inside of these blocks.
		GasCloud cloud = release(helper, Gas.SMOKE, new Vec3(3.5, 1.97, 3.5), 4.5F, 1000);
		int[] before = {0};
		helper.runAfterDelay(25, () -> {
			before[0] = cloud.filled().size();
			helper.assertTrue(before[0] > 100 && BlockPos.betweenClosedStream(1, 1, 1, 6, 1, 6).noneMatch(pos -> fills(helper, cloud, pos)), "It went into the ground, and fills " + before[0]);
			helper.setBlock(new BlockPos(3, 2, 3), Blocks.COBBLESTONE);
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(cloud.filled().size() == before[0] - 1, "It filled " + before[0] + ", and now " + cloud.filled().size());
			GasCloud loaded = reload(helper, cloud);
			loaded.tick();
			helper.assertTrue(loaded.filled().size() == before[0] - 1, "After loading it fills " + loaded.filled().size());
			loaded.discard();
			room(helper);
			helper.succeed();
		});
	}

	@GameTest
	public void comesToNothingInWater(GameTestHelper helper) {
		room(helper);
		BlockPos.betweenClosed(1, 1, 1, 6, 2, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.WATER));
		GasCloud.release(helper.getLevel(), helper.absoluteVec(MIDDLE), Gas.SMOKE, 6.0F, 400);
		helper.assertTrue(all(helper, GasCloud.class).isEmpty(), "There is smoke under water");
		room(helper);
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void fumesMakeDizzy(GameTestHelper helper) {
		room(helper);
		// One of them is safe behind a wall.
		BlockPos.betweenClosed(5, 1, 1, 5, 6, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
		ServerPlayer player = ThorsHammerTest.player(helper, new Vec3(2.5, 1.0, 3.5), ItemStack.EMPTY);
		ServerPlayer ghost = AngryMushlingTest.player(helper, new Vec3(2.5, 1.0, 2.5));
		ghost.setGameMode(GameType.SPECTATOR);
		helper.assertTrue(ghost.isSpectator(), "The ghost is no ghost");
		Mob cow = dummy(helper, EntityTypes.COW, new Vec3(1.5, 1.0, 5.5));
		Mob safe = dummy(helper, EntityTypes.COW, new Vec3(6.5, 1.0, 3.5));
		float health = player.getHealth();
		GasCloud cloud = release(helper, Gas.SULFUR, new Vec3(3.5, 1.5, 3.5), 4.5F, 300);
		helper.runAfterDelay(30, () -> {
			MobEffectInstance dizzy = player.getEffect(MobEffects.NAUSEA);
			helper.assertTrue(dizzy != null && dizzy.getDuration() > GasCloud.NAUSEA - 20 && dizzy.getDuration() <= GasCloud.NAUSEA, "The player has " + dizzy);
			helper.assertTrue(isDizzy(cow), "Everyone in it should get it");
			helper.assertTrue(!isDizzy(safe) && !isDizzy(ghost), "Nobody should get it behind a wall or as a spectator");
			helper.assertTrue(player.getHealth() == health, "It should not hurt");
			cloud.discard();
			List.of(player, ghost, cow, safe).forEach(Entity::discard);
			room(helper);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void nobodySeesThroughSmoke(GameTestHelper helper) {
		room(helper);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(1.5, 1.0, 3.5));
		Mob far = dummy(helper, EntityTypes.COW, new Vec3(6.4, 1.0, 3.5));
		Mob near = dummy(helper, EntityTypes.COW, new Vec3(2.5, 1.0, 5.5));
		Mob lord = dummy(helper, Shrooms.SHROOMLORD, new Vec3(1.8, 1.0, 1.8));
		helper.assertTrue(sees(husk, far) && sees(husk, near) && sees(lord, far), "They should see each other");
		GasCloud cloud = release(helper, Gas.SMOKE, MIDDLE, 4.5F, 90);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(!sees(husk, far) && !sees(far, husk), "They still see each other through " + cloud.thickness());
			helper.assertTrue(sees(husk, near), "It should still see somebody next to it");
			helper.assertTrue(sees(lord, far), "Smoke should not help against bosses");
			helper.assertTrue(!isDizzy(husk), "Smoke should not make dizzy");
		});
		helper.runAfterDelay(79, () -> {
			helper.assertTrue(sees(husk, far), "Smoke that is nearly gone should hide nobody");
			cloud.discard();
			List.of(husk, far, near, lord).forEach(Entity::discard);
			helper.succeed();
		});
	}

	@GameTest
	public void fumesHideNobody(GameTestHelper helper) {
		room(helper);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(1.5, 1.0, 3.5));
		Mob far = dummy(helper, EntityTypes.COW, new Vec3(6.4, 1.0, 3.5));
		GasCloud cloud = release(helper, Gas.SULFUR, MIDDLE, 4.5F, 300);
		helper.runAfterDelay(18, () -> {
			helper.assertTrue(sees(husk, far), "They are only fumes");
			List.of(cloud, husk, far).forEach(Entity::discard);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120)
	public void theyVanish(GameTestHelper helper) {
		room(helper);
		GasCloud cloud = release(helper, Gas.SMOKE, MIDDLE, 3.5F, 80);
		helper.runAfterDelay(20, () -> helper.assertTrue(cloud.thickness() == 1.0F && !cloud.isRemoved(), "It got thin too early"));
		helper.runAfterDelay(60, () -> helper.assertTrue(cloud.thickness() < 0.6F && !cloud.isRemoved(), "It should get thinner first, but it is " + cloud.thickness()));
		helper.runAfterDelay(85, () -> {
			helper.assertTrue(cloud.isRemoved() && all(helper, GasCloud.class).isEmpty(), "It should be gone");
			helper.succeed();
		});
	}

	/** Many explosions in one place, even at the same moment, are one cloud that lasts longer. */
	@GameTest
	public void theyJoin(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();

		for (int i = 0; i < 12; i++) {
			GasCloud.release(level, helper.absoluteVec(MIDDLE.add(i % 3 - 1, 0.0, i % 2)), Gas.SMOKE, 3.5F, 200);
		}

		GasCloud smoke = onlyCloud(helper, Gas.SMOKE, "Twelve at once");
		helper.assertTrue(smoke.radius() > 3.5F && smoke.radius() <= 8.0F, "Its radius is " + smoke.radius());
		GasCloud.release(level, helper.absoluteVec(MIDDLE), Gas.SULFUR, 3.5F, 200);
		helper.assertTrue(all(helper, GasCloud.class).size() == 2, "The other gas is a cloud of its own");
		all(helper, GasCloud.class).forEach(Entity::discard);
		helper.succeed();
	}

	/** Leaving the world does not make them start again, and nothing pushes them around. */
	@GameTest(maxTicks = 60)
	public void theyAreSaved(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		GasCloud cloud = release(helper, Gas.SULFUR, MIDDLE, 4.5F, 100);
		Vec3 before = cloud.position();
		helper.runAfterDelay(30, () -> {
			level.explode(null, before.x + 1.0, before.y, before.z, 2.0F, Level.ExplosionInteraction.NONE);
			GasCloud loaded = reload(helper, cloud);
			loaded.tick();
			helper.assertTrue(loaded.gas() == Gas.SULFUR && loaded.radius() == 4.5F && loaded.position().closerThan(before, 0.01), "It is different: " + loaded.gas() + ", " + loaded.radius());
			helper.assertTrue(loaded.filled().size() > 100, "It has to spread again, and fills only " + loaded.filled().size());
			level.addFreshEntity(loaded);
			helper.runAfterDelay(26, () -> {
				helper.assertTrue(loaded.thickness() < 1.0F, "It started again");
				loaded.discard();
				helper.succeed();
			});
		});
	}

	@GameTest
	public void tntDropsWhenMined(GameTestHelper helper) {
		room(helper);

		for (FilledTntBlock kind : List.of(Dynamite.SMOKE_TNT, Dynamite.NAUSEA_TNT)) {
			helper.setBlock(PLACE, kind);
			helper.getLevel().destroyBlock(helper.absolutePos(PLACE), true);
			List<ItemEntity> items = all(helper, ItemEntity.class);
			helper.assertTrue(items.size() == 1 && items.getFirst().getItem().is(kind.asItem()), kind + " dropped " + items);
			items.forEach(ItemEntity::discard);
		}

		helper.succeed();
	}

	/** Without the explosion there is no gas either. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void tntObeysTheRule(GameTestHelper helper) {
		room(helper);
		ServerLevel level = helper.getLevel();
		Dynamite.SMOKE_TNT.light(level, helper.absolutePos(PLACE), GameEvent.PRIME_FUSE);
		PrimedTnt lit = all(helper, PrimedTnt.class).getFirst();
		level.getGameRules().set(GameRules.TNT_EXPLODES, false, level.getServer());

		try {
			lit.setFuse(1);
			lit.tick();
		} finally {
			level.getGameRules().set(GameRules.TNT_EXPLODES, true, level.getServer());
		}

		helper.assertTrue(lit.isRemoved() && all(helper, GasCloud.class).isEmpty(), "It left smoke without exploding");
		helper.succeed();
	}

	/** Nobody may notice a dozen of the largest clouds. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void theyAreCheap(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos high = helper.absolutePos(new BlockPos(3, 60, 3));
		List<GasCloud> clouds = new ArrayList<>();

		// One above the other, because the chunks further away may not be loaded.
		for (int i = 0; i < 12; i++) {
			GasCloud.release(level, Vec3.atCenterOf(high.above(i * 7)), Gas.SMOKE, 6.0F, 400);
		}

		level.getEntitiesOfClass(GasCloud.class, new AABB(high).expandTowards(0.0, 80.0, 0.0)).forEach(clouds::add);
		helper.assertTrue(clouds.size() == 12, "There are " + clouds.size());
		helper.runAfterDelay(16, () -> {
			double time = Double.MAX_VALUE;
			int blocks = 0;

			// The machine may stop for a moment, but not each time.
			for (int i = 0; i < 3; i++) {
				// Those that were just loaded look for their space at once, and all others every ten ticks.
				List<GasCloud> loaded = clouds.stream().map(cloud -> reload(helper, cloud)).toList();
				long start = System.nanoTime();
				loaded.forEach(GasCloud::tick);
				time = Math.min(time, (System.nanoTime() - start) / 1.0E6);
				blocks = loaded.stream().mapToInt(cloud -> cloud.filled().size()).sum();
				loaded.forEach(Entity::discard);
			}

			System.out.println("GAS twelve clouds of " + blocks + " blocks take " + time + " ms in one of ten ticks");
			helper.assertTrue(blocks > 6000 && time < 40.0, blocks + " blocks took " + time + " ms");
			helper.succeed();
		});
	}
}
