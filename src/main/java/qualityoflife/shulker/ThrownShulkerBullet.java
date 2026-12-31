package qualityoflife.shulker;

import java.util.List;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;

/**
 * What a shulker shoots, but thrown by a player. It follows whoever it was thrown at and makes them float up. Without anyone
 * to follow it flies straight ahead.
 */
public class ThrownShulkerBullet extends Projectile {
	/** Both are the same as when a shulker hits someone. */
	public static final float DAMAGE = 4.0F;
	public static final int LEVITATION_TICKS = 200;
	/** In blocks per tick. */
	public static final float SPEED = 0.8F;
	/** How far away someone can be when it is thrown at them. */
	public static final double REACH = 32.0;
	/** It also follows monsters that are only just beside the crosshair, up to this many degrees. */
	private static final double MOST_ASIDE = 12.0;
	/** It counts as aimed at them, or as a hit, if they are only just missed, in blocks. The game does the same for arrows. */
	private static final double MARGIN = 0.3;
	/** How much it turns towards them in each tick. */
	private static final double TURN = 0.3;
	/** It leaves the hand straight ahead. */
	private static final int STRAIGHT_TICKS = 2;
	private static final int LIFETIME = 100;
	/** Everyone can hit it to stop it, but not right in front of whoever threw it, or they would hit their own. */
	private static final int SAFE_TICKS = 5;
	private static final double VISIBLE = 128.0;
	private static final double NOT_IN_FACE = 3.5;

	private @Nullable Entity target;

	public ThrownShulkerBullet(EntityType<? extends ThrownShulkerBullet> type, Level level) {
		super(type, level);
	}

	public ThrownShulkerBullet(Level level, LivingEntity owner, ItemStack stack) {
		this(ShulkerBullets.THROWN_BULLET, level);
		setOwner(owner);
		setPos(owner.getX(), owner.getEyeY() - 0.2, owner.getZ());
		this.target = findTarget(level, owner);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
	}

	/** Whoever is at the crosshair, or else the monster that is closest to it. */
	private static @Nullable Entity findTarget(Level level, LivingEntity thrower) {
		Vec3 eye = thrower.getEyePosition();
		Vec3 look = thrower.getLookAngle();
		// Of the dragon one can only aim at the parts.
		List<Entity> around = level.getEntities(thrower, thrower.getBoundingBox().inflate(REACH), entity -> entity.canBeHitByProjectile()
				&& (entity instanceof LivingEntity living ? Foes.isFoe(thrower, living) : entity instanceof EnderDragonPart));
		Entity best = null;
		double bestScore = Double.MAX_VALUE;

		for (Entity entity : around) {
			Vec3 way = entity.getBoundingBox().getCenter().subtract(eye);
			boolean isAimedAt = entity.getBoundingBox().inflate(MARGIN).clip(eye, eye.add(look.scale(REACH))).isPresent();
			double aside = Math.toDegrees(Math.acos(Math.clamp(way.normalize().dot(look), -1.0, 1.0)));

			if (way.length() > REACH || !isAimedAt && (aside > MOST_ASIDE || !isThreat(entity, thrower))) {
				continue;
			}

			// The closest one at the crosshair comes before all those beside it.
			double score = isAimedAt ? way.length() - REACH : aside;

			if (score < bestScore && thrower.hasLineOfSight(entity)) {
				best = entity;
				bestScore = score;
			}
		}

		return best;
	}

	/** It never picks animals, villagers, peaceful players or those who are only angry when someone hits them, unless it is thrown right at them. */
	private static boolean isThreat(Entity entity, LivingEntity thrower) {
		if (entity.isInvisible()) {
			return false;
		}

		if (entity instanceof Player player) {
			return player == thrower.getLastHurtByMob() && !player.hasInfiniteMaterials();
		}

		return entity instanceof EnderDragonPart || entity instanceof Mob mob && mob.getTarget() == thrower
				|| entity instanceof Enemy && !(entity instanceof NeutralMob) && !(entity instanceof AbstractPiglin);
	}

	/** Whom it follows. Only the server knows. */
	public @Nullable Entity getTarget() {
		return this.target;
	}

