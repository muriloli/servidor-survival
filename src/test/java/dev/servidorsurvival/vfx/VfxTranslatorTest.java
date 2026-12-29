package dev.servidorsurvival.vfx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VfxTranslatorTest {
	private static final String MIXIN = VfxTranslator.MOD + "mixin/ExampleMixin";
	private static final ClassDesc NEW_PASS = ClassDesc.of("com.mojang.renderpearl.api.commands.RenderPass");
	private static final ClassDesc OLD_PASS = ClassDesc.of("com.mojang.blaze3d.systems.RenderPass");
	private VfxTranslator translator;

	@BeforeEach
	void createTranslator() {
		translator = new VfxTranslator(List.of("com/mojang/blaze3d/systems/RenderPass.isClosed VfxBridge.isClosed"),
				List.of("WholeMixin", "ExampleMixin#removed"), name -> null);
		translator.addGameClass(ClassFile.of().build(OLD_PASS, builder -> {
		}));
	}

	@Test
	void findsTheOldPackageOfRenderClasses() {
		assertEquals("com/mojang/blaze3d/systems/RenderPass", translator.rename("com/mojang/renderpearl/api/commands/RenderPass"));
		assertEquals("com/mojang/blaze3d/systems/RenderPass", translator.rename("com/mojang/renderpearl/frontend/FrontendRenderPass"));
		assertEquals("net/minecraft/client/renderer/DynamicUniforms", translator.rename("net/minecraft/client/renderer/DynamicGpuData"));
		assertEquals("dev/servidorsurvival/client/vfx/OitStage", translator.rename("net/minecraft/client/renderer/oit/OitStage"));
		assertEquals("net/minecraft/client/Minecraft", translator.rename("net/minecraft/client/Minecraft"));
	}

	@Test
	void sendsMissingCallsToTheBridge() throws IOException {
		InvokeInstruction call = onlyCall(translate(MIXIN, code -> code.aload(0)
				.invokeinterface(NEW_PASS, "isClosed", MethodTypeDesc.of(ConstantDescs.CD_boolean)).pop().return_()));

		assertEquals("dev/servidorsurvival/client/vfx/VfxBridge", call.owner().asInternalName());
		assertEquals(MethodTypeDesc.of(ConstantDescs.CD_boolean, OLD_PASS), call.typeSymbol());
	}

	@Test
	void callsClassesThatUsedToBeInterfaces() throws IOException {
		InvokeInstruction call = onlyCall(translate(MIXIN, code -> code.aload(0)
				.invokeinterface(NEW_PASS, "close", MethodTypeDesc.of(ConstantDescs.CD_void)).return_()));

		assertEquals(OLD_PASS, call.owner().asSymbol());
		assertFalse(call.isInterface());
	}

	@Test
	void removesOnlyWhatIsDisabled() throws IOException {
		assertEquals(List.of("kept"), methodNames(translate(MIXIN, CodeBuilder::return_)));
		assertTrue(translate(VfxTranslator.MOD + "mixin/WholeMixin", CodeBuilder::return_).methods().isEmpty());
	}

	private ClassModel translate(String name, Consumer<CodeBuilder> body) throws IOException {
		MethodTypeDesc type = MethodTypeDesc.of(ConstantDescs.CD_void, NEW_PASS);
		byte[] original = ClassFile.of().build(ClassDesc.ofInternalName(name), builder -> builder
				.withMethodBody("kept", type, ClassFile.ACC_STATIC, body)
				.withMethodBody("immersivevfx$removed", type, ClassFile.ACC_STATIC, CodeBuilder::return_));
		return ClassFile.of().parse(translator.translate(name, original));
	}

	private static List<String> methodNames(ClassModel model) {
		return model.methods().stream().map(method -> method.methodName().stringValue()).toList();
	}

	private static InvokeInstruction onlyCall(ClassModel model) {
		return model.methods().getFirst().code().orElseThrow().elementStream()
				.filter(InvokeInstruction.class::isInstance).map(InvokeInstruction.class::cast).findFirst().orElseThrow();
	}
}
