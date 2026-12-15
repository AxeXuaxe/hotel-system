import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import config.ApplicationConfig;
import config.ConfigurationException;
import domain.Booking;
import domain.Guest;
import domain.Room;
import monitoring.AppMetrics;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import repository.InMemoryBookingRepository;
import service.FailingNotificationService;
import service.HotelService;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Точки отказа бронирования: некорректное число гостей, превышение лимита,
 * занятый номер, слишком короткий срок, ошибка конфигурации и отказ уведомления.
 * Неудачная операция не должна менять уже сохраненные бронирования.
 */
public class HotelReliabilityTest {
    private static final LocalDate CHECK_IN = LocalDate.of(2026, 8, 1);

    @Test
    void negativeGuestCountIsRejectedAndStateStaysEmpty() {
        Fixture fixture = fixture(5, 1);
        assertThrows(IllegalArgumentException.class, () -> book(fixture, -1, 2, 0));

        assertEquals(0, fixture.repository.count());
        assertEquals(0L, fixture.metrics.successCount());
        assertEquals(1L, fixture.metrics.errorCount());
        assertEquals(1L, fixture.metrics.detectedErrorCount());
        assertEquals(0L, fixture.metrics.bookingsCount());
    }

    @Test
    void zeroGuestCountIsRejected() {
        Fixture fixture = fixture(5, 1);
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> book(fixture, 0, 2, 0));

