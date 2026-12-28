package dev.servidorsurvival.vfx;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.game.patch.GameTransformer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Faz o ImmersiveVFX da 26.3 abrir na 26.2, traduzindo o mod na memória. O arquivo dele não muda.
 * É um LanguageAdapter porque o Fabric cria os adaptadores antes de carregar as classes e os mixins dos mods.
 */
public final class VfxAdapter implements LanguageAdapter {
	private static final Logger LOGGER = LoggerFactory.getLogger("ServidorSurvival");
	private static final String MOD_ID = "immersivevfx";
	private static final String MOD_VERSION = "2.4.0";
	private static final String GAME_VERSION = "26.2";
	private static final String RESOURCES = "/servidorsurvival/immersivevfx/";
	private static boolean active;

	public VfxAdapter() {
		FabricLoader loader = FabricLoader.getInstance();
		ModContainer mod = loader.getModContainer(MOD_ID).orElse(null);

		if (loader.getEnvironmentType() != EnvType.CLIENT || mod == null) {
			return;
		}

		String version = mod.getMetadata().getVersion().getFriendlyString();

		if (!version.equals(MOD_VERSION) || !loader.getRawGameVersion().equals(GAME_VERSION)) {
			LOGGER.warn("A ponte só conhece o ImmersiveVFX {} no Minecraft {}. O {} fica como está.", MOD_VERSION, GAME_VERSION, version);
			return;
		}

		try {
			translate(loader, mod);
			active = true;
		} catch (IOException | ReflectiveOperationException e) {
			throw new IllegalStateException("Não foi possível adaptar o ImmersiveVFX. Tire o arquivo dele da pasta mods para jogar.", e);
		}
	}

	public static boolean active() {
		return active;
	}

	private static void translate(FabricLoader loader, ModContainer mod) throws IOException, ReflectiveOperationException {
		long start = System.nanoTime();
		List<Path> roots = loader.getAllMods().stream().flatMap(container -> container.getRootPaths().stream()).toList();
		VfxTranslator translator = new VfxTranslator(lines("trocas.txt"), lines("desligados.txt"), name -> read(roots, name));

		for (Path root : loader.getModContainer("minecraft").orElseThrow().getRootPaths()) {
			for (Path path : classes(root.resolve("com/mojang/blaze3d"))) {
				translator.addGameClass(Files.readAllBytes(path));
			}
		}

		Map<String, byte[]> patched = patchedClasses();
		int count = 0;

		for (Path root : mod.getRootPaths()) {
			for (Path path : classes(root.resolve(VfxTranslator.MOD))) {
				String name = root.relativize(path).toString().replace('\\', '/').replace(".class", "");
				patched.put(name.replace('/', '.'), translator.translate(name, Files.readAllBytes(path)));
				count++;
			}
		}

		LOGGER.info("ImmersiveVFX adaptado à {}: {} classes em {} ms", GAME_VERSION, count, (System.nanoTime() - start) / 1_000_000);
	}

	/** O Fabric lê as classes deste mapa antes de procurar nos arquivos. Não há API pública para isso. */
	@SuppressWarnings("unchecked")
	private static Map<String, byte[]> patchedClasses() throws ReflectiveOperationException {
		var field = GameTransformer.class.getDeclaredField("patchedClasses");
		field.setAccessible(true);
		return (Map<String, byte[]>) field.get(FabricLoaderImpl.INSTANCE.getGameProvider().getEntrypointTransformer());
	}

	private static List<Path> classes(Path folder) throws IOException {
		if (Files.notExists(folder)) {
			return List.of();
		}

		try (Stream<Path> files = Files.walk(folder)) {
			return files.filter(path -> path.toString().endsWith(".class")).toList();
		}
	}

	private static byte[] read(List<Path> roots, String name) {
		try {
			for (Path root : roots) {
				Path path = root.resolve(name + ".class");

				if (Files.exists(path)) {
					return Files.readAllBytes(path);
				}
			}

			try (InputStream in = ClassLoader.getSystemResourceAsStream(name + ".class")) {
				return in == null ? null : in.readAllBytes();
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static List<String> lines(String file) throws IOException {
		try (InputStream in = VfxAdapter.class.getResourceAsStream(RESOURCES + file)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::strip)
					.filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
		}
	}

	@Override
	public <T> T create(ModContainer mod, String value, Class<T> type) {
		throw new UnsupportedOperationException();
	}
}
