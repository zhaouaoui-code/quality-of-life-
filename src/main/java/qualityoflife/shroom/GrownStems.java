package qualityoflife.shroom;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The mushroom stems that the shroomlord let shoot up around people. He remembers each of them until it withers, and takes away
 * only these: the stems of his hut and those that somebody put down are none of his business.
 */
final class GrownStems {
	private static final String KEY = "grown_stems";

	/** In ticks: each column withers after 6 to 9 seconds, at its own time. */
	private static final int MIN_LIFETIME = 130;
	private static final int MAX_LIFETIME = 180;
	/** Ticks until the next block of a column grows. */
	private static final int GROWTH_TICKS = 2;
	/** A column withers from its top to the ground, one block after so many ticks. */
	private static final int WITHER_TICKS = 3;
	/** He can't remember more of them than this, so no more grow. */
	private static final int MAX = 96;

	/** Once around somebody, without the corners. Only every second one of these grows, or nobody could see through. */
	private static final List<Vec3i> RING = List.of(new Vec3i(-1, 0, -2), new Vec3i(0, 0, -2), new Vec3i(1, 0, -2),
			new Vec3i(2, 0, -1), new Vec3i(2, 0, 0), new Vec3i(2, 0, 1), new Vec3i(1, 0, 2), new Vec3i(0, 0, 2), new Vec3i(-1, 0, 2),
			new Vec3i(-2, 0, 1), new Vec3i(-2, 0, 0), new Vec3i(-2, 0, -1));
	/** How far up and down it looks for ground on slopes. */
	private static final int MAX_STEP = 2;
	/** In blocks: this much room is left around the line on which he sees somebody. */
	private static final double GAP = 0.3;

	/** With its bark on all sides. */
	private static final BlockState STEM = Blocks.MUSHROOM_STEM.defaultBlockState();
	/** Stems hide the sides on which they touch each other, and never show them again. Those next to these must stay as they are. */
	private static final int FLAGS = Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE;

