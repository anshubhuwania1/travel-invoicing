package com.navan.travel.repository;

import com.navan.travel.model.Invoice;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface InvoiceRepository extends JpaRepository<Invoice, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(String id);

    @Query("select count(l) > 0 from InvoiceLine l where l.transactionId = :transactionId")
    boolean isTransactionInvoiced(String transactionId);

    @Query("select i.id from Invoice i where i.transactionSetHash = :hash")
    Optional<String> findIdByTransactionSetHash(String hash);

    @Query("select i from Invoice i order by i.createdAt desc, i.id desc")
    List<Invoice> findFirstPage(Limit limit);

    /** See {@link TransactionRepository#findPageAfter}. */
    @Query("""
            select i from Invoice i
            where i.createdAt <= :createdAt and (i.createdAt < :createdAt or i.id < :id)
            order by i.createdAt desc, i.id desc""")
    List<Invoice> findPageAfter(Instant createdAt, String id, Limit limit);
}
