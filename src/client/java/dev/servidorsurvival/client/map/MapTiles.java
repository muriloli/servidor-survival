package dev.servidorsurvival.client.map;

import dev.servidorsurvival.client.book.PaintedTexture;
import dev.servidorsurvival.client.book.Painting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/** Folhas do mapa já pintadas. A pintura acontece fora da thread do jogo e só para o que está à vista. */
public final class MapTiles {
	private static final int MAX_TILES = 160;

	private record Key(double blocksPerPoint, int x, int y) {
	}

	private static final class Tile {
		private final PaintedTexture texture;
		private long revision;
		private boolean ready;
		private long lastUse;
		private @Nullable CompletableFuture<Painting> painting;

		private Tile(PaintedTexture texture) {
			this.texture = texture;
		}
	}

	private static final Map<Key, Tile> TILES = new HashMap<>();
	private static final List<PaintedTexture> SPARE = new ArrayList<>();
	private static @Nullable MapAtlas painted;
	private static int created;
	private static long uses;

	private MapTiles() {
	}

	/** Área à vista, em pontos do mapa contados a partir do zero do mundo. */
	public record View(MapAtlas atlas, double blocksPerPoint, int left, int top, int width, int height) {
	}

	/** Pinta tudo o que falta e espera, para a página já aparecer pronta quando o livro se abre. */
	public static void prepare(View view) {
		visit(view, (tile, key) -> {
		});
		TILES.values().stream().filter(tile -> tile.painting != null).forEach(tile -> show(tile, tile.painting.join()));
	}

	/** Desenha a partir do canto da área à vista. O que mudou continua com a pintura antiga até a nova secar. */
	public static void draw(GuiGraphicsExtractor graphics, View view, int x, int y) {
		visit(view, (tile, key) -> {
			if (tile.painting != null && tile.painting.isDone()) {
				show(tile, tile.painting.join());
			}

			if (tile.ready) {
				tile.texture.draw(graphics, x + key.x() * MapPainter.TILE - view.left(), y + key.y() * MapPainter.TILE - view.top());
			}
		});
	}

	private interface Visitor {
		void visit(Tile tile, Key key);
	}

	private static void visit(View view, Visitor visitor) {
		if (view.atlas() != painted) {
			TILES.values().forEach(tile -> SPARE.add(tile.texture));
			TILES.clear();
			painted = view.atlas();
		}

		uses++;

		for (int y = Math.floorDiv(view.top(), MapPainter.TILE); y * MapPainter.TILE < view.top() + view.height(); y++) {
			for (int x = Math.floorDiv(view.left(), MapPainter.TILE); x * MapPainter.TILE < view.left() + view.width(); x++) {
				Key key = new Key(view.blocksPerPoint(), x, y);
				Tile tile = refresh(view.atlas(), key);

				if (tile != null) {
					tile.lastUse = uses;
					visitor.visit(tile, key);
				}
			}
		}
	}

	/** Começa a pintar de novo se algo mudou. Nulo quando não há nada explorado ali. */
	private static @Nullable Tile refresh(MapAtlas atlas, Key key) {
		int left = key.x() * MapPainter.TILE - MapPainter.MARGIN;
		int top = key.y() * MapPainter.TILE - MapPainter.MARGIN;
		int size = MapPainter.TILE + 2 * MapPainter.MARGIN;
		double scale = key.blocksPerPoint();
		long land = atlas.revision(cell(left, scale), cell(top, scale), cell(left + size, scale), cell(top + size, scale));

		if (land == 0) {
			return null;
		}

		long revision = land * 31 + atlas.placesRevision();
		Tile tile = TILES.get(key);

		if (tile == null) {
			tile = new Tile(texture());
			TILES.put(key, tile);
		}

		if (tile.painting == null && tile.revision != revision) {
			tile.revision = revision;
			List<int[]> avoided = atlas.places().stream().map(place -> new int[] {(int) Math.floor(place.x() / scale), (int) Math.floor(place.z() / scale)}).toList();
			MapPatch patch = MapPatch.copy(atlas, left, top, size, scale, avoided);
			tile.painting = CompletableFuture.supplyAsync(() -> MapPainter.paint(patch));
		}

		return tile;
	}

	private static int cell(int point, double blocksPerPoint) {
		return (int) Math.floor(point * blocksPerPoint / MapAtlas.CELL);
	}

	private static void show(Tile tile, Painting painting) {
		tile.painting = null;
		tile.ready = true;
		tile.texture.show(painting);
	}

	/** Reaproveita a textura da folha que está há mais tempo fora de vista. */
	private static PaintedTexture texture() {
		if (!SPARE.isEmpty()) {
			return SPARE.removeLast();
		}

		if (TILES.size() < MAX_TILES) {
			return new PaintedTexture("map/" + created++, MapPainter.TILE, MapPainter.TILE);
		}

		Map.Entry<Key, Tile> oldest = TILES.entrySet().stream().min(Comparator.comparingLong(entry -> entry.getValue().lastUse)).orElseThrow();
		TILES.remove(oldest.getKey());
		return oldest.getValue().texture;
	}
}
