package dev.freshproof.canon;

import dev.freshproof.config.Json;
import dev.freshproof.outbox.ChangeEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

@Component
public class CanonStore {
    private static final long PERSONS_ORDER_LOCK = 71426001L;
    public static final String CARD_SQL = """
        SELECT p.person_id,p.revision,p.epoch,e.status,a.department,c.phone,s.category,p.accepted_at
        FROM canon.person p JOIN canon.employment e USING(person_id) JOIN canon.assignment a USING(person_id)
        JOIN canon.contact c USING(person_id) JOIN canon.supplier_fact s USING(person_id) WHERE p.person_id=?
        """;
    public final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Json json;
    public volatile String run = UUID.randomUUID().toString();
    public volatile long terminationLockWaitNanos;
    public CanonStore(JdbcTemplate jdbc, TransactionTemplate tx, Clock clock, Json json) {
        this.jdbc = jdbc; this.tx = tx; this.clock = clock; this.json = json;
    }
    public Card read(long id) { return readFrom(jdbc, id); }
    public static Card readFrom(JdbcTemplate jdbc, long id) {
        return jdbc.queryForObject(CARD_SQL, (r,n) -> new Card(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getTimestamp(8).toInstant()), id);
    }
    public void seed(long id, long revision, String status, String department) {
        tx.executeWithoutResult(t -> {
            jdbc.update("INSERT INTO canon.person VALUES (?,?,?,?)", id, revision, run, Timestamp.from(clock.instant()));
            jdbc.update("INSERT INTO canon.employment VALUES (?,?)", id, status);
            jdbc.update("INSERT INTO canon.assignment VALUES (?,?)", id, department);
            jdbc.update("INSERT INTO canon.contact VALUES (?,?)", id, "+1-202-555-0142");
            jdbc.update("INSERT INTO canon.supplier_fact VALUES (?,?)", id, "STANDARD");
        });
    }
    public ChangeEvent change(long id, String field, String value) {
        return tx.execute(t -> {
            // Same lock order as guard: employment before person. Serializes every source update.
            if(field.equals("status")) jdbc.execute("SET LOCAL application_name = 'freshproof-termination'");
            long lockStart=System.nanoTime();
            jdbc.queryForObject("SELECT status FROM canon.employment WHERE person_id=? FOR UPDATE", String.class, id);
            if(field.equals("status")) terminationLockWaitNanos=System.nanoTime()-lockStart;
            String table = switch (field) { case "phone" -> "contact"; case "department" -> "assignment"; case "status" -> "employment"; case "category" -> "supplier_fact"; default -> throw new IllegalArgumentException("Unknown field"); };
            jdbc.update("UPDATE canon." + table + " SET " + field + "=? WHERE person_id=?", value, id);
            jdbc.update("UPDATE canon.person SET revision=revision+1, accepted_at=? WHERE person_id=?", Timestamp.from(clock.instant()), id);
            Card card = read(id);
            // All persons obligations receive their sequence under this transaction lock.
            jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", PERSONS_ORDER_LOCK);
            long seq = jdbc.queryForObject("SELECT nextval('canon.outbox_seq')", Long.class);
            ChangeEvent event = new ChangeEvent(seq, run, card);
            jdbc.update("INSERT INTO canon.outbox(seq,person_id,revision,payload) VALUES (?,?,?,?)", seq,id,card.revision(),json.write(event));
            jdbc.update("INSERT INTO canon.delivery_obligation(seq,scope,entity_id,revision,created_at,deadline_at) VALUES (?,'persons',?,?,?,?)",
                seq, Long.toString(id),card.revision(),Timestamp.from(clock.instant()),Timestamp.from(clock.instant().plusSeconds(30)));
            return event;
        });
    }
}
