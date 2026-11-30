package ru.mephi.finance.core;

import java.io.IOException;
import java.util.Map;

public interface FinanceStore {
    record AccountData(String passwordHash, Wallet.Snapshot wallet) {
        public AccountData {
            if (passwordHash == null || passwordHash.isBlank() || wallet == null) {
                throw new IllegalArgumentException("В записи пользователя должны быть хеш пароля и кошелёк.");
            }
        }
    }

    Map<String, AccountData> load() throws IOException;

    void save(Map<String, AccountData> accounts) throws IOException;
}
