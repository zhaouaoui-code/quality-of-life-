package oldworld;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** Floors high up in the sky, where one thing stands beside the other: all blocks, chests with all items, and pens with all creatures. */
final class Gallery {
	/** Each thing exactly as it is, and nothing around it notices. */
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;
	/** In blocks, a multiple of a chunk. */
	static final int WIDTH = 128;
	private static final int PEN = 6;
	private static final int PEN_HEIGHT = 5;

	private final ServerLevel level;
	private final BlockPos corner;
	private final BlockState floor;
	private int y;
	private int next;

	Gallery(ServerLevel level, BlockPos corner, BlockState floor) {
		this.level = level;
		this.corner = corner;
		this.floor = floor;
		this.y = corner.getY();
	}

	static Land.Place place(String name, BlockPos corner) {
		ChunkPos chunk = ChunkPos.containing(corner);
		return new Land.Place(name, "overworld", chunk.x(), chunk.z(), chunk.x() + WIDTH / 16 - 1, chunk.z() + WIDTH / 16 - 1);
	}

	/** Goes on with a new floor above everything. */
	private void up(int by) {
		this.y += by;
		this.next = 0;
	}

	/** The corner of the next free square on this floor, with something to stand on. */
	private BlockPos square(int size) {
		int each = WIDTH / size;

		if (this.next >= each * each) {
			up(size);
		}

		BlockPos pos = this.corner.offset(this.next % each * size, 0, this.next / each * size).atY(this.y);
		this.next++;
		BlockPos.betweenClosed(pos, pos.offset(size - 1, 0, size - 1)).forEach(below -> this.level.setBlock(below, this.floor, QUIETLY));
		return pos.above();
	}

	/** A free place on the ground for whoever puts something down themselves. */
	BlockPos ground() {
		return square(2).below();
	}

	/** Each state of each block, and block entities with something in them. */
	int showBlocks(Predicate<Identifier> isWanted) {
		int count = 0;

		for (Identifier id : BuiltInRegistries.BLOCK.keySet().stream().filter(isWanted).sorted().toList()) {
			int number = 0;

			for (BlockState state : BuiltInRegistries.BLOCK.getValue(id).getStateDefinition().getPossibleStates()) {
				BlockPos pos = square(2);
				this.level.setBlock(pos, state, QUIETLY);
				fill(id, pos, number++);
				count++;
			}
		}

		up(8);
		return count;
	}

	private void fill(Identifier id, BlockPos pos, int number) {
		BlockEntity entity = this.level.getBlockEntity(pos);

		if (entity == null) {
			return;
		}

		if (id.getPath().equals("battery")) {
			load(entity, "{charge:" + number * 7919 % 336001 + "}");
		} else if (id.getPath().equals("pan")) {
			// In ticks of sun, and -1 is an empty place.
			load(entity, "{beans:[I;0,-1,11999,36000,71999,72000,108000,-1," + number + "],clock:2900L,time:" + this.level.getGameTime() + "L}");
		} else if (id.getPath().equals("french_press")) {
			load(entity, "{beans:[I;" + (number % 3 + 1) + (number % 2 == 0 ? "" : ",2") + "],brewed:" + number * 7 % 200 + "}");
		} else if (id.getPath().equals("thors_hammer")) {
			ItemStack hammer = Goods.parse(this.level.registryAccess(), number % 2 == 0 ? "{id:'quality_of_life:thors_hammer',components:{'minecraft:damage':" + number + "}}"
					: "{id:'quality_of_life:thors_hammer',components:{'quality_of_life:lightning_charge':{left:" + (number + 5) + ",full:1200}}}");
			entity.applyComponentsFromItemStack(number % 3 == 0 ? Goods.adorn(this.level.registryAccess(), hammer) : hammer);
		} else if (entity instanceof net.minecraft.world.Container container) {
			container.setItem(0, new ItemStack(net.minecraft.world.item.Items.BREAD, 3));
		}

		entity.setChanged();
	}

