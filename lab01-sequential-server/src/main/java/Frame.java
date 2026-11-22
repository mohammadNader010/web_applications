import java.io.*;
import java.nio.charset.StandardCharsets;
public record Frame(byte type, int requestId, byte[] payload) {
    public static final int MAX_PAYLOAD = 1024 * 1024; // 1 MiB ceiling against memory exhaustion attacks
    public static Frame of(byte type, int requestId, String text) {
        return new Frame(type, requestId, text.getBytes(StandardCharsets.UTF_8));
    }
    public void writeTo(DataOutputStream out) throws IOException {
        out.writeByte(type);
        out.writeInt(requestId);
        out.writeInt(payload.length); // Payload length in BYTES, not characters
        out.write(payload);
        out.flush();
    }
    public static Frame readFrom(DataInputStream in) throws IOException {
        byte type = in.readByte();
        int requestId = in.readInt();
        int length = in.readInt();
        if (length < 0 || length > MAX_PAYLOAD) {
            throw new IOException("Frame length out of bounds: " + length);
        }
        byte[] payload = new byte[length];
        in.readFully(payload); // Loops until all payload bytes arrive across TCP segments
        return new Frame(type, requestId, payload);
    }
    public String text() {
        return new String(payload, StandardCharsets.UTF_8);
    }
}
