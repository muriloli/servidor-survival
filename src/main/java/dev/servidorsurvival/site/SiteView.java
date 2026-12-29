package dev.servidorsurvival.site;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** O que um jogador pode ver agora. Chamado fora da thread do servidor. */
interface SiteView {
	/** Vazio se o nome não existe ou se a senha está errada, sem dizer qual dos dois. */
	Optional<UUID> login(String name, String password) throws IOException;

	Panel panel(UUID player) throws IOException;

	Shop shop(UUID player) throws IOException;

	Territory territory(UUID player) throws IOException;

	/** O território e o que aparece em volta dele. */
	Territory visible(UUID player) throws IOException;

	List<PlayerOnMap> players(UUID player, String dimension) throws IOException;
}
