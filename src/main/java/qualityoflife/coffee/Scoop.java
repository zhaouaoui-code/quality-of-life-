package qualityoflife.coffee;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/**
 * Someone is panning, and everyone who sees them knows it from this. Only the server knows how much is left in a river, so it is the server that begins every scoop.
 * Each has another number, and water is where the pan goes in.
 */
public record Scoop(int number, Vec3 water) {
	/** From one scoop to the next. */
	public static final int TICKS = 50;
	/** The pan goes into the water, and comes up again with sand in it. */
	public static final int DIP_TICKS = 7;
	public static final int LIFT_TICKS = 16;
	/** By then the sand is out of the pan, and what stays is what was found. */
	public static final int FIND_TICKS = 44;

	public static final AttachmentType<Scoop> ATTACHMENT = AttachmentRegistry.create(QualityOfLife.id("scoop"), builder -> builder.syncWith(
			StreamCodec.<RegistryFriendlyByteBuf, Scoop, Integer, Vec3>composite(ByteBufCodecs.VAR_INT, Scoop::number, Vec3.STREAM_CODEC, Scoop::water, Scoop::new), AttachmentSyncPredicate.all()));

	/** What someone is doing with the pan in their hand, or null if they are not panning. */
	public static @Nullable Scoop of(Player player) {
		return player.isUsingItem() && player.getUseItem().getItem() instanceof PanItem ? player.getAttached(ATTACHMENT) : null;
	}
}
