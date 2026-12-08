package app.ledgerline.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * One row per stored object. [kind] is "account", "txn", "rule", "budget", "bill", "goal", "score",
 * "networth" or "meta"; [json] is the object serialized with kotlinx.serialization.
 * The whole database file is encrypted with SQLCipher (AES-256).
 */
@Entity(tableName = "records", primaryKeys = ["kind", "id"])
data class Record(val kind: String, val id: String, val json: String)

@Dao
abstract class RecordDao {
    @Query("SELECT * FROM records")
    abstract suspend fun all(): List<Record>

    @Upsert
    abstract suspend fun upsert(records: List<Record>)

    @Query("DELETE FROM records WHERE kind = :kind AND id IN (:ids)")
    abstract suspend fun delete(kind: String, ids: List<String>)

    @Query("DELETE FROM records")
    abstract suspend fun clear()

    @Transaction
    open suspend fun apply(upserts: List<Record>, deletes: Map<String, List<String>>) {
        deletes.forEach { (k, ids) -> ids.chunked(500).forEach { delete(k, it) } }
        upserts.chunked(500).forEach { upsert(it) }
    }

    @Transaction
    open suspend fun replaceAll(records: List<Record>) {
        clear()
        records.chunked(500).forEach { upsert(it) }
    }
}

@Database(entities = [Record::class], version = 1, exportSchema = false)
abstract class LedgerDb : RoomDatabase() {
    abstract fun records(): RecordDao

    companion object {
        fun open(context: Context): LedgerDb {
            System.loadLibrary("sqlcipher")
            val pass = DbKey.passphrase(context)
            return Room.databaseBuilder(context, LedgerDb::class.java, "ledgerline.db")
                .openHelperFactory(SupportOpenHelperFactory(pass))
                .build()
        }
    }
}

/**
 * The database passphrase is 32 random bytes, stored encrypted by a key that lives in the Android
 * Keystore (hardware-backed on the S25). It never leaves the phone and is not in any backup.
 */
object DbKey {
    private const val ALIAS = "ledgerline-db-key"
    private const val PREFS = "ledgerline-keys"

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun passphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString("db", null)
        if (stored != null) {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            return c.doFinal(bytes, 12, bytes.size - 12)
        }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val out = c.iv + c.doFinal(raw)
        prefs.edit().putString("db", Base64.encodeToString(out, Base64.NO_WRAP)).apply()
        return raw
    }
}
