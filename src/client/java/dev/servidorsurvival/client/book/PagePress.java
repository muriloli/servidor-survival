package dev.servidorsurvival.client.book;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/** Imprime páginas da interface em texturas, usando um desenhista do jogo só para isso. */
public final class PagePress {
	private static final int NO_MOUSE = -10_000;
	private static final Vector4f EMPTY = new Vector4f(0, 0, 0, 0);

	private record Job(Print print, Consumer<GuiGraphicsExtractor> drawing) {
	}

	private static final Queue<Job> JOBS = new ArrayDeque<>();
	private static final GuiRenderState STATE = new GuiRenderState();
	private static @Nullable GuiRenderer renderer;
	private static @Nullable TextureTarget plate;
	private static boolean printing;

	private PagePress() {
	}

	public static void register() {
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			if (renderer != null) {
				renderer.close();
				plate.destroyBuffers();
			}
		});
	}

	/** A impressão fica pronta antes de a interface deste quadro aparecer. */
	static void add(Print print, Consumer<GuiGraphicsExtractor> drawing) {
		JOBS.add(new Job(print, drawing));
	}

	static void cancel(Print print) {
		JOBS.removeIf(job -> job.print == print);
	}

	/** Chamado logo antes de o jogo desenhar a interface, quando a luz dos itens já está pronta. */
	public static void run() {
		if (JOBS.isEmpty()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		RenderTarget window = client.gameRenderer.mainRenderTarget();

		if (renderer == null) {
			renderer = new GuiRenderer(STATE, client.gameRenderer.featureRenderDispatcher(), List.of());
			plate = new TextureTarget("Book press", window.width, window.height, true, GpuFormat.RGBA8_UNORM);
		} else if (plate.width != window.width || plate.height != window.height) {
			plate.resize(window.width, window.height);
		}

		printing = true;

		try {
			while (!JOBS.isEmpty()) {
				print(client, JOBS.remove());
			}
		} finally {
			printing = false;
			STATE.reset();
			renderer.endFrame();
		}
	}

	private static void print(Minecraft client, Job job) {
		var commands = RenderSystem.getDevice().createCommandEncoder();
		commands.clearColorAndDepthTextures(plate.getColorTexture(), EMPTY, plate.getDepthTexture(), 0);
		TextureTarget paper = job.print.texture();
		int width = Math.min(paper.width, plate.width);
		int height = Math.min(paper.height, plate.height);
		GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(client, STATE, NO_MOUSE, NO_MOUSE);
		// O OpenGL do jogo estica a cópia de um pedaço que não começa na primeira linha, e as linhas contam de baixo para cima.
		graphics.pose().translate(0, (plate.height - height) / (float) client.getWindow().getGuiScale());
		job.drawing.accept(graphics);
		renderer.render();
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(plate.getColorTexture(), paper.getColorTexture(), 0, 0, 0, 0, 0, width, height);
	}

	/** Enquanto imprime, o desenhista do jogo escreve na chapa em vez da janela. */
	public static RenderTarget targetFor(RenderTarget window) {
		return printing ? plate : window;
	}
}
