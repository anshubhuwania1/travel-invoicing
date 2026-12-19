package com.navan.travel.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Frozen copy of a transaction. Holds the transaction id as a plain value, not an association,
 * so reading an invoice cannot reach the live transaction. Never updated, only replaced.
 */
@Entity
@Immutable
@Table(name = "invoice_line")
public class InvoiceLine extends AssignedIdEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    private int lineNo;

    private String transactionId;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    private TransactionType type;

    private String externalId;

    private String currency;

    private Instant occurredAt;

    private BigDecimal total;

    @JdbcTypeCode(SqlTypes.JSON)
    private JsonNode metadata;

    @ElementCollection
    @CollectionTable(name = "invoice_line_tax", joinColumns = @JoinColumn(name = "invoice_line_id"))
    @OrderColumn(name = "line_no")
    private List<TaxLine> taxLines = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "invoice_line_fee", joinColumns = @JoinColumn(name = "invoice_line_id"))
    @OrderColumn(name = "line_no")
    private List<FeeLine> feeLines = new ArrayList<>();

    protected InvoiceLine() {
    }

    InvoiceLine(Invoice invoice, int lineNo, TravelTransaction source) {
        super("ln_");
        this.invoice = invoice;
        this.lineNo = lineNo;
        this.transactionId = source.getId();
        this.type = source.getType();
        this.externalId = source.getExternalId();
        this.currency = source.getCurrency();
        this.occurredAt = source.getOccurredAt();
        this.total = source.getTotal();
        this.metadata = source.getMetadata().deepCopy();
        this.taxLines.addAll(source.getTaxLines());
        this.feeLines.addAll(source.getFeeLines());
    }

    public String getTransactionId() {
        return transactionId;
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
}
