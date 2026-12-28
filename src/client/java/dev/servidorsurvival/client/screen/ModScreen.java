package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ServerPayloads;
import java.math.BigDecimal;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** O que as páginas do livro e as telas inteiras têm em comum: dados do servidor, avisos e textos. */
public abstract class ModScreen extends Screen {
	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int GRAY = 0xFFB0B0B0;
	protected static final int GOLD = 0xFFFFC94D;
	protected static final int GREEN = 0xFF7CE07C;
	protected static final int RED = 0xFFFF7B7B;

	private static final int NOTICE_MILLIS = 6000;

	private ServerPayloads.@Nullable Notice notice;
	private long noticeUntil;

	protected ModScreen(Component title) {
		super(title);
	}

	@Override
	public void added() {
		requestData();
	}

	/** Pede ao servidor o que a tela mostra. */
	protected abstract void requestData();

	/** Monta os botões. Só é chamado depois que a configuração chegou. */
	protected abstract void build(GameConfig config);

	protected abstract void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY);

	public void dataChanged() {
		rebuildWidgets();
	}

	public void showNotice(ServerPayloads.Notice notice) {
		this.notice = notice;
		noticeUntil = Util.getMillis() + NOTICE_MILLIS;
	}

	@Override
	protected void init() {
		GameConfig config = ClientState.config();

		if (config != null) {
			build(config);
		}
	}

	protected ServerPayloads.@Nullable Notice visibleNotice() {
		return Util.getMillis() < noticeUntil ? notice : null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	protected static Component text(String key, Object... arguments) {
		return Component.translatable("servidorsurvival.screen." + key, arguments);
	}

	protected static Component money(long amount) {
		return text("money", number(amount));
	}

	/** Taxa que o jogador paga, já com os descontos das habilidades e da classe. */
	protected static String fee(GameConfig config, int percent, String perk) {
		ServerPayloads.Profile profile = ClientState.profile();
		double discount = profile == null ? 0 : config.perk(profile.classId(), profile.skills(), perk);
		return decimal(Math.max(0, percent - discount));
	}

	protected static String decimal(double value) {
		return new BigDecimal(String.valueOf(value)).stripTrailingZeros().toPlainString().replace('.', ',');
	}

	protected static Component timeLeft(long seconds) {
		return seconds >= 3600 ? text("hours", seconds / 3600) : text("minutes", Math.max(1, seconds / 60));
	}

	protected static String number(long amount) {
		return String.format(Locale.of("pt", "BR"), "%,d", amount);
	}

	/** 0 se não for um número positivo; o servidor confere de novo. */
	protected static long parse(String value) {
		try {
			return Math.max(0, Long.parseLong(value.strip().replace(".", "")));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