	@Override
	public void tick() {
		super.tick();

		if (level() instanceof ServerLevel level) {
			if (this.tickCount > LIFETIME) {
				burst(level);
				return;
			}

			steer();
			// From inside of someone it would never run into them.
			Entity around = findAround(level);
			HitResult hit = around != null ? new EntityHitResult(around, position()) : ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);

			if (hit.getType() != HitResult.Type.MISS) {
				hitTargetOrDeflectSelf(hit);

				if (isRemoved()) {
					return;
				}
			}
		} else if (this.tickCount > STRAIGHT_TICKS) {
			level().addParticle(ParticleTypes.END_ROD, getX(), getY() + 0.15, getZ(), 0.0, 0.0, 0.0);
		}

		setPos(position().add(getDeltaMovement()));
		updateRotation();
		applyEffectsFromBlocks();
	}

	/** Others than the target only when it has left the hand, or it would hit those who stand right behind the thrower. */
	private @Nullable Entity findAround(ServerLevel level) {
		return level.getEntities(this, getBoundingBox().inflate(MARGIN), entity -> (entity == this.target || this.tickCount > STRAIGHT_TICKS)
						&& canHitEntity(entity) && entity.getBoundingBox().inflate(MARGIN).contains(position()))
				.stream().findFirst().orElse(null);
	}

	private void steer() {
		if (this.target == null || this.tickCount <= STRAIGHT_TICKS) {
			return;
		}

		// They can also become friends, or leave.
		if (!this.target.isAlive() || this.target.level() != level() || !canHitEntity(this.target)) {
			this.target = null;
			return;
		}

		Vec3 way = this.target.getBoundingBox().getCenter().subtract(position());
		Vec3 heading = getDeltaMovement().normalize();
		// Close to them it turns faster, or it would fly circles around them.
		Vec3 turned = heading.lerp(way.normalize(), way.length() < 3.0 * SPEED ? 1.0 : TURN);
		// Right behind it there is no direction in between.
		setDeltaMovement((turned.lengthSqr() < 1.0E-3 ? way : turned).normalize().scale(SPEED));
		this.needsSync = true;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && !(entity instanceof ThrownShulkerBullet) && !(entity instanceof LivingEntity living && !Foes.isFoe(getOwner(), living));
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);

		if (!(level() instanceof ServerLevel level)) {
			return;
		}

		Entity victim = hit.getEntity();
		Entity owner = getOwner();

		if (owner instanceof LivingEntity thrower) {
			thrower.setLastHurtMob(victim);
		}

		DamageSource damage = level.damageSources().source(ShulkerBullets.DAMAGE, this, owner == null ? this : owner);

		// Shields stop it, and so does everything else that keeps them from being hurt.
		if (victim.hurtServer(level, damage, DAMAGE) && victim instanceof LivingEntity living) {
			living.addEffect(new MobEffectInstance(MobEffects.LEVITATION, LEVITATION_TICKS), owner == null ? this : owner);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		setPos(hit.getLocation());
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			burst(level);
		}
	}

	private void burst(ServerLevel level) {
		level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 2, 0.2, 0.2, 0.2, 0.0);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SHULKER_BULLET_HIT, SoundSource.PLAYERS, 1.0F, 1.0F);
		discard();
	}

	/** A breeze throws it back. After that it follows nobody any more. */
	@Override
	protected void onDeflection(boolean byAttack) {
		super.onDeflection(byAttack);
		this.target = null;
	}

	/** One hit stops it, like those of shulkers. */
	@Override
	public boolean isPickable() {
		return this.tickCount > SAFE_TICKS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!isRemoved()) {
			level.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 15, 0.2, 0.2, 0.2, 0.0);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.SHULKER_BULLET_HURT, SoundSource.PLAYERS, 1.0F, 1.0F);
			discard();
		}

		return true;
	}

	@Override
	public boolean hurtClient(DamageSource source) {
		return true;
	}

	/** As far as it flies, and not right in front of the eyes of whoever threw it. */
	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < VISIBLE * VISIBLE && (this.tickCount >= 2 || distance > NOT_IN_FACE * NOT_IN_FACE);
	}

	@Override
	public boolean isOnFire() {
		return false;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}
}
