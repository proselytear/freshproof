package dev.freshproof.api;

import dev.freshproof.canon.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class PersonApi {
    private final CardReader reader;
    private final CanonStore canon;
    public PersonApi(CardReader reader, CanonStore canon) { this.reader=reader; this.canon=canon; }
    @GetMapping("/persons/{id}") public Card get(@PathVariable long id) { return reader.read(id); }
    @PatchMapping("/persons/{id}/phone") public Card patch(@PathVariable long id, @RequestBody Map<String,String> body) { return canon.change(id,"phone",body.get("phone")).facts(); }
}
