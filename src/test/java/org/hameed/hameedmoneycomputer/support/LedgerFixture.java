package org.hameed.hameedmoneycomputer.support;

import org.hameed.hameedmoneycomputer.ledger.AccountCreateDto;
import org.hameed.hameedmoneycomputer.ledger.AccountService;
import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.ledger.TransactionCreateDto;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.ledger.TransactionView;
import org.hameed.hameedmoneycomputer.market.AssetService;
import org.hameed.hameedmoneycomputer.market.PriceService;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.springframework.boot.test.context.TestComponent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Builds ledger data for integration tests through the real services. */
@TestComponent
public class LedgerFixture {

    public static final String MANUAL = "MANUAL_ENTRY";

    /** Opening balances made by {@link #assetWithOpening(String, String, String)} are booked on this day. */
    public static final LocalDate OPENING_DATE = LocalDate.of(2025, 10, 1);

    private final AccountService accountService;
    private final AssetService assetService;
    private final TransactionService transactionService;
    private final PriceService priceService;

    public LedgerFixture(AccountService accountService, AssetService assetService,
                         TransactionService transactionService, PriceService priceService) {
        this.accountService = accountService;
        this.assetService = assetService;
        this.transactionService = transactionService;
        this.priceService = priceService;
    }

    public AccountView account(String name, AccountType type, String assetSymbol) {
        long assetId = assetService.getAssetBySymbol(assetSymbol).id();
        return accountService.createAccount(new AccountCreateDto(name, type, null, assetId));
    }

    public AccountView assetWithOpening(String name, String assetSymbol, String balance) {
        return assetWithOpening(name, assetSymbol, balance, OPENING_DATE);
    }

    public AccountView assetWithOpening(String name, String assetSymbol, String balance, LocalDate date) {
        return accountService.createAccountWithOpeningBalance(name, null, assetSymbol, new BigDecimal(balance), date);
    }

    public BigDecimal balance(AccountView account) {
        return accountService.balance(account.id()).amount();
    }

    public BigDecimal balance(AccountView account, LocalDate asOf) {
        return accountService.balance(account.id(), asOf).amount();
    }

    /** Same-asset movement of {@code amount} on {@code date} (dd-MM-yyyy). */
    public TransactionView move(AccountView from, AccountView to, String amount, String date) {
        return move(from, to, amount, amount, date);
    }

    public TransactionView move(AccountView from, AccountView to, String fromAmount, String toAmount, String date) {
        return post(from, to, fromAmount, toAmount, date, null).getFirst();
    }

    /** Posts a movement with a fee to the default fees account; returns the transaction, then the fee. */
    public List<TransactionView> post(AccountView from, AccountView to, String fromAmount, String toAmount,
                                      String date, String fee) {
        return transactionService.createTransaction(new TransactionCreateDto(
                "test " + from.name() + " -> " + to.name(),
                from.id(), to.id(),
                new BigDecimal(fromAmount), new BigDecimal(toAmount),
                DateUtil.parseUserDate(date),
                fee == null ? null : new BigDecimal(fee), null));
    }

    /** One {@code asset} costs {@code price} {@code currency} on {@code date}, set by hand. */
    public void price(String asset, String currency, String price, LocalDate date) {
        priceService.setPrice(asset, currency, new BigDecimal(price), date);
    }
}
