package qualityoflife.coffee;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

/** The gold and iron that is in sand and gravel. If a river is equally far away from two of them, the first one counts. */
public enum Deposit {
	MESA(Metal.GOLD_NUGGET, Metal.GOLD_INGOT, 4, 2),
	DESERT(Metal.GOLD_NUGGET, Metal.GOLD_INGOT, 8, 1),
	CHERRY_GROVE(Metal.IRON_NUGGET, Metal.IRON_INGOT, 4, 2);

	/** One in this many blocks has an ingot in it, everywhere. */
	public static final int INGOT_ODDS = 300;
	/** And one in this many has ferrite dust in it where there is iron, no matter what else. */
	public static final int DUST_ODDS = 10;
	/** How far a river can be from the desert or mesa that its gold comes from. */
	private static final int GOLD_REACH = 32;
	/** Cherry groves are high up in the mountains, so few rivers come nearer. */
	private static final int IRON_REACH = 64;
	private static final int STEP = 8;
	private static final int DIRECTIONS = 16;
	/** Caves can be biomes of their own, so this far above is looked at too. */
	private static final int[] HEIGHTS = {0, 64};

	private final Metal nugget;
	private final Metal ingot;
	/** One in this many blocks has nuggets in it. */
	public final int odds;
	/** As many nuggets can be in one block. */
	public final int most;

	Deposit(Metal nugget, Metal ingot, int odds, int most) {
		this.nugget = nugget;
		this.ingot = ingot;
		this.odds = odds;
		this.most = most;
	}

	/** What is in the sand and gravel here, or null. This never loads any land. */
	public static @Nullable Deposit at(Level level, BlockPos pos) {
		Holder<Biome> biome = level.getBiome(pos);

		if (!biome.is(BiomeTags.IS_RIVER)) {
			// There is no iron in the groves themselves.
			Deposit deposit = of(biome);
			return deposit == CHERRY_GROVE ? null : deposit;
		}

		for (int distance = STEP; distance <= IRON_REACH; distance += STEP) {
			Deposit nearest = null;

			for (int i = 0; i < DIRECTIONS; i++) {
				double angle = i * Math.TAU / DIRECTIONS;
				int x = QuartPos.fromBlock(pos.getX() + (int) Math.round(distance * Math.cos(angle)));
				int z = QuartPos.fromBlock(pos.getZ() + (int) Math.round(distance * Math.sin(angle)));

				for (int height : HEIGHTS) {
					Deposit deposit = of(level.getNoiseBiome(x, QuartPos.fromBlock(pos.getY() + height), z));

					if (deposit != null && (deposit == CHERRY_GROVE || distance <= GOLD_REACH) && (nearest == null || deposit.compareTo(nearest) < 0)) {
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

	private static @Nullable Deposit of(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_BADLANDS) ? MESA : biome.is(Biomes.DESERT) ? DESERT : biome.is(Biomes.CHERRY_GROVE) ? CHERRY_GROVE : null;
	}

	/** Players don't know the land that is further away than they see, so near a river only the server can be sure that there is nothing. */
	static boolean canBeTooFarToSee(Level level, BlockPos pos) {
		if (!level.isClientSide() || !level.getBiome(pos).is(BiomeTags.IS_RIVER)) {
			return false;
		}

		for (int x = SectionPos.blockToSectionCoord(pos.getX() - IRON_REACH); x <= SectionPos.blockToSectionCoord(pos.getX() + IRON_REACH); x++) {
			for (int z = SectionPos.blockToSectionCoord(pos.getZ() - IRON_REACH); z <= SectionPos.blockToSectionCoord(pos.getZ() + IRON_REACH); z++) {
				if (level.getChunk(x, z, ChunkStatus.BIOMES, false) == null) {
					return true;
				}
			}
		}

		return false;
	}

	/** What one of the blocks has in it, which is nothing most of the time. */
	public List<Find> sift(RandomSource random) {
		List<Find> finds = new ArrayList<>();

		if (this == CHERRY_GROVE && random.nextInt(DUST_ODDS) == 0) {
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
