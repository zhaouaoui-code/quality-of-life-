package qualityoflife.coffee;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the beans in a pan and dries them, or the metal that someone found with it. It reads the clock of its dimension instead of counting ticks, so it doesn't matter
 * whether someone slept through the night or whether the pan was loaded.
 */
public class PanBlockEntity extends BlockEntity {
	/** Three rows of three. */
	public static final int PLACES = 9;
	private static final int TICKS_PER_DAY = 24000;
	private static final int LOOK_INTERVAL = 20;
	private static final int EMPTY = -1;
	/** The pans of a new café have no time yet. Their berries only start to dry when someone comes there for the first time. */
	private static final int NEVER = -1;
	/** While the button is held, a click comes every 4 ticks. */
	private static final int HELD_TICKS = 5;

	private static final String BEANS_KEY = "beans";
	private static final String CLOCK_KEY = "clock";
	private static final String TIME_KEY = "time";
	private static final String METAL_KEY = "metal";

	/** For how many ticks each bean was in the sun. */
	private final int[] beans = new int[PLACES];
	/** It is taken out before anything else can be put in. */
	private @Nullable PanMetal metal;
	/** What the clock showed when it looked at the sun for the last time. */
	private long clock;
	/** When that was. Unlike the clock nobody can change this. */
	private long time = NEVER;
	private boolean rained;
	private long lastClick = -HELD_TICKS - 1;
	private boolean lastClickPutIn;

	public PanBlockEntity(BlockPos pos, BlockState state) {
		super(Coffee.PAN_ENTITY, pos, state);
		Arrays.fill(this.beans, EMPTY);
	}

	/** What lies in one of the places, or null. */
	public @Nullable Roast get(int place) {
		return this.beans[place] == EMPTY ? null : Roast.after(this.beans[place]);
	}

	public @Nullable PanMetal getMetal() {
		return this.metal;
	}

	boolean isEmpty() {
		return this.metal == null && longest() == EMPTY;
	}

	boolean hasRoom() {
		return Arrays.stream(this.beans).anyMatch(bean -> bean == EMPTY);
	}

	/** The bean that was in the sun for the longest time decides. */
	@Nullable Roast strongest() {
		return longest() == EMPTY ? null : Roast.after(longest());
	}

	private int longest() {
		return Arrays.stream(this.beans).max().orElse(EMPTY);
	}

	/** How many more ticks of sun until the first bean is roasted. */
	int sunUntilRoasted() {
		return Roast.LIGHT.sun() - longest();
	}

	/** Brings the beans up to date, because they may have been drying for longer than they show. Returns whether the click counts: holding the button goes on putting in, but it never takes out, or beans would go in and out. */
	boolean click(ServerLevel level, boolean putsIn) {
		look(level);
		boolean held = level.getGameTime() - this.lastClick <= HELD_TICKS;
		this.lastClick = level.getGameTime();

		if (held && !(putsIn && this.lastClickPutIn)) {
			return false;
		}

		this.lastClickPutIn = putsIn;
		return true;
	}

	/** Whoever holds the button a bit too long while they place a pan doesn't empty it at once. */
	void wasPlaced() {
		this.lastClick = this.level.getGameTime();
	}

	/** Only if there is room. */
	void put(Roast roast) {
		for (int i = 0; i < PLACES; i++) {
			if (this.beans[i] == EMPTY) {
				this.beans[i] = roast.sun();
				break;
			}
		}

		showChange();
	}

	/** Takes out everything that is at least this strong, a stack for each roast. */
	List<ItemStack> takeOut(Roast weakest) {
		int[] counts = new int[Roast.values().length];

		for (int i = 0; i < PLACES; i++) {
			Roast roast = get(i);

			if (roast != null && roast.compareTo(weakest) >= 0) {
				counts[roast.ordinal()]++;
				this.beans[i] = EMPTY;
			}
		}

		showChange();
		List<ItemStack> taken = new ArrayList<>();

		for (Roast roast : Roast.values()) {
			if (counts[roast.ordinal()] > 0) {
				taken.add(new ItemStack(Coffee.BEANS.get(roast), counts[roast.ordinal()]));
			}
		}

		return taken;
	}

	List<ItemStack> takeOutEverything() {
		List<ItemStack> taken = new ArrayList<>(takeOutMetal());
		taken.addAll(takeOut(Roast.BERRY));
		return taken;
	}

