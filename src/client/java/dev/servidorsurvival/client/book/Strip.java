package dev.servidorsurvival.client.book;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.client.mixin.GuiGraphicsExtractorAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/** Tira de papel, tecido ou couro curvada no ar: a imagem é cortada em colunas, e cada coluna tem altura e sombra próprias. */
final class Strip {
	private record Column(float x, float top, float bottom, float u, float vTop, float vBottom, int color) {
	}

	private record State(Matrix3x2f pose, TextureSetup textureSetup, List<Column> columns, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer vertices) {
			for (int i = 1; i < columns.size(); i++) {
				Column one = columns.get(i - 1);
				Column other = columns.get(i);
				Column left = one.x <= other.x ? one : other;
				Column right = left == one ? other : one;
				add(vertices, left.x, left.top, left.u, left.vTop, left.color);
				add(vertices, left.x, left.bottom, left.u, left.vBottom, left.color);
				add(vertices, right.x, right.bottom, right.u, right.vBottom, right.color);
				add(vertices, right.x, right.top, right.u, right.vTop, right.color);
			}
		}

		private void add(VertexConsumer vertices, float x, float y, float u, float v, int color) {
			vertices.addVertexWith2DPose(pose, x, y).setUv(u, v).setColor(color);
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public @Nullable ScreenRectangle scissorArea() {
			return null;
		}
	}

	private final Surface surface;
	private final List<Column> columns = new ArrayList<>();

	Strip(Surface surface) {
		this.surface = surface;
	}

	/** Os lados {@code sourceTop} e {@code sourceBottom} são da imagem. {@code shadow} vai de 0, com luz cheia, a 1. */
	Strip column(float x, float top, float bottom, float sourceX, float sourceTop, float sourceBottom, float shadow) {
		columns.add(new Column(x, top, bottom, surface.u(sourceX), surface.v(sourceTop), surface.v(sourceBottom), shadowed(shadow)));
		return this;
	}

	/** A sombra puxa para o marrom do papel, não para o preto. */
	private static int shadowed(float shadow) {
		int red = Math.round(255 * (1 - shadow * 0.84f));
		int green = Math.round(255 * (1 - shadow * 0.91f));
		int blue = Math.round(255 * (1 - shadow * 0.97f));
		return 0xFF000000 | red << 16 | green << 8 | blue;
	}

	void draw(GuiGraphicsExtractor graphics) {
		if (columns.size() < 2) {
			return;
		}

		int left = (int) Math.floor(columns.stream().mapToDouble(Column::x).min().orElseThrow());
		int right = (int) Math.ceil(columns.stream().mapToDouble(Column::x).max().orElseThrow());
		int top = (int) Math.floor(columns.stream().mapToDouble(Column::top).min().orElseThrow());
		int bottom = (int) Math.ceil(columns.stream().mapToDouble(Column::bottom).max().orElseThrow());

		if (right <= left) {
			return;
		}

		Matrix3x2f pose = new Matrix3x2f(graphics.pose());
		TextureSetup texture = TextureSetup.singleTexture(surface.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
		ScreenRectangle bounds = new ScreenRectangle(left, top, right - left, bottom - top).transformMaxBounds(pose);
		((GuiGraphicsExtractorAccessor) graphics).servidorsurvival$guiRenderState().addGuiElement(new State(pose, texture, List.copyOf(columns), bounds));
	}
}
