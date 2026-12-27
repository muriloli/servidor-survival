package dev.servidorsurvival.site;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Desenha os itens como no inventário, a partir dos modelos do jogo e dos mods.
 * Os poucos que o jogo desenha por código, como baús, cabeças e estandartes, ficam sem ícone.
 */
final class ItemIcons {
	private static final int SIZE = 64;
	private static final int SAMPLES = 3;
	private static final int DRAWN = SIZE * SAMPLES;
	private static final int MAX_PARENTS = 32;
	private static final int GRASS = 0x7CBD6B;
	private static final int MIN_ALPHA = 26;
	private static final JsonObject SHULKER_CUBE = cube();

	private final GameAssets assets;
	private final Map<Identifier, Optional<byte[]>> icons = new ConcurrentHashMap<>();

	private record Part(Identifier model, JsonArray tints, Vector3f offset, boolean shulker) {
	}

	/** Cantos em ordem: cima esquerda, baixo esquerda, baixo direita, cima direita, como vistos de frente. */
	private record Face(Vector3f[] corners, float[][] uv, BufferedImage texture, int tint, float light) {
		private float depth() {
			return corners[0].z + corners[2].z;
		}
	}

	ItemIcons(GameAssets assets) {
		this.assets = assets;
	}

	Optional<byte[]> png(Identifier item) throws IOException {
		Optional<byte[]> icon = icons.get(item);

		if (icon == null) {
			icon = draw(item);

			if (assets.isReady()) {
				icons.put(item, icon);
			}
		}

		return icon;
	}

	private Optional<byte[]> draw(Identifier item) throws IOException {
		Optional<JsonObject> definition = assets.json("items", item);

		if (definition.isEmpty()) {
			return Optional.empty();
		}

		List<Part> parts = new ArrayList<>();
		collect(definition.get().getAsJsonObject("model"), new Vector3f(), parts);
		List<Face> faces = new ArrayList<>();
		BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		boolean drawn = false;

		for (Part part : parts) {
			JsonObject model = resolve(part.model());

			if (part.shulker()) {
				model.add("elements", SHULKER_CUBE.get("elements"));
			}

			if (model.has("elements")) {
				addFaces(model, part, faces);
			} else {
				drawn |= drawLayers(model, part, image);
			}
		}

		if (!faces.isEmpty()) {
			drawFaces(faces, image);
		} else if (!drawn) {
			return Optional.empty();
		}

		ByteArrayOutputStream output = new ByteArrayOutputStream();
		ImageIO.write(image, "png", output);
		return Optional.of(output.toByteArray());
	}

	/** Escolhe, entre as variações de um item, a que aparece parada no inventário. */
	private static void collect(JsonObject model, Vector3f offset, List<Part> parts) {
		switch (Identifier.parse(model.get("type").getAsString()).getPath()) {
			case "model" -> parts.add(new Part(Identifier.parse(model.get("model").getAsString()), array(model, "tints"), move(model, offset), false));
			case "composite" -> model.getAsJsonArray("models").forEach(part -> collect(part.getAsJsonObject(), move(model, offset), parts));
			case "condition" -> collect(model.getAsJsonObject("on_false"), offset, parts);
			case "select" -> collect(selected(model), offset, parts);
			case "range_dispatch" -> collect(model.has("fallback") ? model.getAsJsonObject("fallback")
					: model.getAsJsonArray("entries").get(0).getAsJsonObject().getAsJsonObject("model"), offset, parts);
			case "special" -> {
				if (model.getAsJsonObject("model").get("type").getAsString().endsWith("shulker_box")) {
					parts.add(new Part(Identifier.parse(model.get("base").getAsString()), new JsonArray(), offset, true));
				}
			}
			default -> {
			}
		}
	}

