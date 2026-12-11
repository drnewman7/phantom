package dev.phantom.app.runtime

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * What the guest app sees as "its" Context: its own package name, resources and class loader,
 * and a private data folder inside PHANTOM. Everything else is forwarded to the real context.
 */
class GuestContext(base: Context, private val rt: GuestRuntime) : ContextWrapper(base) {

    private fun dir(name: String): File = File(rt.dataRoot, name).apply { mkdirs() }

    override fun getPackageName(): String = rt.spec.packageName
    override fun getApplicationInfo(): ApplicationInfo = rt.spec.appInfo
    override fun getResources(): Resources = rt.resources
    override fun getAssets(): AssetManager = rt.resources.assets
    override fun getClassLoader(): ClassLoader = rt.classLoader
    override fun getPackageCodePath(): String = rt.spec.sourceDirs.first()
    override fun getPackageResourcePath(): String = rt.spec.sourceDirs.first()
    override fun getApplicationContext(): Context = rt.application ?: this

    override fun getDataDir(): File = rt.dataRoot
    override fun getFilesDir(): File = dir("files")
    override fun getCacheDir(): File = dir("cache")
    override fun getCodeCacheDir(): File = dir("code_cache")
    override fun getNoBackupFilesDir(): File = dir("no_backup")
    override fun getDir(name: String, mode: Int): File = dir("app_$name")
    override fun getDatabasePath(name: String): File = File(dir("databases"), name)

    override fun openFileInput(name: String): FileInputStream = FileInputStream(File(filesDir, name))
    override fun openFileOutput(name: String, mode: Int): FileOutputStream =
        FileOutputStream(File(filesDir, name), (mode and MODE_APPEND) != 0)
    override fun deleteFile(name: String): Boolean = File(filesDir, name).delete()

    override fun openOrCreateDatabase(
        name: String,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
    ): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)

    override fun openOrCreateDatabase(
        name: String,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
        errorHandler: DatabaseErrorHandler?,
    ): SQLiteDatabase = SQLiteDatabase.openDatabase(
        getDatabasePath(name).path,
        factory,
        SQLiteDatabase.CREATE_IF_NECESSARY,
        errorHandler,
    )

    override fun deleteDatabase(name: String): Boolean = SQLiteDatabase.deleteDatabase(getDatabasePath(name))

    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        baseContext.getSharedPreferences("phantom_${rt.spec.packageName}_$name", mode)
}
