package org.hameed.hameedmoneycomputer.ledger;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.market.Asset;
import org.hameed.hameedmoneycomputer.market.AssetStore;
import org.hameed.hameedmoneycomputer.market.AssetUsage;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.Money;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accounts and their balances: the account tree, opening balances and reconciliation adjustments.
 * Every asset held by a leaf gets the SYSTEM accounts of {@link SystemRole} ({@code <SYMBOL>:Opening Balance}, ...)
 * as the counterpart of those adjustments; the other role accounts (fees, taxes, dividends, interest) are created when
 * first needed. Also tells the market which assets are in use, so only their prices are tracked.
 */
@Service
@RequiredArgsConstructor
public class AccountService implements AssetUsage {

    private final AccountStore accounts;
    private final TransactionStore transactions;
    private final AssetStore assets;
    private final List<AccountReferences> references;
    private final Ledger ledger;
    private final Clock clock;

    /** Creates an account. Leaf names are prefixed with their asset symbol, e.g. {@code USD:Wallet}. */
    @Transactional
    public AccountView createAccount(AccountCreateDto newAccount) {
        return AccountView.from(create(newAccount, null));
    }

    /** Creates an ASSET leaf account and posts its opening balance on {@code date} (null: today). */
    @Transactional
    public AccountView createAccountWithOpeningBalance(String name, Long parentAccountId, String assetSymbol,
                                                       BigDecimal balance, LocalDate date) {
        Asset asset = assets.findBySymbol(assetSymbol)
                .orElseThrow(() -> new NotFoundException("Asset with symbol " + assetSymbol + " not found"));
        Account account = create(new AccountCreateDto(name, AccountType.ASSET, parentAccountId, asset.getId()), null);
        postOpeningBalance(account, balance, date);
        return AccountView.from(account);
    }

    public List<AccountView> getAllAccounts() {
        return accounts.findAll().stream().map(AccountView::from).toList();
    }

    public AccountView getAccount(long id) {
        return AccountView.from(require(id));
    }

    public AccountView getAccountByName(String name) {
        return accounts.findByName(name)
                .map(AccountView::from)
                .orElseThrow(() -> new NotFoundException("Account with name '" + name + "' not found"));
    }

    public List<AccountView> findAccounts(AccountFilter filter) {
        return accounts.find(filter).stream().map(AccountView::from).toList();
    }

    /** Balance today, in the account's own asset. */
    public Money balance(long accountId) {
        return balance(accountId, LocalDate.now(clock));
    }

    /** Balance from transactions booked on or before {@code asOf}, in the account's own asset. */
    public Money balance(long accountId, LocalDate asOf) {
        Account account = requireLeaf(accountId, "It has no balance.");
        return Money.of(transactions.balanceOf(account, asOf), account.getAsset().getSymbol());
    }

    @Transactional
    public void deleteAccount(long id) {
        Account account = require(id);
        String name = account.getName();

        if (accounts.hasChildren(id)) {
            throw new BusinessRuleException("Cannot delete account '" + name + "': it has child accounts. Delete or reassign children first.");
        }
        if (transactions.involvesAccount(id)) {
            throw new BusinessRuleException("Cannot delete account '" + name + "': it has related transactions. Reverse them instead; posted transactions are kept.");
        }
        for (AccountReferences reference : references) {
            Optional<String> reason = reference.blockingReason(account);
            if (reason.isPresent()) {
                throw new BusinessRuleException("Cannot delete account '" + name + "': " + reason.get());
            }
        }
        accounts.delete(account);
    }

    /** Posts an opening balance on {@code date} (null: today) against the asset's opening-balance system account. */
    @Transactional
    public void openBalance(long accountId, BigDecimal balance, LocalDate date) {
        postOpeningBalance(requireLeaf(accountId, "Cannot post an opening balance."), balance, date);
    }

    /**
     * Brings the balance on {@code date} (null: today) to {@code actualBalance} with one adjustment against the asset's
     * increase/decrease system account. Does nothing when the balance already matches.
     */
    @Transactional
    public void reconcile(long accountId, BigDecimal actualBalance, LocalDate date) {
        Account leaf = requireLeaf(accountId, "Cannot reconcile.");
        LocalDate day = date != null ? date : LocalDate.now(clock);

        BigDecimal difference = actualBalance.subtract(transactions.balanceOf(leaf, day));
        if (difference.signum() == 0) {
            return;
        }
        boolean increase = difference.signum() > 0;
        Account adjustment = systemAccount(leaf.getAsset(), increase ? SystemRole.BALANCE_INCREASE : SystemRole.BALANCE_DECREASE);
        post(leaf, adjustment, difference, day, "Balance " + (increase ? "increase" : "decrease")
                + " adjustment for " + leaf.getName() + " (actual: " + actualBalance.toPlainString() + ")");
    }

    /** Assets of all non-system leaf accounts, with the date each was first used. */
    @Override
    public List<AssetUsage.Use> usedAssets() {
        Map<Long, Asset> used = new LinkedHashMap<>();
        for (Account account : accounts.findLeaves()) {
            if (account.getMasterType() != AccountType.SYSTEM) {
                used.putIfAbsent(account.getAsset().getId(), account.getAsset());
            }
        }
        return used.values().stream()
                .map(asset -> new AssetUsage.Use(asset, transactions.firstDateForAsset(asset.getId()).orElse(null)))
                .toList();
    }

