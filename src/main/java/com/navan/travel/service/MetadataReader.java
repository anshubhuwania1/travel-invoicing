package com.navan.travel.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.navan.travel.dto.metadata.TransactionMetadata;
import com.navan.travel.exception.InvalidRequestException;
import com.navan.travel.model.TransactionType;
import com.navan.travel.util.JsonPaths;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Binds raw metadata to the record for its type. Metadata is stored as sent, so this is stricter
 * than ordinary binding: a value Jackson would quietly convert would be stored with the wrong type.
 */
@Component
class MetadataReader {

    private static final int MAX_BYTES = 64 * 1024;
    private static final int MAX_DIGITS = 38;

    private final ObjectMapper strict;

    MetadataReader(ObjectMapper mapper) {
        strict = mapper.copy();
        strict.coercionConfigFor(LogicalType.Integer)
                .setCoercion(CoercionInputShape.String, CoercionAction.Fail);
        strict.coercionConfigFor(LogicalType.Float)
                .setCoercion(CoercionInputShape.String, CoercionAction.Fail);
        strict.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
    }

    TransactionMetadata read(TransactionType type, JsonNode metadata) {
        if (!metadata.isObject()) {
            throw new InvalidRequestException("metadata must be an object");
        }
        requireReasonableNumbers(metadata);
        if (metadata.toString().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new InvalidRequestException("metadata must not exceed " + MAX_BYTES + " bytes");
        }
        try {
            return strict.treeToValue(metadata, TransactionMetadata.classFor(type));
        } catch (JsonMappingException e) {
            throw new InvalidRequestException("invalid value for metadata." + JsonPaths.of(e));
        } catch (JsonProcessingException e) {
            throw new InvalidRequestException("metadata could not be read");
        }
    }

    /** Covers extra fields too. A short literal such as 1e20000 would expand to 20,000 digits. */
    private static void requireReasonableNumbers(JsonNode node) {
        if (node.isNumber()) {
            BigDecimal number = node.decimalValue();
            if (number.precision() > MAX_DIGITS || Math.abs((long) number.scale()) > MAX_DIGITS) {
                throw new InvalidRequestException("metadata contains a number with too many digits");
            }
        }
        node.forEach(MetadataReader::requireReasonableNumbers);
    }
}
