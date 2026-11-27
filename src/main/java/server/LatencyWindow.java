package server;

import java.util.Arrays;

public class LatencyWindow {
    private final long[] samples;
    private int next;
    private int count;

    public LatencyWindow(int capacity) {
        samples = new long[capacity];
    }

    public synchronized void record(long nanos) {
        samples[next] = nanos;
        next = (next + 1) % samples.length;
        count = Math.min(count + 1, samples.length);
    }

    public synchronized double percentileMillis(double fraction) {
        if (count == 0) return 0;
        long[] sorted = Arrays.copyOf(samples, count);
        Arrays.sort(sorted);
        int index = Math.min(count - 1, (int) (fraction * count));
        return sorted[index] / 1_000_000.0;
    }
}