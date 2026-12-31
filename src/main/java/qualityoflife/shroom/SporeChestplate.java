package qualityoflife.shroom;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.TrailParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;
import qualityoflife.QualityOfLife;

/**
 * Gives its wearer a random good effect when they are about to die, and another one when they are even closer to it.
 * Each of these two steps helps once, and then it has to recover, so nobody can go up and down and never die.
 */
public final class SporeChestplate {
	/** How long it takes at least until a step can help again: a minute. */
	public static final int RECOVERY_TICKS = 60 * 20;
	/** How many percent of the time it is instant health. */
	private static final int INSTANT_HEALTH_CHANCE = 2;

	/** How long the spores fly around the wearer. */
	private static final int SWIRL_TICKS = 24;
	private static final int SWIRL_ARMS = 2;
	/** Of the way around the wearer, in each tick. */
	private static final double SWIRL_SPEED = 1.0 / 14.0;
	private static final double SWIRL_RADIUS = 0.85;
	/** How long each spore flies. */
	private static final int SPORE_TICKS = 9;

	/** What helped a player, for each step that has not recovered yet. It stays with them, whatever they wear, until they die. */
	private static final AttachmentType<Map<Step, Given>> GIVEN = AttachmentRegistry.createPersistent(QualityOfLife.id("spore_chestplate_help"),
			Codec.unboundedMap(Step.CODEC, Given.CODEC));

	/** Below how much health it helps. A heart is 2. */
	public enum Step implements StringRepresentable {
		FIRST("first", 4.0F),
		SECOND("second", 2.0F);

		static final Codec<Step> CODEC = StringRepresentable.fromEnum(Step::values);

		public final float health;
		private final String name;

		Step(String name, float health) {
			this.name = name;
			this.health = health;
		}

		@Override
		public String getSerializedName() {
			return this.name;
		}
	}

	/**
	 * The effects, for how long, and how often one of them is chosen, out of a hundred. All of them are of the first level, and
	 * short, because armor of diamond and netherite has to stay worth having.
	 */
	public enum Help implements StringRepresentable {
		SPEED("speed", MobEffects.SPEED, 6 * 20, 28),
		REGENERATION("regeneration", MobEffects.REGENERATION, 5 * 20, 27),
		RESISTANCE("resistance", MobEffects.RESISTANCE, 4 * 20, 20),
		STRENGTH("strength", MobEffects.STRENGTH, 5 * 20, 14),
		ABSORPTION("absorption", MobEffects.ABSORPTION, 8 * 20, 9),
		/** Not one of the others, because it has to stay rare even when there is little else to choose from. */
		INSTANT_HEALTH("instant_health", MobEffects.INSTANT_HEALTH, 0, 0);

		static final Codec<Help> CODEC = StringRepresentable.fromEnum(Help::values);

		public final Holder<MobEffect> effect;
		private final String name;
		private final int ticks;
		private final int weight;

		Help(String name, Holder<MobEffect> effect, int ticks, int weight) {
			this.name = name;
			this.effect = effect;
			this.ticks = ticks;
			this.weight = weight;
		}

		private void give(ServerLevel level, ServerPlayer player) {
			if (this.ticks == 0) {
				this.effect.value().applyInstantaneousEffect(level, null, null, player, 0, 1.0);
			} else {
				player.addEffect(new MobEffectInstance(this.effect, this.ticks));
			}
		}

		/** Whether it would change nothing, because the player already has it for as long. No level is lower than ours. */
		private boolean isUselessFor(ServerPlayer player) {
			MobEffectInstance current = player.getEffect(this.effect);
			return current != null && !current.endsWithin(this.ticks - 1);
		}

		@Override
		public String getSerializedName() {
			return this.name;
		}
	}

