package io.github.novaes7be.leaktrace.reporter;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import java.io.PrintStream;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Reporter de terminal: uma linha por achado, em tempo real, e um resumo no {@link #close()}.
 *
 * <p>{@link #report} nunca bloqueia a thread da aplicação: o evento entra numa fila limitada e
 * uma thread daemon escreve. Se a fila estiver cheia, a linha é omitida, mas o achado conta no
 * resumo. Nenhum método lança exceção.
 */
public final class TerminalReporter implements Reporter {

    public static final String ID = "terminal";
    public static final int DEFAULT_QUEUE_CAPACITY = 1024;
    private static final long CLOSE_WAIT_MILLIS = 1000;

    private final PrintStream out;
    private final BlockingQueue<TaintEvent> queue;
    private final Map<String, LongAdder> counts = new ConcurrentHashMap<>();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Thread writer;

    /** Escreve em {@code System.err}, para não se misturar à saída da aplicação. */
    public TerminalReporter() {
        this(System.err, DEFAULT_QUEUE_CAPACITY);
    }

    public TerminalReporter(PrintStream out, int queueCapacity) {
        this.out = out;
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.writer = new Thread(this::drain, "leaktrace-reporter");
        this.writer.setDaemon(true);
        this.writer.start();
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void report(TaintEvent event) {
        try {
            if (event == null || closed.get()) {
                return;
            }
            counts.computeIfAbsent(event.dataType() + " " + event.sink().type(), key -> new LongAdder())
                .increment();
            if (!queue.offer(event)) {
                dropped.incrementAndGet();
            }
        } catch (Throwable error) {
            dropped.incrementAndGet();
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            writer.join(CLOSE_WAIT_MILLIS);
            writer.interrupt();
            dropped.addAndGet(queue.size());
            queue.clear();
            Map<String, Long> snapshot = new TreeMap<>();
            counts.forEach((key, count) -> snapshot.put(key, count.sum()));
            synchronized (out) {
                out.println(EventFormatter.summary(snapshot, dropped.get()));
                out.flush();
            }
        } catch (Throwable error) {
            Thread.currentThread().interrupt();
        }
    }

    private void drain() {
        try {
            while (!closed.get() || !queue.isEmpty()) {
                TaintEvent event = queue.poll(100, TimeUnit.MILLISECONDS);
                if (event != null) {
                    write(event);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void write(TaintEvent event) {
        try {
            synchronized (out) {
                out.println(EventFormatter.line(event));
            }
        } catch (Throwable error) {
            dropped.incrementAndGet();
        }
    }
}
