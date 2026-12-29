package com.example.data;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Durable per-market scans. Readers see either the previous complete scan or its replacement. */
public final class LedgerScanStore {
    private final File directory;

    public LedgerScanStore(File filesDir) {
        directory = new File(filesDir, "auction-scans");
    }

    private File file(String market) throws IOException {
        if (!market.matches("forever\\.[a-z]+\\.[a-z]+\\.[a-z]+")) throw new IOException("Invalid market identifier");
        return new File(directory, market + ".ahl");
    }

    public boolean hasSavedScan(String market) {
        try {
            File target = file(market);
            return target.isFile() && target.length() > 0L;
        } catch (IOException ignored) {
            return false;
        }
    }

    public long savedScanModifiedMs(String market) {
        try {
            return file(market).lastModified();
        } catch (IOException ignored) {
            return 0L;
        }
    }

    public LedgerTable read(String market) throws IOException {
        File target = file(market);
        if (!target.isFile()) return null;
        StringBuilder text = new StringBuilder();
        try (Reader reader = new InputStreamReader(new FileInputStream(target), StandardCharsets.UTF_8)) {
            char[] buffer = new char[8192];
            int count;
            while ((count = reader.read(buffer)) != -1) text.append(buffer, 0, count);
        }
        return LedgerTable.parse(text.toString(), market);
    }

    public LedgerTable save(String market, String text, long now) throws IOException {
        LedgerTable parsed = LedgerTable.parse(text, market);
        if (parsed.observed > now + 300000) throw new IOException("Future scan timestamp");
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("Cannot create scan directory");
        File target = file(market);
        LedgerTable previous = null;
        try {
            previous = read(market);
        } catch (IllegalArgumentException ignored) {
            previous = null;
        }
        if (previous != null && parsed.observed < previous.observed) throw new IOException("Older scan received");
        File staging = File.createTempFile("scan-", ".tmp", directory);
        try {
            try (FileOutputStream stream = new FileOutputStream(staging)) {
                stream.write(text.getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }
            if (!staging.renameTo(target)) throw new IOException("Could not replace saved scan");
            return parsed;
        } finally {
            if (staging.exists()) staging.delete();
        }
    }
}
