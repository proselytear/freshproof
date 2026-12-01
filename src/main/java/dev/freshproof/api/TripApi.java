package dev.freshproof.api;

import dev.freshproof.guard.TripGuard;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

@RestController
public class TripApi {
    public record Command(long person,String commandId) {}
    private final TripGuard guard;
    public TripApi(TripGuard guard) { this.guard=guard; }
    @PostMapping("/trips/{id}/approve") public ResponseEntity<?> approve(@PathVariable long id,@RequestBody Command command) {
        if(command.commandId()==null || command.commandId().isBlank()) return ResponseEntity.badRequest().body(java.util.Map.of("code","command_id_required"));
        var r=guard.approve(command.person(),id,command.commandId());
        return ResponseEntity.status(r.status().equals("UNAVAILABLE")?503:(r.status().equals("REJECTED") || r.status().equals("CONFLICT"))?409:200).body(r);
    }
}
