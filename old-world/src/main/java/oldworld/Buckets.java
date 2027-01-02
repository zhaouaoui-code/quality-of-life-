package oldworld;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.EntityHitResult;

/** Villagers in buckets: those of the small mod "Villagers and Buckets", which many players have as well, and the older ones that the big mod still empties. */
final class Buckets {
	/** What the villagers in buckets were like. */
	static final String CARRIED = "carried.nbt";
	static final String CARRIER = "Carrier";
	/** Where somebody stands, and that they were put down by a player. */
	private static final List<String> PLACE = List.of("Pos", "Rotation", "Motion", "OnGround", "fall_distance", "VillagerDataFinalized", "UUID", "Air", "PersistenceRequired");

	private Buckets() {
	}

	static boolean arePresent() {
		return FabricLoader.getInstance().isModLoaded("villagers_and_buckets");
	}

	private static boolean isFull(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("villager_bucket");
	}

	/** Uses an empty bucket on a villager. Returns what they were like before. */
	static CompoundTag pickUp(ServerPlayer player, Villager villager) {
		CompoundTag before = Snapshot.save(villager);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		UseEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, villager, new EntityHitResult(villager));
		ItemStack bucket = player.getMainHandItem();
		Report.check(isFull(bucket) && villager.isRemoved(), "\"" + villager.getDisplayName().getString() + "\" is in a bucket", "the player holds " + bucket);
		return before;
	}

	/** Empties the bucket in their hand, and compares who comes out with who went in. */
	private static void putDown(ServerPlayer player, BlockPos ground, CompoundTag before) {
		ItemStack bucket = player.getMainHandItem();
		String name = bucket.getHoverName().getString();
		List<Villager> there = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(6.0));
		Fill.use(player, ground, bucket);
		List<Villager> added = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(6.0), villager -> !there.contains(villager));
		Report.check(added.size() == 1 && player.getMainHandItem().is(Items.BUCKET), "the bucket \"" + name + "\" is empty again", added.size() + " villagers came out of it, and the player holds " + player.getMainHandItem());

		if (added.size() == 1) {
			CompoundTag after = Snapshot.save(added.getFirst());
			CompoundTag compared = before.copy();
			PLACE.forEach(compared::remove);
			PLACE.forEach(after::remove);
			Report.differences("who came out of \"" + name + "\"", Differences.between(name, "villager", compared, after), true);
		}
	}

	/** One from the time when the buckets were a part of the big mod. */
	static CompoundTag fillOldOne(ServerPlayer player, Villager villager) {
		CompoundTag before = Snapshot.save(villager);
		ItemStack bucket = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(Goods.MOD, "villager_bucket")));
		CompoundTag inside = before.copy();
		PLACE.forEach(inside::remove);
		inside.remove("id");
		bucket.set(DataComponents.CUSTOM_DATA, CustomData.of(inside));
		player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
		villager.discard();
		return before;
	}

	static void carry(ServerPlayer player, Villager villager) {
		BlockPos ground = villager.blockPosition().below();
		CompoundTag before = pickUp(player, villager);
		Fill.move(player, ground.above());
		putDown(player, ground, before);
	}

	/** Those that the old version filled. */
	static void emptyOld(MinecraftServer server) {
		ServerPlayer player = People.join(server, CARRIER);
		CompoundTag carried = Snapshot.read(file()).all();
		int slot = 0;

		for (String number : carried.keySet()) {
			player.getInventory().setSelectedSlot(Integer.parseInt(number));
			BlockPos ground = player.blockPosition().offset(slot++ - 2, -1, 1);
			putDown(player, ground, carried.getCompoundOrEmpty(number));
		}

		if (arePresent()) {
			List<Villager> farmers = new ArrayList<>();
			server.overworld().getAllEntities().forEach(entity -> {
				if (entity instanceof Villager villager && villager.hasCustomName() && villager.getCustomName().getString().equals("Old farmer")) {
					farmers.add(villager);
				}
			});
			carry(player, farmers.getFirst());
		}
	}

	static Path file() {
		return OldWorld.FILES.resolve(CARRIED);
	}
}
