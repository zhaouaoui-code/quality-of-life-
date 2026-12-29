package qualityoflife.sapling;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.ticks.BlackholeTickAccess;
import org.jspecify.annotations.Nullable;

/**
 * Draws a plant as it would grow with all the room in the world. The generator gets a pretend level with the
 * real ground but nothing above it, and nothing it does there reaches the real one. Comparing the drawing with
 * the real blocks then shows what is in the way.
 */
final class PlantingSketch implements InvocationHandler {
	private final ServerLevel level;
	/** Everything from this height up is air. */
	private final int openFrom;
	private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

	private PlantingSketch(ServerLevel level, int openFrom) {
		this.level = level;
		this.openFrom = openFrom;
	}

	static Map<BlockPos, BlockState> draw(ServerLevel level, BlockPos base, Consumer<WorldGenLevel> generator) {
		PlantingSketch sketch = new PlantingSketch(level, base.getY());
		generator.accept((WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, sketch));
		return sketch.blocks;
	}

	private BlockState get(BlockPos pos) {
		BlockState drawn = this.blocks.get(pos);

		if (drawn != null) {
			return drawn;
		}

		return pos.getY() >= this.openFrom ? Blocks.AIR.defaultBlockState() : this.level.getBlockState(pos);
	}

	private boolean set(BlockPos pos, BlockState state) {
		this.blocks.put(pos.immutable(), state);
		return true;
	}

	@Override
	@SuppressWarnings("unchecked")
	public @Nullable Object invoke(Object proxy, Method method, Object @Nullable [] args) throws Throwable {
		return switch (method.getName()) {
			case "getBlockState" -> get((BlockPos) args[0]);
			case "getFluidState" -> get((BlockPos) args[0]).getFluidState();
			case "isStateAtPosition" -> ((Predicate<BlockState>) args[1]).test(get((BlockPos) args[0]));
			case "isFluidAtPosition" -> ((Predicate<FluidState>) args[1]).test(get((BlockPos) args[0]).getFluidState());
			case "getBlockEntity" -> method.getReturnType() == Optional.class ? Optional.empty() : null;
			case "setBlock", "setBlockAndUpdate" -> set((BlockPos) args[0], (BlockState) args[1]);
			case "removeBlock", "destroyBlock" -> set((BlockPos) args[0], Blocks.AIR.defaultBlockState());
			case "getBlockTicks", "getFluidTicks" -> BlackholeTickAccess.emptyLevelList();
			case "addFreshEntity" -> false;
			case "addFreshEntityWithPassengers", "playSound", "addParticle", "levelEvent", "gameEvent", "updateNeighborsAt", "neighborShapeChanged" -> null;
			case "equals" -> proxy == args[0];
			case "hashCode" -> System.identityHashCode(proxy);
			case "toString" -> "PlantingSketch of " + this.level;
			// Helpers such as isEmptyBlock build on the methods above. The rest asks the real level.
			default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : askLevel(method, args);
		};
	}

	private @Nullable Object askLevel(Method method, Object @Nullable [] args) throws Throwable {
		try {
			return method.invoke(this.level, args);
		} catch (InvocationTargetException exception) {
			throw exception.getCause();
		}
	}
}
