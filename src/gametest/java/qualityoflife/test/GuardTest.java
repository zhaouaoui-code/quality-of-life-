package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.test.KatanaTest.Fighter;

import static qualityoflife.test.KatanaTest.LANDED;
import static qualityoflife.test.KatanaTest.PAUSE;
import static qualityoflife.test.KatanaTest.READY;
import static qualityoflife.test.KatanaTest.assertLost;
import static qualityoflife.test.KatanaTest.click;
import static qualityoflife.test.KatanaTest.cow;
import static qualityoflife.test.KatanaTest.enchanted;
import static qualityoflife.test.KatanaTest.fighter;
import static qualityoflife.test.KatanaTest.ground;
import static qualityoflife.test.KatanaTest.heal;
import static qualityoflife.test.KatanaTest.katana;
import static qualityoflife.test.KatanaTest.keepGoing;
import static qualityoflife.test.KatanaTest.leave;
import static qualityoflife.test.KatanaTest.lost;
import static qualityoflife.test.KatanaTest.measured;
import static qualityoflife.test.KatanaTest.press;
import static qualityoflife.test.KatanaTest.strike;
import static qualityoflife.test.KatanaTest.target;
import static qualityoflife.test.KatanaTest.twoKatanas;

/** Two crossed katanas: what they stop, what it costs, how long it lasts, and that nobody gets around the rest. */
public class GuardTest {
	private static final int FULL = 20;

	/** How somebody tries to stop something. */
	enum Defence {
		KATANAS, SHIELD, NOTHING
	}

