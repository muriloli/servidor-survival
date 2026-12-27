package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientProfile;
import dev.servidorsurvival.network.ProfilePayload;
import java.sql.Statement;
import java.util.Optional;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public final class ProfileClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			requestAndExpect(context, 0);

			ServidorSurvival.database().transaction(connection -> {
				try (Statement statement = connection.createStatement()) {
					return statement.executeUpdate("UPDATE players SET balance = 250");
				}
			}).join();

			requestAndExpect(context, 250);
		}

		if (context.computeOnClient(client -> ClientProfile.latest().isPresent())) {
			throw new AssertionError("O perfil deveria ser esquecido ao sair do servidor");
		}
	}

	private static void requestAndExpect(ClientGameTestContext context, long balance) {
		context.runOnClient(client -> ClientProfile.request());
		context.waitFor(client -> ClientProfile.latest().equals(Optional.of(new ProfilePayload(balance))));
	}
}
