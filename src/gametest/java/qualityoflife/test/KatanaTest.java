package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.Elementals;
import qualityoflife.katana.ExpectedStep;
import qualityoflife.katana.Katanas;
import qualityoflife.katana.Step;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.lightning.Lightning;

/** Purest iron, one katana, and the two cuts of two of them at one target. The whole pattern, and whom it hits, is in {@link KatanaPatternTest}. */
public class KatanaTest {
	static final float DAMAGE = 6.0F;
	/** So long after a click the second cut has landed, seen from a test, which comes last in every tick. */
	static final int LANDED = TwoKatanas.WAIT + 1;
	/** And the third one. */
	static final int ALL_LANDED = 2 * TwoKatanas.WAIT + 1;
	/** Until every weapon is ready. */
	static final int READY = 15;
	/** Until two katanas are ready again. */
	static final int PAUSE = 10;
	static final double HUGE = 1000.0;
	/** A mod that protects land would refuse a click on these. */
	static final String PROTECTED = "protected";

	static {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> entity.entityTags().contains(PROTECTED) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	/** Someone whose messages from the server can be read. */
	static final class Fighter extends ServerPlayer {
		private final EmbeddedChannel channel;
		boolean fights = true;

		private Fighter(ServerLevel level, GameProfile profile, ClientInformation information, EmbeddedChannel channel) {
			super(level.getServer(), level, profile, information);
			this.channel = channel;
		}

		/** Whether players can hurt each other is a rule for the whole world, and other tests need it. */
		@Override
		public boolean canHarmPlayer(Player other) {
			return this.fights && super.canHarmPlayer(other);
		}

		/** What came since the last time. */
		<T extends Packet<?>> List<T> messages(Class<T> type) {
			this.channel.flushOutbound();
			List<T> messages = new ArrayList<>();
			Object message;

			while ((message = this.channel.readOutbound()) != null) {
				if (type.isInstance(message)) {
					messages.add(type.cast(message));
				}
			}

			return messages;
		}
	}

	static Fighter fighter(GameTestHelper helper, double x, double z, ItemStack main, ItemStack off) {
		return fighter(helper, "samurai", x, z, main, off);
	}

	/** With a name of their own, if they join a team. Otherwise all fighters of all tests would be in it. */
	static Fighter fighter(GameTestHelper helper, String name, double x, double z, ItemStack main, ItemStack off) {
		ServerLevel level = helper.getLevel();
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		Fighter player = new Fighter(level, cookie.gameProfile(), cookie.clientInformation(), new EmbeddedChannel(connection));
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		// Nothing can hurt them before.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(x, 1.0, z)), -90.0F, 0.0F);
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, main);
		player.setItemInHand(InteractionHand.OFF_HAND, off);
		keepGoing(helper, player);
		return player;
	}

	/** Nobody is at the other end of the connection to do that. */
	static void keepGoing(GameTestHelper helper, ServerPlayer player) {
		helper.onEachTick(() -> {
			if (player.isAlive() && !player.isRemoved() && !player.hasDisconnected()) {
				player.doTick();
			}
		});
	}

	static Fighter twoKatanas(GameTestHelper helper) {
		return fighter(helper, 1.5, 1.5, katana(), katana());
	}

	static ItemStack katana() {
		return new ItemStack(Katanas.KATANA);
	}

	private static ItemStack sword() {
		return new ItemStack(Items.IRON_SWORD);
	}

