package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.jspecify.annotations.Nullable;

/** Keeps all messages between the client and the server on their way for a while, like a slow connection does. */
public final class SlowConnection {
	private record Message(Connection connection, Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, int due) {
	}

	private static final Deque<Message> MESSAGES = new ArrayDeque<>();
	/** How often the server has put a player back to where it thinks they are. */
	static final AtomicInteger CORRECTIONS = new AtomicInteger();
	private static int delay;
	private static int time;
	private static boolean delivers;

	private SlowConnection() {
	}

	/** In ticks. */
	static synchronized void setDelay(int ticks) {
		delay = ticks;

		if (delay == 0) {
			deliver(Integer.MAX_VALUE);
		}
	}

	/** Called in every tick of the client. */
	static synchronized void tick() {
		time++;
		deliver(time);
	}

	private static void deliver(int until) {
		delivers = true;

		while (!MESSAGES.isEmpty() && MESSAGES.getFirst().due <= until) {
			Message message = MESSAGES.removeFirst();
			message.connection.send(message.packet, message.listener, message.flush);
		}

		delivers = false;
	}

	/** Whether this message has to wait. */
	public static synchronized boolean hold(Connection connection, Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush) {
		if (delivers) {
			return false;
		}

		if (packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket move) {
			System.out.println("PLAYTHROUGH sends " + move.getX(-1.0) + " " + move.getY(-1.0) + " " + move.getZ(-1.0) + " " + move.getYRot(-1.0F) + " " + move.getXRot(-1.0F) + " in tick " + time);
		}

		if (packet instanceof ClientboundPlayerPositionPacket) {
			CORRECTIONS.incrementAndGet();
		}

		if (delay == 0) {
			return false;
		}

		MESSAGES.add(new Message(connection, packet, listener, flush, time + delay));
		return true;
	}
}
