package server;

import java.util.Locale;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class Metrics {
    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final LatencyWindow requestLatency = new LatencyWindow(1000);
    private final LatencyWindow queueWait = new LatencyWindow(1000);

    public void connectionStarted(long acceptedAtNanos) {
        queueWait.record(System.nanoTime() - acceptedAtNanos);
    }

    public void requestStarted() {
        inFlight.incrementAndGet();
    }

    public void requestFinished(long startedAtNanos) {
        inFlight.decrementAndGet();
        totalRequests.incrementAndGet();
        requestLatency.record(System.nanoTime() - startedAtNanos);
    }

    public String report(ThreadPoolExecutor pool) {
        return String.format(Locale.ROOT,
                "threads_active=%d%nthreads_pool=%d%nqueue_size=%d%n"
                        + "requests_in_flight=%d%nrequests_total=%d%n"
                        + "request_latency_ms_p50=%.1f%nrequest_latency_ms_p99=%.1f%n"
                        + "queue_wait_ms_p50=%.1f%nqueue_wait_ms_p99=%.1f%n",
                pool.getActiveCount(), pool.getPoolSize(), pool.getQueue().size(),
                inFlight.get(), totalRequests.get(),
                requestLatency.percentileMillis(0.50), requestLatency.percentileMillis(0.99),
                queueWait.percentileMillis(0.50), queueWait.percentileMillis(0.99));
    }
}