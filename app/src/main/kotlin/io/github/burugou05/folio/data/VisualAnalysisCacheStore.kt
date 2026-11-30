package io.github.burugou05.folio.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.burugou05.folio.model.FolioDateUtils
import io.github.burugou05.folio.model.FolioJson
import io.github.burugou05.folio.model.LocalVisualAnalysis
import kotlinx.serialization.encodeToString
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * WAL-mode SQLite store for local visual analysis caches (never synced to Google Drive).
 */
class VisualAnalysisCacheStore(
    context: Context,
    dbFile: File
) : SQLiteOpenHelper(context, dbFile.absolutePath, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_VERSION = 1
        private const val TABLE_NAME = "visual_analysis"

        private const val COL_ARTWORK_ID = "artwork_id"
        private const val COL_LABELS_JSON = "labels_json"
        private const val COL_COLOR_TAGS_JSON = "color_tags_json"
        private const val COL_AVG_BRIGHTNESS = "avg_brightness"
        private const val COL_AVG_SATURATION = "avg_saturation"
        private const val COL_FEATURE_VECTOR = "feature_vector"
        private const val COL_ANALYZED_AT = "analyzed_at"

        fun encodeFeatureVector(vector: List<Float>): ByteArray? {
            if (vector.isEmpty()) return null
            val buffer = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in vector) {
                buffer.putFloat(v)
            }
            return buffer.array()
        }

        fun decodeFeatureVector(bytes: ByteArray?): List<Float> {
            if (bytes == null || bytes.size < 4 || bytes.size % 4 != 0) return emptyList()
            val count = bytes.size / 4
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val result = ArrayList<Float>(count)
            for (i in 0 until count) {
                result.add(buffer.float)
            }
            return result
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.execSQL("PRAGMA synchronous=NORMAL;")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_NAME (
                $COL_ARTWORK_ID TEXT PRIMARY KEY,
                $COL_LABELS_JSON TEXT NOT NULL,
                $COL_COLOR_TAGS_JSON TEXT NOT NULL,
                $COL_AVG_BRIGHTNESS REAL NOT NULL,
                $COL_AVG_SATURATION REAL NOT NULL,
                $COL_FEATURE_VECTOR BLOB,
                $COL_ANALYZED_AT TEXT NOT NULL
            );
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun loadAll(): Map<String, LocalVisualAnalysis> {
        val db = readableDatabase
        val result = LinkedHashMap<String, LocalVisualAnalysis>()
        db.rawQuery(
            """
            SELECT $COL_ARTWORK_ID, $COL_LABELS_JSON, $COL_COLOR_TAGS_JSON,
                   $COL_AVG_BRIGHTNESS, $COL_AVG_SATURATION, $COL_FEATURE_VECTOR, $COL_ANALYZED_AT
            FROM $TABLE_NAME
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)?.uppercase() ?: continue
                val labelsJson = cursor.getString(1) ?: "[]"
                val colorsJson = cursor.getString(2) ?: "[]"
                val labels = runCatching { FolioJson.codec.decodeFromString<List<String>>(labelsJson) }.getOrDefault(emptyList())
                val colorTags = runCatching { FolioJson.codec.decodeFromString<List<String>>(colorsJson) }.getOrDefault(emptyList())
                val brightness = cursor.getDouble(3)
                val saturation = cursor.getDouble(4)
                val blob = if (cursor.isNull(5)) null else cursor.getBlob(5)
                val featureVector = decodeFeatureVector(blob)
                val analyzedAt = cursor.getString(6) ?: FolioDateUtils.nowIso()

                result[id] = LocalVisualAnalysis(
                    labels = labels,
                    colorTags = colorTags,
                    averageBrightness = brightness,
                    averageSaturation = saturation,
                    featureVector = featureVector,
                    analyzedAt = analyzedAt
                )
            }
        }
        return result
    }

    @Synchronized
    fun upsert(artworkId: String, analysis: LocalVisualAnalysis) {
        val db = writableDatabase
        db.insertWithOnConflict(
            TABLE_NAME,
            null,
            toContentValues(artworkId.uppercase(), analysis),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    @Synchronized
    fun upsertAll(entries: Map<String, LocalVisualAnalysis>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((id, analysis) in entries) {
                db.insertWithOnConflict(
                    TABLE_NAME,
                    null,
                    toContentValues(id.uppercase(), analysis),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun remove(artworkId: String) {
        writableDatabase.delete(TABLE_NAME, "$COL_ARTWORK_ID = ?", arrayOf(artworkId.uppercase()))
    }

    @Synchronized
    fun pruneMissing(validArtworkIds: Set<String>) {
        val normalized = validArtworkIds.map { it.uppercase() }.toSet()
        val db = writableDatabase
        val toDelete = mutableListOf<String>()
        db.rawQuery("SELECT $COL_ARTWORK_ID FROM $TABLE_NAME", null).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                if (id !in normalized) {
                    toDelete += id
                }
            }
        }
        if (toDelete.isEmpty()) return
        db.beginTransaction()
        try {
            for (id in toDelete) {
                db.delete(TABLE_NAME, "$COL_ARTWORK_ID = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun toContentValues(artworkId: String, analysis: LocalVisualAnalysis): ContentValues =
        ContentValues().apply {
            put(COL_ARTWORK_ID, artworkId)
            put(COL_LABELS_JSON, FolioJson.codec.encodeToString(analysis.labels))
            put(COL_COLOR_TAGS_JSON, FolioJson.codec.encodeToString(analysis.colorTags))
            put(COL_AVG_BRIGHTNESS, analysis.averageBrightness)
            put(COL_AVG_SATURATION, analysis.averageSaturation)
            val blob = encodeFeatureVector(analysis.featureVector)
            if (blob != null) {
                put(COL_FEATURE_VECTOR, blob)
            } else {
                putNull(COL_FEATURE_VECTOR)
            }
            put(COL_ANALYZED_AT, analysis.analyzedAt)
        }
}
