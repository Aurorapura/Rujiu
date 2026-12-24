package app.rujiu.android.privacy

import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

object EncryptedDatabaseFactory {
    /** A Room/AndroidX SQLite factory that opens the database with the supplied SQLCipher passphrase. */
    fun factory(passphrase: ByteArray): SupportSQLiteOpenHelper.Factory {
        require(passphrase.isNotEmpty()) { "database passphrase must not be empty" }
        return SupportOpenHelperFactory(passphrase)
    }
}
