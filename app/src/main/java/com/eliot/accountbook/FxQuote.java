package com.eliot.accountbook;

import java.math.BigDecimal;
import java.time.LocalDate;

final class FxQuote {
    final BigDecimal rate;
    final LocalDate quotedOn;

    FxQuote(BigDecimal rate, LocalDate quotedOn) {
        if (rate.signum() <= 0 || rate.scale() > 18 || rate.precision() > 24) {
            throw new IllegalArgumentException("無效的匯率");
        }
        this.rate = rate;
        this.quotedOn = quotedOn;
    }
}
