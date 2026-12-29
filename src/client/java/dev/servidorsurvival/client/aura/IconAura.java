package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.forge.AuraLook;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** A aura em volta do ícone do item, para comparar as opções lado a lado. */
public final class IconAura implements AutoCloseable {
	private static final int CELLS = 46;
	private static final int ICON_CELLS = 32;
	private static final int ICON_SIZE = 16;
	private static final int WARM_UP = 16;

	private final AuraCanvas canvas = new AuraCanvas(CELLS, ICON_CELLS / (float) WeaponAura.MOST_CELLS);
	private final ItemStack stack;
	private final AuraLook look;

	public IconAura(ItemStack stack, AuraLook look) {
		this.stack = stack;
		this.look = look;
		ItemShape shape = ItemShape.capture(ForgeStage.modelOf(stack, ItemDisplayContext.GUI), new PoseStack());
		new AuraPlane(0, 0, 1f / ICON_CELLS, false).draw(shape, point -> new Vector3f(point.x, -point.y, point.z), canvas.field());

		for (int i = 0; i < WARM_UP; i++) {
			canvas.field().step(look, 1);
		}
	}

	/** {@code size} é o lado do ícone; a aura passa um pouco dele. */
	public void draw(GuiGraphicsExtractor graphics, int x, int y, int size) {
		canvas.advance(look, 1);
		canvas.upload(look, false);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + size / 2f, y + size / 2f);
		graphics.pose().scale((float) size / ICON_CELLS);
		graphics.blit(RenderPipelines.GUI_TEXTURED, canvas.id(), -CELLS / 2, -CELLS / 2, 0, 0, CELLS, CELLS, CELLS, CELLS);
		graphics.pose().scale((float) ICON_CELLS / ICON_SIZE);
		graphics.item(stack, -ICON_SIZE / 2, -ICON_SIZE / 2);
		graphics.pose().popMatrix();
	}

	@Override
	public void close() {
		canvas.close();
	}
}
