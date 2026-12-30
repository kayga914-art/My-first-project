package com.kayga.livingpet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM with a key that never leaves the Android Keystore. */
object Vault {
    private const val ALIAS = "livingpet"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return generator.generateKey()
    }

    fun seal(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** Returns null if the data cannot be decrypted. */
    fun open(sealed: String): String? = runCatching {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()
}

class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var language: String
        get() = p.getString("language", "so")!!
        set(v) = p.edit().putString("language", v).apply()
    var petName: String
        get() = p.getString("name", "Nuur")!!
        set(v) = p.edit().putString("name", v).apply()
    var petSize: Int
        get() = p.getInt("size", 130)
        set(v) = p.edit().putInt("size", v).apply()
    var energy: Int
        get() = p.getInt("energy", 1)
        set(v) = p.edit().putInt("energy", v).apply()
    var remember: Boolean
        get() = p.getBoolean("remember", true)
        set(v) = p.edit().putBoolean("remember", v).apply()
    var speak: Boolean
        get() = p.getBoolean("speak", true)
        set(v) = p.edit().putBoolean("speak", v).apply()
    var cloudVoice: Boolean
        get() = p.getBoolean("cloudVoice", true)
        set(v) = p.edit().putBoolean("cloudVoice", v).apply()
    var chatty: Boolean
        get() = p.getBoolean("chatty", true)
        set(v) = p.edit().putBoolean("chatty", v).apply()
    var model: String
        get() = p.getString("model", Gemini.CHAT_MODEL)!!
        set(v) = p.edit().putString("model", v.ifBlank { Gemini.CHAT_MODEL }).apply()
    var apiKey: String
        get() = p.getString("key", null)?.let { Vault.open(it) } ?: ""
        set(v) {
            if (v.isBlank()) p.edit().remove("key").apply()
            else p.edit().putString("key", Vault.seal(v.trim())).apply()
        }
    var highScore: Int
        get() = p.getInt("score", 0)
        set(v) = p.edit().putInt("score", v).apply()

    fun tr(so: String, en: String) = if (language == "so") so else en
}

data class Message(val fromUser: Boolean, val text: String)

/** Conversation history; message text is encrypted on disk. */
class ChatStore private constructor(context: Context) : SQLiteOpenHelper(context, "chat.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, user INTEGER NOT NULL, body TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(message: Message) {
        writableDatabase.insert("messages", null, ContentValues().apply {
            put("user", if (message.fromUser) 1 else 0)
            put("body", Vault.seal(message.text))
        })
    }

    fun recent(limit: Int = 100): List<Message> {
        val list = mutableListOf<Message>()
        readableDatabase.rawQuery("SELECT user, body FROM messages ORDER BY id DESC LIMIT $limit", null).use {
            while (it.moveToNext()) Vault.open(it.getString(1))?.let { text -> list.add(Message(it.getInt(0) == 1, text)) }
        }
        return list.reversed()
    }

    fun clear() { writableDatabase.delete("messages", null, null) }

    companion object {
        private var instance: ChatStore? = null
        fun get(context: Context) = instance ?: ChatStore(context.applicationContext).also { instance = it }
    }
}
