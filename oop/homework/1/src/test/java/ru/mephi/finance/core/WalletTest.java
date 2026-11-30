package ru.mephi.finance.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ru.mephi.finance.core.Transaction.Type.EXPENSE;
import static ru.mephi.finance.core.Transaction.Type.INCOME;

class WalletTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 1);

    @Test
    void calculatesTotalsAndBudgetsFromAssignmentExample() {
        Wallet wallet = wallet("Еда", "Развлечения", "Коммунальные услуги", "Такси", "Зарплата", "Бонус");
        wallet.add(INCOME, "Зарплата", money("20000"), DATE);
        wallet.add(INCOME, "Зарплата", money("40000"), DATE);
        wallet.add(INCOME, "Бонус", money("3000"), DATE);
        wallet.setBudget("Еда", money("4000"));
        wallet.setBudget("Развлечения", money("3000"));
        wallet.setBudget("Коммунальные услуги", money("2500"));
        wallet.add(EXPENSE, "Еда", money("300"), DATE);
        wallet.add(EXPENSE, "Еда", money("500"), DATE);
        wallet.add(EXPENSE, "Развлечения", money("3000"), DATE);
        wallet.add(EXPENSE, "Коммунальные услуги", money("3000"), DATE);
        wallet.add(EXPENSE, "Такси", money("1500"), DATE);

        Report report = wallet.report(List.of(), null, null);
        assertEquals(money("63000.00"), report.income());
        assertEquals(money("8300.00"), report.expenses());
        assertEquals(money("54700.00"), wallet.balance());
        assertEquals(money("60000.00"), row(report, "Зарплата").income());
        assertEquals(money("3200.00"), row(report, "Еда").remaining());
        assertEquals(money("0.00"), row(report, "Развлечения").remaining());
        assertEquals(money("-500.00"), row(report, "Коммунальные услуги").remaining());
    }

    @Test
    void filtersSeveralCategoriesAndDatesWhileShowingCurrentBudget() {
        Wallet wallet = wallet("Еда", "Зарплата", "Такси");
        wallet.setBudget("Еда", money("100"));
        wallet.add(EXPENSE, "Еда", money("15"), DATE.minusDays(1));
        wallet.add(EXPENSE, "Еда", money("25"), DATE);
        wallet.add(INCOME, "Зарплата", money("40"), DATE.plusDays(1));
        wallet.add(EXPENSE, "Такси", money("20"), DATE);
        wallet.add(INCOME, "Зарплата", money("50"), DATE.plusDays(2));

        Report report = wallet.report(List.of("еда", "Зарплата", "ЕДА"), DATE, DATE.plusDays(1));
        assertEquals(2, report.count());
        assertEquals(2, report.categories().size());
        assertEquals(money("40.00"), report.income());
        assertEquals(money("25.00"), report.expenses());
        assertEquals(money("60.00"), row(report, "Еда").remaining());
    }

    @Test
    void rejectsUnknownCategoryAndReversedPeriod() {
        Wallet wallet = wallet("Еда");
        var error = assertThrows(IllegalArgumentException.class,
                () -> wallet.report(List.of("Еда", "Такси"), null, null));
        assertTrue(error.getMessage().contains("Категория «Такси» не найдена"));
        assertThrows(IllegalArgumentException.class, () -> wallet.report(List.of(), DATE, DATE.minusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> wallet.add(EXPENSE, "Такси", money("1"), DATE));
        assertEquals(0, wallet.report(List.of(), null, null).count());
    }

    @Test
    void canUpdateAndRemoveCategoryBudget() {
        Wallet wallet = wallet("Еда");
        wallet.add(EXPENSE, "Еда", money("30"), DATE);

        assertTrue(wallet.setBudget("Еда", money("25")).get(0).contains("превышен на 5.00"));
        wallet.setBudget("Еда", money("100"));
        Report report = wallet.report(List.of(), null, null);
        assertEquals(money("100.00"), row(report, "Еда").budget());
        assertEquals(money("70.00"), row(report, "Еда").remaining());
        wallet.removeBudget("Еда");
        assertNull(row(wallet.report(List.of(), null, null), "Еда").budget());
    }

    @Test
    void budgetAlertsCoverEightyPercentFullAndOverspent() {
        Wallet wallet = wallet("Еда", "Зарплата");
        wallet.add(INCOME, "Зарплата", money("200"), DATE);
        wallet.setBudget("Еда", money("100"));

        assertTrue(wallet.add(EXPENSE, "Еда", money("79.99"), DATE).isEmpty());
        assertTrue(wallet.add(EXPENSE, "Еда", money("0.01"), DATE).get(0).contains("80%"));
        assertTrue(wallet.add(EXPENSE, "Еда", money("20"), DATE).get(0).contains("исчерпан"));
        assertTrue(wallet.add(EXPENSE, "Еда", money("1.25"), DATE).get(0).contains("превышен на 1.25"));
    }

    @Test
    void warnsAboutZeroBalanceAndExpensesAboveIncome() {
        Wallet wallet = wallet("Еда", "Зарплата");
        wallet.add(INCOME, "Зарплата", money("20"), DATE);

        assertEquals(List.of("Баланс равен нулю."), wallet.add(EXPENSE, "Еда", money("20"), DATE));
        assertEquals(List.of("Расходы превысили доходы на 1.50."),
                wallet.add(EXPENSE, "Еда", money("1.50"), DATE));
    }

    @Test
    void zeroBudgetWarnsOnlyWhenThereIsSpending() {
        Wallet wallet = wallet("Такси");
        assertTrue(wallet.setBudget("Такси", money("0")).isEmpty());
        assertTrue(wallet.add(EXPENSE, "Такси", money("0.50"), DATE).get(0).contains("превышен на 0.50"));
    }

    @Test
    void renamePreservesBudgetAndTransactionHistory() {
        Wallet wallet = wallet("Такси", "Еда");
        wallet.setBudget("Такси", money("100"));
        wallet.add(EXPENSE, "Такси", money("12"), DATE);

        assertThrows(IllegalArgumentException.class, () -> wallet.renameCategory("Такси", "еда"));
        wallet.renameCategory("Такси", "Транспорт");
        Report report = wallet.report(List.of("транспорт"), null, null);
        assertEquals(money("12.00"), row(report, "Транспорт").expenses());
        assertEquals(money("88.00"), row(report, "Транспорт").remaining());
        assertEquals("Транспорт", wallet.snapshot().transactions().get(0).category());
        assertThrows(IllegalArgumentException.class, () -> wallet.report(List.of("Такси"), null, null));
    }

    @Test
    void deletesUnusedCategoryButKeepsCategoriesWithOperations() {
        Wallet wallet = wallet("Еда", "Такси");
        wallet.setBudget("Такси", money("100"));
        wallet.add(EXPENSE, "Еда", money("12"), DATE);

        assertThrows(IllegalArgumentException.class, () -> wallet.deleteCategory("Еда"));
        wallet.deleteCategory("Такси");
        assertEquals(List.of("Еда"), wallet.snapshot().categories());
        assertTrue(wallet.snapshot().budgets().isEmpty());
    }

    @Test
    void rejectsBlankOrDuplicateCategoriesAndNegativeBudgets() {
        Wallet wallet = wallet("Еда");
        assertThrows(IllegalArgumentException.class, () -> wallet.addCategory(" "));
        assertThrows(IllegalArgumentException.class, () -> wallet.addCategory(" еда "));
        assertThrows(IllegalArgumentException.class, () -> wallet.setBudget("Еда", money("-1")));
        assertTrue(wallet.snapshot().budgets().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-10", "1.001", "1e2"})
    void rejectsInvalidOperationAmounts(String amount) {
        Wallet wallet = wallet("Еда");
        assertThrows(IllegalArgumentException.class, () -> wallet.add(EXPENSE, "Еда", money(amount), DATE));
        assertTrue(wallet.snapshot().transactions().isEmpty());
    }

    @Test
    void rejectsSnapshotWithMissingOperationCategory() {
        var operation = new Transaction(EXPENSE, "Такси", money("20"), DATE, null);
        var snapshot = new Wallet.Snapshot(List.of("Еда"), Map.of(), List.of(operation));
        assertThrows(IllegalArgumentException.class, () -> new Wallet(snapshot));
    }

    private Wallet wallet(String... categories) {
        var wallet = new Wallet();
        for (String category : categories) {
            wallet.addCategory(category);
        }
        return wallet;
    }

    private Report.CategoryTotals row(Report report, String name) {
        return report.categories().stream().filter(row -> row.name().equals(name)).findFirst().orElseThrow();
    }

    private BigDecimal money(String value) {
        return new BigDecimal(value);
    }
}
