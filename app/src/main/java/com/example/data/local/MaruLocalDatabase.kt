package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.PriceMeasure
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "local_preferences")
data class LocalPreferencesEntity(
    @PrimaryKey val id: String = SINGLETON_ID,
    val defaultRegion: String = "EU",
    val defaultRuleset: String = "Normal",
    val defaultFaction: String = "HORDE",
    val activeCharacterId: String? = null,
    val updatedAtEpochMs: Long = 0L
) {
    companion object {
        const val SINGLETON_ID = "local_default"
    }
}

@Entity(tableName = "local_characters")
data class LocalCharacterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val region: String,
    val ruleset: String,
    val faction: String,
    val wowClass: String,
    val spec: String,
    val level: Int,
    val averageItemLevel: Int,
    val sourceType: String,
    val renderUrl: String?,
    val talentsSummary: String?,
    val equippedSlotsJson: String,
    val baseStatsJson: String,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "local_sim_profiles")
data class LocalSimProfileEntity(
    @PrimaryKey val id: String,
    val characterId: String,
    val label: String,
    val fightStyle: String,
    val fightDurationSec: Int,
    val buffFlagsJson: String,
    val lastSimulatedDps: Double,
    val overrideSlot: String?,
    val overrideItemId: Long?,
    val updatedAtEpochMs: Long
)

// Retained in v2 @Database schema to preserve schema identity hash without an unnecessary version bump.
@Entity(tableName = "local_watchlist")
data class LocalWatchlistEntity(
    @PrimaryKey val id: String,
    val itemId: Long,
    val itemName: String,
    val region: String,
    val ruleset: String,
    val category: String,
    val targetPriceCopper: Long,
    val lastSeenPriceCopper: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "market_price_observations",
    indices = [
        Index(
            name = "index_market_price_observations_unique",
            value = ["marketKey", "itemId", "priceMeasure", "observedAtEpochMs", "snapshotKey"],
            unique = true
        ),
        Index(
            name = "index_market_price_observations_observedAtEpochMs",
            value = ["observedAtEpochMs"]
        ),
        Index(
            name = "index_market_price_observations_lookup",
            value = ["marketKey", "itemId", "priceMeasure", "observedAtEpochMs"]
        )
    ]
)
data class MarketPriceObservationEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val marketKey: String,
    val itemId: Int,
    val priceMeasure: String,
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

@Entity(
    tableName = "market_latest_quotes",
    primaryKeys = ["marketKey", "itemId", "priceMeasure"]
)
data class MarketLatestQuoteEntity(
    val marketKey: String,
    val itemId: Int,
    val priceMeasure: String,
    val marketLabel: String,
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
) {
    fun toDomain(): MarketLatestQuoteRecord = MarketLatestQuoteRecord(
        marketKey = marketKey,
        marketLabel = marketLabel,
        itemId = itemId,
        priceMeasure = PriceMeasure.entries.firstOrNull { it.id == priceMeasure } ?: PriceMeasure.LOWEST_UNIT_BUYOUT,
        observedAtEpochMs = observedAtEpochMs,
        snapshotKey = snapshotKey,
        unitPriceCopper = unitPriceCopper,
        listedQuantity = listedQuantity
    )
}

@Dao
interface MaruLocalDao {
    @Query("SELECT * FROM local_preferences WHERE id = :id LIMIT 1")
    fun observePreferences(id: String = LocalPreferencesEntity.SINGLETON_ID): Flow<LocalPreferencesEntity?>

    @Query("SELECT * FROM local_preferences WHERE id = :id LIMIT 1")
    suspend fun getPreferences(id: String = LocalPreferencesEntity.SINGLETON_ID): LocalPreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreferences(entity: LocalPreferencesEntity)

    @Query("SELECT * FROM local_characters ORDER BY updatedAtEpochMs DESC, name ASC")
    fun observeCharacters(): Flow<List<LocalCharacterEntity>>

    @Query("SELECT * FROM local_characters ORDER BY updatedAtEpochMs DESC, name ASC")
    suspend fun getAllCharacters(): List<LocalCharacterEntity>

    @Query("SELECT * FROM local_characters WHERE id = :id LIMIT 1")
    suspend fun getCharacterById(id: String): LocalCharacterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacter(entity: LocalCharacterEntity)

    @Query("DELETE FROM local_characters WHERE id = :id")
    suspend fun deleteCharacter(id: String)

    @Query("SELECT * FROM local_sim_profiles ORDER BY updatedAtEpochMs DESC")
    fun observeSimProfiles(): Flow<List<LocalSimProfileEntity>>

