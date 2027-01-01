package qualityoflife.building;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Commands such as "/teleport mushroom_hut", which bring a player to the door of the nearest building of a kind. */
public final class TeleportCommand {
	private static final int MAX_ASIDE = 8;
	/** How much higher or lower than the floor of the building, in blocks. */
	private static final int MAX_STEP = 8;

	private TeleportCommand() {
	}

	/** Brings a player to what was found, and says what to tell them. Null if there is no place to stand. */
	public interface Arrival {
		@Nullable Component arrive(ServerPlayer player, ServerLevel level, StructureStart start);
	}

	public static void register(Building building) {
		register(building.name(), (player, level, start) -> bring(player, level, start) ? Component.translatable(text(building.name(), "success"), place(start)) : null);
	}

	/**
	 * The game's own command is there already, so this becomes a part of it. It also works with /tp, which only points to the other one.
	 *
	 * @param name of the structure, which has to be {@link Findable}, of the word in the command, and of the texts
	 */
	public static void register(String name, Arrival arrival) {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> dispatcher.register(Commands.literal("teleport")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal(name).executes(command -> teleport(command.getSource(), name, arrival)))));
	}

	public static String text(String name, String key) {
		return "commands.quality_of_life." + name + "." + key;
	}

	private static CommandSyntaxException problem(String name, String key, Object... details) {
		return new SimpleCommandExceptionType(Component.translatable(text(name, key), details)).create();
	}

	private static BlockPos middle(StructureStart start) {
		return ((Findable) start.getStructure()).middle(start);
	}

	/** Where it is, as one says it to a player. */
	public static String place(StructureStart start) {
		BlockPos middle = middle(start);
		return middle.getX() + ", " + (middle.getY() + 1) + ", " + middle.getZ();
	}

	private static int teleport(CommandSourceStack source, String name, Arrival arrival) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel level = source.getServer().overworld();

		if (!level.structureManager().shouldGenerateStructures()) {
			throw problem(name, "no_structures");
		}

		BuildingSearch search = BuildingSearch.in(level, ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id(name)));

		if (!search.isPossible()) {
			throw problem(name, "no_biomes");
		}

		// From the nether it counts from where a portal would lead to.
		double scale = DimensionType.getTeleportationScale(source.getLevel().dimensionType(), level.dimensionType());
		BuildingSearch.Result result = search.find(BlockPos.containing(source.getPosition().multiply(scale, 1.0, scale)), start -> isBuilt(level, start));

		if (result.start() == null) {
			throw problem(name, "not_found", result.radius());
		}

		// The one that is saved in the world. This is what stands there.
		StructureStart start = findStart(level, result.start());
		Component answer = arrival.arrive(player, level, start);

		if (answer == null) {
			throw problem(name, "blocked", place(start));
		}

		source.sendSuccess(() -> answer, true);
		return 1;
	}

	/** Land that was there before there were such buildings has none, and only its chunks know that. */
	public static boolean isBuilt(ServerLevel level, StructureStart start) {
		if (findStart(level, start) == null) {
			return false;
		}

		// New land right next to old land. Then the building may start in the new one, but its place is in the old one.
		ChunkPos middle = ChunkPos.containing(middle(start));
		ChunkAccess chunk = level.getChunk(middle.x(), middle.z(), ChunkStatus.STRUCTURE_REFERENCES);
		return chunk.getReferencesForStructure(start.getStructure()).contains(start.getChunkPos().pack());
	}

	private static @Nullable StructureStart findStart(ServerLevel level, StructureStart found) {
		StructureStart start = level.getChunk(found.getChunkPos().x(), found.getChunkPos().z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(found.getStructure());
		return start != null && start.isValid() ? start : null;
	}

	/** Puts a player in front of the door of this building, looking at it. False if there is no place for that. */
	public static boolean bring(ServerPlayer player, ServerLevel level, StructureStart start) {
		BuildingPiece piece = BuildingPiece.of(start);
		Building building = piece.building();
		BlockPos middle = piece.middle();
		Direction door = piece.doorSide();
		Vec3 entrance = Vec3.atBottomCenterOf(middle.above()).relative(door, building.door()).add(0.0, building.doorMiddle(), 0.0);
		Vec3 feet = findSpot(level, building, middle, door, entrance);

		return feet != null && stand(player, level, feet, entrance);
	}

	/** Puts a player there, looking at something. */
	public static boolean stand(ServerPlayer player, ServerLevel level, Vec3 feet, Vec3 thing) {
		Vec3 way = thing.subtract(eyes(feet));
		float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));

		if (!player.teleportTo(level, feet.x, feet.y, feet.z, Set.of(), yaw, pitch, true)) {
			return false;
		}

		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		return true;
	}

	/** Preferably on the ground a few blocks in front of the building, where one sees its door. Or else on its doorstep, or wherever one can stand. */
	private static @Nullable Vec3 findSpot(ServerLevel level, Building building, BlockPos middle, Direction door, Vec3 entrance) {
		record Place(int distance, int aside) {
		}

		List<Place> places = new ArrayList<>();

		for (int distance = building.minDistance(); distance <= building.maxDistance(); distance++) {
			for (int aside = -MAX_ASIDE; aside <= MAX_ASIDE; aside++) {
				places.add(new Place(distance, aside));
			}
		}

		places.sort(Comparator.comparingInt(place -> Math.abs(place.distance - building.bestDistance()) + 2 * Math.abs(place.aside)));
		Vec3 other = null;

		for (Place place : places) {
			Vec3 feet = findGround(level, middle.relative(door, place.distance).relative(door.getClockWise(), place.aside));

			if (feet == null) {
				continue;
			}

			if (isOpen(level, eyes(feet), entrance)) {
				return feet;
			}

			other = other == null ? feet : other;
		}

		for (int distance : building.doorstep()) {
			Vec3 feet = findFooting(level, middle.above().relative(door, distance));

			if (feet != null) {
				return feet;
			}
		}

		return other;
	}

	/** Where one can stand on the ground above or below this block. Not on top of huge mushrooms or trees, and not in a cave. */
	public static @Nullable Vec3 findGround(ServerLevel level, BlockPos pos) {
		return findGround(level, pos, MAX_STEP);
	}

	public static @Nullable Vec3 findGround(ServerLevel level, BlockPos pos, int maxStep) {
		// The heights are only known once the chunk is there.
		level.getChunk(pos);
		BlockPos.MutableBlockPos ground = pos.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 1).mutable();

		while (ground.getY() > level.getMinY() && isPlant(level, ground)) {
			ground.move(Direction.DOWN);
		}

		return Math.abs(ground.getY() - pos.getY()) > maxStep ? null : findFooting(level, ground.above());
	}

	private static boolean isPlant(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof HugeMushroomBlock || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
				|| state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
	}

	/** Where the feet of a player are who stands in this block, or null if they would fall, drown, burn or get stuck. */
	public static @Nullable Vec3 findFooting(ServerLevel level, BlockPos pos) {
		Vec3 feet = DismountHelper.findSafeDismountLocation(EntityTypes.PLAYER, level, pos, true);
		return feet == null || level.containsAnyLiquid(EntityTypes.PLAYER.getDimensions().makeBoundingBox(feet)) || !level.getWorldBorder().isWithinBounds(feet) ? null : feet;
	}

	public static Vec3 eyes(Vec3 feet) {
		return feet.add(0.0, EntityTypes.PLAYER.getDimensions().eyeHeight(), 0.0);
	}

	/** Whether no block is in between. */
	public static boolean isOpen(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}
}
