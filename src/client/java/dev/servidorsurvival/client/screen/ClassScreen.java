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
	private static final int SHIELD_STEP = 52;
	private static final int SHIELD_WIDTH = 46;
	private static final int SHIELD_HEIGHT = 47;
	private static final int SHIELD_ART = 30;
	private static final int ACTION_Y = TOP + 163;
	private static final int WEAPON_Y = ACTION_Y - 26;
	private static final int WEAPON_STEP = 24;

	private String viewed = "";
	private String weapon = "";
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
			area(Component.literal(type.name()), shieldX(i, classes.size()), shieldY(i), SHIELD_WIDTH, SHIELD_HEIGHT, () -> {
				viewed = type.id();
				confirming = false;
				rebuildWidgets();
			});
		}

		buildWeapons(config);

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
			PageArt.shield(page, shieldX(i, classes.size()) + (SHIELD_WIDTH - SHIELD_ART) / 2, shieldY(i), SHIELD_ART, lost ? 0xFFB99C68 : BookLook.of(id).field());
		}

		config.classById(viewed).ifPresent(type -> paintHeading(page, Component.literal(type.name()), RIGHT));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		List<ClassDefinition> classes = config.classes().classes();

		for (int i = 0; i < classes.size(); i++) {
			ClassDefinition type = classes.get(i);
			int x = shieldX(i, classes.size());
			boolean picked = viewed.equals(type.id()) || isOver(x, shieldY(i), SHIELD_WIDTH, SHIELD_HEIGHT, mouseX, mouseY);
			drawItem(graphics, stack(type.icon()), x + SHIELD_WIDTH / 2 - 11, shieldY(i) + 4, 1.4f, Integer.MIN_VALUE, 0);
			int y = shieldY(i) + 37;

			for (String word : type.name().split(" ")) {
				writeCentered(graphics, Component.literal(word), x + SHIELD_WIDTH / 2, y, picked ? Ink.RED : Ink.BLACK);
				y += 9;
			}
		}

		writeParagraph(graphics, text("class_hint", config.progression().unlockLevel(Progression.CLASS)), LEFT, TOP + 170, COLUMN, Ink.SOFT);
		config.classById(viewed).ifPresent(type -> drawClass(graphics, type));

		if (choosesWeapon(config)) {
			drawWeapons(graphics, config, mouseX, mouseY);
		}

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

	/** Quem já tem classe não escolhe mais. */
	private boolean choosesWeapon(GameConfig config) {
		ServerPayloads.Profile profile = ClientState.profile();
		return profile != null && profile.classId().isEmpty() && !weapons(config).isEmpty();
	}

	private List<ClassDefinition.StartingWeapon> weapons(GameConfig config) {
		return config.classById(viewed).map(ClassDefinition::startingWeapons).orElse(List.of());
	}

	private void buildWeapons(GameConfig config) {
		List<ClassDefinition.StartingWeapon> weapons = weapons(config);

		if (weapons.stream().noneMatch(option -> option.item().equals(weapon))) {
			weapon = weapons.isEmpty() ? "" : weapons.getFirst().item();
		}

		if (!choosesWeapon(config)) {
			return;
		}

		for (int i = 0; i < weapons.size(); i++) {
			String item = weapons.get(i).item();
			area(stack(item).getHoverName(), RIGHT + i * WEAPON_STEP, WEAPON_Y, 20, 20, () -> {
				weapon = item;
				confirming = false;
				rebuildWidgets();
			});
		}
	}

	private void drawWeapons(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		List<ClassDefinition.StartingWeapon> weapons = weapons(config);
		write(graphics, text("class_weapon"), RIGHT, WEAPON_Y - 12, Ink.RED);

		for (int i = 0; i < weapons.size(); i++) {
			int x = RIGHT + i * WEAPON_STEP;
			drawItem(graphics, stack(weapons.get(i).item()), x + 2, WEAPON_Y + 1, 1, mouseX, mouseY);

			if (weapons.get(i).item().equals(weapon)) {
				graphics.fill(left + x + 1, top + WEAPON_Y + 19, left + x + 19, top + WEAPON_Y + 20, Ink.RED);
			}
		}

		int nameX = RIGHT + weapons.size() * WEAPON_STEP + 2;
		writeParagraph(graphics, stack(weapon).getHoverName(), nameX, WEAPON_Y + 1, RIGHT + COLUMN - nameX, Ink.BLACK);
	}

	private void choose() {
		if (confirming) {
			ClientState.send(new ClientPayloads.ChooseClass(viewed, weapon));
		}

		confirming = !confirming;
		rebuildWidgets();
	}

	/** A última fileira fica no meio quando não enche. */
	private static int shieldX(int index, int count) {
		int inRow = Math.min(SHIELDS_PER_ROW, count - index / SHIELDS_PER_ROW * SHIELDS_PER_ROW);
		return LEFT + (SHIELDS_PER_ROW - inRow) * SHIELD_STEP / 2 + index % SHIELDS_PER_ROW * SHIELD_STEP;
	}

	private static int shieldY(int index) {
		return TOP + 25 + index / SHIELDS_PER_ROW * 48;
	}
}
