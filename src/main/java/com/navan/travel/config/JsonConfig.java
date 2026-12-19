package com.navan.travel.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.type.format.jackson.JacksonJsonFormatMapper;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Bounds request bodies, accepts only ISO timestamps, and keeps metadata decimals exactly as sent. */
@Configuration
class JsonConfig {

    /** Room for 64 KB of metadata plus 200 full-length tax and fee lines. */
    private static final long MAX_BODY_BYTES = 512 * 1024;

    @Bean
    Jackson2ObjectMapperBuilderCustomizer strictRequestJson() {
        return builder -> builder
                .featuresToEnable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN)
                .postConfigurer(mapper -> {
                    mapper.configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false);
                    mapper.getFactory().setStreamReadConstraints(StreamReadConstraints.builder()
                            .maxDocumentLength(MAX_BODY_BYTES).build());
                    mapper.registerModule(new SimpleModule("iso-timestamps-only")
                            .addDeserializer(Instant.class,
                                    new IsoTimestampDeserializer<>(Instant.class, Instant::parse))
                            .addDeserializer(OffsetDateTime.class,
                                    new IsoTimestampDeserializer<>(OffsetDateTime.class, OffsetDateTime::parse)));
                });
    }

    /** Hibernate would otherwise use its own mapper, which reads decimals as double. */
    @Bean
    HibernatePropertiesCustomizer jsonColumnMapper(ObjectMapper mapper) {
        return properties ->
                properties.put(AvailableSettings.JSON_FORMAT_MAPPER, new JacksonJsonFormatMapper(mapper));
    }
}
