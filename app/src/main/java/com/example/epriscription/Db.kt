package com.example.epriscription

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

class Db(c: Context) : SQLiteOpenHelper(c, "rx.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE users(id TEXT PRIMARY KEY, pass TEXT, role TEXT, name TEXT, age TEXT)")
        d.execSQL("CREATE TABLE rx(id INTEGER PRIMARY KEY, patient TEXT, doctor TEXT, diagnosis TEXT, done INTEGER DEFAULT 0)")
        listOf("doctor1" to "doctor", "patient1" to "patient", "chemist1" to "chemist").forEach { (id, role) ->
            d.execSQL("INSERT INTO users VALUES(?,?,?,?,?)", arrayOf(id, hash("1234"), role, "Demo $role", "30"))
        }
    }
    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}

    fun rows(sql: String, vararg args: String): List<List<String>> =
        readableDatabase.rawQuery(sql, args).use { c ->
            val out = mutableListOf<List<String>>()
            while (c.moveToNext()) out.add(List(c.columnCount) { c.getString(it) ?: "" })
            out
        }

    fun run(sql: String, vararg args: Any) = writableDatabase.execSQL(sql, args)
}
