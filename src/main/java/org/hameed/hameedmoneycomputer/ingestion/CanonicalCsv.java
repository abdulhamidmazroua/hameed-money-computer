package org.hameed.hameedmoneycomputer.ingestion;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.hameed.hameedmoneycomputer.shared.UserFiles;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The identity source: a file already in the canonical shape, one event per row. Header (any order):
 * {@code date,type,asset,quantity,amount,currency,fee,reference,description,counter_account}. Dates are
 * {@code yyyy-MM-dd}, numbers plain decimals with a {@code .} (no thousands separators). The whole file is read
 * first; any malformed row rejects it, with every problem listed by line.
 */
@Component
public class CanonicalCsv {

    public static final String ID = "canonical";
    public static final int VERSION = 1;
    public static final List<String> COLUMNS = List.of(
            "date", "type", "asset", "quantity", "amount", "currency", "fee", "reference", "description", "counter_account");

    private static final Pattern DECIMAL = Pattern.compile("[+-]?\\d+(\\.\\d+)?");

    public SourceBatch read(Path file) {
        byte[] bytes = UserFiles.read(file);
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build();
        List<SourceBatch.Row> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        try (CSVParser parser = CSVParser.parse(new StringReader(text), format)) {
            checkHeader(file, parser.getHeaderNames());
            for (CSVRecord record : parser) {
                int line = (int) parser.getCurrentLineNumber();
                List<String> problems = new ArrayList<>();
                if (!record.isConsistent()) {
                    problems.add("expected " + COLUMNS.size() + " values, found " + record.size());
                } else {
                    CanonicalEvent event = event(record, problems);
                    if (problems.isEmpty()) {
                        rows.add(new SourceBatch.Row(line, event));
                    }
                }
                problems.forEach(p -> errors.add("line " + line + ": " + p));
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            throw new ValidationException(file + " is not a valid CSV file: " + e.getMessage());
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(Ingestion.rejected(file.getFileName().toString(), errors));
        }
        if (rows.isEmpty()) {
            throw new ValidationException(file + " has no events below its header.");
        }
        return new SourceBatch(ID, VERSION, file.getFileName().toString(), sha256(bytes), rows);
    }

    private static void checkHeader(Path file, List<String> header) {
        Set<String> names = new LinkedHashSet<>();
        header.forEach(h -> names.add(h.strip().toLowerCase(Locale.ROOT)));
        if (!names.equals(new LinkedHashSet<>(COLUMNS)) || names.size() != header.size()) {
            throw new ValidationException(file + " must start with the header " + String.join(",", COLUMNS)
                    + " (any order); found " + String.join(",", header) + ".");
        }
    }

    private static CanonicalEvent event(CSVRecord r, List<String> problems) {
        LocalDate date = null;
        String dateText = field(r, "date");
        if (dateText == null) {
            problems.add("date is missing");
        } else {
            try {
                date = LocalDate.parse(dateText);
            } catch (DateTimeParseException e) {
                problems.add("date '" + dateText + "' is not yyyy-MM-dd");
            }
        }
        EventType type = null;
        String typeText = field(r, "type");
        if (typeText == null) {
            problems.add("type is missing");
        } else if ((type = EventType.parse(typeText)) == null) {
            problems.add("unknown type '" + typeText + "' (use " + EventType.names() + ")");
        }
        return new CanonicalEvent(date, type,
                upper(field(r, "asset")),
                decimal(r, "quantity", problems),
                decimal(r, "amount", problems),
                upper(field(r, "currency")),
                decimal(r, "fee", problems),
                field(r, "reference"),
                field(r, "description"),
                field(r, "counter_account"));
    }

    private static String field(CSVRecord r, String column) {
        String value = r.get(headerName(r, column));
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** The header as written in the file (its case may differ from {@link #COLUMNS}). */
    private static String headerName(CSVRecord r, String column) {
        for (String name : r.getParser().getHeaderNames()) {
            if (name.strip().equalsIgnoreCase(column)) {
                return name;
            }
        }
        throw new IllegalStateException("No column " + column);
    }

    private static BigDecimal decimal(CSVRecord r, String column, List<String> problems) {
        String text = field(r, column);
        if (text == null) {
            return null;
        }
        if (!DECIMAL.matcher(text).matches()) {
            problems.add(column + " '" + text + "' is not a plain decimal (e.g. -1250.50)");
            return null;
        }
        return new BigDecimal(text);
    }

    private static String upper(String s) {
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
