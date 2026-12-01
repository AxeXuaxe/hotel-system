package service;

import config.ApplicationConfig;
import domain.Booking;
import domain.Guest;
import domain.Room;
import monitoring.AppMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.BookingRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class HotelService {
    private static final Logger log = LoggerFactory.getLogger(HotelService.class);

    private final BookingRepository bookingRepository;
    private final ApplicationConfig config;
    private final AppMetrics metrics;

    public HotelService(BookingRepository bookingRepository, ApplicationConfig config) {
        this(bookingRepository, config, AppMetrics.inMemory());
    }

    public HotelService(BookingRepository bookingRepository, ApplicationConfig config, AppMetrics metrics) {
        if (config == null) {
            throw new IllegalArgumentException("Application configuration is required.");
        }
        this.bookingRepository = bookingRepository;
        this.config = config;
        this.metrics = metrics;
    }

    public ApplicationConfig getConfig() {
        return config;
    }

    public Booking createBooking(Long idIfNeeded,
                                 Guest guest,
                                 Room room,
                                 LocalDate checkIn,
                                 LocalDate checkOut) {
        return createBooking(idIfNeeded, guest, room, checkIn, checkOut, 1);
    }

    public Booking createBooking(Long idIfNeeded,
                                 Guest guest,
                                 Room room,
                                 LocalDate checkIn,
                                 LocalDate checkOut,
                                 int guestCount) {
        long started = System.nanoTime();
        metrics.operation();
        log.info(
                "Booking request received: guestId={}, roomNumber={}, guests={}, checkIn={}, checkOut={}",
                guest == null ? null : guest.getId(),
                room == null ? null : room.getNumber(),
                guestCount,
                checkIn,
                checkOut);
        try {
            try {
                validate(guest, room, checkIn, checkOut, guestCount);
            } catch (IllegalArgumentException ex) {
                metrics.error();
                metrics.bookingError();
                log.error("Booking operation failed: {}", ex.getMessage());
                throw ex;
            }

            List<Booking> conflicts = bookingRepository
                    .findBookingsForRoomBetween(room, checkIn, checkOut);
            if (!conflicts.isEmpty()) {
                metrics.error();
                metrics.roomOccupied();
                log.warn(
                        "Room {} is already booked for dates {} - {}",
                        room.getNumber(),
                        checkIn,
                        checkOut);
                throw new IllegalStateException("Room is already booked for given dates.");
            }

            Booking booking = new Booking();
            booking.setId(idIfNeeded);
            booking.setGuest(guest);
            booking.setRoom(room);
            booking.setCheckIn(checkIn);
            booking.setCheckOut(checkOut);
            booking.setGuestCount(guestCount);
            try {
                Booking saved = bookingRepository.save(booking);
                metrics.success();
                metrics.bookingCreated();
                log.info(
                        "Booking created: id={}, guestId={}, roomNumber={}, guests={}, nights={}",
                        saved.getId(),
                        guest.getId(),
                        room.getNumber(),
                        guestCount,
                        ChronoUnit.DAYS.between(checkIn, checkOut));
                return saved;
            } catch (RuntimeException ex) {
                metrics.error();
                metrics.bookingError();
                log.error("Booking operation failed: {}", ex.getMessage());
                throw ex;
            }
        } finally {
            metrics.recordDuration(System.nanoTime() - started);
        }
    }

    public Booking getBooking(Long id) {
        long started = System.nanoTime();
        metrics.operation();
        try {
            return bookingRepository.findById(id).map(found -> {
                metrics.success();
                log.info("Booking loaded: id={}", found.getId());
                return found;
            }).orElseThrow(() -> {
                metrics.error();
                metrics.bookingError();
                log.error("Booking operation failed: booking not found, id={}", id);
                return new IllegalArgumentException("Booking not found: " + id);
            });
        } finally {
            metrics.recordDuration(System.nanoTime() - started);
        }
    }

    public void cancelBooking(Long id, String accessKey) {
        long started = System.nanoTime();
        metrics.operation();
        try {
            if (!config.isAdminTokenConfigured()) {
                metrics.error();
                metrics.bookingError();
                log.error("Admin cancellation rejected: access key is not configured");
                throw new IllegalStateException("Admin access key is not configured.");
            }
            if (!config.adminTokenMatches(accessKey)) {
                metrics.error();
                metrics.bookingError();
                log.warn("Admin cancellation rejected: access key is invalid");
                throw new IllegalArgumentException("Admin cancellation denied.");
            }
            if (bookingRepository.findById(id).isEmpty()) {
                metrics.error();
                metrics.bookingError();
                log.error("Admin cancellation rejected: booking not found, id={}", id);
                throw new IllegalArgumentException("Booking not found: " + id);
            }
            bookingRepository.deleteById(id);
            metrics.success();
            log.info("Booking cancelled by administrator: id={}, environment={}", id, config.getEnvironment());
        } finally {
            metrics.recordDuration(System.nanoTime() - started);
        }
    }

    public void recordFailedOperation(String reason) {
        long started = System.nanoTime();
        metrics.operation();
        try {
            metrics.error();
            metrics.bookingError();
            log.error("Booking operation failed: {}", reason);
        } finally {
            metrics.recordDuration(System.nanoTime() - started);
        }
    }

    private void validate(Guest guest, Room room, LocalDate checkIn, LocalDate checkOut, int guestCount) {
        if (guest == null || room == null || checkIn == null || checkOut == null) {
            throw new IllegalArgumentException("Guest, room and dates must be provided.");
        }
        if (checkOut.isBefore(checkIn) || checkOut.isEqual(checkIn)) {
            throw new IllegalArgumentException("checkOut must be after checkIn.");
        }
        if (room.getCapacity() <= 0) {
            throw new IllegalArgumentException("Room capacity must be positive.");
        }
        if (guestCount <= 0) {
            throw new IllegalArgumentException("Guest count must be positive.");
        }
        if (guestCount > config.getMaxGuestsPerRoom()) {
            throw new IllegalArgumentException(
                    "Guest count exceeds the configured limit of " + config.getMaxGuestsPerRoom() + ".");
        }
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights < config.getMinStayDays()) {
            throw new IllegalArgumentException(
                    "Stay length is shorter than the configured minimum of " + config.getMinStayDays() + " days.");
        }
    }
}
