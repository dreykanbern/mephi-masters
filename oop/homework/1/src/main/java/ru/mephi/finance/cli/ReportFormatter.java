package ru.mephi.finance.cli;

import ru.mephi.finance.core.Report;

import java.math.BigDecimal;
import java.util.Locale;

final class ReportFormatter {
    private ReportFormatter() {
    }

    static String format(Report report) {
        StringBuilder text = new StringBuilder();
        text.append("Общий доход ").append(amount(report.income())).append('\n');
        text.append("Общие расходы ").append(amount(report.expenses())).append('\n');
        text.append("Баланс в выборке ").append(amount(report.balance())).append('\n');
        if (report.count() == 0) {
            text.append("В выборке нет операций.\n");
        }
        if (report.categories().isEmpty()) {
            return text.toString();
        }
        int width = report.categories().stream().mapToInt(row -> row.name().length()).max().orElse(0);
        String row = "%-" + Math.max(width, "Категория".length()) + "s  %12s  %12s  %12s  %12s%n";
        text.append(row.formatted("Категория", "Доходы", "Расходы", "Бюджет", "Остаток"));
        for (Report.CategoryTotals category : report.categories()) {
            text.append(row.formatted(category.name(), amount(category.income()), amount(category.expenses()),
                    amount(category.budget()), amount(category.remaining())));
        }
        return text.toString();
    }

    private static String amount(BigDecimal value) {
        return value == null ? "-" : String.format(Locale.US, "%,.2f", value);
    }
}
