package org.hameed.hameedmoneycomputer.shared;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Optional;

/** The app clock, in the configured timezone (the system one by default). Inject it wherever "now" or "today" is needed. */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(HmcConfig config) {
        return Clock.system(config.timezone().orElse(ZoneId.systemDefault()));
    }

    /** {@code @CreatedDate} timestamps (ingestion entities) use the same clock. */
    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(clock.instant());
    }
}