        assertTrue(error.getMessage().contains("positive"));
        assertEquals(0, fixture.repository.count());
        assertEquals(1L, fixture.metrics.bookingErrorsCount());
    }

    @Test
    void guestCountAboveLimitIsRejected() {
        Fixture fixture = fixture(5, 1);
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> book(fixture, 6, 2, 0));

        assertTrue(error.getMessage().contains("limit"));
        assertEquals(0, fixture.repository.count());
        assertEquals(1L, fixture.metrics.errorCount());
        assertEquals(0L, fixture.metrics.bookingsCount());
    }

    @Test
    void stayShorterThanMinimumIsRejected() {
        Fixture fixture = fixture(4, 2);
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> book(fixture, 1, 1, 0));

        assertTrue(error.getMessage().contains("minimum"));
        assertEquals(0, fixture.repository.count());
        assertEquals(0L, fixture.metrics.successCount());
    }

    @Test
    void noFreeRoomsKeepsTheExistingBooking() {
        Fixture fixture = fixture(4, 1);
        Booking stored = book(fixture, 2, 4, 0);
        int storedGuests = stored.getGuestCount();
        LocalDate storedCheckIn = stored.getCheckIn();
        LocalDate storedCheckOut = stored.getCheckOut();

        Guest second = new Guest(2L, "Petr Petrov", "+79990000002");
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> fixture.service.createBooking(
                null,
                second,
                fixture.room,
                CHECK_IN,
                CHECK_IN.plusDays(4),
                1));

        assertTrue(error.getMessage().contains("already booked"));
        assertEquals(1, fixture.repository.count());
        Booking reloaded = fixture.service.getBooking(stored.getId());
        assertEquals(storedGuests, reloaded.getGuestCount());
        assertEquals(storedCheckIn, reloaded.getCheckIn());
        assertEquals(storedCheckOut, reloaded.getCheckOut());
        assertEquals(1L, fixture.metrics.bookingsCount());
        assertEquals(1L, fixture.metrics.occupiedCount());
        assertEquals(1L, fixture.metrics.errorCount());
    }

    @Test
    void guestCountBoundaryValues() {
        Fixture fixture = fixture(5, 1);

        assertThrows(IllegalArgumentException.class, () -> book(fixture, -1, 2, 0));
        assertThrows(IllegalArgumentException.class, () -> book(fixture, 0, 2, 10));
        assertEquals(0, fixture.repository.count());

        Booking oneGuest = book(fixture, 1, 2, 20);
        Booking fiveGuests = book(fixture, 5, 2, 30);
        assertEquals(1, oneGuest.getGuestCount());
        assertEquals(5, fiveGuests.getGuestCount());
        assertEquals(2, fixture.repository.count());

        assertThrows(IllegalArgumentException.class, () -> book(fixture, 6, 2, 40));
        assertEquals(2, fixture.repository.count());
        assertEquals(1, fixture.service.getBooking(oneGuest.getId()).getGuestCount());
        assertEquals(5, fixture.service.getBooking(fiveGuests.getId()).getGuestCount());
    }

    @Test
    void devConfigurationBoundaryValues() throws Exception {
        ApplicationConfig config = ApplicationConfig.load(Path.of("config/dev.properties"));
        Fixture fixture = fixture(config);
        int limit = config.getMaxGuestsPerRoom();
        int minimumStay = config.getMinStayDays();

        assertThrows(IllegalArgumentException.class, () -> book(fixture, -1, minimumStay, 0));
        assertThrows(IllegalArgumentException.class, () -> book(fixture, 0, minimumStay, 10));
        assertEquals(0, fixture.repository.count());

        assertEquals(1, book(fixture, 1, minimumStay, 20).getGuestCount());
        assertEquals(limit, book(fixture, limit, minimumStay, 30).getGuestCount());
        assertThrows(IllegalArgumentException.class, () -> book(fixture, limit + 1, minimumStay, 40));
        assertThrows(IllegalArgumentException.class, () -> book(fixture, 1, minimumStay - 1, 50));
        assertEquals(2, fixture.repository.count());
    }

    @Test
    void notificationFailureKeepsAValidBooking() {
        InMemoryBookingRepository repository = new InMemoryBookingRepository();
        AppMetrics metrics = AppMetrics.prometheus();
        HotelService service = new HotelService(
                repository,
                new ApplicationConfig("dev", 4, 1, null, "unit-test"),
                metrics,
                new FailingNotificationService());
        Room room = new Room(10L, "101", 4);
        Guest guest = new Guest(7L, "Anna Petrova", "SECRET-PHONE-9");

        Booking booking = service.createBooking(
                null, guest, room, CHECK_IN, CHECK_IN.plusDays(3), 2);

        assertEquals(1, repository.count());
        assertEquals(2, booking.getGuestCount());
        assertEquals(CHECK_IN, booking.getCheckIn());
        assertEquals(guest.getId(), booking.getGuest().getId());
        assertEquals(room.getNumber(), booking.getRoom().getNumber());
        assertEquals(1L, metrics.successCount());
        assertEquals(0L, metrics.errorCount());
        assertEquals(1L, metrics.notificationErrorsCount());
        assertEquals(1L, metrics.detectedErrorCount());
        assertTrue(metrics.scrape().contains("hotel_notification_errors_total"));
        Booking reloaded = service.getBooking(booking.getId());
        assertEquals(2, reloaded.getGuestCount());
        assertEquals(guest.getId(), reloaded.getGuest().getId());
    }

    @Test
    void applicationContinuesAfterHandledErrors() {
        Fixture fixture = fixture(4, 2);
        Booking first = book(fixture, 1, 2, 0);
        assertThrows(IllegalArgumentException.class, () -> book(fixture, -2, 2, 10));
        assertThrows(IllegalStateException.class, () -> book(fixture, 1, 2, 0));
        assertEquals(1, fixture.repository.count());

        Booking second = book(fixture, 2, 3, 20);
        assertEquals(2, fixture.repository.count());
        assertEquals(2L, fixture.metrics.successCount());
        assertEquals(2L, fixture.metrics.errorCount());
        assertEquals(first.getId(), fixture.service.getBooking(first.getId()).getId());
        assertEquals(2, fixture.service.getBooking(second.getId()).getGuestCount());
    }

    @Test
    void logsRecordSuccessInvalidInputAndBusinessRules() {
        Fixture fixture = fixture(5, 2);
        Logger logger = (Logger) LoggerFactory.getLogger(HotelService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            book(fixture, 1, 2, 0);
            assertThrows(IllegalArgumentException.class, () -> book(fixture, -2, 2, 10));
            assertThrows(IllegalArgumentException.class, () -> book(fixture, 6, 2, 20));
            assertThrows(IllegalStateException.class, () -> book(fixture, 1, 2, 0));
        } finally {
            logger.detachAppender(appender);
        }

        List<String> messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertTrue(messages.stream().anyMatch(message -> message.contains("Booking started:")));
        assertTrue(messages.stream().anyMatch(message -> message.contains("Booking completed successfully:")));
        assertTrue(messages.stream().anyMatch(message -> message.equals("Invalid guest count: -2")));
        assertTrue(messages.stream().anyMatch(message -> message.contains("Booking rejected by business rule:")));
        assertTrue(messages.stream().anyMatch(message -> message.contains("Not enough free rooms:")));
        assertTrue(messages.stream().noneMatch(message -> message.contains("SECRET-PHONE-9")));
        assertEquals(Level.WARN, levelOf(appender, "Invalid guest count:"));
        assertEquals(Level.WARN, levelOf(appender, "Booking rejected by business rule:"));
        assertEquals(Level.INFO, levelOf(appender, "Booking completed successfully:"));
    }

    @Test
    void invalidConfigurationIsLoggedAndStartupStops() throws Exception {
        Path dev = Path.of("config/dev.properties");
        Path test = Path.of("config/test.properties");
        String devBefore = Files.readString(dev);
        String testBefore = Files.readString(test);
        Path missingLimit = Files.createTempFile("hotel-missing-limit-", ".properties");
        Path invalidLimit = Files.createTempFile("hotel-invalid-limit-", ".properties");
        Logger logger = (Logger) LoggerFactory.getLogger(ApplicationConfig.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            Files.writeString(missingLimit, "app.environment=dev\nmax.guests.per.room=2\n");
            ConfigurationException missing = assertThrows(
                    ConfigurationException.class, () -> ApplicationConfig.load(missingLimit));
            assertTrue(missing.getMessage().contains("min.stay.days"));

            Files.writeString(invalidLimit, """
                    app.environment=dev
                    max.guests.per.room=2
                    min.stay.days=-5
                    """);
            ConfigurationException negative = assertThrows(
                    ConfigurationException.class, () -> ApplicationConfig.load(invalidLimit));
            assertTrue(negative.getMessage().contains("min.stay.days"));

            Path broken = Files.createTempFile("hotel-startup-", ".properties");
            Files.writeString(broken, "app.environment=dev\nmax.guests.per.room=2\n");
            Process process = new ProcessBuilder(
                    Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                    "-Dapp.config=" + broken.toAbsolutePath(),
                    "-cp",
                    System.getProperty("java.class.path"),
                    "app.Main",
                    "check")
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!finished) {
                process.destroyForcibly();
            }
            assertTrue(finished);
            assertEquals(1, process.exitValue());
            assertTrue(output.contains("min.stay.days"));
            Files.deleteIfExists(broken);
        } finally {
            logger.detachAppender(appender);
            Files.deleteIfExists(missingLimit);
            Files.deleteIfExists(invalidLimit);
        }

        assertEquals(devBefore, Files.readString(dev));
        assertEquals(testBefore, Files.readString(test));
        assertTrue(appender.list.stream().anyMatch(event -> event.getLevel() == Level.ERROR
                && event.getFormattedMessage().contains("min.stay.days")));
    }

    private static Level levelOf(ListAppender<ILoggingEvent> appender, String fragment) {
        return appender.list.stream()
                .filter(event -> event.getFormattedMessage().contains(fragment))
                .findFirst()
                .orElseThrow()
                .getLevel();
    }

    private static Fixture fixture(int maxGuests, int minStay) {
        return fixture(new ApplicationConfig("dev", maxGuests, minStay, null, "unit-test"));
    }

    private static Fixture fixture(ApplicationConfig config) {
        InMemoryBookingRepository repository = new InMemoryBookingRepository();
        AppMetrics metrics = AppMetrics.prometheus();
        return new Fixture(
                repository,
                metrics,
                new HotelService(repository, config, metrics),
                new Room(10L, "101", Math.max(config.getMaxGuestsPerRoom(), 1)),
                new Guest(1L, "Ivan Ivanov", "SECRET-PHONE-9"));
    }

    private static Booking book(Fixture fixture, int guests, int nights, int dayOffset) {
        LocalDate checkIn = CHECK_IN.plusDays(dayOffset);
        return fixture.service.createBooking(
                null,
                fixture.guest,
                fixture.room,
                checkIn,
                checkIn.plusDays(nights),
                guests);
    }

    private record Fixture(
            InMemoryBookingRepository repository,
            AppMetrics metrics,
            HotelService service,
            Room room,
            Guest guest) {
    }
}
