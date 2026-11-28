package com.example.tutorconnect.config;

import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Flyway owns the schema (db/migration/{vendor}). Demo and test profiles also load sample data,
 * which must run after the migrations, so it is done here rather than by spring.sql.init.
 */
@Configuration
class DatabaseMigration {
  @Bean
  FlywayMigrationStrategy migrateThenSeed(
      @Value("${app.seed.scripts:}") String scripts,
      @Value("${app.seed.mode:if-empty}") String mode,
      ResourceLoader resources) {
    return flyway -> {
      flyway.migrate();
      var locations =
          Arrays.stream(scripts.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
      if (locations.isEmpty()) return;
      var dataSource = flyway.getConfiguration().getDataSource();
      if (!"always".equals(mode)) {
        Integer users =
            new JdbcTemplate(dataSource).queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        if (users != null && users > 0) return;
      }
      var populator = new ResourceDatabasePopulator();
      locations.forEach(location -> populator.addScript(resources.getResource(location)));
      populator.execute(dataSource);
    };
  }
}
