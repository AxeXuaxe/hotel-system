package monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Реестр метрик. Счётчик application_operations публикуется с меткой result,
 * поэтому Prometheus отдаёт application_operations_total{result="success|error"}.
 * Отдельный счётчик application_errors считает все обнаруженные ошибки,
 * включая отказ дополнительной операции уведомления.
 */
public final class AppMetrics {
    private final MeterRegistry registry;
    private final AtomicLong started = new AtomicLong();
    private final Counter successes;
    private final Counter failures;
    private final Counter detectedErrors;
    private final Counter bookings;
    private final Counter occupied;
    private final Counter bookingErrors;
    private final Counter notificationErrors;
    private final Timer operationDuration;

    private AppMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.successes = Counter.builder("application_operations")
                .description("Hotel application operations by result")
                .tag("result", "success")
                .register(registry);
        this.failures = Counter.builder("application_operations")
                .description("Hotel application operations by result")
                .tag("result", "error")
                .register(registry);
        this.detectedErrors = Counter.builder("application_errors")
                .description("Errors detected by the hotel application")
                .register(registry);
        this.bookings = Counter.builder("hotel_bookings")
                .description("Number of successfully created room bookings")
                .register(registry);
        this.occupied = Counter.builder("hotel_booking_occupied")
                .description("Attempts to book a room that is already taken")
                .register(registry);
        this.bookingErrors = Counter.builder("hotel_booking_errors")
                .description("Booking operations that failed because of invalid data or rules")
                .register(registry);
        this.notificationErrors = Counter.builder("hotel_notification_errors")
                .description("Failed guest notification attempts")
                .register(registry);
        this.operationDuration = Timer.builder("application_operation_duration")
                .description("Duration of hotel application operations")
                .register(registry);
    }

    public static AppMetrics prometheus() {
        return new AppMetrics(new PrometheusMeterRegistry(PrometheusConfig.DEFAULT));
    }

    public static AppMetrics inMemory() {
        return new AppMetrics(new SimpleMeterRegistry());
    }

    public String scrape() {
        if (registry instanceof PrometheusMeterRegistry) {
            return ((PrometheusMeterRegistry) registry).scrape();
        }
        throw new IllegalStateException("Prometheus registry is required for /metrics");
    }

    public void operation() {
        started.incrementAndGet();
    }

    public void success() {
        successes.increment();
    }

    public void error() {
        failures.increment();
        detectedErrors.increment();
    }

    public void bookingCreated() {
        bookings.increment();
    }

    public void roomOccupied() {
        occupied.increment();
    }

    public void bookingError() {
        bookingErrors.increment();
    }

    public void notificationError() {
        notificationErrors.increment();
        detectedErrors.increment();
    }

    public void recordDuration(long nanos) {
        operationDuration.record(nanos, TimeUnit.NANOSECONDS);
    }

    public long operationsCount() {
        return started.get();
    }

    public long successCount() {
        return (long) successes.count();
    }

    public long errorCount() {
        return (long) failures.count();
    }

    public long detectedErrorCount() {
        return (long) detectedErrors.count();
    }

    public long bookingsCount() {
        return (long) bookings.count();
    }

    public long occupiedCount() {
        return (long) occupied.count();
    }

    public long bookingErrorsCount() {
        return (long) bookingErrors.count();
    }

    public long notificationErrorsCount() {
        return (long) notificationErrors.count();
    }

    public long durationCount() {
        return operationDuration.count();
    }
}
