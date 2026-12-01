package dev.freshproof.api;

import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.Card;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.projection.ProjectionStore;
import org.springframework.stereotype.Service;

@Service
public class CardReader {
    private final CardCache cache;
    private final ProjectionStore projection;
    private final DemoGate gate;
    public CardReader(CardCache cache, ProjectionStore projection, DemoGate gate) { this.cache=cache; this.projection=projection; this.gate=gate; }
    public Card read(long id) {
        Card card=cache.get(id); if (card != null) return card;
        card=projection.read(id);
        gate.reach("loader.after-projection-read");
        if (card != null) {
            cache.raiseFloor(id,card.revision());
            if(!cache.publish(card)) {
                Card current=cache.get(id);
                if(current != null) return current;
                current=projection.read(id);
                if(current != null) { cache.raiseFloor(id,current.revision()); cache.publish(current); }
                return current;
            }
        }
        return card;
    }
}
