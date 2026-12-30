package qualityoflife.lightning;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** A patch of metal floor that lightning runs through. It hurts whoever stands on it twice a second, and sometimes they can't move for a moment. */
public class ElectrifiedFloor extends Entity {
	/** The most blocks that a patch is long and wide. */
	public static final int SIZE = 6;

	/** From one hit to the next. Nobody can be hurt again sooner than that. */
	public static final int PULSE_TICKS = 10;
	/** A little more than a berry bush, which hurts just as often. */
	private static final float DAMAGE = 1.5F;
	/** With every pulse. */
	private static final int SPARKS = 2;
	/** Twice a second would be too much of it. */
	private static final int SOUND_INTERVAL = 4 * PULSE_TICKS;
	/** How often it checks which of its blocks are still there, and which are covered. */
	private static final int CHECK_INTERVAL = 4;
	/** The most blocks of one floor that are searched for all the places where wires touch it. */
	private static final int MAX_SEARCH = 1024;
	/** The most of these places that are tried to find the best square. */
	private static final int MAX_TRIED = 32;
	/** Lightning in a wire needs at most this long from one block to the next. */
	private static final int NEXT_CONTACT_TICKS = 2;
	/** How far a wire can lead away over a large floor before the lightning in it makes another patch. */
	private static final int WIRE_REACH = 64;

	/** The blocks that can hurt someone, one bit for each. */
	private static final EntityDataAccessor<Long> OPEN = SynchedEntityData.defineId(ElectrifiedFloor.class, EntityDataSerializers.LONG);

	/** All blocks that lightning runs through, also those that are covered. Only the server knows them. */
	private long blocks;
	private int ticksLeft;
	private int age;
	/** Where lightning touched the floor last, and when. */
	private final Set<BlockPos> lastContacts = new HashSet<>();
	private long lastContactTime;

	public ElectrifiedFloor(EntityType<? extends ElectrifiedFloor> type, Level level) {
		super(type, level);
	}

	/**
	 * Electrifies the metal floors that these blocks belong to, or keeps them electrified. Each floor gets one patch,
	 * no matter how many of the blocks belong to it.
	 *
	 * @param ticks for how long, unless they have more time left already
	 * @return how many patches there are now
	 */
	public static int power(ServerLevel level, Collection<BlockPos> contacts, int ticks) {
		Set<BlockPos> waiting = new LinkedHashSet<>();

		for (BlockPos contact : contacts) {
			if (isMetal(level, contact)) {
				waiting.add(contact.immutable());
			}
		}

		int patches = 0;

		while (!waiting.isEmpty()) {
			if (powerFloor(level, takeSameFloor(level, waiting), ticks)) {
				patches++;
			}
		}

		return patches;
	}

	/** Takes out the first contact, and all others that are on the same floor. */
	private static List<BlockPos> takeSameFloor(ServerLevel level, Set<BlockPos> contacts) {
		List<BlockPos> taken = new ArrayList<>();
		BlockPos first = contacts.iterator().next();
		Set<BlockPos> seen = new HashSet<>();
		Queue<BlockPos> next = new ArrayDeque<>();
		seen.add(first);
		next.add(first);

		while (!next.isEmpty() && !contacts.isEmpty()) {
			BlockPos pos = next.remove();

			if (contacts.remove(pos)) {
				taken.add(pos);
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos beside = pos.relative(direction);

				if (seen.size() < MAX_SEARCH && !seen.contains(beside) && isMetal(level, beside)) {
					seen.add(beside);
					next.add(beside);
				}
			}
		}

		return taken;
	}

	private static boolean powerFloor(ServerLevel level, List<BlockPos> contacts, int ticks) {
		List<ElectrifiedFloor> others = findNear(level, contacts, SIZE);
		ElectrifiedFloor floor = others.stream().filter(patch -> patch.containsAny(contacts)).findFirst().orElse(null);

		if (floor == null) {
			ElectrifiedFloor passed = findNear(level, contacts, WIRE_REACH).stream().filter(patch -> patch.wasJustPassedBefore(contacts)).findFirst().orElse(null);

			if (passed != null) {
				passed.keepOn(contacts, ticks);
				return true;
			}
		}

		others.remove(floor);
		Square best = findBest(level, contacts, others, floor);

		if (best == null || best.size() == 0) {
			return false;
		}

		if (floor == null) {
			floor = new ElectrifiedFloor(Lightning.ELECTRIFIED_FLOOR, level);
			floor.occupy(best);
			level.addFreshEntity(floor);
		} else {
			floor.occupy(best);
		}

		floor.keepOn(contacts, ticks);
		return true;
	}

