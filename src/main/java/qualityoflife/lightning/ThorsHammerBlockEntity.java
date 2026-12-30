package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Remembers everything about a hammer while it is put down: its name, its wear and its charge. All block entities keep the components of their item. */
public class ThorsHammerBlockEntity extends BlockEntity {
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
}
