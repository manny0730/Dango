package com.manny0730.dango.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies that [DangoDatabase.MIGRATION_1_2] creates tables and indices matching Room's exported
 * `2.json` schema byte-for-byte (normalized SQL whitespace), preserves every v1 column from
 * `1.json`, backfills `'ANIME'` for `mediaTypeKind`, and introduces no mismatched SQL `DEFAULT`
 * clauses.
 */
class DangoDatabaseMigrationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun migration1To2_matchesRoomExportedSchema2ByteForByte() {
        val schemaDir = resolveSchemaDirectory()
        val v1Json = json.parseToJsonElement(File(schemaDir, "1.json").readText()).jsonObject
        val v2Json = json.parseToJsonElement(File(schemaDir, "2.json").readText()).jsonObject

        val executedSql = mutableListOf<String>()
        val recordingDb = createRecordingDatabase(executedSql)
        DangoDatabase.MIGRATION_1_2.migrate(recordingDb)

        val v2Entities = v2Json["database"]!!.jsonObject["entities"]!!.jsonArray
        assertEquals(3, v2Entities.size)

        val v1EntitiesByName = v1Json["database"]!!.jsonObject["entities"]!!.jsonArray
            .associateBy { it.jsonObject["tableName"]!!.jsonPrimitive.content }

        for (entityElement in v2Entities) {
            val entityObj = entityElement.jsonObject
            val tableName = entityObj["tableName"]!!.jsonPrimitive.content
            val expectedCreateSql = entityObj["createSql"]!!.jsonPrimitive.content
                .replace("\${TABLE_NAME}", tableName)
                .normalizeSql()

            // Verify table rebuild: CREATE TABLE <name>_new -> INSERT -> DROP -> ALTER RENAME -> CREATE INDEX.
            val createNewIdx = executedSql.indexOfFirst { sql ->
                sql.normalizeSql().startsWith("CREATE TABLE IF NOT EXISTS `${tableName}_new`")
            }
            assertTrue("Missing CREATE TABLE for ${tableName}_new", createNewIdx >= 0)

            val actualCreateSqlAsFinalName = executedSql[createNewIdx]
                .normalizeSql()
                .replace("`${tableName}_new`", "`$tableName`")

            // Exact schema parity check (column order, SQL types, NOT NULL, PKs, zero extra DEFAULTs).
            assertEquals(
                "CREATE TABLE DDL mismatch vs Room 2.json for `$tableName`",
                expectedCreateSql,
                actualCreateSqlAsFinalName,
            )
            assertFalse(
                "Unexpected SQL DEFAULT clause in `$tableName` migration DDL",
                actualCreateSqlAsFinalName.contains(" DEFAULT ", ignoreCase = true),
            )

            // Verify INSERT backfills `'ANIME'` and preserves every v1 column.
            val insertIdx = executedSql.indexOfFirst { sql ->
                sql.normalizeSql().startsWith("INSERT INTO `${tableName}_new`")
            }
            assertTrue("Missing INSERT INTO `${tableName}_new`", insertIdx > createNewIdx)
            val insertSql = executedSql[insertIdx].normalizeSql()
            assertTrue("INSERT for `$tableName` must backfill 'ANIME'", insertSql.contains("'ANIME'"))

            val v1Fields = v1EntitiesByName[tableName]!!.jsonObject["fields"]!!.jsonArray
                .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
            for (v1Col in v1Fields) {
                assertTrue(
                    "INSERT for `$tableName` missing v1 column `$v1Col`",
                    insertSql.contains("`$v1Col`"),
                )
            }

            // Verify DROP old table & RENAME new table.
            val dropIdx = executedSql.indexOfFirst {
                it.normalizeSql() == "DROP TABLE `$tableName`"
            }
            val renameIdx = executedSql.indexOfFirst {
                it.normalizeSql() == "ALTER TABLE `${tableName}_new` RENAME TO `$tableName`"
            }
            assertTrue("Missing DROP TABLE `$tableName` after INSERT", dropIdx > insertIdx)
            assertTrue("Missing RENAME TO `$tableName` after DROP", renameIdx > dropIdx)

            // Verify every index in 2.json is recreated verbatim after RENAME.
            val expectedIndices = entityObj["indices"]!!.jsonArray
            for (indexElement in expectedIndices) {
                val expectedIndexSql = indexElement.jsonObject["createSql"]!!.jsonPrimitive.content
                    .replace("\${TABLE_NAME}", tableName)
                    .normalizeSql()
                val indexStmtPos = executedSql.indexOfFirst {
                    it.normalizeSql() == expectedIndexSql
                }
                assertTrue(
                    "Missing exact Room index SQL for `$tableName`: $expectedIndexSql",
                    indexStmtPos > renameIdx,
                )
            }
        }
    }

    private fun resolveSchemaDirectory(): File {
        val relativePath = "schemas/com.manny0730.dango.core.database.DangoDatabase"
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
        )
        return candidates.firstOrNull { it.isDirectory && File(it, "2.json").isFile }
            ?: error("Could not locate Room schema directory containing 2.json from ${File(".").absolutePath}")
    }

    private fun createRecordingDatabase(executedSql: MutableList<String>): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    executedSql.add(args!![0] as String)
                    Unit
                }

                "toString" -> "RecordingSupportSQLiteDatabase"
                else -> error("Unexpected SupportSQLiteDatabase method in migration: ${method.name}")
            }
        } as SupportSQLiteDatabase

    private fun String.normalizeSql(): String =
        replace(Regex("\\s+"), " ")
            .replace("( ", "(")
            .replace(" )", ")")
            .replace(" ,", ",")
            .trim()
}
