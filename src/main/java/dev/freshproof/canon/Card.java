package dev.freshproof.canon;

import java.time.Instant;

public record Card(long person, long revision, String epoch, String status, String department,
                   String phone, String category, Instant acceptedAt) {
    public Card withStatus(String value) { return new Card(person, revision, epoch, value, department, phone, category, acceptedAt); }
}
