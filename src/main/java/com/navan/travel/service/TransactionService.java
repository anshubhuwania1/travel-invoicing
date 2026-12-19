package com.navan.travel.service;

import com.navan.travel.dto.CreateTransactionRequest;
import com.navan.travel.dto.FeeLineDto;
import com.navan.travel.dto.PageCursor;
import com.navan.travel.dto.PageResponse;
import com.navan.travel.dto.TaxLineDto;
import com.navan.travel.dto.TransactionResponse;
import com.navan.travel.dto.UpdateTransactionRequest;
import com.navan.travel.exception.AlreadyExistsException;
import com.navan.travel.exception.ConflictException;
import com.navan.travel.exception.InvalidRequestException;
import com.navan.travel.exception.NotFoundException;
import com.navan.travel.model.TravelTransaction;
import com.navan.travel.repository.InvoiceRepository;
import com.navan.travel.repository.TransactionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads use REPEATABLE_READ because a response is built from several queries (header, then lines):
 * they must all see the same version, or a concurrent PATCH could pair an old total with new lines.
 */
@Service
public class TransactionService {

    private final TransactionRepository transactions;
    private final InvoiceRepository invoices;
    private final TransactionWriter writer;
    private final TransactionValidator validator;
    private final Clock clock;

    TransactionService(TransactionRepository transactions, InvoiceRepository invoices, TransactionWriter writer,
                       TransactionValidator validator, Clock clock) {
        this.transactions = transactions;
        this.invoices = invoices;
        this.writer = writer;
        this.validator = validator;
        this.clock = clock;
    }

    /**
     * Not transactional on purpose: see {@link TransactionWriter}. The lookup before the insert
     * answers ordinary retries cheaply; the unique constraint is what guarantees a single row.
     */
    public TransactionResponse create(CreateTransactionRequest request) {
        String currency = request.currency().getCurrencyCode();
        validator.requireAmountsFit(currency, request.total(), request.taxLines(), request.feeLines());
        rejectIfExists(request.externalId());
        validator.requireValidMetadata(request.type(), currency, request.metadata());

        TravelTransaction transaction = new TravelTransaction(request.type(), request.externalId(),
                currency, toMicros(request.occurredAt()), request.total(),
                request.taxLines().stream().map(TaxLineDto::toModel).toList(),
                request.feeLines().stream().map(FeeLineDto::toModel).toList(),
                request.metadata(), clock.instant());
        try {
            return writer.insert(transaction);
        } catch (DataIntegrityViolationException e) {
            rejectIfExists(request.externalId());
            throw e;
        }
    }

    private void rejectIfExists(String externalId) {
        transactions.findIdByExternalId(externalId).ifPresent(id -> {
            throw new AlreadyExistsException(
                    "a transaction with external_id '" + externalId + "' already exists", id);
        });
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TransactionResponse get(String id) {
        return transactions.findById(id).map(TransactionResponse::from).orElseThrow(() -> notFound(id));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<TransactionResponse> list(int limit, String cursor) {
        Limit oneExtra = Limit.of(limit + 1);
        List<TravelTransaction> rows;
        if (cursor == null) {
            rows = transactions.findFirstPage(oneExtra);
        } else {
            PageCursor after = PageCursor.decode(cursor);
            rows = transactions.findPageAfter(after.createdAt(), after.id(), oneExtra);
        }
        return PageResponse.of(rows, limit, TransactionResponse::from,
                last -> new PageCursor(last.getCreatedAt(), last.getId()));
    }

    @Transactional
    public TransactionResponse update(String id, UpdateTransactionRequest request) {
        TravelTransaction transaction = lockUnbilled(id);
        requireImmutableFieldsUnchanged(transaction, request);
        if (request.changesNothing()) {
            throw new InvalidRequestException(
                    "supply at least one of occurred_at, total, tax_lines, fee_lines, metadata");
        }
        validator.requireAmountsFit(transaction.getCurrency(), request.total(), request.taxLines(),
                request.feeLines());

        if (request.metadata() != null) {
            validator.requireValidMetadata(transaction.getType(), transaction.getCurrency(), request.metadata());
            transaction.replaceMetadata(request.metadata());
        }
        if (request.occurredAt() != null) {
            transaction.changeOccurredAt(toMicros(request.occurredAt()));
        }
        if (request.total() != null) {
            transaction.changeTotal(request.total());
        }
        if (request.taxLines() != null) {
            transaction.replaceTaxLines(request.taxLines().stream().map(TaxLineDto::toModel).toList());
        }
        if (request.feeLines() != null) {
            transaction.replaceFeeLines(request.feeLines().stream().map(FeeLineDto::toModel).toList());
        }
        transaction.touch(clock.instant());
        return TransactionResponse.from(transaction);
    }

    @Transactional
    public void delete(String id) {
        transactions.delete(lockUnbilled(id));
    }

    /** Lock first, then check: invoicing takes the same row lock, so the answer cannot go stale. */
    private TravelTransaction lockUnbilled(String id) {
        TravelTransaction transaction = transactions.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
        if (invoices.isTransactionInvoiced(id)) {
            throw new ConflictException("transaction " + id + " is on an invoice and can no longer change");
        }
        return transaction;
    }

    private static void requireImmutableFieldsUnchanged(TravelTransaction current, UpdateTransactionRequest request) {
        if (request.type() != null && request.type() != current.getType()
                || request.externalId() != null && !request.externalId().equals(current.getExternalId())
                || request.currency() != null && !request.currency().equals(current.getCurrency())) {
            throw new InvalidRequestException("type, external_id and currency cannot be changed");
        }
    }

    private static Instant toMicros(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS);
    }

    private static NotFoundException notFound(String id) {
        return new NotFoundException("transaction " + id + " not found");
    }
}
