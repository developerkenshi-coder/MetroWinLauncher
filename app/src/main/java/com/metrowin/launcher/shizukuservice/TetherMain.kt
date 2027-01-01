package com.metrowin.launcher.shizukuservice

import android.content.Context
import android.content.ContextWrapper
import android.os.IBinder
import android.os.Looper
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Supplier
import kotlin.system.exitProcess

/**
 * The hotspot, on or off: run by the shell through `app_process` (see [command]). Android has no shell command for it, but the shell holds
 * TETHER_PRIVILEGED, so [android.net.TetheringManager] takes the request; it is a hidden API, reached by reflection. Exit code 0: done.
 */
object TetherMain {
    private const val WIFI = 0
    private const val SHELL = "com.android.shell"

    fun command(context: Context, on: Boolean): Array<String> = arrayOf(
        "sh", "-c", "CLASSPATH='${context.applicationInfo.sourceDir}' app_process / ${TetherMain::class.java.name} ${if (on) "on" else "off"}",
    )

    @JvmStatic
    fun main(args: Array<String>) {
        val code = runCatching { run(args.firstOrNull() == "on") }.getOrDefault(2)
        exitProcess(code)
    }

    private fun run(on: Boolean): Int {
        @Suppress("DEPRECATION")
        Looper.prepareMainLooper()
        val thread = Class.forName("android.app.ActivityThread")
        val system = thread.getMethod("systemMain").invoke(null)
        // The request must name the package of the uid that makes it (the shell), which the context of the system does not.
        val shell = object : ContextWrapper(thread.getMethod("getSystemContext").invoke(system) as Context) {
            override fun getOpPackageName() = SHELL
            override fun getPackageName() = SHELL
            override fun getAttributionTag(): String? = null
        }
        val service = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "tethering") as IBinder
        val manager = Class.forName("android.net.TetheringManager")
        val tethering: Any = manager.getConstructor(Context::class.java, Supplier::class.java).newInstance(shell, Supplier { service })
        if (!on) {
            tethering.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType).invoke(tethering, WIFI)
            // The call only posts the request: give it the time to leave this process.
            Thread.sleep(1_000)
            return 0
        }
        val callback = Class.forName("android.net.TetheringManager\$StartTetheringCallback")
        val done = CountDownLatch(1)
        var code = 1
        val listener = Proxy.newProxyInstance(callback.classLoader, arrayOf(callback)) { proxy, method, values ->
            when (method.name) {
                "onTetheringStarted" -> { code = 0; done.countDown() }
                "onTetheringFailed" -> done.countDown()
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === values?.firstOrNull()
                else -> null
            }
        }
        tethering.javaClass
            .getMethod("startTethering", Int::class.javaPrimitiveType, java.util.concurrent.Executor::class.java, callback)
            .invoke(tethering, WIFI, java.util.concurrent.Executor { it.run() }, listener)
        done.await(8, TimeUnit.SECONDS)
        return code
    }
}
