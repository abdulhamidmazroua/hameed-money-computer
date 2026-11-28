package org.hameed.hameedmoneycomputer.shared;

import java.net.URI;

/** Reads public web resources (currency rates). Tests replace it, so they never touch the network. */
public interface HttpFetcher {

    /** GETs {@code uri} and returns the body; network errors and non-2xx responses throw {@link ExternalServiceException}. */
    String get(URI uri);
}
