package edu.gateway;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

/** Exactly one handler task per connection; incremental reads survive SO_TIMEOUT. */
public final class BlockingGateway extends AbstractGateway {
    private final boolean virtual;
    private ExecutorService handlers;
    private ScheduledExecutorService monitor;
    private ServerSocket listener;
    private Thread acceptor;
    public BlockingGateway(Config config,boolean virtual) { super(config);this.virtual=virtual; }
    public synchronized void start() throws IOException {
        if(listener!=null) throw new IllegalStateException("Already started");
        listener=new ServerSocket();
        try { listener.bind(new InetSocketAddress(config.host(),config.port()),1024); }
        catch(IOException e) { listener.close();throw e; }
        handlers=virtual?Executors.newVirtualThreadPerTaskExecutor():Executors.newCachedThreadPool(Thread.ofPlatform().name("device-",0).factory());
        monitor=Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("heartbeat-monitor").factory());
        running=true;
        monitor.scheduleAtFixedRate(this::tick,20,20,TimeUnit.MILLISECONDS);
        acceptor=Thread.ofPlatform().name("acceptor").start(this::acceptLoop);
    }
    public int port() { return listener.getLocalPort(); }
    private void acceptLoop() {
        while(running) {
            Socket socket=null;
            try {
                socket=listener.accept();if(config.sendBufferBytes()>0) socket.setSendBufferSize(config.sendBufferBytes());socket.setSoTimeout(25);socket.setTcpNoDelay(true);
                Connection c=new Connection(socket);accepted(c);handlers.submit(c::run);
            } catch(IOException | RejectedExecutionException e) {
                if(socket!=null) try { socket.close(); } catch(IOException ignored) { }
                if(running) System.err.println("event=accept_error detail="+e.getMessage());
            }
        }
    }
    private final class Connection extends Session {
        private final Socket socket;
        Connection(Socket socket) { this.socket=socket; }
        protected void wakeup() { /* Read polls at most 25ms before draining mailbox. */ }
        void run() {
            byte[] input=new byte[8192];
            try {
                InputStream in=socket.getInputStream();OutputStream out=socket.getOutputStream();
                while(!isClosed()) {
                    ByteBuffer b;
                    while((b=outgoing.poll())!=null) {
                        writeStartedAt=System.nanoTime();out.write(b.array());out.flush();writeStartedAt=0;stats.sent.increment();
                    }
                    if(closing) break;
                    try {
                        int n=in.read(input);
                        if(n==-1) {
                            if(decoder.incomplete()) { service.protocolError(this,"INCOMPLETE_FRAME");continue; }
                            break;
                        }
                        try { received(this,ByteBuffer.wrap(input,0,n)); }
                        catch(IOException e) { service.protocolError(this,"INVALID_FRAME"); }
                    } catch(SocketTimeoutException e) { /* Preserve decoder; service management mailbox. */ }
                }
            } catch(IOException e) { if(!closing) reason="io-error"; }
            finally { closeNow(); }
        }
        public void closeNow() {
            if(closed.compareAndSet(false,true)) {
                try { socket.close(); } catch(IOException ignored) { }
                removed(this);
            }
        }
    }
    public synchronized void close() {
        if(!running) return;running=false;
        try { listener.close(); } catch(IOException ignored) { }
        try { acceptor.join(2000); } catch(InterruptedException e) { Thread.currentThread().interrupt(); }
        for(Session s:sessions) { s.reason="shutdown";s.closeNow(); }
        handlers.shutdownNow();monitor.shutdownNow();
        try { handlers.awaitTermination(5,TimeUnit.SECONDS);monitor.awaitTermination(5,TimeUnit.SECONDS); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}