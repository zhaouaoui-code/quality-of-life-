package qualityoflife.obsidian;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/**
 * A thrown shuriken. It goes through glass and vines. One in four shatters on impact, and the others stay where they land
 * until someone picks them up.
 */
public class ObsidianShuriken extends AbstractArrow {
	/** Glass. It breaks these and flies on. */
	public static final TagKey<Block> BREAKS = TagKey.create(Registries.BLOCK, QualityOfLife.id("shuriken_breaks"));
	/** Vines. It cuts these off, together with what hangs below. */
	public static final TagKey<Block> CUTS = TagKey.create(Registries.BLOCK, QualityOfLife.id("shuriken_cuts"));

	/** An arrow at full speed does 6, not counting critical hits, and a shuriken half a heart more: three and a half hearts. */
	public static final int DAMAGE = 7;
	/** One in this many shatters. */
	private static final int SHATTER_CHANCE = 4;
	/** Blocks per tick of an arrow from a fully drawn bow. */
	private static final double ARROW_SPEED = 3.0;
	/** How much of its speed is left after breaking glass. */
	private static final double SPEED_AFTER_GLASS = 0.75;
	/** In blocks per tick. If it is slower than this, glass stops it like everything else. One that was just thrown gets through about four blocks of it. */
	private static final double GLASS_BREAKING_SPEED = 0.6;
	/** In blocks. It takes another throw to cut off even more, unless that hangs in the air and falls by itself. */
	private static final int LONGEST_STRAND = 32;
	/** In blocks, from its middle to its edge. */
	private static final double HALF_WIDTH = 0.25;
	/** Longer than any way that it can fly in a tick, so something else moved it. */
	private static final double LONGEST_STEP = 8.0;
	/** Degrees per tick. */
	private static final float SPIN = 50.0F;

	private static final EntityDataAccessor<Boolean> GLEAMS = SynchedEntityData.defineId(ObsidianShuriken.class, EntityDataSerializers.BOOLEAN);

	/** Set once it has hit something, so one that drops off a mob or out of a wall hurts nobody. */
	private boolean spent;
	private boolean striking;
	/** Where it was at the beginning of this tick. */
	private Vec3 start = Vec3.ZERO;
	private float spin;
	private float oldSpin;

	public ObsidianShuriken(EntityType<? extends ObsidianShuriken> type, Level level) {
		super(type, level);
	}

	/**
	 * Creates one that is about to be thrown.
	 *
	 * @param pouch where it comes from, whose enchantments it gets
	 */
	public ObsidianShuriken(Level level, LivingEntity owner, ItemStack stack, @Nullable ItemStack pouch) {
		super(Obsidian.THROWN_SHURIKEN, owner, level, stack.copyWithCount(1), pouch);
		takeGleamFrom(pouch);
	}

	private void takeGleamFrom(@Nullable ItemStack pouch) {
		this.entityData.set(GLEAMS, pouch != null && pouch.hasFoil());
	}

	/** Whether it shimmers, because it was thrown from an enchanted pouch. */
	public boolean gleams() {
		return this.entityData.get(GLEAMS);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(GLEAMS, false);
	}

	@Override
	public void tick() {
		this.start = position();
		boolean flew = !this.spent && !isStuck();
		super.tick();

		if (flew && level() instanceof ServerLevel level) {
			cutBetween(level, this.start, position());
		}

		this.oldSpin = this.spin;

		if (!isStuck()) {
			this.spin += SPIN;
		}
	}

	/** Arrows vanish after a minute. */
	@Override
	protected void tickDespawn() {
	}

	/**
	 * They would pile up in places where nobody comes back to, so they are gone once nobody is near enough to keep the
	 * place loaded: it is saved a last time then, without them. Those around the players are still there after closing
	 * and opening the world.
	 */
	@Override
	public boolean save(ValueOutput output) {
		return level() instanceof ServerLevel level && (!level.getServer().isRunning() || level.getChunkSource().hasChunk(chunkPosition().x(), chunkPosition().z())) && super.save(output);
	}

	/** How far it has turned, in degrees. */
	public float getSpin(float partialTick) {
		return Mth.lerp(partialTick, this.oldSpin, this.spin);
	}

	public boolean isStuck() {
		return isInGround();
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.spent) {
			return;
		}

		// Arrows do more damage the faster they fly, rounded up. A shuriken always counts as fast as an arrow from a
		// fully drawn bow, so it does the same at every distance, and Power adds as much as it does to a bow.
		Vec3 movement = getDeltaMovement();
		setDeltaMovement(movement.normalize().scale(ARROW_SPEED));
		setBaseDamage((DAMAGE - 0.1) / ARROW_SPEED);
		LivingEntity living = hit.getEntity() instanceof LivingEntity target ? target : null;
		int arrows = living == null ? 0 : living.getArrowCount();
		// What pierces also goes through shields, so against the living it only starts after the blow.
		this.striking = living == null;
		super.onHitEntity(hit);
		this.striking = false;

