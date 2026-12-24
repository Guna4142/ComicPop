// Pure Kotlin logic (no Android classes), so it can be tested anywhere.
package com.comicpop.puzzle

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Turns ARGB pixels into a comic look: smooth, flat colours, black outlines. */
fun comicFilter(src: IntArray, w: Int, h: Int): IntArray {
    val smooth = blur(blur(src, w, h), w, h)
    val gray = IntArray(w * h) { i ->
        val p = smooth[i]
        (((p shr 16) and 255) * 30 + ((p shr 8) and 255) * 59 + (p and 255) * 11) / 100
    }
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        fun g(dx: Int, dy: Int) = gray[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
        val gx = g(1, -1) + 2 * g(1, 0) + g(1, 1) - g(-1, -1) - 2 * g(-1, 0) - g(-1, 1)
        val gy = g(-1, 1) + 2 * g(0, 1) + g(1, 1) - g(-1, -1) - 2 * g(0, -1) - g(1, -1)
        val p = smooth[y * w + x]
        out[y * w + x] = if (kotlin.math.abs(gx) + kotlin.math.abs(gy) > 110) {
            0xFF1B1B2F.toInt()
        } else {
            // Step the brightness only, so hues (like a blue sky) do not shift
            val lum = gray[y * w + x]
            val stepped = ((lum / 40) * 40 + 24).coerceAtMost(255)
            fun tone(c: Int) = (stepped + (c - lum) * 14 / 10).coerceIn(0, 255)
            (0xFF shl 24) or (tone((p shr 16) and 255) shl 16) or
                (tone((p shr 8) and 255) shl 8) or tone(p and 255)
        }
    }
    return out
}

private fun blur(src: IntArray, w: Int, h: Int): IntArray {
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        var r = 0
        var g = 0
        var b = 0
        for (dy in -1..1) for (dx in -1..1) {
            val p = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
            r += (p shr 16) and 255
            g += (p shr 8) and 255
            b += p and 255
        }
        out[y * w + x] = (0xFF shl 24) or ((r / 9) shl 16) or ((g / 9) shl 8) or (b / 9)
    }
    return out
}

/** A random order in which no more than one third of the pieces start in place. */
fun shuffled(count: Int): List<Int> {
    while (true) {
        val order = (0 until count).shuffled()
        if (order.withIndex().count { it.index == it.value } <= count / 3) return order
    }
}

/** kinds[i] is the same for pieces that look identical, so either one is accepted. */
fun isSolved(order: List<Int>, kinds: List<Int>): Boolean =
    order.indices.all { kinds[order[it]] == kinds[it] }

class Puzzle(val size: Int, val message: String, val jpeg: ByteArray)

/** Puzzle file layout: "CPOP1", password flag, salt, IV, AES-GCM encrypted data. */
object PuzzleFile {
    private val MAGIC = "CPOP1".toByteArray()
    // Stops casual peeking only. Anyone who unpacks the APK can read this.
    private const val APP_KEY = "comicpop-v1-surprise"

    fun needsPassword(data: ByteArray): Boolean {
        require(data.size > 50 && data.copyOfRange(0, 5).contentEquals(MAGIC)) { "Not a ComicPop puzzle" }
        return data[5].toInt() == 1
    }

    fun pack(puzzle: Puzzle, password: String): ByteArray {
        val plain = ByteArrayOutputStream()
        DataOutputStream(plain).use {
            it.writeByte(puzzle.size)
            it.writeUTF(puzzle.message)
            it.write(puzzle.jpeg)
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val flag = if (password.isEmpty()) 0 else 1
        val encrypted = cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(plain.toByteArray())
        return MAGIC + byteArrayOf(flag.toByte()) + salt + iv + encrypted
    }

    /** Throws if the password is wrong or the file is damaged. */
    fun unpack(data: ByteArray, password: String): Puzzle {
        val usePassword = needsPassword(data)
        val salt = data.copyOfRange(6, 22)
        val iv = data.copyOfRange(22, 34)
        val plain = cipher(Cipher.DECRYPT_MODE, if (usePassword) password else "", salt, iv)
            .doFinal(data, 34, data.size - 34)
        val input = DataInputStream(ByteArrayInputStream(plain))
        val size = input.readByte().toInt()
        require(size in 3..6) { "Bad puzzle size" }
        val message = input.readUTF()
        return Puzzle(size, message, input.readBytes())
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec((password.ifEmpty { APP_KEY }).toCharArray(), salt, 100_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        }
    }
}
