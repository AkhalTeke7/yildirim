package androidx.room
import com.pricealert.dossier.FakeDatabase
suspend fun <T> FakeDatabase.withTransaction(block: suspend () -> T): T = block()
