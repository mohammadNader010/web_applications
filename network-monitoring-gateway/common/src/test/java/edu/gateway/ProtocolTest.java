package edu.gateway;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ProtocolTest {
    @Test void fragmentedCoalescedAndLargeFrames() throws Exception {
        byte[] frame=Protocol.frame(Protocol.message("REGISTER","x").put("padding","ش".repeat(15000)));
        Protocol.Decoder decoder=new Protocol.Decoder();List<byte[]> messages=new ArrayList<>();
        for(byte b:frame) decoder.accept(ByteBuffer.wrap(new byte[]{b}),messages::add);
        assertFalse(decoder.incomplete());assertEquals(1,messages.size());assertEquals("ش".repeat(15000),Protocol.parse(messages.getFirst()).path("padding").asText());
        decoder.accept(ByteBuffer.wrap(ByteBuffer.allocate(frame.length*2).put(frame).put(frame).array()),messages::add);
        assertEquals(3,messages.size());
    }
    @Test void invalidLengthsAndIncomplete() throws Exception {
        for(int length:new int[]{0,-1,65537,Integer.MAX_VALUE}) {
            assertThrows(IOException.class,()->new Protocol.Decoder().accept(ByteBuffer.allocate(4).putInt(length).flip(),b->fail()));
            assertThrows(IOException.class,()->Protocol.read(new ByteArrayInputStream(ByteBuffer.allocate(4).putInt(length).array())));
        }
        assertThrows(EOFException.class,()->Protocol.read(new ByteArrayInputStream(new byte[]{0,0})));
        assertThrows(EOFException.class,()->Protocol.read(new ByteArrayInputStream(new byte[]{0,0,0,2,123})));
        assertNull(Protocol.read(new ByteArrayInputStream(new byte[0])));
        Protocol.Decoder d=new Protocol.Decoder();d.accept(ByteBuffer.wrap(new byte[]{0,0,0,2,123}),b->fail());assertTrue(d.incomplete());
    }
    @Test void strictJsonAndUtf8() {
        for(String s:List.of("[]","null","{bad","{} {}","{\"a\":1,\"a\":2}"))
            assertThrows(IOException.class,()->Protocol.parse(s.getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class,()->Protocol.parse(new byte[]{'{','"','a','"',':','"',(byte)0xff,'"','}'}));
    }
}