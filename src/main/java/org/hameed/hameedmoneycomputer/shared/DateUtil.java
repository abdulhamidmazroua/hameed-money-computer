package org.hameed.hameedmoneycomputer.shared;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Parsing and formatting of dates typed or read by the user. "Today" comes from the injected {@link java.time.Clock}. */
public final class DateUtil {

    public static final String DEFAULT_DATE_FORMAT = "dd-MM-yyyy";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(DEFAULT_DATE_FORMAT);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");
    private static final List<DateTimeFormatter> USER_DATE_FORMATS = List.of(DATE, DateTimeFormatter.ISO_LOCAL_DATE);

    private DateUtil() {
    }

    /** Parses a date typed by the user: the app default {@code dd-MM-yyyy} or ISO {@code yyyy-MM-dd}. */
    public static LocalDate parseUserDate(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("Date must not be empty. Use dd-MM-yyyy (e.g. 01-10-2026)");
        }
        String value = raw.trim();
        for (DateTimeFormatter formatter : USER_DATE_FORMATS) {
            try {
                return LocalDate.parse(value, formatter);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        throw new ValidationException("Invalid date '" + value + "'. Use dd-MM-yyyy (e.g. 01-10-2026)");
    }

    public static String formatDate(LocalDate date) {
        return date == null ? null : date.format(DATE);
    }

    public static String formatDateTime(Instant instant, ZoneId zone) {
        return instant == null ? null : DATE_TIME.format(instant.atZone(zone));
    }
}
