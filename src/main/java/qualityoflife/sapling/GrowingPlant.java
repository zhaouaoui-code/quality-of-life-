package qualityoflife.sapling;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A tree or other plant that appears block by block, from the ground up. Blocks that would close around
 * someone wait until they have moved away, and nobody is shut in, so a growing plant never harms anyone.
 */
public final class GrowingPlant {
	private static final int REACH = 14;
	private static final int HEIGHT = 44;
	private static final int GROWTH_TICKS = 70;
	private static final int MAX_WAIT_TICKS = 20 * 60;
	/** Players move before the server hears about it, so blocks keep some distance from them. */
	private static final double ELBOW_ROOM = 0.25;
	private static final double PLAYER_HEIGHT = 1.8;
	/** Whoever is this close to the middle of a plant could end up inside its foot. */
	private static final int FOOT = 7;
	private static final int PLACE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE;
	private static final int RESTORE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

	private static final List<GrowingPlant> GROWING = new ArrayList<>();
	/** Where players left the game. They come back to the same spot, so nothing may close around it. */
	private static final Map<UUID, Spot> ABSENT = new HashMap<>();

	private record Spot(ServerLevel level, Vec3 feet, AABB room) {
	}

	/** Someone beside a plant, and how many blocks high and wide their way out has to be. */
	private record Walker(BlockPos start, int height, int width) {
		private boolean isOnGround(ServerLevel level) {
			return BlockPos.betweenClosedStream(this.start.below(), this.start.offset(this.width - 1, -1, this.width - 1))
					.anyMatch(pos -> isObstacle(level, pos, level.getBlockState(pos)));
		}
	}

	/** One block the plant changes. */
	public record Growth(BlockPos pos, BlockState before, BlockState after) {
	}

	private record Scheduled(Growth growth, int tick) {
	}

	/** What 16 blocks in each direction were like. Copying them all at once is much faster than one after the other. */
	private record SectionCopy(SectionPos pos, LevelChunkSection section, boolean wasEmpty, PalettedContainer<BlockState> before) {
		private static SectionCopy of(ServerLevel level, SectionPos pos) {
			LevelChunkSection section = level.getChunk(pos.x(), pos.z()).getSection(level.getSectionIndexFromSectionY(pos.y()));
			return new SectionCopy(pos, section, section.hasOnlyAir(), section.getStates().copy());
		}

