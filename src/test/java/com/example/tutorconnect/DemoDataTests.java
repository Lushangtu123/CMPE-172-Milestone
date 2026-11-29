package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.TestPropertySource;

/**
 * demo-data.sql is loaded the way the demo profile loads it (after migrations and seed.sql), adds a
 * richer demo, and is safe to run again.
 */
@SpringBootTest
@TestPropertySource(
    properties = {
      // Pin every H2 connection setting so the MySQL CI profile's driver, user and init SQL
      // don't leak into this H2 database.
      "spring.datasource.url=jdbc:h2:mem:demo_data;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "spring.datasource.driver-class-name=org.h2.Driver",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'UTC'",
      "app.seed.scripts=classpath:reset.sql,classpath:seed.sql,classpath:demo-data.sql"
    })
class DemoDataTests {
  static final List<String> TABLES =
      List.of("users", "providers", "services", "availability_slots", "appointments");

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  long count(String sql) {
    return jdbc.queryForObject(sql, Long.class);
  }

  @Test
  void addsTutorsSubjectsTimesAndHistoryAndIsIdempotent() {
    var before = TABLES.stream().map(t -> count("SELECT COUNT(*) FROM " + t)).toList();
    new ResourceDatabasePopulator(new ClassPathResource("demo-data.sql")).execute(dataSource);
    assertThat(TABLES.stream().map(t -> count("SELECT COUNT(*) FROM " + t)).toList())
        .as("a second run on the same day adds nothing")
        .isEqualTo(before);

    assertThat(count("SELECT COUNT(*) FROM providers")).isEqualTo(5);
    assertThat(count("SELECT COUNT(*) FROM services")).isEqualTo(10);
    assertThat(
            count(
                "SELECT COUNT(*) FROM availability_slots WHERE active = TRUE AND start_time >"
                    + " CURRENT_TIMESTAMP AND MINUTE(start_time) = 0"))
        .as("upcoming demo times start on the hour")
        .isGreaterThanOrEqualTo(21);
    assertThat(
            count(
                "SELECT COUNT(*) FROM appointments a JOIN users u ON u.user_id = a.user_id"
                    + " WHERE u.email = 'maya.patel@example.com' AND a.status <> 'BOOKED'"))
        .as("Maya has past and cancelled sessions to show in history")
        .isEqualTo(3);
    assertThat(
            count(
                "SELECT COUNT(*) FROM availability_slots WHERE active = TRUE AND start_time <"
                    + " CURRENT_TIMESTAMP"))
        .as("past sessions do not clutter tutors' availability")
        .isZero();
  }
}