	/** Somebody who looks to the east, and the shield is up at once. */
	static Fighter defender(GameTestHelper helper, double x, double z, Defence defence) {
		ItemStack shield = new ItemStack(Items.SHIELD);
		BlocksAttacks blocks = shield.get(DataComponents.BLOCKS_ATTACKS);
		shield.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.0F, blocks.disableCooldownScale(), blocks.damageReductions(), blocks.itemDamage(), blocks.bypassedBy(), blocks.blockSound(), blocks.disableSound()));
		Fighter player = fighter(helper, x, z, defence == Defence.NOTHING ? ItemStack.EMPTY : katana(), switch (defence) {
			case KATANAS -> katana();
			case SHIELD -> shield;
			case NOTHING -> ItemStack.EMPTY;
		});
		player.setYHeadRot(-90.0F);
		// Whoever can't defend themselves has to live through everything.
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
		heal(player);
		return player;
	}

	/** As if nothing had happened before. */
	private static void prepare(Fighter player, Defence defence) {
		heal(player);
		player.removeAllEffects();
		player.clearFire();
		player.setTicksFrozen(0);
		player.setDeltaMovement(Vec3.ZERO);
		player.getFoodData().setFoodLevel(FULL);
		player.getMainHandItem().setDamageValue(0);
		player.getOffhandItem().setDamageValue(0);

		if (defence == Defence.KATANAS) {
			guard(player);
		} else if (defence == Defence.SHIELD) {
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(player.getOffhandItem()));
			player.startUsingItem(InteractionHand.OFF_HAND);
		}
	}

	/** They begin without having to rest. */
	static void guard(ServerPlayer player) {
		player.removeAttached(Guard.CROSSED);
		player.removeAttached(Guard.RESTS);

		if (!Guard.start(player)) {
			throw new IllegalStateException("They don't cross them");
		}
	}

	private static boolean defends(Fighter player, Defence defence) {
		return defence == Defence.KATANAS ? Guard.isOn(player) : player.isBlocking();
	}

	private static int wear(ServerPlayer player, InteractionHand hand) {
		return player.getItemInHand(hand).getDamageValue();
	}

	private static int food(ServerPlayer player) {
		return player.getFoodData().getFoodLevel();
	}

	/** Without an owner, and so the same for every difficulty. */
	static DamageSource arrow(GameTestHelper helper, ServerPlayer player, double distance) {
		return new DamageSource(type(helper, DamageTypes.ARROW), arrowAt(helper.getLevel(), player, distance));
	}

	private static Entity arrowAt(ServerLevel level, ServerPlayer player, double distance) {
		Entity arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
		arrow.setPos(player.getEyePosition().add(distance, 0.0, 0.0));
		return arrow;
	}

	static Holder<DamageType> type(GameTestHelper helper, ResourceKey<DamageType> key) {
		return helper.getLevel().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key);
	}

	/** Whether nothing of this hit from the front reaches them. */
	private static boolean stops(GameTestHelper helper, ServerPlayer player, float damage) {
		heal(player);
		player.hurtServer(player.level(), arrow(helper, player, 1.5), damage);
		boolean stopped = lost(player) == 0.0F;
		heal(player);
		return stopped;
	}

	/** What the server said above their items since the last time, and the names of the sounds that only they heard. */
	static List<String> heard(Fighter player) {
		List<String> messages = new ArrayList<>();

		for (Packet<?> packet : player.messages(Packet.class)) {
			if (packet instanceof ClientboundSetActionBarTextPacket bar) {
				messages.add(describe(bar.text()));
			} else if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) {
				messages.add(describe(chat.content()));
			} else if (packet instanceof ClientboundSoundPacket sound && sound.getSound().value().location().getPath().startsWith("item.katana.")) {
				messages.add(sound.getSound().value().location().getPath());
			}
		}

		return messages;
	}

	private static String describe(Component text) {
		return text.getContents() instanceof TranslatableContents message
				? message.getKey().substring(message.getKey().lastIndexOf('.') + 1) + (message.getArgs().length == 0 ? "" : " " + message.getArgs()[0]) : text.getString();
	}

	// What they stop

	/** Every kind of damage from every side, from somebody, from a projectile, from one that goes through everything, from a place and from nowhere. */
	@GameTest
	public void likeAShield(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 3.5, 2.0, Defence.KATANAS);
		Fighter knight = defender(helper, 3.5, 6.0, Defence.SHIELD);
		ServerLevel level = helper.getLevel();
		Mob zombie = target(helper, EntityTypes.ZOMBIE, 6.0, 4.0);
		AbstractArrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
		AbstractArrow piercing = piercing(level);
		Set<String> stopped = new TreeSet<>();
		Set<String> passes = new TreeSet<>();
		int hits = 0;

		for (Holder<DamageType> type : level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).listElements().toList()) {
			String name = type.unwrapKey().orElseThrow().identifier().getPath();

			for (int angle : new int[] {0, 45, 85, -85, 95, -95, 180}) {
				for (int kind = 0; kind < 5; kind++) {
					boolean[] hurt = {false, false};
					float[] lost = {0.0F, 0.0F};

					for (Fighter player : List.of(samurai, knight)) {
						int i = player == samurai ? 0 : 1;
						prepare(player, i == 0 ? Defence.KATANAS : Defence.SHIELD);
						double turn = Math.toRadians(angle);
						Vec3 pos = player.position().add(2.0 * Math.cos(turn), 0.0, 2.0 * Math.sin(turn));
						List.of(zombie, arrow, piercing).forEach(entity -> entity.setPos(pos));
						DamageSource source = switch (kind) {
							case 0 -> new DamageSource(type, zombie);
							case 1 -> new DamageSource(type, arrow, zombie);
							case 2 -> new DamageSource(type, piercing, zombie);
							case 3 -> new DamageSource(type, pos);
							default -> new DamageSource(type);
						};
						hurt[i] = player.hurtServer(level, source, 4.0F);
						lost[i] = lost(player);
					}

					helper.assertTrue(hurt[0] == hurt[1] && lost[0] == lost[1], name + " of kind " + kind + " at " + angle + " degrees does " + lost[0] + " and with a shield " + lost[1]);
					hits++;

					if (angle == 0 && kind == 0) {
						(lost[0] == 0.0F ? stopped : passes).add(name);
					}

					helper.assertTrue(lost[0] > 0.0F || Math.abs(angle) < 90 && kind != 2 && kind != 4 || !type.is(DamageTypes.MOB_ATTACK), name + " of kind " + kind + " at " + angle + " degrees is stopped");
				}
			}
		}

		measured(hits + " hits do the same as to a shield. From the front they stop " + stopped + " but not " + passes);
		helper.assertTrue(stopped.containsAll(List.of("mob_attack", "player_attack", "arrow", "trident", "fireball", "explosion", "player_explosion", "spit"))
				&& passes.containsAll(List.of("fall", "magic", "sonic_boom", "drown", "on_fire", "lava", "starve")), "They stop " + stopped);
		samurai.removeAttached(Guard.RESTS);
		leave(samurai, knight);
		helper.succeed();
	}

	/** Out of a crossbow that shoots through everybody. */
	private static AbstractArrow piercing(ServerLevel level) {
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		saved.putByte("PierceLevel", (byte) 3);
		AbstractArrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
		arrow.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));

		if (arrow.getPierceLevel() != 3) {
			throw new IllegalStateException("It pierces " + arrow.getPierceLevel());
		}

		return arrow;
	}

	/** What is left of something that somebody tried to stop. */
	private record Harm(float lost, Set<String> effects, boolean burns, boolean isUp) {
		static Harm of(Fighter player, Defence defence) {
			return new Harm(KatanaTest.lost(player), player.getActiveEffects().stream().map(effect -> effect.getEffect().unwrapKey().orElseThrow().identifier().getPath()).collect(Collectors.toCollection(TreeSet::new)),
					player.getRemainingFireTicks() > 0, defends(player, defence));
		}

		boolean isNone() {
			return this.lost == 0.0F && this.effects.isEmpty() && !this.burns;
		}
	}

	/** Every mob that can hit somebody does it, also those of this mod, with whatever its hits do besides the damage. */
	@GameTest
	public void everyMob(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 2.5, 1.5, Defence.KATANAS);
		Fighter knight = defender(helper, 2.5, 4.0, Defence.SHIELD);
		Fighter nobody = defender(helper, 2.5, 6.5, Defence.NOTHING);
		TreeMap<String, Harm> harms = new TreeMap<>();
		Set<String> breaks = new TreeSet<>();
		Set<String> harmless = new TreeSet<>();

		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (!(type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Mob example) || !example.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
				continue;
			}

			String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
			Harm katanas = hitBy(helper, type, samurai, Defence.KATANAS);
			Harm shield = hitBy(helper, type, knight, Defence.SHIELD);
			Harm harm = hitBy(helper, type, nobody, Defence.NOTHING);
			helper.assertTrue(katanas.equals(shield) && katanas.isNone(), name + " did " + katanas + ", to a shield " + shield + " and to nobody " + harm);

			if (!katanas.isUp) {
				breaks.add(name);
			}

			if (harm.isNone()) {
				harmless.add(name);
			} else {
				harms.put(name, harm);
			}
		}

		measured("they stop all of " + harms.size() + " mobs: " + harms.entrySet().stream().map(entry -> entry.getKey() + " " + entry.getValue().lost + (entry.getValue().burns ? " fire" : "") + (entry.getValue().effects.isEmpty() ? "" : " " + entry.getValue().effects)).toList()
				+ ". These break it open, as they do with a shield: " + breaks + ". These harm nobody like this: " + harmless);
		helper.assertTrue(harms.keySet().containsAll(List.of("husk", "zombie", "cave_spider", "wither_skeleton", "ravager", "warden", "hoglin", "iron_golem")), "Only " + harms.keySet() + " do anything");
		helper.assertTrue(harms.get("bee").effects.contains("poison") && harms.get("wither_skeleton").effects.contains("wither"), "There is no poison to stop");
		leave(samurai, knight, nobody);
		helper.succeed();
	}

	private static Harm hitBy(GameTestHelper helper, EntityType<?> type, Fighter player, Defence defence) {
		Mob mob = (Mob) type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		mob.setNoAi(true);
		mob.snapTo(player.getX() + 1.5, player.getY(), player.getZ(), 90.0F, 0.0F);
		helper.getLevel().addFreshEntity(mob);
		prepare(player, defence);
		mob.doHurtTarget(helper.getLevel(), player);
		Harm harm = Harm.of(player, defence);
		mob.discard();
		return harm;
	}

	/** Everything that flies and hits somebody, also what this mod throws, for real. Walls keep the explosions apart. */
	@GameTest(maxTicks = 1200, padding = 8)
	public void everythingThatFlies(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.BEDROCK));
		List.of(0, 3, 4, 7).forEach(z -> BlockPos.betweenClosed(0, 1, z, 7, 4, z).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.BEDROCK)));
		Fighter samurai = defender(helper, 2.5, 2.0, Defence.KATANAS);
		Fighter knight = defender(helper, 2.5, 6.0, Defence.SHIELD);
		Fighter nobody = defender(helper, 2.5, 2.0, Defence.NOTHING);
		nobody.snapTo(0.0, -40.0, 0.0);
		List<EntityType<?>> types = new ArrayList<>();

		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			// What a fisher throws needs the fisher, and the others leave something that stays for a long time.
			if (type != EntityTypes.FISHING_BOBBER && type != EntityTypes.LINGERING_POTION && type != Dynamite.THROWN_GAS_BOMB
					&& type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Projectile) {
				types.add(type);
			}
		}

		var sequence = helper.startSequence();
		TreeMap<String, List<Harm>> harms = new TreeMap<>();

		for (EntityType<?> type : types) {
			for (List<Defence> defences : List.of(List.of(Defence.KATANAS, Defence.SHIELD), List.of(Defence.NOTHING))) {
				sequence.thenExecute(() -> {
					boolean alone = defences.size() == 1;
					samurai.snapTo(alone ? helper.absoluteVec(new Vec3(0.0, 40.0, 0.0)) : helper.absoluteVec(new Vec3(2.5, 1.0, 2.0)), -90.0F, 0.0F);
					nobody.snapTo(alone ? helper.absoluteVec(new Vec3(2.5, 1.0, 2.0)) : helper.absoluteVec(new Vec3(0.0, 40.0, 0.0)), -90.0F, 0.0F);

					for (Defence defence : Defence.values()) {
						Fighter player = defence == Defence.KATANAS ? samurai : defence == Defence.SHIELD ? knight : nobody;
						prepare(player, defence);

						if (defences.contains(defence)) {
							throwAt(helper, type, player);
						}
					}
				}).thenIdle(12).thenExecute(() -> {
					List<Harm> all = harms.computeIfAbsent(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), name -> new ArrayList<>());

					for (Defence defence : defences) {
						all.add(Harm.of(defence == Defence.KATANAS ? samurai : defence == Defence.SHIELD ? knight : nobody, defence));
					}

					helper.getLevel().getEntitiesOfClass(Entity.class, helper.getBounds().inflate(1.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
					// Some of them leave fire, or powder snow.
					BlockPos.betweenClosed(0, 1, 0, 7, 4, 7).forEach(pos -> {
						if (!helper.getBlockState(pos).is(Blocks.BEDROCK)) {
							helper.setBlock(pos.immutable(), Blocks.AIR);
						}
					});
				});
			}
		}

		sequence.thenExecute(() -> {
			harms.forEach((name, all) -> measured("flying at katanas, a shield and nobody, " + name + " does " + all));
			harms.forEach((name, all) -> helper.assertTrue(all.get(0).effects.equals(all.get(1).effects) && all.get(0).burns == all.get(1).burns && Math.abs(all.get(0).lost - all.get(1).lost) < (name.equals("minecraft:fireball") ? 2.5F : 1.0F),
					name + " does " + all.get(0) + " instead of " + all.get(1)));

			for (String name : List.of("minecraft:arrow", "minecraft:spectral_arrow", "minecraft:trident", "minecraft:small_fireball", "minecraft:shulker_bullet", "minecraft:wither_skull", "minecraft:llama_spit",
					"quality_of_life:obsidian_shuriken", "quality_of_life:shulker_bullet")) {
				helper.assertTrue(harms.get(name).get(0).isNone() && !harms.get(name).get(2).isNone(), name + " does " + harms.get(name));
			}

			// The fire that it leaves now and then burns whoever stands in it.
			List<Harm> fireball = harms.get("minecraft:fireball");
			helper.assertTrue(fireball.get(0).lost <= 2.0F && fireball.get(2).lost > 5.0F, "minecraft:fireball does " + fireball);
			leave(samurai, knight, nobody);
		}).thenSucceed();
	}

	/** Out of the hands of a zombie that stands there. */
	private static void throwAt(GameTestHelper helper, EntityType<?> type, Fighter player) {
		ServerLevel level = helper.getLevel();
		Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(6.5, 1.0, player.position().z - helper.absoluteVec(Vec3.ZERO).z));
		Projectile projectile = (Projectile) type.create(level, EntitySpawnReason.COMMAND);
		projectile.setOwner(zombie);
		projectile.setPos(player.getEyePosition().add(2.5, -0.3, 0.0));
		projectile.shoot(-1.0, 0.0, 0.0, 1.5F, 0.0F);

		if (projectile instanceof AbstractHurtingProjectile) {
			projectile.setDeltaMovement(-1.0, 0.0, 0.0);
		} else if (projectile instanceof ShulkerBullet) {
			// They are slow, and one without a target falls down. A fast one would only hit behind the player.
			projectile.setPos(player.getEyePosition().add(1.2, -0.3, 0.0));
			projectile.setDeltaMovement(-0.4, 0.0, 0.0);
		}

		level.addFreshEntity(projectile);
	}

	/** Arrows that come from the front are stopped, also if they only graze a side. */
	@GameTest
	public void arrowsFromTheSide(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 2.5, 1.5, Defence.KATANAS);
		Fighter knight = defender(helper, 2.5, 6.0, Defence.SHIELD);
		TreeMap<Integer, List<Integer>> passed = new TreeMap<>();

		for (int angle : new int[] {-100, -85, -60, -45, 0, 45, 60, 85, 100, 180}) {
			int[] passes = {0, 0};

			for (double beside = -0.25; beside < 0.3; beside += 0.125) {
				for (Fighter player : List.of(samurai, knight)) {
					int i = player == samurai ? 0 : 1;
					prepare(player, i == 0 ? Defence.KATANAS : Defence.SHIELD);
					Vec3 from = new Vec3(Math.cos(Math.toRadians(angle)), 0.0, Math.sin(Math.toRadians(angle)));
					AbstractArrow arrow = EntityTypes.ARROW.create(helper.getLevel(), EntitySpawnReason.COMMAND);
					arrow.setPos(player.position().add(from.scale(1.2)).add(-from.z * beside, 1.2, from.x * beside));
					arrow.shoot(-from.x, 0.0, -from.z, 1.6F, 0.0F);

					for (int tick = 0; tick < 3 && !arrow.isRemoved() && arrow.getDeltaMovement().dot(from) < 0.0; tick++) {
						arrow.tick();
					}

					boolean isBack = !arrow.isRemoved() && arrow.getDeltaMovement().dot(from) > 0.0;
					helper.assertTrue(isBack == (lost(player) == 0.0F), "At " + angle + " degrees and " + beside + " beside the middle it does " + lost(player) + " and flies on with " + arrow.getDeltaMovement());
					passes[i] += isBack ? 0 : 1;
					arrow.discard();
				}
			}

			passed.put(angle, List.of(passes[0], passes[1]));
		}

		measured("of 5 arrows from each angle, so many get past katanas and past a shield: " + passed);
		passed.forEach((angle, passes) -> helper.assertTrue(Math.abs(angle) < 90 ? passes.get(0) == 0 : passes.get(0).equals(passes.get(1)), "At " + angle + " degrees " + passes.get(0) + " arrows get past them, and " + passes.get(1) + " past a shield"));
		helper.assertTrue(passed.get(180).get(0) == 5, "They stop arrows from behind");
		leave(samurai, knight);
		helper.succeed();
	}

	@GameTest(maxTicks = 100, padding = 8)
	public void creeper(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.BEDROCK));
		BlockPos.betweenClosed(0, 1, 3, 7, 4, 4).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.BEDROCK));
		Fighter samurai = defender(helper, 1.5, 1.5, Defence.KATANAS);
		Fighter knight = defender(helper, 1.5, 6.5, Defence.SHIELD);
		Creeper first = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, new Vec3(3.5, 1.0, 1.5));
		Creeper second = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, new Vec3(3.5, 1.0, 6.5));
		first.ignite();
		helper.startSequence().thenIdle(10).thenExecute(() -> prepare(samurai, Defence.KATANAS)).thenWaitUntil(() -> helper.assertTrue(first.isRemoved(), "It is still there")).thenExecute(() -> {
			measured("a creeper 2 blocks away does " + lost(samurai) + ", and it costs " + (FULL - food(samurai)) + " food and wears each katana out by " + wear(samurai, InteractionHand.MAIN_HAND));
			// It would have been a lot.
			helper.assertTrue(lost(samurai) == 0.0F && food(samurai) == FULL - 3 && wear(samurai, InteractionHand.MAIN_HAND) == 6, "It did " + lost(samurai) + " and cost " + (FULL - food(samurai)) + " food");
			prepare(knight, Defence.SHIELD);
			second.ignite();
		}).thenWaitUntil(() -> helper.assertTrue(second.isRemoved(), "The other one is still there")).thenExecute(() -> {
			helper.assertTrue(lost(knight) == 0.0F, "To a shield it does " + lost(knight));
			leave(samurai, knight);
		}).thenSucceed();
	}

	/** Arrows fly back, whoever hits it is pushed away, and nobody sees or hears that they are hurt. */
	@GameTest(maxTicks = 60)
	public void whatHappensToTheOthers(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 1.5, 1.5, Defence.KATANAS);
		Fighter knight = defender(helper, 1.5, 6.0, Defence.SHIELD);
		List<Entity> arrows = new ArrayList<>();
		List<Vec3> pushes = new ArrayList<>();

		for (Fighter player : List.of(samurai, knight)) {
			prepare(player, player == samurai ? Defence.KATANAS : Defence.SHIELD);
			Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(3.0, 1.0, player == samurai ? 1.5 : 6.0));
			husk.setNoAi(true);
			husk.setOnGround(true);
			player.messages(Packet.class);
			husk.doHurtTarget(helper.getLevel(), player);
			pushes.add(husk.getDeltaMovement());
			helper.assertTrue(player.getDeltaMovement().horizontalDistance() < 0.01, "They were pushed by " + player.getDeltaMovement());
			husk.discard();
			AbstractArrow arrow = EntityTypes.ARROW.create(helper.getLevel(), EntitySpawnReason.COMMAND);
			arrow.setPos(player.getEyePosition().add(2.5, -0.3, 0.0));
			arrow.shoot(-1.0, 0.0, 0.0, 1.5F, 0.0F);
			helper.getLevel().addFreshEntity(arrow);
			arrows.add(arrow);
		}

		// A shield doesn't even do that.
		helper.assertTrue(pushes.get(0).x > 0.25 && pushes.get(0).x < 0.35 && pushes.get(0).y < 0.1 && pushes.get(1).x < pushes.get(0).x, "They are pushed by " + pushes);
		helper.assertTrue(heard(samurai).equals(List.of("item.katana.block")), "They heard something else");
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			measured("a husk is pushed by " + pushes + ", and the arrows fly on with " + arrows.stream().map(Entity::getDeltaMovement).toList());
			helper.assertTrue(arrows.stream().allMatch(arrow -> !arrow.isRemoved() && arrow.getDeltaMovement().x > 0.0), "The arrows don't come back");
			helper.assertTrue(samurai.getArrowCount() == 0, "An arrow sticks in them");
			leave(samurai, knight);
		}).thenSucceed();
	}

	/** An axe stops it like a shield, but only after this hit. */
	@GameTest
	public void axes(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(samurai, Defence.KATANAS);
		Mob vindicator = target(helper, EntityTypes.VINDICATOR, 4.0, 2.5);
		vindicator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
		vindicator.doHurtTarget(helper.getLevel(), samurai);
		helper.assertTrue(lost(samurai) == 0.0F && food(samurai) < FULL, "The hit with the axe was not stopped");
		helper.assertFalse(Guard.isOn(samurai) || samurai.hasAttached(Guard.CROSSED), "They still have them crossed");
		helper.assertTrue(samurai.getAttachedOrElse(Guard.RESTS, 0) == Guard.REST && samurai.getCooldowns().isOnCooldown(samurai.getMainHandItem()), "They don't rest");
		helper.assertFalse(stops(helper, samurai, 4.0F), "The next hit is stopped too");
		leave(samurai);
		helper.succeed();
	}

	/** A player with an axe, one with two katanas, who cuts twice or three times, and somebody who sweeps. */
	@GameTest(maxTicks = 100)
	public void otherPlayers(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 4.5, 2.5, Defence.KATANAS);
		samurai.setYRot(90.0F);
		samurai.setYHeadRot(90.0F);
		Fighter enemy = fighter(helper, 2.5, 2.5, katana(), katana());
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			click(enemy, samurai);
			helper.assertTrue(lost(samurai) > 0.0F, "They can't hurt each other");
			samurai.setDeltaMovement(Vec3.ZERO);
			samurai.snapTo(helper.absoluteVec(new Vec3(4.5, 1.0, 2.5)), 90.0F, 0.0F);
		}).thenIdle(PAUSE).thenExecute(() -> {
			prepare(samurai, Defence.KATANAS);
			click(enemy, samurai);
		}).thenIdle(LANDED).thenExecute(() -> {
			int hits = samurai.getAttachedOrThrow(Guard.CROSSED).hits();
			measured("a click for two cuts at two crossed katanas is " + hits + " hits, and costs " + (FULL - food(samurai)) + " food");
			helper.assertTrue(lost(samurai) == 0.0F && hits >= 2 && food(samurai) == FULL - hits && wear(samurai, InteractionHand.MAIN_HAND) == 2 * hits, "It did " + lost(samurai) + " with " + hits + " hits for " + (FULL - food(samurai)));
			enemy.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
			enemy.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		}).thenIdle(25).thenExecute(() -> {
			click(enemy, samurai);
			helper.assertTrue(lost(samurai) == 0.0F && !Guard.isOn(samurai), "An axe of a player did " + lost(samurai));
			leave(samurai, enemy);
		}).thenSucceed();
	}

	/** Somebody who only touches them hurts them a few times, and not twenty times in a second. */
	@GameTest(maxTicks = 80)
	public void slimes(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(samurai, Defence.KATANAS);
		Slime slime = EntityTypes.SLIME.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		slime.setSize(4, true);
		slime.snapTo(helper.absoluteVec(new Vec3(3.6, 1.0, 2.5)), 90.0F, 0.0F);
		int[] ticks = {0};
		helper.onEachTick(() -> {
			if (ticks[0]++ < 40) {
				slime.setPos(helper.absoluteVec(new Vec3(3.6, 1.0, 2.5)));
				slime.playerTouch(samurai);
			}
		});
		helper.startSequence().thenIdle(40).thenExecute(() -> {
			int hits = samurai.getAttachedOrThrow(Guard.CROSSED).hits();
			measured("a slime that touches them for 40 ticks is " + hits + " hits");
			helper.assertTrue(lost(samurai) == 0.0F && hits >= 3 && hits <= 5 && wear(samurai, InteractionHand.OFF_HAND) == 2 * hits, "It is " + hits + " hits and did " + lost(samurai));
			leave(samurai);
		}).thenSucceed();
	}

	// What it costs

	@GameTest
	public void costs(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		player.getFoodData().setSaturation(5.0F);
		List<String> steps = new ArrayList<>();
		// Three light hits, one that is almost hard, two hard ones, and some more.
		float[] damages = {1.0F, 3.0F, 4.0F, 9.9F, 10.0F, 43.0F, 2.0F};
		int[] foods = {19, 18, 17, 16, 14, 14, 14};
		int[] wears = {2, 4, 6, 8, 14, 20, 22};

		for (int i = 0; i < damages.length; i++) {
			helper.assertTrue(stops(helper, player, damages[i]), "A hit of " + damages[i] + " was not stopped");
			steps.add(food(player) + " food and " + wear(player, InteractionHand.MAIN_HAND) + " and " + wear(player, InteractionHand.OFF_HAND) + " wear");
			helper.assertTrue(food(player) == foods[i] && wear(player, InteractionHand.MAIN_HAND) == wears[i] && wear(player, InteractionHand.OFF_HAND) == wears[i], "After a hit of " + damages[i] + ": " + steps);
		}

		helper.assertTrue(player.getFoodData().getSaturationLevel() == 5.0F && player.getAttachedOrThrow(Guard.CROSSED).hits() == damages.length, "It took saturation");

		// The same from behind costs nothing.
		heal(player);
		player.hurtServer(player.level(), arrow(helper, player, -1.5), 4.0F);
		helper.assertTrue(lost(player) == 4.0F && food(player) == 14 && wear(player, InteractionHand.MAIN_HAND) == 22, "A hit from behind did " + lost(player));

		// The next block has its own 6.
		player.removeAttached(Guard.CROSSED);
		heal(player);
		leave(player);
		helper.succeed();
	}

	@GameTest
	public void nothingInCreative(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		player.setGameMode(GameType.CREATIVE);
		prepare(player, Defence.KATANAS);
		player.getFoodData().setFoodLevel(0);
		player.hurtServer(player.level(), arrow(helper, player, 1.5), 15.0F);
		player.hurtServer(player.level(), new DamageSource(type(helper, DamageTypes.ARROW), arrowAt(player.level(), player, 1.5)), 15.0F);
		helper.assertTrue(player.getAttachedOrThrow(Guard.CROSSED).hits() == 0 && lost(player) == 0.0F, "Somebody in creative mode was hit");
		player.getFoodData().setFoodLevel(FULL);
		// Nothing hits them there, but something else may ask for it.
		Guard.onBlocked(player, arrow(helper, player, 1.5), 15.0F);
		helper.assertTrue(player.getAttachedOrThrow(Guard.CROSSED).hits() == 1, "It was not stopped");
		helper.assertTrue(food(player) == FULL && wear(player, InteractionHand.MAIN_HAND) == 0 && wear(player, InteractionHand.OFF_HAND) == 0, "It costs " + (FULL - food(player)) + " food and " + wear(player, InteractionHand.MAIN_HAND) + " wear");
		player.removeAttached(Guard.RESTS);
		leave(player);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.PEACEFUL)
	public void noHungerInPeace(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		Difficulty before = level.getDifficulty();
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		level.getServer().setDifficulty(Difficulty.PEACEFUL, true);

		try {
			helper.assertTrue(stops(helper, player, 12.0F), "It was not stopped");
			helper.assertTrue(food(player) == FULL && wear(player, InteractionHand.MAIN_HAND) == 6 && !Guard.isTooHungry(player), "It costs food in peace");
		} finally {
			level.getServer().setDifficulty(before, true);
		}

		leave(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void hungry(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		player.getFoodData().setFoodLevel(0);
		heard(player);
		helper.assertFalse(Guard.start(player) || Guard.isOn(player) || player.hasAttached(Guard.RESTS), "They cross them without any food");
		List<String> heard = heard(player);
		helper.assertTrue(heard.equals(List.of("hungry")), "The player only reads " + heard);
		player.getFoodData().setFoodLevel(1);
		guard(player);

		for (int i = 0; i < 3; i++) {
			helper.assertTrue(stops(helper, player, 10.0F) && food(player) == 0, "With one point of food hit " + i + " is not stopped, or they have " + food(player));
		}

		leave(player);
		helper.succeed();
	}

	/** The hit that breaks one of them is still stopped. */
	@GameTest
	public void breaking(GameTestHelper helper) {
		ground(helper);

		for (InteractionHand hand : InteractionHand.values()) {
			Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
			prepare(player, Defence.KATANAS);
			player.getItemInHand(hand).setDamageValue(katana().getMaxDamage() - 1);
			helper.assertTrue(stops(helper, player, 4.0F), "The hit that broke one was not stopped");
			ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
			helper.assertTrue(player.getItemInHand(hand).isEmpty() && other.getDamageValue() == 2, "They have " + player.getMainHandItem() + " and " + player.getOffhandItem());
			helper.assertFalse(Guard.isOn(player) || player.hasAttached(Guard.CROSSED) || stops(helper, player, 4.0F), "They go on with one katana");
			helper.assertTrue(player.getAttachedOrElse(Guard.RESTS, 0) == Guard.REST, "They don't rest");
			leave(player);
		}

		helper.succeed();
	}

	@GameTest
	public void unbreaking(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		player.setItemInHand(InteractionHand.MAIN_HAND, enchanted(helper, katana(), Enchantments.UNBREAKING, 3));

		for (int i = 0; i < 50; i++) {
			stops(helper, player, 4.0F);
		}

		measured("50 hits wear a katana with Unbreaking III out by " + wear(player, InteractionHand.MAIN_HAND) + " and another one by " + wear(player, InteractionHand.OFF_HAND));
		helper.assertTrue(wear(player, InteractionHand.OFF_HAND) == 100 && wear(player, InteractionHand.MAIN_HAND) > 5 && wear(player, InteractionHand.MAIN_HAND) < 50, "Unbreaking doesn't work");
		leave(player);
		helper.succeed();
	}

	/** Twenty arrows and three husks in the same tick. */
	@GameTest
	public void allAtOnce(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		heard(player);

		for (int i = 0; i < 20; i++) {
			player.hurtServer(player.level(), arrow(helper, player, 1.5), 4.0F);
		}

		for (double z : new double[] {1.8, 2.5, 3.2}) {
			target(helper, EntityTypes.HUSK, 3.8, z).doHurtTarget(player.level(), player);
		}

		List<String> heard = heard(player);
		helper.assertTrue(lost(player) == 0.0F && food(player) == FULL - Guard.MOST_FOOD && wear(player, InteractionHand.MAIN_HAND) == 46, "They lost " + lost(player) + " and have " + food(player) + " food and " + wear(player, InteractionHand.MAIN_HAND) + " wear");
		helper.assertTrue(heard.equals(List.of("item.katana.block")), "One hears " + heard);
		leave(player);
		helper.succeed();
	}

	/** Neither the statistics nor the advancement for shields. */
	@GameTest
	public void isNoShield(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = defender(helper, 2.5, 1.5, Defence.KATANAS);
		Fighter knight = defender(helper, 2.5, 6.0, Defence.SHIELD);
		AdvancementHolder advancement = helper.getLevel().getServer().getAdvancements().get(Identifier.withDefaultNamespace("story/deflect_arrow"));

		for (Fighter player : List.of(samurai, knight)) {
			prepare(player, player == samurai ? Defence.KATANAS : Defence.SHIELD);
			player.hurtServer(player.level(), arrow(helper, player, 1.5), 4.0F);
			helper.assertTrue(lost(player) == 0.0F, "It was not stopped");
			int blocked = player.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_BLOCKED_BY_SHIELD));
			boolean done = player.getAdvancements().getOrStartProgress(advancement).isDone();
			helper.assertTrue(blocked == (player == samurai ? 0 : 40) && done == (player == knight), (player == samurai ? "Katanas" : "A shield") + " count as " + blocked + ", and the advancement is " + done);
		}

		leave(samurai, knight);
		helper.succeed();
	}

	// How long it lasts

	/** From the first tick to the last one, then a hit that hurts, then the rest, and then everything again. */
	@GameTest(maxTicks = 460)
	public void time(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		heard(player);
		helper.assertTrue(stops(helper, player, 4.0F) && Guard.start(player), "It doesn't begin at once");
		int[] ticks = {0, 0, 0};
		List<String> heard = new ArrayList<>();
		long start = helper.getLevel().getGameTime();
		helper.onEachTick(() -> {
			long time = helper.getLevel().getGameTime() - start;

			if (Guard.isOn(player) && ticks[1] == 0) {
				ticks[0]++;
				helper.assertTrue(stops(helper, player, 0.5F), "At " + time + " it stops nothing");
			} else if (player.hasAttached(Guard.RESTS)) {
				ticks[1]++;
				helper.assertFalse(stops(helper, player, 0.5F), "At " + time + " it still stops something");
				helper.assertTrue(player.getCooldowns().isOnCooldown(katana()), "At " + time + " nobody sees that they rest");
				helper.assertFalse(player.hasAttached(Guard.CROSSED), "At " + time + " everybody still sees them crossed");

				if (ticks[1] % 40 == 1 || player.getAttachedOrElse(Guard.RESTS, 0) == 20) {
					heard(player);
					helper.assertFalse(Guard.start(player), "They can do it again after " + time);
					heard.addAll(heard(player));
				}
			} else if (ticks[2] == 0) {
				ticks[2] = (int) time;
				List<String> sounds = heard(player);
				helper.assertTrue(sounds.contains("item.katana.ready"), "Nobody hears that they are ready, only " + sounds);
			}
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ticks[2] > 0, "They rest forever")).thenExecute(() -> {
			measured("they stay crossed for " + ticks[0] + " ticks and rest for " + ticks[1] + ", and the player reads " + heard);
			helper.assertTrue(Math.abs(ticks[0] - Guard.TICKS) <= 1 && Math.abs(ticks[1] - Guard.REST) <= 1, "It lasts for " + ticks[0] + " ticks, and they rest for " + ticks[1]);
			helper.assertTrue(heard.contains("rests 15") && heard.contains("rests 7") && heard.contains("rests_one"), "The player reads " + heard);
		}).thenIdle(4).thenExecute(() -> {
			helper.assertFalse(player.getCooldowns().isOnCooldown(katana()), "The katanas still look as if they rest");
			helper.assertTrue(Guard.start(player) && stops(helper, player, 4.0F), "They can't do it again");
			leave(player);
		}).thenSucceed();
	}

	/** One of them goes away, another slot, a fall into bed, and so on. */
	@GameTest(maxTicks = 60)
	public void endingEarly(GameTestHelper helper) {
		ground(helper);
		record Event(String name, boolean ends, Consumer<Fighter> event) {
		}

		List<Event> events = List.of(
				new Event("another slot", true, player -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5))),
				new Event("dropping one", true, player -> press(player, ServerboundPlayerActionPacket.Action.DROP_ITEM)),
				new Event("putting one away", true, player -> player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY)),
				new Event("a hammer instead", true, player -> player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Lightning.THORS_HAMMER))),
				new Event("a Dash Katana in the main hand", true, player -> player.setItemInHand(InteractionHand.MAIN_HAND, DashTest.dashKatana())),
				new Event("a Dash Katana in the other hand", true, player -> player.setItemInHand(InteractionHand.OFF_HAND, DashTest.dashKatana())),
				new Event("spectating", true, player -> player.setGameMode(GameType.SPECTATOR)),
				new Event("exchanging them", false, player -> press(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND)),
				new Event("another pair", false, player -> {
					player.setItemInHand(InteractionHand.MAIN_HAND, katana());
					player.setItemInHand(InteractionHand.OFF_HAND, katana());
				}));
		List<Fighter> players = new ArrayList<>();

		for (int i = 0; i < events.size(); i++) {
			Fighter player = defender(helper, 0.5 + i % 7, i < 7 ? 2.5 : 5.5, Defence.KATANAS);
			prepare(player, Defence.KATANAS);
			players.add(player);
		}

		helper.startSequence().thenIdle(5).thenExecute(() -> {
			for (int i = 0; i < events.size(); i++) {
				Event event = events.get(i);
				Fighter player = players.get(i);
				helper.assertTrue(Guard.isOn(player), "Before " + event.name + " they don't have them crossed");
				event.event.accept(player);

				// Nothing can hit a spectator, and so it is soon enough in the next tick.
				if (player.gameMode() == GameType.SURVIVAL) {
					helper.assertTrue(Guard.isOn(player) != event.ends, "With " + event.name + " it " + (event.ends ? "doesn't end" : "ends"));
					helper.assertTrue(stops(helper, player, 4.0F) != event.ends, "With " + event.name + " they stop the wrong things");
				}
			}
		}).thenIdle(2).thenExecute(() -> {
			for (int i = 0; i < events.size(); i++) {
				Fighter player = players.get(i);
				helper.assertTrue(player.hasAttached(Guard.CROSSED) != events.get(i).ends, "After " + events.get(i).name + " others see something else");
				// Taking them back into the hands doesn't go on with it.
				player.setGameMode(GameType.SURVIVAL);
				player.setItemInHand(InteractionHand.MAIN_HAND, katana());
				player.setItemInHand(InteractionHand.OFF_HAND, katana());
				helper.assertTrue(Guard.isOn(player) != events.get(i).ends && Guard.start(player) != events.get(i).ends, "After " + events.get(i).name + " they begin again");
				leave(player);
			}
		}).thenSucceed();
	}

	/** With anything else than two Slash Katanas the key does nothing. For one of each see {@link KatanaPairTest}. */
	@GameTest
	public void onlyTwoKatanas(GameTestHelper helper) {
		ground(helper);
		List<List<ItemStack>> hands = List.of(List.of(katana(), ItemStack.EMPTY), List.of(ItemStack.EMPTY, katana()), List.of(katana(), new ItemStack(Items.SHIELD)),
				List.of(katana(), new ItemStack(Lightning.THORS_HAMMER)), List.of(new ItemStack(Lightning.THORS_HAMMER), katana()), List.of(katana(), new ItemStack(Items.IRON_SWORD)),
				List.of(new ItemStack(Items.TOTEM_OF_UNDYING), katana()), List.of(DashTest.dashKatana(), DashTest.dashKatana()), List.of(ItemStack.EMPTY, ItemStack.EMPTY));

		for (List<ItemStack> hand : hands) {
			Fighter player = fighter(helper, 2.5, 2.5, hand.get(0).copy(), hand.get(1).copy());
			player.setYHeadRot(-90.0F);
			heard(player);
			helper.assertFalse(Guard.start(player) || Guard.isOn(player) || player.hasAttached(Guard.RESTS), "They cross " + hand);
			helper.assertTrue(heard(player).isEmpty() && !stops(helper, player, 4.0F), "Something happens with " + hand);
			leave(player);
		}

		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		player.setGameMode(GameType.SPECTATOR);
		helper.assertFalse(Guard.start(player), "Spectators cross them");
		player.setGameMode(GameType.SURVIVAL);
		helper.setBlock(new BlockPos(2, 1, 2), Blocks.STRAW_BED);
		player.startSleeping(helper.absolutePos(new BlockPos(2, 1, 2)));
		helper.assertTrue(player.isSleeping(), "They don't sleep");
		helper.assertFalse(Guard.start(player), "They do it in bed");
		player.stopSleeping();
		player.kill(player.level());
		helper.assertFalse(Guard.start(player), "The dead cross them");
		leave(player);
		helper.succeed();
	}

	/** Other katanas, dropping them, dying, leaving, and a clock that somebody changed. */
	@GameTest(maxTicks = 120)
	public void nobodyGetsAroundTheRest(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		ServerLevel level = helper.getLevel();
		helper.startSequence().thenIdle(3).thenExecute(() -> player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY)).thenIdle(20).thenExecute(() -> {
			int left = player.getAttachedOrThrow(Guard.RESTS);
			helper.assertTrue(left < Guard.REST && left > Guard.REST - 25, "They rest for " + left);
			player.setItemInHand(InteractionHand.MAIN_HAND, katana());
			player.setItemInHand(InteractionHand.OFF_HAND, katana());
			helper.assertFalse(Guard.start(player), "They do it with others");
			press(player, ServerboundPlayerActionPacket.Action.DROP_ITEM);
			ItemEntity dropped = helper.getEntities(EntityTypes.ITEM).getFirst();
			player.setItemInHand(InteractionHand.MAIN_HAND, dropped.getItem().copy());
			dropped.discard();
			helper.assertFalse(Guard.start(player), "They do it after dropping them");

			// The game is closed and opened again.
			TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			player.saveWithoutId(saved);
			Fighter later = defender(helper, 5.5, 5.5, Defence.KATANAS);
			later.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
			helper.assertTrue(later.getAttachedOrElse(Guard.RESTS, 0) == left && !Guard.start(later), "After leaving they rest for " + later.getAttachedOrElse(Guard.RESTS, 0));
			leave(later);

			player.kill(level);
			helper.assertFalse(Guard.start(player), "The dead do it");
			player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			ServerPlayer back = player.connection.player;
			back.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			back.snapTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)), -90.0F, 0.0F);
			keepGoing(helper, back);
			back.setItemInHand(InteractionHand.MAIN_HAND, katana());
			back.setItemInHand(InteractionHand.OFF_HAND, katana());
			helper.assertFalse(Guard.start(back), "They do it after dying");
		}).thenIdle(5).thenExecute(() -> {
			ServerPlayer back = player.connection.player;
			int left = back.getAttachedOrThrow(Guard.RESTS);
			measured("after dying they still rest for " + left + " ticks");
			helper.assertTrue(left > Guard.REST - 35 && left < Guard.REST - 20, "They rest for " + left);
			helper.assertTrue(back.getCooldowns().isOnCooldown(katana()), "They don't see it after dying");
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			leave(back);
		}).thenSucceed();
	}

	/** In the middle of it: leaving the game, dying from behind and another dimension. Whoever comes back has to rest. */
	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void goingAwayInTheMiddle(GameTestHelper helper) {
		ground(helper);
		ServerLevel here = helper.getLevel();
		ServerLevel nether = here.getServer().getLevel(Level.NETHER);
		Fighter traveler = defender(helper, 2.5, 2.5, Defence.KATANAS);
		Fighter mortal = defender(helper, 2.5, 5.5, Defence.KATANAS);
		prepare(traveler, Defence.KATANAS);
		prepare(mortal, Defence.KATANAS);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, here.registryAccess());
			traveler.saveWithoutId(saved);
			Fighter later = defender(helper, 5.5, 5.5, Defence.KATANAS);
			later.load(TagValueInput.create(ProblemReporter.DISCARDING, here.registryAccess(), saved.buildResult()));
			helper.assertTrue(later.getAttachedOrElse(Guard.RESTS, 0) == Guard.REST && !Guard.isOn(later), "Who leaves in the middle of it rests for " + later.getAttachedOrElse(Guard.RESTS, 0));
			leave(later);

			mortal.hurtServer(here, arrow(helper, mortal, -1.5), 1000.0F);
			helper.assertTrue(mortal.isDeadOrDying(), "They stop what comes from behind");
			traveler.setPermanentlyInvulnerable(true);
			traveler.teleport(new TeleportTransition(nether, traveler.position(), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			traveler.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		}).thenIdle(3).thenExecute(() -> {
			for (Fighter player : List.of(traveler, mortal)) {
				helper.assertFalse(Guard.isOn(player) || player.hasAttached(Guard.CROSSED) || Guard.start(player), "It goes on");
				helper.assertTrue(player.getAttachedOrElse(Guard.RESTS, 0) > Guard.REST - 5, "They rest for " + player.getAttachedOrElse(Guard.RESTS, 0));
			}

			traveler.teleport(new TeleportTransition(here, helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING));
			traveler.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		}).thenIdle(3).thenExecute(() -> {
			helper.assertTrue(traveler.getAttachedOrElse(Guard.RESTS, 0) > Guard.REST - 12 && !Guard.start(traveler), "Two portals later they can do it again");
			helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			leave(traveler, mortal);
		}).thenSucceed();
	}

	// What they can't do meanwhile

	/** Whatever a changed client says. Then everything works again, and the next click is the first one of the pattern. */
	@GameTest(maxTicks = 120)
	public void handsAreBusy(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		player.setYHeadRot(-90.0F);
		Mob cow = cow(helper);
		BlockPos lever = new BlockPos(1, 2, 2);
		BlockPos torch = new BlockPos(2, 1, 2);
		helper.setBlock(lever.below(), Blocks.STONE);
		helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
		helper.setBlock(torch, Blocks.TORCH);
		Runnable everything = () -> {
			click(player, cow);
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(lever)), Direction.UP, helper.absolutePos(lever), false);
			player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
			player.gameMode.handleBlockBreakAction(helper.absolutePos(torch), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, player.level().getMaxY(), 1);
			player.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
		};
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			// A one-two, and the second cut has not come yet.
			click(player, cow);
			player.setSprinting(true);
			heal(cow);
			guard(player);
			helper.assertFalse(player.isSprinting(), "They go on sprinting");
		}).thenIdle(PAUSE).thenExecute(() -> {
			assertLost(helper, cow, 0.0, "From the cut that was still to come");
			everything.run();
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 0.0, "From a click behind crossed katanas");
			helper.assertFalse(helper.getBlockState(lever).getValue(LeverBlock.POWERED) || helper.getBlockState(torch).isAir() || player.isSprinting(), "They do something else meanwhile");
			helper.assertTrue(Guard.isOn(player), "That ended it");
		}).thenIdle(Guard.TICKS).thenExecute(() -> {
			helper.assertFalse(Guard.isOn(player), "It doesn't end");
			everything.run();
			helper.assertTrue(lost(cow) > 0.0F, "They can't attack afterwards");
			helper.assertTrue(helper.getBlockState(lever).getValue(LeverBlock.POWERED), "They can't use anything afterwards");
			helper.assertTrue(helper.getBlockState(torch).isAir(), "They can't break anything afterwards");
			helper.assertTrue(player.isSprinting(), "They can't sprint afterwards");
			heal(cow);
		}).thenIdle(LANDED).thenExecute(() -> {
			// The second click of the pattern would have cut again by now.
			assertLost(helper, cow, 0.0, "After the first click of the pattern");
			leave(player);
		}).thenSucceed();
	}

	/** On a horse, and with the shock of a hammer that nobody can stop. */
	@GameTest(maxTicks = 40)
	public void onAHorse(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		Horse horse = helper.spawnWithNoFreeWill(EntityTypes.HORSE, new Vec3(2.5, 1.0, 2.5));
		helper.assertTrue(player.startRiding(horse, true, true), "They can't get on");
		prepare(player, Defence.KATANAS);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			player.setYHeadRot(-90.0F);
			helper.assertTrue(player.getVehicle() == horse && Guard.isOn(player) && stops(helper, player, 4.0F), "It doesn't work on a horse");
			player.stopRiding();
			leave(player);
		}).thenSucceed();
	}

	/** Falling, burning and drowning go on as always. */
	@GameTest
	public void whatIsNoHit(GameTestHelper helper) {
		ground(helper);
		Fighter player = defender(helper, 2.5, 2.5, Defence.KATANAS);
		prepare(player, Defence.KATANAS);
		player.causeFallDamage(10.0, 1.0F, player.damageSources().fall());
		float fall = lost(player);
		heal(player);
		player.hurtServer(player.level(), player.damageSources().onFire(), 1.0F);
		helper.assertTrue(fall == 7.0F && lost(player) == 1.0F && food(player) == FULL && wear(player, InteractionHand.MAIN_HAND) == 0, "A fall did " + fall + " and fire " + lost(player));
		helper.assertTrue(Objects.requireNonNull(player.getAttached(Guard.CROSSED)).hits() == 0, "That counts as a hit");
		leave(player);
		helper.succeed();
	}
}
