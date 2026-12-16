package com.example.data.local

import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.HistoricalPricePoint
import com.example.domain.PriceMeasure
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class MarketPriceObservationInput(
    val itemId: Int,
    val observedAtEpochMs: Long,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

interface MarketHistoryStore {
    suspend fun recordSnapshotAndPrune(
        marketKey: String,
        marketLabel: String,
        snapshotKey: String,
        observations: List<MarketPriceObservationInput>,
        retentionNowMs: Long,
        priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
    )

    suspend fun loadItemHistory(
        marketKey: String,
        itemId: Int,
        priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
    ): ItemPriceHistoryRecord?

    suspend fun loadRecentLatestQuotes(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
    ): Map<Int, MarketLatestQuoteRecord> = emptyMap()

    suspend fun loadMarketHistories(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
    ): Map<Int, ItemPriceHistoryRecord> = emptyMap()

    companion object {
        val RETENTION_WINDOW_MS: Long = TimeUnit.DAYS.toMillis(35)
    }
}

class RoomMarketHistoryStore(
    private val dao: MaruLocalDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : MarketHistoryStore {

    override suspend fun recordSnapshotAndPrune(
        marketKey: String,
        marketLabel: String,
        snapshotKey: String,
        observations: List<MarketPriceObservationInput>,
        retentionNowMs: Long,
        priceMeasure: PriceMeasure
    ) {
        withContext(ioDispatcher) {
            val valid = observations.filter {
                it.itemId > 0 && it.observedAtEpochMs > 0L && it.unitPriceCopper > 0L
            }
            val cutoffMs = retentionNowMs - MarketHistoryStore.RETENTION_WINDOW_MS
            val obsEntities = valid.map { input ->
                MarketPriceObservationEntity(
                    marketKey = marketKey,
                    itemId = input.itemId,
                    priceMeasure = priceMeasure.id,
                    observedAtEpochMs = input.observedAtEpochMs,
                    snapshotKey = snapshotKey,
                    unitPriceCopper = input.unitPriceCopper,
                    listedQuantity = input.listedQuantity
                )
            }
            val latestEntities = valid.map { input ->
                MarketLatestQuoteEntity(
                    marketKey = marketKey,
                    itemId = input.itemId,
                    priceMeasure = priceMeasure.id,
                    marketLabel = marketLabel,
                    observedAtEpochMs = input.observedAtEpochMs,
                    snapshotKey = snapshotKey,
                    unitPriceCopper = input.unitPriceCopper,
                    listedQuantity = input.listedQuantity
                )
            }
            dao.recordMarketSnapshotTransaction(
                observations = obsEntities,
                latestQuotes = latestEntities,
                pruneBeforeEpochMs = cutoffMs
            )
        }
    }

    override suspend fun loadItemHistory(
        marketKey: String,
        itemId: Int,
        priceMeasure: PriceMeasure
    ): ItemPriceHistoryRecord? = withContext(ioDispatcher) {
        val latest = dao.getLatestMarketQuote(marketKey, itemId, priceMeasure.id)
        val rows = dao.getMarketObservationsForItem(marketKey, itemId, priceMeasure.id)
        if (latest == null && rows.isEmpty()) return@withContext null
        ItemPriceHistoryRecord(
            marketKey = marketKey,
            marketLabel = latest?.marketLabel ?: marketKey,
            itemId = itemId,
            priceMeasure = priceMeasure,
            latestQuote = latest?.toDomain(),
            observations = rows.map {
                HistoricalPricePoint(
                    observedAtEpochMs = it.observedAtEpochMs,
                    snapshotKey = it.snapshotKey,
                    unitPriceCopper = it.unitPriceCopper,
                    listedQuantity = it.listedQuantity
                )
            }
        )
    }

    override suspend fun loadRecentLatestQuotes(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure
    ): Map<Int, MarketLatestQuoteRecord> = withContext(ioDispatcher) {
        dao.getRecentLatestMarketQuotes(marketKey, priceMeasure.id, minObservedAtEpochMs)
            .associate { it.itemId to it.toDomain() }
    }

    override suspend fun loadMarketHistories(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure
    ): Map<Int, ItemPriceHistoryRecord> = withContext(ioDispatcher) {
        val rows = dao.getRecentMarketObservations(marketKey, priceMeasure.id, minObservedAtEpochMs)
        if (rows.isEmpty()) return@withContext emptyMap()
        val latestByItem = dao.getRecentLatestMarketQuotes(marketKey, priceMeasure.id, minObservedAtEpochMs)
            .associate { it.itemId to it.toDomain() }
        rows.groupBy { it.itemId }.mapValues { (itemId, itemRows) ->
            val latest = latestByItem[itemId]
            ItemPriceHistoryRecord(
                marketKey = marketKey,
                marketLabel = latest?.marketLabel ?: marketKey,
                itemId = itemId,
                priceMeasure = priceMeasure,
                latestQuote = latest,
                observations = itemRows.map {
                    HistoricalPricePoint(
                        observedAtEpochMs = it.observedAtEpochMs,
                        snapshotKey = it.snapshotKey,
                        unitPriceCopper = it.unitPriceCopper,
                        listedQuantity = it.listedQuantity
                    )
                }
            )
        }
    }
}

class InMemoryMarketHistoryStore : MarketHistoryStore {
    private val lock = Any()
    private val latestByKey = ConcurrentHashMap<Triple<String, Int, String>, MarketLatestQuoteRecord>()
    private val pointsByKey = ConcurrentHashMap<Triple<String, Int, String>, MutableList<HistoricalPricePoint>>()

    override suspend fun recordSnapshotAndPrune(
        marketKey: String,
        marketLabel: String,
        snapshotKey: String,
        observations: List<MarketPriceObservationInput>,
        retentionNowMs: Long,
        priceMeasure: PriceMeasure
    ) {
        synchronized(lock) {
            val valid = observations.filter {
                it.itemId > 0 && it.observedAtEpochMs > 0L && it.unitPriceCopper > 0L
            }
            valid.forEach { input ->
                val compositeKey = Triple(marketKey, input.itemId, priceMeasure.id)
                val currentLatest = latestByKey[compositeKey]
                if (currentLatest == null || input.observedAtEpochMs >= currentLatest.observedAtEpochMs) {
                    latestByKey[compositeKey] = MarketLatestQuoteRecord(
                        marketKey = marketKey,
                        marketLabel = marketLabel,
                        itemId = input.itemId,
                        priceMeasure = priceMeasure,
                        observedAtEpochMs = input.observedAtEpochMs,
                        snapshotKey = snapshotKey,
                        unitPriceCopper = input.unitPriceCopper,
                        listedQuantity = input.listedQuantity
                    )
                }
                val list = pointsByKey.getOrPut(compositeKey) { mutableListOf() }
                val duplicate = list.any {
                    it.observedAtEpochMs == input.observedAtEpochMs && it.snapshotKey == snapshotKey
                }
                if (!duplicate) {
                    list.add(
                        HistoricalPricePoint(
                            observedAtEpochMs = input.observedAtEpochMs,
                            snapshotKey = snapshotKey,
                            unitPriceCopper = input.unitPriceCopper,
                            listedQuantity = input.listedQuantity
                        )
                    )
                    list.sortBy { it.observedAtEpochMs }
                }
            }
            val cutoffMs = retentionNowMs - MarketHistoryStore.RETENTION_WINDOW_MS
            pointsByKey.values.forEach { list ->
                list.removeAll { it.observedAtEpochMs < cutoffMs }
            }
        }
    }

    override suspend fun loadItemHistory(
        marketKey: String,
        itemId: Int,
        priceMeasure: PriceMeasure
    ): ItemPriceHistoryRecord? = synchronized(lock) {
        val compositeKey = Triple(marketKey, itemId, priceMeasure.id)
        val latest = latestByKey[compositeKey]
        val rows = pointsByKey[compositeKey]?.toList().orEmpty()
        if (latest == null && rows.isEmpty()) return null
        ItemPriceHistoryRecord(
            marketKey = marketKey,
            marketLabel = latest?.marketLabel ?: marketKey,
            itemId = itemId,
            priceMeasure = priceMeasure,
            latestQuote = latest,
            observations = rows
        )
    }

    override suspend fun loadRecentLatestQuotes(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure
    ): Map<Int, MarketLatestQuoteRecord> = synchronized(lock) {
        latestByKey.values
            .filter {
                it.marketKey == marketKey &&
                    it.priceMeasure == priceMeasure &&
                    it.observedAtEpochMs >= minObservedAtEpochMs &&
                    it.unitPriceCopper > 0L
            }
            .associateBy { it.itemId }
    }

    override suspend fun loadMarketHistories(
        marketKey: String,
        minObservedAtEpochMs: Long,
        priceMeasure: PriceMeasure
    ): Map<Int, ItemPriceHistoryRecord> = synchronized(lock) {
        val result = LinkedHashMap<Int, ItemPriceHistoryRecord>()
        pointsByKey.forEach { (compositeKey, points) ->
            val (keyMarket, itemId, measureId) = compositeKey
            if (keyMarket != marketKey || measureId != priceMeasure.id) return@forEach
            val filtered = points.filter { it.observedAtEpochMs >= minObservedAtEpochMs && it.unitPriceCopper > 0L }
            if (filtered.isEmpty()) return@forEach
            val latest = latestByKey[compositeKey]
            result[itemId] = ItemPriceHistoryRecord(
                marketKey = marketKey,
                marketLabel = latest?.marketLabel ?: marketKey,
                itemId = itemId,
                priceMeasure = priceMeasure,
                latestQuote = latest,
                observations = filtered
            )
        }
        result
    }
}
