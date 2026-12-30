package qualityoflife.lightning;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** Carries lightning and the power of batteries through the copper wires of a level. */
public final class LightningNetwork {
	/** How long lightning lights a wire. */
	static final int GLOW_TICKS = 8;

	/** The most blocks that one strike or one battery reaches. */
	private static final int MAX_BLOCKS = 4096;
	/** Lightning goes one block per tick, but faster if it would be on its way longer than this. */
	private static final int MAX_TRAVEL_TICKS = 40;
	/** A floor that is struck stays electrified for half a minute. */
	private static final int STRUCK_FLOOR_TICKS = 600;
	/** Lightning can be heard on its way, but not in every block. */
	private static final int SOUND_INTERVAL = 4;
	private static final int FORGET_INTERVAL = 200;

	private static final Map<ServerLevel, LightningNetwork> NETWORKS = new HashMap<>();

	private final ServerLevel level;
	private final List<Pulse> pulses = new ArrayList<>();
	/** Until which game time wires glow. */
	private final Map<BlockPos, Long> glowing = new HashMap<>();

	/** The last game time at which batteries powered something, and what they reached and paid for then. */
	private long powerTime = -1;
	private final Set<BlockPos> poweredBlocks = new HashSet<>();
	private final Set<BlockPos> paidFloors = new HashSet<>();

	private LightningNetwork(ServerLevel level) {
		this.level = level;
	}

	public static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			LightningNetwork network = NETWORKS.get(level);

