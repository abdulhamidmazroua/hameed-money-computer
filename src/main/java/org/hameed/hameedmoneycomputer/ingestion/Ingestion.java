package org.hameed.hameedmoneycomputer.ingestion;

import java.util.List;

/** Shared wording for rejected input. */
final class Ingestion {

    static final int MAX_LISTED_ERRORS = 20;

    private Ingestion() {
    }

    /** "Nothing imported from X. Fix these rows:" and the first {@link #MAX_LISTED_ERRORS} problems. */
    static String rejected(String what, List<String> errors) {
        StringBuilder message = new StringBuilder("Nothing imported from " + what + ". Fix these rows:");
        errors.stream().limit(MAX_LISTED_ERRORS).forEach(e -> message.append("\n  ").append(e));
        if (errors.size() > MAX_LISTED_ERRORS) {
            message.append("\n  … and ").append(errors.size() - MAX_LISTED_ERRORS).append(" more");
        }
        return message.toString();
    }
}
