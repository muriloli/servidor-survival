package dev.servidorsurvival.client.dungeon;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** As poses em Java precisam ser as mesmas do protótipo, aprovadas pelo usuário. */
class VoxelRigTest {
	private record Pose(float awake, float time, boolean hunt, boolean fly, float fire, float beat, float @Nullable [] strike) implements VoxelRig.State {
		@Override
		public float look(float x, float z, float limit) {
			return Mth.clamp(0.3F, -limit, limit);
		}

		@Override
		public float pitch(float x, float y, float z, float limit) {
			return Mth.clamp(-0.2F, -limit, limit);
		}
	}

	private static final List<Pose> POSES = List.of(still(0, 0), still(0.4F, 1.7F), still(0.8F, 5.3F), still(1, 9.1F),
			new Pose(1, 3.3F, true, true, 0.6F, 0.5F, new float[] {0.4F, 0.7F, 3, 2, -4}));

	private static Pose still(float awake, float time) {
		return new Pose(awake, time, false, false, -1, 0, null);
	}

	@Test
	void posesMatchThePrototype() throws IOException {
		List<String> rows;
		try (InputStream in = getClass().getResourceAsStream("/poses-referencia.txt")) {
			rows = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
		}
		assertFalse(rows.isEmpty());
		for (String row : rows) {
			String[] words = row.split(" ");
			VoxelRig rig;
			try (InputStream in = getClass().getResourceAsStream("/assets/servidorsurvival/voxel/" + words[0] + ".bin")) {
				rig = VoxelRig.read(in);
			}
			@Nullable Matrix4f[] joints = rig.pose(POSES.get(Integer.parseInt(words[1])));
			assertEquals(words.length - 2, joints.length, row.substring(0, 20));
			for (int i = 0; i < joints.length; i++) {
				String name = words[0] + " " + words[1] + " peça " + i;
				assertEquals(words[i + 2].equals("-"), joints[i] == null, name);
				if (joints[i] != null) {
					String[] numbers = words[i + 2].split(",");
					float[] expected = new float[16];
					for (int n = 0; n < 16; n++) {
						expected[n] = Float.parseFloat(numbers[n]);
					}
					assertArrayEquals(expected, joints[i].get(new float[16]), 0.004F, name);
				}
			}
		}
	}
}
