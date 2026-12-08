package com.thoogudeepa.enterprise.security;

import com.thoogudeepa.enterprise.config.AppProperties;
import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

/**
 * URQR-compliant RS256 (RSA-2048) JWT Service with iss, aud, jti, nbf, exp, and sessionId claims.
 * Fails fast in production if PEM keys are not provided via environment/secrets.
 */
@Service
public class JwtService {

    private static final String ISSUER = "thoogudeepa-urqr";
    private static final String AUDIENCE = "thoogudeepa-clients";

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final long expirationMs;

    public JwtService(AppProperties properties, Environment environment) {
        this.expirationMs = properties.getJwt().getExpirationMs();
        String privPem = properties.getJwt().getRsaPrivateKeyPem();
        String pubPem = properties.getJwt().getRsaPublicKeyPem();
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");

        try {
            if (privPem != null && !privPem.isBlank() && pubPem != null && !pubPem.isBlank()) {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                this.privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(decodePem(privPem)));
                this.publicKey = kf.generatePublic(new X509EncodedKeySpec(decodePem(pubPem)));
            } else {
                if (isProd) {
                    throw new IllegalStateException("Production profile requires JWT_RSA_PRIVATE_KEY_PEM and JWT_RSA_PUBLIC_KEY_PEM");
                }
                KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
                gen.initialize(2048);
                KeyPair kp = gen.generateKeyPair();
                this.privateKey = kp.getPrivate();
                this.publicKey = kp.getPublic();
            }
        } catch (IllegalStateException ise) {
            throw ise;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize RS256 JWT keypair", e);
        }
    }

    public String generateStaffToken(String staffId, String name, StaffRole role, String assignedSection) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("name", name);
        claims.put("role", role.name());
        claims.put("section", assignedSection);
        return buildToken(staffId, claims, expirationMs);
    }

    public String generateCustomerSessionToken(String deviceToken, String sessionId, String tableNumber, int seatNumber) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("name", "Guest");
        claims.put("role", StaffRole.CUSTOMER.name());
        claims.put("sessionId", sessionId);
        claims.put("tableNumber", tableNumber);
        claims.put("seatNumber", seatNumber);
        return buildToken(deviceToken, claims, expirationMs);
    }

    private String buildToken(String subject, Map<String, Object> claims, long ttlMs) {
        Date now = new Date();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(subject)
                .claims(claims)
                .notBefore(now)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        StaffRole role = StaffRole.valueOf(claims.get("role", String.class));
        return new AuthenticatedUser(
                claims.getSubject(),
                claims.get("name", String.class),
                role,
                claims.get("section", String.class),
                claims.get("tableNumber", String.class),
                claims.get("seatNumber", Integer.class),
                claims.get("sessionId", String.class),
                claims.getId()
        );
    }

    private byte[] decodePem(String pem) {
        String clean = pem.replace("\\n", "")
                .replace("\\r", "")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s+", "");
        return Base64.getDecoder().decode(clean);
    }
}
