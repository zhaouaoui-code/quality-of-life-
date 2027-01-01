package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ThorsHammerItem;

/** The bolt of lightning that a charged hammer shoots. */
public class HammerBoltTest {
	/** Where the player stands. */
	private static final Vec3 SHOOTER = new Vec3(1.5, 1.0, 1.5);

	private static ServerPlayer shooter(GameTestHelper helper, int charges) {
		ThorsHammerTest.ground(helper);
		return ThorsHammerTest.player(helper, SHOOTER, ThorsHammerTest.hammer(charges));
	}

	private static Mob husk(GameTestHelper helper, double x, double y, double z) {
		return helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(x, y, z));
	}

	private static void aimAt(ServerPlayer player, Entity target) {
		player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
	}

	/** Like someone who lets go as soon as the hammer is ready. */
	private static void chargeAndShoot(GameTestHelper helper, ServerPlayer player) {
		helper.assertTrue(HammerBolt.startCharging(player), "It should begin");
		HammerBolt.release(player);
	}

	private static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	private static int charges(ServerPlayer player) {
		return ThorsHammerItem.slamsIn(player.getInventory().getItem(3));
	}

	/** A strike is good for six attacks of any kind. */
	@GameTest(maxTicks = 520)
	public void strikeIsGoodForSixAttacks(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 0);
		Mob husk = husk(helper, 5.5, 1.0, 5.5);
		helper.assertTrue(ChargedWeapons.charge(player.getMainHandItem()) && charges(player) == 6, "It has " + charges(player) + " charges");
		helper.assertFalse(ChargedWeapons.charge(player.getMainHandItem()), "It should be full");
		GameTestSequence sequence = helper.startSequence().thenIdle(3);

		for (int attack = 1; attack <= 6; attack++) {
			int number = attack;
			boolean slams = attack % 2 == 1;
			sequence.thenExecute(() -> {
				if (slams) {
					helper.assertTrue(GroundSlam.tryToSlam(player), "Attack " + number + " should work");
				} else {
					aimAt(player, husk);
					chargeAndShoot(helper, player);
				}
			}).thenIdle(slams ? 40 : HammerBolt.CHARGE_TICKS + 40).thenExecute(() -> {
				helper.assertTrue(charges(player) == 6 - number, "After attack " + number + " it has " + charges(player) + " charges");
				helper.assertTrue(number == 1 || husk.isRemoved() || husk.isDeadOrDying(), "The husk has " + husk.getHealth() + " health");
			});
		}

		sequence.thenExecute(() -> {
			helper.assertTrue(!player.getMainHandItem().has(Lightning.CHARGE), "It should be empty, but it has " + charges(player) + " charges");
			helper.assertFalse(GroundSlam.tryToSlam(player) || HammerBolt.startCharging(player), "Nothing is left");
		}).thenSucceed();
	}

	/** The strongest leader that there can be, in the best armor. */
	@GameTest(maxTicks = 100)
	public void boltKillsLeaders(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob leader = husk(helper, 5.5, 1.0, 5.5);
		leader.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
		leader.setHealth(100.0F);
		var protection = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
		List<Item> armor = List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
		List<EquipmentSlot> slots = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

		for (int i = 0; i < slots.size(); i++) {
			ItemStack piece = new ItemStack(armor.get(i));
			piece.enchant(protection, 4);
			leader.setItemSlot(slots.get(i), piece);
		}

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, leader);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS - 4)
				.thenExecute(() -> {
					helper.assertTrue(player.hasAttached(HammerBolt.CHARGING), "It should still gather lightning");
					helper.assertFalse(GroundSlam.tryToSlam(player), "Who let go already gets their bolt, and no ground slam instead");
					helper.assertTrue(lost(leader) == 0.0F && charges(player) == 2 && helper.getEntities(Lightning.HAMMER_BOLT).isEmpty(), "That is too early");
				}).thenIdle(8)
				.thenExecute(() -> {
					helper.assertTrue(leader.isDeadOrDying(), "It still has " + leader.getHealth());
					helper.assertTrue(charges(player) == 1 && player.getMainHandItem().getDamageValue() == 2, "The hammer has " + player.getMainHandItem().getComponentsPatch());
					helper.assertFalse(player.hasAttached(HammerBolt.CHARGING), "It should be over");
					helper.assertTrue(ThorsHammerItem.rests(player) && !HammerBolt.startCharging(player), "It should need a pause");
					helper.assertTrue(player.getCurrentSwing() != null && player.getCurrentSwing().animation().equals(HammerBolt.SHOT), "The arm does " + player.getCurrentSwing());
					List<HammerBolt> bolts = helper.getEntities(Lightning.HAMMER_BOLT);
					helper.assertTrue(bolts.size() == 1 && bolts.getFirst().getArcs().isEmpty(), "There are " + bolts);
					Vec3 end = bolts.getFirst().position().add(new Vec3(bolts.getFirst().getWay()));
					helper.assertTrue(end.distanceTo(helper.absoluteVec(new Vec3(5.5, 2.0, 5.5))) < 1.5, "It ends at " + helper.relativeVec(end));
				}).thenIdle(HammerBolt.VISIBLE_TICKS)
				.thenExecute(() -> helper.assertTrue(helper.getEntities(Lightning.HAMMER_BOLT).isEmpty(), "It should be gone"))
				.thenSucceed();
	}

	/** Two hearts for the monsters around it, and nothing for everyone else. */
	@GameTest(maxTicks = 100)
	public void boltJumpsToMonsters(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 1);
		Mob target = husk(helper, 4.5, 1.0, 4.5);
		Mob near = husk(helper, 6.2, 1.0, 4.5);
		Mob beside = husk(helper, 4.5, 1.0, 6.3);
		Mob far = husk(helper, 0.6, 1.0, 7.4);
		helper.setBlock(new BlockPos(4, 4, 4), Blocks.STONE);
		Mob above = husk(helper, 4.5, 5.0, 4.5);
		Mob cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(2.8, 1.0, 5.6));
		Mob villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new Vec3(5.8, 1.0, 2.9));
		Mob piglin = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIFIED_PIGLIN, new Vec3(6.6, 1.0, 6.0));
		TamableAnimal pet = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(3.5, 1.0, 6.8));
		pet.tame(player);

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, target);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> {
					helper.assertTrue(target.isDeadOrDying(), "It still has " + target.getHealth());
					helper.assertTrue(lost(near) == HammerBolt.ARC_DAMAGE && lost(beside) == HammerBolt.ARC_DAMAGE, "The others lost " + lost(near) + " and " + lost(beside));
					helper.assertTrue(lost(far) == 0.0F, "It should not jump that far");
					helper.assertTrue(lost(above) == 0.0F, "It should not jump through stone");
					helper.assertTrue(lost(cow) == 0.0F && lost(villager) == 0.0F && lost(piglin) == 0.0F && lost(pet) == 0.0F, "Only monsters should be hurt");
					helper.assertFalse(near.hasEffect(Lightning.SHOCKED), "It should not stun");
					helper.assertTrue(helper.getEntities(Lightning.HAMMER_BOLT).getFirst().getArcs().size() == 2, "Two arcs should be seen");
					helper.assertTrue(charges(player) == 0 && !HammerBolt.startCharging(player), "The charge should be gone");
				}).thenSucceed();
	}

	/** Whoever aims at an animal wants it, and then others like it are not safe either. */
	@GameTest(maxTicks = 100)
	public void boltJumpsToMoreOfTheSame(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 1);
		Mob target = helper.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(4.5, 1.0, 4.5));
		Mob other = helper.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(6.3, 1.0, 6.3));
		Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new Vec3(3.0, 1.0, 6.3));
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, target);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> helper.assertTrue(target.isDeadOrDying() && lost(other) == HammerBolt.ARC_DAMAGE && lost(pig) == 0.0F,
						"They lost " + lost(target) + ", " + lost(other) + " and " + lost(pig)))
				.thenSucceed();
	}

	/** Pets are not in the way, but walls are. A bolt that hits nobody costs as much as any other. */
	@GameTest(maxTicks = 200)
	public void boltPassesPetsButNotWalls(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob husk = husk(helper, 5.5, 1.0, 1.5);
		TamableAnimal pet = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(3.5, 1.0, 1.5));
		pet.tame(player);
		Mob hidden = husk(helper, 1.5, 1.0, 6.5);

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 4, 3, 4, 4)) {
			helper.setBlock(pos.immutable(), Blocks.STONE);
		}

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					player.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(5.5, 1.3, 1.5)));
					helper.assertTrue(pet.getBoundingBox().inflate(0.3).clip(player.getEyePosition(), helper.absoluteVec(new Vec3(5.5, 1.3, 1.5))).isPresent(), "The pet should be in the way");
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> helper.assertTrue(husk.isDeadOrDying() && lost(pet) == 0.0F, "They lost " + lost(husk) + " and " + lost(pet)))
				.thenIdle(30)
				.thenExecute(() -> {
					aimAt(player, hidden);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> {
					helper.assertTrue(lost(hidden) == 0.0F, "It went through the wall");
					helper.assertTrue(charges(player) == 0, "It should cost a charge anyway");
				}).thenSucceed();
	}

	/** Someone who pushes the player from behind is not in the way, but someone in front is, no matter how close. */
	@GameTest(maxTicks = 200)
	public void boltIgnoresThoseBehind(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob husk = husk(helper, 5.5, 1.0, 5.5);
		Mob villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, SHOOTER);
		int ticks = HammerBolt.CHARGE_TICKS + 4;
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, husk);
					chargeAndShoot(helper, player);
				}).thenExecuteFor(ticks, () -> villager.snapTo(helper.absoluteVec(SHOOTER.add(-0.25, 0.0, -0.25))))
				.thenExecute(() -> {
					helper.assertTrue(lost(villager) == 0.0F && lost(husk) > 0.0F, "The one behind was hit, or nobody");
					helper.assertTrue(charges(player) == 1, "It should cost a charge");
				}).thenIdle(28)
				.thenExecute(() -> chargeAndShoot(helper, player))
				.thenExecuteFor(ticks, () -> villager.snapTo(helper.absoluteVec(SHOOTER.add(0.25, 0.0, 0.25))))
				.thenExecute(() -> helper.assertTrue(lost(villager) > 0.0F, "It went through the one in front"))
				.thenSucceed();
	}

	/** Bosses and those who almost are lose only a quarter as much. */
	@GameTest(maxTicks = 300)
	public void bossesLoseLess(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob ravager = helper.spawnWithNoFreeWill(EntityTypes.RAVAGER, new Vec3(4.5, 1.0, 5.0));
		EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		// Not beside the test, where the land may not be there yet. Then nothing could hit it.
		dragon.snapTo(helper.absoluteVec(new Vec3(3.5, 40.0, 3.5)));
		dragon.setNoAi(true);

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, ravager);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> {
					helper.assertTrue(lost(ravager) == HammerBolt.BOSS_DAMAGE, "The ravager lost " + lost(ravager));
					ravager.discard();
				}).thenIdle(28)
				.thenExecute(() -> {
					helper.getLevel().addFreshEntity(dragon);
					chargeAndShoot(helper, player);
				}).thenExecuteFor(HammerBolt.CHARGE_TICKS + 4, () -> onlyHere(helper, player, dragon, dragon.head))
				.thenExecute(() -> {
					helper.assertTrue(lost(dragon) == HammerBolt.BOSS_DAMAGE, "The dragon lost " + lost(dragon));
					dragon.setHealth(dragon.getMaxHealth());
					player.getInventory().setItem(3, ThorsHammerTest.hammer(2));
				}).thenIdle(28)
				.thenExecute(() -> chargeAndShoot(helper, player))
				// As with every weapon, everything but its head is hard.
				.thenExecuteFor(HammerBolt.CHARGE_TICKS + 4, () -> onlyHere(helper, player, dragon, List.of(dragon.getSubEntities()).stream().filter(part -> part.name.equals("body")).findFirst().orElseThrow()))
				.thenExecute(() -> {
					float lost = lost(dragon);
					dragon.discard();
					helper.assertTrue(lost == HammerBolt.BOSS_DAMAGE / 4.0F + 1.0F, "Its body lost " + lost);
				}).thenSucceed();
	}

	/** Moves everything but this part of the dragon away, and aims at it. */
	private static void onlyHere(GameTestHelper helper, ServerPlayer player, EnderDragon dragon, EnderDragonPart here) {
		for (EnderDragonPart part : dragon.getSubEntities()) {
			part.setPos(helper.absoluteVec(part == here ? new Vec3(4.5, 2.0, 5.0) : new Vec3(3.5, 40.0, 3.5)));
		}

		aimAt(player, here);
	}

	/** Bosses and those who almost are lose only a quarter as much. */
	public void bossesBeside(GameTestHelper helper, String name) {
		ServerPlayer player = shooter(helper, 2);
		Mob ravager = helper.spawnWithNoFreeWill(EntityTypes.RAVAGER, new Vec3(4.5, 1.0, 5.0));
		EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		// Not beside the test, where the land may not be there yet. Then nothing could hit it.
		dragon.snapTo(helper.absoluteVec(new Vec3(3.5, 40.0, 14.0)));
		dragon.setNoAi(true);

		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, ravager);
					chargeAndShoot(helper, player);
				}).thenIdle(HammerBolt.CHARGE_TICKS + 4)
				.thenExecute(() -> {
					helper.assertTrue(lost(ravager) == HammerBolt.BOSS_DAMAGE, "The ravager lost " + lost(ravager));
					ravager.discard();
				}).thenIdle(28)
				.thenExecute(() -> {
					helper.getLevel().addFreshEntity(dragon);
					chargeAndShoot(helper, player);
				}).thenExecuteFor(HammerBolt.CHARGE_TICKS + 4, () -> onlyHereBeside(helper, player, dragon, dragon.head))
				.thenExecute(() -> {
					net.minecraft.server.level.ServerLevel world = helper.getLevel();
					net.minecraft.world.level.ChunkPos there = net.minecraft.world.level.ChunkPos.containing(BlockPos.containing(helper.absoluteVec(new Vec3(3.5, 40.0, 14.0))));
					System.out.println("REPEAT " + name + " lost " + lost(dragon) + ", " + dragon.tickCount + " ticks, known " + (world.getEntity(dragon.getId()) != null) + ", its parts "
							+ world.dragonParts().stream().filter(part -> part.parentMob == dragon).count() + ", goes on " + world.isPositionEntityTicking(dragon.blockPosition())
							+ ", its land is there " + (world.getChunkSource().getChunkNow(there.x(), there.z()) != null) + ", " + charges(player) + " charges");
					helper.assertTrue(lost(dragon) == HammerBolt.BOSS_DAMAGE, "The dragon lost " + lost(dragon));
					dragon.setHealth(dragon.getMaxHealth());
					player.getInventory().setItem(3, ThorsHammerTest.hammer(2));
				}).thenIdle(28)
				.thenExecute(() -> chargeAndShoot(helper, player))
				// As with every weapon, everything but its head is hard.
				.thenExecuteFor(HammerBolt.CHARGE_TICKS + 4, () -> onlyHereBeside(helper, player, dragon, List.of(dragon.getSubEntities()).stream().filter(part -> part.name.equals("body")).findFirst().orElseThrow()))
				.thenExecute(() -> {
					float lost = lost(dragon);
					dragon.discard();
					helper.assertTrue(lost == HammerBolt.BOSS_DAMAGE / 4.0F + 1.0F, "Its body lost " + lost);
				}).thenSucceed();
	}

	/** Moves everything but this part of the dragon away, and aims at it. */
	private static void onlyHereBeside(GameTestHelper helper, ServerPlayer player, EnderDragon dragon, EnderDragonPart here) {
		for (EnderDragonPart part : dragon.getSubEntities()) {
			part.setPos(helper.absoluteVec(part == here ? new Vec3(4.5, 2.0, 5.0) : new Vec3(3.5, 40.0, 14.0)));
		}

		aimAt(player, here);
	}

	/** Whoever lets go too early, puts the hammer away or is stunned keeps the charge. */
	@GameTest(maxTicks = 300)
	public void boltCanBeInterrupted(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob husk = husk(helper, 5.5, 1.0, 5.5);
		Runnable nothingHappened = () -> {
			helper.assertFalse(player.hasAttached(HammerBolt.CHARGING), "It still gathers lightning");
			helper.assertTrue(helper.getEntities(Lightning.HAMMER_BOLT).isEmpty() && lost(husk) == 0.0F, "It went on");
			helper.assertTrue(charges(player) == 2, "It lost some of its charge");
		};
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, husk);
					helper.assertTrue(HammerBolt.startCharging(player), "It should begin");
				}).thenIdle(20)
				.thenExecute(() -> HammerBolt.stopCharging(player))
				.thenIdle(30)
				.thenExecute(nothingHappened)
				// Holding it for longer does nothing by itself.
				.thenExecute(() -> helper.assertTrue(HammerBolt.startCharging(player), "It should begin again"))
				.thenIdle(HammerBolt.CHARGE_TICKS + 20)
				.thenExecute(() -> {
					helper.assertTrue(player.hasAttached(HammerBolt.CHARGING) && charges(player) == 2, "It should wait for the player");
					player.getInventory().setSelectedSlot(4);
				}).thenIdle(2)
				.thenExecute(() -> {
					// Too late to go on.
					player.getInventory().setSelectedSlot(3);
					HammerBolt.release(player);
				}).thenIdle(3)
				.thenExecute(nothingHappened)
				.thenExecute(() -> chargeAndShoot(helper, player))
				.thenIdle(10)
				.thenExecute(() -> player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 20)))
				.thenIdle(HammerBolt.CHARGE_TICKS)
				.thenExecute(nothingHappened)
				.thenExecute(() -> {
					// Nothing wears off by itself without a connection.
					player.removeEffect(Lightning.SHOCKED);
					chargeAndShoot(helper, player);
					ThorsHammerTest.throwAt(player, husk);
				}).thenIdle(3)
				.thenExecute(() -> helper.assertFalse(player.hasAttached(HammerBolt.CHARGING), "The hammer is in the air"))
				.thenIdle(60)
				.thenExecute(() -> helper.assertTrue(charges(player) == 2, whereIsIt(helper, player, husk)))
				.thenSucceed();
	}

	/** The hammer is in the air then, and comes back as always. */
	@GameTest(maxTicks = 100)
	public void throwingEndsTheCharge(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 2);
		Mob husk = husk(helper, 5.5, 1.0, 5.5);
		helper.startSequence().thenIdle(3)
				.thenExecute(() -> {
					aimAt(player, husk);
					chargeAndShoot(helper, player);
					ThorsHammerTest.throwAt(player, husk);
				}).thenIdle(3)
				.thenExecute(() -> helper.assertFalse(player.hasAttached(HammerBolt.CHARGING), "The hammer is in the air"))
				.thenIdle(60)
				.thenExecute(() -> {
					helper.assertTrue(charges(player) == 2, whereIsIt(helper, player, husk));
					helper.assertTrue(lost(husk) > 0.0F && lost(husk) < husk.getMaxHealth(), "The husk lost " + lost(husk));
				}).thenSucceed();
	}

	private static String whereIsIt(GameTestHelper helper, ServerPlayer player, Mob husk) {
		return "It should come back with both charges. In the air: " + helper.getEntities(Lightning.THROWN_HAMMER).stream()
				.map(hammer -> hammer.position().subtract(helper.absoluteVec(Vec3.ZERO)) + (hammer.isReturning() ? " returning" : "")).toList()
				+ ", in the slots: " + java.util.stream.IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem)
				.filter(stack -> !stack.isEmpty()).map(stack -> stack + " " + stack.getComponentsPatch()).toList()
				+ ", the player at " + player.position().subtract(helper.absoluteVec(Vec3.ZERO)) + " alive " + player.isAlive() + ", the husk lost " + lost(husk);
	}

	@GameTest
	public void boltNeedsCharge(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, 0);
		helper.assertFalse(HammerBolt.startCharging(player), "Without a charge");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TRIDENT));
		helper.assertFalse(HammerBolt.startCharging(player), "Without a hammer");
		player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 30));
		player.setItemInHand(InteractionHand.MAIN_HAND, ThorsHammerTest.hammer(1));
		helper.assertFalse(HammerBolt.startCharging(player), "While stunned");
		player.removeEffect(Lightning.SHOCKED);
		player.setItemInHand(InteractionHand.OFF_HAND, player.getMainHandItem());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		helper.assertTrue(HammerBolt.startCharging(player) && player.getAttached(HammerBolt.CHARGING).hand() == InteractionHand.OFF_HAND, "With the other hand");
		HammerBolt.stopCharging(player);
		helper.succeed();
	}
}
