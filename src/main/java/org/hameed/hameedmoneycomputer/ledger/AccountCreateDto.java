package org.hameed.hameedmoneycomputer.ledger;

/** A new account. Without {@code assetId} it is a folder that only groups other accounts. */
public record AccountCreateDto(
        String name,
        AccountType accountType,
        Long parentAccountId,
        Long assetId
) {
}
