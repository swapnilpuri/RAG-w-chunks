package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.StreamingChunkingService;
import tools.jackson.databind.json.JsonMapper;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Child-JVM entry point of {@link HeapBoundedIngestionTest}: ingests one file through the real pipeline
 * (processor, canonical text, chunker) with a fake embedder and a store that keeps no chunk rows, and prints
 * the peak heap. Mode {@code materialize} instead loads the whole file into one string (the negative control).
 */
public final class HeapProbe {

    private HeapProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[1]);
        if ("materialize".equals(args[0])) {
            String all = Files.readString(file);
            System.out.println("MATERIALIZED chars=" + all.length());
            return;
        }
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            pool.resetPeakUsage();
        }
        AtomicLong sampledPeak = new AtomicLong();
        Thread sampler = new Thread(() -> {
            Runtime rt = Runtime.getRuntime();
            while (!Thread.currentThread().isInterrupted()) {
                sampledPeak.accumulateAndGet(rt.totalMemory() - rt.freeMemory(), Math::max);
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        sampler.setDaemon(true);
        sampler.start();

        InMemoryIngestionStore store = new InMemoryIngestionStore();
        store.discardChunkRows = true;
        float[] unit = new float[3072];
        unit[0] = 1f;
        AtomicLong calls = new AtomicLong();
        IngestionPipeline pipeline = new IngestionPipeline(store, new StreamingDocumentProcessor(),
                new StreamingChunkingService(), text -> {
                    calls.incrementAndGet();
                    return unit;
                }, new JsonMapper(), 10);
        long started = System.nanoTime();
        IngestionResult result = pipeline.ingest(file.toFile(), file.getFileName().toString(), "txt", "heap-probe");
        long millis = (System.nanoTime() - started) / 1_000_000;
        sampler.interrupt();

        long poolPeaks = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP) {
                poolPeaks += pool.getPeakUsage().getUsed();
            }
        }
        System.out.println("RESULT status=" + result.status() + " chunks=" + result.chunkCount()
                + " storedChunks=" + store.insertedChunks + " embedCalls=" + calls.get()
                + " fileBytes=" + Files.size(file) + " maxHeapBytes=" + Runtime.getRuntime().maxMemory()
                + " sampledPeakHeapBytes=" + sampledPeak.get() + " heapPoolPeakSumBytes=" + poolPeaks
                + " millis=" + millis);
    }
}
