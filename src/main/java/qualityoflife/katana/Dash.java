package qualityoflife.katana;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.apple.SilverHunger;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.mixin.LastHitAccessor;
import qualityoflife.mushroom.SlowingRootsBlock;

/**
 * Whoever has a Dash Katana in each hand can cross them and rush straight ahead, right through everybody who is there. Nothing hurts
 * them on the way, and the blades cut every enemy they pass. The client of the player moves them, see {@link DashWay}. The server
 * decides whether they may, and whom they hit.
 */
public final class Dash {
	/** So long after the end they can dash again. */
	public static final int REST = 200;
	/** For so many more ticks after the end nothing hurts them. */
	public static final int SAFE = 2;
	public static final float DAMAGE = 6.0F;
	/** Whom it hits at most, the first ones on the way. */
	public static final int MOST_VICTIMS = 5;
	/** How much it wears out each of the katanas, and how much more for everybody that they hit. */
	public static final int WEAR = 2;
	public static final int WEAR_PER_HIT = 1;
	public static final int FOOD = 1;

	/** How far to each side the blades reach, in blocks. */
	private static final double WIDTH = 0.5;
	/** If the client hasn't said for so much longer than the way takes that they have arrived, it never will. */
	private static final int PATIENCE = 10;
	/** As far as the eyes can be away from somebody that they pass. */
	private static final double SIGHT = 6.0;
	/** How strong each level of Knockback pushes. With a hit it would be 0.5. */
	private static final float PUSH = 0.25F;
	/** How fast they go up by that at most, in blocks per tick. */
	private static final double HOP = 0.2;
	/** Who is no further beside the way than this is in the middle of it. */
	private static final double MIDDLE = 0.2;
	/** As long as somebody moves less than this, they stand still. */
	private static final double STILL = 0.01;
	/** Clients would show that the katanas rest for a little longer than they do. The server tells them when it is over. */
	private static final int MARGIN = 2;

