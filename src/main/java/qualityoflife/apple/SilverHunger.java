package qualityoflife.apple;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;

/**
 * Silver drumsticks above the normal ones, which are to hunger what absorption is to health. Whatever makes a player hungry takes
 * them first, and as long as there are some, their saturation and their food stay as they are.
 */
public final class SilverHunger extends MobEffect {
	/** Two drumsticks for each level of the effect. */
	public static final int POINTS = 4;
	/** For so much exhaustion the game takes one point of saturation or food. */
	private static final float EXHAUSTION = 4.0F;

	public static final Holder<MobEffect> EFFECT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, QualityOfLife.id("silver_hunger"), new SilverHunger());
	/** Only means something together with the effect. */
	private static final AttachmentType<Integer> LEFT = AttachmentRegistry.create(QualityOfLife.id("silver_hunger"),
			builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.targetOnly()));

	private SilverHunger() {
		super(MobEffectCategory.BENEFICIAL, 0xC2D3E0);
	}

	static void initialize() {
		// Someone who comes back from the End is a new player with the same effects, and these would fill it up again.
		ServerPlayerEvents.COPY_FROM.register((before, player, alive) -> {
			if (alive && before.hasAttached(LEFT)) {
				player.setAttached(LEFT, before.getAttached(LEFT));
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !source.is(DamageTypes.STARVE) || !(entity instanceof Player player) || left(player) == 0);
	}

	/** How many points a player has, of which two are a whole drumstick. Only the server and their own client know it. */
	public static int left(Player player) {
		MobEffectInstance effect = player.getEffect(EFFECT);
		return effect == null ? 0 : Math.min(player.getAttachedOrElse(LEFT, 0), POINTS * (effect.getAmplifier() + 1));
	}

	/** Takes food from a player, silver before the normal one. Returns how much they had of it. */
	public static int eatUp(ServerPlayer player, int points) {
		int silver = Math.min(points, left(player));
		int food = Math.min(points - silver, player.getFoodData().getFoodLevel());

		if (silver > 0) {
			player.setAttached(LEFT, left(player) - silver);
		}

		player.getFoodData().setFoodLevel(player.getFoodData().getFoodLevel() - food);
		return silver + food;
	}

	/** Called in every tick, right before the game takes saturation or food for it. Returns how much is left for that. */
	public static float absorb(ServerPlayer player, float exhaustion) {
		int left = left(player);
		int lost = 0;

		while (exhaustion > EXHAUSTION && lost < left) {
			exhaustion -= EXHAUSTION;
			lost++;
		}

		if (lost > 0 && player.level().getDifficulty() != Difficulty.PEACEFUL) {
			player.setAttached(LEFT, left - lost);
		}

		return exhaustion;
	}

	/** Also when they have it already. Then they get as much as this one gives, or keep what they have if that is more. */
	@Override
	public void onEffectStarted(LivingEntity entity, int amplifier) {
		if (entity instanceof ServerPlayer player) {
			player.setAttached(LEFT, Math.max(left(player), POINTS * (amplifier + 1)));
		}
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int ticksLeft, int amplifier) {
		return true;
	}

	/** It is over when nothing is left. */
	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		return entity instanceof Player player && left(player) > 0;
	}
}