    @Query("SELECT * FROM local_sim_profiles ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllSimProfiles(): List<LocalSimProfileEntity>

    @Query("SELECT * FROM local_sim_profiles WHERE id = :id LIMIT 1")
    suspend fun getSimProfileById(id: String): LocalSimProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSimProfile(entity: LocalSimProfileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMarketObservations(entities: List<MarketPriceObservationEntity>)

    @Query(
        "SELECT * FROM market_latest_quotes " +
            "WHERE marketKey = :marketKey AND itemId = :itemId AND priceMeasure = :priceMeasure LIMIT 1"
    )
    suspend fun getLatestMarketQuote(
        marketKey: String,
        itemId: Int,
        priceMeasure: String
    ): MarketLatestQuoteEntity?

    @Query(
        "SELECT * FROM market_latest_quotes " +
            "WHERE marketKey = :marketKey AND priceMeasure = :priceMeasure AND observedAtEpochMs >= :minObservedAtEpochMs"
    )
    suspend fun getRecentLatestMarketQuotes(
        marketKey: String,
        priceMeasure: String,
        minObservedAtEpochMs: Long
    ): List<MarketLatestQuoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLatestMarketQuote(entity: MarketLatestQuoteEntity)

    @Query(
        "SELECT * FROM market_price_observations " +
            "WHERE marketKey = :marketKey AND itemId = :itemId AND priceMeasure = :priceMeasure " +
            "ORDER BY observedAtEpochMs ASC, rowId ASC"
    )
    suspend fun getMarketObservationsForItem(
        marketKey: String,
        itemId: Int,
        priceMeasure: String
    ): List<MarketPriceObservationEntity>

    @Query(
        "SELECT * FROM market_price_observations " +
            "WHERE marketKey = :marketKey AND priceMeasure = :priceMeasure AND observedAtEpochMs >= :minObservedAtEpochMs " +
            "ORDER BY itemId ASC, observedAtEpochMs ASC, rowId ASC"
    )
    suspend fun getRecentMarketObservations(
        marketKey: String,
        priceMeasure: String,
        minObservedAtEpochMs: Long
    ): List<MarketPriceObservationEntity>

    @Query("DELETE FROM market_price_observations WHERE observedAtEpochMs < :cutoffMs")
    suspend fun pruneMarketObservationsBefore(cutoffMs: Long): Int

    @Query("SELECT COUNT(*) FROM market_price_observations")
    suspend fun countAllMarketObservations(): Int

    @Query("SELECT COUNT(*) FROM market_latest_quotes")
    suspend fun countAllLatestQuotes(): Int

    @Query(
        "SELECT * FROM market_price_observations " +
            "WHERE rowId > :afterRowId ORDER BY rowId ASC LIMIT :limit"
    )
    suspend fun getMarketObservationsPage(afterRowId: Long, limit: Int): List<MarketPriceObservationEntity>

    @Query("SELECT * FROM market_latest_quotes ORDER BY marketKey ASC, priceMeasure ASC, itemId ASC")
    suspend fun getAllLatestMarketQuotes(): List<MarketLatestQuoteEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMarketObservationsReturningIds(entities: List<MarketPriceObservationEntity>): List<Long>

    @Transaction
    suspend fun mergeTransferredMarketHistoryTransaction(
        observations: List<MarketPriceObservationEntity>,
        latestQuotes: List<MarketLatestQuoteEntity>
    ): Pair<Int, Int> {
        var addedObs = 0
        observations.chunked(500).forEach { chunk ->
            val rowIds = insertMarketObservationsReturningIds(chunk)
            addedObs += rowIds.count { it != -1L }
        }
        var upsertedLatest = 0
        latestQuotes.forEach { incoming ->
            val existing = getLatestMarketQuote(
                marketKey = incoming.marketKey,
                itemId = incoming.itemId,
                priceMeasure = incoming.priceMeasure
            )
            // Only replace an existing latest quote when the incoming quote is strictly newer so
            // repeated imports of the same backup produce 0 changes and newer local quotes survive.
            if (existing == null || incoming.observedAtEpochMs > existing.observedAtEpochMs) {
                upsertLatestMarketQuote(incoming)
                upsertedLatest += 1
            }
        }
        return addedObs to upsertedLatest
    }

    @Transaction
    suspend fun recordMarketSnapshotTransaction(
        observations: List<MarketPriceObservationEntity>,
        latestQuotes: List<MarketLatestQuoteEntity>,
        pruneBeforeEpochMs: Long
    ) {
        if (observations.isNotEmpty()) {
            insertMarketObservations(observations)
        }
        latestQuotes.forEach { incoming ->
            val existing = getLatestMarketQuote(
                marketKey = incoming.marketKey,
                itemId = incoming.itemId,
                priceMeasure = incoming.priceMeasure
            )
            if (existing == null || incoming.observedAtEpochMs >= existing.observedAtEpochMs) {
                upsertLatestMarketQuote(incoming)
            }
        }
        pruneMarketObservationsBefore(pruneBeforeEpochMs)
    }
}

@Database(
    entities = [
        LocalPreferencesEntity::class,
        LocalCharacterEntity::class,
        LocalSimProfileEntity::class,
        LocalWatchlistEntity::class,
        MarketPriceObservationEntity::class,
        MarketLatestQuoteEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MaruLocalDatabase : RoomDatabase() {
    abstract fun maruLocalDao(): MaruLocalDao

    companion object {
        const val DATABASE_NAME = "maru_local_workspace.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `market_price_observations` (
                        `rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `marketKey` TEXT NOT NULL,
                        `itemId` INTEGER NOT NULL,
                        `priceMeasure` TEXT NOT NULL,
                        `observedAtEpochMs` INTEGER NOT NULL,
                        `snapshotKey` TEXT NOT NULL,
                        `unitPriceCopper` INTEGER NOT NULL,
                        `listedQuantity` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_market_price_observations_unique`
                    ON `market_price_observations` (`marketKey`, `itemId`, `priceMeasure`, `observedAtEpochMs`, `snapshotKey`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_market_price_observations_observedAtEpochMs`
                    ON `market_price_observations` (`observedAtEpochMs`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_market_price_observations_lookup`
                    ON `market_price_observations` (`marketKey`, `itemId`, `priceMeasure`, `observedAtEpochMs`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `market_latest_quotes` (
                        `marketKey` TEXT NOT NULL,
                        `itemId` INTEGER NOT NULL,
                        `priceMeasure` TEXT NOT NULL,
                        `marketLabel` TEXT NOT NULL,
                        `observedAtEpochMs` INTEGER NOT NULL,
                        `snapshotKey` TEXT NOT NULL,
                        `unitPriceCopper` INTEGER NOT NULL,
                        `listedQuantity` INTEGER,
                        PRIMARY KEY(`marketKey`, `itemId`, `priceMeasure`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: MaruLocalDatabase? = null

        fun getInstance(context: Context): MaruLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MaruLocalDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
