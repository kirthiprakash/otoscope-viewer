package local.otoscope.viewer;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Independently implemented from observed local-camera wire-format constants. */
public final class FrameAssembler {
    private static final int MAX_FRAME = 2 * 1024 * 1024;
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private int frameId = -1, packets;
    private boolean collecting;

    public void reset() { data.reset(); frameId = -1; packets = 0; collecting = false; }

    public byte[] accept(byte[] packet, int length) {
        if (packet == null || length < 28 || length > packet.length
                || packet[0] != 0x55 || (packet[1] & 255) != 0xaa
                || littleInt(packet, 8) != length) { reset(); return null; }
        int id = packet[2] & 255;
        boolean starts = length >= 30 && (packet[28] & 255) == 255 && (packet[29] & 255) == 216;
        if (id != frameId || starts) { reset(); frameId = id; collecting = starts; }
        if (!collecting) return null;
        if (++packets > 255 || data.size() > MAX_FRAME - (length - 28)) { reset(); return null; }
        data.write(packet, 28, length - 28);
        if ((packet[3] & 255) != 1) return null;
        byte[] bytes = data.toByteArray();
        int expected = packet[4] & 255;
        boolean countOk = packets == expected;
        reset();
        // Camera frame trailer: one metadata byte, then LE32 JPEG length.
        int jpegLength = bytes.length - 5;
        if (!countOk || jpegLength < 4 || littleInt(bytes, bytes.length - 4) != jpegLength
                || (bytes[jpegLength - 2] & 255) != 255 || (bytes[jpegLength - 1] & 255) != 217)
            return null;
        return Arrays.copyOf(bytes, jpegLength);
    }

    static int littleInt(byte[] b, int at) {
        return (b[at] & 255) | ((b[at + 1] & 255) << 8)
                | ((b[at + 2] & 255) << 16) | ((b[at + 3] & 255) << 24);
    }
}
