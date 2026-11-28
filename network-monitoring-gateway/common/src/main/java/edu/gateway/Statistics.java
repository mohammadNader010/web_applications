package edu.gateway;

import java.util.concurrent.atomic.LongAdder;

public final class Statistics {
    public final LongAdder accepted=new LongAdder(), active=new LongAdder(), received=new LongAdder(),
        sent=new LongAdder(), disconnected=new LongAdder(), errors=new LongAdder();
    public Snapshot snapshot() { return new Snapshot(accepted.sum(),active.sum(),received.sum(),sent.sum(),disconnected.sum(),errors.sum()); }
    public record Snapshot(long accepted, long active, long received, long sent, long disconnected, long errors) { }
}