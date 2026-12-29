package qualityoflife.obsidian;

import java.util.function.Function;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

import qualityoflife.QualityOfLife;

public final class Obsidian {
	/** As many uses as an iron pickaxe. */
	private static final int CHIPPER_USES = 250;

	public static final Block CHIPPED_OBSIDIAN = registerChippedObsidian();
	public static final Item CHIP = registerItem("obsidian_chip", Item::new, new Item.Properties());
	public static final Item CHIPPER = registerItem("obsidian_chipper", ObsidianChipperItem::new, new Item.Properties()
			.durability(CHIPPER_USES).repairable(Items.IRON_INGOT)
			.component(DataComponents.INTERACT_ANIMATION, new SwingAnimation(SwingAnimationType.STAB, ObsidianChipperItem.CHIP_TICKS)));
	public static final Item SHURIKEN = registerItem("obsidian_shuriken", ObsidianShurikenItem::new, new Item.Properties().stacksTo(3));
	/** How many shuriken are in a pouch. An empty one does not have it. */
	public static final DataComponentType<Integer> POUCH_SHURIKEN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, QualityOfLife.id("shuriken"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(1, ShurikenPouchItem.CAPACITY))
					.networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation().build());
	/** As easy to enchant as a bow. */
	public static final Item SHURIKEN_POUCH = registerItem("shuriken_pouch", ShurikenPouchItem::new, new Item.Properties().stacksTo(1).enchantable(1));
	public static final EntityType<ObsidianShuriken> THROWN_SHURIKEN = registerShuriken();

	private Obsidian() {
	}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(CHIPPER));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.accept(CHIP));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
			tab.accept(SHURIKEN);
			tab.accept(SHURIKEN_POUCH);
		});
		// Between two chips the click would go to the other hand, raising a shield or placing a torch.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			ItemStack stack = player.getItemInHand(hand);
			boolean waits = hand == InteractionHand.MAIN_HAND && stack.is(CHIPPER) && player.getCooldowns().isOnCooldown(stack)
					&& ChippedObsidianBlock.chipsTaken(level.getBlockState(hit.getBlockPos())) >= 0;
			return waits || waitsToThrow(player, level, hand) ? InteractionResult.FAIL : InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> waitsToThrow(player, level, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	/**
	 * Whether the click between two throws should not go to the other hand either. Only the client asks, because it
	 * chooses the hand, and the server must not refuse what the client already did.
	 */
	private static boolean waitsToThrow(Player player, Level level, InteractionHand hand) {
		ItemStack main = player.getMainHandItem();
		return level.isClientSide() && hand == InteractionHand.OFF_HAND && (main.is(SHURIKEN) || main.is(SHURIKEN_POUCH))
				&& player.getCooldowns().isOnCooldown(main);
	}

	private static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, QualityOfLife.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static Block registerChippedObsidian() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, QualityOfLife.id("chipped_obsidian"));
		return Registry.register(BuiltInRegistries.BLOCK, key,
				new ChippedObsidianBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OBSIDIAN).noOcclusion().noLootTable().setId(key)));
	}

	private static EntityType<ObsidianShuriken> registerShuriken() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, QualityOfLife.id("obsidian_shuriken"));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.<ObsidianShuriken>of(ObsidianShuriken::new, MobCategory.MISC)
						.noLootTable().sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20).build(key));
	}
}
