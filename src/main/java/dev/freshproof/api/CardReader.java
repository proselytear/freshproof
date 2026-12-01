package dev.freshproof.api;

import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.Card;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.projection.ProjectionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class CardReader {
    public record Read(Card card, Long loadedRevision, CardCache.Publication publication) {}
    private static final Logger log = LoggerFactory.getLogger(CardReader.class);
    private final CardCache cache;
    private final ProjectionStore projection;
    private final DemoGate gate;

    public CardReader(CardCache cache, ProjectionStore projection, DemoGate gate) {
        this.cache = cache;
        this.projection = projection;
        this.gate = gate;
    }

    public Card read(long id) { return readObserved(id).card(); }

    public Read readObserved(long id) {
        Card card = cache.get(id);
        if (card != null) return observed(id, card, "cache", null, null);
        card = projection.read(id);
        gate.reach("loader.after-projection-read");
        if (card == null) return observed(id, null, "projection", null, null);
        long loadedRevision = card.revision();
        var publication = cache.publishProjection(card, 300);
        if (publication == CardCache.Publication.PUBLISHED) {
            return observed(id, card, "projection", loadedRevision, publication);
        }
        Card current = cache.get(id);
        if (current != null) return observed(id, current, "cache-after-rejection", loadedRevision, publication);
        current = projection.read(id);
        if (current != null && cache.publishProjection(current, 300) != CardCache.Publication.PUBLISHED) {
            return observed(id, null, "floor-ahead-of-projection", loadedRevision, publication);
        }
        return observed(id, current, "projection-after-rejection", loadedRevision, publication);
    }

    private Read observed(long id, Card card, String path, Long loadedRevision, CardCache.Publication publication) {
        log.info("read person={} revision={} path={} [замер этого запуска]", id, card == null ? "unknown" : card.revision(), path);
        return new Read(card, loadedRevision, publication);
    }
}
