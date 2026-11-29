package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.tutorconnect.config.CacheConfiguration;
import com.example.tutorconnect.dto.SlotDto;
import com.example.tutorconnect.service.AppointmentService;
import com.example.tutorconnect.service.SlotService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;

/** The availability cache against a real Redis (Testcontainers); skipped where Docker is absent. */
@EnabledIf("dockerAvailable")
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:redis_cache;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "spring.datasource.driver-class-name=org.h2.Driver",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'UTC'",
      "app.cache.type=redis",
      "app.cache.availability-ttl=30s",
      "app.cache.retry-after=1s"
    })
class RedisAvailabilityCacheTests {
  static final String KEYS = "tutorconnect:v1:" + CacheConfiguration.AVAILABLE_SLOTS + "::*";
  static GenericContainer<?> redis;

  static boolean dockerAvailable() {
    return DockerClientFactory.instance().isDockerAvailable();
  }

  @DynamicPropertySource
  static void redisUrl(DynamicPropertyRegistry registry) {
    if (redis == null) {
      redis = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
      redis.start();
    }
    registry.add(
        "spring.data.redis.url",
        () -> "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
  }

  @Autowired SlotService slots;
  @Autowired AppointmentService appointments;
  @Autowired CacheManager caches;
  @Autowired RedisConnectionFactory connections;
  @Autowired DataSource dataSource;

  @BeforeEach
  void freshData() {
    new ResourceDatabasePopulator(
            new ClassPathResource("reset.sql"), new ClassPathResource("seed.sql"))
        .execute(dataSource);
    caches.getCache(CacheConfiguration.AVAILABLE_SLOTS).clear();
  }

  List<Long> openSlotIds() {
    return slots.available(null, null, null, null, 0, 50).items().stream()
        .map(SlotDto::slotId)
        .toList();
  }

  Set<byte[]> cachedKeys() {
    try (var connection = connections.getConnection()) {
      return connection.keyCommands().keys(KEYS.getBytes(StandardCharsets.UTF_8));
    }
  }

  @Test
  void listingsAreStoredInRedisWithATtlAndABookingRemovesThem() {
    assertThat(openSlotIds()).contains(1L);
    var keys = cachedKeys();
    assertThat(keys).hasSize(1);
    try (var connection = connections.getConnection()) {
      assertThat(connection.keyCommands().ttl(keys.iterator().next())).isBetween(1L, 30L);
    }
    appointments.book(2, 1, 1);
    assertThat(cachedKeys()).as("evicted after the booking committed").isEmpty();
    assertThat(openSlotIds()).doesNotContain(1L);
    assertThat(cachedKeys()).hasSize(1);
  }

  /**
   * Redis stops answering: listings and bookings keep working from the database. The booking's
   * eviction could not reach Redis, so after Redis returns the old entry (slot 1 still open) must
   * not be served.
   */
  @Test
  void aRedisOutageFallsBackToTheDatabaseAndRecoversWithoutStaleEntries() throws Exception {
    assertThat(openSlotIds()).contains(1L);
    assertThat(cachedKeys()).hasSize(1);
    var docker = redis.getDockerClient();
    docker.pauseContainerCmd(redis.getContainerId()).exec();
    try {
      long started = System.nanoTime();
      appointments.book(2, 1, 1);
      assertThat(openSlotIds()).as("served from the database").doesNotContain(1L);
      assertThat((System.nanoTime() - started) / 1_000_000)
          .as("one short timeout, then Redis is skipped")
          .isLessThan(3_000);
    } finally {
      docker.unpauseContainerCmd(redis.getContainerId()).exec();
    }
    Thread.sleep(1_500); // retry-after
    assertThat(openSlotIds()).as("the pre-outage entry was cleared").doesNotContain(1L);
    assertThat(cachedKeys()).as("caching resumed").hasSize(1);
  }
}
