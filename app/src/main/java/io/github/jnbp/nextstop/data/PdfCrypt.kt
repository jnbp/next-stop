package io.github.jnbp.nextstop.data

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The standard security handler of PDF for a file that opens without a password (an empty user
 * password): what ticket and booking systems use to restrict printing or copying while anyone
 * may open the file. Revisions 2 to 4 (RC4, AES-128) and 5/6 (AES-256). [forFile] gives null
 * where the file needs a real password or uses another handler: its text stays unreadable.
 */
internal class PdfCrypt private constructor(
    private val key: ByteArray,
    private val method: Method,
) {
    enum class Method { Rc4, Aes128, Aes256, Identity }

    /** The stream data of object [num] [gen] decrypted; the data as it is where it cannot be. */
    fun decrypt(num: Int, gen: Int, data: ByteArray): ByteArray = try {
        when (method) {
            Method.Identity -> data
            Method.Rc4 -> rc4(objectKey(num, gen, aes = false), data)
            Method.Aes128 -> aesCbc(objectKey(num, gen, aes = true), data)
            Method.Aes256 -> aesCbc(key, data)
        }
    } catch (e: java.security.GeneralSecurityException) {
        data
    }

    private fun objectKey(num: Int, gen: Int, aes: Boolean): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(key)
        md.update(byteArrayOf(num.toByte(), (num shr 8).toByte(), (num shr 16).toByte(), gen.toByte(), (gen shr 8).toByte()))
        if (aes) md.update(byteArrayOf(0x73, 0x41, 0x6C, 0x54))
        return md.digest().copyOf(minOf(key.size + 5, 16))
    }

    companion object {
        private val PAD = byteArrayOf(
            0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
            0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(), 0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A,
        )

        /**
         * The handler of an encryption dictionary: [v], [r], [lengthBits], [o], [u], [p], [oe]/[ue]
         * (revision 6), [cfm] (the method of the standard crypt filter, AESV2/AESV3/V2/None),
         * [encryptMetadata] and the first part of the file's /ID. Null where the empty password
         * does not open it.
         */
        fun forFile(
            v: Int,
            r: Int,
            lengthBits: Int,
            o: ByteArray,
            u: ByteArray,
            p: Int,
            ue: ByteArray?,
            cfm: String?,
            encryptMetadata: Boolean,
            id: ByteArray,
        ): PdfCrypt? = try {
            when {
                r >= 5 -> aes256(r, u, ue)
                else -> {
                    val method = when {
                        v >= 4 && cfm == "AESV2" -> Method.Aes128
                        v >= 4 && cfm == "None" -> Method.Identity
                        else -> Method.Rc4
                    }
                    legacy(r, lengthBits, o, u, p, encryptMetadata, id)?.let { PdfCrypt(it, method) }
                }
            }
        } catch (e: java.security.GeneralSecurityException) {
            null
        }

        // Algorithms 2 and 6 of the PDF standard: the file key of the empty password, checked against /U.
        private fun legacy(r: Int, lengthBits: Int, o: ByteArray, u: ByteArray, p: Int, encryptMetadata: Boolean, id: ByteArray): ByteArray? {
            val n = if (r == 2) 5 else (lengthBits / 8).coerceIn(5, 16)
            val md = MessageDigest.getInstance("MD5")
            md.update(PAD)
            md.update(o.copyOf(32))
            md.update(byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (p shr 24).toByte()))
            md.update(id)
            if (r >= 4 && !encryptMetadata) md.update(byteArrayOf(-1, -1, -1, -1))
            var key = md.digest().copyOf(n)
            if (r >= 3) repeat(50) { key = MessageDigest.getInstance("MD5").digest(key).copyOf(n) }
            val ok = if (r == 2) {
                rc4(key, PAD).contentEquals(u.copyOf(32))
            } else {
                val m = MessageDigest.getInstance("MD5")
                m.update(PAD)
                m.update(id)
                var x = rc4(key, m.digest())
                for (i in 1..19) x = rc4(ByteArray(key.size) { (key[it].toInt() xor i).toByte() }, x)
                x.contentEquals(u.copyOf(16))
            }
            return key.takeIf { ok }
        }

        // Revisions 5 and 6: the hash of the empty password with the validation salt of /U, then the key out of /UE.
        private fun aes256(r: Int, u: ByteArray, ue: ByteArray?): PdfCrypt? {
            if (u.size < 48 || ue == null || ue.size < 32) return null
            val validation = u.copyOfRange(32, 40)
            val keySalt = u.copyOfRange(40, 48)
            val check = if (r == 5) sha256(validation) else hash2b(validation)
            if (!check.contentEquals(u.copyOf(32))) return null
            val intermediate = if (r == 5) sha256(keySalt) else hash2b(keySalt)
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(intermediate, "AES"), IvParameterSpec(ByteArray(16)))
            return PdfCrypt(cipher.doFinal(ue.copyOf(32)), Method.Aes256)
        }

        private fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

        // Algorithm 2.B with the empty password and no owner key.
        private fun hash2b(salt: ByteArray): ByteArray {
            var k = sha256(salt)
            var round = 0
            while (true) {
                val k1 = ByteArray(k.size * 64)
                for (i in 0 until 64) System.arraycopy(k, 0, k1, i * k.size, k.size)
                val cipher = Cipher.getInstance("AES/CBC/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k.copyOf(16), "AES"), IvParameterSpec(k.copyOfRange(16, 32)))
                val e = cipher.doFinal(k1)
                var sum = 0
                for (i in 0 until 16) sum += e[i].toInt() and 0xFF
                k = MessageDigest.getInstance(
                    when (sum % 3) {
                        0 -> "SHA-256"
                        1 -> "SHA-384"
                        else -> "SHA-512"
                    },
                ).digest(e)
                round++
                if (round >= 64 && (e.last().toInt() and 0xFF) <= round - 32) break
                if (round > 1_000) break
            }
            return k.copyOf(32)
        }

        private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0 until 256) {
                j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
                val t = s[i]; s[i] = s[j]; s[j] = t
            }
            val out = ByteArray(data.size)
            var a = 0
            var b = 0
            for (k in data.indices) {
                a = (a + 1) and 0xFF
                b = (b + s[a]) and 0xFF
                val t = s[a]; s[a] = s[b]; s[b] = t
                out[k] = (data[k].toInt() xor s[(s[a] + s[b]) and 0xFF]).toByte()
            }
            return out
        }

        private fun aesCbc(key: ByteArray, data: ByteArray): ByteArray {
            if (data.size < 32 || data.size % 16 != 0) return data
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(data.copyOf(16)))
            return cipher.doFinal(data, 16, data.size - 16)
        }

        /** For tests: [data] encrypted as a stream of object [num] [gen] with RC4 under [fileKey]. */
        internal fun rc4ForTest(fileKey: ByteArray, num: Int, gen: Int, data: ByteArray): ByteArray =
            PdfCrypt(fileKey, Method.Rc4).decrypt(num, gen, data)

        /** For tests: the file key and /U of revision 3 for the empty password (to build an encrypted test file). */
        internal fun rev3ForTest(o: ByteArray, p: Int, id: ByteArray, lengthBits: Int): Pair<ByteArray, ByteArray> {
            val n = lengthBits / 8
            val md = MessageDigest.getInstance("MD5")
            md.update(PAD); md.update(o.copyOf(32))
            md.update(byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (p shr 24).toByte()))
            md.update(id)
            var key = md.digest().copyOf(n)
            repeat(50) { key = MessageDigest.getInstance("MD5").digest(key).copyOf(n) }
            val m = MessageDigest.getInstance("MD5")
            m.update(PAD); m.update(id)
            var x = rc4(key, m.digest())
            for (i in 1..19) x = rc4(ByteArray(key.size) { (key[it].toInt() xor i).toByte() }, x)
            return key to (x + ByteArray(16))
        }
    }
}
