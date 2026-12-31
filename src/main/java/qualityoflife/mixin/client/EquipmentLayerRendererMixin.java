package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import qualityoflife.client.shroom.SporeChestplateLayer;

/**
 * A broken spore chestplate looks different on whoever wears it. The game still draws it, so it fits on everybody. One of the two
 * methods calls the other, but it does no harm to choose twice.
 */
@Mixin(EquipmentLayerRenderer.class)
abstract class EquipmentLayerRendererMixin {
	private static final String qualityOfLife$SHORT = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;II)V";
	private static final String qualityOfLife$LONG = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";

	@ModifyVariable(method = {qualityOfLife$SHORT, qualityOfLife$LONG}, at = @At("HEAD"), argsOnly = true)
	private ResourceKey<EquipmentAsset> qualityOfLife$chooseArmor(ResourceKey<EquipmentAsset> armor, @Local(argsOnly = true) ItemStack stack) {
		return SporeChestplateLayer.choose(armor, stack);
	}

	@ModifyVariable(method = {qualityOfLife$SHORT, qualityOfLife$LONG}, at = @At("HEAD"), argsOnly = true)
	private ItemStack qualityOfLife$tearTrim(ItemStack stack) {
		return SporeChestplateLayer.tearTrim(stack);
	}
}
