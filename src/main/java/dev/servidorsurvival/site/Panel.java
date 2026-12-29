package dev.servidorsurvival.site;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Tudo o que o painel mostra, no formato em que o navegador recebe. Datas em milissegundos. */
record Panel(Me me, List<Base> bases, Land land, @Nullable ClanInfo clan, List<String> invites, Season season, List<Quest> quests, List<Shop.Offer> market,
		List<PlayerRank> players, List<QuestRank> questers, List<ClanRank> clans, List<Movement> money, List<String> online) {
	/** {@code xpToNext} é 0 no nível máximo. */
	record Me(String name, int level, long xpInLevel, long xpToNext, long balance, @Nullable String className, int skillPoints, int mailbox, int rank) {
	}

	/** {@code own} é falso no terreno só de colegas de clã. {@code map} é nulo quando a dimensão ainda não foi desenhada. */
	record Base(boolean own, String dimension, int x, int z, int chunks, @Nullable String map) {
	}

	/** Só os chunks do próprio jogador, sem os do clã. */
	record Land(int claimed, int limit) {
	}

	record ClanInfo(String name, String tag, long vault, int heartLevel, int heartMaxHealth, @Nullable Heart heart, List<Member> members) {
	}

	record Heart(String dimension, int x, int y, int z, int health) {
	}

	record Member(String name, String role, boolean online) {
	}

	/** {@code nextWar} é nulo enquanto não há guerra prevista. */
	record Season(boolean started, int week, int mobHealthPercent, int mobDamagePercent, boolean warOpen, @Nullable Long nextWar, List<Opening> openings) {
	}

	/** {@code opensAt} é nulo enquanto a temporada não começa. */
	record Opening(String dimension, int week, @Nullable Long opensAt) {
	}

	record Quest(String kind, String period, String name, String objective, int progress, int count, long xp, long money, boolean completed) {
	}

	record PlayerRank(String name, @Nullable String tag, int level) {
	}

	record QuestRank(String name, int completed) {
	}

	record ClanRank(String tag, String name, int members, int heartLevel, long xp) {
	}

	record Movement(long amount, String reason, long at) {
	}
}
