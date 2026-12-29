package dev.servidorsurvival.client.firearm;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.firearm.FirearmArmor;
import dev.servidorsurvival.firearm.Firearms;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.joml.Vector3f;

/** Desenha as armaduras do atirador presas às peças do corpo, com os modelos gerados por {@code scripts/armas/armaduras.py}. */
final class FirearmArmorRenderer implements ArmorRenderer {
	private static final TypeToken<Map<String, List<float[]>>> PARTS = new TypeToken<>() {
	};
	private static final int CORNER = 5;

	private final Identifier texture;
	private final Map<String, List<float[]>> parts;

	private FirearmArmorRenderer(FirearmArmor armor, ResourceManager resources) {
		texture = ServidorSurvival.id("textures/entity/armor/" + armor.key() + ".png");

		try (Reader reader = resources.openAsReader(ServidorSurvival.id("armor/" + armor.key() + ".json"))) {
			parts = new Gson().fromJson(reader, PARTS);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static void register() {
		for (FirearmArmor armor : FirearmArmor.values()) {
			ArmorRenderer.register(context -> new FirearmArmorRenderer(armor, context.getResourceManager()), Firearms.armor(armor).toArray(ItemLike[]::new));
		}
	}

	@Override
	public void render(PoseStack matrices, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light,
			HumanoidModel<HumanoidRenderState> model) {
		if (state.isBaby && state.entityType != EntityTypes.ARMOR_STAND) {
			return;
		}

		boolean foil = stack.hasFoil();
		matrices.pushPose();
		model.root().translateAndRotate(matrices);

		switch (slot) {
			case HEAD -> submit(matrices, collector, model.head, "head", light, foil);
			case CHEST -> {
				submit(matrices, collector, model.body, "body", light, foil);
				submit(matrices, collector, model.rightArm, "right_arm", light, foil);
				submit(matrices, collector, model.leftArm, "left_arm", light, foil);
			}
			case LEGS -> {
				submit(matrices, collector, model.rightLeg, "right_leg", light, foil);
				submit(matrices, collector, model.leftLeg, "left_leg", light, foil);
			}
			case FEET -> {
				submit(matrices, collector, model.rightLeg, "right_boot", light, foil);
				submit(matrices, collector, model.leftLeg, "left_boot", light, foil);
			}
			default -> {
			}
		}

		matrices.popPose();
	}

	private void submit(PoseStack matrices, SubmitNodeCollector collector, ModelPart bone, String part, int light, boolean foil) {
		matrices.pushPose();
		bone.translateAndRotate(matrices);
		submit(matrices, collector, RenderTypes.armorCutoutNoCull(texture), part, light, 0);

		if (foil) {
			submit(matrices, collector, RenderTypes.armorEntityGlint(), part, light, 1);
		}

		matrices.popPose();
	}

	private void submit(PoseStack matrices, SubmitNodeCollector collector, RenderType type, String part, int light, int order) {
		collector.order(order).submitCustomGeometry(matrices, type, (pose, buffer) -> parts.get(part).forEach(quad -> draw(pose, buffer, quad, light)));
	}

	private static void draw(PoseStack.Pose pose, VertexConsumer buffer, float[] quad, int light) {
		Vector3f side = corner(quad, 3).sub(corner(quad, 0));
		Vector3f normal = corner(quad, 1).sub(corner(quad, 0)).cross(side).normalize();

		for (int i = 0; i < quad.length; i += CORNER) {
			buffer.addVertex(pose, quad[i], quad[i + 1], quad[i + 2]).setColor(-1).setUv(quad[i + 3], quad[i + 4])
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal);
		}
	}

	private static Vector3f corner(float[] quad, int index) {
		return new Vector3f(quad[index * CORNER], quad[index * CORNER + 1], quad[index * CORNER + 2]);
	}
}
