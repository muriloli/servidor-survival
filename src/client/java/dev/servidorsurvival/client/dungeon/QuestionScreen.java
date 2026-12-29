package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** Pergunta do servidor: bênção, pacto, sair, entrar no portal. Também se responde pelos números. */
final class QuestionScreen extends DungeonScreen {
	private static final int WIDTH = 260;
	private static final int BUTTON = 20;
	private static final int GAP = 6;

	private final DungeonPayloads.Question question;
	private List<FormattedCharSequence> note = List.of();
	private final int[] tops = new int[4];

	QuestionScreen(DungeonPayloads.Question question) {
		super(question.title());
		this.question = question;
	}

	@Override
	protected void init() {
		int inner = Math.min(WIDTH, width - 8) - 20;
		note = font.split(question.note(), inner);
		int y = 24 + note.size() * 10 + 4;
		for (int i = 0; i < question.options().size(); i++) {
			tops[i] = y;
			y += BUTTON + lines(i, inner).size() * 10 + GAP;
		}
		panel(WIDTH, y + 4);
		for (int i = 0; i < question.options().size(); i++) {
			int index = i;
			addRenderableWidget(Button.builder(question.options().get(i).name(), pressed -> answer(index)).bounds(left + 10, top + tops[i], panelWidth - 20, BUTTON).build());
		}
	}

	private List<FormattedCharSequence> lines(int option, int inner) {
		return font.split(question.options().get(option).text(), inner);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		for (int i = 0; i < note.size(); i++) {
			graphics.centeredText(font, note.get(i), left + panelWidth / 2, top + 24 + i * 10, GRAY);
		}
		for (int i = 0; i < question.options().size(); i++) {
			DungeonPayloads.Option option = question.options().get(i);
			if (!option.icon().isEmpty()) {
				BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(option.icon())).ifPresent(item -> graphics.item(new ItemStack(item), left + 13, top + tops[index(option)] + 2));
			}
			int y = top + tops[i] + BUTTON + 2;
			for (FormattedCharSequence line : lines(i, panelWidth - 20)) {
				graphics.centeredText(font, line, left + panelWidth / 2, y, GRAY);
				y += 10;
			}
		}
	}

	private int index(DungeonPayloads.Option option) {
		return question.options().indexOf(option);
	}

	private void answer(int option) {
		ClientState.send(new DungeonPayloads.Answer(question.id(), option));
		onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int digit = event.key() - '1';
		if (digit >= 0 && digit < question.options().size()) {
			answer(digit);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return !question.firm();
	}
}
