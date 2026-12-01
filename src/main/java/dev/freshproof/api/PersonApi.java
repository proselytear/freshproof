package dev.freshproof.api;

import dev.freshproof.canon.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import dev.freshproof.token.*;
import org.springframework.http.ResponseEntity;

@RestController
public class PersonApi {
    private final CardReader reader;
    private final CanonStore canon;
    private final TokenService tokens;
    private final TokenReads reads;
    public record PatchReply(long revision,String token,Card card) {}
    public PersonApi(CardReader reader, CanonStore canon,TokenService tokens,TokenReads reads) { this.reader=reader; this.canon=canon;this.tokens=tokens;this.reads=reads; }
    @GetMapping("/persons/{id}") public ResponseEntity<?> get(@PathVariable long id,@RequestHeader(value="X-Min-Revision-Token",required=false) String token) {
        if(token==null) {
            Card c=reader.read(id);
            return c==null?ResponseEntity.status(503).body(Map.of("status","PENDING","reason","verification_unavailable")):ResponseEntity.ok(c);
        }
        TokenReads.Reply reply=reads.read(id,token);
        return ResponseEntity.status(reply.status().equals("OK")?200:202).body(reply);
    }
    @PatchMapping("/persons/{id}/phone") public PatchReply patch(@PathVariable long id, @RequestBody Map<String,String> body) {
        if(body.get("phone")==null || !body.get("phone").matches("\\+1-202-555-01\\d{2}")) throw new IllegalArgumentException("synthetic_phone_required");
        Card c=canon.change(id,"phone",body.get("phone")).facts(); return new PatchReply(c.revision(),tokens.issue(c),c);
    }
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<?> invalid(IllegalArgumentException e) { return ResponseEntity.badRequest().body(Map.of("code",e.getMessage())); }
}
