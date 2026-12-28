package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.BookLook;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.OpenBook;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.ItemStack;

/** Um escudo por classe à esquerda e, à direita, o que muda com a que está aberta. */
public final class ClassScreen extends BookScreen {
	private static final int SHIELDS_PER_ROW = 3;
	private static final int SHIELD_WIDTH = 46;
	private static final int SHIELD_HEIGHT = 66;
	private static final int ACTION_Y = TOP + 158;

	private String viewed = "";
	private boolean confirming;

	public ClassScreen() {
		super(Chapter.CLASS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.Profile profile = ClientState.profile();
		List<ClassDefinition> classes = config.classes().classes();

		if (viewed.isEmpty() && profile != null) {
			viewed = profile.classId().isEmpty() ? classes.getFirst().id() : profile.classId();
		}

		for (int i = 0; i < classes.size(); i++) {
			ClassDefinition type = classes.get(i);
			area(Component.literal(type.name()), shieldX(i), shieldY(i), SHIELD_WIDTH, SHIELD_HEIGHT, () -> {
				viewed = type.id();
				confirming = false;
				rebuildWidgets();
			});
		}

		if (profile == null || profile.classId().equals(viewed)) {
			return;
		}

		int required = config.progression().unlockLevel(Progression.CLASS);
		Component label = !profile.classId().isEmpty() ? text("class_taken") : profile.level() < required ? text("needs_level", required)
				: text(confirming ? "confirm_class" : "choose");
		Button choose = button(label, RIGHT, ACTION_Y, COLUMN, this::choose);
		choose.active = profile.classId().isEmpty() && profile.level() >= required;
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		ServerPayloads.Profile profile = ClientState.profile();
		List<ClassDefinition> classes = config.classes().classes();

		for (int i = 0; i < classes.size(); i++) {
			String id = classes.get(i).id();
			boolean lost = profile != null && !profile.classId().isEmpty() && !profile.classId().equals(id) && !viewed.equals(id);
			PageArt.shield(page, shieldX(i) + 3, shieldY(i), 40, lost ? 0xFFB99C68 : BookLook.of(id).field());
		}

		config.classById(viewed).ifPresent(type -> paintHeading(page, Component.literal(type.name()), RIGHT));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		List<ClassDefinition> classes = config.classes().classes();

		for (int i = 0; i < classes.size(); i++) {
			ClassDefinition type = classes.get(i);
			boolean picked = viewed.equals(type.id()) || isOver(shieldX(i), shieldY(i), SHIELD_WIDTH, SHIELD_HEIGHT, mouseX, mouseY);
			drawItem(graphics, stack(type.icon()), shieldX(i) + 7, shieldY(i) + 4, 2, Integer.MIN_VALUE, 0);
			int y = shieldY(i) + 51;

			for (String word : type.name().split(" ")) {
				writeCentered(graphics, Component.literal(word), shieldX(i) + SHIELD_WIDTH / 2, y, picked ? Ink.RED : Ink.BLACK);
				y += 9;
			}
		}

		writeParagraph(graphics, text("class_hint", config.progression().unlockLevel(Progression.CLASS)), LEFT, TOP + 170, COLUMN, Ink.SOFT);
		config.classById(viewed).ifPresent(type -> drawClass(graphics, type));
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile != null && !viewed.isEmpty() && profile.classId().equals(viewed)) {
			OpenBook.drawSeal(graphics, left + RIGHT + 14, top + ACTION_Y + 5, 1);
			write(graphics, text("chosen"), RIGHT + 30, ACTION_Y + 2, Ink.RED);
		}
	}

	private void drawClass(GuiGraphicsExtractor graphics, ClassDefinition type) {
		int y = writeParagraph(graphics, Component.literal(type.description()), RIGHT, TOP + 27, COLUMN, Ink.BLACK) + 6;
		write(graphics, text("class_changes"), RIGHT, y, Ink.RED);
		y += 12;

		for (Effect effect : type.effects()) {
			boolean flat = "add_value".equals(effect.operation()) && effect.amount() >= 1;
			write(graphics, Component.literal("+" + decimal(flat ? effect.amount() : Math.round(effect.amount() * 1000) / 10.0) + (flat ? "" : "%")), RIGHT, y, Ink.GREEN);
			writeFitted(graphics, bonusName(effect).getString(), RIGHT + 28, y, COLUMN - 28, Ink.SEPIA);
			y += 11;
		}

		List<ItemStack> given = type.startingItems().stream().map(grant -> stack(grant.item())).filter(item -> !item.isEmpty()).toList();

		if (!given.isEmpty()) {
			write(graphics, text("class_gives"), RIGHT, y + 6, Ink.RED);
			y += 17;
		}

		for (ItemStack item : given) {
			graphics.item(item, left + RIGHT, top + y);
			writeFitted(graphics, item.getHoverName().getString(), RIGHT + 22, y + 4, COLUMN - 22, Ink.SEPIA);
			y += 18;
		}
	}

	/** Nome curto do bônus. Os que não estão nos textos do mod usam o nome que o próprio atributo tem. */
	private static Component bonusName(Effect effect) {
		String id = effect.attribute() == null ? effect.perk() : effect.attribute();
		String fallback = effect.attribute() == null ? id
				: BuiltInRegistries.ATTRIBUTE.getOptional(Identifier.parse(id)).map(Attribute::getDescriptionId).map(key -> Component.translatable(key).getString()).orElse(id);
		return Component.translatableWithFallback("servidorsurvival.screen.bonus." + id.replace(':', '.'), fallback);
	}

	private void choose() {
		if (confirming) {
			ClientState.send(new ClientPayloads.ChooseClass(viewed));
		}

		confirming = !confirming;
		rebuildWidgets();
	}

	private static int shieldX(int index) {
		return LEFT + index % SHIELDS_PER_ROW * 52;
	}

	private static int shieldY(int index) {
		return TOP + 25 + index / SHIELDS_PER_ROW * 70;
	}
}
