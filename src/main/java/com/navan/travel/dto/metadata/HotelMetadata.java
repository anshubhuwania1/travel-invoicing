package com.navan.travel.dto.metadata;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public record HotelMetadata(
        @NotBlank String name,
        @NotNull @Valid Address address,
        @NotNull LocalDate checkIn,
        @NotNull LocalDate checkOut,
        @NotNull @PositiveOrZero Integer nights,
        @NotNull @PositiveOrZero BigDecimal roomRatePerNight,
        List<@NotNull @Valid Extra> extras) implements TransactionMetadata {

    public record Address(@NotBlank String street, @NotBlank String city, @NotBlank String country) {
    }

    public record Extra(@NotBlank String name, @NotNull @PositiveOrZero BigDecimal amount) {
    }

    @Override
    public List<BigDecimal> amounts() {
        List<BigDecimal> amounts = new ArrayList<>(List.of(roomRatePerNight));
        if (extras != null) {
            extras.forEach(extra -> amounts.add(extra.amount()));
        }
        return amounts;
    }

    @AssertTrue(message = "check_out must not be before check_in")
    public boolean isDateOrderValid() {
        return checkIn == null || checkOut == null || !checkOut.isBefore(checkIn);
    }
}