    /**
     * The asset's account for {@code role} (e.g. {@code <SYMBOL>:Fees}), created on first use. An existing account of
     * that name and type is adopted.
     */
    @Transactional
    public AccountView roleAccount(long assetId, SystemRole role) {
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new NotFoundException("Asset with ID " + assetId + " not found"));
        return AccountView.from(roleAccount(asset, role));
    }

    Account roleAccount(Asset asset, SystemRole role) {
        Optional<Account> existing = accounts.findBySystemRole(asset.getId(), role);
        if (existing.isPresent()) {
            return existing.get();
        }
        if (role.isSystem()) {
            return systemAccount(asset, role);
        }
        Optional<Account> sameName = accounts.findByName(roleAccountName(asset, role));
        if (sameName.isPresent()) {
            Account account = sameName.get();
            if (!fitsRole(account, asset, role)) {
                throw new BusinessRuleException("'" + account.getName() + "' exists but is not an " + role.accountType()
                        + " account in " + asset.getSymbol() + "; name the account to use explicitly.");
            }
            account.setSystemRole(role);
            return accounts.save(account);
        }
        return create(new AccountCreateDto(role.defaultName(), role.accountType(), null, asset.getId()), role);
    }

    /**
     * The account that already plays {@code role} for {@code asset}, or that {@link #roleAccount} would adopt; empty
     * when it would create one. Creates nothing.
     */
    public Optional<Account> findRoleAccount(Asset asset, SystemRole role) {
        Optional<Account> existing = accounts.findBySystemRole(asset.getId(), role);
        if (existing.isPresent() || role.isSystem()) {
            return existing;
        }
        return accounts.findByName(roleAccountName(asset, role)).filter(a -> fitsRole(a, asset, role));
    }

    /** The name a role account gets when it is created, e.g. {@code USD:Fees}. */
    public static String roleAccountName(Asset asset, SystemRole role) {
        return asset.getSymbol() + ":" + role.defaultName();
    }

    private static boolean fitsRole(Account account, Asset asset, SystemRole role) {
        return account.getMasterType() == role.accountType() && !account.isFolder()
                && account.getAsset().getId().equals(asset.getId());
    }

    private Account create(AccountCreateDto newAccount, SystemRole role) {
        if (newAccount.name() == null || newAccount.name().isBlank()) {
            throw new ValidationException("Account name must not be empty");
        }
        if (newAccount.accountType() == null) {
            throw new ValidationException("Account type is required");
        }
        Account parent = null;
        if (newAccount.parentAccountId() != null) {
            parent = accounts.findById(newAccount.parentAccountId())
                    .orElseThrow(() -> new NotFoundException("Parent account with ID " + newAccount.parentAccountId() + " not found"));
        }
        Asset asset = null;
        if (newAccount.assetId() != null) {
            asset = assets.findById(newAccount.assetId())
                    .orElseThrow(() -> new NotFoundException("Asset with ID " + newAccount.assetId() + " not found"));
        }

        String name = newAccount.name().trim();
        if (asset != null && !name.startsWith(asset.getSymbol() + ":")) {
            name = asset.getSymbol() + ":" + name;
        }
        if (accounts.findByName(name).isPresent()) {
            throw new BusinessRuleException("An account named '" + name + "' already exists");
        }

        Account account = accounts.save(Account.builder()
                .name(name)
                .masterType(newAccount.accountType())
                .parent(parent)
                .asset(asset)
                .systemRole(role)
                .createdAt(clock.instant())
                .build());

        if (asset != null) {
            createSystemAccounts(asset);
        }
        return account;
    }

    private void createSystemAccounts(Asset asset) {
        for (SystemRole role : SystemRole.values()) {
            if (role.isSystem() && accounts.findBySystemRole(asset.getId(), role).isEmpty()) {
                accounts.save(Account.builder()
                        .name(roleAccountName(asset, role))
                        .masterType(AccountType.SYSTEM)
                        .asset(asset)
                        .systemRole(role)
                        .createdAt(clock.instant())
                        .build());
            }
        }
    }

    private void postOpeningBalance(Account leaf, BigDecimal balance, LocalDate date) {
        if (balance == null) {
            throw new ValidationException("Opening balance is required");
        }
        if (balance.signum() == 0) {
            return;
        }
        post(leaf, systemAccount(leaf.getAsset(), SystemRole.OPENING_BALANCE), balance,
                date != null ? date : LocalDate.now(clock), "Opening balance for " + leaf.getName());
    }

    /** Moves {@code change} into the leaf's balance (negative: out of it), with the system account as counterpart. */
    private void post(Account leaf, Account system, BigDecimal change, LocalDate date, String description) {
        boolean intoLeaf = (change.signum() > 0) == leaf.getMasterType().growsWithInflow();
        BigDecimal amount = change.abs();
        ledger.post(Ledger.Posting.builder()
                .from(intoLeaf ? system : leaf)
                .to(intoLeaf ? leaf : system)
                .fromAmount(amount)
                .toAmount(amount)
                .date(date)
                .description(description)
                .origin(TransactionOrigin.SYSTEM)
                .build());
    }

    private Account systemAccount(Asset asset, SystemRole role) {
        return accounts.findBySystemRole(asset.getId(), role)
                .orElseThrow(() -> new BusinessRuleException("No " + role + " system account for " + asset.getSymbol()
                        + ". It is created with the first leaf account in that asset."));
    }

    private Account require(long id) {
        return accounts.findById(id)
                .orElseThrow(() -> new NotFoundException("Account with ID " + id + " not found"));
    }

    private Account requireLeaf(long id, String action) {
        Account account = require(id);
        if (account.isFolder()) {
            throw new BusinessRuleException("Account '" + account.getName() + "' is a folder (no asset). " + action);
        }
        return account;
    }
}
