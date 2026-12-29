package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** As raridades e o nível que cada uma pede. Forjar acontece na tela inteira. */
public final class ForgePage extends BookScreen {
	private static final int ROWS_TOP = TOP + 63;
	private static final int ROW_HEIGHT = 18;
	private static final int ANVIL_Y = TOP + 82;

	public ForgePage() {
		super(Chapter.FORGE);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
		button(text("go_to_forge"), RIGHT, TOP + 158, COLUMN, () -> minecraft.gui.setScreen(new ForgeScreen()));
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		paintHeading(page, text("anvil"), RIGHT);
		PageArt.anvil(page, RIGHT + (COLUMN - PageArt.ANVIL_WIDTH) / 2, ANVIL_Y);
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		writeParagraph(graphics, text("forge_page"), LEFT, TOP + 27, COLUMN, Ink.SEPIA);
		ServerPayloads.Profile profile = ClientState.profile();

		for (ForgeTier tier : ForgeTier.values()) {
			int y = ROWS_TOP + tier.ordinal() * ROW_HEIGHT;
			int needed = config.forge().levels().get(tier.ordinal()).level();
			boolean reached = profile != null && profile.level() >= needed;
			Component name = Component.translatable("servidorsurvival.forge." + tier.key());
			Component level = text("tier_level", needed);
			graphics.item(new ItemStack(ForgeItems.core(tier)), left + LEFT, top + y);
			write(graphics, name, LEFT + 22, y + 4, reached ? Ink.BLACK : Ink.SOFT);
			writeRight(graphics, level, LEFT + COLUMN, y + 4, reached ? Ink.GREEN : Ink.SOFT);
			graphics.fill(left + LEFT + 26 + font.width(name), top + y + 8, left + LEFT + COLUMN - font.width(level) - 4, top + y + 9, Ink.ROW_LINE);
		}

		drawItem(graphics, shownWeapon(config), RIGHT + COLUMN / 2 - 24, ANVIL_Y - 50, 3, mouseX, mouseY);
		writeParagraph(graphics, text("forge_steps"), RIGHT, TOP + 134, COLUMN, Ink.SEPIA);
	}

	/** Na bigorna aparece a arma que o jogador tem na mão, ou uma espada se ele não segura nenhuma. */
	private ItemStack shownWeapon(GameConfig config) {
		ItemStack held = minecraft.player.getMainHandItem();
		return config.forge().weapon(held).isPresent() ? held : new ItemStack(Items.DIAMOND_SWORD);
	}
}
