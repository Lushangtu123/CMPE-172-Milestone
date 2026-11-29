package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.example.tutorconnect.config.CacheConfiguration;
import com.example.tutorconnect.dto.SlotDto;
import com.example.tutorconnect.exception.AppException;
import com.example.tutorconnect.repository.SlotRepository;
import com.example.tutorconnect.service.AppointmentService;
import com.example.tutorconnect.service.SlotService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * The open-session cache: hits, eviction after every change, and behaviour under concurrency. Uses
 * the in-memory store with the same wrapper as Redis; {@code RedisAvailabilityCacheTests} repeats
 * the essentials against a real Redis.
 */
@SpringBootTest(
    properties = {
      // Own H2 database, pinned so the MySQL CI profile cannot redirect it.
      "spring.datasource.url=jdbc:h2:mem:availability_cache;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "spring.datasource.driver-class-name=org.h2.Driver",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'UTC'",
      "app.cache.type=memory"
    })
class AvailabilityCacheTests {
  // seed.sql: Maya=1 and Sam=2 are customers, Priya=3 tutors Algebra (service 1, 60 min).
  // Slot 1 is open, slot 2 is booked by Maya as appointment 1.
  static final long MAYA = 1, SAM = 2, PRIYA = 3, ALGEBRA = 1;

  @Autowired SlotService slots;
  @Autowired AppointmentService appointments;
  @Autowired CacheManager caches;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;
  @MockitoSpyBean SlotRepository repository;

  @BeforeEach
  void freshData() {
    new ResourceDatabasePopulator(
            new ClassPathResource("reset.sql"), new ClassPathResource("seed.sql"))
        .execute(dataSource);
    caches.getCache(CacheConfiguration.AVAILABLE_SLOTS).clear();
    clearInvocations(repository);
  }

  List<Long> openSlotIds() {
    return slots.available(null, null, null, null, 0, 50).items().stream()
        .map(SlotDto::slotId)
        .toList();
  }

