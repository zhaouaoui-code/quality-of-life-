package qualityoflife.shroom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;
import qualityoflife.QualityOfLife;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.mushroom.MushroomType;

/**
 * The boss that a spore heart brings to life: a giant mushroom that shoots spores of all kinds, smashes whoever comes too close,
 * and digs his way to whoever hides. He is harder than an iron golem, and not as hard as a wither.
 */
public class Shroomlord extends Monster {
	/** What he can't be kept from by. He tears it down without leaving anything behind. */
	public static final TagKey<Block> BREAKS = TagKey.create(Registries.BLOCK, QualityOfLife.id("shroomlord_breaks"));

	public static final double HEALTH = 180.0;
	/** Like those of an iron golem, his fists do not always hit equally hard, but never harder than the 8 of a wither's skull. He has to be beatable in iron armor. */
	public static final double DAMAGE = 7.0;
	/** So much more or less it can be. */
	public static final double DAMAGE_SPREAD = 1.0;
	/** And they throw his victim up into the air. An iron golem does that with 0.4. */
	public static final double TOSS = 0.25;
	/** What every hit does to somebody on the ground. */
	private static final double LIFT = 0.4;
	private static final Identifier SWING = QualityOfLife.id("shroomlord_swing");
	/** In blocks. */
	private static final double SIGHT = 40.0;
	private static final double SPORE_RANGE = 24.0;
	/** How far his fists reach, from his edge. */
	private static final double FIST_REACH = 1.3;
	/** When they come down, whoever only took a small step back is still hit. */
	private static final double FIST_MARGIN = 0.4;

	/** In ticks, from the start of an attack to the next one of its kind. */
	public static final int SPORE_PAUSE = 120;
	public static final int ANGRY_SPORE_PAUSE = 90;
	public static final int SMASH_PAUSE = 60;
	/** How many spores he shoots at once. */
	public static final int SPORES = 3;
	public static final int ANGRY_SPORES = 5;
	/** In degrees, between one spore and the next. */
	private static final float SPREAD = 7.0F;
	private static final double ANGRY_SPEED = 1.2;

	/** Ticks after which his fists are on the ground. Whoever sees them go up has enough time to step back. */
	public static final int HIT_TICK = 12;
	/** For so many ticks only the ground moves, before he comes out again. */
	public static final int BULGE_TICKS = 5;
	/** Ticks of growing until he roars. */
	private static final int ROAR_TICK = 46;
	/** Ticks of coming out after which he can be hurt again. */
	private static final int OUT_TICK = 10;
	/** Ticks from his death until nothing is left of him. */
	public static final int DEATH_TICKS = 40;

	/** After so many ticks without getting to or seeing his target he digs. */
	public static final int PATIENCE = 100;
	/** And then so many until he tries again if there was no place to come out. */
	private static final int DIG_PAUSE = 40;
	/** In blocks, how far from his target he comes out. */
	private static final int MIN_DIG = 3;
	private static final int MAX_DIG = 6;
	private static final int DIG_CLIMB = 4;
	/** As long as he can't see them from there either, it's only worth it from further away than this. */
	private static final double WORTH_DIGGING = 9.0;

	/** In ticks: no mushlings come in the first seconds of a fight, and then about every 30 to 35 seconds, but only if there is room. */
	public static final int FIRST_CALL = 240;
	public static final int MIN_CALL_PAUSE = 600;
	public static final int MAX_CALL_PAUSE = 700;
	private static final int NO_ROOM_PAUSE = 60;
	/** Ticks after which his arms are up, and they begin to grow. */
	public static final int CALL_TICK = 12;
	public static final int MIN_MUSHLINGS = 3;
	public static final int MAX_MUSHLINGS = 4;
	/** In blocks, how far away from him they grow. */
	public static final double MIN_CALL = 2.0;
	public static final double MAX_CALL = 4.0;

	/** Once, when only so much of his health is left, green spores burst out of him. They hurt everyone around him, and make them dizzy. */
	public static final float BURST_HEALTH = 0.25F;
	/** Before that he stands still, and after so many ticks begins to swell. */
	public static final int SWELL_TICK = 18;
	/** Two seconds after he stopped. Whoever is close to him has time to get away. */
	public static final int BURST_TICK = 40;
	/** For so many ticks they spread, until they are so many blocks away. */
	public static final int SPREADING_TICKS = 8;
	public static final double BURST_REACH = 8.0;
	/** Right beside him, and where the last of them get to. */
	public static final float MOST_BURST_DAMAGE = 6.0F;
	public static final float LEAST_BURST_DAMAGE = 2.0F;
	/** Ten seconds, but the game takes most of that to begin and to end. */
	public static final int NAUSEA = 200;
	private static final int GREEN = 0x7CC83A;
	private static final int DARK_GREEN = 0x4C9A2E;

	/** Two minutes of air, in ticks. */
	private static final int AIR = 2400;
	/** Who is told that he was summoned, in blocks. */
	private static final double WITNESSES = 50.0;

	private static final EntityDataAccessor<Integer> SPORE_KIND = SynchedEntityData.defineId(Shroomlord.class, EntityDataSerializers.INT);
	/** What he does, and at which of its ticks he was when that was sent, in the bits above. */
	private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(Shroomlord.class, EntityDataSerializers.INT);
	private static final int ACT_BITS = 4;

