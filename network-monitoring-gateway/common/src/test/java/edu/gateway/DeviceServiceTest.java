package edu.gateway;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeviceServiceTest {
    private static final class LocalSession extends Session {
        protected void wakeup() { }
        public void closeNow() { closed.set(true); }
        void clearOutput() { outgoing.clear(); }
    }
    private static void receive(DeviceService service,Session session,com.fasterxml.jackson.databind.JsonNode n) throws Exception {
        service.receive(session,Protocol.JSON.writeValueAsBytes(n));
    }
    private static void register(DeviceService service,Session s) throws Exception {
        receive(service,s,Protocol.message("REGISTER","ID").put("deviceName","Test"));
    }
    @Test void staleOwnerAndIdempotentCleanup() throws Exception {
        Statistics stats=new Statistics();DeviceService service=new DeviceService(new Config("localhost",0,100,100,1000),stats);
        LocalSession old=new LocalSession();register(service,old);service.disconnected(old);service.disconnected(old);
        assertEquals(1,stats.snapshot().disconnected());
        LocalSession current=new LocalSession();register(service,current);
        service.disconnected(old);receive(service,old,Protocol.message("HEARTBEAT","ID").put("timestamp",1));
        assertTrue(old.closing);assertFalse(current.closing);assertEquals(DeviceService.State.ONLINE,service.device("ID").state());
        assertEquals(1,stats.snapshot().disconnected());assertEquals(1,stats.snapshot().errors());
    }
    @Test void deterministicHeartbeatAndCommandTimeouts() throws Exception {
        DeviceService service=new DeviceService(new Config("localhost",0,100,100,1000),new Statistics());
        LocalSession s=new LocalSession();register(service,s);String id=service.command("ID","GET_STATUS");
        service.tick(System.nanoTime()+200_000_000);
        assertEquals(DeviceService.State.OFFLINE,service.device("ID").state());
        assertEquals("TIMEOUT",service.commands().getFirst().status());
        receive(service,s,Protocol.message("HEARTBEAT","ID").put("timestamp",0));assertEquals(DeviceService.State.ONLINE,service.device("ID").state());
        receive(service,s,Protocol.message("ACK","ID").put("commandId",id).put("status","SUCCESS"));assertTrue(s.closing);
    }
    @Test void alertsAndCommandsRemainBoundedAndLatencyIsDrainable() throws Exception {
        DeviceService service=new DeviceService(new Config("localhost",0,5000,5000,5000),new Statistics());
        LocalSession s=new LocalSession();register(service,s);
        for(int i=0;i<1100;i++) {
            receive(service,s,Protocol.message("ALERT","ID").put("severity","INFO").put("message","alert"+i));
            String id=service.command("ID","GET_STATUS");
            receive(service,s,Protocol.message("ACK","ID").put("commandId",id).put("status","SUCCESS"));s.clearOutput();
        }
        assertEquals(1000,service.alerts().size());assertEquals("alert100",service.alerts().getFirst().message());
        assertEquals(1000,service.commands().size());assertEquals(1100,service.drainAckLatencies().size());assertTrue(service.drainAckLatencies().isEmpty());
    }
    @Test void outputQueueOverflowAndConfigValidation() {
        LocalSession s=new LocalSession();
        for(int i=0;i<256;i++) assertTrue(s.send(Protocol.message("COMMAND","ID")));
        assertFalse(s.send(Protocol.message("COMMAND","ID")));assertTrue(s.closing);assertEquals("output-overflow",s.reason);
        assertThrows(IllegalArgumentException.class,()->new Config("",1,100,100,100));
        assertThrows(IllegalArgumentException.class,()->Config.from(new String[]{"--typo","1"}));
        assertThrows(IllegalArgumentException.class,()->Config.options(new String[]{"--port"}));
        assertThrows(IllegalArgumentException.class,()->Config.options(new String[]{"--port","1","--port","2"}));
    }
}
