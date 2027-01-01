package qualityoflife.katana;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.apple.SilverHunger;
import qualityoflife.lightning.ShockEffect;

/**
 * Whoever holds two Slash Katanas can cross them in front of them. For a moment they stop everything that a shield would stop, and
 * then the player has to rest. The server decides about all of it. For the game it is a shield, so that whatever knows what to do
 * about shields does that here too. Only what it costs is different, and that it throws enemies back at the end.
 */
public final class Guard {
	public static final int TICKS = 50;
	/** So long after the end they can cross them again. */
	public static final int REST = 300;
	/** What each hit costs: how much it wears out each of the katanas, and how much food. */
	public static final int WEAR = 2;
	public static final int FOOD = 1;
	/** As much food as it takes at most, no matter how many hits there are. */
	public static final int MOST_FOOD = 6;
	/** A hit with so much damage costs as much as three. */
	public static final float HARD = 10.0F;
	private static final int HARD_COUNTS = 3;
	/** Slimes hurt whoever they touch in every tick. That only counts as often as it would hurt somebody. */
	private static final int SAME_HIT = 10;
	/** How strongly whoever hits them from close by is pushed back. Shields should do that too, but in the game they don't. */
	private static final double PUSH = 0.3;
	/** They slide back. If that lifted them as a hit does, they would hang in front of the player's eyes. */
	private static final double PUSH_UP = 0.08;
	/** Clients show that the katanas rest for a little longer than they do, or they would ask too early now and then. */
	private static final int MARGIN = 2;

