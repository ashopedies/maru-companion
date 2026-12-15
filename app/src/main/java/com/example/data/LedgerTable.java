package com.example.data;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** AHledger AHL1: integer copper per unit; empty fields mean unknown. */
public final class LedgerTable {
    public final long observed;
    public final Map<Integer, PriceRow> rows;
    public final int skippedRows;
    public final long expectedRows;

    public static final class PriceRow {
        public final Long minimum;
        public final Integer quantity;
        public final boolean isBidOnly;
        public final Long bidCopper;
        public final Long marketValue;
        public final Long avg7d;

        private PriceRow(
            Long minimum,
            Integer quantity,
            boolean isBidOnly,
            Long bidCopper,
            Long marketValue,
            Long avg7d
        ) {
            this.minimum = minimum;
            this.quantity = quantity;
            this.isBidOnly = isBidOnly;
            this.bidCopper = bidCopper;
            this.marketValue = marketValue;
            this.avg7d = avg7d;
        }

        /**
         * Returns AHledger's server-side rolling reference price (marketValue or 7d average)
         * when an item has 0 active buyouts in the current snapshot.
         */
        public Long rollingReference() {
            if (marketValue != null && marketValue > 0) return marketValue;
            if (avg7d != null && avg7d > 0) return avg7d;
            return null;
        }
    }

    private LedgerTable(long observed, Map<Integer, PriceRow> rows, int skippedRows, long expectedRows) {
        this.observed = observed;
        this.rows = Collections.unmodifiableMap(rows);
        this.skippedRows = skippedRows;
        this.expectedRows = expectedRows;
    }

    private static long number(String value) {
        if (value.isEmpty()) throw new IllegalArgumentException("Missing numeric field");
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                throw new IllegalArgumentException("Unexpected non-integer price field");
            }
        }
        return Long.parseLong(value);
    }

    private static Long optionalNumber(String[] fields, int index) {
        if (index >= fields.length) return null;
        String value = fields[index].trim();
        if (value.isEmpty()) return null;
        return number(value);
    }

    public static LedgerTable parse(String raw, String market) throws IOException {
        if (raw == null) {
            throw new IllegalArgumentException("Unexpected price-table format or market");
        }
        BufferedReader reader = new BufferedReader(new StringReader(raw));
        String first = null;
        String candidate;
        while ((candidate = reader.readLine()) != null) {
            String trimmed = candidate.trim();
            if (!trimmed.isEmpty()) {
                first = trimmed;
                break;
            }
        }
        if (first != null && first.startsWith("\uFEFF")) {
            first = first.substring(1).trim();
        }
        String[] header = first == null ? new String[0] : first.split("\\|", -1);
        if (header.length < 4 || !"AHL1".equals(header[0].trim()) || !market.replace('.', '/').equals(header[1].trim())) {
            throw new IllegalArgumentException("Unexpected price-table format or market");
        }
        long time = Math.multiplyExact(number(header[2].trim()), 1000);
        long expected = number(header[3].trim());
        Map<Integer, PriceRow> rows = new HashMap<>();
        int skipped = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] fields = trimmed.split(":", -1);
            // Require at least the 4 core AHL1 columns: itemId:marketValue:buyout:qty.
            // Column 4 (avg7d) and trailing columns (5+, including the 9-col and 11-col AHL1 variants) are optional.
            if (fields.length < 4) {
                skipped++;
                continue;
            }
            try {
                int id = Math.toIntExact(number(fields[0].trim()));
                if (id <= 0 || rows.containsKey(id)) {
                    skipped++;
                    continue;
                }
                Long field1 = optionalNumber(fields, 1);
                Long buyout = optionalNumber(fields, 2);
                Long qtyLong = optionalNumber(fields, 3);
                Integer qty = qtyLong == null ? null : Math.toIntExact(qtyLong);
                Long avg7dRaw = optionalNumber(fields, 4);
                Long marketValue = (field1 != null && field1 > 0) ? field1 : null;
                Long avg7d = (avg7dRaw != null && avg7dRaw > 0) ? avg7dRaw : null;
                boolean hasActiveQty = qty == null || qty > 0;
                boolean hasBuyout = buyout != null && buyout > 0 && hasActiveQty;
                boolean hasActiveListings = qty != null && qty > 0;
                boolean hasMinBid = marketValue != null;
                Long resolvedMin = hasBuyout ? buyout : null;
                boolean bidOnly = !hasBuyout && hasActiveListings && hasMinBid;
                Long bidCopper = bidOnly ? marketValue : null;
                rows.put(id, new PriceRow(resolvedMin, qty, bidOnly, bidCopper, marketValue, avg7d));
            } catch (IllegalArgumentException | ArithmeticException ignored) {
                skipped++;
            }
        }
        if (time == 0 && !rows.isEmpty()) {
            throw new IllegalArgumentException("Incomplete price table");
        }
        if (rows.isEmpty()) {
            if (skipped > 0) {
                throw new IllegalArgumentException("Incomplete price row");
            }
            if (expected > 0) {
                throw new IllegalArgumentException("Incomplete price table");
            }
        }
        return new LedgerTable(time, rows, skipped, expected);
    }
}
