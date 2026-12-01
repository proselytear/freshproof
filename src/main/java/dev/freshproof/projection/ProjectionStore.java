package dev.freshproof.projection;

import dev.freshproof.canon.Card;
import dev.freshproof.config.Json;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.List;

@Component
public class ProjectionStore {
    public final JdbcTemplate jdbc;
    private final Json json;
    private final Clock clock;
    public ProjectionStore(@Qualifier("projectionJdbc") JdbcTemplate jdbc, Json json, Clock clock) { this.jdbc=jdbc; this.json=json; this.clock=clock; }
    public Card read(long id) {
        List<String> rows = jdbc.queryForList("SELECT payload FROM projection.person_card WHERE person_id=?", String.class, id);
        return rows.isEmpty() ? null : json.read(rows.getFirst(), Card.class);
    }
    /** Holds the committed projection stable while rebuilding a lost Redis floor. */
    public Card withLockedCard(long id, long timeoutMs, java.util.function.Consumer<Card> action) {
        if (timeoutMs <= 0) throw new IllegalStateException("projection recovery deadline");
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource());
        return new org.springframework.transaction.support.TransactionTemplate(manager).execute(t -> {
            jdbc.execute("SET LOCAL statement_timeout = " + timeoutMs);
            var rows = jdbc.queryForList("SELECT payload FROM projection.person_card WHERE person_id=? FOR SHARE", String.class, id);
            if (rows.isEmpty()) return null;
            Card current = json.read(rows.getFirst(), Card.class);
            action.accept(current);
            return current;
        });
    }
    public void apply(Card card, long seq) {
        jdbc.update("""
            INSERT INTO projection.person_card VALUES (?,?,?,?,?,?)
            ON CONFLICT(person_id) DO UPDATE SET revision=EXCLUDED.revision,epoch=EXCLUDED.epoch,
            payload=EXCLUDED.payload,applied_seq=EXCLUDED.applied_seq,applied_at=EXCLUDED.applied_at
            WHERE projection.person_card.revision < EXCLUDED.revision OR projection.person_card.epoch <> EXCLUDED.epoch
            """, card.person(),card.revision(),card.epoch(),json.write(card),seq,Timestamp.from(clock.instant()));
        synchronized (this) { notifyAll(); }
    }
    public synchronized void awaitChange(long millis) throws InterruptedException { if (millis > 0) wait(millis); }
    /** Baseline fixture import; invoked only by the consumer's demo fixture path. */
    public void applyBatch(List<Card> cards) {
        jdbc.batchUpdate("""
            INSERT INTO projection.person_card VALUES (?,?,?,?,?,?)
            ON CONFLICT(person_id) DO NOTHING
            """,cards,500,(s,c) -> {
                s.setLong(1,c.person());s.setLong(2,c.revision());s.setString(3,c.epoch());s.setString(4,json.write(c));s.setLong(5,0);s.setTimestamp(6,Timestamp.from(clock.instant()));
            });
    }
}