	/**
	 * What a step gave, at which game time, and whether the wearer has got above its health since then. Both the time and
	 * the health are needed for the step to help again.
	 */
	private record Given(Help help, long time, boolean gotBetter) {
		static final Codec<Given> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Help.CODEC.fieldOf("effect").forGetter(Given::help),
				Codec.LONG.fieldOf("time").forGetter(Given::time),
				Codec.BOOL.fieldOf("got_better").forGetter(Given::gotBetter)
		).apply(instance, Given::new));

		boolean isOver(long now) {
			// The clock of another world, to which someone moved with all their things, may be behind.
			return this.gotBetter && (now >= this.time + RECOVERY_TICKS || now < this.time);
		}
	}

	private SporeChestplate() {
	}

	static void initialize() {
		// Not only after damage, because there are other ways to lose health, and someone may put it on when it is almost too late.
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(SporeChestplate::update));
	}

	/** Once in each tick. */
	public static void update(ServerPlayer player) {
		// If they died of the hit that broke it, it goes where all their things go.
		if (BrokenItems.isBroken(player.getItemBySlot(EquipmentSlot.CHEST)) && player.isAlive()) {
			BrokenItems.takeOff(player, EquipmentSlot.CHEST);
		}

		// Without it the steps wait. What it gave before goes on.
		boolean canHelp = player.getItemBySlot(EquipmentSlot.CHEST).is(Shrooms.SPORE_CHESTPLATE);
		Map<Step, Given> given = player.getAttachedOrElse(GIVEN, Map.of());

		// That is all for almost everybody.
		if (!canHelp && given.isEmpty() || !player.isAlive()) {
			return;
		}

		ServerLevel level = player.level();
		long now = level.getGameTime();
		// Looked at once, so that the help of the first step doesn't keep the second one from helping.
		float health = player.getHealth();
		Map<Step, Given> next = recover(given, health, now);

		if (canHelp && !player.getAbilities().invulnerable) {
			for (Step step : Step.values()) {
				if (health < step.health && !next.containsKey(step)) {
					next = with(next, step, new Given(help(level, player, step, next), now, false));
				}
			}
		}

		if (!next.equals(given)) {
			player.setAttached(GIVEN, next.isEmpty() ? null : next);
		}

		next.forEach((step, last) -> {
			if (now - last.time >= 0 && now - last.time < SWIRL_TICKS) {
				swirl(level, player, step, last.help, (int) (now - last.time));
			}
		});
	}

	/** Forgets the steps that can help again. */
	private static Map<Step, Given> recover(Map<Step, Given> given, float health, long now) {
		Map<Step, Given> next = given;

		for (Step step : Step.values()) {
			Given last = next.get(step);

			if (last == null) {
				continue;
			}

			if (!last.gotBetter && health >= step.health) {
				last = new Given(last.help, last.time, true);
				next = with(next, step, last);
			}

			if (last.isOver(now)) {
				next = with(next, step, null);
			}
		}

		return next;
	}

	/** What is attached to a player must not be changed, so this makes another one. */
	private static Map<Step, Given> with(Map<Step, Given> given, Step step, @Nullable Given last) {
		Map<Step, Given> next = new EnumMap<>(Step.class);
		next.putAll(given);

		if (last == null) {
			next.remove(step);
		} else {
			next.put(step, last);
		}

		return next;
	}

	private static Help help(ServerLevel level, ServerPlayer player, Step step, Map<Step, Given> given) {
		Given other = given.get(step == Step.FIRST ? Step.SECOND : Step.FIRST);
		Help help = choose(player, other == null ? null : other.help, player.getRandom());
		help.give(level, player);
		// Both at once make a chord.
		level.playSound(null, player.getX(), player.getY(), player.getZ(), Shrooms.CHESTPLATE_HELP, SoundSource.PLAYERS, 1.0F, step == Step.FIRST ? 1.0F : 1.2F);
		return help;
	}

	/** Never what the other step gave, and nothing that the player already has, if there is anything else. */
	public static Help choose(ServerPlayer player, @Nullable Help other, RandomSource random) {
		if (other != Help.INSTANT_HEALTH && random.nextInt(100) < INSTANT_HEALTH_CHANCE) {
			return Help.INSTANT_HEALTH;
		}

		List<Help> choices = new ArrayList<>(List.of(Help.values()));
		choices.remove(Help.INSTANT_HEALTH);
		choices.remove(other);
		List<Help> useful = choices.stream().filter(help -> !help.isUselessFor(player)).toList();

		if (!useful.isEmpty()) {
			choices = useful;
		}

		int number = random.nextInt(choices.stream().mapToInt(help -> help.weight).sum());

		for (Help help : choices) {
			number -= help.weight;

			if (number < 0) {
				return help;
			}
		}

		return choices.getLast();
	}

	/** Glowing spores that fly around the wearer from the feet to the head, wherever they run. Everybody near sees them. */
	private static void swirl(ServerLevel level, ServerPlayer player, Step step, Help help, int age) {
		double height = player.getBbHeight() * age / SWIRL_TICKS;
		// Those of the other step fly between them.
		double turn = age * SWIRL_SPEED + step.ordinal() * 0.5 / SWIRL_ARMS;

		for (int arm = 0; arm < SWIRL_ARMS; arm++) {
			double start = turn + (double) arm / SWIRL_ARMS;
			Vec3 from = around(player, start, height);
			Vec3 to = around(player, start + SPORE_TICKS * SWIRL_SPEED * 0.35, height + 0.35);
			level.sendParticles(new TrailParticleOption(to, help.effect.value().getColor(), SPORE_TICKS + player.getRandom().nextInt(6)), from.x, from.y, from.z, 1, 0.03, 0.03, 0.03, 0.0);
		}
	}

	private static Vec3 around(ServerPlayer player, double turn, double height) {
		return player.position().add(Math.cos(turn * Math.TAU) * SWIRL_RADIUS, height, Math.sin(turn * Math.TAU) * SWIRL_RADIUS);
	}
}
