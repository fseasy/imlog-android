package top.fseasy.imlog.data.commonmain.media.audio

import kotlin.io.encoding.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import top.fseasy.imlog.domain.media.audio.Waveform

object WaveformBase64Serializer : KSerializer<Waveform> {
  override val descriptor: SerialDescriptor =
    PrimitiveSerialDescriptor("Waveform", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: Waveform) {
    val bytes = WaveformCodec5Bit.pack(value)
    encoder.encodeString(Base64.encode(bytes))
  }

  override fun deserialize(decoder: Decoder): Waveform {
    val encoded = decoder.decodeString().trim()
    if (encoded.isEmpty()) return Waveform.EMPTY
    val bytes = runCatching { Base64.decode(encoded) }.getOrNull() ?: return Waveform.EMPTY
    return WaveformCodec5Bit.unpack(bytes)
  }
}