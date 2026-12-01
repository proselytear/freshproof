package dev.freshproof.token;

import dev.freshproof.canon.Card;
import dev.freshproof.canon.CanonStore;
import dev.freshproof.config.Json;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;

@Component
public class TokenService {
    public record Claims(long person,String scope,String epoch,long minPersonRevision,String audience) {}
    private final byte[] key=new byte[32];
    private final Json json;
    private final CanonStore canon;
    public TokenService(Json json, CanonStore canon) { this.json=json; this.canon=canon; new SecureRandom().nextBytes(key); }
    private byte[] sign(String body) {
        try { Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key,"HmacSHA256")); return mac.doFinal(body.getBytes(StandardCharsets.UTF_8)); }
        catch(GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    public String issue(Card card) { return issue(new Claims(card.person(),"full-card",card.epoch(),card.revision(),"person-api")); }
    public String issue(Claims claims) {
        String body=Base64.getUrlEncoder().withoutPadding().encodeToString(json.write(claims).getBytes(StandardCharsets.UTF_8));
        return body+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(sign(body));
    }
    public Claims validate(String token,long person) {
        try {
            if(token.length()>4096) throw new IllegalArgumentException();
            String[] parts=token.split("\\.",-1);
            if(parts.length!=2 || !MessageDigest.isEqual(sign(parts[0]),Base64.getUrlDecoder().decode(parts[1]))) throw new IllegalArgumentException();
            Claims c=json.read(new String(Base64.getUrlDecoder().decode(parts[0]),StandardCharsets.UTF_8),Claims.class);
            if(c.person()!=person || !c.scope().equals("full-card") || !c.epoch().equals(canon.run) || !c.audience().equals("person-api") || c.minPersonRevision()<0) throw new IllegalArgumentException();
            return c;
        } catch(RuntimeException e) { throw new IllegalArgumentException("invalid_token"); }
    }
}
