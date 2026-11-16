package com.mctutor.client.voice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Wraps raw little-endian 16-bit PCM in a RIFF/WAVE header, the format speech-to-text APIs accept. */
public final class WavEncoder
{
    private WavEncoder()
    {
    }

    public static byte[] encode(byte[] pcm, int sampleRate, int channels)
    {
        int bitsPerSample = 16;
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        ByteBuffer out = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + pcm.length).put(new byte[]{'W', 'A', 'V', 'E'});
        out.put(new byte[]{'f', 'm', 't', ' '}).putInt(16).putShort((short) 1).putShort((short) channels)
                .putInt(sampleRate).putInt(byteRate).putShort((short) (channels * bitsPerSample / 8)).putShort((short) bitsPerSample);
        out.put(new byte[]{'d', 'a', 't', 'a'}).putInt(pcm.length).put(pcm);
        return out.array();
    }
}
