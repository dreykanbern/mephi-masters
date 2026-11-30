package ru.mephi.finance.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static ru.mephi.finance.core.Transaction.Type.EXPENSE;
import static ru.mephi.finance.core.Transaction.Type.INCOME;

public final class FinanceService {
    public interface Passwords {
        String hash(char[] password);

        boolean matches(char[] password, String hash);
    }

    private record Account(String passwordHash, Wallet wallet) {
    }

    private final FinanceStore store;
    private final Passwords passwords;
    private Map<String, Account> accounts = Map.of();
    private String currentLogin;

    public FinanceService(FinanceStore store, Passwords passwords) {
        this.store = store;
        this.passwords = passwords;
    }

    public void register(String requestedLogin, char[] password) throws IOException {
        requireLoggedOut();
        String login = normalizeLogin(requestedLogin);
        if (!validPassword(password)) {
            throw new IllegalArgumentException("Введите пароль длиной от 6 до 128 символов.");
        }
        var saved = new HashMap<>(store.load());
        if (saved.containsKey(login)) {
            throw new IllegalArgumentException("Этот логин уже занят.");
        }
        saved.put(login, new FinanceStore.AccountData(passwords.hash(password), new Wallet().snapshot()));
        store.save(saved);
    }

    public void login(String requestedLogin, char[] password) throws IOException {
        requireLoggedOut();
        String login = normalizeLogin(requestedLogin);
        Map<String, FinanceStore.AccountData> saved = store.load();
        FinanceStore.AccountData account = saved.get(login);
        if (account == null || !validPassword(password) || !passwords.matches(password, account.passwordHash())) {
            throw new IllegalArgumentException("Неверный логин или пароль.");
        }
        var loaded = new HashMap<String, Account>();
        saved.forEach((name, data) -> loaded.put(name, new Account(data.passwordHash(), new Wallet(data.wallet()))));
        accounts = loaded;
        currentLogin = login;
    }

    public String currentLogin() {
        return currentLogin;
    }

    public Wallet wallet() {
        if (currentLogin == null) {
            throw new IllegalArgumentException("Сначала войдите через login.");
        }
        return accounts.get(currentLogin).wallet();
    }

    public void restore(Wallet.Snapshot snapshot) {
        wallet();
        Account account = accounts.get(currentLogin);
        accounts.put(currentLogin, new Account(account.passwordHash(), new Wallet(snapshot)));
    }

    public List<String> transfer(String requestedRecipient, BigDecimal value, LocalDate date) {
        Wallet senderWallet = wallet();
        String recipient = normalizeLogin(requestedRecipient);
        BigDecimal amount = Money.amount(value);
        if (recipient.equals(currentLogin)) {
            throw new IllegalArgumentException("Укажите логин другого пользователя.");
        }
        Account recipientAccount = accounts.get(recipient);
        if (recipientAccount == null) {
            throw new IllegalArgumentException("Пользователь «" + recipient + "» не найден.");
        }
        if (senderWallet.balance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Недостаточно средств для перевода.");
        }
        List<String> warnings = senderWallet.transfer(EXPENSE, amount, date, recipient);
        recipientAccount.wallet().transfer(INCOME, amount, date, currentLogin);
        return warnings;
    }

    public void logout() throws IOException {
        wallet();
        save();
        currentLogin = null;
        accounts = Map.of();
    }

    public void save() throws IOException {
        if (currentLogin != null) {
            var saved = new HashMap<String, FinanceStore.AccountData>();
            accounts.forEach((name, account) -> saved.put(name,
                    new FinanceStore.AccountData(account.passwordHash(), account.wallet().snapshot())));
            store.save(saved);
        }
    }

    private void requireLoggedOut() {
        if (currentLogin != null) {
            throw new IllegalArgumentException("Сначала завершите сеанс через logout.");
        }
    }

    private boolean validPassword(char[] password) {
        if (password == null || password.length < 6 || password.length > 128) {
            return false;
        }
        for (char character : password) {
            if (!Character.isWhitespace(character)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeLogin(String value) {
        if (value == null || !value.matches("[a-zA-Z0-9_-]{3,32}")) {
            throw new IllegalArgumentException("Логин должен содержать от 3 до 32 латинских букв, цифр, _ или -.");
        }
        return value.toLowerCase(Locale.ROOT);
    }
}
