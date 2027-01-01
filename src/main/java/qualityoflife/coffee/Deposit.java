package qualityoflife.coffee;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.jspecify.annotations.Nullable;

/** The gold and iron that rivers bring from the land around them. If a river is equally far away from two of them, the first one counts. */
public enum Deposit {
	MESA(Metal.GOLD_NUGGET, Metal.GOLD_INGOT, 4, 2, 0, 32),
	DESERT(Metal.GOLD_NUGGET, Metal.GOLD_INGOT, 8, 1, 0, 32),
	/** They are high up in the mountains, so few rivers come nearer. */
	CHERRY_GROVE(Metal.IRON_NUGGET, Metal.IRON_INGOT, 4, 2, 8, 64),
	PALE_GARDEN(Metal.IRON_NUGGET, Metal.IRON_INGOT, 8, 1, 16, 64);

	/** One in this many scoops has an ingot in it, everywhere. */
	public static final int INGOT_ODDS = 300;
	private static final int MOST_REACH = 64;
	private static final int STEP = 8;
	static final int DIRECTIONS = 16;
	/** Caves can be biomes of their own, so this far above is looked at too. */
	private static final int[] HEIGHTS = {0, 64};

	private final Metal nugget;
	private final Metal ingot;
	/** One in this many scoops has nuggets in it. */
	public final int odds;
	/** As many nuggets can be in one scoop. */
	public final int most;
	/** One in this many has ferrite dust in it, no matter what else. 0 if there is none. */
	public final int dustOdds;
	/** How far a river can be from the land that this comes from. */
	private final int reach;

	Deposit(Metal nugget, Metal ingot, int odds, int most, int dustOdds, int reach) {
		this.nugget = nugget;
		this.ingot = ingot;
		this.odds = odds;
		this.most = most;
		this.dustOdds = dustOdds;
		this.reach = reach;
	}

	public boolean isIron() {
		return this.nugget == Metal.IRON_NUGGET;
	}

	/** What the river brings here, or null if this is no river or has nothing. This never loads any land. */
	public static @Nullable Deposit at(Level level, BlockPos pos) {
		if (!RiverWater.isRiver(level, pos)) {
			return null;
		}

		// The edges of a river can already belong to the land beside it.
		Deposit here = of(level.getBiome(pos));

		if (here != null) {
			return here;
		}

		for (int distance = STEP; distance <= MOST_REACH; distance += STEP) {
			Deposit nearest = null;

			for (int i = 0; i < DIRECTIONS; i++) {
				BlockPos near = around(pos, distance, i);

				for (int height : HEIGHTS) {
					Deposit deposit = of(biomeAt(level, near.above(height)));

					if (deposit != null && distance <= deposit.reach && (nearest == null || deposit.compareTo(nearest) < 0)) {
						nearest = deposit;
					}
				}
			}

			if (nearest != null) {
				return nearest;
			}
		}

		return null;
	}

	static BlockPos around(BlockPos pos, int distance, int direction) {
		double angle = direction * Math.TAU / DIRECTIONS;
		return pos.offset((int) Math.round(distance * Math.cos(angle)), 0, (int) Math.round(distance * Math.sin(angle)));
	}

	/** Without the blur at the borders of biomes. */
	static Holder<Biome> biomeAt(Level level, BlockPos pos) {
		return level.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
	}

	static @Nullable Deposit of(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_BADLANDS) ? MESA : biome.is(Biomes.DESERT) ? DESERT : biome.is(Biomes.CHERRY_GROVE) ? CHERRY_GROVE : biome.is(Biomes.PALE_GARDEN) ? PALE_GARDEN : null;
	}

	/** What one scoop has in it, which is nothing most of the time. */
	public List<Find> sift(RandomSource random) {
		List<Find> finds = new ArrayList<>();

		if (this.dustOdds > 0 && random.nextInt(this.dustOdds) == 0) {
			finds.add(new Find(Metal.FERRITE_DUST, 1));
		}

		if (random.nextInt(INGOT_ODDS) == 0) {
			finds.add(new Find(this.ingot, 1));
		} else if (random.nextInt(this.odds) == 0) {
			finds.add(new Find(this.nugget, 1 + random.nextInt(this.most)));
		}

		return finds;
	}

	public record Find(Metal metal, int count) {
	}
}
