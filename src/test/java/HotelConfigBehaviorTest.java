import config.ApplicationConfig;
import domain.Booking;
import domain.Guest;
import domain.Room;
import org.junit.jupiter.api.Test;
import repository.InMemoryBookingRepository;
import service.HotelService;

import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class HotelConfigBehaviorTest {
    private final Guest guest = new Guest(1L, "Ivan Ivanov", "+79990001122");

    @Test
    void devConfigRejectsThirdGuestAndOneNightStay() {
        HotelService service = service(ApplicationConfig.load(Path.of("config/dev.properties")));

        Booking booking = service.createBooking(
                null, guest, room(10L, "101"),
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), 2);

        assertEquals(2, booking.getGuestCount());
        assertThrows(IllegalArgumentException.class, () -> service.createBooking(
                null, guest, room(11L, "102"),
                LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 12), 3));
        assertThrows(IllegalArgumentException.class, () -> service.createBooking(
                null, guest, room(12L, "103"),
                LocalDate.of(2026, 7, 20), LocalDate.of(2026, 7, 21), 1));
    }

    @Test
    void testConfigAllowsFourGuestsAndRequiresThreeNights() {
        HotelService service = service(ApplicationConfig.load(Path.of("config/test.properties")));

        Booking booking = service.createBooking(
                null, guest, room(20L, "201"),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 4), 4);

        assertEquals(4, booking.getGuestCount());
        assertThrows(IllegalArgumentException.class, () -> service.createBooking(
                null, guest, room(21L, "202"),
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 13), 5));
        IllegalArgumentException shortStay = assertThrows(IllegalArgumentException.class, () -> service.createBooking(
                null, guest, room(22L, "203"),
                LocalDate.of(2026, 8, 20), LocalDate.of(2026, 8, 22), 2));
        assertEquals("Stay length is shorter than the configured minimum of 3 days.", shortStay.getMessage());
    }

    @Test
    void adminCancellationUsesTokenAndDoesNotInventOne() {
        ApplicationConfig config = new ApplicationConfig("dev", 2, 2, "lab-token", "unit-test");
        HotelService service = service(config);
        Booking booking = service.createBooking(
                null, guest, room(30L, "301"),
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 3), 1);

        assertThrows(IllegalArgumentException.class, () -> service.cancelBooking(booking.getId(), "wrong-token"));
        service.cancelBooking(booking.getId(), "lab-token");
        assertThrows(IllegalArgumentException.class, () -> service.getBooking(booking.getId()));
    }

    @Test
    void missingAdminTokenDoesNotCancelBooking() {
        ApplicationConfig config = new ApplicationConfig("dev", 2, 2, " ", "unit-test");
        HotelService service = service(config);
        Booking booking = service.createBooking(
                null, guest, room(40L, "401"),
                LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 12), 1);

        assertThrows(IllegalStateException.class, () -> service.cancelBooking(booking.getId(), "lab-token"));
        assertNotNull(service.getBooking(booking.getId()));
    }

    private static HotelService service(ApplicationConfig config) {
        return new HotelService(new InMemoryBookingRepository(), config);
    }

    private static Room room(Long id, String number) {
        return new Room(id, number, 4);
    }
}
