package ru.mephi.finance.core;

import java.math.BigDecimal;

final class Money {
    static final BigDecimal ZERO = new BigDecimal("0.00");

    private Money() {
    }

    static BigDecimal amount(BigDecimal value) {
        BigDecimal amount = budget(value);
        if (amount.signum() == 0) {
            throw new IllegalArgumentException("Сумма операции должна быть больше нуля.");
        }
        return amount;
    }

    static BigDecimal budget(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.scale() < 0 || value.scale() > 2) {
            throw new IllegalArgumentException("Введите неотрицательную сумму с точностью до двух знаков.");
        }
        return value.setScale(2);
    }
}
