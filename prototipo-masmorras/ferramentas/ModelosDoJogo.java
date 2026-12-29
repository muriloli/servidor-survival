import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.LayerDefinitions;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.server.Bootstrap;

/** Lê a forma real dos mobs direto do jogo instalado. O resultado fica só nesta máquina. */
public class ModelosDoJogo {
	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Map<ModelLayerLocation, LayerDefinition> roots = LayerDefinitions.createRoots();
		if (args.length < 2) {
			roots.keySet().stream().map(l -> l.model().getPath() + "#" + l.layer()).sorted().forEach(name -> System.out.println(name));
			return;
		}
		Set<String> wanted = Set.copyOf(List.of(args).subList(1, args.length));
		JsonObject result = new JsonObject();
		for (Map.Entry<ModelLayerLocation, LayerDefinition> entry : roots.entrySet()) {
			String name = entry.getKey().model().getPath() + "#" + entry.getKey().layer();
			if (wanted.contains(name)) result.add(name, part(entry.getValue().bakeRoot()));
		}
		Files.writeString(Path.of(args[0]), result.toString());
	}

	private static JsonObject part(ModelPart part) throws Exception {
		JsonObject json = new JsonObject();
		PartPose pose = part.getInitialPose();
		json.add("pose", numbers(pose.x(), pose.y(), pose.z(), pose.xRot(), pose.yRot(), pose.zRot(), pose.xScale(), pose.yScale(), pose.zScale()));
		JsonArray quads = new JsonArray();
		var cubes = ModelPart.class.getDeclaredField("cubes");
		cubes.setAccessible(true);
		for (Object cube : (List<?>) cubes.get(part)) {
			for (ModelPart.Polygon polygon : ((ModelPart.Cube) cube).polygons) {
				JsonArray quad = new JsonArray();
				for (ModelPart.Vertex v : polygon.vertices()) for (float n : new float[] {v.x(), v.y(), v.z(), v.u(), v.v()}) quad.add(Math.round(n * 10000) / 10000.0);
				quads.add(quad);
			}
		}
		json.add("quads", quads);
		JsonObject children = new JsonObject();
		var field = ModelPart.class.getDeclaredField("children");
		field.setAccessible(true);
		for (Map.Entry<?, ?> child : ((Map<?, ?>) field.get(part)).entrySet()) children.add((String) child.getKey(), part((ModelPart) child.getValue()));
		json.add("children", children);
		return json;
	}

	private static JsonArray numbers(float... values) {
		JsonArray array = new JsonArray();
		for (float v : values) array.add(Math.round(v * 100000) / 100000.0);
		return array;
	}
}
