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

    private LedgerTable(long observed, Map<Integer, PriceRow> rows) {
        this.observed = observed;
        this.rows = Collections.unmodifiableMap(rows);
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

    public static LedgerTable parse(String raw, String market) throws IOException {
        BufferedReader reader = new BufferedReader(new StringReader(raw));
        String first = reader.readLine();
        String[] header = first == null ? new String[0] : first.split("\\|", -1);
        if (header.length != 4 || !"AHL1".equals(header[0]) || !market.replace('.', '/').equals(header[1])) {
            throw new IllegalArgumentException("Unexpected price-table format or market");
        }
        long time = Math.multiplyExact(number(header[2]), 1000);
        long expected = number(header[3]);
        Map<Integer, PriceRow> rows = new HashMap<>();
        String line;
        while ((line = reader.readLine()) != null) {
            String[] fields = line.split(":", -1);
            if (fields.length != 9) throw new IllegalArgumentException("Incomplete price row");
            int id = Math.toIntExact(number(fields[0]));
            for (int i = 1; i < fields.length; i++) {
                if (!fields[i].isEmpty()) number(fields[i]);
            }
            Long field1 = fields[1].isEmpty() ? null : Long.valueOf(fields[1]);
            Long buyout = fields[2].isEmpty() ? null : Long.valueOf(fields[2]);
            Integer qty = fields[3].isEmpty() ? null : Integer.valueOf(fields[3]);
            Long avg7dRaw = fields[4].isEmpty() ? null : Long.valueOf(fields[4]);
            Long marketValue = (field1 != null && field1 > 0) ? field1 : null;
            Long avg7d = (avg7dRaw != null && avg7dRaw > 0) ? avg7dRaw : null;
            boolean hasActiveQty = qty == null || qty > 0;
            boolean hasBuyout = buyout != null && buyout > 0 && hasActiveQty;
            boolean hasActiveListings = qty != null && qty > 0;
            boolean hasMinBid = marketValue != null;
            Long resolvedMin = hasBuyout ? buyout : null;
            boolean bidOnly = !hasBuyout && hasActiveListings && hasMinBid;
            Long bidCopper = bidOnly ? marketValue : null;
            if (id <= 0 || rows.put(id, new PriceRow(resolvedMin, qty, bidOnly, bidCopper, marketValue, avg7d)) != null) {
                throw new IllegalArgumentException("Duplicate or invalid item");
            }
        }
        if (expected != rows.size() || (time == 0 && !rows.isEmpty())) {
            throw new IllegalArgumentException("Incomplete price table");
        }
        return new LedgerTable(time, rows);
    }
}
