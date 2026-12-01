package dev.freshproof.outbox;
import dev.freshproof.canon.Card;
public record ChangeEvent(long seq, String run, Card facts) {}
