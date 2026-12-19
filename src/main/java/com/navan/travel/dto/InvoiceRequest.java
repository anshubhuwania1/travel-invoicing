package com.navan.travel.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Body of invoice create and patch: exactly one of the two fields. */
public record InvoiceRequest(
        @Size(min = 1) String transactionId,
        @Size(min = 1, max = 100) List<@NotBlank String> transactionIds) {

    @AssertTrue(message = "provide exactly one of transaction_id or transaction_ids")
    public boolean isExactlyOneFieldSet() {
        return (transactionId == null) != (transactionIds == null)
                && (transactionId == null || !transactionId.isBlank());
    }

    public List<String> ids() {
        return transactionId != null ? List.of(transactionId) : transactionIds;
    }
}
