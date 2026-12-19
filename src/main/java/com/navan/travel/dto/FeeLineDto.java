package com.navan.travel.dto;

import com.navan.travel.model.FeeLine;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record FeeLineDto(
        @NotBlank @Size(max = 255) String name,
        @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 4) BigDecimal amount) {

    public static FeeLineDto from(FeeLine line, String currency) {
        return new FeeLineDto(line.name(), Money.format(line.amount(), currency));
    }

    public FeeLine toModel() {
        return new FeeLine(name, amount);
    }
}