	static ItemStack enchanted(GameTestHelper helper, ItemStack stack, ResourceKey<Enchantment> enchantment, int level) {
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level);
		return stack;
	}

	/** Takes a lot, has no armor, and stays where it is. */
	static <T extends Mob> T target(GameTestHelper helper, EntityType<T> type, double x, double z) {
		T mob = helper.spawnWithNoFreeWill(type, new Vec3(x, 1.0, z));
		mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HUGE);
		mob.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		mob.setHealth((float) HUGE);
		return mob;
	}

	static Mob cow(GameTestHelper helper) {
		return target(helper, EntityTypes.COW, 3.5, 1.5);
	}

	/** What a client tells the server about a click. */
	static void click(ServerPlayer player, Entity target) {
		player.connection.handleAttack(new ServerboundAttackPacket(target.getId()));
		player.connection.handlePunch(new ServerboundPunchPacket());
	}

	/** The first click of the pattern, and nobody remembers it. The next one cuts twice. */
	static void strike(GameTestHelper helper, ServerPlayer player, LivingEntity target) {
		float before = lost(target);
		click(player, target);
		helper.assertTrue(lost(target) > before, "The swing did nothing");
		heal(target);
	}

	static void heal(LivingEntity... entities) {
		for (LivingEntity entity : entities) {
			entity.setHealth(entity.getMaxHealth());
			entity.damageCooldownTime = 0;
		}
	}

	static void press(Fighter player, ServerboundPlayerActionPacket.Action action) {
		player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.DOWN));
	}

	static float lost(LivingEntity entity) {
		return entity.getMaxHealth() - entity.getHealth();
	}

	static void assertLost(GameTestHelper helper, LivingEntity entity, double damage, String when) {
		helper.assertTrue(Math.abs(lost(entity) - damage) < 0.01, when + " it lost " + lost(entity) + " instead of " + damage);
	}

	static void ground(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
	}

	static void leave(ServerPlayer... players) {
		for (ServerPlayer player : players) {
			if (!player.hasDisconnected()) {
				player.level().getServer().getPlayerList().remove(player);
			}
		}
	}

	static void measured(String text) {
		System.out.println("PLAYTHROUGH measured: " + text);
	}

	// Purest iron

	private static RecipeHolder<?> recipe(GameTestHelper helper, String name) {
		return helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(name))).orElseThrow();
	}

	@GameTest
	public void crafting(GameTestHelper helper) {
		ItemStack none = ItemStack.EMPTY;
		ItemStack nugget = new ItemStack(Katanas.PUREST_IRON_NUGGET);
		ItemStack ingot = new ItemStack(Katanas.PUREST_IRON_INGOT);
		ItemStack iron = new ItemStack(Items.IRON_INGOT);
		ItemStack stick = new ItemStack(Items.STICK);
		ItemStack rod = new ItemStack(Elementals.WAVE_ROD);
		ItemStack made = CoffeeTest.craft(helper, 3, 3, nugget, nugget, nugget, nugget, nugget, nugget, nugget, nugget, nugget);
		helper.assertTrue(made.is(Katanas.PUREST_IRON_INGOT) && made.getCount() == 1, "9 nuggets make " + made);
		made = CoffeeTest.craft(helper, 1, 1, ingot);
		helper.assertTrue(made.is(Katanas.PUREST_IRON_NUGGET) && made.getCount() == 9, "An ingot makes " + made);

		for (int column = 0; column < 3; column++) {
			ItemStack[] grid = {none, none, none, none, none, none, none, none, none};
			grid[column] = ingot;
			grid[column + 3] = ingot;
			grid[column + 6] = stick;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "A stick is good enough");
			grid[column + 6] = rod;
			made = CoffeeTest.craft(helper, 3, 3, grid);
			helper.assertTrue(made.is(Katanas.KATANA) && made.getCount() == 1, "In column " + column + " it is " + made);
			grid[column] = iron;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "One ingot of iron is good enough");
			grid[column + 3] = iron;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "Iron and a wave rod make something");
			grid[column + 6] = stick;
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).is(Items.IRON_SWORD), "Iron makes no iron sword any more");
		}

		ItemStack ironNugget = new ItemStack(Items.IRON_NUGGET);
		made = CoffeeTest.craft(helper, 3, 3, nugget, nugget, nugget, nugget, ironNugget, nugget, nugget, nugget, nugget);
		helper.assertTrue(made.isEmpty(), "With an iron nugget among them they make " + made);
		helper.assertTrue(CoffeeTest.craft(helper, 3, 2, ingot, none, ingot, none, ingot, none).isEmpty(), "There are buckets of purest iron");
		helper.succeed();
	}

	/** Every recipe that there is, also those of the alloys. */
	@GameTest
	public void purestIronIsNotIron(GameTestHelper helper) {
		ItemStack purest = new ItemStack(Katanas.PUREST_IRON_INGOT);
		ItemStack purestNugget = new ItemStack(Katanas.PUREST_IRON_NUGGET);
		Set<String> uses = new TreeSet<>();
		int recipes = 0;

		for (RecipeHolder<?> recipe : helper.getLevel().recipeAccess().getRecipes()) {
			for (Ingredient ingredient : recipe.value().placementInfo().ingredients()) {
				boolean takesPurest = ingredient.test(purest) || ingredient.test(purestNugget) || ingredient.test(new ItemStack(Katanas.FERRITE_DUST));
				boolean takesIron = ingredient.test(new ItemStack(Items.IRON_INGOT)) || ingredient.test(new ItemStack(Items.IRON_NUGGET)) || ingredient.test(new ItemStack(Items.RAW_IRON));
				helper.assertFalse(takesPurest && takesIron, recipe.id().identifier() + " takes both");
				recipes += takesIron ? 1 : 0;

				if (takesPurest) {
					uses.add(recipe.id().identifier().getPath());
					helper.assertTrue(recipe.id().identifier().getNamespace().equals(QualityOfLife.MOD_ID), recipe.id().identifier() + " takes purest iron");
				}

				if (ingredient.test(katana())) {
					helper.assertTrue(recipe.value().isSpecial(), recipe.id().identifier() + " takes a katana");
				}
			}
		}

		helper.assertTrue(uses.containsAll(List.of("katana", "purest_iron_ingot", "purest_iron_nugget_from_ingot", "purest_iron_nugget_from_smelting", "purest_iron_nugget_from_blasting")), "It is used for " + uses);
		measured(recipes + " ingredients of iron take no purest iron, which is used for " + uses);

		for (Item item : List.of(Katanas.FERRITE_DUST, Katanas.PUREST_IRON_NUGGET)) {
			helper.assertTrue(tags(item).isEmpty(), item + " is in " + tags(item));
		}

		// What repairs the katana, and whatever else this mod may make of it.
		helper.assertTrue(tags(Katanas.PUREST_IRON_INGOT).stream().allMatch(tag -> tag.location().getNamespace().equals(QualityOfLife.MOD_ID)), "It is in " + tags(Katanas.PUREST_IRON_INGOT));
		helper.assertTrue(katana().isValidRepairItem(purest) && !katana().isValidRepairItem(new ItemStack(Items.IRON_INGOT)) && !katana().isValidRepairItem(purestNugget), "The wrong things repair a katana");
		helper.assertFalse(sword().isValidRepairItem(purest), "It repairs an iron sword");
		ItemStack worn = katana();
		worn.setDamageValue(200);
		ItemStack whole = CoffeeTest.craft(helper, 2, 1, worn, worn.copy());
		helper.assertTrue(whole.is(Katanas.KATANA) && whole.getDamageValue() < 200, "Two worn ones make " + whole);
		helper.assertTrue(CoffeeTest.craft(helper, 2, 1, worn, sword()).isEmpty(), "A katana can be repaired with an iron sword");
		helper.succeed();
	}

	private static Set<TagKey<Item>> tags(Item item) {
		return item.builtInRegistryHolder().tags().collect(Collectors.toSet());
	}

	/** As long as everything else takes in the same furnace. */
	@GameTest(maxTicks = 260)
	public void smelting(GameTestHelper helper) {
		List<AbstractFurnaceBlockEntity> furnaces = new ArrayList<>();

		for (Block block : List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER)) {
			for (Item item : List.of(Katanas.FERRITE_DUST, Items.RAW_IRON)) {
				BlockPos pos = new BlockPos(1 + furnaces.size(), 1, 1);
				helper.setBlock(pos, block);
				AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
				furnace.setItem(0, new ItemStack(item, 3));
				furnace.setItem(1, new ItemStack(Items.COAL));
				furnaces.add(furnace);
			}
		}

		long start = helper.getLevel().getGameTime();
		long[] took = new long[furnaces.size()];
		helper.onEachTick(() -> {
			for (int i = 0; i < took.length; i++) {
				if (took[i] == 0 && !furnaces.get(i).getItem(2).isEmpty()) {
					took[i] = helper.getLevel().getGameTime() - start;
				}
			}
		});
		helper.startSequence().thenIdle(240).thenExecute(() -> {
			measured("a furnace makes a nugget in " + took[0] + " ticks and a blast furnace in " + took[2] + ", and iron ingots in " + took[1] + " and " + took[3]);
			helper.assertTrue(took[0] > 190 && took[0] == took[1] && took[2] > 90 && took[2] == took[3] && took[4] == 0, "It takes " + Arrays.toString(took) + " ticks");

			for (int i = 0; i < 2; i++) {
				ItemStack made = furnaces.get(2 * i).getItem(2);
				helper.assertTrue(made.is(Katanas.PUREST_IRON_NUGGET) && made.getCount() == 1 + i && furnaces.get(2 * i).getItem(0).getCount() == 2 - i, "Number " + i + " made " + made);
			}
		}).thenSucceed();
	}

	/** Each of them as soon as somebody has what is needed for it, and a click on it in the recipe book finds the right things. */
	@GameTest
	public void recipesUnlock(GameTestHelper helper) {
		List<String> all = List.of("purest_iron_nugget_from_smelting", "purest_iron_nugget_from_blasting", "purest_iron_ingot", "purest_iron_nugget_from_ingot", "katana");
		BiConsumer<Item, Set<String>> check = (item, expected) -> {
			Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();
			Set<String> known = all.stream().filter(name -> player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(name)))).collect(Collectors.toSet());
			leave(player);
			helper.assertTrue(known.equals(expected), "With " + item + " they know " + known);
		};
		check.accept(Katanas.FERRITE_DUST, Set.of(all.get(0), all.get(1)));
		check.accept(Katanas.PUREST_IRON_NUGGET, Set.of(all.get(2)));
		check.accept(Katanas.PUREST_IRON_INGOT, Set.of(all.get(3), all.get(4)));
		check.accept(Items.IRON_INGOT, Set.of());
		check.accept(Elementals.WAVE_ROD, Set.of(all.get(4)));
		check.accept(Items.STICK, Set.of());

		Fighter player = fighter(helper, 1.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Inventory inventory = player.getInventory();
		inventory.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
		inventory.setItem(1, new ItemStack(Katanas.PUREST_IRON_INGOT, 2));
		inventory.setItem(2, new ItemStack(Elementals.WAVE_ROD));
		CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1))));
		RecipeBookMenu.PostPlaceAction action = menu.handlePlacement(false, false, recipe(helper, "katana"), helper.getLevel(), inventory);
		helper.assertTrue(menu.getResultSlot().getItem().is(Katanas.KATANA) && inventory.countItem(Items.IRON_INGOT) == 5, "The recipe book did " + action + " and made " + menu.getResultSlot().getItem());
		menu.removed(player);
		inventory.clearContent();
		inventory.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
		inventory.setItem(2, new ItemStack(Elementals.WAVE_ROD));
		action = menu.handlePlacement(false, false, recipe(helper, "katana"), helper.getLevel(), inventory);
		helper.assertTrue(action == RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE, "With iron it did " + action);
		leave(player);
		helper.succeed();
	}

	// One katana

	/** Everything that an item can have, every block, every enchantment, and every tag. */
	@GameTest
	public void oneIsLikeAnIronSword(GameTestHelper helper) {
		ItemStack katana = katana();
		ItemStack sword = sword();
		Set<DataComponentType<?>> own = Set.of(DataComponents.ITEM_NAME, DataComponents.ITEM_MODEL, DataComponents.REPAIRABLE);
		Set<DataComponentType<?>> types = new HashSet<>(katana.getComponents().keySet());
		types.addAll(sword.getComponents().keySet());
		types.removeAll(own);

		for (DataComponentType<?> type : types) {
			helper.assertTrue(Objects.equals(katana.get(type), sword.get(type)), type + " is " + katana.get(type) + " instead of " + sword.get(type));
		}

		helper.assertTrue(katana.getMaxDamage() == 250, "It lasts for " + katana.getMaxDamage());
		int blocks = 0;

		for (Block block : BuiltInRegistries.BLOCK) {
			BlockState state = block.defaultBlockState();
			helper.assertTrue(katana.getDestroySpeed(state) == sword.getDestroySpeed(state) && katana.isCorrectToolForDrops(state) == sword.isCorrectToolForDrops(state), "It is different for " + block);
			blocks++;
		}

		int enchantments = 0;

		for (Holder<Enchantment> enchantment : helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().toList()) {
			helper.assertTrue(enchantment.value().canEnchant(katana) == enchantment.value().canEnchant(sword), "It is different for " + enchantment);
			enchantments += enchantment.value().canEnchant(katana) ? 1 : 0;
		}

		Set<TagKey<Item>> missing = tags(Items.IRON_SWORD);
		missing.removeAll(tags(Katanas.KATANA));
		Set<TagKey<Item>> more = tags(Katanas.KATANA);
		more.removeAll(tags(Items.IRON_SWORD));
		more.remove(Katanas.KATANAS);
		// The tesla coil only knows the metals of the game, and tells so.
		missing.remove(Lightning.CHARGEABLE);
		measured("a katana is like an iron sword in " + types.size() + " components, for " + blocks + " blocks and for " + enchantments + " enchantments. Tags that only the sword has: " + missing + ", only the katana: " + more);
		helper.assertTrue(missing.isEmpty() && more.isEmpty(), "Tags that only the sword has: " + missing + ", only the katana: " + more);
		helper.succeed();
	}

	/** After every wait, and for everyone around. */
	@GameTest(maxTicks = 200)
	public void oneHitsLikeAnIronSword(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = fighter(helper, 1.5, 1.5, katana(), ItemStack.EMPTY);
		Fighter knight = fighter(helper, 1.5, 5.5, sword(), ItemStack.EMPTY);
		Mob first = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		Mob beside = target(helper, EntityTypes.CHICKEN, 4.3, 1.5);
		Mob besideSecond = target(helper, EntityTypes.CHICKEN, 4.3, 5.5);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (int wait = 14; wait >= 1; wait--) {
			int ticks = wait;
			sequence.thenExecute(() -> {
				for (Mob mob : List.of(first, second, beside, besideSecond)) {
					mob.setHealth(mob.getMaxHealth());
					mob.damageCooldownTime = 0;
				}

				click(samurai, first);
				click(knight, second);
				helper.assertTrue(lost(first) == lost(second) && lost(beside) == lost(besideSecond), "After " + (ticks + 1) + " ticks a katana did " + lost(first) + " and " + lost(beside)
						+ ", and an iron sword " + lost(second) + " and " + lost(besideSecond));
				helper.assertTrue(ticks != 14 || lost(first) == DAMAGE && lost(beside) > 0.0F, "It did " + lost(first) + " and " + lost(beside));
			}).thenIdle(wait);
		}

		sequence.thenExecute(() -> {
			helper.assertTrue(samurai.getMainHandItem().getDamageValue() == 14 && knight.getMainHandItem().getDamageValue() == 14, "It wore out by " + samurai.getMainHandItem().getDamageValue());
			leave(samurai, knight);
		}).thenSucceed();
	}

	/** In the off hand alone it is good for nothing. */
	@GameTest(maxTicks = 60)
	public void oneInTheOffHandDoesNothing(GameTestHelper helper) {
		ground(helper);
		Fighter knight = fighter(helper, 1.5, 1.5, sword(), katana());
		Fighter samurai = fighter(helper, 1.5, 5.5, katana(), sword());
		Mob first = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			for (Fighter player : List.of(knight, samurai)) {
				helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - 1.6) < 0.001, "The speed is " + player.getAttributeValue(Attributes.ATTACK_SPEED));
			}

			click(knight, first);
			click(samurai, second);
		}).thenIdle(LANDED + 2).thenExecute(() -> {
			assertLost(helper, first, DAMAGE, "With a sword");
			assertLost(helper, second, DAMAGE, "With a katana");
			helper.assertTrue(knight.getOffhandItem().getDamageValue() == 0 && samurai.getOffhandItem().getDamageValue() == 0, "The off hand wore out");
			leave(knight, samurai);
		}).thenSucceed();
	}

	// Two katanas

	/**
	 * Ten clicks as fast as they are at full strength.
	 *
	 * @param hits from the katana in the main hand
	 * @param others from the other one
	 */
	private static void fight(GameTestHelper helper, String name, ItemStack main, ItemStack off, int pause, boolean armor, int hits, int others, double expected) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, main, off);
		Mob target = armor ? target(helper, EntityTypes.HUSK, 3.5, 1.5) : cow(helper);

		if (armor) {
			target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
			target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
		}

		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (int i = 0; i < 10; i++) {
			sequence.thenExecute(() -> click(player, target)).thenIdle(pause);
		}

		sequence.thenIdle(LANDED).thenExecute(() -> {
			measured("10 clicks with " + name + " every " + pause + " ticks: " + lost(target) + " damage" + (armor ? " against iron armor" : ""));
			assertLost(helper, target, expected, "After 10 clicks");
			helper.assertTrue(main.getDamageValue() == hits && off.getDamageValue() == others, "They wore out by " + main.getDamageValue() + " and " + off.getDamageValue());
			leave(player);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void tenClicksWithTwo(GameTestHelper helper) {
		fight(helper, "two katanas", katana(), katana(), 10, false, 13, 6, 114.0);
	}

	@GameTest(maxTicks = 200)
	public void tenClicksWithOne(GameTestHelper helper) {
		fight(helper, "one katana", katana(), ItemStack.EMPTY, 13, false, 10, 0, 60.0);
	}

	@GameTest(maxTicks = 200)
	public void tenClicksWithIronSword(GameTestHelper helper) {
		fight(helper, "an iron sword", sword(), ItemStack.EMPTY, 13, false, 10, 0, 60.0);
	}

	/** Against 15 points of armor, and the blow of a sword takes 2 / (2 / 4) = 3 from them: 6 x (1 - 12 / 25). */
	@GameTest(maxTicks = 200)
	public void tenClicksAgainstArmor(GameTestHelper helper) {
		fight(helper, "two katanas", katana(), katana(), 10, true, 13, 6, 59.28);
	}

	@GameTest(maxTicks = 200)
	public void tenClicksWithOneAgainstArmor(GameTestHelper helper) {
		fight(helper, "one katana", katana(), ItemStack.EMPTY, 13, true, 10, 0, 31.2);
	}

	@GameTest(maxTicks = 200)
	public void tenClicksWithIronSwordAgainstArmor(GameTestHelper helper) {
		fight(helper, "an iron sword", sword(), ItemStack.EMPTY, 13, true, 10, 0, 31.2);
	}

	/** A click of a real client, which tells for how many ticks its player waited. */
	private static void tellAndClick(ServerPlayer player, Entity target, ExpectedStep client, int waited) {
		TwoKatanas.hear(player, client.click(player.tickCount, waited));
		click(player, target);
	}

	/** Clicks every 10 ticks, and on their way to the server some lose a tick or two, and the next one gets there later. All do what they should. */
	@GameTest(maxTicks = 200)
	public void clicksThatComeUnevenly(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ExpectedStep client = new ExpectedStep();
		int[] hits = {0};
		float[] before = {0.0F};
		helper.onEachTick(() -> {
			if (lost(cow) > before[0]) {
				hits[0]++;
				before[0] = lost(cow);
			}
		});
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (int pause : new int[] {9, 11, 10, 9, 11, 8, 12, 9, 10, 11}) {
			sequence.thenExecute(() -> tellAndClick(player, cow, client, PAUSE)).thenIdle(pause);
		}

		sequence.thenExecute(() -> {
			measured("10 clicks that come unevenly: " + lost(cow) + " damage in " + hits[0] + " hits");
			assertLost(helper, cow, 114.0, "After 10 clicks");
			helper.assertTrue(hits[0] == 19 && player.getMainHandItem().getDamageValue() == 13, "There were " + hits[0] + " hits");
			leave(player);
		}).thenSucceed();
	}

	/** In 100 ticks there is time for 10 clicks at full strength. A client that says every time that its player waited for so long gains nothing. */
	private static void hurry(GameTestHelper helper, int pause) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (boolean lies : new boolean[] {false, true}) {
			Fighter[] player = {null};
			Mob[] cow = {null};
			ExpectedStep client = new ExpectedStep();
			sequence.thenExecute(() -> {
				player[0] = twoKatanas(helper);
				cow[0] = cow(helper);
			}).thenIdle(READY);

			for (int tick = 0; tick < 100; tick += pause) {
				sequence.thenExecute(() -> {
					if (lies) {
						tellAndClick(player[0], cow[0], client, PAUSE);
					} else {
						click(player[0], cow[0]);
					}
				}).thenIdle(pause);
			}

			sequence.thenExecute(() -> {
				measured("100 ticks with a click every " + pause + " ticks" + (lies ? " by somebody who says that it was every " + PAUSE : "") + ": " + lost(cow[0]) + " damage");
				helper.assertTrue(lost(cow[0]) <= 114.0F, "Clicking faster did " + lost(cow[0]));
				leave(player[0]);
				cow[0].discard();
			}).thenIdle(2);
		}

		sequence.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void clickingAllTheTimeGivesNothing(GameTestHelper helper) {
		hurry(helper, 1);
	}

	@GameTest(maxTicks = 300)
	public void clickingTwiceAsFastGivesNothing(GameTestHelper helper) {
		hurry(helper, 5);
	}

	@GameTest(maxTicks = 300)
	public void clickingFasterGivesNothing(GameTestHelper helper) {
		hurry(helper, 7);
	}

	@GameTest(maxTicks = 300)
	public void clickingALittleFasterGivesNothing(GameTestHelper helper) {
		hurry(helper, 8);
	}

	/** From 90 % on both hits lose the same share. Before, there is no second one. */
	@GameTest(maxTicks = 700)
	public void weakClicksAreSingleOnes(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, 1.5, 1.5, enchanted(helper, katana(), Enchantments.SHARPNESS, 3), enchanted(helper, katana(), Enchantments.SHARPNESS, 3));
		Mob cow = cow(helper);
		float[] first = {0.0F};
		StringBuilder hits = new StringBuilder();
		GameTestSequence sequence = helper.startSequence();

		for (int wait = 1; wait <= 11; wait++) {
			boolean isStrong = wait >= 9;
			// Until the pattern is forgotten.
			sequence.thenIdle(TwoKatanas.PATIENCE + 2).thenExecute(() -> strike(helper, player, cow)).thenIdle(wait).thenExecute(() -> {
				click(player, cow);
				first[0] = lost(cow);
				helper.assertTrue(first[0] > 0.0F, "It did nothing");
			}).thenIdle(LANDED).thenExecute(() -> {
				hits.append(" %.2f".formatted(lost(cow)));
				assertLost(helper, cow, (isStrong ? 2.0 : 1.0) * first[0], "After" + hits);
				heal(cow);
			});
		}

		sequence.thenExecute(() -> {
			measured("the click after a swing does this after 1 to 11 ticks:" + hits);
			leave(player);
		}).thenSucceed();
	}

	/** The second one comes 3 ticks later, with a sound and a slash of its own, and only the first one pushes. */
	@GameTest(maxTicks = 60)
	public void secondHit(GameTestHelper helper) {
		ground(helper);
		Fighter samurai = fighter(helper, 1.5, 1.5, katana(), enchanted(helper, katana(), Enchantments.KNOCKBACK, 2));
		Fighter knight = fighter(helper, 1.5, 5.5, katana(), ItemStack.EMPTY);
		Mob first = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, samurai, first)).thenIdle(PAUSE).thenExecute(() -> {
			helper.assertTrue(Math.abs(samurai.getAttributeValue(Attributes.ATTACK_SPEED) - 2.0) < 0.001 && Math.abs(samurai.getCurrentItemAttackStrengthDelay() - 10.0F) < 0.001F,
					"The speed is " + samurai.getAttributeValue(Attributes.ATTACK_SPEED));
			first.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
			second.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
			samurai.messages(Packet.class);
			click(samurai, first);
			click(knight, second);
			assertLost(helper, first, DAMAGE, "At once");
			List<String> seen = soundsAndSlashes(samurai);
			helper.assertTrue(seen.equals(List.of("katana_cut", "entity.player.attack.sweep 1.5")), "The first cut is " + seen);
		}).thenExecuteFor(TwoKatanas.WAIT, () -> assertLost(helper, first, DAMAGE, "Too early"))
				.thenIdle(1).thenExecute(() -> {
					assertLost(helper, first, 2.0 * DAMAGE, "After " + LANDED + " ticks");
					helper.assertTrue(first.hurtTime > 7, "Nobody can see that it got hurt");
					helper.assertTrue(samurai.getCurrentSwing() != null && samurai.getCurrentSwing().animation().equals(Step.TWO_CUTS.animation()), "The arms do " + samurai.getCurrentSwing());
					samurai.channel.flushOutbound();
					helper.assertTrue(samurai.channel.outboundMessages().stream().noneMatch(message -> message instanceof ClientboundSwingAnimationPacket swing && swing.entityId() == samurai.getId()),
							"Their own client knows already how they move");
					List<String> seen = soundsAndSlashes(samurai);
					helper.assertTrue(seen.equals(List.of("katana_cut", "entity.player.attack.sweep 1.7")), "The second cut is " + seen);
				}).thenIdle(8).thenExecute(() -> {
					double way = first.position().distanceTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)));
					double other = second.position().distanceTo(helper.absoluteVec(new Vec3(3.5, 1.0, 5.5)));
					measured("the cow flew " + way + " blocks, and with one katana " + other);
					helper.assertTrue(way > 0.3 && way < 0.7 && other > 1.5, "It flew " + way + " blocks, and with one katana " + other);
					leave(samurai, knight);
				}).thenSucceed();
	}

	/** Of the attacks, and only right here, because there are other tests next to this one. In the order in which they came. */
	static List<String> soundsAndSlashes(Fighter player) {
		List<String> seen = new ArrayList<>();

		for (Packet<?> message : player.messages(Packet.class)) {
			if (message instanceof ClientboundSoundPacket sound && player.position().distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ())) < 1.0) {
				seen.add(String.format(Locale.ROOT, "%s %.1f", sound.getSound().value().location().getPath(), sound.getPitch()));
			} else if (message instanceof ClientboundLevelParticlesPacket particles && particles.particle() instanceof SimpleParticleType type && player.position().distanceTo(new Vec3(particles.x(), particles.y(), particles.z())) < 3.0
					&& (type == ParticleTypes.SWEEP_ATTACK || BuiltInRegistries.PARTICLE_TYPE.getKey(type).getPath().startsWith("katana_"))) {
				seen.add(BuiltInRegistries.PARTICLE_TYPE.getKey(type).getPath());
			}
		}

		return seen;
	}

	/** Falling makes the first cut a critical one, and effects count for all of them. */
	@GameTest(maxTicks = 100)
	public void criticalHitsAndEffects(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			player.setOnGround(false);
			player.fallDistance = 1.0;
			click(player, cow);
			assertLost(helper, cow, 1.5 * DAMAGE, "From a fall");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.5 * DAMAGE, "With the second hit");
			player.setOnGround(true);
			player.fallDistance = 0.0;
			player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200));
		}).thenIdle(READY).thenExecute(() -> {
			cow.setHealth(cow.getMaxHealth());
			click(player, cow);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * (DAMAGE + 3.0), "With strength");
		}).thenIdle(TwoKatanas.WAIT).thenExecute(() -> {
			assertLost(helper, cow, 3.0 * (DAMAGE + 3.0), "With the third cut");
			leave(player);
		}).thenSucceed();
	}

	/** Each of them with its own enchantments. */
	@GameTest(maxTicks = 200)
	public void enchantments(GameTestHelper helper) {
		ground(helper);
		ItemStack sharp = enchanted(helper, katana(), Enchantments.SHARPNESS, 5);
		ItemStack holy = enchanted(helper, enchanted(helper, katana(), Enchantments.SMITE, 5), Enchantments.FIRE_ASPECT, 2);
		Fighter player = fighter(helper, 1.5, 1.5, sharp, holy);
		Fighter knight = fighter(helper, 1.5, 5.5, enchanted(helper, enchanted(helper, sword(), Enchantments.SMITE, 5), Enchantments.FIRE_ASPECT, 2), ItemStack.EMPTY);
		Mob husk = target(helper, EntityTypes.HUSK, 3.5, 1.5);
		Mob other = target(helper, EntityTypes.HUSK, 3.5, 5.5);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, husk)).thenIdle(PAUSE).thenExecute(() -> {
			click(player, husk);
			click(knight, other);
			assertLost(helper, husk, DAMAGE + 3.0, "With sharpness");
			helper.assertTrue(!husk.isOnFire() && other.isOnFire(), "The first katana set it on fire");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, husk, 2.0 * DAMAGE + 3.0 + 12.5, "With smite");
			helper.assertTrue(husk.isOnFire() && Math.abs(husk.getRemainingFireTicks() - other.getRemainingFireTicks()) <= LANDED, "It burns for " + husk.getRemainingFireTicks() + " ticks instead of " + other.getRemainingFireTicks());
			helper.assertTrue(player.getMainHandItem() == sharp && player.getOffhandItem() == holy && sharp.getDamageValue() == 2 && holy.getDamageValue() == 1,
					"They have " + sharp.getDamageValue() + " and " + holy.getDamageValue() + " damage");
			leave(player, knight);
		}).thenSucceed();
	}

	/** What the second hit kills counts as killed with the second katana. */
	@GameTest(maxTicks = 100)
	public void lootingOfTheSecondOne(GameTestHelper helper) {
		ground(helper);
		ItemStack lucky = enchanted(helper, katana(), Enchantments.LOOTING, 200);
		Fighter player = fighter(helper, 1.5, 1.5, katana(), lucky);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			cow.setHealth(DAMAGE + 1.0F);
			click(player, cow);
			helper.assertTrue(cow.isAlive(), "It died too soon");
		}).thenIdle(LANDED).thenExecute(() -> {
			helper.assertTrue(cow.isDeadOrDying() && cow.getKillCredit() == player, "It has " + cow.getHealth() + " health, killed by " + cow.getKillCredit());
			int drops = helper.getEntities(EntityTypes.ITEM).stream().mapToInt(item -> item.getItem().getCount()).sum();
			measured("the second katana with looting 200 got " + drops + " things out of a cow");
			helper.assertTrue(drops > 10, "There are only " + drops + " drops");
			leave(player);
		}).thenSucceed();
	}

	/** For example one that somebody made with a command. */
	@GameTest(maxTicks = 100)
	public void eachHasItsOwnDamage(GameTestHelper helper) {
		ground(helper);
		ItemStack strong = katana();
		strong.set(DataComponents.ATTRIBUTE_MODIFIERS, strong.get(DataComponents.ATTRIBUTE_MODIFIERS).withModifierAdded(Attributes.ATTACK_DAMAGE,
				new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 9.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND));
		Fighter player = fighter(helper, 1.5, 1.5, katana(), strong);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE + 10.0, "With a strong one in the off hand");
			helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == DAMAGE, "The player now does " + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
			leave(player);
		}).thenSucceed();
	}

	/** The other one goes on alone, and does what it did before. */
	@GameTest(maxTicks = 200)
	public void oneBreaks(GameTestHelper helper) {
		ground(helper);
		ItemStack main = katana();
		ItemStack off = katana();
		off.setDamageValue(off.getMaxDamage() - 1);
		Fighter player = fighter(helper, 1.5, 1.5, main, off);
		ItemStack last = katana();
		// The swing before the two cuts wears it out too.
		last.setDamageValue(last.getMaxDamage() - 2);
		ItemStack left = katana();
		Fighter other = fighter(helper, 1.5, 5.5, last, left);
		Mob cow = cow(helper);
		Mob second = target(helper, EntityTypes.COW, 3.5, 5.5);
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			strike(helper, player, cow);
			strike(helper, other, second);
		}).thenIdle(PAUSE).thenExecute(() -> {
			click(player, cow);
			click(other, second);
			helper.assertTrue(other.getMainHandItem().isEmpty(), "It should have broken");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With the last hit of the off hand");
			helper.assertTrue(player.getOffhandItem().isEmpty() && player.getMainHandItem() == main && main.getDamageValue() == 2, "They hold " + player.getMainHandItem() + " and " + player.getOffhandItem());
			helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == DAMAGE, "The whole one only does " + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
			assertLost(helper, second, DAMAGE, "With the last hit of the main hand");
			helper.assertTrue(other.getOffhandItem() == left && left.getDamageValue() == 0, "The other one is gone too");
		}).thenIdle(READY).thenExecute(() -> {
			helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - 1.6) < 0.001, "The speed is " + player.getAttributeValue(Attributes.ATTACK_SPEED));
			cow.setHealth(cow.getMaxHealth());
			second.setHealth(second.getMaxHealth());
			click(player, cow);
			click(other, second);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "With one left");
			assertLost(helper, second, 1.0, "With an empty hand");
			leave(player, other);
		}).thenSucceed();
	}

	// What can happen between the two hits

	private record Interruption(String name, double lost, BiConsumer<Fighter, Mob> action) {
	}

	private static void interrupt(GameTestHelper helper, List<Interruption> interruptions) {
		ground(helper);
		GameTestSequence sequence = helper.startSequence();

		for (Interruption interruption : interruptions) {
			Fighter[] player = {null};
			Mob[] target = {null};
			sequence.thenExecute(() -> {
				player[0] = twoKatanas(helper);
				target[0] = target(helper, EntityTypes.COW, 3.5, 1.5);
			}).thenIdle(READY).thenExecute(() -> strike(helper, player[0], target[0])).thenIdle(PAUSE).thenExecute(() -> {
				click(player[0], target[0]);
				assertLost(helper, target[0], DAMAGE, "With the first hit before " + interruption.name);
			}).thenIdle(1).thenExecute(() -> interruption.action.accept(player[0], target[0])).thenIdle(LANDED + 2).thenExecute(() -> {
				assertLost(helper, target[0], interruption.lost, "After " + interruption.name);
				leave(player[0]);
				target[0].discard();
				helper.getEntities(EntityTypes.ITEM).forEach(Entity::discard);
			});
		}

		sequence.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void puttingOneAwayCancelsTheSecondHit(GameTestHelper helper) {
		interrupt(helper, List.of(
				new Interruption("nothing", 2.0 * DAMAGE, (player, cow) -> {
				}),
				new Interruption("another slot", DAMAGE, (player, cow) -> player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5))),
				new Interruption("another slot with a katana", DAMAGE, (player, cow) -> {
					player.getInventory().setItem(5, katana());
					player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(5));
				}),
				new Interruption("swapping hands", DAMAGE, (player, cow) -> press(player, ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND)),
				new Interruption("dropping it", DAMAGE, (player, cow) -> press(player, ServerboundPlayerActionPacket.Action.DROP_ITEM)),
				new Interruption("moving the other one", DAMAGE, (player, cow) -> {
					player.getInventory().setItem(20, player.getOffhandItem());
					player.getInventory().setItem(Inventory.SLOT_OFFHAND, ItemStack.EMPTY);
				})));
	}

	@GameTest(maxTicks = 400)
	public void whoIsGoneHitsNobody(GameTestHelper helper) {
		interrupt(helper, List.of(
				new Interruption("dying", DAMAGE, (player, cow) -> {
					player.kill(player.level());
					int katanas = helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(Katanas.KATANA)).mapToInt(item -> item.getItem().getCount()).sum();
					helper.assertTrue(katanas == 2, "They dropped " + katanas + " katanas");
				}),
				new Interruption("leaving", DAMAGE, (player, cow) -> leave(player)),
				new Interruption("becoming a spectator", DAMAGE, (player, cow) -> player.setGameMode(GameType.SPECTATOR)),
				new Interruption("being stunned", DAMAGE, (player, cow) -> player.addEffect(new MobEffectInstance(Lightning.SHOCKED, 20))),
				new Interruption("walking away", DAMAGE, (player, cow) -> player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 7.0)))),
				new Interruption("becoming creative", 2.0 * DAMAGE, (player, cow) -> player.setGameMode(GameType.CREATIVE))));
	}

	@GameTest(maxTicks = 400)
	public void whoIsGoneIsNotHit(GameTestHelper helper) {
		interrupt(helper, List.of(
				new Interruption("teleporting away", DAMAGE, (player, cow) -> cow.teleportTo(cow.getX() + 3.5, cow.getY(), cow.getZ() + 4.0)),
				new Interruption("taking a step back", 2.0 * DAMAGE, (player, cow) -> cow.teleportTo(cow.getX() + 1.7, cow.getY(), cow.getZ())),
				new Interruption("getting protected", DAMAGE, (player, cow) -> cow.addTag(PROTECTED)),
				new Interruption("becoming invulnerable", DAMAGE, (player, cow) -> cow.setPermanentlyInvulnerable(true)),
				new Interruption("being removed", DAMAGE, (player, cow) -> cow.discard()),
				new Interruption("being killed by somebody else", HUGE, (player, cow) -> cow.kill((ServerLevel) cow.level())),
				new Interruption("mounting something", 2.0 * DAMAGE, (player, cow) -> cow.startRiding(helper.spawn(EntityTypes.OAK_BOAT, new Vec3(3.5, 1.0, 2.5))))));
	}

	@GameTest(environment = QualityOfLifeTests.ALONE, maxTicks = 100)
	public void nobodyHitsInAnotherDimension(GameTestHelper helper) {
		ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
		interrupt(helper, List.of(new Interruption("going to the Nether", DAMAGE,
				(player, cow) -> player.teleport(new TeleportTransition(nether, cow.position().subtract(2.0, 0.0, 0.0), Vec3.ZERO, 0.0F, 0.0F, TeleportTransition.DO_NOTHING)))));
	}

	/** The first time someone leaves the End they see the credits. Then the game makes another player out of them, whose age starts over. */
	@GameTest(maxTicks = 100)
	public void nobodyHitsAfterTheCredits(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		ServerPlayer[] back = {null};
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			// As after an hour of play.
			player.tickCount = 72000;
			strike(helper, player, cow);
		}).thenIdle(PAUSE).thenExecute(() -> {
			click(player, cow);
			player.showEndCredits();
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "While the player sees the credits");
			player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			back[0] = player.connection.player;
			helper.assertTrue(back[0] != player && back[0].tickCount == 0 && TwoKatanas.holdsTwo(back[0]), "They should be back with both katanas");
			back[0].connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			back[0].snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)), -90.0F, 0.0F);
			keepGoing(helper, back[0]);
		}).thenIdle(READY).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "After the credits");
			click(back[0], cow);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With the first click after the credits");
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(back[0], cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 4.0 * DAMAGE, "With the two cuts after the credits");
			leave(back[0]);
		}).thenSucceed();
	}

	/** Who only just lives through the first one gets no second one. */
	@GameTest(maxTicks = 100)
	public void deadIsDead(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			cow.setHealth(1.0F);
			click(player, cow);
			helper.assertTrue(cow.isDeadOrDying(), "It should be dead");
		}).thenIdle(LANDED + 1).thenExecute(() -> {
			helper.assertTrue(player.getOffhandItem().getDamageValue() == 0 && player.getMainHandItem().getDamageValue() == 2, "The second katana hit something dead");
			assertLost(helper, cow, HUGE, "The dead cow");
			leave(player);
		}).thenSucceed();
	}

	/** Armor with thorns hurts for each hit. Who dies from the second one drops their two katanas, no more and no less. */
	@GameTest(maxTicks = 100)
	public void thorns(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob husk = target(helper, EntityTypes.HUSK, 3.5, 1.5);
		ItemStack plate = enchanted(helper, new ItemStack(Items.NETHERITE_CHESTPLATE), Enchantments.THORNS, 10);
		int[] wear = {0};
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			strike(helper, player, husk);
			husk.setItemSlot(EquipmentSlot.CHEST, plate);
		}).thenIdle(PAUSE).thenExecute(() -> {
			click(player, husk);
			wear[0] = plate.getDamageValue();
			helper.assertTrue(wear[0] > 1 && player.getHealth() < player.getMaxHealth(), "The thorns did nothing");
			player.setHealth(0.5F);
			player.damageCooldownTime = 0;
		}).thenIdle(LANDED).thenExecute(() -> {
			helper.assertTrue(plate.getDamageValue() == 2 * wear[0], "The plate has " + plate.getDamageValue() + " damage instead of " + 2 * wear[0]);
			helper.assertTrue(player.isDeadOrDying(), "The player has " + player.getHealth() + " health");
			List<ItemEntity> drops = helper.getEntities(EntityTypes.ITEM);
			helper.assertTrue(drops.size() == 2 && drops.stream().allMatch(drop -> drop.getItem().is(Katanas.KATANA)) && drops.stream().mapToInt(drop -> drop.getItem().getDamageValue()).sum() == 3, "They dropped " + drops.stream().map(ItemEntity::getItem).toList());
			helper.assertTrue(player.getInventory().isEmpty(), "They still have something");
			leave(player);
		}).thenSucceed();
	}

	// Whom it may hit

	/** One click takes the picture out of a frame, and an armor stand only falls apart from two quick ones. No second cut comes of a click on them. */
	@GameTest(maxTicks = 300)
	public void thingsGetOneHit(GameTestHelper helper) {
		ground(helper);
		ServerLevel level = helper.getLevel();
		Fighter player = twoKatanas(helper);
		helper.setBlock(new BlockPos(4, 1, 1), Blocks.STONE);
		ItemFrame frame = new ItemFrame(level, helper.absolutePos(new BlockPos(3, 1, 1)), Direction.WEST);
		frame.setItem(new ItemStack(Items.APPLE));
		level.addFreshEntity(frame);
		ArmorStand stand = helper.spawn(EntityTypes.ARMOR_STAND, new Vec3(2.5, 1.0, 3.5));
		Entity boat = helper.spawn(EntityTypes.OAK_BOAT, new Vec3(2.5, 1.0, 5.5));
		Mob cow = target(helper, EntityTypes.COW, 2.6, 0.5);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (Entity thing : List.of(frame, stand, boat)) {
			sequence.thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
				click(player, thing);
				helper.assertTrue(lost(cow) < 2.0F, "A click on a thing did " + lost(cow) + " to the cow beside it");
				heal(cow);
			}).thenIdle(LANDED).thenExecute(() -> {
				helper.assertTrue(frame.getItem().isEmpty() && !frame.isRemoved(), "The frame has " + frame.getItem());
				helper.assertFalse(stand.isRemoved() || stand.isDeadOrDying(), "The armor stand broke from one click");
				helper.assertTrue(player.getOffhandItem().getDamageValue() == 0, "The second katana hit something");
				assertLost(helper, cow, 0.0, "After a click on a thing");
			}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
				assertLost(helper, cow, 2.0 * DAMAGE, "With the next click, where the pattern goes on,");
				player.getOffhandItem().setDamageValue(0);
				heal(cow);
			}).thenIdle(TwoKatanas.PATIENCE);
		}

		sequence.thenExecute(() -> leave(player)).thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void dragons(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		dragon.snapTo(helper.absoluteVec(new Vec3(3.5, 40.0, 14.0)));
		dragon.setNoAi(true);
		Runnable onlyItsHead = () -> {
			for (EnderDragonPart part : dragon.getSubEntities()) {
				part.setPos(helper.absoluteVec(part == dragon.head ? new Vec3(3.5, 1.0, 1.5) : new Vec3(3.5, 40.0, 14.0)));
			}
		};
		float[] first = {0.0F};
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			helper.getLevel().addFreshEntity(dragon);
			onlyItsHead.run();
			player.attack(dragon.head);
			first[0] = lost(dragon);
			helper.assertTrue(first[0] > 0.0F, "The dragon lost nothing");
			heal(dragon);
		}).thenExecuteFor(PAUSE, onlyItsHead).thenExecute(() -> player.attack(dragon.head)).thenExecuteFor(LANDED, onlyItsHead).thenExecute(() -> {
			float lost = lost(dragon);
			dragon.discard();
			helper.assertTrue(lost == 2.0F * first[0], "The dragon lost " + lost + " instead of twice " + first[0]);
			leave(player);
		}).thenSucceed();
	}

	/** Who stands beside the target is swept away by the swing. The two cuts hit both of them once, and nothing else that hurts has to do with it. */
	@GameTest(maxTicks = 100)
	public void sweepingAndOtherDamage(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		Mob beside = target(helper, EntityTypes.CHICKEN, 4.3, 1.5);
		DamageSource blow = helper.getLevel().damageSources().playerAttack(player);
		float[] swept = {0.0F};
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			player.messages(Packet.class);
			click(player, cow);
			swept[0] = lost(beside);
			helper.assertTrue(swept[0] == 1.0F, "Beside the target it lost " + swept[0]);
			List<String> seen = soundsAndSlashes(player);
			helper.assertTrue(seen.equals(List.of("entity.player.attack.sweep 1.0", "katana_swing_from_the_right")), "The swing is " + seen);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, DAMAGE, "With the swing");
			assertLost(helper, beside, swept[0], "Beside it");
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With the first cut");
			assertLost(helper, beside, swept[0] + DAMAGE, "With the second cut");
		}).thenIdle(READY).thenExecute(() -> {
			heal(cow);
			cow.hurtServer(helper.getLevel(), blow, 3.0F);
		}).thenIdle(LANDED + 1).thenExecute(() -> {
			assertLost(helper, cow, 3.0, "Hurt by something else");
			leave(player);
		}).thenSucceed();
	}

	private static Fighter victim(GameTestHelper helper) {
		Fighter victim = fighter(helper, 3.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		victim.getFoodData().setFoodLevel(10);
		return victim;
	}

	/** Where it is allowed. The second hit sends them no message that would stop their flight. */
	@GameTest(maxTicks = 100)
	public void players(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Fighter victim = victim(helper);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, victim)).thenIdle(PAUSE).thenExecute(() -> {
			victim.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)));
			victim.messages(Packet.class);
			click(player, victim);
			assertLost(helper, victim, DAMAGE, "With the first hit");
		}).thenIdle(1).thenExecute(() -> {
			long pushes = victim.messages(ClientboundSetEntityMotionPacket.class).stream().filter(message -> message.id() == victim.getId()).count();
			helper.assertTrue(pushes == 1, "They were pushed " + pushes + " times");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, 2.0 * DAMAGE, "With both hits");
			long pushes = victim.messages(ClientboundSetEntityMotionPacket.class).stream().filter(message -> message.id() == victim.getId()).count();
			helper.assertTrue(pushes == 0, "They were pushed " + pushes + " times by the second hit");
			player.fights = false;
			victim.fights = false;
			heal(victim);
		}).thenIdle(PAUSE).thenExecute(() -> click(player, victim)).thenIdle(ALL_LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "Without PvP");
			player.fights = true;
			victim.fights = true;
		}).thenIdle(PAUSE - ALL_LANDED).thenExecute(() -> {
			victim.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)));
			click(player, victim);
			assertLost(helper, victim, DAMAGE, "With PvP again");
			helper.assertTrue(player.getOffhandItem().getDamageValue() == 1, "The second katana wore out");
		}).thenIdle(1).thenExecute(() -> {
			player.fights = false;
			victim.fights = false;
			victim.setHealth(victim.getMaxHealth());
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "When PvP ended in between");
			helper.assertTrue(player.getCurrentSwing() != null && player.getCurrentSwing().animation().equals(Step.THREE_CUTS.animation()), "That was " + player.getCurrentSwing());
			leave(player, victim);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 120)
	public void friendsAndCreativePlayers(GameTestHelper helper) {
		ground(helper);
		Fighter player = fighter(helper, "ronin", 1.5, 1.5, katana(), katana());
		Fighter victim = fighter(helper, "ronin", 3.5, 1.5, ItemStack.EMPTY, ItemStack.EMPTY);
		Scoreboard scoreboard = helper.getLevel().getScoreboard();
		PlayerTeam team = scoreboard.addPlayerTeam("ronin");
		team.setAllowFriendlyFire(false);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, victim)).thenIdle(PAUSE).thenExecute(() -> {
			scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
			click(player, victim);
		}).thenIdle(LANDED).thenExecute(() -> {
			scoreboard.removePlayerTeam(team);
			assertLost(helper, victim, 0.0, "As a friend");
			victim.setGameMode(GameType.CREATIVE);
		}).thenIdle(PAUSE).thenExecute(() -> click(player, victim)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "In creative mode");
			helper.assertTrue(player.getMainHandItem().getDamageValue() == 1 && player.getOffhandItem().getDamageValue() == 0, "The katanas wore out");
			leave(player, victim);
		}).thenSucceed();
	}

	/** Who holds up a shield loses nothing from both, and who gets it up between the two only from the first. */
	@GameTest(maxTicks = 120)
	public void shields(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Fighter victim = victim(helper);
		ItemStack shield = new ItemStack(Items.SHIELD);
		victim.setItemInHand(InteractionHand.MAIN_HAND, shield);
		victim.snapTo(victim.position(), 90.0F, 0.0F);
		helper.startSequence().thenIdle(READY).thenExecute(() -> {
			strike(helper, player, victim);
			victim.startUsingItem(InteractionHand.MAIN_HAND);
		}).thenIdle(PAUSE).thenExecute(() -> {
			click(player, victim);
			assertLost(helper, victim, 0.0, "Behind a shield");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, 0.0, "Behind a shield after both hits");
			victim.stopUsingItem();
		}).thenIdle(PAUSE).thenExecute(() -> {
			// A shield doesn't count as a hit, so these are the two cuts once more.
			click(player, victim);
			assertLost(helper, victim, DAMAGE, "Without the shield");
			victim.startUsingItem(InteractionHand.MAIN_HAND);
			// It takes some ticks to get it up, and this is about the moment when it is.
			for (int i = 0; i < 10; i++) {
				victim.doTick();
			}
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, victim, DAMAGE, "With the shield up again");
			helper.assertTrue(player.getCurrentSwing() != null && player.getCurrentSwing().animation().equals(Step.TWO_CUTS.animation()), "That was " + player.getCurrentSwing());
			leave(player, victim);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void creativeMode(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		helper.startSequence().thenIdle(2).thenExecute(() -> player.setGameMode(GameType.CREATIVE)).thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> click(player, cow)).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "In creative mode");
			helper.assertTrue(player.getMainHandItem().getDamageValue() == 0 && player.getOffhandItem().getDamageValue() == 0, "The katanas wore out");
			helper.assertFalse(player.getMainHandItem().getItem().canDestroyBlock(player.getMainHandItem(), Blocks.STONE.defaultBlockState(), helper.getLevel(), BlockPos.ZERO, player), "It breaks blocks in creative mode");
			leave(player);
		}).thenSucceed();
	}

	/** An animal that somebody tames in between is like any other then: a click would hurt it too. Nothing breaks. */
	@GameTest(maxTicks = 100)
	public void tamedAnimals(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Wolf wolf = target(helper, EntityTypes.WOLF, 3.5, 1.5);
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, wolf)).thenIdle(PAUSE).thenExecute(() -> click(player, wolf)).thenIdle(1).thenExecute(() -> {
			wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HUGE);
			wolf.tame(player);
			wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HUGE);
			wolf.setHealth((float) HUGE);
		}).thenIdle(LANDED).thenExecute(() -> {
			helper.assertTrue(wolf.isAlive() && wolf.isTame(), "The wolf is gone");
			measured("a wolf that was tamed between the hits lost " + lost(wolf));
			leave(player);
		}).thenSucceed();
	}

	// Several at once

	/** Two players with two katanas each. What somebody else did to the target a moment ago is the same as with swords. */
	@GameTest(maxTicks = 150)
	public void twoPlayers(GameTestHelper helper) {
		ground(helper);
		Fighter first = twoKatanas(helper);
		Fighter second = fighter(helper, 5.5, 1.5, katana(), katana());
		Mob cow = cow(helper);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);

		for (int i = 1; i <= 3; i++) {
			int round = i;
			sequence.thenExecute(() -> click(first, cow)).thenIdle(PAUSE).thenExecute(() -> click(second, cow)).thenIdle(PAUSE)
					.thenExecute(() -> assertLost(helper, cow, DAMAGE * round * (round + 1), "After round " + round));
		}

		sequence.thenExecute(() -> strike(helper, first, cow)).thenIdle(2).thenExecute(() -> strike(helper, second, cow)).thenIdle(PAUSE).thenExecute(() -> {
			click(first, cow);
			click(second, cow);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "When both click in the same moment");
			helper.assertTrue(first.getOffhandItem().getDamageValue() == 3 && second.getOffhandItem().getDamageValue() == 2, "They hit " + first.getOffhandItem().getDamageValue() + " and " + second.getOffhandItem().getDamageValue() + " times");
			leave(first, second);
		}).thenSucceed();
	}

	/** On a slow server several clicks arrive in the same tick. Only the first one is charged, and the pattern goes one step further. */
	@GameTest(maxTicks = 100)
	public void severalClicksInOneTick(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		Mob cow = cow(helper);
		// Behind the player, where no cut gets to.
		Mob pig = target(helper, EntityTypes.PIG, 0.5, 3.0);
		float[] weak = {0.0F};
		helper.startSequence().thenIdle(READY).thenExecute(() -> strike(helper, player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			click(player, cow);
			click(player, cow);
			click(player, cow);
			click(player, pig);
			click(player, pig);
			weak[0] = lost(pig);
			helper.assertTrue(weak[0] > 0.0F && weak[0] < 2.0F, "The pig lost " + weak[0]);
			assertLost(helper, cow, DAMAGE, "After three clicks");
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 2.0 * DAMAGE, "With one second hit");
			assertLost(helper, pig, weak[0], "The pig after a weak click");
			helper.assertTrue(player.getMainHandItem().getDamageValue() == 3 && player.getOffhandItem().getDamageValue() == 1, "They wore out by " + player.getMainHandItem().getDamageValue() + " and " + player.getOffhandItem().getDamageValue());
		}).thenIdle(PAUSE - LANDED).thenExecute(() -> click(player, cow)).thenIdle(PAUSE).thenExecute(() -> {
			assertLost(helper, cow, 5.0 * DAMAGE, "With the three cuts");
			click(player, cow);
		}).thenIdle(LANDED).thenExecute(() -> {
			assertLost(helper, cow, 6.0 * DAMAGE, "With the swing after that");
			leave(player);
		}).thenSucceed();
	}

	/** An enderman that gets away is safe. */
	@GameTest(maxTicks = 400)
	public void endermen(GameTestHelper helper) {
		ground(helper);
		Fighter player = twoKatanas(helper);
		GameTestSequence sequence = helper.startSequence().thenIdle(READY);
		int[] results = {0, 0, 0};

		for (int i = 0; i < 12; i++) {
			Mob[] enderman = {null};
			sequence.thenExecute(() -> {
				enderman[0] = target(helper, EntityTypes.ENDERMAN, 3.5, 1.5);
				click(player, enderman[0]);
			}).thenIdle(LANDED).thenExecute(() -> {
				boolean near = player.isWithinEntityInteractionRange(enderman[0], 1.5);
				results[near ? 0 : 1]++;
				helper.assertTrue(lost(enderman[0]) == DAMAGE || lost(enderman[0]) == 2.0F * DAMAGE, "It lost " + lost(enderman[0]));
				helper.assertTrue(near || lost(enderman[0]) == DAMAGE, "It got away and was hit anyway");
				results[2] += lost(enderman[0]) > DAMAGE ? 1 : 0;
				enderman[0].discard();
			}).thenIdle(10);
		}

		sequence.thenExecute(() -> {
			measured(results[1] + " of 12 endermen got away, and " + results[2] + " were hit twice by the 8 clicks with more than one cut");
			helper.assertTrue(results[2] > 0 && results[2] <= 8, results[2] + " were hit twice");
			leave(player);
		}).thenSucceed();
	}
}
