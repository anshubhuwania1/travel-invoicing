package com.navan.travel.service;

import com.navan.travel.dto.InvoiceResponse;
import com.navan.travel.dto.InvoiceSummary;
import com.navan.travel.dto.PageCursor;
import com.navan.travel.dto.PageResponse;
import com.navan.travel.exception.AlreadyExistsException;
import com.navan.travel.exception.ConflictException;
import com.navan.travel.exception.NotFoundException;
import com.navan.travel.model.Invoice;
import com.navan.travel.model.TravelTransaction;
import com.navan.travel.repository.InvoiceRepository;
import com.navan.travel.repository.TransactionRepository;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Reads use REPEATABLE_READ for the reason given on {@link TransactionService}. */
@Service
public class InvoiceService {

    private final InvoiceRepository invoices;
    private final TransactionRepository transactions;
    private final Clock clock;

    InvoiceService(InvoiceRepository invoices, TransactionRepository transactions, Clock clock) {
        this.invoices = invoices;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Transactional
    public InvoiceResponse create(List<String> transactionIds) {
        List<TravelTransaction> billed = lockBillable(transactionIds);
        requireSetNotInvoiced(transactionIds, null);
        return InvoiceAssembler.toResponse(invoices.save(new Invoice(billed, clock.instant())));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InvoiceResponse get(String id) {
        return invoices.findById(id).map(InvoiceAssembler::toResponse).orElseThrow(() -> notFound(id));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<InvoiceSummary> list(int limit, String cursor) {
        Limit oneExtra = Limit.of(limit + 1);
        List<Invoice> rows;
        if (cursor == null) {
            rows = invoices.findFirstPage(oneExtra);
        } else {
            PageCursor after = PageCursor.decode(cursor);
            rows = invoices.findPageAfter(after.createdAt(), after.id(), oneExtra);
        }
        return PageResponse.of(rows, limit, InvoiceSummary::from,
                last -> new PageCursor(last.getCreatedAt(), last.getId()));
    }

    @Transactional
    public InvoiceResponse replaceTransactions(String id, List<String> transactionIds) {
        Invoice invoice = lock(id);
        List<TravelTransaction> billed = lockBillable(transactionIds);
        requireSetNotInvoiced(transactionIds, id);
        invoice.clearLines();
        invoices.flush();
        invoice.snapshot(billed, clock.instant());
        return InvoiceAssembler.toResponse(invoice);
    }

    @Transactional
    public void delete(String id) {
        invoices.delete(lock(id));
    }

    private Invoice lock(String id) {
        return invoices.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
    }

    /**
     * Locks every transaction, so none can be edited or deleted while it is being copied,
     * then checks that they can share an invoice. Returns them in the caller's order.
     */
    private List<TravelTransaction> lockBillable(List<String> ids) {
        Set<String> distinct = new LinkedHashSet<>(ids);
        if (distinct.size() != ids.size()) {
            throw new ConflictException("the same transaction id is listed more than once");
        }
        Map<String, TravelTransaction> locked = transactions.findAllByIdForUpdate(distinct).stream()
                .collect(Collectors.toMap(TravelTransaction::getId, Function.identity()));
        requireNoneMissing(ids, locked);
        requireOneCurrency(locked);
        return ids.stream().map(locked::get).toList();
    }

    private static void requireNoneMissing(List<String> ids, Map<String, TravelTransaction> found) {
        List<String> missing = ids.stream().filter(id -> !found.containsKey(id)).toList();
        if (!missing.isEmpty()) {
            throw new NotFoundException("transactions not found: " + String.join(", ", missing));
        }
    }

    /**
     * Invoices may share transactions, but the same set cannot be invoiced twice. Called while holding
     * the row locks, so two requests for one set cannot both pass. The id lets a client whose first
     * response was lost find the invoice it created.
     *
     * @param currentId the invoice being patched, which may keep its own set; null on create
     */
    private void requireSetNotInvoiced(List<String> transactionIds, String currentId) {
        invoices.findIdByTransactionSetHash(Invoice.hashOf(transactionIds))
                .filter(existingId -> !existingId.equals(currentId))
                .ifPresent(existingId -> {
                    throw new AlreadyExistsException("these transactions are already invoiced together", existingId);
                });
    }

    private static void requireOneCurrency(Map<String, TravelTransaction> transactions) {
        Set<String> currencies = transactions.values().stream()
                .map(TravelTransaction::getCurrency).collect(Collectors.toCollection(TreeSet::new));
        if (currencies.size() > 1) {
            throw new ConflictException("an invoice must use one currency, found " + String.join(", ", currencies));
        }
    }

    private static NotFoundException notFound(String id) {
        return new NotFoundException("invoice " + id + " not found");
    }
}