	/** @param end when it withers, in the time of the world */
	private record Stem(BlockPos pos, long end) {
		private static final Codec<Stem> CODEC = RecordCodecBuilder.create(stem -> stem.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Stem::pos),
				Codec.LONG.fieldOf("end").forGetter(Stem::end)
		).apply(stem, Stem::new));
	}

	/**
	 * The top of a column that still grows.
	 *
	 * @param left how many more blocks grow on top of it
	 * @param next when the next one does
	 */
	private record Tip(Stem stem, int left, long next) {
	}

	private final List<Stem> stems = new ArrayList<>();
	/** These are not saved. The columns just end where they are then. */
	private final List<Tip> tips = new ArrayList<>();

	/**
	 * Lets columns shoot up in a ring around somebody, as far as there is ground and room.
	 *
	 * @param eyes those of the shroomlord. No column grows between them and his victim, or he couldn't go on with his attacks
	 */
	void growAround(ServerLevel level, LivingEntity victim, Vec3 eyes) {
		int start = level.getRandom().nextInt(RING.size());

		for (int i = 0; i < RING.size(); i++) {
			BlockPos pos = findGround(level, victim.blockPosition().offset(RING.get((start + i) % RING.size())), MAX_STEP);

			if (pos == null || isNextToAnother(pos) || isBetween(pos, eyes, victim.getEyePosition())) {
				continue;
			}

			long time = level.getGameTime();
			Stem stem = new Stem(pos, time + level.getRandom().nextIntBetweenInclusive(MIN_LIFETIME, MAX_LIFETIME));

			if (grow(level, stem)) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(pos.below())), pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 12, 0.45, 0.1, 0.45, 0.15);
				this.tips.add(new Tip(stem, 1 + level.getRandom().nextInt(2), time + GROWTH_TICKS));
			}
		}
	}

	/** So that there is always a gap between two of them, no matter how many spores hit someone. */
	private boolean isNextToAnother(BlockPos pos) {
		return this.stems.stream().anyMatch(stem -> Math.abs(stem.pos.getX() - pos.getX()) <= 1 && Math.abs(stem.pos.getZ() - pos.getZ()) <= 1);
	}

	private static boolean isBetween(BlockPos pos, Vec3 from, Vec3 to) {
		return new AABB(pos).expandTowards(0.0, 2.0, 0.0).inflate(GAP).clip(from, to).isPresent();
	}

	private boolean grow(ServerLevel level, Stem stem) {
		if (this.stems.size() >= MAX || !canGrowInto(level, stem.pos) || !level.setBlock(stem.pos, STEM, FLAGS)) {
			return false;
		}

		this.stems.add(stem);
		level.playSound(null, stem.pos, STEM.getSoundType().getPlaceSound(), SoundSource.HOSTILE, 0.5F, 0.8F + 0.4F * level.getRandom().nextFloat());
		return true;
	}

	/** The air above solid ground that is nearest to this height, or null. */
	static @Nullable BlockPos findGround(ServerLevel level, BlockPos start, int maxStep) {
		for (int step = 0; step <= maxStep; step++) {
			for (BlockPos pos : List.of(start.below(step), start.above(step))) {
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
					return pos;
				}
			}
		}

		return null;
	}

	/** Paintings and item frames count as somebody. Items and arrows don't mind. */
	private static boolean canGrowInto(ServerLevel level, BlockPos pos) {
		return level.isInWorldBounds(pos) && level.getBlockState(pos).isAir() && level.getEntities((Entity) null, new AABB(pos),
				entity -> !(entity instanceof ItemEntity) && !(entity instanceof ExperienceOrb) && !(entity instanceof Projectile)
						&& !entity.isSpectator()).isEmpty();
	}

	/** Every tick, for as long as he lives. */
	void tick(ServerLevel level) {
		if (this.stems.isEmpty()) {
			return;
		}

		long time = level.getGameTime();

		for (Iterator<Stem> all = this.stems.iterator(); all.hasNext();) {
			Stem stem = all.next();

			// He does it as soon as he can get there again.
			if (!level.isLoaded(stem.pos)) {
				continue;
			}

			if (!isStanding(level, stem)) {
				// Forgotten at once, because somebody could build something with stems of their own here.
				all.remove();
			} else if (time >= stem.end) {
				all.remove();
				level.destroyBlock(stem.pos, false);
			}
		}

		for (Tip tip : List.copyOf(this.tips)) {
			if (time < tip.next) {
				continue;
			}

			this.tips.remove(tip);
			Stem above = new Stem(tip.stem.pos.above(), tip.stem.end - WITHER_TICKS);

			// Unless it was cut down meanwhile.
			if (this.stems.contains(tip.stem) && grow(level, above) && tip.left > 1) {
				this.tips.add(new Tip(above, tip.left - 1, time + GROWTH_TICKS));
			}
		}
	}

	private static boolean isStanding(ServerLevel level, Stem stem) {
		return level.getBlockState(stem.pos).is(Blocks.MUSHROOM_STEM);
	}

	/** When he is gone nobody else would do it. */
	void takeAll(ServerLevel level) {
		List<Stem> left = List.copyOf(this.stems);
		forget();

		for (Stem stem : left) {
			if (isStanding(level, stem)) {
				level.destroyBlock(stem.pos, false);
			}
		}
	}

	void forget() {
		this.stems.clear();
		this.tips.clear();
	}

	void save(ValueOutput output) {
		if (!this.stems.isEmpty()) {
			output.store(KEY, Stem.CODEC.listOf(), List.copyOf(this.stems));
		}
	}

	void load(ValueInput input) {
		forget();
		input.read(KEY, Stem.CODEC.listOf()).ifPresent(saved -> saved.stream().limit(MAX).forEach(this.stems::add));
	}
}
