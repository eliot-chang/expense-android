package com.eliot.accountbook;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

final class AmountCalculation {
    static final int MAX_EXPRESSION_LENGTH = 128;

    private final String expression;
    private int index;

    private AmountCalculation(String expression) {
        this.expression = expression.replace(" ", "").replace('×', '*')
                .replace('÷', '/').replace('−', '-');
    }

    static String evaluate(String input) {
        if (input == null || input.length() > MAX_EXPRESSION_LENGTH) {
            throw new NumberFormatException("金額算式過長");
        }
        AmountCalculation parser = new AmountCalculation(input);
        BigDecimal total = parser.term();
        while (parser.hasNext()) {
            char operator = parser.next();
            if (operator != '+' && operator != '-') throw new NumberFormatException("金額算式有誤");
            BigDecimal term = parser.term();
            total = operator == '+' ? total.add(term) : total.subtract(term);
        }
        String result = total.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        Entry.cents(result);
        return result;
    }

    private BigDecimal term() {
        BigDecimal result = number();
        while (hasNext() && (expression.charAt(index) == '*' || expression.charAt(index) == '/')) {
            char operator = next();
            BigDecimal value = number();
            result = operator == '*' ? result.multiply(value, MathContext.DECIMAL128)
                    : result.divide(value, MathContext.DECIMAL128);
        }
        return result;
    }

    private BigDecimal number() {
        int start = index;
        if (hasNext() && (expression.charAt(index) == '+' || expression.charAt(index) == '-')) index++;
        while (hasNext()) {
            char character = expression.charAt(index);
            if ((character < '0' || character > '9') && character != '.') break;
            index++;
        }
        return new BigDecimal(expression.substring(start, index));
    }

    private boolean hasNext() { return index < expression.length(); }

    private char next() { return expression.charAt(index++); }
}
