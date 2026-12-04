package com.example.privileged

import android.content.Context
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

@Keep
class PrivilegedNetworkUserService : IPrivilegedNetworkService.Stub {

    @Suppress("unused")
    private var context: Context? = null

    constructor(context: Context) {
        this.context = context
    }

    constructor()

    override fun executeShellCommand(command: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val out = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }.trim()
            val err = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }.trim()
            val code = process.waitFor()
            "$code|$out|$err"
        } catch (e: Throwable) {
            "-1||${e.message ?: e.javaClass.simpleName}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