	private void load(BlockEntity entity, String saved) {
		entity.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, this.level.registryAccess(), Goods.parse(saved)));
	}

	/** Puts everything into chests, one after the other. */
	int showItems(List<ItemStack> stacks) {
		BaseContainerBlockEntity chest = null;
		int slot = 0;

		for (ItemStack stack : stacks) {
			if (chest == null || slot == chest.getContainerSize()) {
				BlockPos pos = square(2);
				this.level.setBlock(pos, (this.next % 3 == 0 ? Blocks.BARREL : this.next % 3 == 1 ? Blocks.CHEST : Blocks.SHULKER_BOX).defaultBlockState(), QUIETLY);
				chest = (BaseContainerBlockEntity) this.level.getBlockEntity(pos);
				slot = 0;
			}

			chest.setItem(slot++, stack.copy());
		}

		up(8);
		return stacks.size();
	}

	/** Each creature as it comes, with a name and hurt and angry, and on a lead. Or else everything that flies, which just hangs in the air. */
	int showCreatures(Predicate<Identifier> isWanted, LivingEntity victim, boolean areAlive) {
		int count = 0;

		for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(isWanted).sorted().toList()) {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(id);

			// The shroomlord needs room, and has a place of his own.
			if (!type.canSerialize() || id.getPath().equals("shroomlord") || type.create(this.level, EntitySpawnReason.LOAD) instanceof LivingEntity != areAlive) {
				continue;
			}

			Entity entity = add(type, pen());
			count++;

			if (entity instanceof Mob mob) {
				hurt((Mob) add(type, pen()), victim);
				count++;

				if (mob.canBeLeashed()) {
					BlockPos pen = pen();
					leash((Mob) add(type, pen), pen);
					count++;
				}
			} else if (entity instanceof Projectile projectile) {
				projectile.setOwner(victim);
				projectile.setDeltaMovement(0.1, 0.05, 0.0);
			}
		}

		up(8);

		return count;
	}

	/** Creatures of the game itself that the mod changes, and one of each kind of worker. */
	int showOthers(LivingEntity victim) {
		List<EntityType<? extends Mob>> types = List.of(EntityTypes.GOAT, EntityTypes.BEE, EntityTypes.HOGLIN, EntityTypes.IRON_GOLEM, EntityTypes.SHULKER, EntityTypes.PIGLIN, EntityTypes.STRIDER);

		for (EntityType<? extends Mob> type : types) {
			add(type, pen());
			hurt(add(type, pen()), victim);
		}

		return types.size() * 2 + showWorkers(id -> true);
	}

	/** One villager for each kind of work, who has done it for a while. */
	int showWorkers(Predicate<Identifier> isWanted) {
		List<Identifier> names = BuiltInRegistries.VILLAGER_PROFESSION.keySet().stream().filter(isWanted).sorted().toList();

		for (Identifier name : names) {
			Holder<VillagerProfession> profession = BuiltInRegistries.VILLAGER_PROFESSION.get(name).orElseThrow();
			BlockPos pen = pen();
			Villager villager = add(EntityTypes.VILLAGER, pen);
			villager.setVillagerData(villager.getVillagerData().withProfession(profession).withLevel(3));
			villager.setVillagerXp(75);
			villager.setCustomName(Component.literal("Old " + name.getPath()));
			villager.getOffers();
			BuiltInRegistries.POINT_OF_INTEREST_TYPE.listElements().filter(type -> profession.value().heldJobSite().test(type)).findFirst()
					.ifPresent(type -> this.level.setBlock(pen, type.value().matchingStates().iterator().next(), Block.UPDATE_ALL));
		}

		return names.size();
	}

	Goat showGoat() {
		return add(EntityTypes.GOAT, pen());
	}

	/** A cage that nothing gets out of. */
	private BlockPos pen() {
		BlockPos inside = square(PEN).offset(1, 0, 1);

		for (BlockPos pos : BlockPos.betweenClosed(inside.offset(-1, 0, -1), inside.offset(PEN - 2, PEN_HEIGHT - 1, PEN - 2))) {
			boolean isWall = pos.getX() < inside.getX() || pos.getZ() < inside.getZ() || pos.getX() > inside.getX() + PEN - 3 || pos.getZ() > inside.getZ() + PEN - 3
					|| pos.getY() == inside.getY() + PEN_HEIGHT - 1;

			if (isWall) {
				this.level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), QUIETLY);
			}
		}

		return inside;
	}

	private <T extends Entity> T add(EntityType<T> type, BlockPos pen) {
		T entity = type.create(this.level, EntitySpawnReason.COMMAND);
		entity.snapTo(pen.getX() + 2.0, pen.getY() + (entity instanceof LivingEntity ? 0.0 : 1.5), pen.getZ() + 2.0, 90.0F, 0.0F);

		if (entity instanceof Mob mob) {
			mob.finalizeSpawn(this.level, this.level.getCurrentDifficultyAt(pen), EntitySpawnReason.COMMAND, null);
			mob.setPersistenceRequired();
		}

		this.level.addFreshEntity(entity);
		return entity;
	}

	private static void hurt(Mob mob, LivingEntity victim) {
		mob.setCustomName(Component.literal("My " + mob.getType().toShortString()));
		mob.setHealth(mob.getMaxHealth() * 0.6F);
		mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100000, 0));
		mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 9000, 1));
		BuiltInRegistries.MOB_EFFECT.listElements().filter(effect -> Goods.isOurs(effect.key().identifier())).forEach(effect -> mob.addEffect(new MobEffectInstance(effect, 7000, 0)));
		mob.setTarget(victim);

		if (mob instanceof NeutralMob neutral) {
			neutral.setPersistentAngerTarget(EntityReference.of(victim));
			neutral.startPersistentAngerTimer();
		}
	}

	private void leash(Mob mob, BlockPos pen) {
		this.level.setBlock(pen, Blocks.OAK_FENCE.defaultBlockState(), QUIETLY);
		LeashFenceKnotEntity knot = new LeashFenceKnotEntity(this.level, pen);
		this.level.addFreshEntity(knot);
		mob.setLeashedTo(knot, true);
	}

	static List<Vec3> spots(BlockPos middle, int count, double radius) {
		List<Vec3> spots = new ArrayList<>();

		for (int i = 0; i < count; i++) {
			double angle = Math.PI * 2.0 * i / count;
			spots.add(Vec3.atBottomCenterOf(middle).add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius));
		}

		return spots;
	}
}
