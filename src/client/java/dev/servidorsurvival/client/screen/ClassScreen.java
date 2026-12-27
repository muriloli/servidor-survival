package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class ClassScreen extends ModScreen {
	private static final int ROW_HEIGHT = 26;

	private final List<ItemStack> icons = new ArrayList<>();
	private String confirming = "";

	public ClassScreen() {
		super(Tab.CLASS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.Profile profile = ClientState.profile();
		List<ClassDefinition> classes = config.classes().classes();
		icons.clear();
		classes.forEach(type -> icons.add(BuiltInRegistries.ITEM.getOptional(Identifier.parse(type.icon())).map(ItemStack::new).orElse(ItemStack.EMPTY)));

		if (profile == null) {
			return;
		}

		for (int i = 0; i < classes.size(); i++) {
			ClassDefinition type = classes.get(i);
			boolean chosen = profile.classId().equals(type.id());
			Component label = text(chosen ? "chosen" : confirming.equals(type.id()) ? "confirm" : "choose");
			Button choose = button(label, PANEL_WIDTH - PADDING - 70, rowY(i) + 2, 70, () -> choose(type));
			choose.active = profile.classId().isEmpty() && profile.level() >= config.progression().unlockLevel(Progression.CLASS);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		write(graphics, text("class_hint", config.progression().unlockLevel(Progression.CLASS)), PADDING, CONTENT_TOP, GRAY);
		List<ClassDefinition> classes = config.classes().classes();

		for (int i = 0; i < classes.size(); i++) {
			graphics.item(icons.get(i), left + PADDING, top + rowY(i) + 2);
			writeFitted(graphics, classes.get(i).name(), PADDING + 22, rowY(i) + 1, 200, WHITE);
			writeFitted(graphics, classes.get(i).description(), PADDING + 22, rowY(i) + 12, 208, GRAY);
		}
	}

	private void choose(ClassDefinition type) {
		if (confirming.equals(type.id())) {
			ClientState.send(new ClientPayloads.ChooseClass(type.id()));
			confirming = "";
		} else {
			confirming = type.id();
		}

		rebuildWidgets();
	}

	private static int rowY(int index) {
		return CONTENT_TOP + 14 + index * ROW_HEIGHT;
	}
}