	List<ItemStack> takeOutMetal() {
		List<ItemStack> taken = this.metal == null ? List.of() : this.metal.stacks();
		this.metal = null;
		showChange();
		return taken;
	}

	/** Tells everyone who sees the pan what is in it. */
	private void showChange() {
		setChanged();
		this.level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Whether the sun ever shines where this pan is. */
	public static boolean hasSun(Level level) {
		DimensionType type = level.dimensionType();
		return type.hasSkyLight() && !type.hasCeiling() && !type.hasFixedTime() && type.skybox() == DimensionType.Skybox.OVERWORLD && type.defaultClock().isPresent();
	}

	/** How many ticks the sun had shone on all days until the clock showed this. */
	private static long sunUntil(long clock) {
		return Math.floorDiv(clock, TICKS_PER_DAY) * Roast.TICKS_OF_SUN_PER_DAY + Math.min(Math.floorMod(clock, TICKS_PER_DAY), Roast.TICKS_OF_SUN_PER_DAY);
	}

	static void tick(Level level, BlockPos pos, BlockState state, PanBlockEntity pan) {
		if (level.getGameTime() % LOOK_INTERVAL == 0 && level instanceof ServerLevel serverLevel && Arrays.stream(pan.beans).anyMatch(bean -> bean != EMPTY && bean < Roast.LONGEST)) {
			pan.look(serverLevel);
		}
	}

	/** Dries the beans for as long as the sun shone since the last time. */
	public void look(ServerLevel level) {
		long now = level.getDefaultClockTime();
		long passed = Math.max(level.getGameTime() - this.time, 0);
		boolean wasAway = passed > 2 * LOOK_INTERVAL;
		// The pan itself stops the rain, so this looks above it.
		boolean rains = level.precipitationAt(getBlockPos().above()) != Biome.Precipitation.NONE;
		long sun;

		if (this.time == NEVER || !hasSun(level) || !level.canSeeSky(getBlockPos()) || !wasAway && (rains || this.rained)) {
			// Nobody knows if it rained while the pan was not loaded.
			sun = 0;
		} else if (now == this.clock) {
			sun = Math.floorMod(now, TICKS_PER_DAY) < Roast.TICKS_OF_SUN_PER_DAY ? passed : 0;
		} else {
			sun = Math.max(sunUntil(now) - sunUntil(this.clock), 0);
		}

		this.clock = now;
		this.time = level.getGameTime();
		this.rained = rains;
		setChanged();
		dry(sun);
	}

	private void dry(long sun) {
		boolean turned = false;

		for (int i = 0; i < PLACES; i++) {
			if (this.beans[i] != EMPTY) {
				Roast before = get(i);
				this.beans[i] = (int) Math.min(this.beans[i] + sun, Roast.LONGEST);
				turned |= get(i) != before;
			}
		}

		if (turned) {
			showChange();
		}
	}

	/** However the pan goes, what was in it stays. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);

		if (this.level != null) {
			takeOutEverything().forEach(stack -> Containers.dropItemStack(this.level, pos.getX(), pos.getY(), pos.getZ(), stack));
		}
	}

	/** Called when someone places an item with metal in it. */
	@Override
	protected void applyImplicitComponents(DataComponentGetter components) {
		super.applyImplicitComponents(components);
		this.metal = components.get(Coffee.PAN_METAL);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		int[] saved = input.getIntArray(BEANS_KEY).orElse(new int[0]);

		for (int i = 0; i < PLACES; i++) {
			this.beans[i] = i < saved.length ? Mth.clamp(saved[i], EMPTY, Roast.LONGEST) : EMPTY;
		}

		this.clock = input.getLongOr(CLOCK_KEY, 0);
		this.time = input.getLongOr(TIME_KEY, NEVER);
		this.metal = input.read(METAL_KEY, PanMetal.CODEC).orElse(null);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		// A copy, because the game may only write it down later.
		output.putIntArray(BEANS_KEY, this.beans.clone());
		output.putLong(CLOCK_KEY, this.clock);
		output.putLong(TIME_KEY, this.time);
		output.storeNullable(METAL_KEY, PanMetal.CODEC, this.metal);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}

	/** Not even in creative mode can someone copy it along with what is in it. */
	@Override
	public void removeComponentsFromTag(ValueOutput output) {
		super.removeComponentsFromTag(output);
		output.discard(BEANS_KEY);
		output.discard(CLOCK_KEY);
		output.discard(TIME_KEY);
		output.discard(METAL_KEY);
	}
}
