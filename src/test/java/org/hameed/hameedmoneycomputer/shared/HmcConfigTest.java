package org.hameed.hameedmoneycomputer.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Market settings in config.json: defaults for missing keys, and a clear error for a wrong value. */
class HmcConfigTest {

    @TempDir Path home;

    private HmcConfig config(String json) throws IOException {
        Path file = Files.writeString(home.resolve("config.json"), json);
        return new HmcConfig(file.toString(), new ObjectMapper());
    }

    @Test
    void missingMarketSettingsTakeTheDefaults() throws IOException {
        assertEquals(HmcConfig.MarketConfig.DEFAULT, config("{}").market());
        HmcConfig.MarketConfig market = config("{\"market\": {\"staleAfterDays\": 10, \"sources\": [\"old\"]}}").market();
        assertEquals(10, market.staleAfterDays());
        assertEquals("frankfurter", market.fx());
        assertFalse(market.isOffline());
    }

    @Test
    void aNegativeStaleAgeIsRejected() throws IOException {
        HmcConfig config = config("{\"market\": {\"staleAfterDays\": -1}}");
        ValidationException e = assertThrows(ValidationException.class, config::market);
        assertTrue(e.getMessage().contains("market.staleAfterDays"), e.getMessage());
    }
}
