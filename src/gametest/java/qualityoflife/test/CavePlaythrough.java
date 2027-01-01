package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.FerriteCavePiece;

/** What is needed to play in the ferrite caves of a real world. */
abstract class CavePlaythrough extends Playthrough {
	private static final int RADIUS = 480;
	protected List<FerriteCavePiece> caves = List.of();
	/** Those that were shown already. */
	protected final List<FerriteCavePiece> seen = new ArrayList<>();

	protected void play(String seed, Runnable steps) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed(seed);
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			command("gamerule spawn_mobs false");
			command("gamerule advance_time false");
			command("weather clear");
			command("time set 6000");
			context.waitTicks(100);
			steps.run();
		}
	}

	protected void findCaves() {
		long time = System.nanoTime();
		caves = onServer(level -> Caves.in(Caves.world(level), 0, 0, RADIUS).stream().map(FerriteCavePiece::of).toList());
		Map<String, Integer> kinds = new HashMap<>();

		for (FerriteCavePiece cave : caves) {
			kinds.merge(Caves.size(cave), 1, Integer::sum);
			kinds.merge(cave.look().name(), 1, Integer::sum);
		}

		System.out.println("PLAYTHROUGH measured: " + caves.size() + " caves " + kinds + ", found after " + (System.nanoTime() - time) / 1000000 + " ms");
		check(caves.size() > 12, "Too few caves");
	}

	protected FerriteCavePiece next(CaveLook look, String size) {
		FerriteCavePiece cave = caves.stream().filter(one -> Caves.is(one, look, size) && !seen.contains(one)).findFirst().orElse(caves.getFirst());
		seen.add(cave);
		return cave;
	}

	/** With the command, as players do. */
	protected void teleport(FerriteCavePiece cave) {
		goTo(Level.OVERWORLD, cave.show().getX(), cave.show().getY() + 30, cave.show().getZ());
		server(level -> player().setGameMode(GameType.CREATIVE));
		command("execute as @p at @s run teleport ferrite_cave");
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		Vec3 feet = onServer(level -> player().position());
		System.out.println("PLAYTHROUGH measured: " + cave.look() + " at " + cave.show().toShortString() + ", the player came to " + feet + ", on " + onServer(level -> level.getBlockState(BlockPos.containing(feet).below())));
		// The way into an opening is long.
		check(feet.distanceTo(Vec3.atBottomCenterOf(cave.show())) < (cave.look() == CaveLook.OPENING ? 40.0 : 24.0), "The player is somewhere else");
	}
}
