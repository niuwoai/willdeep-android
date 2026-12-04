package com.willdeep.android.mobile

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Base64

internal const val PUBLIC_TLS_FRAGMENT_BYTES = 8192
private const val MAX_TEXT_FRAME_CHARS = 16 * 1024
private const val MAX_ENCODED_FRAGMENT_CHARS = (PUBLIC_TLS_FRAGMENT_BYTES * 4 + 2) / 3
private const val PUBLIC_PROTOCOL = "museterm.pilot-tls.v1"

internal class PublicRelayProtocolException : IOException("Invalid public tunnel frame")

internal sealed interface PublicRelayFrame {
    data object Ready : PublicRelayFrame
    data object Close : PublicRelayFrame
    class Data(val bytes: ByteArray) : PublicRelayFrame
}

/** One instance per pipe. Receive state is confined to the WebSocket listener thread. */
internal class PublicRelayFrames(private val pipe: String) {
    private val encoder = Base64.getEncoder().withoutPadding()
    private val decoder = Base64.getDecoder()
    private var expected = 0L
    private var ready = false
    private var closed = false

    fun open(): String = outgoing("open").toString()

    fun data(sequence: Long, bytes: ByteArray, length: Int): String = outgoing("data")
        .put("seq", sequence)
        .put("tls", encoder.encodeToString(bytes.copyOf(length)))
        .toString()

    fun close(sequence: Long): String = outgoing("close").put("seq", sequence).toString()

    private fun outgoing(kind: String): JSONObject = JSONObject()
        .put("protocol", PUBLIC_PROTOCOL)
        .put("sender", "phone")
        .put("pipe", pipe)
        .put("kind", kind)

    fun incoming(text: String): PublicRelayFrame? {
        if (text.length > MAX_TEXT_FRAME_CHARS) throw PublicRelayProtocolException()
        val frame = try {
            JSONObject(text)
        } catch (_: JSONException) {
            return null // The room may carry unrelated broadcasts.
        }
        if (frame.opt("protocol") != PUBLIC_PROTOCOL || frame.opt("sender") != "host" || frame.opt("pipe") != pipe) {
            return null
        }
        if (closed) throw PublicRelayProtocolException()
        return when (frame.opt("kind")) {
            "ready" -> {
                ready = true // Retries of the same open can produce more than one ready.
                PublicRelayFrame.Ready
            }
            "data" -> {
                checkSequence(frame)
                if (!ready || expected == Long.MAX_VALUE) throw PublicRelayProtocolException()
                val tls = frame.opt("tls") as? String ?: throw PublicRelayProtocolException()
                if (tls.length !in 1..MAX_ENCODED_FRAGMENT_CHARS) throw PublicRelayProtocolException()
                val bytes = try {
                    decoder.decode(tls)
                } catch (_: IllegalArgumentException) {
                    throw PublicRelayProtocolException()
                }
                if (bytes.size !in 1..PUBLIC_TLS_FRAGMENT_BYTES || encoder.encodeToString(bytes) != tls) {
                    throw PublicRelayProtocolException()
                }
                expected++
                PublicRelayFrame.Data(bytes)
            }
            "close" -> {
                checkSequence(frame)
                closed = true
                PublicRelayFrame.Close
            }
            else -> throw PublicRelayProtocolException()
        }
    }

    private fun checkSequence(frame: JSONObject) {
        val sequence = when (val value = frame.opt("seq")) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw PublicRelayProtocolException()
        }
        if (sequence != expected) throw PublicRelayProtocolException()
    }
}
