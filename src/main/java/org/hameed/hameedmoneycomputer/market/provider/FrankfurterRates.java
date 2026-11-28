package org.hameed.hameedmoneycomputer.market.provider;

import org.hameed.hameedmoneycomputer.market.PriceProvider;
import org.hameed.hameedmoneycomputer.shared.ExternalServiceException;
import org.hameed.hameedmoneycomputer.shared.HttpFetcher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Daily currency rates from Frankfurter v2 (free, no key, ~160 currencies, history back to 1999).
 * {@code GET /rates?base=USD&quotes=EUR&from=...&to=...} answers {@code [{"date","base","quote","rate"}, ...]}.
 */
@Component
public class FrankfurterRates implements PriceProvider {

    public static final String ID = "frankfurter";

    private final HttpFetcher http;
    private final ObjectMapper json;
    private final String baseUrl;

    public FrankfurterRates(HttpFetcher http, ObjectMapper json, @Value("${hmc.market.frankfurter.url}") String baseUrl) {
        this.http = http;
        this.json = json;
        this.baseUrl = baseUrl;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<DailyClose> history(String symbol, String currency, LocalDate from, LocalDate to) {
        URI uri = URI.create(baseUrl + "/rates?base=" + query(symbol) + "&quotes=" + query(currency)
                + "&from=" + from + "&to=" + to);
        JsonNode rows = json.readTree(http.get(uri));
        if (!rows.isArray()) {
            throw new ExternalServiceException("Unexpected answer from Frankfurter for " + symbol + "/" + currency);
        }
        List<DailyClose> closes = new ArrayList<>();
        for (JsonNode row : rows) {
            BigDecimal rate = row.path("rate").decimalValue(null);
            if (currency.equalsIgnoreCase(row.path("quote").asString("")) && rate != null && rate.signum() > 0) {
                closes.add(new DailyClose(LocalDate.parse(row.path("date").asString()), rate));
            }
        }
        return closes;
    }

    private static String query(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
