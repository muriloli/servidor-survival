package dev.servidorsurvival.vfx;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassHierarchyResolver.ClassHierarchyInfo;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Troca os nomes e as chamadas da 26.3 pelos da 26.2. O que a 26.2 não tem vai para as classes de {@code client.vfx}. */
final class VfxTranslator {
	static final String MOD = "com/shinyflvres/immersivevfx/";
	private static final String BRIDGE = "dev/servidorsurvival/client/vfx/";
	private static final String RENDERPEARL = "com/mojang/renderpearl/";
	private static final Pattern GAME_NAME = Pattern.compile("(?:com/mojang|net/minecraft)/[\\w/$]+");
	private static final Map<String, String> RENAMED = Map.of(
			"com/mojang/renderpearl/api/pipeline/CompiledRenderPipeline", "com/mojang/blaze3d/pipeline/RenderPipeline",
			"com/mojang/renderpearl/frontend/FrontendRenderPipeline", "com/mojang/blaze3d/pipeline/RenderPipeline",
			"com/mojang/renderpearl/frontend/FrontendRenderPass", "com/mojang/blaze3d/systems/RenderPass",
			"com/mojang/blaze3d/pipeline/PipelineCache", BRIDGE + "PipelineCache",
			"net/minecraft/server/packs/resources/ResourceManager$Selector", BRIDGE + "ResourceSelector",
			"net/minecraft/client/renderer/DynamicGpuData$ChunkSectionInfo", BRIDGE + "ChunkSectionInfo");

	private final Map<String, String> blazeNames = new HashMap<>();
	private final Set<String> blazeClasses = new HashSet<>();
	private final Map<String, String> replacements = new HashMap<>();
	private final Set<String> disabledMixins = new HashSet<>();
	private final Map<String, Set<String>> disabledMethods = new HashMap<>();
	private final Map<ClassDesc, ClassHierarchyInfo> hierarchy = new HashMap<>();
	private final Function<String, byte @Nullable []> reader;

	VfxTranslator(List<String> replacements, List<String> disabled, Function<String, byte @Nullable []> reader) {
		this.reader = reader;

		for (String line : replacements) {
			String[] parts = line.split("\\s+");
			this.replacements.put(parts[0], parts[1]);
		}

		for (String line : disabled) {
			String[] parts = line.split("#");

			if (parts.length == 1) {
				disabledMixins.add(line);
			} else {
				disabledMethods.put(parts[0], Set.of(parts[1].split(",")));
			}
		}
	}

	void addGameClass(byte[] bytes) {
		ClassModel model = ClassFile.of().parse(bytes);
		String name = model.thisClass().asInternalName();
		blazeNames.put(simpleName(name), name);

		if (!isInterface(model)) {
			blazeClasses.add(name);
		}
	}

	String rename(String name) {
		String renamed = RENAMED.get(name);

		if (renamed != null) {
			return renamed;
		}

		if (name.startsWith("net/minecraft/client/renderer/oit/")) {
			return BRIDGE + simpleName(name);
		}

		if (name.startsWith("net/minecraft/client/renderer/DynamicGpuData")) {
			return name.replace("DynamicGpuData", "DynamicUniforms");
		}

		return name.startsWith(RENDERPEARL) ? blazeNames.getOrDefault(simpleName(name), name) : name;
	}

	byte[] translate(String name, byte[] original) throws IOException {
		ClassFile classFile = ClassFile.of(ClassFile.StackMapsOption.GENERATE_STACK_MAPS, ClassFile.AttributesProcessingOption.DROP_UNSTABLE_ATTRIBUTES,
				ClassFile.ClassHierarchyResolverOption.of(resolver()));
		ClassModel model = classFile.parse(renameConstants(original));
		String simpleName = simpleName(name);

		if (disabledMixins.contains(simpleName)) {
			return classFile.transformClass(model, ClassTransform.dropping(element -> element instanceof MethodModel || element instanceof FieldModel));
		}

		if (simpleName.equals("VfxMixinPlugin")) {
			return classFile.transformClass(model, ClassTransform.transformingMethodBodies(
					method -> method.methodName().equalsString("shouldApplyMixin"), refuseDisabledMixins()));
		}

		Set<String> disabled = disabledMethods.getOrDefault(simpleName, Set.of());
		ClassTransform calls = ClassTransform.transformingMethodBodies(this::replaceCall);
		return classFile.transformClass(model, ClassTransform.dropping(element -> element instanceof MethodModel method
				&& disabled.contains(method.methodName().stringValue().replace("immersivevfx$", ""))).andThen(calls));
	}

