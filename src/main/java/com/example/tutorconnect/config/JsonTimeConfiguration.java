package com.example.tutorconnect.config;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * The database and services keep times as UTC LocalDateTime. In JSON, write them with an explicit
 * offset ("2026-11-30T18:15:00Z") so clients never have to guess the zone.
 */
@Configuration
class JsonTimeConfiguration {
  @Bean
  SimpleModule utcLocalDateTimes() {
    var module = new SimpleModule("utc-local-date-times");
    module.addSerializer(
        LocalDateTime.class,
        new ValueSerializer<LocalDateTime>() {
          @Override
          public void serialize(
              LocalDateTime value, JsonGenerator generator, SerializationContext context) {
            generator.writeString(
                value.atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
          }
        });
    return module;
  }
}
