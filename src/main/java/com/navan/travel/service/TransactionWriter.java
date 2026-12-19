package com.navan.travel.service;

import com.navan.travel.dto.TransactionResponse;
import com.navan.travel.model.TravelTransaction;
import com.navan.travel.repository.TransactionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the insert's transaction boundary. It is a separate bean so that a unique-key violation has
 * fully rolled back before {@link TransactionService} looks up the row that won.
 */
@Component
class TransactionWriter {

    private final TransactionRepository transactions;

    TransactionWriter(TransactionRepository transactions) {
        this.transactions = transactions;
    }

    @Transactional
    TransactionResponse insert(TravelTransaction transaction) {
        return TransactionResponse.from(transactions.saveAndFlush(transaction));
    }
}
