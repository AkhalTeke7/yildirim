package android.database.sqlite
import android.content.Context
class Cursor : AutoCloseable { fun moveToFirst()=false; fun moveToNext()=false; fun getLong(i:Int)=0L; fun getDouble(i:Int)=0.0; override fun close(){} }
open class SQLiteOpenHelper(c: Context, n: String, f: Any?, v: Int) { val readableDatabase=SQLiteDatabase(); val writableDatabase=SQLiteDatabase(); open fun onCreate(db:SQLiteDatabase){}; open fun onUpgrade(db:SQLiteDatabase,o:Int,n:Int){} }
class SQLiteDatabase { fun execSQL(s:String){}; fun execSQL(s:String,args:Array<out Any>){}; fun rawQuery(s:String,args:Array<String>)=Cursor(); fun beginTransaction(){}; fun endTransaction(){}; fun setTransactionSuccessful(){}; fun compileStatement(s:String)=Statement() }
class Statement : AutoCloseable { fun bindString(i:Int,v:String){}; fun bindLong(i:Int,v:Long){}; fun bindDouble(i:Int,v:Double){}; fun executeInsert()=0L; override fun close(){} }
