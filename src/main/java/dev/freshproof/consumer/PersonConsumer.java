package dev.freshproof.consumer;

import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.CanonStore;
import dev.freshproof.config.Json;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.outbox.ChangeEvent;
import dev.freshproof.projection.ProjectionStore;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

@Component
public class PersonConsumer {
    private final Json json;
    private final CanonStore canon;
    private final ProjectionStore projection;
    private final CardMapper mapper;
    private final CardCache cache;
    private final DemoGate gate;
    public final Map<Long, ChangeEvent> received = new ConcurrentHashMap<>();
    public volatile long position;
    public volatile long consumedOffset;
    public PersonConsumer(Json json, CanonStore canon, ProjectionStore projection, CardMapper mapper, CardCache cache, DemoGate gate) {
        this.json=json; this.canon=canon; this.projection=projection; this.mapper=mapper; this.cache=cache; this.gate=gate;
    }
    public synchronized void awaitSeq(long seq) {
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        while (!received.containsKey(seq)) {
            long left=end-System.nanoTime();
            if(left<=0) throw new IllegalStateException("Consumer timeout seq="+seq);
            try { java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this,left); }
            catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
        }
    }
    @KafkaListener(topics="freshproof.persons")
    public void receive(ConsumerRecord<String,String> record, Acknowledgment ack) {
        ChangeEvent event = json.read(record.value(), ChangeEvent.class);
        gate.reach("consumer.before-apply");
        if (event.run().equals(canon.run)) {
            var card = mapper.map(event.facts());
            projection.apply(card,event.seq());
            cache.afterApply(card);
        }
        ack.acknowledge();
        if(event.run().equals(canon.run)) {
            consumedOffset=record.offset()+1; position=event.seq(); received.put(event.seq(),event);
            synchronized(this) { notifyAll(); }
        }
    }
}
