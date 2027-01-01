package qualityoflife.katana;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/**
 * Whoever wears {@link PurestIronBoots} can jump off the water, twice. Their own client lifts them as soon as they press the key.
 * The server counts the jumps, takes the fall away, and lets the others see it. The jumps are back on solid ground, which both of
 * them notice, and after a while in the water, which the server tells the client.
 */
public final class WaterJumps {
	/** So many until they have to come back. */
	public static final int MOST = 2;
	/** How far the water can be below their feet: eight blocks, and the little that water is lower than a block. */
	public static final double REACH = 8.125;
	/** After this many ticks in the water both are back. */
	public static final int REST_TICKS = 60;
	/** What the splash is made of, together with the drops of the game. */
	public static final SimpleParticleType DROP = Registry.register(BuiltInRegistries.PARTICLE_TYPE, QualityOfLife.id("drop"), FabricParticleTypes.simple());
	/** The server may see the player or the water a little different. */
	private static final double ROOM = 1.0;

	/**
	 * @param jumps how many of them the player has used
	 * @param number the number of the last one that their client asked for
	 * @param rest for how many ticks they have been in the water since then
	 */
	private record Used(int jumps, int number, int rest) {
	}

	/** Who has used some and did not get them back yet. */
	private static final AttachmentType<Used> USED = AttachmentRegistry.create(QualityOfLife.id("water_jumps"));

	private WaterJumps() {
	}

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(WaterJumpRequest.TYPE, WaterJumpRequest.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WaterJumpsBack.TYPE, WaterJumpsBack.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WaterJumpSplash.TYPE, WaterJumpSplash.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(WaterJumpRequest.TYPE, (request, context) -> tryToJump(context.player(), request.number()));
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(WaterJumps::rest));
	}

	/** How many jumps they have left, as far as the server knows. */
	public static int left(ServerPlayer player) {
		Used used = player.getAttached(USED);
		return used == null ? MOST : MOST - used.jumps();
	}

	/** Called when a client says that its player jumped. Returns whether that was possible. */
	public static boolean tryToJump(ServerPlayer player, int number) {
		Used used = player.getAttachedOrElse(USED, new Used(0, 0, 0));
		double surface = findSurface(player, ROOM);

		if (used.jumps() >= MOST || Double.isNaN(surface)) {
			// Their client counts it all the same, and has to get it back.
			player.setAttached(USED, new Used(used.jumps(), number, used.rest()));
			return false;
		}

		player.setAttached(USED, new Used(used.jumps() + 1, number, 0));
		// It costs as much hunger as a jump from the ground, and counts as one.
		player.jumpFromGround();
		player.resetFallDistance();
		WaterJumpSplash splash = new WaterJumpSplash(player.position(), surface, used.jumps() > 0);

		for (ServerPlayer other : PlayerLookup.tracking(player)) {
			if (other != player && ServerPlayNetworking.canSend(other, WaterJumpSplash.TYPE)) {
				ServerPlayNetworking.send(other, splash);
			}
		}

		return true;
	}

	/** Called for everything that a client says about where its player is, as several messages can arrive within one tick. */
	public static void land(ServerPlayer player) {
		player.removeAttached(USED);
	}

	private static void rest(ServerPlayer player) {
		Used used = player.getAttached(USED);

		if (used == null) {
			return;
		}

		if (player.isPassenger()) {
			land(player);
		} else if (player.isInWater()) {
			if (used.rest() + 1 < REST_TICKS) {
				player.setAttached(USED, new Used(used.jumps(), used.number(), used.rest() + 1));
				return;
			}

			land(player);

			if (ServerPlayNetworking.canSend(player, WaterJumpsBack.TYPE)) {
				ServerPlayNetworking.send(player, new WaterJumpsBack(used.number()));
			}
		}
	}

	/**
	 * Finds the surface of the water that someone with the boots can jump off right now. They are in the air and it is the first thing
	 * below them, or they float in it and their head is out of it.
	 *
	 * @param room how much higher or lower than that they can be
	 * @return how high it is, or NaN
	 */
	public static double findSurface(Player player, double room) {
		if (!player.getItemBySlot(EquipmentSlot.FEET).is(PurestIronBoots.ITEM) || player.onGround() || player.isPassenger() || player.onClimbable()
				|| player.isFallFlying() || player.isSleeping() || player.getAbilities().flying || player.isSpectator() || !player.isAlive()) {
			return Double.NaN;
		}

		Level level = player.level();
		Vec3 feet = player.position();
		BlockPos.MutableBlockPos pos = player.blockPosition().mutable();

		if (feet.y < heightOfWater(level, pos)) {
			double head = feet.y + player.getBbHeight() + room;

			while (pos.getY() < head && level.getFluidState(pos.above()).is(FluidTags.WATER)) {
				pos.move(0, 1, 0);
			}

			double surface = heightOfWater(level, pos);
			return surface < head ? surface : Double.NaN;
		}

		// The game first looks at a point a thousandth of the way down. If that is in the water already, it takes it for the surface. So
		// this begins a little above the feet.
		BlockHitResult hit = level.clip(new ClipContext(feet.add(0.0, 0.01, 0.0), feet.subtract(0.0, REACH + room, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));

		// Something solid can stand in the water and reach out of it.
		return hit.getType() != HitResult.Type.MISS && Math.abs(hit.getLocation().y - heightOfWater(level, hit.getBlockPos())) < 0.001 ? hit.getLocation().y : Double.NaN;
	}

	/** Where the water in this block ends, or NaN if there is none. */
	private static double heightOfWater(Level level, BlockPos pos) {
		FluidState fluid = level.getFluidState(pos);
		return fluid.is(FluidTags.WATER) ? pos.getY() + fluid.getHeight(level, pos) : Double.NaN;
	}
}
