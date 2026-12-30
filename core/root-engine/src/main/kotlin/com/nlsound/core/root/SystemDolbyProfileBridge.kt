package com.nlsound.core.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.database.sqlite.SQLiteDatabase
import android.os.IBinder
import android.os.Parcel
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Switches the active system-wide Dolby profile so live DSP, Android Settings, and QS tiles
 * stay in sync (OPLUS Binder primary path + universal UID-0 SQLite/settings fallback).
 */
object SystemDolbyProfileBridge {

    private const val OPLUS_PKG = "com.oplus.audio.effectcenter"
    private const val OPLUS_SVC = "com.oplus.audio.effectcenter.dolby.OplusDolbyService"
    private const val OPLUS_ACTION = "com.oplus.dolbyeffect.controlservice.START"
    private const val OPLUS_DESCRIPTOR = "com.oplus.audio.effectcenter.IOplusEffectService"

    private const val TRANSACTION_SET_EFFECT_CATEGORY = 5
    private const val TRANSACTION_GET_EFFECT_CATEGORY = 6

    fun mapDaxProfileToOplusCategory(profileId: Int, profileName: String): Int? {
        val key = profileName.lowercase()
        return when {
            key.contains("dynamic") || key.contains("smart") || key.contains("intel") -> 0
            key.contains("music") -> 1
            key.contains("movie") || key.contains("cinema") || key.contains("video") -> 2
            key.contains("game") -> 3
            key.contains("room") || key == "mobility_default" -> 6
            key.contains("street") || key == "mobility_on_the_go" -> 7
            key.contains("plane") || key == "mobility_commute" -> 8
            key.contains("commute") || key == "mobility_travel" -> 9
            else -> when (profileId) {
                0 -> 0
                1 -> 2
                2 -> 1
                3 -> 3
                6, 7, 8, 9 -> profileId
                else -> null
            }
        }
    }

    fun tryOplusBinderSwitch(
        context: Context,
        profileId: Int,
        profileName: String,
    ): Pair<Boolean, String>? {
        val oplusCategory = mapDaxProfileToOplusCategory(profileId, profileName) ?: return null
        if (!isPackageInstalled(context, OPLUS_PKG)) return null
        return transactOplusSetCategory(context, oplusCategory)
    }

    fun setSystemProfileRootFallback(
        profileId: Int,
        profileName: String,
    ): Pair<Boolean, String> {
        val notes = mutableListOf<String>()
        var anyOk = false

        val oplusCategory = mapDaxProfileToOplusCategory(profileId, profileName)
        if (oplusCategory != null && hasOplusDolbySupport()) {
            val rc = runCatching {
                val proc = ProcessBuilder(
                    "/system/bin/settings", "put", "system", "system_dolby_category", oplusCategory.toString(),
                ).redirectErrorStream(true).start()
                proc.waitFor(2, TimeUnit.SECONDS)
                proc.exitValue()
            }.getOrDefault(-1)
            if (rc == 0) {
                anyOk = true
                notes += "settings system_dolby_category=$oplusCategory"
            }
        }

        val dbRes = updateSqliteProfile(profileId)
        if (dbRes.first) {
            anyOk = true
            notes += dbRes.second
        } else if (!anyOk) {
            notes += dbRes.second
        }

        return anyOk to notes.joinToString("; ")
    }

    private fun hasOplusDolbySupport(): Boolean = runCatching {
        val pmProc = ProcessBuilder("/system/bin/pm", "path", OPLUS_PKG).redirectErrorStream(true).start()
        val pmOut = pmProc.inputStream.bufferedReader().readText()
        pmProc.waitFor(2, TimeUnit.SECONDS)
        if (pmOut.contains("package:")) return@runCatching true
        val stProc = ProcessBuilder("/system/bin/settings", "get", "system", "system_dolby_category")
            .redirectErrorStream(true).start()
        val stOut = stProc.inputStream.bufferedReader().readText().trim()
        stProc.waitFor(2, TimeUnit.SECONDS)
        stOut.toIntOrNull() != null
    }.getOrDefault(false)

    private fun isPackageInstalled(context: Context, pkg: String): Boolean {
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun transactOplusSetCategory(context: Context, category: Int): Pair<Boolean, String> {
        val binderRef = AtomicReference<IBinder?>(null)
        val latch = CountDownLatch(1)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binderRef.set(service)
                latch.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                binderRef.set(null)
            }

            override fun onNullBinding(name: ComponentName?) {
                latch.countDown()
            }
        }

        val intent = Intent(OPLUS_ACTION).apply {
            component = ComponentName(OPLUS_PKG, OPLUS_SVC)
        }

        var bound = false
        return try {
            bound = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!bound) return false to "bindService returned false"
            if (!latch.await(2500L, TimeUnit.MILLISECONDS)) return false to "Timeout binding OplusDolbyService"
            val remote = binderRef.get() ?: return false to "Null IBinder"

            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(OPLUS_DESCRIPTOR)
                data.writeInt(category)
                val ok = remote.transact(TRANSACTION_SET_EFFECT_CATEGORY, data, reply, 0)
                if (!ok) return false to "Binder transact failed"
                reply.readException()
            } finally {
                data.recycle()
                reply.recycle()
            }

            val readData = Parcel.obtain()
            val readReply = Parcel.obtain()
            val verified = try {
                readData.writeInterfaceToken(OPLUS_DESCRIPTOR)
                if (remote.transact(TRANSACTION_GET_EFFECT_CATEGORY, readData, readReply, 0)) {
                    readReply.readException()
                    readReply.readInt()
                } else {
                    -1
                }
            } catch (_: Throwable) {
                -1
            } finally {
                readData.recycle()
                readReply.recycle()
            }

            true to "OplusDolbyService category=$category (readback=$verified)"
        } catch (t: Throwable) {
            false to "${t.javaClass.simpleName}: ${t.message}"
        } finally {
            if (bound) runCatching { context.unbindService(conn) }
        }
    }

    private fun updateSqliteProfile(profileId: Int): Pair<Boolean, String> {
        val dbFile = File(RootPaths.DOLBY_SQLITE_DB_PATH)
        if (!dbFile.exists()) return false to "dax_sqlite3.db not found"
        return try {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                db.execSQL("UPDATE configuration SET value = ? WHERE key = 'Profile'", arrayOf(profileId.toString()))
            } finally {
                db.close()
            }
            true to "Updated dax_sqlite3.db Profile=$profileId"
        } catch (t: Throwable) {
            false to "SQLite update failed: ${t.message}"
        }
    }
}
