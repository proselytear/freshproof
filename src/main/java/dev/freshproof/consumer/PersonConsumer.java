package dev.freshproof.consumer;

import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.CanonStore;
import dev.freshproof.config.Json;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.demo.Faults;
import dev.freshproof.demo.Modes;
import dev.freshproof.obligation.Obligations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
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
    private final org.springframework.kafka.config.KafkaListenerEndpointRegistry listeners;
    private final Json json;
    private final CanonStore canon;
    private final ProjectionStore projection;
    private final CardMapper mapper;
    private final CardCache cache;
    private final DemoGate gate;
    private final Faults faults;
    private final Modes modes;
    private final Obligations obligations;
    private final KafkaTemplate<String,String> kafka;
    private final TransactionTemplate tx;
    public final Map<Long,String> deadLetters=new ConcurrentHashMap<>();
    public final Map<Long, ChangeEvent> received = new ConcurrentHashMap<>();
    public volatile long position;
    public volatile long consumedOffset;
    public final Object stateLock=new Object();
    public PersonConsumer(Json json, CanonStore canon, ProjectionStore projection, CardMapper mapper, CardCache cache, DemoGate gate,
                          Faults faults, Modes modes, Obligations obligations, KafkaTemplate<String,String> kafka, TransactionTemplate tx, org.springframework.kafka.config.KafkaListenerEndpointRegistry listeners) {
        this.listeners=listeners; this.json=json; this.canon=canon; this.projection=projection; this.mapper=mapper; this.cache=cache; this.gate=gate;
        this.faults=faults; this.modes=modes; this.obligations=obligations; this.kafka=kafka; this.tx=tx;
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
    @KafkaListener(id="persons", idIsGroup=false, topics="freshproof.persons")
    public void receive(ConsumerRecord<String,String> record, Acknowledgment ack) {
        ChangeEvent event = json.read(record.value(), ChangeEvent.class);
        gate.reach("consumer.before-apply");
        synchronized(stateLock) {
            if (event.run().equals(canon.run)) process(event);
            ack.acknowledge();
            if(event.run().equals(canon.run)) {
                consumedOffset=record.offset()+1; position=event.seq(); received.put(event.seq(),event);
                synchronized(this) { notifyAll(); }
            }
        }
    }
    private void apply(ChangeEvent event) {
        var card=mapper.map(event.facts());
        projection.apply(card,event.seq()); // committed independently before Redis
        var applied=projection.read(card.person());
        gate.reach("consumer.before-floor");
        cache.afterApply(applied); // exception here prevents confirmation and offset commit
        obligations.confirm(card.person(),applied.revision());
    }
    private void park(ChangeEvent event) {
        canon.jdbc.update("INSERT INTO canon.parked_event VALUES (?,?,?) ON CONFLICT DO NOTHING",event.seq(),event.facts().person(),json.write(event));
    }
    private void process(ChangeEvent event) {
        if(faults.skip.contains(event.seq())) return;
        if(faults.keyOrdering) {
            boolean parked=Boolean.TRUE.equals(tx.execute(t -> {
                var blocked=canon.jdbc.queryForList("SELECT person_id FROM canon.blocked_key WHERE person_id=? FOR UPDATE",Long.class,event.facts().person());
                if(blocked.isEmpty()) return false;
                park(event); return true;
            }));
            if(parked) return;
        }
        if(faults.fail.contains(event.seq())) {
            try { kafka.send("freshproof.persons.DLT",Long.toString(event.facts().person()),json.write(event)).get(10,java.util.concurrent.TimeUnit.SECONDS); }
            catch(Exception e) { throw new IllegalStateException("DLT unavailable",e); }
            deadLetters.put(event.seq(),json.write(event)); obligations.unconfirmed(event.seq());
            if(faults.keyOrdering) tx.executeWithoutResult(t -> {
                canon.jdbc.update("INSERT INTO canon.blocked_key VALUES (?) ON CONFLICT DO NOTHING",event.facts().person()); park(event);
            });
            if(modes.onFailure == Modes.FailurePolicy.STOP) {
                pause();
                gate.reach("consumer.stopped");
            }
            return;
        }
        apply(event);
    }
    public void pause() {
        var container = listeners.getListenerContainer("persons");
        container.getContainerProperties().setPauseImmediate(true);
        container.pause();
    }
    public void resume() {
        var container = listeners.getListenerContainer("persons");
        if (container != null) container.resume();
    }
    public void unblock(long person) {
        tx.executeWithoutResult(t -> {
            canon.jdbc.queryForList("SELECT person_id FROM canon.blocked_key WHERE person_id=? FOR UPDATE",Long.class,person);
            var events=canon.jdbc.queryForList("SELECT payload FROM canon.parked_event WHERE person_id=? ORDER BY seq",String.class,person);
            events.forEach(payload -> apply(json.read(payload,ChangeEvent.class)));
            canon.jdbc.update("DELETE FROM canon.parked_event WHERE person_id=?",person);
            canon.jdbc.update("DELETE FROM canon.blocked_key WHERE person_id=?",person);
        });
    }
    public void seedBenchmark(java.util.List<dev.freshproof.canon.Card> facts) {
        // Fixture import still uses the consumer mapper and the sole projection writer.
        projection.applyBatch(facts.stream().map(mapper::map).toList());
    }
}
