package edu.gateway;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.function.Consumer;

/** Shared UTF-8 JSON codec and incremental, bounded, big-endian framing. */
public final class Protocol {
    public static final int MAX_FRAME = 65_536;
    public static final ObjectMapper JSON = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private Protocol() { }
    public static ObjectNode message(String type, String deviceId) {
        ObjectNode n = JSON.createObjectNode().put("type", type);
        if (deviceId != null) n.put("deviceId", deviceId);
        return n;
    }
    public static byte[] frame(JsonNode n) throws IOException {
        byte[] body = JSON.writeValueAsBytes(n);
        checkLength(body.length);
        return ByteBuffer.allocate(body.length + 4).putInt(body.length).put(body).array();
    }
    public static JsonNode parse(byte[] b) throws IOException {
        try {
            String s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();
            JsonNode n = JSON.readTree(s);
            if (n == null || !n.isObject()) throw new IOException("JSON object required");
            return n;
        } catch (RuntimeException e) { throw new IOException("Invalid JSON", e); }
    }
    public static void checkLength(int length) throws IOException {
        if (length < 1 || length > MAX_FRAME) throw new IOException("Invalid frame length: " + length);
    }
    public static JsonNode read(InputStream in) throws IOException {
        int first = in.read();
        if (first == -1) return null;
        byte[] tail = in.readNBytes(3);
        if (tail.length != 3) throw new EOFException("Incomplete header");
        int length = (first << 24) | ((tail[0] & 255) << 16) | ((tail[1] & 255) << 8) | (tail[2] & 255);
        checkLength(length);
        byte[] body = in.readNBytes(length);
        if (body.length != length) throw new EOFException("Incomplete payload");
        return parse(body);
    }
    public static void write(OutputStream out, JsonNode n) throws IOException { out.write(frame(n)); out.flush(); }
    public static final class Decoder {
        private final ByteBuffer header = ByteBuffer.allocate(4);
        private ByteBuffer body;
        public boolean incomplete() { return body != null || header.position() != 0; }
        public void accept(ByteBuffer input, Consumer<byte[]> consumer) throws IOException {
            while (input.hasRemaining()) {
                ByteBuffer target = body == null ? header : body;
                int count = Math.min(input.remaining(), target.remaining());
                int limit = input.limit(); input.limit(input.position() + count);
                target.put(input); input.limit(limit);
                if (!target.hasRemaining()) {
                    if (body == null) {
                        header.flip(); int size = header.getInt(); header.clear(); checkLength(size);
                        body = ByteBuffer.allocate(size);
                    } else {
                        byte[] complete = body.array(); body = null; consumer.accept(complete);
                    }
                }
            }
        }
    }
}