package qualityoflife.lightning;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;
import qualityoflife.Foes;

/**
 * Thor's hammer in the air. After the first mob it looks for others by itself, and then it flies back to whoever threw
 * it, through walls if it has to. It is never lost: if it can't fly back, it is just there.
 */
public class ThrownHammer extends AbstractArrow {
	/** The same as a thrown trident. */
	public static final float DAMAGE = 8.0F;
	/** How many mobs one throw can hit. */
	public static final int MOST_HITS = 3;

	/** How far away the next mob can be. */
	private static final double SEEK_REACH = 10.0;
	private static final double SEEK_SPEED = 1.6;
	/** It gives up on someone who runs or teleports away. */
	private static final int MOST_SEEK_TICKS = 30;
	/** It turns around this far away from its owner, or after this time. */
	private static final double REACH = 32.0;
	private static final int MOST_FLIGHT_TICKS = 100;
	/** For how long it sticks in a block before it comes back. */
	private static final int STUCK_TICKS = 4;

	private static final double RETURN_SPEED = 1.2;
	private static final double MOST_RETURN_SPEED = 3.0;
	private static final double CATCH_REACH = 0.6;
	/** From this far away it comes back as fast as it can, in blocks. */
	private static final double FULL_PACE = 32.0;
	/** Something is wrong if it takes longer than that to get back. */
	private static final int MOST_HOME_TICKS = 200;
	/** How far its handle swings up and down in the air, in degrees, and how fast, in radians per tick. */
	public static final float MOST_WOBBLE = 20.0F;
	private static final float WOBBLE_SPEED = 0.8F;
	/** Its owner did not walk that far, and it could be somewhere that is not loaded any more. */
	private static final double TOO_FAR = 64.0;

	private static final EntityDataAccessor<ItemStack> HAMMER = SynchedEntityData.defineId(ThrownHammer.class, EntityDataSerializers.ITEM_STACK);
	/** The id of the mob it flies to, or 0. */
	private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(ThrownHammer.class, EntityDataSerializers.INT);
	/** How fast it comes back, compared to other times. From close by it is slower, or nobody would see it. */
	private static final EntityDataAccessor<Float> PACE = SynchedEntityData.defineId(ThrownHammer.class, EntityDataSerializers.FLOAT);

	/** All hammers on the server that did not get back yet. */
	private static final Set<ThrownHammer> IN_FLIGHT = new ReferenceOpenHashSet<>();

	/** Where in the inventory it came from. */
	private int slot;
	private final List<Entity> struck = new ArrayList<>();
	/** What kind of mob it was thrown at. Others of that kind are worth hitting too, even if they are harmless. */
	private @Nullable EntityType<?> prey;
	private int flightTicks;
	private int seekTicks;
	private int returnTicks;
	/** Whether it flies right into the hand of its owner in this tick. */
	private boolean arrives;
	/** How long its way back took so far, even where the world does not move. */
	private int homeTicks;
	/** For how many ticks it was in the air. */
	private int airTicks;
	/** Where its head points. */
	private Vec3 heading = Vec3.ZERO;
	private Vec3 oldHeading = Vec3.ZERO;

	public ThrownHammer(EntityType<? extends ThrownHammer> type, Level level) {
		super(type, level);
	}

	/** Creates one that is about to be thrown out of that slot. */
	public ThrownHammer(Level level, LivingEntity owner, ItemStack hammer, int slot) {
		super(Lightning.THROWN_HAMMER, owner, level, hammer, null);
		this.entityData.set(HAMMER, getPickupItemStackOrigin().copy());
		this.slot = slot;
	}

