package qualityoflife.test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.TreeSet;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.shulker.ShulkerBullets;
import qualityoflife.shulker.ThrownShulkerBullet;

public class ShulkerBulletTest {
	/** Where the thrower stands, and looks along the room. */
	private static final Vec3 THROWER = new Vec3(3.5, 2.0, 0.5);

	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 0, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), block));
	}

	private static <T extends Entity> List<T> all(GameTestHelper helper, Class<T> type) {
		return helper.getLevel().getEntitiesOfClass(type, new AABB(helper.absolutePos(new BlockPos(3, 3, 3))).inflate(6.0));
	}

	private static <T extends Mob> T dummy(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
		T mob = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.snapTo(helper.absoluteVec(pos));
		mob.setPersistenceRequired();
		mob.setNoAi(true);
		mob.setNoGravity(true);
		helper.getLevel().addFreshEntity(mob);
		return mob;
	}

	/** Looks straight ahead, at the upper half of a zombie. */
	private static ServerPlayer player(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(THROWER), 0.0F, 0.0F);
		return player;
	}

	/** Looks this many degrees past the middle of someone. */
	private static void aim(LivingEntity thrower, Entity entity, float aside) {
		Vec3 way = entity.getBoundingBox().getCenter().subtract(thrower.getEyePosition());
		float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)) + aside;
		thrower.setYRot(yaw);
		thrower.setYHeadRot(yaw);
		thrower.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private static ThrownShulkerBullet bullet(GameTestHelper helper, LivingEntity thrower) {
		ThrownShulkerBullet bullet = new ThrownShulkerBullet(helper.getLevel(), thrower, new ItemStack(ShulkerBullets.BULLET));
		Vec3 look = thrower.getLookAngle();
		bullet.shoot(look.x, look.y, look.z, ThrownShulkerBullet.SPEED, 0.0F);
		return bullet;
	}

	/** Lets it fly until it is gone, and says for how many ticks it did. */
	private static int fly(ThrownShulkerBullet bullet) {
		for (int tick = 1; tick <= 150; tick++) {
			bullet.tickCount++;
			bullet.tick();

			if (bullet.isRemoved()) {
				return tick;
			}
		}

		return 151;
	}

	private static void assertHit(GameTestHelper helper, Mob victim, String who) {
		MobEffectInstance floating = victim.getEffect(MobEffects.LEVITATION);
		// Some have a little armor.
		helper.assertTrue(lost(victim) > ThrownShulkerBullet.DAMAGE * 0.85F && lost(victim) <= ThrownShulkerBullet.DAMAGE, who + " lost " + lost(victim));
		helper.assertTrue(floating != null && floating.getDuration() == ThrownShulkerBullet.LEVITATION_TICKS && floating.getAmplifier() == 0, who + " got " + floating);
	}

	private static void assertUnhurt(GameTestHelper helper, Mob victim, String who) {
		helper.assertTrue(lost(victim) == 0.0F && !victim.hasEffect(MobEffects.LEVITATION), who + " was hit");
	}

	// Where they come from

	/** One or two from every shulker, and as many shells as ever. */
	@GameTest
	public void shulkersDropCartridges(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		TreeSet<Integer> amounts = new TreeSet<>();
		int shells = 0;

		for (int i = 0; i < 200; i++) {
			Shulker shulker = dummy(helper, EntityTypes.SHULKER, new Vec3(3.5, 2.0, 3.5));
			shulker.kill(helper.getLevel());
			int cartridges = 0;

			for (ItemEntity item : all(helper, ItemEntity.class)) {
				boolean isCartridge = item.getItem().is(ShulkerBullets.CARTRIDGE);
				helper.assertTrue(isCartridge || item.getItem().is(Items.SHULKER_SHELL), "It drops " + item.getItem());
				cartridges += isCartridge ? item.getItem().getCount() : 0;
				shells += isCartridge ? 0 : item.getItem().getCount();
				item.discard();
			}

			amounts.add(cartridges);
			shulker.discard();
		}

		helper.assertTrue(amounts.equals(new TreeSet<>(List.of(1, 2))), "They drop " + amounts);
		// Half of them in the game.
		helper.assertTrue(shells > 65 && shells < 135, shells + " shells from 200 shulkers");
		helper.succeed();
	}

	@GameTest
	public void othersDropNoCartridges(GameTestHelper helper) {
		floor(helper, Blocks.STONE);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.ENDERMAN, EntityTypes.HUSK, EntityTypes.BREEZE)) {
			for (int i = 0; i < 20; i++) {
				Mob mob = dummy(helper, type, new Vec3(3.5, 2.0, 3.5));
				mob.kill(helper.getLevel());
				mob.discard();
			}
		}

		helper.assertTrue(all(helper, ItemEntity.class).stream().noneMatch(item -> item.getItem().is(ShulkerBullets.CARTRIDGE)), "They drop cartridges as well");
		all(helper, ItemEntity.class).forEach(Entity::discard);
		helper.succeed();
	}

	private static ItemStack craft(GameTestHelper helper, Item... items) {
		CraftingInput input = CraftingInput.of(items.length, 1, List.of(items).stream().map(ItemStack::new).toList());
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void cartridgeAndWindChargeMakeABullet(GameTestHelper helper) {
		for (ItemStack made : List.of(craft(helper, ShulkerBullets.CARTRIDGE, Items.WIND_CHARGE), craft(helper, Items.WIND_CHARGE, ShulkerBullets.CARTRIDGE))) {
			helper.assertTrue(made.is(ShulkerBullets.BULLET) && made.getCount() == 1, "They made " + made);
		}

		helper.assertTrue(craft(helper, ShulkerBullets.CARTRIDGE).isEmpty(), "A cartridge alone made something");
		helper.succeed();
	}

	// Throwing them

	/** With a real use of the item: one is gone, and the next one has to wait as long as with wind charges. */
	@GameTest
	public void bulletsAreThrownOnce(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ServerLevel level = helper.getLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ShulkerBullets.BULLET, 16));

		for (int i = 0; i < 2; i++) {
			player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
		}

		List<ThrownShulkerBullet> thrown = all(helper, ThrownShulkerBullet.class);
		helper.assertTrue(thrown.size() == 1 && player.getMainHandItem().getCount() == 15, "It threw " + thrown.size() + " and left " + player.getMainHandItem());
		helper.assertTrue(player.getCooldowns().isOnCooldown(player.getMainHandItem()), "There is no pause");
		helper.assertTrue(thrown.getFirst().getOwner() == player && Math.abs(thrown.getFirst().getDeltaMovement().length() - ThrownShulkerBullet.SPEED) < 0.05, "It is too fast or slow");
		thrown.forEach(Entity::discard);
		// Nothing comes back, unlike with a shuriken.
		helper.assertTrue(all(helper, ItemEntity.class).isEmpty(), "Something was left");
		player.discard();
		helper.succeed();
	}

	/** It hits someone who moves out of the way, and makes them float up. */
	@GameTest
	public void bulletFollows(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 6.5));
		ThrownShulkerBullet bullet = bullet(helper, player);
		helper.assertTrue(bullet.getTarget() == husk, "It follows " + bullet.getTarget());
		husk.snapTo(helper.absoluteVec(new Vec3(6.5, 4.0, 5.5)));
		int ticks = fly(bullet);
		assertHit(helper, husk, "The husk");
		helper.assertTrue(ticks < 20, "It took " + ticks + " ticks");
		player.discard();
		helper.succeed();
	}

	/** Even someone who runs in circles around it, faster than any mob. */
	@GameTest
	public void bulletCatchesRunners(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 6.0));
		ThrownShulkerBullet bullet = bullet(helper, player);
		int ticks = 0;

		while (!bullet.isRemoved() && ticks++ < 100) {
			double angle = ticks * 0.16;
			husk.snapTo(helper.absoluteVec(new Vec3(3.5 + 2.5 * Math.sin(angle), 2.0, 3.5 + 2.5 * Math.cos(angle))));
			bullet.tickCount++;
			bullet.tick();
		}

		assertHit(helper, husk, "The husk after " + ticks + " ticks");
		player.discard();
		helper.succeed();
	}

	/** From every distance, and also when they run at it. At some of them it ends a tick right inside of someone. */
	@GameTest
	public void bulletNeverFliesThrough(GameTestHelper helper) {
		ServerPlayer player = player(helper);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.HUSK, EntityTypes.RAVAGER, EntityTypes.HOGLIN, EntityTypes.SPIDER)) {
			for (double speed : new double[] {0.0, 0.12, 0.3}) {
				for (int i = 0; i < 40; i++) {
					double distance = 3.0 + i * 0.09;
					Mob mob = dummy(helper, type, THROWER.add(0.0, 0.0, distance));
					aim(player, mob, 0.0F);
					ThrownShulkerBullet bullet = bullet(helper, player);
					int ticks = 0;

					while (!bullet.isRemoved() && ticks++ < 40) {
						bullet.tickCount++;
						bullet.tick();
						mob.snapTo(mob.position().add(0.0, 0.0, -speed));
					}

					String who = type + " at " + distance + " with a speed of " + speed + ", after " + ticks + " ticks,";
					helper.assertTrue(lost(mob) > 0.0F && ticks < 20, who + " lost " + lost(mob));
					bullet.discard();
					mob.discard();
				}
			}
		}

		player.discard();
		helper.succeed();
	}

	/** Those who are after the thrower count as monsters. Nobody is after players who have only just arrived, so here someone else throws. */
	@GameTest
	public void bulletChoosesAttackers(GameTestHelper helper) {
		Mob thrower = dummy(helper, EntityTypes.VILLAGER, THROWER);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.WOLF, EntityTypes.IRON_GOLEM, EntityTypes.ZOMBIFIED_PIGLIN)) {
			Mob mob = dummy(helper, type, new Vec3(3.5, 2.0, 6.5));
			aim(thrower, mob, 11.5F);
			helper.assertTrue(bullet(helper, thrower).getTarget() == null, "A calm " + type + " is a target");
			mob.setTarget(thrower);
			helper.assertTrue(mob.getTarget() == thrower && bullet(helper, thrower).getTarget() == mob, "An angry " + type + ", who is after " + mob.getTarget() + ", is no target");
			mob.discard();
		}

		thrower.discard();
		helper.succeed();
	}

	/** Those who stand right behind the thrower, or beside them, are not in the way. */
	@GameTest
	public void bulletLeavesTheHand(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob cow = dummy(helper, EntityTypes.COW, THROWER.add(0.0, 0.0, -0.5));
		Mob villager = dummy(helper, EntityTypes.VILLAGER, THROWER.add(0.5, 0.0, 0.0));
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 6.0));
		fly(bullet(helper, player));
		assertUnhurt(helper, cow, "The cow behind the thrower");
		assertUnhurt(helper, villager, "The villager beside the thrower");
		assertHit(helper, husk, "The husk");
		player.discard();
		helper.succeed();
	}

	/** Other players only when it is thrown right at them, or when they attacked first. */
	@GameTest
	public void bulletLeavesPeacefulPlayersAlone(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ServerPlayer other = player(helper);
		other.snapTo(helper.absoluteVec(new Vec3(3.5, 2.0, 6.5)), 180.0F, 0.0F);
		// The player is closer to the crosshair, 8 degrees to the left, and the husk is 10 degrees to the right.
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(1.55, 2.0, 6.5));
		aim(player, other, 8.0F);
		helper.assertTrue(bullet(helper, player).getTarget() == husk, "Beside the crosshair it follows " + bullet(helper, player).getTarget());
		husk.discard();
		helper.assertTrue(bullet(helper, player).getTarget() == null, "It follows a player beside the crosshair");
		player.setLastHurtByMob(other);
		helper.assertTrue(bullet(helper, player).getTarget() == other, "It does not follow an attacker: " + player.getLastHurtByMob() + ", " + other.isCreative() + ", " + other.hasInfiniteMaterials());
		player.setLastHurtByMob(null);
		aim(player, other, 0.0F);
		helper.assertTrue(bullet(helper, player).getTarget() == other, "It does not follow the player it was thrown at");
		player.discard();
		other.discard();
		helper.succeed();
	}

	/** The dragon can only be aimed at and hit at its parts. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void bulletFollowsTheDragon(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		EnderDragon dragon = dummy(helper, EntityTypes.ENDER_DRAGON, new Vec3(3.5, 2.0, 14.0));
		Vec3 aside = helper.absoluteVec(new Vec3(3.5, 40.0, 14.0));

		for (EnderDragonPart part : dragon.getSubEntities()) {
			part.setPos(aside);
		}

		dragon.head.setPos(helper.absoluteVec(new Vec3(4.0, 3.0, 5.0)));
		aim(player, dragon.head, 0.0F);
		ThrownShulkerBullet bullet = bullet(helper, player);
		helper.assertTrue(bullet.getTarget() == dragon.head, "It follows " + bullet.getTarget());
		dragon.head.setPos(helper.absoluteVec(new Vec3(6.0, 4.0, 5.0)));
		fly(bullet);
		float lost = lost(dragon);
		dragon.discard();
		player.discard();
		helper.assertTrue(lost > 0.0F, "The dragon was not hurt");
		helper.succeed();
	}

	/** It follows the monster next to the crosshair, but animals, villagers and others only when it is thrown right at them. */
	@GameTest
	public void bulletChoosesMonsters(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Vec3 ahead = new Vec3(3.5, 2.0, 6.5);

		for (EntityType<? extends Mob> type : List.of(EntityTypes.HUSK, EntityTypes.SKELETON, EntityTypes.VILLAGER, EntityTypes.COW, EntityTypes.WOLF, EntityTypes.IRON_GOLEM,
				EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.PIGLIN)) {
			boolean isMonster = type == EntityTypes.HUSK || type == EntityTypes.SKELETON;
			Mob mob = dummy(helper, type, ahead);
			aim(player, mob, 11.5F);
			helper.assertTrue((bullet(helper, player).getTarget() == mob) == isMonster, type + " beside the crosshair is " + (isMonster ? "not " : "") + "a target");

			aim(player, mob, 13.0F);
			helper.assertTrue(bullet(helper, player).getTarget() == null, type + " is too far aside");
			aim(player, mob, 0.0F);
			helper.assertTrue(bullet(helper, player).getTarget() == mob, type + " at the crosshair is no target");
			mob.discard();
		}

		Mob near = dummy(helper, EntityTypes.HUSK, new Vec3(4.4, 2.0, 6.5));
		Mob aimedAt = dummy(helper, EntityTypes.COW, ahead);
		aim(player, aimedAt, 0.0F);
		helper.assertTrue(bullet(helper, player).getTarget() == aimedAt, "It should follow whoever it was thrown at");
		aimedAt.discard();
		helper.assertTrue(bullet(helper, player).getTarget() == near, "Now it should follow the monster");
		helper.setBlock(new BlockPos(4, 2, 4), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 3, 4), Blocks.STONE);
		helper.setBlock(new BlockPos(3, 2, 4), Blocks.STONE);
		helper.setBlock(new BlockPos(3, 3, 4), Blocks.STONE);
		helper.assertTrue(bullet(helper, player).getTarget() == null, "It sees through walls");
		near.discard();
		player.discard();
		helper.succeed();
	}

	/** Not the thrower, their dog, or what they ride. */
	@GameTest
	public void bulletSparesFriends(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Wolf wolf = dummy(helper, EntityTypes.WOLF, new Vec3(3.5, 3.2, 3.0));
		wolf.tame(player);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 6.0));
		ThrownShulkerBullet bullet = bullet(helper, player);
		helper.assertTrue(bullet.getTarget() == husk, "It follows " + bullet.getTarget());
		fly(bullet);
		assertUnhurt(helper, wolf, "The dog");
		assertHit(helper, husk, "The husk behind the dog");
		helper.assertTrue(player.getHealth() == player.getMaxHealth() && !player.hasEffect(MobEffects.LEVITATION), "It hit the thrower");
		player.discard();
		helper.succeed();
	}

	/** Whoever isn't hurt does not float either. */
	@GameTest
	public void invulnerableOnesStayOnTheGround(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = dummy(helper, EntityTypes.HUSK, new Vec3(3.5, 2.0, 5.0));
		husk.setPermanentlyInvulnerable(true);
		ThrownShulkerBullet bullet = bullet(helper, player);
		fly(bullet);
		assertUnhurt(helper, husk, "The invulnerable one");
		player.discard();
		helper.succeed();
	}

	/** Without a target it flies straight ahead, without falling, and bursts at a wall. The wall stays. */
	@GameTest
	public void bulletBurstsAtWalls(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		BlockPos.betweenClosed(2, 2, 6, 4, 5, 6).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.GLASS));
		ThrownShulkerBullet bullet = bullet(helper, player);
		Vec3 start = bullet.position();
		int ticks = fly(bullet);
		Vec3 way = bullet.position().subtract(start);
		helper.assertTrue(bullet.getTarget() == null && ticks < 12, "It was gone after " + ticks + " ticks");
		helper.assertTrue(Math.abs(way.y) < 0.01 && Math.abs(way.x) < 0.01 && Math.abs(way.z - 5.5) < 0.4, "It flew " + way);
		BlockPos.betweenClosed(2, 2, 6, 4, 5, 6).forEach(pos -> helper.assertBlockPresent(Blocks.GLASS, pos.immutable()));
		player.discard();
		helper.succeed();
	}

	/** Without a wall it is gone after a while. */
	@GameTest
	public void bulletDoesNotFlyForever(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ThrownShulkerBullet bullet = bullet(helper, player);
		bullet.shoot(0.0, 0.0, 1.0, 0.01F, 0.0F);
		int ticks = fly(bullet);
		helper.assertTrue(ticks > 80 && ticks < 130, "It was gone after " + ticks + " ticks");
		player.discard();
		helper.succeed();
	}

	/** One hit stops it, like those of shulkers. */
	@GameTest
	public void bulletCanBeStopped(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ThrownShulkerBullet bullet = bullet(helper, player);
		helper.assertTrue(!bullet.isPickable(), "Whoever throws it would hit it");
		bullet.tickCount = 10;
		helper.assertTrue(bullet.isPickable(), "Nobody can hit it");
		helper.getLevel().addFreshEntity(bullet);
		player.attack(bullet);
		helper.assertTrue(bullet.isRemoved(), "It flies on");
		player.discard();
		helper.succeed();
	}

	/** Those of shulkers make new ones out of open shulkers. With ours nobody would ever run out of cartridges. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void bulletsMakeNoShulkers(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper);
		Shulker shulker = dummy(helper, EntityTypes.SHULKER, new Vec3(3.5, 2.0, 4.5));
		// Those without a mind never make new ones.
		shulker.setNoAi(false);
		int hits = 0;

		for (int i = 0; i < 40; i++) {
			open(shulker);
			shulker.setHealth(shulker.getMaxHealth());
			shulker.damageCooldownTime = 0;
			ThrownShulkerBullet bullet = new ThrownShulkerBullet(level, player, new ItemStack(ShulkerBullets.BULLET));
			bullet.setPos(helper.absoluteVec(new Vec3(3.5, 2.5, 2.0)));
			bullet.shoot(0.0, 0.0, 1.0, ThrownShulkerBullet.SPEED, 0.0F);
			fly(bullet);
			hits += lost(shulker) > 0.0F ? 1 : 0;
		}

		int withOurs = shulkers(level, shulker).size();

		// It only makes a new one if it finds another place to go to.
		for (int i = 0; i < 60 && shulkers(level, shulker).size() == withOurs; i++) {
			open(shulker);
			shulker.setHealth(shulker.getMaxHealth());
			shulker.damageCooldownTime = 0;
			shulker.hurtServer(level, level.damageSources().mobProjectile(new ShulkerBullet(EntityTypes.SHULKER_BULLET, level), null), 4.0F);
		}

		int withReal = shulkers(level, shulker).size();
		shulkers(level, shulker).forEach(Entity::discard);
		player.discard();
		helper.assertTrue(withOurs == 1 && hits == 40, hits + " hits made " + withOurs + " shulkers out of one");
		helper.assertTrue(withReal > withOurs, "The test does not work: a real bullet made " + withReal);
		helper.succeed();
	}

	private static List<Shulker> shulkers(ServerLevel level, Shulker shulker) {
		return level.getEntitiesOfClass(Shulker.class, shulker.getBoundingBox().inflate(24.0));
	}

	@SuppressWarnings("unchecked")
	private static void open(Shulker shulker) {
		try {
			Field peek = Shulker.class.getDeclaredField("DATA_PEEK_ID");
			peek.setAccessible(true);
			shulker.getEntityData().set((EntityDataAccessor<Byte>) peek.get(null), (byte) 100);
		} catch (ReflectiveOperationException problem) {
			throw new IllegalStateException(problem);
		}
	}

	/** Those of shulkers are gone at once in peaceful worlds. */
	@GameTest(environment = QualityOfLifeTests.PEACEFUL, maxTicks = 100)
	public void bulletsWorkInPeacefulWorlds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
		// Also when it takes too long, or it would stay peaceful for all tests after it.
		helper.runAtTickTime(95, () -> level.getServer().setDifficulty(before, true));
		floor(helper, Blocks.STONE);
		ServerPlayer player = player(helper);
		Mob cow = dummy(helper, EntityTypes.COW, new Vec3(3.5, 2.0, 6.0));
		aim(player, cow, 0.0F);
		cow.setNoGravity(false);
		cow.setNoAi(false);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ShulkerBullets.BULLET));
		player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(cow.hasEffect(MobEffects.LEVITATION) || cow.isRemoved(), "It did not get there"))
				.thenIdle(20).thenExecute(() -> {
					level.getServer().setDifficulty(before, true);
					double height = cow.getY() - helper.absoluteVec(Vec3.ZERO).y;
					System.out.println("SHULKER a cow is at " + height + " a second after it was hit, and lost " + lost(cow));
					helper.assertTrue(height > 2.5, "It does not float, " + height);
					cow.discard();
					player.discard();
				}).thenSucceed();
	}
}
