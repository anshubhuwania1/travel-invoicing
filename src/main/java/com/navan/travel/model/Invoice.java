package com.navan.travel.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

@Entity
@Table(name = "invoice")
public class Invoice extends AssignedIdEntity {

    private String currency;

    private BigDecimal total;

    /** Unique in the database, so one set of transactions has at most one invoice. */
    private String transactionSetHash;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<InvoiceLine> lines = new ArrayList<>();

    @Column(updatable = false)
    private Instant createdAt;

    private Instant updatedAt;

    protected Invoice() {
    }

    public Invoice(List<TravelTransaction> transactions, Instant now) {
        super("inv_");
        this.createdAt = now;
        snapshot(transactions, now);
    }

    /** Must be flushed before {@link #snapshot}: Hibernate runs inserts before deletes. */
    public void clearLines() {
        lines.clear();
    }

    /** Copies the transactions, which the caller has checked to be non-empty and of one currency. */
    public void snapshot(List<TravelTransaction> transactions, Instant now) {
        for (TravelTransaction transaction : transactions) {
            lines.add(new InvoiceLine(this, lines.size(), transaction));
        }
        this.currency = transactions.getFirst().getCurrency();
        this.total = lines.stream().map(InvoiceLine::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        this.transactionSetHash = hashOf(transactions.stream().map(TravelTransaction::getId).toList());
        this.updatedAt = now;
    }

    /** Same ids in any order give the same hash. */
    public static String hashOf(Collection<String> transactionIds) {
        String sorted = transactionIds.stream().sorted().collect(Collectors.joining(","));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sorted.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every JVM must provide SHA-256", e);
        }
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public List<InvoiceLine> getLines() {
        return List.copyOf(lines);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
