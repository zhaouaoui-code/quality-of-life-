package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import qualityoflife.BrokenItems;

/** Remembers everything about a hammer while it is put down: its name, its wear and its charge. All block entities keep the components of their item. */
public class ThorsHammerBlockEntity extends BlockEntity {
	/** Whether its block shows if it is broken. */
	private boolean checked;

	public ThorsHammerBlockEntity(BlockPos pos, BlockState state) {
		super(Lightning.THORS_HAMMER_ENTITY, pos, state);
	}

	/** The hammer as an item. Changes to it only count after {@link #setHammer}. */
	public ItemStack getHammer() {
		ItemStack hammer = new ItemStack(Lightning.THORS_HAMMER);
		hammer.applyComponents(collectComponents());
		return hammer;
	}

	void setHammer(ItemStack hammer) {
		applyComponentsFromItemStack(hammer);
		setChanged();
	}

	/** A hammer that has been standing here since before version 1.8.0 may be worn out, and its block still looks whole and glows. One look after loading is enough. */
	static void tick(Level level, BlockPos pos, BlockState state, ThorsHammerBlockEntity entity) {
		if (entity.checked) {
			return;
		}

		entity.checked = true;
		ItemStack hammer = entity.getHammer();

		if (state.getValue(ThorsHammerBlock.BROKEN) != BrokenItems.isBroken(hammer)) {
			level.setBlockAndUpdate(pos, ThorsHammerBlock.like(hammer, state));
		}
	}
}