		/** Adds everything between these two places that is different now. */
		private void findChanges(BlockPos low, BlockPos high, List<Growth> changes) {
			if (this.wasEmpty && this.section.hasOnlyAir()) {
				return;
			}

			BlockPos from = BlockPos.max(low, this.pos.origin());
			BlockPos to = BlockPos.min(high, this.pos.origin().offset(15, 15, 15));

			for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
				int x = SectionPos.sectionRelative(pos.getX());
				int y = SectionPos.sectionRelative(pos.getY());
				int z = SectionPos.sectionRelative(pos.getZ());
				BlockState old = this.before.get(x, y, z);
				BlockState now = this.section.getBlockState(x, y, z);

				if (old != now) {
					changes.add(new Growth(pos.immutable(), old, now));
				}
			}
		}
	}

	private final ServerLevel level;
	private final BlockPos base;
	private final List<Growth> plan;
	private final Queue<Scheduled> upcoming;
	private final List<Growth> waiting = new ArrayList<>();
	/** Everyone whose way out stays open. */
	private final Set<Walker> safe;
	private int age;

	private GrowingPlant(ServerLevel level, BlockPos base, List<Growth> plan, List<Scheduled> blocks, Set<Walker> safe) {
		this.level = level;
		this.base = base;
		this.plan = new ArrayList<>(plan);
		this.upcoming = new ArrayDeque<>(blocks);
		this.safe = safe;
	}

	public static void initialize() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			for (Iterator<GrowingPlant> plants = GROWING.iterator(); plants.hasNext();) {
				GrowingPlant plant = plants.next();

				if (plant.level != level) {
					continue;
				}

				plant.keepWaysOpen();

				if (plant.tick()) {
					plants.remove();
				}
			}
		});
		ServerPlayerEvents.LEAVE.register(player -> {
			if (!player.isSpectator()) {
				ABSENT.put(player.getUUID(), new Spot(player.level(), player.position(), roomFor(player)));
			}
		});
		ServerPlayerEvents.JOIN.register(player -> {
			ABSENT.remove(player.getUUID());
			leaveTrunk(player);
		});
		// Leaving the world finishes every plant, so none is saved half grown.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> finishAll());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ABSENT.clear());
	}

	/**
	 * Lets the generator place a plant, notes what it changed, and puts everything back within the same
	 * tick, so players never see it. Returns null if nothing grew.
	 */
	public static @Nullable List<Growth> plan(ServerLevel level, BlockPos base, BooleanSupplier generator) {
		BlockPos low = new BlockPos(base.getX() - REACH, Math.max(base.getY() - 4, level.getMinY()), base.getZ() - REACH);
		BlockPos high = new BlockPos(base.getX() + REACH, Math.min(base.getY() + HEIGHT, level.getMaxY()), base.getZ() + REACH);
		AABB area = AABB.encapsulatingFullBlocks(low, high);
		List<SectionCopy> before = sectionsBetween(SectionPos.of(low), SectionPos.of(high)).map(pos -> SectionCopy.of(level, pos)).toList();
		Set<ItemEntity> items = new HashSet<>(level.getEntitiesOfClass(ItemEntity.class, area));
		boolean grown = generator.getAsBoolean();
		List<Growth> changes = new ArrayList<>();
		before.forEach(section -> section.findChanges(low, high, changes));

		for (Growth change : changes) {
			level.setBlock(change.pos, change.before, RESTORE_FLAGS);
		}

		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area)) {
			if (!items.contains(item)) {
				item.discard();
			}
		}

		return grown && !changes.isEmpty() ? changes : null;
	}

	private static Stream<SectionPos> sectionsBetween(SectionPos low, SectionPos high) {
		return SectionPos.betweenClosedStream(low.x(), low.y(), low.z(), high.x(), high.y(), high.z());
	}

	/** Grows the plan over a few seconds. */
	public static void grow(ServerLevel level, BlockPos base, List<Growth> wholePlan) {
		Set<Walker> safe = new HashSet<>();
		Set<BlockPos> inTheWay = findWaysOut(level, base, wholePlan, safe);
		List<Growth> plan = wholePlan.stream().filter(growth -> !inTheWay.contains(growth.pos)).toList();
		Map<BlockPos, Growth> left = new HashMap<>();
		plan.forEach(growth -> left.put(growth.pos, growth));

		// Spread through the plant from its base, so each block appears next to one that is already there.
		Map<Growth, Integer> steps = new HashMap<>();
		Queue<BlockPos> edge = new ArrayDeque<>(List.of(base));
		Map<BlockPos, Integer> reached = new HashMap<>(Map.of(base, 0));
		int last = 1;

		while (!edge.isEmpty()) {
			BlockPos pos = edge.remove();
			int step = reached.get(pos);

			for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				Growth growth = left.remove(near);

				if (growth != null) {
					int distance = near.equals(base) ? 0 : step + 1;
					steps.put(growth, distance);
					reached.put(growth.pos, distance);
					edge.add(growth.pos);
					last = Math.max(last, distance);
				}
			}
		}

		for (Growth growth : left.values()) {
			steps.put(growth, last);
		}

		List<Scheduled> blocks = new ArrayList<>();

		for (Map.Entry<Growth, Integer> entry : steps.entrySet()) {
			// The foot of the plant takes the place of the saplinger at once.
			int delay = entry.getValue() == 0 ? 0 : level.getRandom().nextInt(4);
			blocks.add(new Scheduled(entry.getKey(), entry.getValue() * GROWTH_TICKS / last + delay));
		}

		blocks.sort(Comparator.comparingInt(Scheduled::tick));
		GROWING.add(new GrowingPlant(level, base, plan, blocks, safe));
	}

	/** The blocks to leave out, so that nobody who stands beside the plant is shut in by its foot. Adds everyone it looked at to `safe`. */
	private static Set<BlockPos> findWaysOut(ServerLevel level, BlockPos base, Collection<Growth> plan, Set<Walker> safe) {
		List<Walker> moved = walkers(level, base).stream().filter(safe::add).toList();

		if (moved.isEmpty()) {
			return Set.of();
		}

		Set<BlockPos> planned = new HashSet<>();
		plan.stream().filter(growth -> isObstacle(level, growth.pos, growth.after) && !isObstacle(level, growth.pos, growth.before)).forEach(growth -> planned.add(growth.pos));
		// Gates and doors can be opened.
		Predicate<BlockPos> isBlocked = pos -> {
			BlockState state = level.getBlockState(pos);
			return !state.is(BlockTags.FENCE_GATES) && !state.is(BlockTags.DOORS) && isObstacle(level, pos, state);
		};
		// Fences and walls are one and a half blocks high.
		Predicate<BlockPos> isTooHigh = pos -> {
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 1.0;
		};
		WayOut wayOut = new WayOut(base, isBlocked, isTooHigh, planned);
		Set<BlockPos> inTheWay = new HashSet<>();

		for (Walker walker : moved) {
			Set<BlockPos> path = wayOut.find(walker.start, walker.height, walker.width);
			inTheWay.addAll(path);
			planned.removeAll(path);
		}

		return inTheWay;
	}

	/** Everyone close to the plant, and the players who left the game there. */
	private static List<Walker> walkers(ServerLevel level, BlockPos base) {
		AABB foot = new AABB(base).inflate(FOOT);
		List<Walker> walkers = new ArrayList<>();

		for (LivingEntity someone : level.getEntitiesOfClass(LivingEntity.class, foot, entity -> !entity.isSpectator())) {
			boolean isTall = someone instanceof Player || someone.isBaby() || someone.getBbHeight() > 1.0F;
			Walker walker = walker(someone.position(), isTall ? 2 : 1, someone.getBbWidth() > 1.0F ? 2 : 1);

			// Whoever jumps is about to land.
			for (int drop = 0; drop < 2 && !someone.onGround() && !walker.isOnGround(level); drop++) {
				walker = new Walker(walker.start.below(), walker.height, walker.width);
			}

			walkers.add(walker);
		}

		for (Spot spot : ABSENT.values()) {
			if (spot.level == level && foot.contains(spot.feet)) {
				walkers.add(walker(spot.feet, 2, 1));
			}
		}

		return walkers;
	}

	private static Walker walker(Vec3 feet, int height, int width) {
		double corner = (width - 1) / 2.0;
		// Half a block up, because ground such as farmland is not a whole block high.
		return new Walker(BlockPos.containing(feet.x - corner, feet.y + 0.5, feet.z - corner), height, width);
	}

	/** People walk on while the plant grows, so their way out is looked for again from wherever they are. */
	private void keepWaysOpen() {
		List<Growth> left = Stream.concat(this.waiting.stream(), this.upcoming.stream().map(Scheduled::growth)).toList();
		Set<BlockPos> inTheWay = findWaysOut(this.level, this.base, left, this.safe);

		if (!inTheWay.isEmpty()) {
			this.plan.removeIf(growth -> inTheWay.contains(growth.pos));
			this.waiting.removeIf(growth -> inTheWay.contains(growth.pos));
			this.upcoming.removeIf(block -> inTheWay.contains(block.growth.pos));
		}
	}

	/** Whether it is too high to simply walk over, unlike a carpet. */
	private static boolean isObstacle(ServerLevel level, BlockPos pos, BlockState state) {
		VoxelShape shape = state.getCollisionShape(level, pos);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.5;
	}

	/** Places the whole plan at once, except where someone is in the way. */
	public static void growNow(ServerLevel level, BlockPos base, List<Growth> plan) {
		GrowingPlant plant = new GrowingPlant(level, base, plan, plan.stream().map(growth -> new Scheduled(growth, 0)).toList(), new HashSet<>());

		if (!plant.tick()) {
			GROWING.add(plant);
		}
	}

	/** Moves a player who came back inside a trunk to the nearest place beside it. After a restart nobody knew of that spot. */
	public static void leaveTrunk(ServerPlayer player) {
		ServerLevel level = player.level();

		if (player.isSpectator() || !player.isInWall() || !SaplingerType.isDense(level.getBlockState(BlockPos.containing(player.getEyePosition())))) {
			return;
		}

		for (BlockPos pos : BlockPos.withinBoxByManhattanDistance(player.blockPosition(), FOOT, FOOT, FOOT)) {
			Vec3 spot = Vec3.atBottomCenterOf(pos);

			if (isObstacle(level, pos.below(), level.getBlockState(pos.below())) && level.getFluidState(pos).isEmpty()
					&& level.noCollision(player, player.getDimensions(Pose.STANDING).makeBoundingBox(spot))) {
				player.stopRiding();
				player.teleportTo(spot.x, spot.y, spot.z);
				return;
			}
		}
	}

	public static boolean isGrowing() {
		return !GROWING.isEmpty();
	}

	public static void finishAll() {
		for (GrowingPlant plant : GROWING) {
			plant.keepWaysOpen();
			plant.waiting.forEach(plant::place);
			plant.upcoming.forEach(block -> plant.place(block.growth));
			plant.tidy();
		}

		GROWING.clear();
	}

	/** Returns true once the plant is complete. */
	private boolean tick() {
		this.waiting.removeIf(this::place);
		Growth newest = null;

		while (!this.upcoming.isEmpty() && this.upcoming.peek().tick <= this.age) {
			Growth growth = this.upcoming.remove().growth;

			if (place(growth)) {
				newest = growth;
			} else {
				this.waiting.add(growth);
			}
		}

		if (newest != null && this.age % 3 == 0) {
			BlockPos pos = newest.pos;
			float pitch = 0.7F + 0.7F * this.age / GROWTH_TICKS;
			this.level.playSound(null, this.base, newest.after.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, pitch);
			this.level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.6, 0.6, 0.6, 0.0);
		}

		this.age++;

		if (!this.upcoming.isEmpty() || !this.waiting.isEmpty() && this.age <= MAX_WAIT_TICKS) {
			return false;
		}

		tidy();
		return true;
	}

	/** Air, leaves and what hangs from them, water, thin snow and the weak plants that saplings push aside in vanilla. */
	public static boolean canReplace(BlockState state) {
		return state.isAir() || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.RED_SHRUB) || state.is(Blocks.MANGROVE_PROPAGULE) && state.getValue(MangrovePropaguleBlock.HANGING)
				|| state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1;
	}

	/**
	 * Lets vines without a leaf to hang from disappear, and leaves notice how far they are from a log. Weak plants
	 * next to the new ones notice them too, so no half of a tall fern stays behind.
	 */
	private void tidy() {
		Set<BlockPos> planned = new HashSet<>();
		this.plan.forEach(growth -> planned.add(growth.pos));

		for (Growth growth : this.plan) {
			BlockState now = this.level.getBlockState(growth.pos);

			if (now.is(growth.after.getBlock())) {
				BlockState updated = Block.updateFromNeighbourShapes(now, this.level, growth.pos);

				if (updated != now) {
					this.level.setBlock(growth.pos, updated, Block.UPDATE_CLIENTS);
				}
			}

			for (Direction direction : Direction.values()) {
				BlockPos near = growth.pos.relative(direction);
				BlockState weak = this.level.getBlockState(near);

				if (weak.isAir() || !canReplace(weak) || !planned.add(near)) {
					continue;
				}

				// A chain of old vines may fall, but not with someone on it.
				if (!weak.is(BlockTags.CLIMBABLE) || !isSomeoneIn(new AABB(near).expandTowards(0.0, -HEIGHT, 0.0))) {
					Block.updateOrDestroy(weak, Block.updateFromNeighbourShapes(weak, this.level, near), this.level, near, Block.UPDATE_ALL);
				}
			}
		}
	}

	/** Returns false if someone is in the way. */
	private boolean place(Growth growth) {
		BlockState now = this.level.getBlockState(growth.pos);

		// Someone built here in the meantime.
		if (now != growth.before && !canReplace(now)) {
			return true;
		}

		boolean willBeSolid = isSolid(growth.after, growth.pos);

		// Someone may be standing on these leaves, or climbing on these vines.
		if (!willBeSolid && (isSolid(now, growth.pos) || now.is(BlockTags.CLIMBABLE) && !growth.after.is(BlockTags.CLIMBABLE))) {
			return true;
		}

		// Grass may turn to dirt under someone, but leaves may not turn to wood around someone's head.
		if (willBeSolid && !now.isSuffocating(this.level, growth.pos) && isSomeoneIn(new AABB(growth.pos))) {
			return false;
		}

		this.level.setBlock(growth.pos, growth.after, PLACE_FLAGS);
		return true;
	}

	private boolean isSomeoneIn(AABB space) {
		return this.level.players().stream().anyMatch(player -> !player.isSpectator() && roomFor(player).intersects(space))
				|| ABSENT.values().stream().anyMatch(spot -> spot.level == this.level && spot.room.intersects(space))
				|| !this.level.getEntitiesOfClass(LivingEntity.class, space, entity -> !(entity instanceof Player)).isEmpty();
	}

	/** Enough to stand up, to get off a boat or a horse, and to keep moving for a moment. */
	private static AABB roomFor(Player player) {
		AABB room = player.getBoundingBox();
		double feet = room.minY;

		if (player.isPassenger()) {
			AABB vehicle = player.getRootVehicle().getBoundingBox();
			room = room.minmax(vehicle);
			feet = vehicle.maxY;
		}

		return room.minmax(new AABB(room.minX, feet, room.minZ, room.maxX, feet + PLAYER_HEIGHT, room.maxZ))
				.expandTowards(player.getKnownMovement().scale(2.0)).inflate(ELBOW_ROOM);
	}

	private boolean isSolid(BlockState state, BlockPos pos) {
		return !state.getCollisionShape(this.level, pos).isEmpty();
	}
}