	/** All patches at the height of these contacts and not too far away, the oldest first. */
	private static List<ElectrifiedFloor> findNear(ServerLevel level, List<BlockPos> contacts, int reach) {
		AABB area = new AABB(contacts.getFirst());

		for (BlockPos contact : contacts) {
			area = area.minmax(new AABB(contact));
		}

		List<ElectrifiedFloor> patches = new ArrayList<>(level.getEntitiesOfClass(ElectrifiedFloor.class, area.inflate(reach, 0.5, reach)));
		patches.sort(Comparator.comparingInt(Entity::getId));
		return patches;
	}

	/**
	 * Finds the square with the most blocks, or null if there is nothing to electrify.
	 *
	 * @param others patches whose blocks are left to them
	 * @param current a patch that stays where it is unless there is a better place for it
	 */
	private static @Nullable Square findBest(ServerLevel level, List<BlockPos> contacts, List<ElectrifiedFloor> others, @Nullable ElectrifiedFloor current) {
		Square best = null;

		if (current != null) {
			for (BlockPos contact : contacts) {
				if (current.contains(contact)) {
					best = new Surroundings(level, contact, others).square(current.getCorner());
					break;
				}
			}
		}

		for (BlockPos contact : contacts.subList(0, Math.min(contacts.size(), MAX_TRIED))) {
			if (best != null && best.size() == SIZE * SIZE) {
				break;
			}

			best = new Surroundings(level, contact, others).findBest(best);
		}

		return best;
	}

	private void occupy(Square square) {
		this.blocks = square.blocks;
		this.entityData.set(OPEN, square.open);

		if (!square.corner.equals(getCorner())) {
			setPos(square.corner.getX() + SIZE / 2.0, square.corner.getY() + 1.0, square.corner.getZ() + SIZE / 2.0);
			this.needsSync = true;
		}
	}

	private void keepOn(List<BlockPos> contacts, int ticks) {
		this.ticksLeft = Math.max(this.ticksLeft, ticks);

		if (!wasJustPassed()) {
			this.lastContacts.clear();
		}

		this.lastContacts.addAll(contacts);
		this.lastContactTime = level().getGameTime();
	}

	private boolean wasJustPassed() {
		return level().getGameTime() - this.lastContactTime <= NEXT_CONTACT_TICKS;
	}

	/**
	 * Whether lightning that is at these blocks now was at this patch or right after it a moment ago. It follows a wire
	 * that leads on over a large floor then, and would electrify all of the floor if it made new patches on its way.
	 */
	private boolean wasJustPassedBefore(List<BlockPos> contacts) {
		return wasJustPassed() && contacts.stream().anyMatch(contact ->
				Direction.Plane.HORIZONTAL.stream().anyMatch(direction -> this.lastContacts.contains(contact.relative(direction))));
	}

	private boolean containsAny(List<BlockPos> positions) {
		return positions.stream().anyMatch(this::contains);
	}

	/** Whether lightning runs through this block, even if it is covered. */
	private boolean contains(BlockPos pos) {
		return hasBit(this.blocks, pos);
	}

	private boolean covers(BlockPos pos) {
		return hasBit(this.entityData.get(OPEN), pos);
	}

	private boolean hasBit(long bits, BlockPos pos) {
		BlockPos inside = pos.subtract(getCorner());
		return inside.getY() == 0 && isInside(inside.getX(), inside.getZ()) && (bits & bit(inside.getX(), inside.getZ())) != 0;
	}

	private static boolean isInside(int x, int z) {
		return x >= 0 && x < SIZE && z >= 0 && z < SIZE;
	}