	public static final SimpleParticleType SPARK = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("katana_spark"), FabricParticleTypes.simple());

	private static final SoundEvent BLOCK = registerSound("item.katana.block");
	private static final SoundEvent READY = registerSound("item.katana.ready");

	/**
	 * What everybody sees of it.
	 *
	 * @param end the game time when it ends
	 * @param hits how many hits it has stopped
	 */
	public record Crossed(long end, int hits) {
		static final StreamCodec<RegistryFriendlyByteBuf, Crossed> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Crossed::end, ByteBufCodecs.VAR_INT, Crossed::hits, Crossed::new);
	}

	/** Who has crossed them right now. */
	public static final AttachmentType<Crossed> CROSSED = AttachmentRegistry.create(QualityOfLife.id("crossed_katanas"),
			builder -> builder.syncWith(Crossed.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Only for the client of a player: they pressed the key, and the server has not answered yet. */
	public static final AttachmentType<Boolean> EXPECTED = AttachmentRegistry.create(QualityOfLife.id("expects_to_guard"));
	private static final AttachmentType<Block> BLOCKS = AttachmentRegistry.create(QualityOfLife.id("katana_guard"));
	/** For how many more ticks somebody has to rest. It is there from the beginning of a block, so that nobody can get around it by leaving. */
	public static final AttachmentType<Integer> RESTS = AttachmentRegistry.create(QualityOfLife.id("katana_guard_rest"),
			builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** What only the server knows about it. */
	private static final class Block {
		private final ServerLevel level;
		private final ItemStack shield;
		/** When each of those who hit it did that for the last time, in ticks of the player. */
		private final Map<Integer, Integer> hits = new HashMap<>();
		private int ticks = TICKS;
		private int food;
		private int heard = -1;
		/** Something broke it. The hit that did that is stopped, and the next one isn't. */
		private boolean isBroken;

		private Block(ServerLevel level, ItemStack shield) {
			this.level = level;
			this.shield = shield;
		}
	}

	/** Who is being hit right now while they have them crossed. */
	private static @Nullable ServerPlayer target;

	private Guard() {
	}

	static SoundEvent registerSound(String name) {
		Identifier id = QualityOfLife.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(GuardRequest.TYPE, GuardRequest.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GuardOver.TYPE, GuardOver.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GuardRequest.TYPE, (request, context) -> start(context.player()));
		// Their client has a new player there, who doesn't show it.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (player.hasAttached(RESTS)) {
				showRest(player, player.getAttachedOrThrow(RESTS));
			}
		});
		// They can't begin to dig, but a client could say that it finished what it began before.
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !isOn(player) && !Dash.isOn(player));
	}

	/** Whether two katanas block. Both have to be Slash Katanas. */
	public static boolean holdsIt(Player player) {
		return player.getMainHandItem().is(Katanas.KATANA) && player.getOffhandItem().is(Katanas.KATANA);
	}

	/** Whether the player has their katanas crossed, and can't do anything else. Their own client knows it first. */
	public static boolean isOn(Player player) {
		return (player.hasAttached(CROSSED) || player.hasAttached(EXPECTED)) && holdsIt(player);
	}

	/** Without any food left nobody has the strength for it. */
	public static boolean isTooHungry(Player player) {
		return getsHungry(player) && player.getFoodData().getFoodLevel() <= 0 && SilverHunger.left(player) == 0;
	}

	private static boolean canCross(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !ShockEffect.isShocked(player) && !Dash.isOn(player);
	}

	static boolean getsHungry(Player player) {
		return !player.getAbilities().invulnerable && player.level().getDifficulty() != Difficulty.PEACEFUL;
	}

	/** Called when a client says that its player pressed the key. Returns whether they block now. */
	public static boolean start(ServerPlayer player) {
		if (isOn(player)) {
			return true;
		}

		int rest = player.getAttachedOrElse(RESTS, 0);

		if (!holdsIt(player) || !canCross(player)) {
			refuse(player, TwoKatanas.holdsOneOfEach(player) && canCross(player) ? message("one_of_each") : null);
			return false;
		}

		if (rest > 0) {
			int seconds = (rest + 19) / 20;
			refuse(player, seconds == 1 ? message("rests_one") : message("rests", seconds));
			return false;
		}

		if (isTooHungry(player)) {
			refuse(player, message("hungry"));
			return false;
		}

		player.setAttached(BLOCKS, new Block(player.level(), makeShield(player)));
		player.setAttached(CROSSED, new Crossed(player.level().getGameTime() + TICKS, 0));
		player.setAttached(RESTS, REST);
		player.setSprinting(false);
		TwoKatanas.startOver(player);
		// Why it didn't work a moment ago.
		player.sendOverlayMessage(Component.empty());
		return true;
	}

	static Component message(String name, Object... values) {
		return Component.translatable("item.quality_of_life.katana." + name, values);
	}

	private static void refuse(ServerPlayer player, @Nullable Component why) {
		if (why != null) {
			player.sendOverlayMessage(why);
		}

		// Their client only hears from the server what is in the other hand after a swap. Until then it asks for the wrong thing.
		tellOver(player, Dash.holdsIt(player));
	}

	private static void tellOver(ServerPlayer player, boolean dashes) {
		if (ServerPlayNetworking.canSend(player, GuardOver.TYPE)) {
			ServerPlayNetworking.send(player, new GuardOver(dashes));
		}
	}

	/** It blocks what a shield blocks, also if something changes that, but at once, and it has its own sounds and its own wear. */
	private static ItemStack makeShield(ServerPlayer player) {
		BlocksAttacks blocks = new ItemStack(Items.SHIELD).get(DataComponents.BLOCKS_ATTACKS);
		ItemStack shield = player.getMainHandItem().copy();

		if (blocks != null) {
			shield.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.0F, 0.0F, blocks.damageReductions(),
					new BlocksAttacks.ItemDamageFunction(0.0F, 0.0F, 0.0F), blocks.bypassedBy(), Optional.empty(), Optional.empty()));
		}

		return shield;
	}

	/** Called when they do something else instead. Nobody gets thrown back then. */
	static void end(ServerPlayer player) {
		if (player.hasAttached(BLOCKS)) {
			stop(player);
		}
	}

	private static void stop(ServerPlayer player) {
		player.removeAttached(BLOCKS);
		player.removeAttached(CROSSED);
		player.setAttached(RESTS, REST);
		showRest(player, REST);
		tellOver(player, false);
	}

	/** For all Slash Katanas, because it is the player who has to rest. */
	private static void showRest(ServerPlayer player, int ticks) {
		player.getCooldowns().addCooldown(new ItemStack(Katanas.KATANA), ticks + MARGIN);
	}

	/** Called in every tick of every player. */
	public static void tick(ServerPlayer player) {
		Block block = player.getAttached(BLOCKS);

		if (block != null) {
			boolean goesOn = !block.isBroken && isOn(player) && canCross(player) && player.level() == block.level;

			if (--block.ticks <= 0 || !goesOn) {
				stop(player);
			}

			// Whoever has to stop early has no strength left for it.
			if (block.ticks <= 0 && goesOn) {
				GuardShove.shove(player);
			}

			return;
		}

		Integer rest = player.getAttached(RESTS);

		if (rest == null) {
			return;
		}

		if (rest > 1) {
			player.setAttached(RESTS, rest - 1);

			// After they joined or came back to life.
			if (!player.getCooldowns().isOnCooldown(new ItemStack(Katanas.KATANA))) {
				showRest(player, rest - 1);
			}

			return;
		}

		player.removeAttached(RESTS);
		playReady(player);
	}

	/** Only they hear it. */
	static void playReady(ServerPlayer player) {
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(READY), SoundSource.PLAYERS,
				player.getX(), player.getEyeY(), player.getZ(), 1.0F, 1.0F, player.getRandom().nextLong()));
	}

	/** What the game takes for a shield, or null if they don't block. */
	public static @Nullable ItemStack shieldOf(ServerPlayer player) {
		Block block = player.getAttached(BLOCKS);
		return block != null && !block.isBroken && isOn(player) ? block.shield : null;
	}

	/**
	 * Called instead of everything that hurts a player.
	 *
	 * @param hurt what the game does then. Returns whether it hurt them.
	 */
	public static boolean hurt(ServerPlayer player, BooleanSupplier hurt) {
		if (shieldOf(player) == null) {
			return hurt.getAsBoolean();
		}

		// Thorns and the like can hurt somebody else in the middle of it.
		ServerPlayer before = target;
		target = player;

		try {
			return hurt.getAsBoolean();
		} finally {
			target = before;
			Block block = player.getAttached(BLOCKS);

			if (block != null && (block.isBroken || !isOn(player))) {
				stop(player);
			}
		}
	}

	/** Whether something hits them right now and meets their katanas, or would if it came from the front. */
	public static boolean isHit(ServerPlayer player) {
		return target == player;
	}

	/** What they hold up while something hits them, or null. Also if it was broken in the middle of it. */
	public static @Nullable ItemStack heldUp(ServerPlayer player) {
		Block block = isHit(player) ? player.getAttached(BLOCKS) : null;
		return block == null ? null : block.shield;
	}

	/**
	 * Called when the game wants to know from which side something hits somebody with a shield. For the game that is where it touches
	 * them, so an arrow from in front of them comes from behind if it only grazes their side. At katanas it comes from where it flew.
	 *
	 * @param angle between where they look and where it touches them
	 */
	public static double angleOf(DamageSource source, double angle) {
		if (target == null || !(source.getDirectEntity() instanceof Projectile projectile) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return angle;
		}

		Vec3 back = projectile.getDeltaMovement().horizontal().reverse();

		// It falls on them from above.
		if (back.horizontalDistance() < 0.01) {
			return angle;
		}

		double ahead = Vec3.directionFromRotation(0.0F, target.getYHeadRot()).dot(back.normalize());
		return Math.min(angle, Math.acos(Math.clamp(ahead, -1.0, 1.0)));
	}

	/** Called when somebody hits it who can keep others from using their shield for a while. */
	public static void breakOpen(ServerPlayer player) {
		Block block = player.getAttached(BLOCKS);

		if (block != null) {
			block.isBroken = true;
		}
	}

	/** Called when it has stopped a hit, with all the damage that it would have done. */
	public static void onBlocked(ServerPlayer player, DamageSource source, float damage) {
		Block block = player.getAttached(BLOCKS);

		if (block == null || !isNew(player, block, source.getDirectEntity())) {
			return;
		}

		int hits = damage >= HARD ? HARD_COUNTS : 1;
		Crossed crossed = player.getAttachedOrThrow(CROSSED);
		player.setAttached(CROSSED, new Crossed(crossed.end(), crossed.hits() + 1));

		if (getsHungry(player)) {
			block.food += SilverHunger.eatUp(player, Math.min(hits * FOOD, MOST_FOOD - block.food));
		}

		// Or an arrow volley would be as loud as an anvil.
		if (block.heard != player.tickCount) {
			block.heard = player.tickCount;
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), BLOCK, SoundSource.PLAYERS, 1.0F, 0.97F + 0.1F * player.getRandom().nextFloat());
		}

		if (source.getDirectEntity() instanceof LivingEntity attacker) {
			GuardShove.push(player, attacker, PUSH, PUSH_UP);
		}

		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)) {
			player.getItemBySlot(slot).hurtAndBreak(hits * WEAR, player, slot);
		}
	}

	/** Whether this is a hit of its own, and not somebody who still touches them. */
	private static boolean isNew(ServerPlayer player, Block block, @Nullable Entity attacker) {
		if (attacker == null) {
			return true;
		}

		Integer last = block.hits.get(attacker.getId());

		// Two katanas also hurt somebody who was hurt a moment ago.
		if (last != null && player.tickCount - last < SAME_HIT && player.damageCooldownTime > SAME_HIT) {
			return false;
		}

		block.hits.put(attacker.getId(), player.tickCount);
		return true;
	}
}
