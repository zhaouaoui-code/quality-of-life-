package qualityoflife.ferrite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Thermite that burns. After a while it is lava, and until then it lights all thermite that it touches. */
public class BurningThermiteBlock extends Block {
	/** How many steps it has burned already. Only the server needs to know. */
	public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 3);
	private static final int LAST = 3;
	/** In ticks. After the first of them the fire goes on to whatever is beside it. */
	public static final int STEP = 10;
	/** From the moment it is lit until it is lava. */
	public static final int DURATION = STEP * (LAST + 1);
	private static final float DAMAGE = 2.0F;
	private static final float BURNING_SECONDS = 3.0F;
	/** A little smaller than it looks, like a cactus. Or nobody who leans against it would be touching it. */
	private static final VoxelShape COLLISION = Block.column(14.0, 0.0, 15.0);

	public BurningThermiteBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(AGE, 0));
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel && !oldState.is(this)) {
			level.scheduleTick(pos, this, STEP);
			glow(serverLevel, pos, true);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		// Later also what was only just put beside it.
		for (Direction direction : Direction.values()) {
			ThermiteBlock.light(level, pos.relative(direction));
		}

		if (state.getValue(AGE) < LAST) {
			level.setBlock(pos, state.cycle(AGE), UPDATE_KNOWN_SHAPE);
			level.scheduleTick(pos, this, STEP);
			glow(level, pos, false);
		} else {
			level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
		}
	}

	/** Sparks and smoke, where there is room for them. In a big heap of it most blocks have none, and not all of them hiss. */
	private static void glow(ServerLevel level, BlockPos pos, boolean isNew) {
		boolean isOpen = false;
		int others = 0;

		for (Direction direction : Direction.values()) {
			BlockPos beside = pos.relative(direction);
			BlockState state = level.getBlockState(beside);
			others += state.is(Ferrite.BURNING_THERMITE) ? 1 : 0;

			if (!state.isSolidRender()) {
				Vec3 spot = Vec3.atCenterOf(pos).relative(direction, 0.55);
				double wide = direction.getAxis() == Direction.Axis.X ? 0.05 : 0.3;
				double high = direction.getAxis() == Direction.Axis.Y ? 0.05 : 0.3;
				double deep = direction.getAxis() == Direction.Axis.Z ? 0.05 : 0.3;
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, spot.x, spot.y, spot.z, isNew ? 5 : 3, wide, high, deep, 0.5);
				level.sendParticles(ParticleTypes.SMOKE, spot.x, spot.y, spot.z, 3, wide, high, deep, 0.01);
				level.sendParticles(ParticleTypes.LAVA, spot.x, spot.y, spot.z, 1, wide, high, deep, 0.0);
				isOpen = true;
			}
		}

		if (isNew && isOpen && level.getRandom().nextInt(Math.max(1, others)) == 0) {
			level.playSound(null, pos, Ferrite.THERMITE_BURNS, SoundSource.BLOCKS, 0.8F, 0.9F + level.getRandom().nextFloat() * 0.3F);
		}
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		burn(level, entity);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		burn(level, entity);
	}

	private static void burn(Level level, Entity entity) {
		if (level instanceof ServerLevel serverLevel && entity instanceof LivingEntity && !entity.fireImmune()) {
			entity.igniteForSeconds(BURNING_SECONDS);
			entity.hurtServer(serverLevel, level.damageSources().hotFloor(), DAMAGE);
		}
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return COLLISION;
	}

	/** Gunpowder stays on it while both burn. */
	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.block();
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return new ItemStack(Ferrite.THERMITE);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE);
	}
}