			if (network != null && level.tickRateManager().runsNormally()) {
				network.tick();
			}
		});
		// Lightning on its way is not saved.
		ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> finishAll());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> finishAll());
		// The chunks around a player who leaves can be gone before the next tick.
		ServerPlayerEvents.LEAVE.register(player -> {
			LightningNetwork network = NETWORKS.get(player.level());

			if (network != null) {
				network.finishWhereChunksUnload();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> NETWORKS.clear());
	}

	private static LightningNetwork of(ServerLevel level) {
		return NETWORKS.computeIfAbsent(level, LightningNetwork::new);
	}

	/** Lightning hits this block. Nothing happens unless it is a rod, wire, coil, battery or hammer. */
	public static void strike(ServerLevel level, BlockPos pos) {
		if (!isLoaded(level, pos)) {
			return;
		}

		Block block = level.getBlockState(pos).getBlock();

		if (block instanceof TeslaCoilBlock) {
			TeslaCoilBlock.charge(level, pos);
		} else if (block instanceof BatteryBlock) {
			chargeBattery(level, pos);
		} else if (block instanceof ThorsHammerBlock) {
			ThorsHammerBlock.strike(level, pos);
		} else if (block instanceof LightningRodBlock || block instanceof CopperWireBlock) {
			of(level).addPulse(pos);
		} else if (level.getBlockState(pos.above()).is(Lightning.COPPER_WIRE)) {
			// Lightning from the sky comes down on something solid, and the wire lies on top of that.
			of(level).addPulse(pos.above());
		} else if (level.getBlockState(pos.above()).is(Lightning.THORS_HAMMER)) {
			ThorsHammerBlock.strike(level, pos.above());
		}
	}

	private static void chargeBattery(ServerLevel level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
			battery.addStrike(level);
		}
	}

	private void addPulse(BlockPos start) {
		this.pulses.add(new Pulse(start.immutable()));
	}

	private boolean awaitsLightning(BlockPos pos) {
		return this.pulses.stream().anyMatch(pulse -> pulse.targets.contains(pos));
	}

	/** Whether lightning is still on its way somewhere. */
	public static boolean isRunning() {
		return NETWORKS.values().stream().anyMatch(network -> !network.pulses.isEmpty());
	}

	/** Lets all lightning that is on its way arrive now. */
	public static void finishAll() {
		for (LightningNetwork network : NETWORKS.values()) {
			network.pulses.forEach(Pulse::finish);
			network.pulses.clear();
		}
	}

	/** Lets lightning arrive now, except where chunks are always loaded. */
	private void finishWhereChunksUnload() {
		this.pulses.removeIf(pulse -> {
			if (this.level.getForceLoadedChunks().contains(ChunkPos.pack(pulse.search.start))) {
				return false;
			}

			pulse.finish();
			return true;
		});
	}

	private void tick() {
		this.pulses.removeIf(Pulse::tick);

		if (this.level.getGameTime() % FORGET_INTERVAL == 0) {
			this.glowing.values().removeIf(until -> until <= this.level.getGameTime());
		}
	}

	/** Whether a block can be looked at without loading its chunk. */
	private static boolean isLoaded(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) != null;
	}

	/** Whether this is something that lightning can go through or go to in that direction, or in the opposite one. */
	static boolean isPart(BlockState state, Direction direction) {
		Block block = state.getBlock();
		return block instanceof CopperWireBlock || block instanceof LeverBlock || block instanceof LightningRodBlock
				|| block instanceof TeslaCoilBlock || block instanceof BatteryBlock || block instanceof ThorsHammerBlock
				|| state.is(Lightning.ELECTRIFIABLE)
				|| block instanceof ResistorBlock && ResistorBlock.isEnd(state, direction);
	}

	private static boolean isSwitch(BlockState state) {
		return state.getBlock() instanceof LeverBlock || state.getBlock() instanceof ResistorBlock;
	}

	/** Whether lightning goes on from here. Everywhere else it ends. */
	private static boolean letsThrough(BlockState state) {
		Block block = state.getBlock();
		return block instanceof CopperWireBlock
				|| block instanceof LeverBlock && state.getValue(LeverBlock.POWERED)
				|| block instanceof ResistorBlock && state.getValue(ResistorBlock.OPEN);
	}

	/**
	 * Whether lightning that is in a block can go to the one next to it in that direction. Wires decide about their own
	 * connections, so that it only goes where they lead.
	 */
	private static boolean isConnected(BlockState from, BlockState to, Direction direction) {
		if (from.getBlock() instanceof CopperWireBlock) {
			return CopperWireBlock.connects(to, direction);
		}

		if (to.getBlock() instanceof CopperWireBlock) {
			return CopperWireBlock.connects(from, direction.getOpposite());
		}

		if (isSwitch(from) || isSwitch(to)) {
			return isPart(from, direction) && isPart(to, direction);
		}

		// Without a wire a tesla coil or a rod charges a hammer that stands beside it.
		if (to.getBlock() instanceof ThorsHammerBlock) {
			return from.getBlock() instanceof TeslaCoilBlock || from.getBlock() instanceof LightningRodBlock;
		}

		// A battery powers the floor and charges the coil that it touches, and a rod leads into what it is mounted on.
		return from.getBlock() instanceof BatteryBlock && (to.is(Lightning.ELECTRIFIABLE) || to.getBlock() instanceof TeslaCoilBlock)
				|| from.getBlock() instanceof LightningRodBlock && from.getValue(LightningRodBlock.FACING) == direction.getOpposite()
						&& (to.getBlock() instanceof TeslaCoilBlock || to.getBlock() instanceof BatteryBlock);
	}

	/**
	 * Lets a battery power all floors it reaches, for that many ticks. Returns for how many it has to pay: if two
	 * batteries reach a floor, only the first one pays.
	 */
	static int power(ServerLevel level, BlockPos battery, int ticks) {
		return of(level).powerFloors(battery, ticks);
	}

	private int powerFloors(BlockPos battery, int ticks) {
		if (this.powerTime != this.level.getGameTime()) {
			this.powerTime = this.level.getGameTime();
			this.poweredBlocks.clear();
			this.paidFloors.clear();
		}

		// Whatever an earlier battery reached in this tick has its power already.
		Search search = new Search(this.level, battery, this.poweredBlocks);
		List<BlockPos> contacts = new ArrayList<>();

		while (search.isRunning()) {
			for (BlockPos pos : search.advance()) {
				// Floors that are too far away from all players do nothing, so they cost nothing either.
				if (this.level.getBlockState(pos).is(Lightning.ELECTRIFIABLE) && this.level.isPositionEntityTicking(pos)) {
					contacts.add(pos);
				}
			}
		}

		this.poweredBlocks.addAll(search.cameFrom.keySet());

		if (contacts.isEmpty() || ElectrifiedFloor.power(this.level, contacts, ticks) == 0) {
			return 0;
		}

		Set<BlockPos> paid = new HashSet<>();
		Set<BlockPos> way = new HashSet<>();

		for (BlockPos contact : contacts) {
			ElectrifiedFloor floor = findFloor(contact);

			if (floor != null && this.level.isPositionEntityTicking(floor.blockPosition())
					&& (paid.contains(floor.getCorner()) || this.paidFloors.add(floor.getCorner()))) {
				paid.add(floor.getCorner());

				for (BlockPos pos = contact; !pos.equals(battery) && way.add(pos); pos = search.cameFrom.get(pos)) {
					light(pos, ticks);
				}
			}
		}

		return paid.size();
	}

	/**
	 * Lets a battery charge the tesla coils it reaches.
	 *
	 * @param most how many it has enough charge for
	 * @param ticks how long the wires to them glow
	 * @return how many it has to pay for
	 */
	static int chargeCoils(ServerLevel level, BlockPos battery, int most, int ticks) {
		return of(level).charge(battery, most, ticks, pos -> TeslaCoilBlock.charge(level, pos));
	}

	/** Lets a tesla coil charge the nearest hammer it reaches that has room for ground slams. Returns whether there is one. */
	static boolean chargeHammer(ServerLevel level, BlockPos coil, int ticks) {
		return of(level).charge(coil, 1, ticks, pos -> ThorsHammerBlock.charge(level, pos, ThorsHammerItem.SLAMS_PER_STRIKE)) > 0;
	}

	private int charge(BlockPos start, int most, int ticks, Predicate<BlockPos> charger) {
		Search search = new Search(this.level, start, Set.of());
		int charged = 0;

		while (search.isRunning() && charged < most) {
			for (BlockPos pos : search.advance()) {
				// What is about to be struck gets its charge for nothing.
				if (charged < most && isLoaded(this.level, pos) && !awaitsLightning(pos) && charger.test(pos)) {
					charged++;

					for (BlockPos way = search.cameFrom.get(pos); !way.equals(start); way = search.cameFrom.get(way)) {
						light(way, ticks);
					}
				}
			}
		}

		return charged;
	}

	/**
	 * The electrified floor that a metal block is in. The squares of two floors can overlap. If the block itself is
	 * covered, by a battery for example, it belongs to the floor that has more of the blocks around it.
	 */
	private @Nullable ElectrifiedFloor findFloor(BlockPos contact) {
		ElectrifiedFloor best = null;
		int most = -1;

		for (ElectrifiedFloor floor : this.level.getEntitiesOfClass(ElectrifiedFloor.class, new AABB(contact).inflate(0.5))) {
			BlockPos inside = contact.subtract(floor.getCorner());
			int x = inside.getX();
			int z = inside.getZ();

			if (inside.getY() != 0 || x < 0 || x >= ElectrifiedFloor.SIZE || z < 0 || z >= ElectrifiedFloor.SIZE) {
				continue;
			}

			if (floor.covers(x, z)) {
				return floor;
			}

			int around = 0;

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				if (floor.covers(x + direction.getStepX(), z + direction.getStepZ())) {
					around++;
				}
			}

			if (around > most) {
				best = floor;
				most = around;
			}
		}

		return best;
	}

	/**
	 * Lets a wire glow for a while. It goes out by itself with a block tick, which is saved with its chunk. That is why
	 * wires in chunks that are too far away to tick stay dark.
	 */
	private void light(BlockPos pos, int ticks) {
		BlockState state = this.level.getBlockState(pos);

		if (state.is(Lightning.COPPER_WIRE) && this.level.shouldTickBlocksAt(pos)) {
			this.glowing.merge(pos, this.level.getGameTime() + ticks, Math::max);
			CopperWireBlock.setLit(this.level, pos, state, true);
			this.level.scheduleTick(pos, Lightning.COPPER_WIRE, ticks);
		}
	}

	/** How long a wire has to go on glowing. */
	static int glowTicksLeft(ServerLevel level, BlockPos pos) {
		LightningNetwork network = NETWORKS.get(level);
		return network == null ? 0 : (int) Math.max(0, network.glowing.getOrDefault(pos, 0L) - level.getGameTime());
	}

	/** A crackle and a few sparks. */
	static void crackle(ServerLevel level, BlockPos pos) {
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.35, 0.35, 0.35, 0.1);
		playCrackle(level, pos, 0.8F);
	}

	private static void playCrackle(ServerLevel level, BlockPos pos, float volume) {
		level.playSound(null, pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.BLOCKS, volume, 1.5F + level.getRandom().nextFloat() * 0.4F);
	}

	/** Lightning on its way through the wires. */
	private final class Pulse {
		private final Search search;
		private final int blocksPerTick;
		/** Everything it will have reached in the end. */
		private final Set<BlockPos> targets;
		private int age;

		Pulse(BlockPos start) {
			Search way = new Search(level, start, Set.of());
			int length = 0;

			while (way.isRunning()) {
				way.advance();
				length++;
			}

			this.targets = way.cameFrom.keySet();
			this.search = new Search(level, start, Set.of());
			this.blocksPerTick = Mth.positiveCeilDiv(length, MAX_TRAVEL_TICKS);
		}

		/** Returns whether it has arrived everywhere. */
		boolean tick() {
			for (int i = 0; i < this.blocksPerTick && this.search.isRunning(); i++) {
				List<BlockPos> reached = advance();

				if (i == 0 && this.age++ % SOUND_INTERVAL == 0) {
					playCrackle(level, reached.getFirst(), 0.4F);
				}
			}

			return !this.search.isRunning();
		}

		void finish() {
			while (this.search.isRunning()) {
				advance();
			}
		}

		private List<BlockPos> advance() {
			List<BlockPos> reached = this.search.advance();
			List<BlockPos> contacts = new ArrayList<>();

			for (BlockPos pos : reached) {
				if (isLoaded(level, pos)) {
					arrive(pos, contacts);
				}
			}

			if (!contacts.isEmpty() && ElectrifiedFloor.power(level, contacts, STRUCK_FLOOR_TICKS) > 0) {
				crackle(level, contacts.getFirst());
			}

			return reached;
		}

		private void arrive(BlockPos pos, List<BlockPos> contacts) {
			BlockState state = level.getBlockState(pos);

			if (state.getBlock() instanceof TeslaCoilBlock) {
				TeslaCoilBlock.charge(level, pos);
			} else if (state.getBlock() instanceof BatteryBlock) {
				chargeBattery(level, pos);
			} else if (state.getBlock() instanceof ThorsHammerBlock) {
				ThorsHammerBlock.strike(level, pos);
			} else if (state.is(Lightning.ELECTRIFIABLE)) {
				contacts.add(pos);
			} else {
				light(pos, GLOW_TICKS);
			}
		}
	}

	/** Follows the connections away from a block, one block further with every step. Never loads a chunk. */
	private static final class Search {
		private final ServerLevel level;
		private final BlockPos start;
		private final Set<BlockPos> excluded;
		/** Every block that was reached, and the one before it on the way there. */
		private final Map<BlockPos, BlockPos> cameFrom = new HashMap<>();
		private List<BlockPos> next;

		Search(ServerLevel level, BlockPos start, Set<BlockPos> excluded) {
			this.level = level;
			this.start = start;
			this.excluded = excluded;
			this.cameFrom.put(start, start);
			this.next = List.of(start);
		}

		boolean isRunning() {
			return !this.next.isEmpty();
		}

		/** Returns the blocks it is at now, and finds those that come after them. */
		List<BlockPos> advance() {
			List<BlockPos> reached = this.next;
			this.next = new ArrayList<>();

			for (BlockPos pos : reached) {
				if (isLoaded(this.level, pos)) {
					BlockState state = this.level.getBlockState(pos);

					if (pos.equals(this.start) || letsThrough(state)) {
						spread(pos, state);
					}
				}
			}

			return reached;
		}

		private void spread(BlockPos pos, BlockState state) {
			for (Direction direction : Direction.values()) {
				BlockPos beside = pos.relative(direction);

				if (!isLoaded(this.level, beside)) {
					continue;
				}

				if (isConnected(state, this.level.getBlockState(beside), direction)) {
					reach(beside, pos);
				}

				if (state.is(Lightning.COPPER_WIRE) && direction.getAxis().isHorizontal()) {
					if (CopperWireBlock.goesUp(this.level, pos, direction)) {
						reach(beside.above(), pos);
					}

					if (CopperWireBlock.goesDown(this.level, pos, direction)) {
						reach(beside.below(), pos);
					}
				}
			}
		}

		private void reach(BlockPos pos, BlockPos from) {
			if (this.cameFrom.size() < MAX_BLOCKS && !this.excluded.contains(pos) && this.cameFrom.putIfAbsent(pos, from) == null) {
				this.next.add(pos);
			}
		}
	}
}
