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