	private static long bit(int x, int z) {
		return 1L << z * SIZE + x;
	}

	/** Whether the block that far from the north-west corner is electrified and can be stepped on. */
	public boolean covers(int x, int z) {
		return isInside(x, z) && (this.entityData.get(OPEN) & bit(x, z)) != 0;
	}

	/** The north-west block of the square. */
	public BlockPos getCorner() {
		return BlockPos.containing(getX() - SIZE / 2.0 + 0.5, getY() - 0.5, getZ() - SIZE / 2.0 + 0.5);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(OPEN, 0L);
	}

	@Override
	public void tick() {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}

		if (this.ticksLeft-- <= 0 || this.age % CHECK_INTERVAL == 0 && !checkBlocks(level)) {
			discard();
			return;
		}

		if (this.age % PULSE_TICKS == 0 && this.entityData.get(OPEN) != 0) {
			spark(level);
		}

		this.age++;
		hurtEveryone(level);
	}

	/**
	 * Blocks can be mined, oxidize or get something put on them at any time, and that can be undone too. Returns whether
	 * there is any floor left.
	 */
	private boolean checkBlocks(ServerLevel level) {
		BlockPos corner = getCorner();
		boolean anyLeft = false;
		long open = 0;

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				BlockPos pos = corner.offset(x, 0, z);

				if ((this.blocks & bit(x, z)) != 0 && isMetal(level, pos)) {
					anyLeft = true;

					if (isOpen(level, pos)) {
						open |= bit(x, z);
					}
				}
			}
		}

		this.entityData.set(OPEN, open);
		return anyLeft;
	}

	private void spark(ServerLevel level) {
		BlockPos corner = getCorner();

		for (int i = 0; i < SPARKS; i++) {
			int x = this.random.nextInt(SIZE);
			int z = this.random.nextInt(SIZE);

			if (covers(x, z)) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, corner.getX() + x + 0.5, getY() + 0.1, corner.getZ() + z + 0.5, 3, 0.3, 0.05, 0.3, 0.05);
			}
		}

		if (this.age % SOUND_INTERVAL == 0) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.BLOCKS, 0.25F, 1.5F + this.random.nextFloat() * 0.4F);
		}
	}

	private void hurtEveryone(ServerLevel level) {
		DamageSource lightning = damageSources().source(Lightning.FLOOR_DAMAGE);

		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.0, 0.1, 0.0), this::isStoodOnBy)) {
			// Like a berry bush it tries that all the time, so that nobody can jump over it between two pulses. Who was just hurt is safe for half a second.
			if (entity.hurtServer(level, lightning, DAMAGE) && entity.isAlive()) {
				Metal metal = Metal.of(level.getBlockState(entity.getOnPos()));

				if (this.random.nextFloat() < metal.chance) {
					ChargedWeapons.freeze(level, entity, metal.pause);
				}
			}
		}
	}

	private boolean isStoodOnBy(LivingEntity entity) {
		return entity.isAlive() && entity.onGround() && !entity.isPassenger()
				&& EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(entity) && covers(entity.getOnPos());
	}

	private static boolean isMetal(ServerLevel level, BlockPos pos) {
		return isLoaded(level, pos) && level.getBlockState(pos).is(Lightning.ELECTRIFIABLE);
	}

	/** Whether a block can be looked at without loading its chunk. */
	private static boolean isLoaded(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) != null;
	}

	/** Whether nothing lies over the whole top of this block, so that someone can step on it. */
	private static boolean isOpen(ServerLevel level, BlockPos pos) {
		BlockPos above = pos.above();
		return !level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE_ENTITY;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	/** Whatever electrified it does so again after loading. */
	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	/** Where a patch could be, and which blocks it would have there, one bit for each. */
	private record Square(BlockPos corner, long blocks, long open) {
		int size() {
			return Long.bitCount(this.open);
		}
	}

	/** The floor around a contact, as far as a square that contains the contact can reach. */
	private static final class Surroundings {
		private static final int REACH = SIZE - 1;
		private static final int WIDTH = REACH + 1 + REACH;
		/** Where in the square the contact can be. Of equally good squares, the one with the contact in the middle wins. */
		private static final int[] MIDDLE_FIRST = {2, 3, 1, 4, 0, 5};

		private final ServerLevel level;
		private final BlockPos corner;
		private final boolean[][] metal = new boolean[WIDTH][WIDTH];
		private final boolean[][] free = new boolean[WIDTH][WIDTH];
		private final boolean[][] open = new boolean[WIDTH][WIDTH];

		Surroundings(ServerLevel level, BlockPos contact, List<ElectrifiedFloor> others) {
			this.level = level;
			this.corner = contact.offset(-REACH, 0, -REACH);

			for (int x = 0; x < WIDTH; x++) {
				for (int z = 0; z < WIDTH; z++) {
					BlockPos pos = this.corner.offset(x, 0, z);
					this.metal[x][z] = isMetal(level, pos);
					this.free[x][z] = others.stream().noneMatch(patch -> patch.contains(pos));
					this.open[x][z] = this.metal[x][z] && isOpen(level, pos);
				}
			}
		}

		/** Returns the square with the most open blocks, or the one that was found before if none has more. */
		@Nullable Square findBest(@Nullable Square best) {
			for (int contactX : MIDDLE_FIRST) {
				for (int contactZ : MIDDLE_FIRST) {
					BlockPos squareCorner = this.corner.offset(REACH - contactX, 0, REACH - contactZ);

					// A patch only works if the chunk that its middle is in is there.
					if (isLoaded(this.level, squareCorner.offset(SIZE / 2, 0, SIZE / 2))) {
						Square square = square(squareCorner);

						if (square.size() > (best == null ? 0 : best.size())) {
							best = square;
						}
					}
				}
			}

			return best;
		}

		/** The square with that corner, with all blocks in it that are connected to the contact. */
		Square square(BlockPos squareCorner) {
			int west = squareCorner.getX() - this.corner.getX();
			int north = squareCorner.getZ() - this.corner.getZ();
			long reached = spread(0, west, north, REACH - west, REACH - north);
			long blocks = 0;
			long openBlocks = 0;

			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					if ((reached & bit(x, z)) != 0 && this.free[west + x][north + z]) {
						blocks |= bit(x, z);

						if (this.open[west + x][north + z]) {
							openBlocks |= bit(x, z);
						}
					}
				}
			}

			return new Square(squareCorner, blocks, openBlocks);
		}

		/** Adds this block of a square and all blocks that lightning gets to from there without leaving the square. */
		private long spread(long reached, int west, int north, int x, int z) {
			if (!isInside(x, z) || (reached & bit(x, z)) != 0 || !this.metal[west + x][north + z]) {
				return reached;
			}

			reached |= bit(x, z);
			reached = spread(reached, west, north, x + 1, z);
			reached = spread(reached, west, north, x - 1, z);
			reached = spread(reached, west, north, x, z + 1);
			return spread(reached, west, north, x, z - 1);
		}
	}

	/** The better the metal, the more often it freezes someone who stays on it. */
	public enum Metal {
		/** Every two seconds on average. */
		NORMAL(0.5F, 20),
		/** One and a half times as often. */
		GOLD(0.6F, 10),
		/** Twice as often: every second hit does it, and in between there always is half a second to get away. */
		NETHERITE(1.0F, 10);

		/** How many of the hits freeze someone who can be frozen. */
		private final float chance;
		/** For how many ticks they can't be frozen again after that. */
		private final int pause;

		Metal(float chance, int pause) {
			this.chance = chance;
			this.pause = pause;
		}

		public static Metal of(BlockState state) {
			return state.is(Lightning.STUNS_TWICE_AS_OFTEN) ? NETHERITE : state.is(Lightning.STUNS_MORE_OFTEN) ? GOLD : NORMAL;
		}

		public int pause() {
			return this.pause;
		}

		/** From one time to the next, on average and in ticks. Hits in the pause are lost, and after that each has its chance. */
		public float averageInterval() {
			int lost = (ChargedWeapons.FREEZE_TICKS + this.pause) / PULSE_TICKS - 1;
			return PULSE_TICKS * (lost + 1.0F / this.chance);
		}
	}
}
