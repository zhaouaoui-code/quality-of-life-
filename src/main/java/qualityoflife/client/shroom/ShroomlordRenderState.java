package qualityoflife.client.shroom;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

import qualityoflife.shroom.Shroomlord.Act;

/** Everything that the pictures of the shroomlord depend on. */
public class ShroomlordRenderState extends LivingEntityRenderState {
	Act act = Act.NONE;
	/** For how many ticks he has been doing that. */
	float actTime;
	/** From 0 to 1. */
	float anger;
	/** The color of his spots, and that of his eyes. */
	int sporeColor;
	int eyeColor;
}