	public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("katana_dash"));
	/** Two cuts at once, in the shape of an X. */
	public static final SimpleParticleType CROSS = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("katana_cross"), FabricParticleTypes.simple());
	/** What is left in the air beside somebody who rushes past. */
	public static final SimpleParticleType STREAK = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("katana_streak"), FabricParticleTypes.simple());
	public static final SoundEvent CROSS_SOUND = Guard.registerSound("item.katana.cross");
	public static final SoundEvent RUSH_SOUND = Guard.registerSound("item.katana.rush");
	public static final SoundEvent CUT_SOUND = Guard.registerSound("item.katana.cut_through");
	/** Everybody sees other players at the place where they were so many ticks ago. */
	private static final int SEEN_LATE = 2;
	/** One for each of the blades. */
	public static final float[] CUT_PITCHES = {1.5F, 1.9F};

	/** Where a player goes. Only their own client and the server know it, and the client doesn't wait for the server. */
	public static final AttachmentType<DashWay> WAY = AttachmentRegistry.create(QualityOfLife.id("dash_way"));
	/** What everybody else sees of it, from the moment when the blades begin to cross. */
	public static final AttachmentType<Boolean> DASHES = AttachmentRegistry.create(QualityOfLife.id("dashes"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.allButTarget()));
	/** Whoever has not been on the ground since their dash. They and the server both find out by themselves. */
	public static final AttachmentType<Boolean> IN_THE_AIR = AttachmentRegistry.create(QualityOfLife.id("dashed_in_the_air"));
	private static final AttachmentType<Run> RUNS = AttachmentRegistry.create(QualityOfLife.id("dash"));
	/** For how many more ticks somebody has to rest. It is there from the beginning, so that nobody can get around it by leaving. */
	public static final AttachmentType<Integer> RESTS = AttachmentRegistry.create(QualityOfLife.id("dash_rest"),
			builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** What their own client knows about that. If it counted by itself, it would be too early whenever the server is slow. */
	public static final AttachmentType<Boolean> RESTING = AttachmentRegistry.create(QualityOfLife.id("rests_from_dash"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.targetOnly()));

	/** What only the server knows about it. */
	private static final class Run {
		private final ServerLevel level;
		private final ItemStack main;
		private final ItemStack off;
		private final Set<Entity> passed = new HashSet<>();
		/** Which of the dashes of their client it is. */
		private int number;
		private int ticks;
		private int victims;
		/** Where they rushed off, or null as long as the blades cross. */
		private @Nullable Vec3 start;
		private Vec3 place;
		private boolean isOver;
		private int safe = SAFE;

		private Run(ServerPlayer player) {
			this.level = player.level();
			this.main = player.getMainHandItem();
			this.off = player.getOffhandItem();
			this.place = player.position();
		}
	}

	/** Somebody on the way, and how far along it they are. */
	private record Passed(Entity entity, double distance) {
	}

	/** Who cuts somebody right now. */
	private static @Nullable ServerPlayer striking;

	private Dash() {
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(DashMessage.TYPE, DashMessage.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DashOver.TYPE, DashOver.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(DashMessage.TYPE, (message, context) -> hear(context.player(), message));
		// Their client has a new player there, who doesn't show it.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (player.hasAttached(RESTS)) {
				showRest(player, player.getAttachedOrThrow(RESTS));
			}
		});
	}

	/** Called when the client of a player says something about their dash. */
	public static void hear(ServerPlayer player, DashMessage message) {
		// They may have come down in the same tick.
		land(player);

		switch (message.kind()) {
			case ASKS -> refuse(player, findProblem(player));
			case CROSSES -> {
				if (start(player)) {
					player.getAttachedOrThrow(RUNS).number = message.number();
				} else {
					tellOver(player, message.number());
				}
			}
			case RUSHES -> rush(player, message.yaw());
			case ARRIVES -> arrive(player);
		}
	}

	/** Whether two katanas dash. Both have to be Dash Katanas. */
	public static boolean holdsIt(Player player) {
		return player.getMainHandItem().is(Katanas.DASH_KATANA) && player.getOffhandItem().is(Katanas.DASH_KATANA);
	}

	/** Whether they dash right now, and can't do anything else with their hands. */
	public static boolean isOn(Player player) {
		return player.hasAttached(WAY) || player.hasAttached(DASHES);
	}

	/** Whether nothing can hurt or push them, which goes on for a moment after the dash. */
	public static boolean isUntouchable(Player player) {
		return player.hasAttached(RUNS) || isOn(player);
	}

	/** Whether a click of a player does nothing. The blades cut by themselves. */
	public static boolean holdsBack(Player player) {
		return isOn(player) && striking != player;
	}

	/** Whether nothing holds them, and their feet or the water carry them. */
	public static boolean canMove(Player player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying
				&& !player.isSwimming() && !player.isUnderWater() && !player.isAutoSpinAttack() && !ShockEffect.isShocked(player) && !isHeld(player);
	}

	/** Whether they are in a cobweb or in roots that hold them. */
	static boolean isHeld(Player player) {
		return player.level().getBlockStates(player.getBoundingBox().deflate(1.0E-5)).anyMatch(state -> state.is(Blocks.COBWEB) || state.getBlock() instanceof SlowingRootsBlock);
	}

	/** Called in every tick on both sides. Whoever dashed in the air has to come down somewhere before they can do it again. */
	public static void land(Player player) {
		if (player.hasAttached(IN_THE_AIR) && !isOn(player) && (player.onGround() || player.isInWater() || player.onClimbable() || player.isPassenger())) {
			player.removeAttached(IN_THE_AIR);
		}
	}

	/** What the player gets to read if they can't dash, or null if nothing has to be said, or nothing is wrong. */
	private static @Nullable Component findProblem(ServerPlayer player) {
		int rest = player.getAttachedOrElse(RESTS, 0);

		if (!canMove(player) || isOn(player)) {
			return null;
		}

		if (!holdsIt(player)) {
			return TwoKatanas.holdsOneOfEach(player) ? Guard.message("one_of_each") : null;
		}

		if (rest > 0) {
			int seconds = (rest + 19) / 20;
			return seconds == 1 ? Guard.message("rests_one") : Guard.message("rests", seconds);
		}

		return player.hasAttached(IN_THE_AIR) ? Guard.message("in_the_air") : Guard.isTooHungry(player) ? Guard.message("hungry") : null;
	}

	/** Crosses the blades of a player if they can dash. Returns whether they do. */
	public static boolean start(ServerPlayer player) {
		Component problem = findProblem(player);

		if (problem != null || !holdsIt(player) || !canMove(player) || isOn(player)) {
			refuse(player, problem);
			return false;
		}

		Guard.end(player);
		TwoKatanas.startOver(player);
		Run run = new Run(player);
		player.setAttached(RUNS, run);
		player.setAttached(WAY, new DashWay());
		player.setAttached(DASHES, true);
		player.setAttached(IN_THE_AIR, true);
		rest(player, DashWay.TICKS + REST);
		// Their own client has played it already.
		player.level().playSound(player, player.getX(), player.getEyeY(), player.getZ(), CROSS_SOUND, SoundSource.PLAYERS, 1.0F, 1.0F);
		// Why it didn't work a moment ago.
		player.sendOverlayMessage(Component.empty());

		if (Guard.getsHungry(player)) {
			SilverHunger.eatUp(player, FOOD);
		}

		wearOut(player, run, WEAR);
		return true;
	}

	private static void refuse(ServerPlayer player, @Nullable Component why) {
		if (why != null) {
			player.sendOverlayMessage(why);
		}

		if (!isOn(player)) {
			// Their client may think something else.
			showRest(player, player.getAttachedOrElse(RESTS, 0));
		}
	}

	private static void tellOver(ServerPlayer player, int number) {
		if (ServerPlayNetworking.canSend(player, DashOver.TYPE)) {
			ServerPlayNetworking.send(player, new DashOver(number));
		}
	}

	private static void rest(ServerPlayer player, int ticks) {
		player.setAttached(RESTS, ticks);
		showRest(player, ticks);
	}

	/** For all Dash Katanas, because it is the player who has to rest. */
	private static void showRest(ServerPlayer player, int ticks) {
		ItemStack katana = new ItemStack(Katanas.DASH_KATANA);

		if (ticks > 0) {
			player.getCooldowns().addCooldown(katana, ticks + MARGIN);
		} else {
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(katana));
		}
	}

	/** Called when the blades have crossed, and the player leaves the place where they are. */
	private static void rush(ServerPlayer player, float yaw) {
		Run run = player.getAttached(RUNS);

		if (run != null && !run.isOver && run.start == null && Float.isFinite(yaw)) {
			player.getAttachedOrThrow(WAY).start(player, yaw);
			run.start = player.position();
			run.place = run.start;
			player.level().playSound(player, player.getX(), player.getEyeY(), player.getZ(), RUSH_SOUND, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
	}

	/** Called when they are where they wanted to go. */
	private static void arrive(ServerPlayer player) {
		Run run = player.getAttached(RUNS);

		if (run != null && !run.isOver) {
			hitOnTheWay(player, run);
			end(player, run);
		}
	}

	/**
	 * Called when the client says that somebody has moved, before the server tries whether they can.
	 *
	 * @return whether they dash, and the server moved them
	 */
	public static boolean follow(ServerPlayer player, Vec3 moved) {
		DashWay way = player.getAttached(WAY);

		if (way == null || !way.isRushing() || way.isOver() || moved.horizontalDistanceSqr() == 0.0) {
			return false;
		}

		way.move(player);
		return true;
	}

	private static void end(ServerPlayer player, Run run) {
		run.isOver = true;
		player.removeAttached(WAY);
		player.removeAttached(DASHES);
		rest(player, REST);
	}

	/** Called in every tick of every player. */
	public static void tick(ServerPlayer player) {
		Run run = player.getAttached(RUNS);

		if (run != null && !run.isOver) {
			goOn(player, run);
		} else {
			if (run != null && --run.safe < 0) {
				player.removeAttached(RUNS);
			}

			land(player);
			recover(player);
		}

		if (player.hasAttached(RESTS) != player.hasAttached(RESTING)) {
			player.setAttached(RESTING, player.hasAttached(RESTS) ? true : null);
		}
	}

	private static void recover(ServerPlayer player) {
		Integer rest = player.getAttached(RESTS);

		if (rest == null) {
			return;
		}

		if (rest > 1) {
			player.setAttached(RESTS, rest - 1);

			// After they joined or came back to life.
			if (!player.getCooldowns().isOnCooldown(new ItemStack(Katanas.DASH_KATANA))) {
				showRest(player, rest - 1);
			}

			return;
		}

		player.removeAttached(RESTS);
		showRest(player, 0);
		Guard.playReady(player);
	}

	private static void goOn(ServerPlayer player, Run run) {
		if (++run.ticks > DashWay.TICKS + PATIENCE || !player.isAlive() || player.isPassenger() || player.level() != run.level || !hitOnTheWay(player, run)) {
			end(player, run);
			tellOver(player, run.number);
		}
	}

	/**
	 * Cuts everybody between the place where they were and the one where they are now.
	 *
	 * @return false if it wasn't the dash that brought them there. Then nobody is cut, because nobody was in their way.
	 */
	private static boolean hitOnTheWay(ServerPlayer player, Run run) {
		if (run.start == null) {
			return true;
		}

		if (!player.getAttachedOrThrow(WAY).hasCarried(player)) {
			return false;
		}

		Vec3 from = run.place;
		run.place = player.position();
		striking = player;

		try {
			for (Passed passed : findPassed(player, from, run.place, enemy -> isEnemy(player, enemy))) {
				if (run.victims < MOST_VICTIMS && run.passed.add(Foes.bodyOf(passed.entity)) && TwoKatanas.isAllowed(player, passed.entity) && cut(player, run, passed.entity, run.place.subtract(from))) {
					run.victims++;
					wearOut(player, run, WEAR_PER_HIT);
				}
			}
		} finally {
			striking = null;
		}

		return true;
	}

	/** As with a push, but whoever only fights those who have hurt or annoyed them has to be after the player. A push wouldn't make them angry. */
	private static boolean isEnemy(ServerPlayer player, LivingEntity entity) {
		return GuardShove.isEnemy(player, entity) && (entity instanceof Player || Foes.isMonster(entity) || entity instanceof Mob mob && mob.getTarget() == player);
	}

	/** Whom the blades cut between two places, as far as a client can tell. It shows that at once, without waiting for the server. */
	public static List<Entity> findPassed(Player player, Vec3 from, Vec3 to) {
		return findPassed(player, from, to, enemy -> isForeseen(player, enemy)).stream().map(Passed::entity).toList();
	}

	/** Whether a client can tell that they get cut. It doesn't know which players its own can hurt, or whom an angry mob is after. */
	private static boolean isForeseen(Player player, LivingEntity entity) {
		return (Foes.isMonster(entity) || entity instanceof Mob mob && mob.isAggressive()) && !WithinReach.isSpared(player, entity);
	}

	/** Every enemy on the way, in the order in which they come. */
	private static List<Passed> findPassed(Player player, Vec3 from, Vec3 to, Predicate<LivingEntity> isEnemy) {
		Vec3 way = to.subtract(from).horizontal();
		double length = way.length();

		if (length < STILL) {
			return List.of();
		}

		Vec3 ahead = way.scale(1.0 / length);
		double half = 0.5 * player.getBbWidth();
		AABB box = player.getBoundingBox().move(from.subtract(player.position()));
		AABB all = box.minmax(box.move(to.subtract(from)));
		return player.level().getEntities(player, all.inflate(WIDTH, 0.0, WIDTH), EntitySelector.NO_SPECTATORS).stream()
				.filter(entity -> Foes.bodyOf(entity) instanceof LivingEntity body && body.isAlive() && isEnemy.test(body))
				.map(entity -> new Passed(entity, entity.getBoundingBox().getCenter().subtract(from).dot(ahead)))
				.filter(passed -> {
					AABB other = passed.entity.getBoundingBox();
					double side = Math.abs(other.getCenter().subtract(from).dot(new Vec3(ahead.z, 0.0, -ahead.x)));
					double deep = 0.5 * (Math.abs(ahead.x) * other.getXsize() + Math.abs(ahead.z) * other.getZsize());
					double wide = 0.5 * (Math.abs(ahead.z) * other.getXsize() + Math.abs(ahead.x) * other.getZsize());
					Vec3 eyes = from.lerp(to, Mth.clamp(passed.distance / length, 0.0, 1.0)).add(0.0, player.getEyeHeight(), 0.0);
					return passed.distance >= 0.0 && passed.distance <= length + half + deep && side <= half + WIDTH + wide
							&& WithinReach.canReach(player, eyes, other, SIGHT);
				})
				.sorted(Comparator.comparingDouble(Passed::distance)).toList();
	}

	/** What a cut does without enchantments. Whatever makes their hits stronger or weaker counts, but not what they hold by now. */
	private static float damageOf(ServerPlayer player) {
		AttributeInstance damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, changed -> {
		});
		damage.replaceFrom(player.getAttribute(Attributes.ATTACK_DAMAGE));
		damage.removeModifier(Item.BASE_ATTACK_DAMAGE_ID);
		damage.setBaseValue(DAMAGE);
		return (float) damage.getValue();
	}

	private static long countTotems(LivingEntity entity) {
		return Stream.of(InteractionHand.values()).filter(hand -> entity.getItemInHand(hand).has(DataComponents.DEATH_PROTECTION)).count();
	}

	/** Like a hit with the katana in the main hand, with everything that this one is enchanted with. Returns whether it hurt them. */
	private static boolean cut(ServerPlayer player, Run run, Entity target, Vec3 way) {
		LivingEntity body = (LivingEntity) Foes.bodyOf(target);
		LastHitAccessor hits = (LastHitAccessor) body;
		DamageSource source = player.damageSources().source(DAMAGE_TYPE, player);
		float plain = damageOf(player);
		float damage = EnchantmentHelper.modifyDamage(player.level(), run.main, target, source, plain);
		long totems = countTotems(body);
		int cooldown = body.damageCooldownTime;
		float lastHurt = hits.qualityOfLife$getLastHurt();
		boolean isHurt;

		try {
			// As if nothing had hit them a moment ago, and for whatever hits them next it was never there.
			body.damageCooldownTime = 0;
			isHurt = damage > 0.0F && withBetterLooting(player, () -> target.hurtServer(player.level(), source, damage));
		} finally {
			body.damageCooldownTime = cooldown;
			hits.qualityOfLife$setLastHurt(lastHurt);
		}

		if (!isHurt) {
			return false;
		}

		if (damage > plain) {
			player.magicCrit(target);
		}

		// A totem also saves them from the fire.
		if (countTotems(body) == totems) {
			EnchantmentHelper.doPostAttackEffectsWithItemSource(player.level(), body, source, run.main);
		}

		pushAside(player, run, body, way, PUSH * EnchantmentHelper.modifyKnockback(player.level(), run.main, target, source, 0.0F));
		player.setLastHurtMob(body);
		showCut(player, target);

		if (body.isAlive()) {
			Bleeding.begin(player, body);
		}

		return true;
	}

	/**
	 * The game only looks for Looting in the main hand. As long as something hurts somebody here, and the player holds both katanas, it
	 * finds the same one there, but with the Looting of the other one if that is better.
	 *
	 * @return whether it hurt them
	 */
	static boolean withBetterLooting(ServerPlayer player, BooleanSupplier hurt) {
		Holder<Enchantment> looting = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
		int level = EnchantmentHelper.getItemEnchantmentLevel(looting, player.getOffhandItem());
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		ItemStack held = inventory.getItem(selected);

		if (!holdsIt(player) || level <= EnchantmentHelper.getItemEnchantmentLevel(looting, held)) {
			return hurt.getAsBoolean();
		}

		ItemStack lucky = held.copy();
		EnchantmentHelper.updateEnchantments(lucky, enchantments -> enchantments.set(looting, level));
		inventory.setItem(selected, lucky);

		try {
			return hurt.getAsBoolean();
		} finally {
			if (inventory.getItem(selected) == lucky) {
				inventory.setItem(selected, held);
			}
		}
	}

	/** To the side where they stand, out of the way of the player. Those in the middle go to the left and to the right by turns. */
	private static void pushAside(ServerPlayer player, Run run, LivingEntity body, Vec3 way, float strength) {
		if (strength <= 0.0F) {
			return;
		}

		Vec3 right = new Vec3(-way.z, 0.0, way.x).normalize();
		double side = body.position().subtract(run.start).dot(right);

		if (Math.abs(side) < MIDDLE ? run.victims % 2 == 1 : side < 0.0) {
			right = right.reverse();
		}

		body.knockback(strength, -right.x, -right.z, player.damageSources().playerAttack(player), 0.0F);
		Vec3 speed = body.getDeltaMovement();
		body.setDeltaMovement(speed.x, Math.min(speed.y, HOP), speed.z);
		body.syncVelocity = true;
	}

	/** For everybody, but not for the player if they have seen it already when they came there. */
	private static void showCut(ServerPlayer player, Entity target) {
		Vec3 chest = chestOf(target);
		ServerPlayer knows = isForeseen(player, (LivingEntity) Foes.bodyOf(target)) ? player : null;

		for (ServerPlayer other : player.level().players()) {
			if (other != knows) {
				player.level().sendParticles(other, CROSS, false, false, chest.x, chest.y, chest.z, 0, target.getBbWidth(), other == player ? 0 : SEEN_LATE, 0.0, 1.0);
			}
		}

		for (float pitch : CUT_PITCHES) {
			player.level().playSound(knows, chest.x, chest.y, chest.z, CUT_SOUND, SoundSource.PLAYERS, 1.0F, pitch);
		}
	}

	public static Vec3 chestOf(Entity target) {
		return target.getBoundingBox().getCenter().add(0.0, 0.15 * target.getBbHeight(), 0.0);
	}

	private static void wearOut(ServerPlayer player, Run run, int amount) {
		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)) {
			ItemStack katana = slot == EquipmentSlot.MAINHAND ? run.main : run.off;

			// They can change what they hold on the way.
			if (!katana.isEmpty() && player.getItemBySlot(slot) == katana) {
				katana.hurtAndBreak(amount, player, slot);
			}
		}
	}
}
