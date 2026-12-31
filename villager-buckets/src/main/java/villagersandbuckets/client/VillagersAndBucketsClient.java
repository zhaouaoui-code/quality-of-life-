package villagersandbuckets.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import villagersandbuckets.ButtonPress;

public final class VillagersAndBucketsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientTickEvents.START_CLIENT_TICK.register(client -> ButtonPress.tick(client.options.keyUse.isDown()));
	}
}
