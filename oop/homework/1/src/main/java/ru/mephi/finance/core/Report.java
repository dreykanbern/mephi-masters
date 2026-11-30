package ru.mephi.finance.core;

import java.math.BigDecimal;
import java.util.List;

public record Report(BigDecimal income, BigDecimal expenses, int count, List<CategoryTotals> categories) {
    public BigDecimal balance() {
        return income.subtract(expenses);
    }

    public record CategoryTotals(String name, BigDecimal income, BigDecimal expenses,
                                 BigDecimal budget, BigDecimal remaining) {
    }
}
