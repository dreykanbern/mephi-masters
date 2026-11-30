package ru.mephi.finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static ru.mephi.finance.core.Transaction.Type.EXPENSE;
import static ru.mephi.finance.core.Transaction.Type.INCOME;

public final class Wallet {
    public record Snapshot(List<String> categories, Map<String, BigDecimal> budgets, List<Transaction> transactions) {
        public Snapshot {
            categories = List.copyOf(categories);
            budgets = Map.copyOf(budgets);
            transactions = List.copyOf(transactions);
        }
    }

    private static final String TRANSFERS = "Переводы";
    private static final BigDecimal WARNING_SHARE = new BigDecimal("0.80");

    private final Set<String> categories = new LinkedHashSet<>();
    private final Map<String, BigDecimal> budgets = new LinkedHashMap<>();
    private final List<Transaction> transactions = new ArrayList<>();

    public Wallet() {
    }

    public Wallet(Snapshot snapshot) {
        snapshot.categories().forEach(this::addCategory);
        snapshot.budgets().forEach((category, limit) -> {
            String name = knownCategory(category);
            if (budgets.putIfAbsent(name, Money.budget(limit)) != null) {
                throw new IllegalArgumentException("Для категории «" + name + "» указан повторный бюджет.");
            }
        });
        for (Transaction transaction : snapshot.transactions()) {
            transactions.add(transaction.withCategory(knownCategory(transaction.category())));
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(List.copyOf(categories), budgets, transactions);
    }

    public void addCategory(String value) {
        String name = categoryName(value);
        checkFreeName(name);
        categories.add(name);
    }

    public void renameCategory(String oldName, String value) {
        String current = knownCategory(oldName);
        String name = categoryName(value);
        if (!name.equalsIgnoreCase(current)) {
            checkFreeName(name);
        }
        categories.remove(current);
        categories.add(name);
        BigDecimal budget = budgets.remove(current);
        if (budget != null) {
            budgets.put(name, budget);
        }
        transactions.replaceAll(operation -> operation.category().equals(current)
                ? operation.withCategory(name) : operation);
    }

    public void deleteCategory(String value) {
        String name = knownCategory(value);
        if (transactions.stream().anyMatch(operation -> operation.category().equals(name))) {
            throw new IllegalArgumentException("В категории «" + name + "» уже есть операции. Её можно переименовать.");
        }
        categories.remove(name);
        budgets.remove(name);
    }

    public List<String> setBudget(String name, BigDecimal limit) {
        String category = knownCategory(name);
        budgets.put(category, Money.budget(limit));
        return budgetWarning(category).stream().toList();
    }

    public void removeBudget(String name) {
        String category = knownCategory(name);
        if (budgets.remove(category) == null) {
            throw new IllegalArgumentException("Для категории «" + category + "» бюджет ещё не задан.");
        }
    }

    public List<String> add(Transaction.Type type, String category, BigDecimal amount, LocalDate date) {
        String name = knownCategory(category);
        transactions.add(new Transaction(type, name, amount, date, null));
        return warnings(type == EXPENSE ? name : null);
    }

    List<String> transfer(Transaction.Type type, BigDecimal amount, LocalDate date, String counterparty) {
        String category = findCategory(TRANSFERS).orElse(TRANSFERS);
        Transaction operation = new Transaction(type, category, amount, date, counterparty);
        categories.add(category);
        transactions.add(operation);
        return type == EXPENSE ? warnings(category) : List.of();
    }

    public BigDecimal balance() {
        return total(INCOME, null).subtract(total(EXPENSE, null));
    }

    public Report report(List<String> names, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Начало периода должно быть раньше конца или совпадать с ним.");
        }
        Set<String> selected = new LinkedHashSet<>();
        if (names.isEmpty()) {
            selected.addAll(categories);
        } else {
            names.forEach(name -> selected.add(knownCategory(name)));
        }

        var income = new HashMap<String, BigDecimal>();
        var expenses = new HashMap<String, BigDecimal>();
        var spentOnBudgets = new HashMap<String, BigDecimal>();
        int count = 0;
        for (Transaction operation : transactions) {
            String category = operation.category();
            if (!selected.contains(category)) {
                continue;
            }
            if (operation.type() == EXPENSE && budgets.containsKey(category)) {
                spentOnBudgets.merge(category, operation.amount(), BigDecimal::add);
            }
            if (inPeriod(operation.date(), from, to)) {
                Map<String, BigDecimal> amounts = operation.type() == INCOME ? income : expenses;
                amounts.merge(category, operation.amount(), BigDecimal::add);
                count++;
            }
        }
        var rows = new ArrayList<Report.CategoryTotals>();
        for (String category : selected) {
            BigDecimal limit = budgets.get(category);
            BigDecimal spent = spentOnBudgets.getOrDefault(category, Money.ZERO);
            BigDecimal remaining = limit == null ? null : limit.subtract(spent);
            rows.add(new Report.CategoryTotals(category, income.getOrDefault(category, Money.ZERO),
                    expenses.getOrDefault(category, Money.ZERO), limit, remaining));
        }
        return new Report(sum(income), sum(expenses), count, List.copyOf(rows));
    }

    private boolean inPeriod(LocalDate date, LocalDate from, LocalDate to) {
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }

    private BigDecimal sum(Map<String, BigDecimal> amounts) {
        return amounts.values().stream().reduce(Money.ZERO, BigDecimal::add);
    }

    private List<String> warnings(String expenseCategory) {
        var messages = new ArrayList<String>();
        if (expenseCategory != null) {
            budgetWarning(expenseCategory).ifPresent(messages::add);
        }
        BigDecimal balance = balance();
        if (balance.signum() < 0) {
            messages.add("Расходы превысили доходы на " + balance.negate().toPlainString() + ".");
        } else if (balance.signum() == 0) {
            messages.add("Баланс равен нулю.");
        }
        return messages;
    }

    private Optional<String> budgetWarning(String category) {
        BigDecimal limit = budgets.get(category);
        if (limit == null) {
            return Optional.empty();
        }
        BigDecimal spent = total(EXPENSE, category);
        if (spent.compareTo(limit) > 0) {
            return Optional.of("Бюджет категории «" + category + "» превышен на "
                    + spent.subtract(limit).toPlainString() + ".");
        }
        if (spent.signum() > 0 && spent.compareTo(limit) == 0) {
            return Optional.of("Бюджет категории «" + category + "» исчерпан.");
        }
        if (spent.signum() > 0 && spent.compareTo(limit.multiply(WARNING_SHARE)) >= 0) {
            return Optional.of("По категории «" + category + "» израсходовано не менее 80% бюджета.");
        }
        return Optional.empty();
    }

    private BigDecimal total(Transaction.Type type, String category) {
        return transactions.stream()
                .filter(operation -> operation.type() == type)
                .filter(operation -> category == null || category.equals(operation.category()))
                .map(Transaction::amount)
                .reduce(Money.ZERO, BigDecimal::add);
    }

    private void checkFreeName(String name) {
        if (findCategory(name).isPresent()) {
            throw new IllegalArgumentException("Категория «" + name + "» уже есть.");
        }
    }

    private String knownCategory(String value) {
        String name = categoryName(value);
        return findCategory(name)
                .orElseThrow(() -> new IllegalArgumentException("Категория «" + name + "» не найдена."));
    }

    private Optional<String> findCategory(String name) {
        return categories.stream().filter(name::equalsIgnoreCase).findFirst();
    }

    private String categoryName(String value) {
        if (value == null || value.isBlank() || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Введите название категории без управляющих символов.");
        }
        return value.strip();
    }
}
