package qualityoflife.katana;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;
import qualityoflife.mixin.LastHitAccessor;

/** Whoever was cut in a dash loses a little health again and again. No armor helps, and it still is a hit of the one who cut them. */
public final class Bleeding extends MobEffect {
	public static final int TICKS = 40;
	/** They lose half a heart each time. */
	public static final float DAMAGE = 1.0F;
	private static final int PAUSE = 10;
	private static final int DROPS = 5;

	/** The game lets it fall from everybody who has the effect, now and then. */
	public static final SimpleParticleType DROP = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("blood_drop"), FabricParticleTypes.simple());
	public static final Holder<MobEffect> EFFECT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, QualityOfLife.id("bleeding"), new Bleeding());
	public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, QualityOfLife.id("bleeding"));
	/** Bosses. */
	private static final TagKey<EntityType<?>> NEVER_BLEEDS = TagKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("never_bleeds"));
	private static final AttachmentType<UUID> CUT_BY = AttachmentRegistry.create(QualityOfLife.id("cut_by"));

	private Bleeding() {
		super(MobEffectCategory.HARMFUL, 0x7A0C0C, DROP);
	}

	/** They have to be there before the game starts. */
	static void initialize() {
	}

	/** Who bleeds already begins anew. */
	static void begin(Player player, LivingEntity victim) {
		if (!victim.is(NEVER_BLEEDS)) {
			victim.setAttached(CUT_BY, player.getUUID());
			victim.addEffect(new MobEffectInstance(EFFECT, TICKS), player);
		}
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int ticksLeft, int amplifier) {
		return ticksLeft % PAUSE == 1;
	}

	/** It is no blow: whatever hits them next hurts them as much as it would have without this. */
	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity victim, int amplifier) {
		UUID id = victim.getAttached(CUT_BY);
		Player by = id == null ? null : level.getPlayerByUUID(id);
		DamageSource source = level.damageSources().source(DAMAGE_TYPE, null, by);
		LastHitAccessor hits = (LastHitAccessor) victim;
		int cooldown = victim.damageCooldownTime;
		float lastHurt = hits.qualityOfLife$getLastHurt();
		victim.damageCooldownTime = 0;
		BooleanSupplier hurt = () -> victim.hurtServer(level, source, DAMAGE * (amplifier + 1));

		if (by instanceof ServerPlayer player) {
			Dash.withBetterLooting(player, hurt);
		} else {
			hurt.getAsBoolean();
		}

		victim.damageCooldownTime = cooldown;
		hits.qualityOfLife$setLastHurt(lastHurt);
		level.sendParticles(DROP, victim.getX(), victim.getY(0.6), victim.getZ(), DROPS, 0.35 * victim.getBbWidth(), 0.1 * victim.getBbHeight(), 0.35 * victim.getBbWidth(), 0.0);
		return true;
	}
}
