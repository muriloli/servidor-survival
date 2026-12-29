package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fonte e ícones feitos a partir de arquivos inventados, no mesmo formato dos do jogo. */
class GameAssetsTest {
	private static final int RED = 0xFFFF0000;
	private static final int BLUE = 0xFF0000FF;

	@TempDir
	Path files;
	private GameAssets assets;

	@BeforeEach
	void open() {
		assets = new GameAssets(files.resolve("sem-jogo.jar"), List.of(files));
	}

	@AfterEach
	void close() throws IOException {
		assets.close();
	}

	@Test
	void fontKeepsShapeWidthAndHoles() throws Exception {
		BufferedImage letters = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
		fill(letters, 0, 0, 3, 7, RED);
		letters.setRGB(1, 3, 0);
		fill(letters, 8, 6, 1, 2, RED);
		texture("minecraft", "font/letras", letters);
		write("minecraft/font/include/default.json", "{\"providers\": [{\"type\": \"bitmap\", \"file\": \"minecraft:font/letras.png\", \"ascent\": 7, \"chars\": [\"Aç\"]}]}");

		GlyphVector normal = letters(false, "A");
		assertEquals(new Rectangle2D.Double(0, -7, 3, 7), normal.getVisualBounds().getBounds2D());
		assertEquals(4, normal.getGlyphMetrics(0).getAdvance());
		assertTrue(normal.getOutline().contains(0.5, -3.5));
		assertFalse(normal.getOutline().contains(1.5, -3.5));
		assertEquals(5, letters(true, "A").getGlyphMetrics(0).getAdvance());
		assertEquals(new Rectangle2D.Double(0, -1, 1, 2), letters(false, "ç").getVisualBounds().getBounds2D());
	}

	@Test
	void fontIsMissingWithoutTheGameFiles() throws IOException {
		assertTrue(PixelFont.read(assets, false).isEmpty());
	}

	@Test
	void flatItemUsesItsLayers() throws IOException {
		texture("mod", "item/base", solid(RED));
		BufferedImage top = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		fill(top, 0, 0, 8, 16, BLUE);
		texture("mod", "item/cima", top);
		write("mod/models/item/espada.json", "{\"parent\": \"mod:item/pai\", \"textures\": {\"layer0\": \"mod:item/base\", \"layer1\": \"mod:item/cima\"}}");
		item("espada", "{\"type\": \"minecraft:model\", \"model\": \"mod:item/espada\"}");
		BufferedImage icon = icon("espada").orElseThrow();
		assertEquals(BLUE, icon.getRGB(16, 32));
		assertEquals(RED, icon.getRGB(48, 32));
	}

	@Test
	void blockIsDrawnFromAboveWithDarkerSides() throws IOException {
		texture("mod", "block/pedra", solid(RED));
		write("mod/models/block/cubo.json", """
				{"textures": {"tudo": "mod:block/pedra"}, "display": {"gui": {"rotation": [30, 225, 0], "scale": [0.625, 0.625, 0.625]}},
				"elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"up": {"texture": "#tudo"}, "north": {"texture": "#tudo"}, "east": {"texture": "#tudo"},
				"south": {"texture": "#tudo"}, "west": {"texture": "#tudo"}, "down": {"texture": "#tudo"}}}]}""");
		item("cubo", "{\"type\": \"minecraft:model\", \"model\": \"mod:block/cubo\"}");
		BufferedImage icon = icon("cubo").orElseThrow();
		assertEquals(RED, icon.getRGB(32, 16));
		assertEquals(0, icon.getRGB(1, 1));
		int left = icon.getRGB(18, 40) >> 16 & 255;
		int right = icon.getRGB(46, 40) >> 16 & 255;
		assertTrue(left < 255 && right < 255 && left != right, left + " e " + right);
	}

	@Test
	void itemsDrawnByCodeOrUnknownHaveNoIcon() throws IOException {
		item("bau", "{\"type\": \"minecraft:special\", \"base\": \"mod:item/bau\", \"model\": {\"type\": \"minecraft:chest\"}}");
		assertTrue(icon("bau").isEmpty());
		assertTrue(icon("nao_existe").isEmpty());
	}

	private GlyphVector letters(boolean bold, String text) throws Exception {
		Font font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(PixelFont.read(assets, bold).orElseThrow())).deriveFont(8f);
		return font.createGlyphVector(new FontRenderContext(null, false, true), text);
	}

	private Optional<BufferedImage> icon(String item) throws IOException {
		Optional<byte[]> png = new ItemIcons(assets).png(Identifier.fromNamespaceAndPath("mod", item));
		return png.isEmpty() ? Optional.empty() : Optional.of(ImageIO.read(new ByteArrayInputStream(png.get())));
	}

	private void item(String name, String model) throws IOException {
		write("mod/items/" + name + ".json", "{\"model\": " + model + "}");
	}

	private void write(String path, String text) throws IOException {
		Path file = files.resolve("assets").resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	private void texture(String namespace, String path, BufferedImage image) throws IOException {
		Path file = files.resolve("assets").resolve(namespace).resolve("textures").resolve(path + ".png");
		Files.createDirectories(file.getParent());
		ImageIO.write(image, "png", file.toFile());
	}

	private static BufferedImage solid(int color) {
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		fill(image, 0, 0, 16, 16, color);
		return image;
	}

	private static void fill(BufferedImage image, int left, int top, int width, int height, int color) {
		for (int y = top; y < top + height; y++) {
			for (int x = left; x < left + width; x++) {
				image.setRGB(x, y, color);
			}
		}
	}
}
