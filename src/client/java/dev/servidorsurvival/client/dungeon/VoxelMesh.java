package dev.servidorsurvival.client.dungeon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Faces à vista de uma peça, prontas para desenhar. As de dentro saem uma vez só, quando o modelo carrega. */
final class VoxelMesh {
	private static final Direction[] SIDES = Direction.values();
	private static final int FLOATS = 20;
	/** Claridade do canto conforme quantos blocos encostam nele. */
	private static final float[] CORNER = {1, 0.8F, 0.65F, 0.5F};

	/** Faces de um lado só, para pular de uma vez as que estão de costas. */
	private static final class Side {
		final FloatArrayList vertices = new FloatArrayList();
		final IntArrayList colors = new IntArrayList();
		float[] points = {};
		int[] tints = {};

		void close() {
			points = vertices.toFloatArray();
			tints = colors.toIntArray();
		}
	}

	private final Side[] solid = sides();
	private final Side[] glass = sides();
	private final boolean emissive;
	final float[] low = new float[3];
	final float[] high = new float[3];

	private VoxelMesh(VoxelRig.Part part) {
		emissive = part.emissive();
		for (int i = 0; i < 3; i++) {
			low[i] = part.origin()[i];
			high[i] = part.origin()[i] + part.size()[i];
		}
	}

	private static Side[] sides() {
		Side[] sides = new Side[SIDES.length];
		for (int i = 0; i < sides.length; i++) {
			sides[i] = new Side();
		}
		return sides;
	}

	static List<VoxelMesh> bake(VoxelRig rig, BlockStateModelSet models, BlockColors colors) {
		BlockState[] states = rig.palette.stream().map(name -> BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState()).toArray(BlockState[]::new);
		List<VoxelMesh> meshes = new ArrayList<>();
		for (VoxelRig.Part part : rig.parts) {
			VoxelMesh mesh = new VoxelMesh(part);
			mesh.fill(part, states, models, colors);
			meshes.add(mesh);
		}
		return meshes;
	}

	private void fill(VoxelRig.Part part, BlockState[] states, BlockStateModelSet models, BlockColors colors) {
		boolean[] opaque = new boolean[states.length];
		for (int i = 0; i < states.length; i++) {
			opaque[i] = states[i].isSolidRender();
		}
		RandomSource random = RandomSource.create();
		List<BlockStateModelPart> pieces = new ArrayList<>();
		int[] size = part.size();
		for (int y = 0; y < size[1]; y++) {
			for (int z = 0; z < size[2]; z++) {
				for (int x = 0; x < size[0]; x++) {
					int cell = part.cell(x, y, z);
					if (cell == 0 || buried(part, opaque, x, y, z)) {
						continue;
					}
					pieces.clear();
					random.setSeed(Mth.getSeed(x, y, z));
					models.get(states[cell]).collectParts(random, pieces);
					for (BlockStateModelPart piece : pieces) {
						for (Direction side : SIDES) {
							int next = part.cell(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ());
							if (!opaque[next] && !states[cell].skipRendering(states[next], side)) {
								for (BakedQuad quad : piece.getQuads(side)) {
									add(part, opaque, states[cell], quad, x, y, z, colors);
								}
							}
						}
						for (BakedQuad quad : piece.getQuads(null)) {
							add(part, opaque, states[cell], quad, x, y, z, colors);
						}
					}
				}
			}
		}
		for (int i = 0; i < SIDES.length; i++) {
			solid[i].close();
			glass[i].close();
		}
	}

	private static boolean buried(VoxelRig.Part part, boolean[] opaque, int x, int y, int z) {
		for (Direction side : SIDES) {
			if (!opaque[part.cell(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ())]) {
				return false;
			}
		}
		return true;
	}

