package qualityoflife.elemental;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Makes a small earthquake where it lands. */
public class GrazeBall extends ThrowableItemProjectile {
	/** It can hit a wall, a tree or something that flies. The ground can be this far below. */
	private static final int MAX_DROP = 4;
	/** Only the ground this close to the middle gets cracks. */
	private static final double CRACK_REACH = 2.0;
	/** How much of that ground does. */
	private static final float CRACK_CHANCE = 0.3F;

	/** Small plants that it shakes off, if they stand on natural ground. */
	public static final TagKey<Block> SHAKES_OFF = TagKey.create(Registries.BLOCK, QualityOfLife.id("graze_balls_shake_off"));

	public static final TagKey<Block> SOIL = TagKey.create(Registries.BLOCK, QualityOfLife.id("graze_ball_soil"));

	/** What natural ground turns into when it cracks. Grass grows back. Everything else stays as it is. */
	private static final Map<Block, Block> CRACKED = Map.of(
			Blocks.GRASS_BLOCK, Blocks.DIRT,
			Blocks.PODZOL, Blocks.DIRT,
			Blocks.MYCELIUM, Blocks.DIRT,
			Blocks.STONE, Blocks.COBBLESTONE,
			Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE);

	public GrazeBall(EntityType<? extends GrazeBall> type, Level level) {
		super(type, level);
	}

	public GrazeBall(Level level, LivingEntity owner, ItemStack stack) {
		super(Elementals.THROWN_GRAZE_BALL, owner, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Elementals.GRAZE_BALL;
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			burst(level, hit instanceof BlockHitResult block ? block.getLocation().relative(block.getDirection(), 0.1) : hit.getLocation());
			discard();
		}
	}

	private void burst(ServerLevel level, Vec3 spot) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), spot.x, spot.y + 0.2, spot.z, 20, 0.2, 0.2, 0.2, 0.1);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), spot.x, spot.y + 0.2, spot.z, 20, 0.2, 0.2, 0.2, 0.1);
		level.playSound(null, spot.x, spot.y, spot.z, Elementals.GRAZE_BALL_BURST, SoundSource.NEUTRAL, 1.0F, 1.0F);
		BlockPos below = BlockPos.containing(spot);

		for (int down = 0; down <= MAX_DROP; down++, below = below.below()) {
			if (QuakeGround.isGround(level, below)) {
				Vec3 center = new Vec3(spot.x, below.getY() + 1.0, spot.z);
				crack(level, center);
				Earthquake.start(level, center, Earthquake.Size.SMALL, getOwner());
				return;
			}
		}
	}

	/** Leaves a few cracks in the ground, and shakes off small plants. */
	private void crack(ServerLevel level, Vec3 center) {
		// Without the thrower, who may have left the server, nobody knows what it may change.
		if (this.owner != null && getOwner() == null) {
			return;
		}

		for (QuakeGround.Piece piece : QuakeGround.around(level, center, CRACK_REACH).values()) {
			BlockPos pos = piece.pos();

			if (this.random.nextFloat() >= CRACK_CHANCE || !mayChange(level, pos, getOwner())) {
				continue;
			}

			// Flowers, grass and mushrooms, but no crops, saplings, torches or rails, and nothing that decorates a floor.
			if (level.getBlockState(pos.above()).is(SHAKES_OFF) && level.getBlockState(pos).is(SOIL)) {
				level.destroyBlock(pos.above(), true, getOwner());
			}

			Block cracked = CRACKED.get(level.getBlockState(pos).getBlock());

			// Whatever else stands there may need the ground as it is.
			if (cracked != null && level.getBlockState(pos.above()).isAir()) {
				level.setBlockAndUpdate(pos, cracked.defaultBlockState());
			}
		}
	}

	private static boolean mayChange(ServerLevel level, BlockPos pos, @Nullable Entity thrower) {
		return !(thrower instanceof Player player) || player.getAbilities().mayBuild && level.mayInteract(player, pos);
	}
}
