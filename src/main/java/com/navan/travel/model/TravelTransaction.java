package com.navan.travel.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "transactions")
public class TravelTransaction extends AssignedIdEntity {

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(updatable = false)
    private TransactionType type;

    @Column(updatable = false)
    private String externalId;

    @Column(updatable = false)
    private String currency;

    private Instant occurredAt;

    private BigDecimal total;

    @JdbcTypeCode(SqlTypes.JSON)
    private JsonNode metadata;

    @ElementCollection
    @CollectionTable(name = "transaction_tax_line", joinColumns = @JoinColumn(name = "transaction_id"))
    @OrderColumn(name = "line_no")
    private List<TaxLine> taxLines = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "transaction_fee_line", joinColumns = @JoinColumn(name = "transaction_id"))
    @OrderColumn(name = "line_no")
    private List<FeeLine> feeLines = new ArrayList<>();

    @Column(updatable = false)
    private Instant createdAt;

    private Instant updatedAt;

    protected TravelTransaction() {
    }

    public TravelTransaction(TransactionType type, String externalId, String currency, Instant occurredAt,
                             BigDecimal total, List<TaxLine> taxLines, List<FeeLine> feeLines,
                             JsonNode metadata, Instant now) {
        super("txn_");
        this.type = type;
        this.externalId = externalId;
        this.currency = currency;
        this.occurredAt = occurredAt;
        this.total = total;
        this.taxLines.addAll(taxLines);
        this.feeLines.addAll(feeLines);
        this.metadata = metadata;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void changeOccurredAt(Instant newValue) {
        this.occurredAt = newValue;
    }

    public void changeTotal(BigDecimal newValue) {
        this.total = newValue;
    }

    public void replaceMetadata(JsonNode newValue) {
        this.metadata = newValue;
    }

    public void replaceTaxLines(List<TaxLine> lines) {
        taxLines.clear();
        taxLines.addAll(lines);
    }

    public void replaceFeeLines(List<FeeLine> lines) {
        feeLines.clear();
        feeLines.addAll(lines);
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public TransactionType getType() {
        return type;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public JsonNode getMetadata() {
        return metadata;
    }

    public List<TaxLine> getTaxLines() {
        return List.copyOf(taxLines);
    }

    public List<FeeLine> getFeeLines() {
        return List.copyOf(feeLines);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
