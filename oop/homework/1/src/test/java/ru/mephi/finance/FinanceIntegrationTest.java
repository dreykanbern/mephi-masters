package ru.mephi.finance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mephi.finance.core.FinanceService;
import ru.mephi.finance.core.Transaction;
import ru.mephi.finance.core.Wallet;
import ru.mephi.finance.infra.JsonStore;
import ru.mephi.finance.infra.PasswordHasher;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ru.mephi.finance.core.Transaction.Type.EXPENSE;
import static ru.mephi.finance.core.Transaction.Type.INCOME;

class FinanceIntegrationTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 1);

    @TempDir
    Path directory;

    @Test
    void multipleUsersCanLogInAndFileContainsSaltedHashes() throws IOException {
        Path file = directory.resolve("accounts.json");
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            assertThrows(IllegalArgumentException.class, service::wallet);
            assertThrows(IllegalArgumentException.class, () -> service.register("../anna", password()));
            assertThrows(IllegalArgumentException.class, () -> service.register("anna", "short".toCharArray()));
            registerPair(service);
            assertThrows(IllegalArgumentException.class, () -> service.register("Anna", password()));
            assertThrows(IllegalArgumentException.class, () -> service.login("anna", "incorrect".toCharArray()));
            assertNull(service.currentLogin());

            var accounts = store.load();
            assertFalse(Files.readString(file).contains("demo-pass"));
            assertNotEquals(accounts.get("anna").passwordHash(), accounts.get("boris").passwordHash());
            service.login("ANNA", password());
            assertEquals("anna", service.currentLogin());
            service.logout();
            service.login("boris", password());
            assertEquals("boris", service.currentLogin());
        }
    }

    @Test
    void saveAndLoginRestoreOwnerWalletWithOperationsAndBudgets() throws IOException {
        Path file = directory.resolve("accounts.json");
        Wallet.Snapshot expected;
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            registerPair(service);
            service.login("anna", password());
            service.wallet().addCategory("Еда");
            service.wallet().setBudget("Еда", money("94.70"));
            service.wallet().add(EXPENSE, "Еда", money("23.10"), DATE);
            expected = service.wallet().snapshot();
            service.save();
        }
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            service.login("boris", password());
            assertTrue(service.wallet().snapshot().categories().isEmpty());
            service.logout();
            service.login("anna", password());
            assertEquals(expected, service.wallet().snapshot());
            assertEquals(money("-23.10"), service.wallet().balance());
        }
    }

    @Test
    void transferWritesBothCounterpartiesAndSurvivesRestart() throws IOException {
        Path file = directory.resolve("accounts.json");
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            registerPair(service);
            service.login("anna", password());
            addIncome(service);
            service.transfer("BORIS", money("40.50"), DATE);
            Transaction debit = service.wallet().snapshot().transactions().get(1);
            assertEquals(new Transaction(EXPENSE, "Переводы", money("40.50"), DATE, "boris"), debit);
            assertEquals(money("59.50"), service.wallet().balance());
            service.save();
        }
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            service.login("boris", password());
            Transaction credit = service.wallet().snapshot().transactions().get(0);
            assertEquals(new Transaction(INCOME, "Переводы", money("40.50"), DATE, "anna"), credit);
            assertEquals(money("40.50"), service.wallet().balance());
        }
    }

    @Test
    void rejectedTransfersLeaveBothWalletsIntact() throws IOException {
        try (var store = new JsonStore(directory.resolve("accounts.json"))) {
            FinanceService service = service(store);
            registerPair(service);
            service.login("anna", password());
            addIncome(service);
            assertThrows(IllegalArgumentException.class, () -> service.transfer("anna", money("1"), DATE));
            assertThrows(IllegalArgumentException.class, () -> service.transfer("nobody", money("1"), DATE));
            assertThrows(IllegalArgumentException.class, () -> service.transfer("boris", money("100.01"), DATE));
            assertThrows(IllegalArgumentException.class, () -> service.transfer("boris", money("-1"), DATE));
            assertEquals(1, service.wallet().snapshot().transactions().size());
            assertEquals(money("100.00"), service.wallet().balance());
            service.logout();
            service.login("boris", password());
            assertTrue(service.wallet().snapshot().transactions().isEmpty());
        }
    }

    @Test
    void canExportAndRestoreOnlyAuthenticatedWalletAndInvalidImportIsAtomic() throws IOException {
        Path snapshotFile = directory.resolve("wallet.json");
        try (var store = new JsonStore(directory.resolve("accounts.json"))) {
            FinanceService service = service(store);
            registerPair(service);
            service.login("anna", password());
            addIncome(service);
            Wallet.Snapshot snapshot = service.wallet().snapshot();
            JsonStore.exportWallet(snapshotFile, snapshot);
            assertFalse(Files.readString(snapshotFile).contains("passwordHash"));
            assertThrows(FileAlreadyExistsException.class, () -> JsonStore.exportWallet(snapshotFile, snapshot));

            service.wallet().renameCategory("Зарплата", "Бонус");
            service.restore(JsonStore.importWallet(snapshotFile));
            var invalid = new Wallet.Snapshot(List.of(), Map.of(), snapshot.transactions());
            assertThrows(IllegalArgumentException.class, () -> service.restore(invalid));
            assertEquals(snapshot, service.wallet().snapshot());

            service.logout();
            assertThrows(IllegalArgumentException.class, () -> service.restore(snapshot));
            service.login("boris", password());
            assertTrue(service.wallet().snapshot().transactions().isEmpty());
        }
    }

    @Test
    void malformedStorageIsReportedAndLeftInPlace() throws IOException {
        Path file = directory.resolve("accounts.json");
        Files.writeString(file, "{\"anna\":null}");
        try (var store = new JsonStore(file)) {
            FinanceService service = service(store);
            assertThrows(IOException.class, () -> service.login("anna", password()));
            assertThrows(IOException.class, () -> service.register("boris", password()));
        }
        assertEquals("{\"anna\":null}", Files.readString(file));
    }

    private FinanceService service(JsonStore store) {
        return new FinanceService(store, new PasswordHasher());
    }

    private void registerPair(FinanceService service) throws IOException {
        service.register("anna", password());
        service.register("boris", password());
    }

    private void addIncome(FinanceService service) {
        service.wallet().addCategory("Зарплата");
        service.wallet().add(INCOME, "Зарплата", money("100"), DATE);
    }

    private char[] password() {
        return "demo-pass".toCharArray();
    }

    private BigDecimal money(String value) {
        return new BigDecimal(value);
    }
}
