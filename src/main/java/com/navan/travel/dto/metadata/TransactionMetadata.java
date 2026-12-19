package com.navan.travel.dto.metadata;

import com.navan.travel.model.TransactionType;
import java.math.BigDecimal;
import java.util.List;

/** Required shape of {@code metadata} for each transaction type. */
public sealed interface TransactionMetadata
        permits FlightMetadata, HotelMetadata, RailMetadata, NavanFeeMetadata {

    /** Money held in the metadata, so it can be checked against the currency. Called once validated. */
    default List<BigDecimal> amounts() {
        return List.of();
    }

    static Class<? extends TransactionMetadata> classFor(TransactionType type) {
        return switch (type) {
            case FLIGHT -> FlightMetadata.class;
            case HOTEL -> HotelMetadata.class;
            case RAIL -> RailMetadata.class;
            case NAVAN_FEE -> NavanFeeMetadata.class;
        };
    }
}