	private static JsonObject selected(JsonObject model) {
		JsonArray cases = model.getAsJsonArray("cases");

		for (JsonElement option : cases) {
			JsonElement when = option.getAsJsonObject().get("when");

			if (when.isJsonArray() ? when.getAsJsonArray().asList().stream().anyMatch(value -> value.getAsString().equals("gui")) : when.toString().equals("\"gui\"")) {
				return option.getAsJsonObject().getAsJsonObject("model");
			}
		}

		return model.has("fallback") ? model.getAsJsonObject("fallback") : cases.get(0).getAsJsonObject().getAsJsonObject("model");
	}

	private static Vector3f move(JsonObject model, Vector3f offset) {
		return model.has("transformation") ? vector(model.getAsJsonObject("transformation").get("translation")).add(offset) : offset;
	}

	/** Junta o modelo com os que ele herda. O mais específico vale. */
	private JsonObject resolve(Identifier id) throws IOException {
		JsonObject result = new JsonObject();
		JsonObject textures = new JsonObject();
		JsonObject display = new JsonObject();
		result.add("textures", textures);
		result.add("display", display);
		Optional<JsonObject> model = assets.json("models", id);

		for (int i = 0; i < MAX_PARENTS && model.isPresent(); i++) {
			JsonObject current = model.get();
			addMissing(current.getAsJsonObject("textures"), textures);
			addMissing(current.getAsJsonObject("display"), display);

			for (String key : List.of("elements", "gui_light")) {
				if (current.has(key) && !result.has(key)) {
					result.add(key, current.get(key));
				}
			}

			model = current.has("parent") ? assets.json("models", Identifier.parse(current.get("parent").getAsString())) : Optional.empty();
		}

		return result;
	}

	private static void addMissing(JsonObject from, JsonObject to) {
		if (from != null) {
			from.entrySet().stream().filter(entry -> !to.has(entry.getKey())).forEach(entry -> to.add(entry.getKey(), entry.getValue()));
		}
	}

	private Optional<BufferedImage> texture(JsonObject textures, String name) throws IOException {
		JsonElement value = textures.get(name);

		for (int i = 0; i < MAX_PARENTS && value != null; i++) {
			String target = value.isJsonObject() ? value.getAsJsonObject().get("sprite").getAsString() : value.getAsString();

			if (!target.startsWith("#")) {
				return assets.texture(Identifier.parse(target));
			}

			value = textures.get(target.substring(1));
		}

		return Optional.empty();
	}

	private boolean drawLayers(JsonObject model, Part part, BufferedImage image) throws IOException {
		Graphics2D graphics = image.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		JsonObject gui = model.getAsJsonObject("display").getAsJsonObject("gui");

		if (gui != null && gui.has("scale")) {
			Vector3f scale = vector(gui.get("scale"));
			graphics.translate(SIZE / 2.0, SIZE / 2.0);
			graphics.scale(scale.x, scale.y);
			graphics.translate(-SIZE / 2.0, -SIZE / 2.0);
		}

		int layer = 0;

		for (Optional<BufferedImage> texture = texture(model.getAsJsonObject("textures"), "layer0"); texture.isPresent();
				texture = texture(model.getAsJsonObject("textures"), "layer" + layer)) {
			graphics.drawImage(tinted(texture.get(), tint(part.tints(), layer)), 0, 0, SIZE, SIZE, null);
			layer++;
		}

		graphics.dispose();
		return layer > 0;
	}

	private static BufferedImage tinted(BufferedImage source, int tint) {
		BufferedImage result = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);

		for (int y = 0; y < source.getHeight(); y++) {
			for (int x = 0; x < source.getWidth(); x++) {
				result.setRGB(x, y, shade(source.getRGB(x, y), tint, 1));
			}
		}

