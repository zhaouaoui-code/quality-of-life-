package qualityoflife.client.shroom;

import java.io.IOException;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.model.EquipmentClientInfo.Layer;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import qualityoflife.QualityOfLife;

/**
 * A broken spore chestplate on little ones. The whole one is the leather of the game on them, so this is the same leather with
 * holes. There is no picture of it among the files: it is made from the one that the game uses, also if that is from a resource pack.
 */
public class TornLeatherTexture extends ReloadableTexture {
	/** Where equipment/spore_broken.json looks for it. */
	public static final Identifier LOCATION = forBabies(QualityOfLife.id("spore_broken"));
	public static final Identifier LEATHER = forBabies(Identifier.withDefaultNamespace("leather"));

	/** Repeated over the whole picture, so that there are some holes in each part of the shirt, wherever it is in the picture. */
	private static final String[] HOLES = {
			"...#....",
			"...##...",
			"#...#..#",
			"##......",
			".#...##.",
			"......#.",
			"..#...##",
			".##....."
	};

	public TornLeatherTexture() {
		super(LOCATION);
	}

	private static Identifier forBabies(Identifier texture) {
		return new Layer(texture).getTextureLocation(LayerType.HUMANOID_BABY);
	}

	static void addTo(TextureManager textures) {
		textures.registerAndLoad(LOCATION, new TornLeatherTexture());
	}

	@Override
	public TextureContents loadContents(ResourceManager resources) throws IOException {
		TextureContents leather = TextureContents.load(resources, LEATHER);
		NativeImage image = leather.image();

		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				if (HOLES[y % HOLES.length].charAt(x % HOLES[0].length()) == '#') {
					image.setPixel(x, y, 0);
				}
			}
		}

		return leather;
	}
}
