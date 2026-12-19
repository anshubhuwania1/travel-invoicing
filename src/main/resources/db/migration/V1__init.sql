-- Money is DECIMAL(19,4): wide enough for every ISO 4217 minor unit. The API rejects
-- amounts with more decimals than the currency allows, so nothing is ever rounded.

CREATE TABLE transactions (
    id          VARCHAR(40)                 NOT NULL PRIMARY KEY,
    type        VARCHAR(20)                 NOT NULL,
    external_id VARCHAR(255)                NOT NULL,
    currency    VARCHAR(3)                  NOT NULL,
    occurred_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    total       DECIMAL(19, 4)              NOT NULL,
    metadata    JSON                        NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_transactions_external_id UNIQUE (external_id),
    CONSTRAINT ck_transactions_type CHECK (type IN ('FLIGHT', 'HOTEL', 'RAIL', 'NAVAN_FEE'))
);
-- Matches the list ordering, so a page is an index range read, not a sort.
CREATE INDEX ix_transactions_page ON transactions (created_at DESC, id DESC);

CREATE TABLE transaction_tax_line (
    transaction_id VARCHAR(40)    NOT NULL,
    line_no        INTEGER        NOT NULL,
    name           VARCHAR(255)   NOT NULL,
    rate           DECIMAL(9, 6),
    amount         DECIMAL(19, 4) NOT NULL,
    PRIMARY KEY (transaction_id, line_no),
    CONSTRAINT fk_transaction_tax_line FOREIGN KEY (transaction_id) REFERENCES transactions (id)
);

CREATE TABLE transaction_fee_line (
    transaction_id VARCHAR(40)    NOT NULL,
    line_no        INTEGER        NOT NULL,
    name           VARCHAR(255)   NOT NULL,
    amount         DECIMAL(19, 4) NOT NULL,
    PRIMARY KEY (transaction_id, line_no),
    CONSTRAINT fk_transaction_fee_line FOREIGN KEY (transaction_id) REFERENCES transactions (id)
);

CREATE TABLE invoice (
    id         VARCHAR(40)                 NOT NULL PRIMARY KEY,
    currency   VARCHAR(3)                  NOT NULL,
    total      DECIMAL(19, 4)              NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    -- SHA-256 of the sorted transaction ids: one set of transactions has at most one invoice.
    transaction_set_hash VARCHAR(64)       NOT NULL,
    CONSTRAINT uq_invoice_transaction_set UNIQUE (transaction_set_hash)
);
CREATE INDEX ix_invoice_page ON invoice (created_at DESC, id DESC);

-- Frozen copy of a transaction. transaction_id records provenance and blocks deletion of a
-- billed transaction (no ON DELETE CASCADE); it is never joined to build an invoice.
CREATE TABLE invoice_line (
    id             VARCHAR(40)                 NOT NULL PRIMARY KEY,
    invoice_id     VARCHAR(40)                 NOT NULL,
    line_no        INTEGER                     NOT NULL,
    transaction_id VARCHAR(40)                 NOT NULL,
    type           VARCHAR(20)                 NOT NULL,
    external_id    VARCHAR(255)                NOT NULL,
    currency       VARCHAR(3)                  NOT NULL,
    occurred_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    total          DECIMAL(19, 4)              NOT NULL,
    metadata       JSON                        NOT NULL,
    CONSTRAINT uq_invoice_line_transaction UNIQUE (invoice_id, transaction_id),
    CONSTRAINT fk_invoice_line_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (id)
);
-- "Is this transaction on any invoice?", asked by every transaction PATCH and DELETE.
CREATE INDEX ix_invoice_line_transaction ON invoice_line (transaction_id);
-- Added after the index so H2 reuses it instead of creating a second one for the foreign key.
ALTER TABLE invoice_line ADD CONSTRAINT fk_invoice_line_transaction
    FOREIGN KEY (transaction_id) REFERENCES transactions (id);

CREATE TABLE invoice_line_tax (
    invoice_line_id VARCHAR(40)    NOT NULL,
    line_no         INTEGER        NOT NULL,
    name            VARCHAR(255)   NOT NULL,
    rate            DECIMAL(9, 6),
    amount          DECIMAL(19, 4) NOT NULL,
    PRIMARY KEY (invoice_line_id, line_no),
    CONSTRAINT fk_invoice_line_tax FOREIGN KEY (invoice_line_id) REFERENCES invoice_line (id)
);

CREATE TABLE invoice_line_fee (
    invoice_line_id VARCHAR(40)    NOT NULL,
    line_no         INTEGER        NOT NULL,
    name            VARCHAR(255)   NOT NULL,
    amount          DECIMAL(19, 4) NOT NULL,
    PRIMARY KEY (invoice_line_id, line_no),
    CONSTRAINT fk_invoice_line_fee FOREIGN KEY (invoice_line_id) REFERENCES invoice_line (id)
);
