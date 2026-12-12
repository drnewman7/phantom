package dev.phantom.app.runtime

import android.content.Context
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executor

/**
 * What the guest app sees as "its" Context: its own package name, resources and class loader,
 * and a private data folder inside PHANTOM. Everything else is forwarded to the real context.
 */
class GuestContext(base: Context, private val rt: GuestRuntime) : ContextWrapper(base) {

    private fun dir(name: String): File = File(rt.dataRoot, name).apply { mkdirs() }

    override fun getPackageName(): String = rt.spec.packageName
    override fun getApplicationInfo(): ApplicationInfo = rt.guestAppInfo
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

    // ---- Keep the guest's own screens and services inside PHANTOM ----

    private fun forActivity(intent: Intent): Intent {
        val redirected = rt.redirect(intent) ?: return intent
        return redirected.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun startActivity(intent: Intent) = super.startActivity(forActivity(intent))
    override fun startActivity(intent: Intent, options: Bundle?) = super.startActivity(forActivity(intent), options)

    override fun startService(service: Intent): ComponentName? = rt.services.start(service) ?: super.startService(service)
    override fun startForegroundService(service: Intent): ComponentName? =
        rt.services.start(service) ?: super.startForegroundService(service)
    override fun stopService(name: Intent): Boolean =
        if (rt.services.target(name) != null) rt.services.stop(name) else super.stopService(name)

    /** Google's advertising-ID service: answer ourselves with an "opted out" ID instead of the real one. */
    private fun adIdBind(service: Intent, conn: ServiceConnection): Boolean {
        if (!rt.settings.blockAdId || service.action != AdIdBinder.ACTION) return false
        Handler(Looper.getMainLooper()).post {
            conn.onServiceConnected(
                ComponentName("com.google.android.gms", "com.google.android.gms.ads.identifier.service.AdvertisingIdService"),
                AdIdBinder(),
            )
        }
        return true
    }

    override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean =
        if (adIdBind(service, conn)) true
        else if (rt.services.target(service) != null) rt.services.bind(service, conn)
        else super.bindService(service, conn, flags)

    override fun bindService(service: Intent, flags: Int, executor: Executor, conn: ServiceConnection): Boolean =
        if (adIdBind(service, conn)) true
        else if (rt.services.target(service) != null) rt.services.bind(service, conn)
        else super.bindService(service, flags, executor, conn)

    override fun unbindService(conn: ServiceConnection) {
        if (!rt.services.unbind(conn)) {
            try {
                super.unbindService(conn)
            } catch (_: IllegalArgumentException) {
                // Connection we answered ourselves (e.g. the fake ad-id service): nothing to unbind.
            }
        }
    }

    // The widget service checks that the caller owns the provider it asks about; guests do not
    // own anything in the real system, so give them a manager that reports "no widgets".
    override fun getSystemService(name: String): Any? {
        val svc = super.getSystemService(name)
        if (svc == null) return null
        when (name) {
            APPWIDGET_SERVICE -> Hooks.neuterAppWidgets(svc)
            CLIPBOARD_SERVICE -> if (rt.settings.blockClipboard) Hooks.guardClipboard(svc)
            WIFI_SERVICE -> if (rt.settings.hideNetwork) Hooks.hideWifi(svc)
            LOCATION_SERVICE -> if (rt.settings.fakeLocation) Hooks.fakeLocation(svc, rt.settings.lat, rt.settings.lon)
        }
        return svc
    }

    // ---- Virtual permission manager ----

    private fun fakeLocationGrant(permission: String) =
        rt.settings.fakeLocation && PermissionGroups.groupOf(permission)?.id == "location"

    override fun checkSelfPermission(permission: String): Int =
        if (fakeLocationGrant(permission)) PackageManager.PERMISSION_GRANTED
        else if (PermissionGroups.isDenied(rt.settings, permission)) PermissionGroups.deniedResult()
        else super.checkSelfPermission(permission)

    override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
        if (fakeLocationGrant(permission)) PackageManager.PERMISSION_GRANTED
        else if (PermissionGroups.isDenied(rt.settings, permission)) PermissionGroups.deniedResult()
        else super.checkPermission(permission, pid, uid)
}