		return result;
	}

	private void addFaces(JsonObject model, Part part, List<Face> faces) throws IOException {
		boolean flat = model.has("gui_light") && model.get("gui_light").getAsString().equals("front");
		Matrix4f gui = gui(model.getAsJsonObject("display").getAsJsonObject("gui")).translate(part.offset());
		Map<String, Optional<BufferedImage>> textures = new HashMap<>();

		for (JsonElement value : model.getAsJsonArray("elements")) {
			JsonObject element = value.getAsJsonObject();
			Vector3f from = vector(element.get("from")).div(16);
			Vector3f to = vector(element.get("to")).div(16);
			Matrix4f place = new Matrix4f(gui).mul(rotation(element.getAsJsonObject("rotation")));
			boolean shaded = !flat && (!element.has("shade") || element.get("shade").getAsBoolean());

			for (Map.Entry<String, JsonElement> side : element.getAsJsonObject("faces").entrySet()) {
				JsonObject face = side.getValue().getAsJsonObject();
				String name = face.get("texture").getAsString().replace("#", "");
				Optional<BufferedImage> texture = textures.get(name);

				if (texture == null) {
					texture = texture(model.getAsJsonObject("textures"), name);
					textures.put(name, texture);
				}

				Vector3f[] corners = corners(side.getKey(), from, to);
				Arrays.stream(corners).forEach(place::transformPosition);
				Vector3f normal = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[3]).sub(corners[0])).normalize();

				if (normal.z > 0.001f && texture.isPresent()) {
					float light = !shaded || normal.y > 0.5f ? 1 : normal.x < 0 ? 0.8f : 0.6f;
					faces.add(new Face(corners, uv(side.getKey(), face, from, to), texture.get(), face.has("tintindex") ? tint(part.tints(), face.get("tintindex").getAsInt()) : 0xFFFFFF, light));
				}
			}
		}
	}

	private static Matrix4f gui(JsonObject display) {
		Matrix4f matrix = new Matrix4f();

		if (display != null) {
			Vector3f angles = display.has("rotation") ? vector(display.get("rotation")) : new Vector3f();
			matrix.translate(display.has("translation") ? vector(display.get("translation")).div(16) : new Vector3f())
					.rotate(new Quaternionf().rotationXYZ(radians(angles.x), radians(angles.y), radians(angles.z)))
					.scale(display.has("scale") ? vector(display.get("scale")) : new Vector3f(1));
		}

		return matrix.translate(-0.5f, -0.5f, -0.5f);
	}

	private static Matrix4f rotation(JsonObject rotation) {
		if (rotation == null) {
			return new Matrix4f();
		}

		Vector3f origin = vector(rotation.get("origin")).div(16);
		Vector3f angles = new Vector3f();
		Vector3f scale = new Vector3f(1);

		if (rotation.has("axis")) {
			int axis = "xyz".indexOf(rotation.get("axis").getAsString());
			float angle = rotation.get("angle").getAsFloat();
			angles.setComponent(axis, angle);

			if (rotation.has("rescale") && rotation.get("rescale").getAsBoolean()) {
				scale.set(1 / (float) Math.cos(radians(angle))).setComponent(axis, 1);
			}
		} else {
			angles.set(rotation.get("x").getAsFloat(), rotation.get("y").getAsFloat(), rotation.get("z").getAsFloat());
		}

		return new Matrix4f().translate(origin).rotate(new Quaternionf().rotationZYX(radians(angles.z), radians(angles.y), radians(angles.x))).scale(scale).translate(origin.negate());
	}

	private static Vector3f[] corners(String side, Vector3f from, Vector3f to) {
		return switch (side) {
			case "north" -> points(to.x, to.y, from.z, to.x, from.y, from.z, from.x, from.y, from.z, from.x, to.y, from.z);
			case "south" -> points(from.x, to.y, to.z, from.x, from.y, to.z, to.x, from.y, to.z, to.x, to.y, to.z);
			case "west" -> points(from.x, to.y, from.z, from.x, from.y, from.z, from.x, from.y, to.z, from.x, to.y, to.z);
			case "east" -> points(to.x, to.y, to.z, to.x, from.y, to.z, to.x, from.y, from.z, to.x, to.y, from.z);
			case "up" -> points(from.x, to.y, from.z, from.x, to.y, to.z, to.x, to.y, to.z, to.x, to.y, from.z);
			default -> points(from.x, from.y, to.z, from.x, from.y, from.z, to.x, from.y, from.z, to.x, from.y, to.z);
		};
	}

	private static Vector3f[] points(float... values) {
		Vector3f[] points = new Vector3f[4];

		for (int i = 0; i < 4; i++) {
			points[i] = new Vector3f(values[i * 3], values[i * 3 + 1], values[i * 3 + 2]);
		}

		return points;
	}

	/** Posição na textura, de 0 a 1, de cada canto da face. */
	private static float[][] uv(String side, JsonObject face, Vector3f from, Vector3f to) {
		float[] area;

		if (face.has("uv")) {
			JsonArray values = face.getAsJsonArray("uv");
			area = new float[] {values.get(0).getAsFloat() / 16, values.get(1).getAsFloat() / 16, values.get(2).getAsFloat() / 16, values.get(3).getAsFloat() / 16};
		} else {
			area = switch (side) {
				case "north" -> new float[] {1 - to.x, 1 - to.y, 1 - from.x, 1 - from.y};
				case "south" -> new float[] {from.x, 1 - to.y, to.x, 1 - from.y};
				case "west" -> new float[] {from.z, 1 - to.y, to.z, 1 - from.y};
				case "east" -> new float[] {1 - to.z, 1 - to.y, 1 - from.z, 1 - from.y};
				case "up" -> new float[] {from.x, from.z, to.x, to.z};
				default -> new float[] {from.x, 1 - to.z, to.x, 1 - from.z};
			};
		}

		float[][] corners = {{area[0], area[1]}, {area[0], area[3]}, {area[2], area[3]}, {area[2], area[1]}};
		int turns = face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0;
		float[][] turned = new float[4][];

		for (int i = 0; i < 4; i++) {
			turned[i] = corners[(i + turns) % 4];
		}

		return turned;
	}

	private static void drawFaces(List<Face> faces, BufferedImage image) {
		int[] pixels = new int[DRAWN * DRAWN];
		float[] depths = new float[DRAWN * DRAWN];
		Arrays.fill(depths, Float.NEGATIVE_INFINITY);
		faces.sort(Comparator.comparingDouble(Face::depth));
		faces.forEach(face -> drawFace(face, pixels, depths));

		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int color = average(pixels, x * SAMPLES, y * SAMPLES);

				if (color != 0) {
					image.setRGB(x, y, color);
				}
			}
		}
	}

	/** A câmera não tem perspectiva, então a face é um paralelogramo e a textura varia por igual dentro dela. */
	private static void drawFace(Face face, int[] pixels, float[] depths) {
		Vector3f corner = face.corners()[0];
		Vector3f down = new Vector3f(face.corners()[1]).sub(corner);
		Vector3f right = new Vector3f(face.corners()[3]).sub(corner);
		float area = right.x * down.y - right.y * down.x;
		float left = Float.MAX_VALUE;
		float bottom = Float.MAX_VALUE;
		float end = -Float.MAX_VALUE;
		float top = -Float.MAX_VALUE;

		for (Vector3f point : face.corners()) {
			left = Math.min(left, point.x);
			end = Math.max(end, point.x);
			bottom = Math.min(bottom, point.y);
			top = Math.max(top, point.y);
		}

		for (int y = Math.max(0, pixel(-top)); y <= Math.min(DRAWN - 1, pixel(-bottom)); y++) {
			for (int x = Math.max(0, pixel(left)); x <= Math.min(DRAWN - 1, pixel(end)); x++) {
				float offsetX = (x + 0.5f) / DRAWN - 0.5f - corner.x;
				float offsetY = 0.5f - (y + 0.5f) / DRAWN - corner.y;
				float across = (offsetX * down.y - offsetY * down.x) / area;
				float along = (right.x * offsetY - right.y * offsetX) / area;
				float depth = corner.z + across * right.z + along * down.z;
				int index = y * DRAWN + x;

				if (across < 0 || across > 1 || along < 0 || along > 1 || depth < depths[index]) {
					continue;
				}

				int color = shade(sample(face, across, along), face.tint(), face.light());

				if (color >>> 24 >= MIN_ALPHA) {
					pixels[index] = over(color, pixels[index]);

					if (color >>> 24 == 255) {
						depths[index] = depth;
					}
				}
			}
		}
	}

	private static int pixel(float position) {
		return (int) Math.floor((position + 0.5f) * DRAWN);
	}

	private static int sample(Face face, float across, float along) {
		float[][] uv = face.uv();
		float u = uv[0][0] + (uv[3][0] - uv[0][0]) * across + (uv[1][0] - uv[0][0]) * along;
		float v = uv[0][1] + (uv[3][1] - uv[0][1]) * across + (uv[1][1] - uv[0][1]) * along;
		BufferedImage texture = face.texture();
		return texture.getRGB(Math.clamp((int) (u * texture.getWidth()), 0, texture.getWidth() - 1), Math.clamp((int) (v * texture.getHeight()), 0, texture.getHeight() - 1));
	}

	private static int shade(int color, int tint, float light) {
		int red = Math.round((color >> 16 & 255) * (tint >> 16 & 255) / 255f * light);
		int green = Math.round((color >> 8 & 255) * (tint >> 8 & 255) / 255f * light);
		int blue = Math.round((color & 255) * (tint & 255) / 255f * light);
		return color & 0xFF000000 | red << 16 | green << 8 | blue;
	}

	private static int over(int front, int back) {
		int frontAlpha = front >>> 24;
		int backAlpha = (back >>> 24) * (255 - frontAlpha) / 255;
		int alpha = frontAlpha + backAlpha;
		int color = alpha << 24;

		for (int shift = 0; shift <= 16; shift += 8) {
			color |= ((front >> shift & 255) * frontAlpha + (back >> shift & 255) * backAlpha) / alpha << shift;
		}

		return color;
	}

	private static int average(int[] pixels, int left, int top) {
		int alpha = 0;
		int[] sum = new int[3];

		for (int y = top; y < top + SAMPLES; y++) {
			for (int x = left; x < left + SAMPLES; x++) {
				int color = pixels[y * DRAWN + x];
				alpha += color >>> 24;

				for (int i = 0; i < 3; i++) {
					sum[i] += (color >> i * 8 & 255) * (color >>> 24);
				}
			}
		}

		return alpha == 0 ? 0 : alpha / (SAMPLES * SAMPLES) << 24 | sum[2] / alpha << 16 | sum[1] / alpha << 8 | sum[0] / alpha;
	}

	private static int tint(JsonArray tints, int index) {
		if (index < 0 || index >= tints.size()) {
			return 0xFFFFFF;
		}

		JsonObject tint = tints.get(index).getAsJsonObject();
		JsonElement color = tint.has("value") ? tint.get("value") : tint.get("default");
		return color == null || !color.isJsonPrimitive() ? GRASS : color.getAsInt() & 0xFFFFFF;
	}

	private static JsonArray array(JsonObject object, String key) {
		return object.has(key) ? object.getAsJsonArray(key) : new JsonArray();
	}

	private static Vector3f vector(JsonElement value) {
		JsonArray values = value.getAsJsonArray();
		return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
	}

	private static float radians(float degrees) {
		return (float) Math.toRadians(degrees);
	}

	private static JsonObject cube() {
		return JsonParser.parseString("""
				{"elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
					"up": {"texture": "#particle"}, "north": {"texture": "#particle"}, "east": {"texture": "#particle"},
					"south": {"texture": "#particle"}, "west": {"texture": "#particle"}}}]}
				""").getAsJsonObject();
	}
}
