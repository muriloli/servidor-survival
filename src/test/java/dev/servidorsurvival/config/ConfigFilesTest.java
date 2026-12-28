package dev.servidorsurvival.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFilesTest {
	@TempDir
	private Path directory;

	@Test
	void defaultsLoadAndSurviveTheTripToTheClient() throws IOException {
		GameConfig config = ConfigFiles.load(directory);
		assertEquals(config, ConfigFiles.fromJson(ConfigFiles.toJson(config)));
	}

	@Test
	void keepsWhatTheAdministratorChanged() throws IOException {
		ConfigFiles.load(directory);
		Path economy = directory.resolve("economy.json");
		Files.writeString(economy, Files.readString(economy).replace("\"marketFeePercent\": 5", "\"marketFeePercent\": 9"));
		assertEquals(9, ConfigFiles.load(directory).economy().marketFeePercent());
	}

	@Test
	void invalidFileNamesTheProblem() throws IOException {
		ConfigFiles.load(directory);
		Files.writeString(directory.resolve("economy.json"), "{\"marketFeePercent\": 500, \"listingHours\": 1}");
		IOException error = assertThrows(IOException.class, () -> ConfigFiles.load(directory));
		assertTrue(error.getMessage().contains("economy.json") && error.getMessage().contains("marketFeePercent"), error.getMessage());
	}

	@Test
	void playerSettingsStartWithTheDefault() throws IOException {
		assertEquals(ClientSettings.DEFAULT, ConfigFiles.loadClient(directory));
	}

	@Test
	void warOnlyOpensOnTheScheduledHours() throws IOException {
		ClanRules.War war = ConfigFiles.load(directory).clans().war();
		ZonedDateTime saturday = ZonedDateTime.parse("2027-01-02T19:00:00-03:00");
		assertTrue(war.isOpen(saturday, 3));
		assertTrue(!war.isOpen(saturday, 2));
		assertTrue(!war.isOpen(saturday.withHour(22), 3));
		assertTrue(!war.isOpen(saturday.minusDays(1), 3));
	}
}