	/** Troca os textos da tabela de constantes, e com isso muda de uma vez nomes, assinaturas e alvos dos mixins. */
	private byte[] renameConstants(byte[] original) throws IOException {
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(original));
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(original.length + 512);
		DataOutputStream out = new DataOutputStream(bytes);
		out.writeLong(in.readLong());
		int count = in.readUnsignedShort();
		out.writeShort(count);

		for (int i = 1; i < count; i++) {
			int tag = in.readUnsignedByte();
			out.writeByte(tag);

			switch (tag) {
				case 1 -> out.writeUTF(GAME_NAME.matcher(in.readUTF()).replaceAll(match -> Matcher.quoteReplacement(rename(match.group()))));
				case 7, 8, 16, 19, 20 -> out.writeShort(in.readUnsignedShort());
				case 15 -> {
					out.writeByte(in.readUnsignedByte());
					out.writeShort(in.readUnsignedShort());
				}
				case 5, 6 -> {
					out.writeLong(in.readLong());
					i++;
				}
				default -> out.writeInt(in.readInt());
			}
		}

		in.transferTo(out);
		return bytes.toByteArray();
	}

	private CodeTransform refuseDisabledMixins() {
		return new CodeTransform() {
			@Override
			public void atStart(CodeBuilder code) {
				MethodTypeDesc endsWith = MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String);

				for (String mixin : disabledMixins) {
					code.aload(2).ldc("." + mixin).invokevirtual(ConstantDescs.CD_String, "endsWith", endsWith)
							.ifThen(block -> block.iconst_0().ireturn());
				}
			}

			@Override
			public void accept(CodeBuilder code, CodeElement element) {
				code.with(element);
			}
		};
	}

	private void replaceCall(CodeBuilder code, CodeElement element) {
		boolean replaced = switch (element) {
			case InvokeInstruction call -> replaceMethod(code, call);
			case FieldInstruction field -> replaceField(code, field);
			default -> false;
		};

		if (!replaced) {
			code.with(element);
		}
	}

	private boolean replaceMethod(CodeBuilder code, InvokeInstruction call) {
		String owner = call.owner().asInternalName();
		String key = owner + "." + call.name().stringValue();
		String replacement = replacements.getOrDefault(key + call.type().stringValue(), replacements.get(key));
		MethodTypeDesc type = call.typeSymbol();

		if (replacement == null) {
			if (call.opcode() == Opcode.INVOKEINTERFACE && blazeClasses.contains(owner)) {
				code.invokevirtual(call.owner().asSymbol(), call.name().stringValue(), type);
				return true;
			}

			return false;
		}

		if (replacement.equals("SEM_ULTIMO")) {
			int last = type.parameterCount() - 1;
			code.pop().invokespecial(call.owner().asSymbol(), "<init>", type.dropParameterTypes(last, last + 1));
			return true;
		}

		if (call.opcode() != Opcode.INVOKESTATIC) {
			type = type.insertParameterTypes(0, call.owner().asSymbol());
		}

		invokeBridge(code, replacement, type);
		return true;
	}

	private boolean replaceField(CodeBuilder code, FieldInstruction field) {
		String replacement = replacements.get(field.owner().asInternalName() + "." + field.name().stringValue());

		if (replacement == null) {
			return false;
		}

		switch (field.opcode()) {
			case GETSTATIC -> invokeBridge(code, replacement, MethodTypeDesc.of(field.typeSymbol()));
			case GETFIELD -> invokeBridge(code, replacement, MethodTypeDesc.of(field.typeSymbol(), field.owner().asSymbol()));
			default -> {
				return false;
			}
		}

		return true;
	}

	private static void invokeBridge(CodeBuilder code, String replacement, MethodTypeDesc type) {
		String[] parts = replacement.split("\\.");
		code.invokestatic(ClassDesc.ofInternalName(BRIDGE + parts[0]), parts[1], type);
	}

	/** O Java confere os tipos ao carregar a classe. Aqui a hierarquia é lida dos arquivos, sem carregar nada antes da hora. */
	private ClassHierarchyResolver resolver() {
		return type -> hierarchy.computeIfAbsent(type, key -> {
			String descriptor = key.descriptorString();
			byte[] bytes = reader.apply(descriptor.substring(1, descriptor.length() - 1));

			if (bytes == null) {
				return ClassHierarchyInfo.ofInterface();
			}

			ClassModel model = ClassFile.of().parse(bytes);
			return isInterface(model) ? ClassHierarchyInfo.ofInterface() : ClassHierarchyInfo.ofClass(
					model.superclass().map(parent -> ClassDesc.ofInternalName(rename(parent.asInternalName()))).orElse(null));
		});
	}

	private static boolean isInterface(ClassModel model) {
		return (model.flags().flagsMask() & ClassFile.ACC_INTERFACE) != 0;
	}

	private static String simpleName(String name) {
		return name.substring(name.lastIndexOf('/') + 1);
	}
}