	static void initialize() {
		ServerTickEvents.END_SERVER_TICK.register(server -> List.copyOf(IN_FLIGHT).forEach(hammer -> hammer.checkOwner(server)));
		// Before they are saved, so that the hammer is in their inventory when they come back.
		ServerPlayerEvents.LEAVE.register(player -> List.copyOf(IN_FLIGHT).stream()
				.filter(hammer -> !hammer.isRemoved() && hammer.findOwner(player.level().getServer()) == player)
				.forEach(hammer -> hammer.giveTo(player)));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> List.copyOf(IN_FLIGHT).forEach(hammer -> {
			ServerPlayer owner = hammer.findOwner(server);

			if (owner != null && !hammer.isRemoved()) {
				hammer.giveTo(owner);
			}
		}));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> IN_FLIGHT.clear());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(HAMMER, ItemStack.EMPTY);
		data.define(TARGET, 0);
		data.define(PACE, 1.0F);
	}

	/** The hammer as an item, also known to clients. */
	public ItemStack getHammer() {
		return this.entityData.get(HAMMER);
	}

	/**
	 * Where its head points: always where it flies to, on its way back too. Arrows only know their rotation, and turn
	 * around too slowly for that.
	 */
	public Vec3 getHeading(float partialTick) {
		Vec3 between = this.oldHeading.lerp(this.heading, partialTick);
		// Halfway through turning right around there is no direction, and before the first tick neither.
		return between.lengthSqr() < 1.0E-4 ? getDeltaMovement() : between;
	}

	/** It tumbles a little, but its head stays in front. In degrees. */
	public float getWobble(float partialTick) {
		return isReturning() || !isInGround() ? (float) Math.sin((this.airTicks + partialTick) * WOBBLE_SPEED) * MOST_WOBBLE : 0.0F;
	}

	/** Nothing stops it any more on its way back. */
	public boolean isReturning() {
		return isNoPhysics();
	}

	private @Nullable Entity getTarget() {
		int id = this.entityData.get(TARGET);
		return id == 0 ? null : level().getEntity(id);
	}

	private void setTarget(@Nullable Entity target) {
		this.entityData.set(TARGET, target == null ? 0 : target.getId());
		this.seekTicks = 0;
	}

	@Override
	public void tick() {
		if (level() instanceof ServerLevel level) {
			IN_FLIGHT.add(this);
			decide(level);
			lookLikeIt();
		}

		if (!isRemoved()) {
			steer();
		}

		if (isRemoved()) {
			return;
		}

		super.tick();
		boolean isNew = this.heading == Vec3.ZERO;
		this.oldHeading = this.heading;

		if (isReturning() || !isInGround()) {
			this.airTicks++;

			if (getDeltaMovement().lengthSqr() > 1.0E-4) {
				this.heading = getDeltaMovement().normalize();
			}

			if (isNew) {
				this.oldHeading = this.heading;
			}

			if (level().isClientSide() && ChargedWeapons.chargeOf(getHammer()) != null) {
				level().addParticle(ParticleTypes.ELECTRIC_SPARK, getRandomX(1.0), getRandomY(), getRandomZ(1.0), 0.0, 0.0, 0.0);
			}
		}
	}

	/** Something may have damaged it in the air, and if that broke it, everyone should see it. */
	private void lookLikeIt() {
		ItemStack hammer = getPickupItemStackOrigin();

		if (hammer.getDamageValue() != getHammer().getDamageValue()) {
			this.entityData.set(HAMMER, hammer.copy());
		}
	}

	private void decide(ServerLevel level) {
		Entity owner = getOwner();

		if (isReturning()) {
			if (!(owner instanceof ServerPlayer)) {
				ServerPlayer player = findOwner(level.getServer());

				if (player != null) {
					giveTo(player);
				} else {
					discard();
					drop(level, position(), getPickupItemStackOrigin());
				}
			}
		} else if (this.entityData.get(TARGET) != 0) {
			Entity target = getTarget();

			if (target == null || !target.isAlive()) {
				if (!seekNext(level)) {
					goBack();
				}
			} else if (target.getBoundingBox().inflate(0.3).contains(position())) {
				// Those who stand close together: from inside of one it would never run into it.
				onHitEntity(new EntityHitResult(target, position()));
				this.needsSync = true;
			} else if (++this.seekTicks > MOST_SEEK_TICKS) {
				goBack();
			}
		} else if (this.inGroundTime >= STUCK_TICKS || ++this.flightTicks > MOST_FLIGHT_TICKS
				|| owner == null || distanceToSqr(owner) > REACH * REACH) {
			goBack();
		}
	}

	private void steer() {
		Entity target = getTarget();

		if (isReturning()) {
			Entity owner = getOwner();

			if (owner == null) {
				return;
			}

			Vec3 way = owner.getEyePosition().subtract(0.0, 0.4, 0.0).subtract(position());
			float pace = this.entityData.get(PACE);
			double speed = Math.min(RETURN_SPEED + this.returnTicks * 0.06, MOST_RETURN_SPEED) * Math.min(pace + this.returnTicks * 0.01, 1.0);

			if ((this.arrives || way.length() <= CATCH_REACH) && owner instanceof ServerPlayer player) {
				giveTo(player);
				// While it was away the first pause was of no use.
				ThorsHammerItem.rest(player, ThorsHammerItem.THROW_COOLDOWN);
				level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.3F, 1.0F);
				return;
			}

			// Clients see everything a little later. It is only caught one tick after it got here, or it would vanish on its way.
			this.arrives = way.length() <= speed;
			// It turns around in a curve, but in the end it flies straight to its owner, however fast they move.
			double turn = Math.min(0.25 + this.returnTicks * 0.08, 1.0);
			setDeltaMovement(this.arrives ? way : getDeltaMovement().lerp(way.normalize().scale(speed), turn));
			this.returnTicks++;

			if (pace < 1.0F && level() instanceof ServerLevel level) {
				// Its owner has been waiting for it, and should see it from far away. There is no lightning in a broken one.
				level.sendParticles(BrokenItems.isBroken(getHammer()) ? ParticleTypes.WHITE_SMOKE : ParticleTypes.ELECTRIC_SPARK,
						getX(), getY(), getZ(), 4, 0.15, 0.15, 0.15, 0.05);
			}
		} else if (target != null && !isInGround()) {
			setDeltaMovement(target.getBoundingBox().getCenter().subtract(position()).normalize().scale(SEEK_SPEED));
		}
	}

	private void goBack() {
		setTarget(null);
		setNoPhysics(true);
		this.needsSync = true;
		playSound(SoundEvents.TRIDENT_RETURN, 1.0F, 0.9F);
	}

	/** Lets it fly to its owner from there. Returns whether that works. */
	boolean comeFrom(ServerPlayer owner, Vec3 start) {
		Vec3 way = owner.getEyePosition().subtract(start);
		float pace = (float) Mth.clamp(way.length() / FULL_PACE, 0.2, 1.0);
		this.entityData.set(PACE, pace);
		setPos(start);
		setDeltaMovement(way.normalize().scale(RETURN_SPEED * pace));
		goBack();

		if (!owner.level().addFreshEntity(this)) {
			return false;
		}

		IN_FLIGHT.add(this);
		return true;
	}

	/** Flies on to the next mob. Returns whether there is one. */
	private boolean seekNext(ServerLevel level) {
		LivingEntity next = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SEEK_REACH), this::isWorthHitting).stream()
				.min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
		setTarget(next);
		return next != null;
	}

	private boolean isWorthHitting(LivingEntity entity) {
		// Those who teleport away from it or throw it back are not worth the way.
		return !this.struck.contains(entity) && entity.isAlive() && entity.canBeHitByProjectile() && !entity.is(EntityTypes.ENDERMAN)
				&& entity.deflection(this) == ProjectileDeflection.NONE && distanceToSqr(entity) <= SEEK_REACH * SEEK_REACH
				&& Foes.isWorthSeeking(getOwner(), entity, this.prey) && canReach(entity);
	}

	private boolean canReach(Entity entity) {
		return level().clip(new ClipContext(position(), entity.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
				.getType() == HitResult.Type.MISS;
	}

	/** One after the other, never two at once. */
	@Override
	protected List<EntityHitResult> findHitEntities(Vec3 from, Vec3 to) {
		EntityHitResult hit = findHitEntity(from, to);
		return hit == null ? List.of() : List.of(hit);
	}

	/** On its way to a mob it does not hit anyone else. */
	@Override
	protected boolean canHitEntity(Entity entity) {
		int target = this.entityData.get(TARGET);
		return entity != getOwner() && !this.struck.contains(entity) && (target == 0 || entity.getId() == target) && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}

		Entity entity = hit.getEntity();
		Entity owner = getOwner();

		if (this.struck.isEmpty()) {
			this.prey = entity.getType();
		}

		this.struck.add(entity);

		if (owner instanceof LivingEntity thrower) {
			thrower.setLastHurtMob(entity);
		}

		entity.hurtServer(level, damageSources().source(Lightning.HAMMER_DAMAGE, this, owner == null ? this : owner), DAMAGE);
		playSound(SoundEvents.TRIDENT_HIT, 1.0F, 0.8F);
		playSound(SoundEvents.MACE_SMASH_AIR, 0.6F, 1.2F);

		if (this.struck.size() >= MOST_HITS || !seekNext(level)) {
			goBack();
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);

		if (!level().isClientSide()) {
			setTarget(null);
		}
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return SoundEvents.MACE_SMASH_GROUND;
	}

	/** Called after each tick, because it does not get any itself where nobody is around. */
	private void checkOwner(MinecraftServer server) {
		if (isRemoved()) {
			IN_FLIGHT.remove(this);
			return;
		}

		ServerPlayer owner = findOwner(server);

		if (isReturning()) {
			this.homeTicks++;
		}

		if (owner != null && (this.homeTicks > MOST_HOME_TICKS || !owner.isAlive() || owner.level() != level() || distanceToSqr(owner) > TOO_FAR * TOO_FAR)) {
			giveTo(owner);
		}
	}

	private @Nullable ServerPlayer findOwner(MinecraftServer server) {
		return this.owner == null ? null : server.getPlayerList().getPlayer(this.owner.getUUID());
	}

	/** Puts it back into the slot that it came from, or anywhere else if there is something that can't make room for it. */
	void giveTo(ServerPlayer player) {
		ItemStack hammer = getPickupItemStackOrigin().copy();
		discard();
		IN_FLIGHT.remove(this);

		// Someone who died gets it later. Someone who sees the end of the game is only gone for a while.
		if (player.isDeadOrDying() && !player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
			if (ReturningHammers.canKeep(player)) {
				ReturningHammers.keep(player, hammer, this.slot);
			} else {
				drop(player.level(), player.position(), hammer);
			}

			return;
		}

		Inventory inventory = player.getInventory();
		ItemStack inSlot = inventory.getItem(this.slot);
		int free = inventory.getFreeSlot();

		if (inSlot.isEmpty()) {
			inventory.setItem(this.slot, hammer);
		} else if (this.slot != Inventory.SLOT_OFFHAND && BrokenItems.isBroken(inSlot)) {
			// A chestplate that broke and came off in the meantime is of no use in the hand.
			inventory.setItem(this.slot, hammer);

			if (free >= 0) {
				inventory.setItem(free, inSlot);
			} else {
				drop(player.level(), player.position(), inSlot);
			}
		} else if (free < 0) {
			drop(player.level(), player.position(), hammer);
		} else if (this.slot != Inventory.SLOT_OFFHAND && inSlot.isStackable() && inSlot != player.getUseItem()) {
			// What the mobs dropped goes into the first empty slot, and that often is the one of the hammer.
			inventory.setItem(free, inSlot);
			inventory.setItem(this.slot, hammer);
		} else {
			inventory.setItem(free, hammer);
		}
	}

	private static void drop(ServerLevel level, Vec3 pos, ItemStack stack) {
		ItemEntity item = new ItemEntity(level, pos.x, pos.y, pos.z, stack);
		item.setDefaultPickUpDelay();
		item.setUnlimitedLifetime();
		level.addFreshEntity(item);
	}

	/** Someone who clears away all entities with a command does not mean this one. */
	@Override
	public void kill(ServerLevel level) {
		if (!isRemoved() && findOwner(level.getServer()) instanceof ServerPlayer owner) {
			giveTo(owner);
		} else {
			super.kill(level);
		}
	}

	@Override
	protected void onBelowWorld() {
		if (level() instanceof ServerLevel level && findOwner(level.getServer()) instanceof ServerPlayer owner) {
			giveTo(owner);
		} else {
			super.onBelowWorld();
		}
	}

	/** It would come out somewhere else without its owner. */
	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	/** Its owner does not have to touch it, and nobody else can take it. */
	@Override
	public void playerTouch(Player player) {
	}

	/** Arrows vanish after a minute. */
	@Override
	protected void tickDespawn() {
	}

	/** As fast in water as a trident. */
	@Override
	protected float getWaterInertia() {
		return 0.99F;
	}

	@Override
	public ItemStack getWeaponItem() {
		return getPickupItemStackOrigin();
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Lightning.THORS_HAMMER);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("slot", this.slot);
	}

	/** Armor slots and the like are no place for a hammer. */
	static int validSlot(int slot) {
		return slot == Inventory.SLOT_OFFHAND ? slot : Mth.clamp(slot, 0, Inventory.INVENTORY_SIZE - 1);
	}

	/** One that was saved in the air has forgotten whom it hit, so it only flies back. */
	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.slot = validSlot(input.getIntOr("slot", 0));
		this.entityData.set(HAMMER, getPickupItemStackOrigin().copy());
		setNoPhysics(true);
	}
}
