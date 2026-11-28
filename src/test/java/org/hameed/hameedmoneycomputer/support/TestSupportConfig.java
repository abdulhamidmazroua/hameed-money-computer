package org.hameed.hameedmoneycomputer.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** A fixed clock and a fake network, so integration tests are deterministic and offline. */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupportConfig {

    /** "Today" in every integration test. */
    public static final LocalDate TODAY = LocalDate.of(2026, 11, 28);

    @Bean
    @Primary
    Clock testClock() {
        return Clock.fixed(Instant.parse("2026-11-28T12:00:00Z"), ZoneOffset.UTC);
    }

    @Bean
    @Primary
    FakeHttpFetcher fakeHttpFetcher() {
        return new FakeHttpFetcher();
    }
}
