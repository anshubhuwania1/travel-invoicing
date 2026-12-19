package com.navan.travel.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.navan.travel.model.TaxLine;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaxLineDto(
        @NotBlank @Size(max = 255) String name,
        @PositiveOrZero @Digits(integer = 3, fraction = 6) BigDecimal rate,
        @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 4) BigDecimal amount) {

    public static TaxLineDto from(TaxLine line, String currency) {
        return new TaxLineDto(line.name(), line.rate(),
                Money.format(line.amount(), currency));
    }

    public TaxLine toModel() {
        return new TaxLine(name, rate, amount);
    }
}
