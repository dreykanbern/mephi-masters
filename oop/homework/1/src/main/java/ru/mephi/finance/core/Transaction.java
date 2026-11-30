package ru.mephi.finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;

public record Transaction(Type type, String category, BigDecimal amount, LocalDate date, String counterparty) {
    public enum Type {
        INCOME,
        EXPENSE
    }

    public Transaction {
        if (type == null || category == null || category.isBlank() || date == null) {
            throw new IllegalArgumentException("Укажите вид операции, категорию и дату.");
        }
        amount = Money.amount(amount);
    }

    Transaction withCategory(String name) {
        return new Transaction(type, name, amount, date, counterparty);
    }
}
