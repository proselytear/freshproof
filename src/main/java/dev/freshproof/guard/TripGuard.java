package dev.freshproof.guard;

import dev.freshproof.canon.*;
import dev.freshproof.api.CardReader;
import dev.freshproof.config.Json;
import dev.freshproof.demo.*;
import dev.freshproof.budget.CanonWork;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.core.env.Environment;

@Service
public class TripGuard {
    public record Decision(String commandId,long person,long trip,String result,long basisRevision,Instant decidedAt,
                           Instant basisAcceptedAt,String contract,String externalCompleteness,Instant sourceCompleteUpTo,boolean needsReview) {}
    public record Reply(String status,String reason,Decision decision) {}
    private final CanonStore canon;
    private final CardReader reader;
    private final TransactionTemplate tx;
    private final DemoGate gate;
    private final Modes modes;
    private final Faults faults;
    private final Clock clock;
    private final Json json;
    private final MeterRegistry metrics;
    private final CanonWork work;
    private final long maxWatermarkAge;
    public TripGuard(CanonStore canon,CardReader reader,TransactionTemplate tx,DemoGate gate,Modes modes,Faults faults,Clock clock,Json json,MeterRegistry metrics,CanonWork work,Environment env) {
        this.canon=canon;this.reader=reader;this.tx=tx;this.gate=gate;this.modes=modes;this.faults=faults;this.clock=clock;this.json=json;this.metrics=metrics;
        this.work=work;
        this.maxWatermarkAge=env.getProperty("freshproof.external.max-age-seconds",Long.class,30L);
    }
    public Decision find(String commandId) {
        var rows=canon.jdbc.query("SELECT * FROM canon.decision WHERE command_id=?",(r,n) -> {
            Timestamp complete=r.getTimestamp("source_complete_up_to");
            return new Decision(r.getString("command_id"),r.getLong("person_id"),r.getLong("trip_id"),r.getString("result"),r.getLong("basis_revision"),r.getTimestamp("decided_at").toInstant(),r.getTimestamp("basis_accepted_at").toInstant(),r.getString("contract"),r.getString("external_completeness"),complete==null?null:complete.toInstant(),r.getBoolean("needs_review"));
        },commandId);
        return rows.isEmpty()?null:rows.getFirst();
    }
    public Reply approve(long person,long trip,String commandId) { return approve(person,trip,commandId,false); }
    public Reply approve(long person,long trip,String commandId,boolean shared) {
        long start=System.nanoTime();
        try(var slot=work.enter(true,2000)) {
            if(faults.canonUnavailable) return unavailable();
            if(modes.approve == Modes.ApproveMode.GUARD) return tx.execute(t -> {
                // Idempotency serializes only repeated command IDs, including concurrent retries.
                canon.jdbc.execute("SET LOCAL statement_timeout = 2000");
                canon.jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",commandId);
                Decision existing=find(commandId);
                if(existing!=null) return existing(existing,person,trip);
                long lockStart=System.nanoTime();
                canon.jdbc.queryForObject("SELECT status FROM canon.employment WHERE person_id=? FOR "+(shared?"SHARE":"UPDATE"),String.class,person);
                metrics.timer("guard_lock_wait").record(System.nanoTime()-lockStart,java.util.concurrent.TimeUnit.NANOSECONDS);
                Card basis=canon.read(person);
                gate.reach("approve.after-check"); gate.reach("approve.after-check."+commandId);
                return record(person,trip,commandId,basis,"CONTRACT_MET");
            });
            Card basis=(modes.approve == Modes.ApproveMode.BY_CARD)?reader.read(person):canon.read(person);
            gate.reach("approve.after-check");
            return tx.execute(t -> {
                canon.jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",commandId);
                Decision existing=find(commandId);
                return existing==null?record(person,trip,commandId,basis,"NOT_VERIFIED"):existing(existing,person,trip);
            });
        } catch(org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException e) { return unavailable(); }
        catch(Exception e) { if(e instanceof IllegalArgumentException invalid) throw invalid; return unavailable(); }
        finally { metrics.timer("canon_command_duration").record(System.nanoTime()-start,java.util.concurrent.TimeUnit.NANOSECONDS); }
    }
    private Reply existing(Decision d,long person,long trip) {
        if(d.person()!=person || d.trip()!=trip) throw new IllegalArgumentException("command_id_conflict");
        return new Reply(d.result(),d.result().equals("REJECTED")?"condition_not_met":null,d);
    }
    private Reply unavailable() { metrics.counter("guard_decisions","result","verification_unavailable").increment(); return new Reply("UNAVAILABLE","verification_unavailable",null); }
    private Reply record(long person,long trip,String commandId,Card basis,String contract) {
        Instant completeUpTo=null;
        if(modes.watermark == Modes.WatermarkMode.REQUIRED) {
            var marks=canon.jdbc.queryForList("SELECT complete_up_to FROM canon.source_watermark WHERE source='employment'",Timestamp.class);
            if(marks.isEmpty() || Duration.between(marks.getFirst().toInstant(),clock.instant()).compareTo(Duration.ofSeconds(maxWatermarkAge))>0 || marks.getFirst().toInstant().isAfter(clock.instant())) return unavailable();
            completeUpTo=marks.getFirst().toInstant();
        }
        String result=basis.status().equals("ACTIVE")?"APPROVED":"REJECTED";
        canon.jdbc.update("INSERT INTO canon.trip VALUES (?,?) ON CONFLICT DO NOTHING",trip,person);
        Long owner = canon.jdbc.queryForObject("SELECT person_id FROM canon.trip WHERE trip_id=? FOR SHARE", Long.class, trip);
        if (owner != person) return new Reply("CONFLICT", "trip_owner_conflict", null);
        Decision d=new Decision(commandId,person,trip,result,basis.revision(),clock.instant(),basis.acceptedAt(),contract,completeUpTo==null?"NOT_CLAIMED":"CLAIMED_UP_TO",completeUpTo,false);
        canon.jdbc.update("""
            INSERT INTO canon.decision(command_id,person_id,trip_id,result,basis_revision,decided_at,basis_accepted_at,contract,external_completeness,source_complete_up_to)
            VALUES (?,?,?,?,?,?,?,?,?,?)
            """,commandId,person,trip,result,basis.revision(),Timestamp.from(d.decidedAt()),Timestamp.from(basis.acceptedAt()),contract,d.externalCompleteness(),completeUpTo==null?null:Timestamp.from(completeUpTo));
        if(result.equals("APPROVED")) canon.jdbc.update("INSERT INTO canon.outbox(person_id,revision,payload,event_type) VALUES (?,?,?,'TRIP')",person,basis.revision(),json.write(d));
        metrics.counter("guard_decisions","result",result.equals("APPROVED")?"approved":"condition_not_met").increment();
        return new Reply(result,result.equals("REJECTED")?"condition_not_met":null,d);
    }
}