		if (living != null) {
			// None stays stuck in them.
			living.setArrowCount(arrows);
		}

		// It drops at their feet.
		setDeltaMovement(movement.multiply(-0.02, -0.2, -0.02));
		impact();
	}

	@Override
	protected void doPostHurtEffects(LivingEntity target) {
		super.doPostHurtEffects(target);
		this.striking = true;
	}

	/** Arrows vanish into whoever they hit unless they pierce, and a shuriken should stay. */
	@Override
	public byte getPierceLevel() {
		return this.striking ? 1 : super.getPierceLevel();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		if (!this.spent && level() instanceof ServerLevel level) {
			// Before the glass that they may hang on is gone, or they would leave nothing.
			cutBetween(level, this.start, hit.getLocation());
		}

		if (breaksThrough(hit.getBlockPos())) {
			return;
		}

		super.onHitBlock(hit);
		impact();
	}

	/** Breaks this block if it is glass, and gets ready to fly on. */
	private boolean breaksThrough(BlockPos pos) {
		Vec3 movement = getDeltaMovement();

		if (this.spent || !level().getBlockState(pos).is(BREAKS) || movement.length() < GLASS_BREAKING_SPEED) {
			return false;
		}

		if (level() instanceof ServerLevel level) {
			if (!mayChange(level, pos) || !level.destroyBlock(pos, true, this)) {
				return false;
			}

			setDeltaMovement(movement.scale(SPEED_AFTER_GLASS));
			this.needsSync = true;
		}

		// Clients don't know yet whether the glass breaks. They wait right in front of it, because inside of it they would think that it is stuck.
		setPos(position().subtract(movement.normalize().scale(0.05)));
		return true;
	}

	/** Nothing bumps into vines, so it has to look for them on its way. */
	private void cutBetween(ServerLevel level, Vec3 from, Vec3 to) {
		if (!from.closerThan(to, LONGEST_STEP)) {
			return;
		}

		BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
			if (isVine(world, pos) && touches(world, pos, from, to)) {
				cut(world, pos.immutable());
			}

			return null;
		}, world -> null);
	}

	/** Vines are only a thin sheet on one side of their block. */
	private static boolean touches(ServerLevel level, BlockPos pos, Vec3 from, Vec3 to) {
		return level.getBlockState(pos).getShape(level, pos).toAabbs().stream().map(box -> box.move(pos).inflate(HALF_WIDTH))
				.anyMatch(box -> box.contains(from) || box.clip(from, to).isPresent());
	}

	/** Cuts off the vine at this place and all that hangs below it. They drop as if someone had used shears. */
	private void cut(ServerLevel level, BlockPos pos) {
		int length = 1;

		while (length < LONGEST_STRAND && isVine(level, pos.below(length))) {
			length++;
		}

		// Whoever throws one while climbing should not fall.
		if (getOwner() instanceof LivingEntity thrower && thrower.onClimbable() && !thrower.onGround()
				&& thrower.getBoundingBox().intersects(new AABB(pos).expandTowards(0.0, 1 - length, 0.0))) {
			return;
		}

		// From below, because without the upper ones the lower ones disappear and leave nothing.
		for (int i = length - 1; i >= 0; i--) {
			BlockPos part = pos.below(i);
			Block.dropResources(level.getBlockState(part), level, part, null, this, new ItemStack(Items.SHEARS));
			level.destroyBlock(part, false, this);
		}
	}

	/** One that it may cut. */
	private boolean isVine(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).is(CUTS) && mayChange(level, pos);
	}

	private boolean mayChange(ServerLevel level, BlockPos pos) {
		Entity thrower = getOwner();

		// Without the thrower, who may have left the server, nobody knows what it may break.
		if (this.owner != null && thrower == null || !level.getGameRules().get(GameRules.PROJECTILES_CAN_BREAK_BLOCKS)) {
			return false;
		}

		return thrower instanceof Player player ? player.mayBuild() && player.mayInteract(level, pos)
				: thrower == null || level.getGameRules().get(GameRules.MOB_GRIEFING);
	}

	/** Shatters or not, once per throw. */
	private void impact() {
		if (this.spent) {
			return;
		}

		this.spent = true;

		if (!isRemoved() && level() instanceof ServerLevel level && this.random.nextInt(SHATTER_CHANCE) == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OBSIDIAN.defaultBlockState()), getX(), getY(0.5), getZ(), 24, 0.15, 0.15, 0.15, 0.1);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, getSoundSource(), 0.8F, 1.2F + this.random.nextFloat() * 0.3F);
			discard();
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !this.spent && super.canHitEntity(entity);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("spent", this.spent);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.spent = input.getBooleanOr("spent", false);
		takeGleamFrom(getWeaponItem());
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return SoundEvents.TRIDENT_HIT_GROUND;
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Obsidian.SHURIKEN);
	}
}
