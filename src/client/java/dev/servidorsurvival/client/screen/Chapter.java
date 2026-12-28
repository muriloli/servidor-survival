package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Capítulos do livro, na ordem das fitas. */
public enum Chapter {
	PROFILE(ProfileScreen::new, () -> new ItemStack(Items.NAME_TAG)),
	STATUS(StatusScreen::new, () -> new ItemStack(Items.GOLDEN_APPLE)),
	SKILLS(SkillsPage::new, () -> new ItemStack(Items.OAK_SAPLING)),
	CLASS(ClassScreen::new, () -> new ItemStack(Items.IRON_SWORD)),
	FORGE(ForgePage::new, () -> new ItemStack(ForgeItems.core(ForgeTier.EPIC))),
	MARKET(MarketScreen::new, () -> new ItemStack(Items.EMERALD)),
	QUESTS(QuestsScreen::new, () -> new ItemStack(Items.WRITABLE_BOOK)),
	/** O coração desta fita é pintado, porque ele não é um item. */
	CLAN(ClanScreen::new, () -> ItemStack.EMPTY),
	MAP(MapScreen::new, () -> new ItemStack(Items.FILLED_MAP)),
	GRAPHICS(GraphicsScreen::new, () -> new ItemStack(Items.SPYGLASS));

	private final Supplier<BookScreen> page;
	private final Supplier<ItemStack> icon;

	Chapter(Supplier<BookScreen> page, Supplier<ItemStack> icon) {
		this.page = page;
		this.icon = icon;
	}

	BookScreen open() {
		return page.get();
	}

	Component title() {
		return ModScreen.text("tab." + name().toLowerCase(Locale.ROOT));
	}

	static List<ItemStack> icons() {
		return Arrays.stream(values()).map(chapter -> chapter.icon.get()).toList();
	}
}
