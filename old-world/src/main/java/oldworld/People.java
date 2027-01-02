package oldworld;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.config.PrepareSpawnTask;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Players without a computer of their own. They come and go in the same way as real ones, so the game loads and saves them. */
final class People {
	private static final Map<ServerGamePacketListenerImpl, EmbeddedChannel> CHANNELS = new HashMap<>();

	private People() {
	}

	static void initialize() {
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
				// Nobody is at the other end of the connection to do that.
				if (server.tickRateManager().runsNormally() && player.isAlive() && !player.hasDisconnected()) {
					player.doTick();
				}

				EmbeddedChannel channel = CHANNELS.get(player.connection);

				if (channel != null) {
					channel.runPendingTasks();
					channel.releaseOutbound();
				}
			}
		});
	}

	static ServerPlayer join(MinecraftServer server, String name) {
		GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
		PrepareSpawnTask spawn = new PrepareSpawnTask(server, new NameAndId(profile));
		spawn.start(packet -> { });
		server.managedBlock(spawn::tick);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		ServerPlayer player = spawn.spawnPlayer(connection, CommonListenerCookie.createInitial(profile, false));
		CHANNELS.put(player.connection, channel);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return player;
	}

	static ServerPlayer join(MinecraftServer server, String name, ServerLevel level, Vec3 pos) {
		ServerPlayer player = join(server, name);
		player.teleportTo(level, pos.x, pos.y, pos.z, java.util.Set.of(), 0.0F, 0.0F, true);
		// Otherwise the land would only follow when their game says that it knows the new place.
		level.getChunkSource().move(player);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return player;
	}

	static void leave(ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
		CHANNELS.remove(player.connection);
	}

	static void leaveAll(MinecraftServer server) {
		List.copyOf(server.getPlayerList().getPlayers()).forEach(People::leave);
	}

	static ServerPlayer find(MinecraftServer server, String name) {
		return server.getPlayerList().getPlayer(UUIDUtil.createOfflinePlayerUUID(name));
	}

	static float health(LivingEntity entity) {
		return Math.round(entity.getHealth() * 10.0F) / 10.0F;
	}
}
