package qualityoflife.goat;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;

/** Goats that got a taste for coffee berries. They follow their owner and ram enemies. All others are left as they are. */
public final class TameGoats {
	/** Wild goats have none. The client has to know whose goat it is, or it would try the other hand as well. */
	public static final AttachmentType<TameGoat> TAME = AttachmentRegistry.create(QualityOfLife.id("tame_goat"),
			builder -> builder.persistent(TameGoat.CODEC).syncWith(TameGoat.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** One in so many berries tames a goat, as with the bones of wolves. */
	private static final int BERRIES_TO_TAME = 3;
	private static final double HEALTH = 30.0;
	/** How much a berry heals. */
	private static final float HEALING = 4.0F;
	/** The entity events of goats. */
	static final byte LOWER_HEAD = 58;
	static final byte RAISE_HEAD = 59;

	/** PROBE: what the goats with the tag "probe" think. */
	public static final java.util.Map<Goat, String> TRACE = new java.util.WeakHashMap<>();
	public static final java.util.Map<Goat, String> CHOICE = new java.util.WeakHashMap<>();

	private TameGoats() {
	}

	/** Whether it has no time for a ride. Boats pick up whoever touches them, and it would sit next to its enemy and do nothing. */
	public static boolean staysOutOf(Goat goat, net.minecraft.world.entity.Entity vehicle) {
		return !goat.entityTags().contains("probe_old") && goat.hasAttached(TAME) && (goat.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET)
				|| vehicle.hasPassenger(rider -> rider instanceof LivingEntity living && qualityoflife.Foes.isWorthSeeking(owner(goat), living, null)));
	}

	/** Attachments have to be known before the first world is loaded. */
	public static void initialize() {
	}

	/** Its owner, unless they are in another world. Then it does the same as while they don't play. */
	static @Nullable LivingEntity owner(Goat goat) {
		LivingEntity owner = ((OwnableEntity) goat).getOwner();
		return owner == null || owner.level() != goat.level() ? null : owner;
	}

	/** What a player does to a goat, or null if it is up to the game. */
	public static @Nullable InteractionResult interact(Goat goat, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		TameGoat tame = goat.getAttached(TAME);

		if (tame != null && !tame.owner().matches(player)) {
			return null;
		}

		if (stack.is(Coffee.BEANS.get(Roast.BERRY)) && (tame == null || goat.getHealth() < goat.getMaxHealth())) {
			if (goat.level() instanceof ServerLevel level) {
				stack.consume(1, player);
				feed(level, goat, player, tame != null);
			}

			return InteractionResult.SUCCESS;
		}

		if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && tame != null) {
			if (!goat.level().isClientSide()) {
				goat.setAttached(TAME, new TameGoat(tame.owner(), !tame.stays()));
				goat.getNavigation().stop();
				player.sendOverlayMessage(Component.translatable("entity.quality_of_life.tame_goat." + (tame.stays() ? "follows" : "stays")));
			}

			return InteractionResult.SUCCESS;
		}

		return null;
	}

	private static void feed(ServerLevel level, Goat goat, Player player, boolean isTame) {
		level.playSound(null, goat, goat.isScreamingGoat() ? SoundEvents.GOAT_SCREAMING_EAT : SoundEvents.GOAT_EAT, goat.getSoundSource(),
				1.0F, goat.getVoicePitch());
		goat.gameEvent(GameEvent.EAT);

		if (isTame) {
			goat.heal(HEALING);
			puff(level, goat, ParticleTypes.HEART);
		} else if (goat.getRandom().nextInt(BERRIES_TO_TAME) == 0) {
			tame(goat, EntityReference.of(player));
			goat.getNavigation().stop();
			// It may have been about to ram somebody.
			level.broadcastEntityEvent(goat, RAISE_HEAD);
			puff(level, goat, ParticleTypes.HEART);

			if (player instanceof ServerPlayer serverPlayer) {
				CriteriaTriggers.TAME_ANIMAL.trigger(serverPlayer, goat);
			}
		} else {
			puff(level, goat, ParticleTypes.SMOKE);
		}
	}

	private static void tame(Goat goat, EntityReference<LivingEntity> owner) {
		goat.setAttached(TAME, new TameGoat(owner, false));
		goat.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
		goat.setHealth(goat.getMaxHealth());
	}

	/** As many as around a wolf. */
	private static void puff(ServerLevel level, Goat goat, ParticleOptions particle) {
		for (int i = 0; i < 7; i++) {
			level.sendParticles(particle, goat.getRandomX(1.0), goat.getRandomY() + 0.5, goat.getRandomZ(1.0), 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** The kids of two goats of the same owner belong to that owner. */
	public static void inherit(Goat kid, Goat parent, @Nullable TameGoat other) {
		TameGoat tame = parent.getAttached(TAME);

		if (tame != null && other != null && tame.owner().equals(other.owner())) {
			tame(kid, tame.owner());
		}
	}
}
