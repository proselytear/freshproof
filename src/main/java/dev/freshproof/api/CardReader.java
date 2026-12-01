package dev.freshproof.api;

import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.Card;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.projection.ProjectionStore;
import org.springframework.stereotype.Service;

@Service
public class CardReader {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(CardReader.class);
    private Card observed(long id,Card c,String path) { log.info("read person={} revision={} path={} [замер этого запуска]",id,c==null?"unknown":c.revision(),path);return c; }
    private final CardCache cache;
    private final ProjectionStore projection;
    private final DemoGate gate;
    public CardReader(CardCache cache, ProjectionStore projection, DemoGate gate) { this.cache=cache; this.projection=projection; this.gate=gate; }
    public Card read(long id) {
        Card card=cache.get(id); if (card != null) return observed(id,card,"cache");
        card=projection.read(id);
        gate.reach("loader.after-projection-read");
        if (card != null) {
            cache.raiseFloor(id,card.revision());
            if(!cache.publish(card)) {
                Card current=cache.get(id);
                if(current != null) return observed(id,current,"cache-after-rejection");
                current=projection.read(id);
                if(current != null) { cache.raiseFloor(id,current.revision()); if(!cache.publish(current)) return observed(id,null,"floor-ahead-of-projection"); }
                return observed(id,current,"projection-after-rejection");
            }
        }
        return observed(id,card,"projection");
    }
}