  int databaseQueries() {
    return (int)
        mockingDetails(repository).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals("available"))
            .count();
  }

  @Test
  void repeatedListingsAreServedFromTheCache() {
    var first = openSlotIds();
    assertThat(openSlotIds()).isEqualTo(first);
    // The calendar-day overload goes through the proxy too and shares the entry.
    slots.available(null, null, (LocalDate) null, 0, 50);
    assertThat(databaseQueries()).isEqualTo(1);
  }

  @Test
  void bookingEvictsSoTheSlotDisappears() {
    assertThat(openSlotIds()).contains(1L);
    appointments.book(SAM, 1, ALGEBRA);
    assertThat(openSlotIds()).doesNotContain(1L);
    assertThat(databaseQueries()).isEqualTo(2);
  }

  @Test
  void cancellingEvictsSoTheSlotReturns() {
    assertThat(openSlotIds()).doesNotContain(2L);
    appointments.cancel(MAYA, 1);
    assertThat(openSlotIds()).contains(2L);
  }

  @Test
  void providerChangesEvict() {
    var start =
        LocalDateTime.now(ZoneOffset.UTC).plusDays(10).truncatedTo(ChronoUnit.HOURS);
    var before = openSlotIds();
    slots.create(PRIYA, ALGEBRA, start, start.plusMinutes(60));
    var added = new ArrayList<>(openSlotIds());
    added.removeAll(before);
    assertThat(added).as("the new slot is listed").hasSize(1);
    slots.remove(PRIYA, added.get(0));
    assertThat(openSlotIds()).isEqualTo(before);
  }

  @Test
  void aRejectedBookingLeavesTheCacheAlone() {
    openSlotIds();
    assertThatThrownBy(() -> appointments.book(SAM, 2, ALGEBRA)).isInstanceOf(AppException.class);
    openSlotIds();
    assertThat(databaseQueries()).as("nothing changed, nothing evicted").isEqualTo(1);
  }

  @Test
  void concurrentIdenticalMissesQueryTheDatabaseOnce() throws Exception {
    int threads = 16;
    var ready = new CountDownLatch(threads);
    var go = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(threads)) {
      var results = new ArrayList<Future<List<Long>>>();
      for (int i = 0; i < threads; i++)
        results.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  go.await();
                  return openSlotIds();
                }));
      ready.await();
      go.countDown();
      var first = results.get(0).get(10, TimeUnit.SECONDS);
      for (var r : results) assertThat(r.get(10, TimeUnit.SECONDS)).isEqualTo(first);
    }
    assertThat(databaseQueries()).isEqualTo(1);
  }

  @Test
  void twoCustomersRacingForOneSlotExactlyOneWinsAndTheCacheShowsIt() throws Exception {
    assertThat(openSlotIds()).contains(1L);
    var go = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<String> maya = () -> attempt(go, MAYA);
      Callable<String> sam = () -> attempt(go, SAM);
      var a = pool.submit(maya);
      var b = pool.submit(sam);
      go.countDown();
      assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder("booked", "rejected");
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM appointments WHERE active_slot_id = 1", Integer.class))
        .isEqualTo(1);
    assertThat(openSlotIds()).doesNotContain(1L);
  }

  String attempt(CountDownLatch go, long customer) throws InterruptedException {
    go.await();
    try {
      appointments.book(customer, 1, ALGEBRA);
      return "booked";
    } catch (AppException e) {
      return "rejected";
    }
  }

  /**
   * The classic cache-aside race, forced step by step: a listing reads the database (slot 1 open),
   * then a booking of slot 1 commits and evicts, and only then does the listing return its now
   * outdated page to the cache. That page must not be stored.
   */
  @Test
  void aListingThatReadBeforeABookingCommittedIsNotCached() throws Exception {
    var queried = new CountDownLatch(1);
    var booked = new CountDownLatch(1);
    var first = new AtomicBoolean(true);
    doAnswer(
            invocation -> {
              var page = invocation.callRealMethod();
              if (first.getAndSet(false)) {
                queried.countDown();
                assertThat(booked.await(10, TimeUnit.SECONDS)).isTrue();
              }
              return page;
            })
        .when(repository)
        .available(any(), any(), any(), any(), anyInt(), anyInt(), any());
    try (var pool = Executors.newSingleThreadExecutor()) {
      var slowListing = pool.submit(this::openSlotIds);
      assertThat(queried.await(10, TimeUnit.SECONDS)).isTrue();
      appointments.book(SAM, 1, ALGEBRA); // commits and evicts while the listing is in flight
      booked.countDown();
      assertThat(slowListing.get(10, TimeUnit.SECONDS))
          .as("that request saw the database before the booking")
          .contains(1L);
    }
    assertThat(openSlotIds()).as("the next listing is not served from the stale page").doesNotContain(1L);
  }

  /**
   * Stress: readers keep listing while a slot is booked and cancelled again; every listing taken
   * after a change completes reflects it. Each database read is slowed down to widen overlaps.
   */
  @Test
  void readersRacingBookingsNeverLeaveAStaleListing() throws Exception {
    doAnswer(
            invocation -> {
              Thread.sleep(3);
              return invocation.callRealMethod();
            })
        .when(repository)
        .available(any(), any(), any(), any(), anyInt(), anyInt(), any());
    var stop = new AtomicBoolean();
    try (var pool = Executors.newFixedThreadPool(6)) {
      var readers = new ArrayList<Future<?>>();
      for (int i = 0; i < 6; i++)
        readers.add(
            pool.submit(
                () -> {
                  while (!stop.get()) openSlotIds();
                  return null;
                }));
      for (int round = 0; round < 15; round++) {
        long appointment = appointments.book(SAM, 1, ALGEBRA);
        Thread.sleep(5); // let in-flight reads finish and try to store their results
        assertThat(openSlotIds()).as("round %d after booking", round).doesNotContain(1L);
        appointments.cancel(SAM, appointment);
        Thread.sleep(5);
        assertThat(openSlotIds()).as("round %d after cancelling", round).contains(1L);
      }
      stop.set(true);
      for (var r : readers) r.get(10, TimeUnit.SECONDS);
    }
  }
}
