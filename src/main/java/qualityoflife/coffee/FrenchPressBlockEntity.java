package qualityoflife.coffee;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import qualityoflife.coffee.FrenchPressBlock.Liquid;

/** Keeps the beans in a French press and counts while they brew. The liquid belongs to the state of the block. */
public class FrenchPressBlockEntity extends BlockEntity {
	public static final int BEANS = 2;
	/** First the coffee draws, then the plunger goes down in steps. */
	public static final int DRAW_TICKS = 100;
	private static final int STEP_TICKS = 20;
	public static final int STEPS = 5;
	public static final int BREW_TICKS = DRAW_TICKS + STEPS * STEP_TICKS;

	private static final String BEANS_KEY = "beans";
	private static final String BREWED_KEY = "brewed";

	/** They stay until someone takes the coffee, so that whoever breaks the press gets them back. */
	private final List<Roast> beans = new ArrayList<>(BEANS);
	private int brewed;

	public FrenchPressBlockEntity(BlockPos pos, BlockState state) {
		super(Coffee.FRENCH_PRESS_ENTITY, pos, state);
	}

	public List<Roast> getBeans() {
		return Collections.unmodifiableList(this.beans);
	}

	private Liquid liquid() {
		return getBlockState().getValue(FrenchPressBlock.LIQUID);
	}

	/** Whether it has not begun to brew. */
	boolean isOpen() {
		return !getBlockState().getValue(FrenchPressBlock.BREWING) && liquid().compareTo(Liquid.WATER) <= 0;
	}

	/** Whether a click with this does something now. Berries are refused with a message of their own. */
	boolean takes(ItemStack stack) {
		if (!isOpen()) {
			return stack.is(Items.GLASS_BOTTLE) && !getBlockState().getValue(FrenchPressBlock.BREWING);
		}

		// With two beans and water it would brew. If a command keeps it from that, new water helps.
		return Roast.of(stack) != null ? this.beans.size() < BEANS : FrenchPressBlock.isWater(stack) && (liquid() == Liquid.NONE || this.beans.size() == BEANS);
	}

	/** What a click with nothing of use tells. */
	String explain() {
		if (!isOpen()) {
			return getBlockState().getValue(FrenchPressBlock.BREWING) ? "brewing" : "ready";
		}

		return switch (this.beans.size()) {
			case 0 -> liquid() == Liquid.NONE ? "empty" : "no_beans";
			case 1 -> "one_bean";
			default -> "no_water";
		};
	}

	void put(Roast roast) {
		this.beans.add(roast);
		update(liquid());
	}

	void pourWater() {
		// A command can empty a press that has brewed before, and its beans stay.
		this.brewed = 0;
		update(Liquid.WATER);
	}

	/** Leaves it empty. */
	ItemStack pourOut() {
		ItemStack coffee = new ItemStack(Coffee.DRINKS.get(Roast.values()[liquid().ordinal() - Liquid.WATER.ordinal()]));
		this.beans.clear();
		update(Liquid.NONE);
		return coffee;
	}

	List<ItemStack> takeOut() {
		List<ItemStack> taken = this.beans.stream().map(bean -> new ItemStack(Coffee.BEANS.get(bean))).toList();
		this.beans.clear();
		update(liquid());
		return taken;
	}

	/** Shows everyone what is in it, and begins to brew when nothing is missing. */
	private void update(Liquid liquid) {
		if (this.beans.size() < BEANS) {
			this.brewed = 0;
		}

		setChanged();
		boolean brews = liquid != Liquid.NONE && this.beans.size() == BEANS && this.brewed < BREW_TICKS;
		this.level.setBlockAndUpdate(getBlockPos(), getBlockState().setValue(FrenchPressBlock.LIQUID, liquid).setValue(FrenchPressBlock.BREWING, brews));
		this.level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	static void tick(Level level, BlockPos pos, BlockState state, FrenchPressBlockEntity press) {
		press.brewed = Math.min(press.brewed + 1, BREW_TICKS);

		// Here it only moves the plunger.
		if (level.isClientSide()) {
			return;
		}

		press.setChanged();
		int pressed = press.brewed - DRAW_TICKS;
		Liquid liquid = press.coffee();

		if (liquid != press.liquid() || press.brewed == BREW_TICKS) {
			press.update(liquid);
		}

		if (press.brewed == BREW_TICKS) {
			level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.6F, 1.2F);
		} else if (pressed >= 0 && pressed % STEP_TICKS == 0) {
			level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 0.6F, 0.7F + 0.05F * pressed / STEP_TICKS);
		}
	}

	/** The water gets darker until it is as dark as the weaker beans make it. */
	private Liquid coffee() {
		Roast weaker = this.beans.stream().min(Roast::compareTo).orElse(Roast.BERRY);
		return Liquid.of(Roast.values()[Math.min(this.brewed * (weaker.ordinal() + 1) / DRAW_TICKS, weaker.ordinal())]);
	}

	/** How many steps the plunger went down. Each takes half a second, and then it rests for as long. Until it brews it is up. */
	public float pressed(float partialTick) {
		if (isOpen()) {
			return 0.0F;
		}

		float steps = Mth.clamp((this.brewed + partialTick - DRAW_TICKS) / STEP_TICKS, 0.0F, STEPS);
		int done = Mth.floor(steps);
		return done + Mth.smoothstep(Math.min((steps - done) * 2.0F, 1.0F));
	}

	/** However the press goes, its beans stay. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);

		if (this.level != null) {
			this.beans.forEach(bean -> Containers.dropItemStack(this.level, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Coffee.BEANS.get(bean))));
			this.beans.clear();
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.beans.clear();
		Arrays.stream(input.getIntArray(BEANS_KEY).orElse(new int[0])).limit(BEANS)
				.forEach(bean -> this.beans.add(Roast.values()[Mth.clamp(bean, Roast.LIGHT.ordinal(), Roast.DARK.ordinal())]));
		this.brewed = Mth.clamp(input.getIntOr(BREWED_KEY, 0), 0, BREW_TICKS);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putIntArray(BEANS_KEY, this.beans.stream().mapToInt(Roast::ordinal).toArray());
		output.putInt(BREWED_KEY, this.brewed);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}

	/** Not even in creative mode can someone copy it along with its beans. */
	@Override
	public void removeComponentsFromTag(ValueOutput output) {
		super.removeComponentsFromTag(output);
		output.discard(BEANS_KEY);
		output.discard(BREWED_KEY);
	}
}
