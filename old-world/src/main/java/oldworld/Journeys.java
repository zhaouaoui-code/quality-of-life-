package oldworld;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/** Somebody in the middle of old land looks for everything that is new, with the commands that are there for that. */
final class Journeys {
	private Journeys() {
	}

	static void add(MinecraftServer server, Steps steps) {
		steps.then("old buckets", () -> Buckets.emptyOld(server));
		steps.then("traveller", () -> People.join(server, "Traveller", server.overworld(), new Vec3(8.5, 320.0, 8.5)));

		for (Holder.Reference<Structure> structure : server.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(key -> Goods.isOurs(key.key().identifier())).toList()) {
			String name = structure.key().identifier().getPath();
			steps.then("teleport " + name, () -> travel(server, name, structure.value()));
			steps.idle(20);

			if (name.equals("cafe")) {
				steps.then("barista", () -> meet(server));
			}
		}
	}

	private static void travel(MinecraftServer server, String name, Structure structure) {
		ServerPlayer player = People.find(server, "Traveller");
		Land.Place old = Land.read(OldWorld.FILES.resolve(Fill.PLACES)).stream().filter(place -> place.name().endsWith(name + "_through")).findFirst()
				.orElse(Land.read(OldWorld.FILES.resolve(Fill.PLACES)).getFirst());
		player.teleportTo(old.maxX() * 16 + 8.5, 120.0, (old.minZ() + old.maxZ()) * 8 + 8.5);
		List<String> answers = new ArrayList<>();
		CommandSource listener = new CommandSource() {
			@Override
			public void sendSystemMessage(Component message) {
				answers.add(message.getString());
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		};
		Vec3 before = player.position();
		long start = System.nanoTime();
		server.getCommands().performPrefixedCommand(Fill.operator(player).withSource(listener), "teleport " + name);
		long time = (System.nanoTime() - start) / 1_000_000;
		BlockPos pos = player.blockPosition();
		StructureStart near = findNear(server.overworld(), pos, structure);
		boolean isThere = near != null;
		Report.check(isThere && player.position().distanceTo(before) > 1.0, "\"/teleport " + name + "\" out of old land",
				"the player is at " + pos.toShortString() + ", and the answer was " + answers);
		Report.measured("\"/teleport " + name + "\" took " + time + " ms, over " + Math.round(player.position().distanceTo(before)) + " blocks: " + answers);

		if (isThere) {
			Land.hold(server.overworld(), Land.chunksOf(near.getBoundingBox()));
			Report.check(player.level().noCollision(player) && !player.level().getBlockState(pos.below()).isAir() || player.isInWater(), "there is a good place to stand for " + name,
					"at " + pos.toShortString() + " in " + player.level().getBlockState(pos) + " on " + player.level().getBlockState(pos.below()));
		}
	}

	private static StructureStart findNear(ServerLevel level, BlockPos pos, Structure structure) {
		ChunkPos middle = ChunkPos.containing(pos);

		for (int x = middle.x() - 4; x <= middle.x() + 4; x++) {
			for (int z = middle.z() - 4; z <= middle.z() + 4; z++) {
				StructureStart start = Borders.start(level, new ChunkPos(x, z), structure);

				if (start != null && start.getBoundingBox().inflatedBy(24).isInside(pos)) {
					return start;
				}
			}
		}

		return null;
	}

	/** Who works in the café. With the small mod they can be carried away like every villager. */
	private static void meet(MinecraftServer server) {
		ServerPlayer player = People.find(server, "Traveller");
		List<Villager> baristas = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(24.0), villager -> villager.getVillagerData().profession().is(key -> key.identifier().getPath().equals("barista")));
		Report.check(baristas.size() == 1, "a barista works in the café", "there are " + baristas.size());

		if (Buckets.arePresent()) {
			baristas.forEach(barista -> Buckets.carry(player, barista));
		}
	}
}
