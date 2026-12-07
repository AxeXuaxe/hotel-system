package app;

import config.ApplicationConfig;
import config.ConfigurationException;
import domain.Booking;
import domain.Guest;
import domain.Room;
import monitoring.AppMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.InMemoryBookingRepository;
import service.HotelService;

import java.time.LocalDate;

public class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);
    private static final int DEFAULT_PORT = 8081;
    private static final String BUILD_MARKER = "lr8-hotel-deploy-2";

    public static void main(String[] args) throws Exception {
        try {
            if (args.length > 0 && "check".equals(args[0])) {
                runCheck();
                return;
            }
            if (args.length > 0 && "demo".equals(args[0])) {
                runDemo();
                return;
            }
            startServer(args);
        } catch (ConfigurationException ex) {
            log.error("Application stopped because configuration is invalid: {}", ex.getMessage());
            System.exit(1);
        }
    }

    private static void startServer(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        ApplicationConfig config = ApplicationConfig.loadFromEnvironment();
        AppMetrics metrics = AppMetrics.prometheus();
        HotelService hotelService = new HotelService(new InMemoryBookingRepository(), config, metrics);
        HotelServer server = new HotelServer(hotelService, metrics, port);
        server.start();
        log.info("Hotel application is running at http://localhost:{}/", server.port());
        log.info("Environment={}, maxGuestsPerRoom={}, minStayDays={}",
                config.getEnvironment(), config.getMaxGuestsPerRoom(), config.getMinStayDays());
        log.info("Prometheus metrics: http://localhost:{}/metrics", server.port());
        Thread.currentThread().join();
    }

    private static void runCheck() {
        ApplicationConfig config = ApplicationConfig.loadFromEnvironment();
        HotelService service = new HotelService(new InMemoryBookingRepository(), config);
        Booking booking = book(service, config, config.getMaxGuestsPerRoom(), config.getMinStayDays(), 0);
        System.out.println("CONFIG_OK environment=" + config.getEnvironment());
        System.out.println("CONFIG_OK max.guests.per.room=" + config.getMaxGuestsPerRoom());
        System.out.println("CONFIG_OK min.stay.days=" + config.getMinStayDays());
        System.out.println("BOOKING_OK id=" + booking.getId()
                + " guests=" + booking.getGuestCount()
                + " nights=" + config.getMinStayDays());
        expectRejected(service, config, config.getMaxGuestsPerRoom() + 1,
                config.getMinStayDays(), 40, "LIMIT_GUESTS_OK");
        expectRejected(service, config, 1, config.getMinStayDays() - 1,
                80, "LIMIT_STAY_OK");
        if (!config.isAdminTokenConfigured()) {
            log.error("Configuration check failed: {} is not set", ApplicationConfig.ADMIN_TOKEN_ENV);
            throw new ConfigurationException("Admin access key is not configured.");
        }
        service.cancelBooking(booking.getId(), System.getenv(ApplicationConfig.ADMIN_TOKEN_ENV));
        System.out.println("CANCEL_OK booking cancelled using the access key from the environment");
    }

    private static void runDemo() {
        ApplicationConfig config = ApplicationConfig.loadFromEnvironment();
        HotelService service = new HotelService(new InMemoryBookingRepository(), config);
        System.out.println("Сценарий ЛР8: бронирование номера, версия 2");
        System.out.println("Сборка: " + BUILD_MARKER);
        System.out.println("Окружение: " + config.getEnvironment());
        System.out.println("Максимум гостей в номере: " + config.getMaxGuestsPerRoom());
        System.out.println("Минимальный срок, суток: " + config.getMinStayDays());
        Booking booking = book(service, config, config.getMaxGuestsPerRoom(), config.getMinStayDays(), 0);
        System.out.println("Бронирование создано, id=" + booking.getId()
                + ", гостей=" + booking.getGuestCount()
                + ", суток=" + config.getMinStayDays());
        System.out.println("Отказ по числу гостей:");
        expectRejected(service, config, config.getMaxGuestsPerRoom() + 1,
                config.getMinStayDays(), 40, "LIMIT_GUESTS_OK");
        System.out.println("Отказ по сроку проживания:");
        expectRejected(service, config, 1, config.getMinStayDays() - 1,
                80, "LIMIT_STAY_OK");
        if (config.isAdminTokenConfigured()) {
            service.cancelBooking(booking.getId(), System.getenv(ApplicationConfig.ADMIN_TOKEN_ENV));
            System.out.println("Административная отмена выполнена, значение ключа не печатается");
        } else {
            System.out.println("Административная отмена недоступна: "
                    + ApplicationConfig.ADMIN_TOKEN_ENV + " не задан");
        }
        System.out.println("VERIFY_OK environment=" + config.getEnvironment()
                + " maxGuests=" + config.getMaxGuestsPerRoom()
                + " minStay=" + config.getMinStayDays()
                + " bookingId=" + booking.getId()
                + " build=" + BUILD_MARKER);
    }

    private static void expectRejected(HotelService service,
                                       ApplicationConfig config,
                                       int guests,
                                       int nights,
                                       int dayOffset,
                                       String marker) {
        try {
            book(service, config, guests, Math.max(nights, 0), dayOffset);
        } catch (IllegalArgumentException ex) {
            System.out.println(marker + " " + ex.getMessage());
            return;
        }
        throw new ConfigurationException("Expected the booking to be rejected: " + marker);
    }

    private static Booking book(HotelService service,
                                ApplicationConfig config,
                                int guests,
                                int nights,
                                int dayOffset) {
        Guest guest = new Guest(1L, "Demo Guest", "+70000000000");
        Room room = new Room(1L, "201", config.getMaxGuestsPerRoom());
        LocalDate checkIn = LocalDate.of(2026, 6, 1).plusDays(dayOffset);
        LocalDate checkOut = checkIn.plusDays(nights);
        return service.createBooking(null, guest, room, checkIn, checkOut, guests);
    }
}