	private void add(VoxelRig.Part part, boolean[] opaque, BlockState state, BakedQuad quad, int x, int y, int z, BlockColors colors) {
		boolean clear = quad.materialInfo().layer() == ChunkSectionLayer.TRANSLUCENT;
		Side side = (clear ? glass : solid)[quad.direction().ordinal()];
		BlockTintSource tint = quad.materialInfo().isTinted() ? colors.getTintSource(state, quad.materialInfo().tintIndex()) : null;
		int color = tint == null ? -1 : ARGB.opaque(tint.color(state));
		boolean bright = emissive || state.getLightEmission() > 6 || quad.materialInfo().lightEmission() > 6;
		for (int i = 0; i < 4; i++) {
			Vector3fc at = quad.position(i);
			long uv = quad.packedUV(i);
			side.vertices.addElements(side.vertices.size(), new float[] {part.origin()[0] + x + at.x(), part.origin()[1] + y + at.y(), part.origin()[2] + z + at.z(), UVPair.unpackU(uv), UVPair.unpackV(uv)});
			float light = bright ? 1 : corner(part, opaque, quad.direction(), x, y, z, at);
			// O alfa não é usado nas faces inteiras, então guarda se elas brilham.
			side.colors.add(ARGB.color(bright ? 255 : 0, (int) (ARGB.red(color) * light), (int) (ARGB.green(color) * light), (int) (ARGB.blue(color) * light)));
		}
	}

	private static float corner(VoxelRig.Part part, boolean[] opaque, Direction side, int x, int y, int z, Vector3fc at) {
		int fx = x + side.getStepX(), fy = y + side.getStepY(), fz = z + side.getStepZ();
		int sx = at.x() > 0.5F ? 1 : -1, sy = at.y() > 0.5F ? 1 : -1, sz = at.z() > 0.5F ? 1 : -1;
		boolean a, b, both;
		switch (side.getAxis()) {
			case X -> {
				a = opaque[part.cell(fx, fy + sy, fz)];
				b = opaque[part.cell(fx, fy, fz + sz)];
				both = opaque[part.cell(fx, fy + sy, fz + sz)];
			}
			case Y -> {
				a = opaque[part.cell(fx + sx, fy, fz)];
				b = opaque[part.cell(fx, fy, fz + sz)];
				both = opaque[part.cell(fx + sx, fy, fz + sz)];
			}
			default -> {
				a = opaque[part.cell(fx + sx, fy, fz)];
				b = opaque[part.cell(fx, fy + sy, fz)];
				both = opaque[part.cell(fx + sx, fy + sy, fz)];
			}
		}
		return CORNER[a && b ? 3 : (a ? 1 : 0) + (b ? 1 : 0) + (both ? 1 : 0)];
	}

	boolean hasGlass() {
		for (Side side : glass) {
			if (side.points.length > 0) {
				return true;
			}
		}
		return false;
	}

	int faces() {
		int faces = 0;
		for (int i = 0; i < SIDES.length; i++) {
			faces += (solid[i].points.length + glass[i].points.length) / FLOATS;
		}
		return faces;
	}

	/** {@code matrix} leva da peça para a câmera, então a origem é o olho do jogador. */
	void draw(Matrix4f matrix, VertexConsumer out, boolean clear, int light) {
		Vector3f eye = new Matrix4f(matrix).invert().transformPosition(new Vector3f());
		Vector3f normal = new Vector3f(), point = new Vector3f();
		Side[] sides = clear ? glass : solid;
		for (Direction direction : SIDES) {
			Side side = sides[direction.ordinal()];
			int axis = direction.getAxis().ordinal();
			float facing = direction.getAxisDirection().getStep(), camera = eye.get(axis) * facing;
			matrix.transformDirection(direction.getStepX(), direction.getStepY(), direction.getStepZ(), normal).normalize();
			float shade = emissive ? 1 : normal.x * normal.x * 0.6F + normal.z * normal.z * 0.8F + normal.y * normal.y * (normal.y > 0 ? 1 : 0.5F);
			float[] points = side.points;
			for (int at = 0, vertex = 0; at < points.length; at += FLOATS) {
				if (camera <= points[at + axis] * facing) {
					vertex += 4;
					continue;
				}
				for (int k = at; k < at + FLOATS; k += 5) {
					int tint = side.tints[vertex++];
					boolean bright = tint >>> 24 != 0;
					float dim = bright ? 1 : shade;
					matrix.transformPosition(points[k], points[k + 1], points[k + 2], point);
					out.addVertex(point.x, point.y, point.z)
							.setColor((int) ((tint >> 16 & 255) * dim), (int) ((tint >> 8 & 255) * dim), (int) ((tint & 255) * dim), 255)
							.setUv(points[k + 3], points[k + 4]).setLight(bright ? LightCoordsUtil.FULL_BRIGHT : light).setNormal(normal.x, normal.y, normal.z);
				}
			}
		}
	}
}
