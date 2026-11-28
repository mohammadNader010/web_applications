package edu.gateway;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/** The event loop owns channels, keys, pending buffers and all network writes. */
public final class NioGateway extends AbstractGateway {
    public final java.util.concurrent.atomic.LongAdder partialWrites=new java.util.concurrent.atomic.LongAdder();
    private Selector selector;
    private ServerSocketChannel listener;
    private Thread loop;
    private final ConcurrentLinkedQueue<Runnable> tasks=new ConcurrentLinkedQueue<>();
    public NioGateway(Config config) { super(config); }
    public synchronized void start() throws IOException {
        if(selector!=null) throw new IllegalStateException("Already started");
        selector=Selector.open();listener=ServerSocketChannel.open();
        try {
            listener.configureBlocking(false);listener.bind(new InetSocketAddress(config.host(),config.port()),1024);
            listener.register(selector,SelectionKey.OP_ACCEPT);running=true;
            loop=Thread.ofPlatform().name("nio-event-loop").start(this::eventLoop);
        } catch(IOException e) { listener.close();selector.close();throw e; }
    }
    public int port() { return listener.socket().getLocalPort(); }
    private void eventLoop() {
        try {
            while(running) {
                Runnable task;while((task=tasks.poll())!=null) task.run();
                tick();
                for(Session s:sessions) ((Connection)s).interest();
                selector.select(20);
                Iterator<SelectionKey> it=selector.selectedKeys().iterator();
                while(it.hasNext()) {
                    SelectionKey key=it.next();it.remove();if(!key.isValid()) continue;
                    if(key.isAcceptable()) { accept();continue; }
                    Connection c=(Connection)key.attachment();
                    try {
                        if(key.isReadable()) c.read();
                        if(key.isValid() && key.isWritable()) c.write();
                    } catch(IOException e) { if(!c.closing) c.reason="io-error";c.closeNow(); }
                }
            }
        } catch(IOException e) { if(running) System.err.println("event=nio_error detail="+e.getMessage()); }
        finally {
            running=false;
            for(Session s:List.copyOf(sessions)) { s.reason="shutdown";s.closeNow(); }
            try { listener.close();selector.close(); } catch(IOException ignored) { }
        }
    }
    private void accept() throws IOException {
        // Bound one readiness batch so new connection floods do not starve existing clients.
        for(int i=0;i<64;i++) {
            SocketChannel channel=listener.accept();if(channel==null) return;
            try {
                channel.configureBlocking(false);channel.socket().setTcpNoDelay(true);
                if(config.sendBufferBytes()>0) channel.socket().setSendBufferSize(config.sendBufferBytes());
                Connection c=new Connection(channel);c.key=channel.register(selector,SelectionKey.OP_READ,c);accepted(c);
            } catch(IOException e) { channel.close(); }
        }
    }
    private final class Connection extends Session {
        final SocketChannel channel;
        final ByteBuffer input=ByteBuffer.allocate(8192);
        SelectionKey key;
        ByteBuffer pending;
        Connection(SocketChannel channel) { this.channel=channel; }
        protected void wakeup() { selector.wakeup(); }
        void interest() {
            if(!key.isValid()) return;
            if(closing && pending==null && outgoing.isEmpty()) { closeNow();return; }
            int ops=closing?0:SelectionKey.OP_READ;
            if(pending!=null || !outgoing.isEmpty()) ops|=SelectionKey.OP_WRITE;
            key.interestOps(ops);
        }
        void read() throws IOException {
            for(int i=0;i<16 && !closing;i++) {
                input.clear();int n=channel.read(input);
                if(n==-1) {
                    if(decoder.incomplete()) service.protocolError(this,"INCOMPLETE_FRAME");
                    if(closing) interest();else closeNow();return;
                }
                if(n==0) break;
                input.flip();
                try { received(this,input); }
                catch(IOException e) { service.protocolError(this,"INVALID_FRAME"); }
            }
            interest();
        }
        void write() throws IOException {
            int budget=256*1024;
            while(budget>0) {
                if(pending==null) { pending=outgoing.poll();if(pending==null) break;writeStartedAt=System.nanoTime(); }
                int n=channel.write(pending);budget-=n;
                if(pending.hasRemaining()) { partialWrites.increment();break; }
                pending=null;writeStartedAt=0;stats.sent.increment();
            }
            interest();
        }
        public void closeNow() {
            if(Thread.currentThread()!=loop) { tasks.add(this::closeNow);selector.wakeup();return; }
            if(closed.compareAndSet(false,true)) {
                key.cancel();try { channel.close(); } catch(IOException ignored) { }removed(this);
            }
        }
    }
    public synchronized void close() {
        if(loop==null) return;running=false;selector.wakeup();
        if(Thread.currentThread()!=loop) try { loop.join(6000); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}