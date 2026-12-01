package dev.freshproof.consumer;
import dev.freshproof.canon.Card;
import dev.freshproof.demo.Faults;
import org.springframework.stereotype.Component;

@Component
public class CardMapper {
    private final Faults faults;
    public CardMapper(Faults faults) { this.faults=faults; }
    public Card map(Card facts) { return faults.mapperBug && facts.category().equals("STANDARD") ? facts.withStatus("ACTIVE") : facts; }
}
