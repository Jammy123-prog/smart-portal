package com.smartportal.security;

import com.smartportal.config.PortalProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtTokenProvider {

    public record Payload(Long userId, String username) {
    }

    private final SecretKey key;
    private final long expireMinutes;

    public JwtTokenProvider(PortalProperties props) {
        this.key = Keys.hmacShaKeyFor(props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8));
        this.expireMinutes = props.getJwt().getExpireMinutes();
    }

    public String generate(Long userId, String username) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("username", username)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expireMinutes * 60)))
                .signWith(key)
                .compact();
    }

    /** 解析失败返回 null */
    public Payload parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return new Payload(Long.valueOf(c.getSubject()), c.get("username", String.class));
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }
}