	/** What he does for a while, and doesn't walk meanwhile. */
	public enum Act {
		NONE(0),
		/** Grows out of the ground for the first time. */
		AWAKENING(60),
		/** Swells before he shoots. */
		CHARGING(12),
		SHOOTING(10),
		SMASHING(24),
		SINKING(15),
		/** Comes out of the ground near his target. */
		RISING(20),
		/** Raises his arms and roars, and mushlings grow out of the ground. */
		CALLING(40),
		/** Stands still, swells, and throws green spores in all directions. */
		BURSTING(60);

		/** How long it takes. */
		public final int ticks;

		Act(int ticks) {
			this.ticks = ticks;
		}

		private boolean isAttack() {
			return this == CHARGING || this == SHOOTING || this == SMASHING || this == CALLING || this == BURSTING;
		}
	}

	private final ServerBossEvent bossBar = new ServerBossEvent(Mth.createInsecureUUID(this.random), getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
	private int actTicks;
	/** When the next attack of each kind may start, in his own ticks. */
	private int nextSpores;
	private int nextSmash;
	/** Ticks of fighting until he may call mushlings again, and the last ones that he called. */
	private int callPause = FIRST_CALL;
	private List<UUID> mushlings = List.of();
	/** Whether the green spores are out already, and the ids of those they have reached. */
	private boolean burst;
	private final Set<Integer> reached = new HashSet<>();
	/** For how long he has neither seen his target nor got closer to it. */
	private int stuckTicks;
	private double closest = Double.MAX_VALUE;
	/** Where he is going to come out of the ground. */
	private @Nullable BlockPos exit;
	/** Who killed him, and for how long players still get the credit. Nothing falls out of him before he has fallen apart. */
	private @Nullable DamageSource death;
	private int deathMemory;
	/** What he let grow around people. */
	private final GrownStems grownStems = new GrownStems();
	/** For clients, from 0 to 1. */
	private float anger;
	private float oldAnger;

	public Shroomlord(EntityType<? extends Shroomlord> type, Level level) {
		super(type, level);
		this.xpReward = 50;
		setPathfindingMalus(PathType.LAVA, 8.0F);
		setPathfindingMalus(PathType.FIRE, 0.0F);
		setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 0.0F);
		setPathfindingMalus(PathType.WATER, 4.0F);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, HEALTH)
				.add(Attributes.ARMOR, 4.0)
				.add(Attributes.ATTACK_DAMAGE, DAMAGE)
				.add(Attributes.ATTACK_KNOCKBACK, 1.5)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
				.add(Attributes.MOVEMENT_SPEED, 0.25)
				.add(Attributes.STEP_HEIGHT, 1.1)
				.add(Attributes.FOLLOW_RANGE, SIGHT);
	}

	/**
	 * Grows out of the ground here, where the stem below a spore heart was. The blocks are gone already.
	 *
	 * @return whether he came
	 */
	public static boolean awaken(ServerLevel level, BlockPos feet, float yaw, @Nullable Player summoner) {
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return false;
		}

		Shroomlord lord = Shrooms.SHROOMLORD.create(level, EntitySpawnReason.TRIGGERED);

		if (lord == null) {
			return false;
		}

		lord.snapTo(Vec3.atBottomCenterOf(feet), yaw, 0.0F);
		lord.yBodyRot = yaw;
		lord.yHeadRot = yaw;

		if (!lord.hasRoom(level)) {
			return false;
		}

		lord.start(Act.AWAKENING);

		if (!level.addFreshEntity(lord)) {
			return false;
		}

		for (ServerPlayer witness : level.getEntitiesOfClass(ServerPlayer.class, lord.getBoundingBox().inflate(WITNESSES))) {
			CriteriaTriggers.SUMMONED_ENTITY.trigger(witness, lord);
		}

		if (summoner instanceof ServerPlayer player && player.distanceToSqr(lord) > WITNESSES * WITNESSES) {
			CriteriaTriggers.SUMMONED_ENTITY.trigger(player, lord);
		}

		return true;
	}

	/** Things that he can tear down don't count, as long as he may do that. */
	private boolean hasRoom(ServerLevel level) {
		// He steps over a carpet that lies next to his feet.
		AABB body = getBoundingBox().deflate(1.0E-4);
		body = body.setMinY(body.minY + 0.1);
		boolean mayBreak = level.getGameRules().get(GameRules.MOB_GRIEFING);
		return level.noCollision(this, body) || mayBreak && BlockPos.betweenClosedStream(body)
				.allMatch(pos -> level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() || level.getBlockState(pos).is(BREAKS));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new BusyGoal());
		this.goalSelector.addGoal(1, new FloatGoal(this));
		this.goalSelector.addGoal(2, new FightGoal());
		this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 16.0F));
		this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new HuntGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(SPORE_KIND, MushroomType.RED.ordinal());
		data.define(ACT, 0);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);

		if (ACT.equals(accessor) && level().isClientSide()) {
			this.actTicks = this.entityData.get(ACT) >> ACT_BITS;
		}
	}

	/** He is made of all four kinds, and so are the spores that fall off him: 0, 1, 2, 3 and so on are one after the other. */
	private static DustParticleOptions dust(int number, float size) {
		return new DustParticleOptions(ShroomlordSpore.glow(MushroomType.values()[number % MushroomType.values().length]), size);
	}

	/** The kind of spores that he shoots next, or shot last. */
	public MushroomType getSporeKind() {
		return ShroomlordSpore.kind(this.entityData.get(SPORE_KIND));
	}

	public Act getAct() {
		return Act.values()[this.entityData.get(ACT) & (1 << ACT_BITS) - 1];
	}

	/** For how many ticks he has been doing that. */
	public float getActTime(float partialTick) {
		return this.actTicks + partialTick;
	}

	/** For clients: from 0 to 1, how angry he looks. */
	public float getAnger(float partialTick) {
		return Mth.lerp(partialTick, this.oldAnger, this.anger);
	}

	public boolean isAngry() {
		return getHealth() < getMaxHealth() / 2.0F;
	}

	public void start(Act act) {
		start(act, 0);
	}

	private void start(Act act, int ticks) {
		this.actTicks = ticks;
		setAct(act, ticks);
		getNavigation().stop();

		switch (act) {
			case AWAKENING -> {
				if (ticks == 0) {
					playSound(Shrooms.SHROOMLORD_AWAKEN, 3.0F, 1.0F);
				}
			}
			case CHARGING -> playSound(Shrooms.SHROOMLORD_CHARGE, 2.5F, isAngry() ? 1.2F : 1.0F);
			case SINKING, RISING -> playSound(Shrooms.SHROOMLORD_BURROW, 2.0F, act == Act.SINKING ? 0.9F : 1.1F);
			case CALLING -> playSound(Shrooms.SHROOMLORD_CHARGE, 2.5F, 0.7F);
			case SMASHING -> playSound(Shrooms.SHROOMLORD_AMBIENT, 2.0F, 1.4F);
			case BURSTING -> playSound(Shrooms.SHROOMLORD_AMBIENT, 3.0F, 0.6F);
			default -> { }
		}
	}

	private void setAct(Act act, int ticks) {
		this.entityData.set(ACT, act.ordinal() | ticks << ACT_BITS);
	}

	/** Swells, and shoots these when he is full of them. */
	public void charge(MushroomType kind) {
		this.nextSpores = this.tickCount + (isAngry() ? ANGRY_SPORE_PAUSE : SPORE_PAUSE);
		this.entityData.set(SPORE_KIND, kind.ordinal());
		start(Act.CHARGING);
	}

	/** The color of what he is full of. */
	public int getGlow() {
		return getAct() == Act.BURSTING ? GREEN : ShroomlordSpore.glow(getSporeKind());
	}

	/** Any kind but the last one. */
	public MushroomType pickSpores() {
		return pickAnother(getSporeKind());
	}

	private MushroomType pickAnother(MushroomType last) {
		MushroomType[] kinds = MushroomType.values();
		return kinds[(last.ordinal() + 1 + this.random.nextInt(kinds.length - 1)) % kinds.length];
	}

	/** Whether he is in the ground, or grows out of it, so that nothing can hurt him. */
	private boolean isOutOfReach() {
		Act act = getAct();
		return act == Act.AWAKENING || act == Act.SINKING || act == Act.RISING && this.actTicks < OUT_TICK;
	}

	@Override
	public void tick() {
		super.tick();

		if (level() instanceof ServerLevel level) {
			if (isAlive()) {
				act(level);
				this.grownStems.tick(level);
				this.callPause = getTarget() == null ? Math.max(this.callPause, FIRST_CALL) : this.callPause - 1;
			} else {
				this.grownStems.takeAll(level);
			}

			float health = getHealth() / getMaxHealth();
			this.bossBar.setProgress(getAct() == Act.AWAKENING ? health * Math.min(1.0F, (float) this.actTicks / Act.AWAKENING.ticks) : health);
		} else {
			this.actTicks++;
			this.oldAnger = this.anger;
			this.anger = Mth.clamp(this.anger + (isAngry() ? 0.05F : -0.05F), 0.0F, 1.0F);

			if (isAlive()) {
				letSporesRise();
			}
		}
	}

	private void act(ServerLevel level) {
		if (this.horizontalCollision && getAct() == Act.NONE) {
			tearDown(level);
		}

		burstIfWeak();
		Act act = getAct();

		if (act == Act.NONE) {
			return;
		}

		if (act.isAttack() && ShockEffect.isShocked(this)) {
			start(Act.NONE);
			return;
		}

		this.actTicks++;

		if (act == Act.AWAKENING && this.actTicks == ROAR_TICK) {
			roar(level);
		} else if (act == Act.SMASHING && this.actTicks == HIT_TICK) {
			smash(level);
		} else if (act == Act.CALLING && this.actTicks == CALL_TICK) {
			letMushlingsGrow(level);
		} else if (act == Act.BURSTING && this.actTicks == SWELL_TICK) {
			playSound(Shrooms.SHROOMLORD_CHARGE, 3.0F, 0.5F);
		} else if (act == Act.BURSTING && this.actTicks >= BURST_TICK && this.actTicks < BURST_TICK + SPREADING_TICKS) {
			spreadGreenSpores(level, this.actTicks - BURST_TICK);
		}

		if (this.actTicks < act.ticks) {
			return;
		}

		switch (act) {
			case CHARGING -> {
				shoot(level);
				start(Act.SHOOTING);
			}
			case SINKING -> {
				comeOut(level);
				start(Act.RISING);
			}
			case AWAKENING -> {
				// Time to step back.
				this.nextSpores = this.tickCount + 20;
				start(Act.NONE);
			}
			default -> start(Act.NONE);
		}

		burstIfWeak();
	}

	/** Whatever he wanted to do next has to wait. */
	private void burstIfWeak() {
		if (!this.burst && getAct() == Act.NONE && getHealth() <= BURST_HEALTH * getMaxHealth() && !ShockEffect.isShocked(this)) {
			start(Act.BURSTING);
		}
	}

	/** A ring of them that gets bigger, as high as he is close to him, and lower further away. It hurts whoever it reaches, but only once, and makes them dizzy. */
	private void spreadGreenSpores(ServerLevel level, int tick) {
		if (tick == 0) {
			this.burst = true;
			this.reached.clear();
			playSound(Shrooms.SHROOMLORD_ROAR, 4.0F, 1.2F);
			playSound(Shrooms.SPORE_BURST, 3.0F, 0.5F);
			level.sendParticles(new DustParticleOptions(GREEN, 2.6F), getX(), getY() + 2.4, getZ(), 70, 1.1, 0.9, 1.1, 0.0);
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 2.4, getZ(), 40, 0.9, 0.8, 0.9, 0.2);
		}

		double width = getBbWidth() / 2.0;
		double reach = Mth.lerp((tick + 1.0) / SPREADING_TICKS, width, BURST_REACH);
		int points = 14 + 5 * tick;
		double turn = this.random.nextDouble();

		for (int i = 0; i < points; i++) {
			double angle = Math.TAU * (i + turn) / points;
			double height = 0.3 + (3.0 - 1.6 * reach / BURST_REACH) * this.random.nextDouble();
			level.sendParticles(new DustParticleOptions(i % 3 == 0 ? DARK_GREEN : GREEN, 2.4F), getX() + reach * Math.cos(angle), getY() + height, getZ() + reach * Math.sin(angle), 3, 0.35, 0.35, 0.35, 0.0);
		}

		if (tick == SPREADING_TICKS - 1) {
			// Some of them float down for a while.
			level.sendParticles(ParticleTypes.FALLING_SPORE_BLOSSOM, getX(), getY() + 2.6, getZ(), 90, 3.2, 0.7, 3.2, 0.0);
		}

		Vec3 middle = getBoundingBox().getCenter();

		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(BURST_REACH), victim -> isReached(victim, reach) && isOpen(middle, victim.getEyePosition()))) {
			this.reached.add(victim.getId());
			float far = (float) Mth.clamp((victim.position().subtract(position()).horizontalDistance() - width) / (BURST_REACH - width), 0.0, 1.0);
			victim.addEffect(new MobEffectInstance(MobEffects.NAUSEA, NAUSEA), this);
			victim.hurtServer(level, level.damageSources().source(Shrooms.GREEN_SPORES_DAMAGE, this), Mth.lerp(far, MOST_BURST_DAMAGE, LEAST_BURST_DAMAGE));
		}
	}

	/** Whether they have just got to somebody they work on. */
	private boolean isReached(LivingEntity victim, double reach) {
		return victim.isAlive() && Foes.isFoe(this, victim) && !(victim instanceof Player player && player.isCreative())
				&& victim.position().subtract(position()).horizontalDistance() <= reach && !this.reached.contains(victim.getId());
	}

	/** The whole cap throws out spores. They do nothing to anybody. */
	private void roar(ServerLevel level) {
		playSound(Shrooms.SHROOMLORD_ROAR, 4.0F, 1.0F);

		for (int i = 0; i < 4; i++) {
			level.sendParticles(dust(i, 2.2F), getX(), getY() + 3.2, getZ(), 35, 1.6, 0.7, 1.6, 0.0);
		}

		level.sendParticles(ParticleTypes.POOF, getX(), getY() + 3.0, getZ(), 40, 1.0, 0.4, 1.0, 0.25);
		int points = 40;

		for (int i = 0; i < points; i++) {
			double angle = Math.TAU * i / points;
			level.sendParticles(dust(i, 2.2F), getX() + 2.8 * Math.cos(angle), getY() + 2.4, getZ() + 2.8 * Math.sin(angle), 2, 0.2, 0.2, 0.2, 0.0);
		}
	}

	private boolean isInReach(LivingEntity target, double margin) {
		return getBoundingBox().inflate(FIST_REACH + margin, 0.5, FIST_REACH + margin).intersects(target.getBoundingBox());
	}

	private void smash(ServerLevel level) {
		Vec3 spot = position().add(Vec3.directionFromRotation(0.0F, this.yBodyRot).scale(1.9));
		playSound(Shrooms.SHROOMLORD_SMASH, 1.6F, 0.9F + 0.2F * this.random.nextFloat());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, getGround()), spot.x, spot.y + 0.1, spot.z, 45, 0.9, 0.1, 0.9, 0.2);
		level.sendParticles(ParticleTypes.POOF, spot.x, spot.y + 0.2, spot.z, 12, 0.9, 0.1, 0.9, 0.04);
		LivingEntity target = getTarget();

		if (target != null && target.isAlive() && isInReach(target, FIST_MARGIN) && hasLineOfSight(target)) {
			double more = Mth.lerp(this.random.nextDouble(), -DAMAGE_SPREAD, DAMAGE_SPREAD);
			getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(new AttributeModifier(SWING, more, AttributeModifier.Operation.ADD_VALUE));

			// Not if a shield was in the way.
			if (doHurtTarget(level, target)) {
				toss(target);
			}
		}
	}

	private void toss(LivingEntity victim) {
		double strength = 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);

		if (strength <= 0.0) {
			return;
		}

		// Shortly after another hit, even of poison, the game neither lifts the victim nor tells its client.
		Vec3 movement = victim.getDeltaMovement();
		double up = victim.onGround() ? Math.max(movement.y, LIFT * strength) : movement.y;
		victim.setDeltaMovement(movement.x, up + TOSS * strength, movement.z);
		victim.needsSync = true;
		victim.syncVelocity = true;
	}

	/** Where the spores come from. */
	private Vec3 getMouth() {
		Vec3 eyes = getEyePosition();
		Vec3 mouth = eyes.add(Vec3.directionFromRotation(0.0F, this.yHeadRot).scale(1.2));
		return level().clip(new ClipContext(eyes, mouth, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS ? mouth : eyes;
	}

	/** The first one flies straight at his target, and the others left and right of it. */
	private void shoot(ServerLevel level) {
		playSound(Shrooms.SHROOMLORD_SHOOT, 2.5F, 0.9F + 0.2F * this.random.nextFloat());
		Vec3 mouth = getMouth();
		MushroomType kind = getSporeKind();
		LivingEntity target = getTarget();
		Vec3 way = target == null ? Vec3.directionFromRotation(0.0F, this.yHeadRot).scale(8.0) : target.getBoundingBox().getCenter().subtract(mouth);
		double time = way.length() / ShroomlordSpore.SPEED;
		// So much higher that the arc ends there.
		Vec3 aim = way.add(0.0, 0.5 * ShroomlordSpore.WEIGHT * time * time, 0.0);
		int count = isAngry() ? ANGRY_SPORES : SPORES;
		Set<LivingEntity> blown = new HashSet<>();
		level.sendParticles(new DustParticleOptions(ShroomlordSpore.glow(kind), 1.8F), mouth.x, mouth.y, mouth.z, 30, 0.4, 0.3, 0.4, 0.0);
		level.sendParticles(ParticleTypes.POOF, mouth.x, mouth.y, mouth.z, 10, 0.2, 0.2, 0.2, 0.08);

		for (int i = 0; i < count; i++) {
			int side = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
			Vec3 direction = aim.yRot(side * SPREAD * Mth.DEG_TO_RAD);
			ShroomlordSpore spore = new ShroomlordSpore(level, this, kind, mouth).together(blown);
			spore.shoot(direction.x, direction.y + (side == 0 ? 0.0 : 0.04 * way.length() * this.random.nextDouble()), direction.z, (float) ShroomlordSpore.SPEED, side == 0 ? 0.0F : 1.0F);
			level.addFreshEntity(spore);
		}
	}

	/** Begins to call mushlings, unless some of the last ones are left, or there is no room for new ones. */
	private boolean call(ServerLevel level) {
		if (this.mushlings.stream().map(level::getEntity).anyMatch(mushling -> mushling != null && mushling.isAlive())) {
			return false;
		}

		if (findSpots(level).size() < MIN_MUSHLINGS) {
			this.callPause = NO_ROOM_PAUSE;
			return false;
		}

		this.callPause = this.random.nextIntBetweenInclusive(MIN_CALL_PAUSE, MAX_CALL_PAUSE);
		start(Act.CALLING);
		return true;
	}

	/** Three or four of random kinds, but never two of the same one after the other. They go after the same player as he does. */
	private void letMushlingsGrow(ServerLevel level) {
		roar(level);
		List<BlockPos> spots = findSpots(level);

		// Somebody can have built something there since he began.
		if (spots.size() < MIN_MUSHLINGS) {
			return;
		}

		List<UUID> called = new ArrayList<>();
		MushroomType kind = getSporeKind();

		for (BlockPos spot : spots.subList(0, Math.min(spots.size(), this.random.nextIntBetweenInclusive(MIN_MUSHLINGS, MAX_MUSHLINGS)))) {
			kind = pickAnother(kind);
			AngryMushling mushling = Shrooms.ANGRY_MUSHLINGS.get(kind).create(level, EntitySpawnReason.MOB_SUMMONED);

			if (mushling == null) {
				continue;
			}

			mushling.snapTo(Vec3.atBottomCenterOf(spot), this.yBodyRot, 0.0F);
			mushling.yBodyRot = this.yBodyRot;
			mushling.yHeadRot = this.yBodyRot;
			mushling.setLord(this);

			// By now he can be after somebody else, like a wolf that bit him. Then they look for a player by themselves.
			if (getTarget() instanceof Player player) {
				mushling.setTarget(player);
			}

			if (level.addFreshEntity(mushling)) {
				called.add(mushling.getUUID());
				mushling.playSound(SoundEvents.FUNGUS_PLACE, 1.0F, 0.6F);
			}
		}

		// Whoever is left of the ones before withers now.
		this.mushlings = called;
	}

	/** Whether this is one of the last ones. */
	boolean hasCalled(AngryMushling mushling) {
		return this.mushlings.contains(mushling.getUUID());
	}

	/** Where mushlings can grow around him, in any order. */
	private List<BlockPos> findSpots(ServerLevel level) {
		List<BlockPos> spots = new ArrayList<>();
		int reach = Mth.ceil(MAX_CALL);

		for (BlockPos pos : BlockPos.betweenClosed(blockPosition().offset(-reach, 0, -reach), blockPosition().offset(reach, 0, reach))) {
			BlockPos column = pos.immutable();
			double distance = Vec3.atBottomCenterOf(column).subtract(position()).horizontalDistance();

			if (distance >= MIN_CALL && distance <= MAX_CALL && level.isLoaded(column)) {
				Stream.of(0, 1, -1).map(column::above).filter(feet -> canGrowAt(level, feet)).findFirst().ifPresent(spots::add);
			}
		}

		Collections.shuffle(spots, new Random(this.random.nextLong()));
		return spots;
	}

	/** Whether a mushling has solid ground and room there, and no wall or fence is between it and him. */
	private boolean canGrowAt(ServerLevel level, BlockPos feet) {
		// Higher up it would miss fences, because these are only found in their own block.
		double height = Math.max(getY(), feet.getY()) + 0.9;
		Vec3 above = new Vec3(feet.getX() + 0.5, height, feet.getZ() + 0.5);
		return ShroomlordSpore.isSafe(level, this, Shrooms.ANGRY_MUSHLINGS.get(MushroomType.RED).getDimensions(), feet)
				&& level.getEntitiesOfClass(LivingEntity.class, new AABB(feet)).isEmpty()
				&& isOpen(new Vec3(getX(), height, getZ()), above) && isOpen(above, Vec3.atCenterOf(feet));
	}

	private boolean isOpen(Vec3 from, Vec3 to) {
		return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	/** Tears down what he bumped into, if it is one of the things that he can't be kept from by. */
	private void tearDown(ServerLevel level) {
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}

		// Not the ground that he stands on.
		AABB around = getBoundingBox().inflate(0.4, 0.0, 0.4).setMinY(getY() + 0.1);

		for (BlockPos pos : BlockPos.betweenClosed(around)) {
			if (level.getBlockState(pos).is(BREAKS)) {
				level.destroyBlock(pos, false, this);
			}
		}
	}

	/** Digs to his target if there is a place to come out. */
	private boolean dig(ServerLevel level) {
		if (!onGround() && !isInWater()) {
			return false;
		}

		this.exit = findExit(level);

		if (this.exit == null) {
			return false;
		}

		start(Act.SINKING);
		return true;
	}

	/** The target can be somewhere else by now. If there is no place any more, he comes out where he was. */
	private void comeOut(ServerLevel level) {
		BlockPos better = findExit(level);
		BlockPos exit = better != null ? better : this.exit;
		this.exit = null;

		if (exit != null && canStandAt(level, exit)) {
			teleportTo(exit.getX() + 0.5, exit.getY(), exit.getZ() + 0.5);
			LivingEntity target = getTarget();

			if (target != null) {
				lookAt(target, 360.0F, 0.0F);
				this.yBodyRot = getYRot();
				this.yHeadRot = getYRot();
			}
		}

		setDeltaMovement(Vec3.ZERO);
		this.stuckTicks = 0;
		this.closest = Double.MAX_VALUE;
	}

	/** A place around his target with solid ground and room for him, best one from where he can see it, or null. */
	private @Nullable BlockPos findExit(ServerLevel level) {
		LivingEntity target = getTarget();

		if (target == null) {
			return null;
		}

		List<BlockPos> places = new ArrayList<>();

		for (int x = -MAX_DIG; x <= MAX_DIG; x++) {
			for (int z = -MAX_DIG; z <= MAX_DIG; z++) {
				int distance = x * x + z * z;

				if (distance >= MIN_DIG * MIN_DIG && distance <= MAX_DIG * MAX_DIG) {
					places.add(target.blockPosition().offset(x, 0, z));
				}
			}
		}

		Collections.shuffle(places, new Random(this.random.nextLong()));
		BlockPos blind = null;

		for (BlockPos place : places) {
			BlockPos feet = findGround(level, place);

			if (feet == null) {
				continue;
			}

			Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0.0, getEyeHeight(), 0.0);

			if (level.clip(new ClipContext(eyes, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS) {
				return feet;
			}

			blind = feet;
		}

		return distanceTo(target) > WORTH_DIGGING ? blind : null;
	}

	/** Where he can stand, as close to this height as possible, or null. */
	private @Nullable BlockPos findGround(ServerLevel level, BlockPos place) {
		if (!level.isLoaded(place)) {
			return null;
		}

		for (int step = 0; step <= DIG_CLIMB; step++) {
			for (BlockPos feet : List.of(place.above(step), place.below(step))) {
				if (canStandAt(level, feet)) {
					return feet;
				}
			}
		}

		return null;
	}

	private boolean canStandAt(ServerLevel level, BlockPos feet) {
		if (!level.isInWorldBounds(feet.below()) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) {
			return false;
		}

		AABB body = getDimensions(getPose()).makeBoundingBox(Vec3.atBottomCenterOf(feet));
		return level.getWorldBorder().isWithinBounds(body) && !level.containsAnyLiquid(body) && level.noCollision(this, body);
	}

	private BlockState getGround() {
		BlockState ground = level().getBlockState(BlockPos.containing(getX(), getY() - 0.2, getZ()));
		return ground.isAir() ? Blocks.DIRT.defaultBlockState() : ground;
	}

	/** On clients: earth that is thrown up where he goes through it, and spores that rise from his cap. */
	private void letSporesRise() {
		Act act = getAct();
		boolean digs = act == Act.SINKING || act == Act.RISING && this.actTicks < OUT_TICK || act == Act.AWAKENING && this.actTicks < ROAR_TICK - 4;

		if (digs) {
			BlockParticleOption earth = new BlockParticleOption(ParticleTypes.BLOCK, getGround());
			int count = act == Act.AWAKENING ? 6 : 16;

			for (int i = 0; i < count; i++) {
				double angle = this.random.nextDouble() * Math.TAU;
				double distance = 0.4 + 0.9 * this.random.nextDouble();
				level().addParticle(earth, getX() + distance * Math.cos(angle), getY() + 0.1, getZ() + distance * Math.sin(angle), 0.1 * Math.cos(angle), 0.25, 0.1 * Math.sin(angle));
			}

			return;
		}

		if (act == Act.BURSTING && this.actTicks < SWELL_TICK) {
			return;
		}

		boolean charges = act == Act.CHARGING || act == Act.BURSTING;

		if (charges || isAngry() || this.random.nextInt(5) == 0) {
			DustParticleOptions spores = charges ? new DustParticleOptions(getGlow(), 1.6F) : dust(this.random.nextInt(4), 1.1F);

			for (int i = 0; i < (charges ? 5 : isAngry() ? 2 : 1); i++) {
				double angle = this.random.nextDouble() * Math.TAU;
				double distance = 1.3 * Math.sqrt(this.random.nextDouble());
				level().addParticle(spores, getX() + distance * Math.cos(angle), getY() + 3.9 - 0.4 * distance, getZ() + distance * Math.sin(angle), 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;

		if (!(level() instanceof ServerLevel level)) {
			return;
		}

		double left = 1.0 - (double) this.deathTime / DEATH_TICKS;

		if (this.deathTime < DEATH_TICKS) {
			level.sendParticles(dust(this.deathTime, 1.8F), getX(), getY() + 0.5 + 1.8 * left, getZ(), 6, 0.9, 0.3 + 0.8 * left, 0.9, 0.0);
			return;
		}

		if (isRemoved()) {
			return;
		}

		for (int i = 0; i < 4; i++) {
			level.sendParticles(dust(i, 1.8F), getX(), getY() + 0.9, getZ(), 55, 1.5, 0.8, 1.5, 0.0);
		}

		level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.6, getZ(), 60, 0.9, 0.5, 0.9, 0.12);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUSHROOM_STEM.defaultBlockState()), getX(), getY() + 0.5, getZ(), 80, 0.8, 0.4, 0.8, 0.15);
		level.playSound(null, getX(), getY(), getZ(), Shrooms.SPORE_BURST, getSoundSource(), 2.0F, 0.5F);
		this.lastHurtByPlayerMemoryTime = Math.max(this.lastHurtByPlayerMemoryTime, this.deathMemory);
		super.dropAllDeathLoot(level, this.death == null ? damageSources().generic() : this.death);
		remove(RemovalReason.KILLED);
	}

	/** Only when he has fallen apart, see {@link #tickDeath}. */
	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
		this.death = source;
		this.deathMemory = this.lastHurtByPlayerMemoryTime;
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.DISPENSER || reason == EntitySpawnReason.COMMAND) {
			start(Act.AWAKENING);
		}

		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
		return isOutOfReach() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypes.IN_WALL) || super.isInvulnerableTo(level, source);
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !effect.is(MobEffects.POISON) && super.canBeAffected(effect);
	}

	@Override
	public int getMaxAirSupply() {
		return AIR;
	}

	@Override
	public boolean isPushable() {
		return !isOutOfReach() && super.isPushable();
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	/** Webs, berry bushes and his own roots don't hold him. */
	@Override
	public void makeStuckInBlock(BlockState state, Vec3 speed) {
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	GrownStems getGrownStems() {
		return this.grownStems;
	}

	/** Takes away what he let grow. Not if only this part of the world is put away: he remembers it until he is back. */
	@Override
	public void onRemoval(RemovalReason reason) {
		super.onRemoval(reason);

		if (level() instanceof ServerLevel level && (reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION)) {
			this.grownStems.takeAll(level);
		}
	}

	/** When he is taken to another dimension. What he let grow was in the one that he comes from. */
	@Override
	public void restoreFrom(Entity entity) {
		super.restoreFrom(entity);
		this.grownStems.forget();
	}

	@Override
	public void checkDespawn() {
		if (level().getDifficulty() == Difficulty.PEACEFUL) {
			discard();
		} else {
			this.noActionTime = 0;
		}
	}

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		this.bossBar.addPlayer(player);

		// Whoever comes in the middle of it was told that he begins right now. For all others nothing changes.
		if (getAct() != Act.NONE) {
			setAct(getAct(), this.actTicks);
		}
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bossBar.removePlayer(player);
	}

	@Override
	public void setCustomName(@Nullable Component name) {
		super.setCustomName(name);
		this.bossBar.setName(getDisplayName());
	}

	/** What the players around him see at the top. */
	public ServerBossEvent getBossBar() {
		return this.bossBar;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return isOutOfReach() ? null : Shrooms.SHROOMLORD_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Shrooms.SHROOMLORD_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Shrooms.SHROOMLORD_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 2.0F;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.RAVAGER_STEP, 0.6F, 0.6F);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		this.grownStems.save(output);
		Act act = getAct();

		// He starts attacks again, but has to finish coming out of the ground.
		if (act != Act.NONE && !act.isAttack()) {
			output.putInt("act", act.ordinal());
			output.putInt("act_ticks", this.actTicks);
		}

		output.putBoolean("burst", this.burst);
		output.putInt("call_pause", this.callPause);
		output.store("mushlings", UUIDUtil.CODEC.listOf(), this.mushlings);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.grownStems.load(input);
		Act act = Act.values()[Mth.clamp(input.getIntOr("act", 0), 0, Act.values().length - 1)];
		start(act.isAttack() ? Act.NONE : act, Mth.clamp(input.getIntOr("act_ticks", 0), 0, act.ticks));

		if (hasCustomName()) {
			this.bossBar.setName(getDisplayName());
		}

		this.burst = input.getBooleanOr("burst", false);
		this.callPause = input.getIntOr("call_pause", FIRST_CALL);
		this.mushlings = input.read("mushlings", UUIDUtil.CODEC.listOf()).orElse(List.of());
	}

	/** Finds players even if there is a wall in between, because he digs his way to them. */
	private static final class HuntGoal extends NearestAttackableTargetGoal<Player> {
		HuntGoal(Shroomlord lord) {
			super(lord, Player.class, false);
			this.targetConditions.ignoreLineOfSight();
		}
	}

	/** Keeps him from walking while he does something else. */
	private final class BusyGoal extends Goal {
		BusyGoal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return getAct() != Act.NONE;
		}

		@Override
		public boolean isInterruptable() {
			return false;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = getTarget();

			// Whoever is fast enough gets out of the way of his fists.
			if (target != null && getAct() != Act.AWAKENING && !(getAct() == Act.SMASHING && Shroomlord.this.actTicks >= HIT_TICK)) {
				getLookControl().setLookAt(target, 30.0F, 30.0F);
			}
		}
	}

	/** Goes to his target, and decides what to do to it. */
	private final class FightGoal extends Goal {
		/** Ticks until he looks for a way again. */
		private int nextWay;

		FightGoal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = getTarget();
			return getAct() == Act.NONE && target != null && target.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			setAggressive(true);
			this.nextWay = 0;
		}

		@Override
		public void stop() {
			setAggressive(false);
			getNavigation().stop();
		}

		@Override
		public void tick() {
			// Goals only end in every second tick, so this one still runs when he has just begun to do something.
			if (getAct() != Act.NONE) {
				return;
			}

			LivingEntity target = getTarget();

			if (target == null || !(level() instanceof ServerLevel level)) {
				return;
			}

			getLookControl().setLookAt(target, 30.0F, 30.0F);
			boolean sees = getSensing().hasLineOfSight(target);
			boolean inReach = sees && isInReach(target, 0.0);
			double distance = distanceTo(target);

			// They go after nobody but players.
			if (callPause <= 0 && target instanceof Player && sees && distance <= SPORE_RANGE && call(level)) {
				return;
			}

			if (inReach && tickCount >= nextSmash) {
				nextSmash = tickCount + SMASH_PAUSE;
				Shroomlord.this.start(Act.SMASHING);
				return;
			}

			if (sees && distance <= SPORE_RANGE && tickCount >= nextSpores) {
				charge(pickSpores());
				return;
			}

			if (!isStuck(sees && distance <= SPORE_RANGE || inReach, distance) || !dig(level)) {
				approach(target, inReach);
			}
		}

		/** Whether he has tried to get to his target for too long. */
		private boolean isStuck(boolean fights, double distance) {
			if (fights || distance < closest - 1.0) {
				closest = fights ? Double.MAX_VALUE : distance;
				stuckTicks = 0;
				return false;
			}

			if (++stuckTicks < PATIENCE) {
				return false;
			}

			stuckTicks = PATIENCE - DIG_PAUSE;
			return true;
		}

		private void approach(LivingEntity target, boolean inReach) {
			double speed = isAngry() ? ANGRY_SPEED : 1.0;

			if (inReach) {
				getNavigation().stop();
				return;
			}

			if (--this.nextWay <= 0) {
				this.nextWay = 8 + getRandom().nextInt(6);
				getNavigation().moveTo(target, speed);
			}

			// Where no way goes on he walks straight ahead, and tears down what he can.
			if (getNavigation().isDone()) {
				getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), speed);
			}
		}
	}
}
