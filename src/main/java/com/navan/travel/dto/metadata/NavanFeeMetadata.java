package com.navan.travel.dto.metadata;

import com.navan.travel.model.FeeKind;
import jakarta.validation.constraints.NotNull;

public record NavanFeeMetadata(
        @NotNull FeeKind feeKind,
        String description,
        String relatedExternalId) implements TransactionMetadata {
}
