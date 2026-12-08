package com.thoogudeepa.enterprise.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DeviceFingerprintCacheService {

    private static final Duration SESSION_TTL = Duration.ofHours(6);
    private static final Duration DENYLIST_TTL = Duration.ofHours(13);
    private static final Duration RATE_LIMIT_TTL = Duration.ofMinutes(15);
    private static final String DEVICE_PREFIX = "urqr:fp:device:";
    private static final String SEAT_PREFIX = "urqr:fp:seat:";
    private static final String DENY_PREFIX = "urqr:jwt:deny:";
    private static final String RATE_PREFIX = "urqr:auth:fail:";

    public record CachedDeviceSession(String sessionId, String tableNumber, int seatNumber, String deviceToken) {}
    private record ExpiringSession(CachedDeviceSession session, Instant expiresAt) {}
    private record FailureWindow(int count, Instant expiresAt) {}

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, ExpiringSession> localSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> localDenylist = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, FailureWindow> localFailures = new ConcurrentHashMap<>();

    public DeviceFingerprintCacheService(ObjectProvider<StringRedisTemplate> redisProvider, ObjectMapper objectMapper) {
        this.redisTemplate = redisProvider.getIfAvailable();
        this.objectMapper = objectMapper;
    }

    public void cacheActiveSession(String deviceToken, String sessionId, String tableNumber, int seatNumber) {
        if (deviceToken == null || deviceToken.isBlank() || sessionId == null) return;
        CachedDeviceSession entry = new CachedDeviceSession(sessionId, tableNumber, seatNumber, deviceToken);
        Instant exp = Instant.now().plus(SESSION_TTL);
        localSessions.put(DEVICE_PREFIX + deviceToken, new ExpiringSession(entry, exp));
        localSessions.put(SEAT_PREFIX + tableNumber + ":" + seatNumber, new ExpiringSession(entry, exp));

        if (redisTemplate != null) {
            try {
                String json = objectMapper.writeValueAsString(entry);
                redisTemplate.opsForValue().set(DEVICE_PREFIX + deviceToken, json, SESSION_TTL);
                redisTemplate.opsForValue().set(SEAT_PREFIX + tableNumber + ":" + seatNumber, json, SESSION_TTL);
            } catch (Exception ignored) {}
        }
    }

    public Optional<CachedDeviceSession> getActiveSessionByDevice(String deviceToken) {
        if (deviceToken == null || deviceToken.isBlank()) return Optional.empty();
        if (redisTemplate != null) {
            try {
                String json = redisTemplate.opsForValue().get(DEVICE_PREFIX + deviceToken);
                if (json != null && !json.isBlank()) {
                    return Optional.of(objectMapper.readValue(json, CachedDeviceSession.class));
                }
            } catch (Exception ignored) {}
        }
        ExpiringSession local = localSessions.get(DEVICE_PREFIX + deviceToken);
        if (local != null && local.expiresAt().isAfter(Instant.now())) {
            return Optional.of(local.session());
        }
        localSessions.remove(DEVICE_PREFIX + deviceToken);
        return Optional.empty();
    }

    public void evictSession(String deviceToken, String tableNumber, Integer seatNumber) {
        if (deviceToken != null && !deviceToken.isBlank()) {
            localSessions.remove(DEVICE_PREFIX + deviceToken);
            if (redisTemplate != null) {
                try { redisTemplate.delete(DEVICE_PREFIX + deviceToken); } catch (Exception ignored) {}
            }
        }
        if (tableNumber != null && seatNumber != null) {
            localSessions.remove(SEAT_PREFIX + tableNumber + ":" + seatNumber);
            if (redisTemplate != null) {
                try { redisTemplate.delete(SEAT_PREFIX + tableNumber + ":" + seatNumber); } catch (Exception ignored) {}
            }
        }
    }

    public void evictAll() {
        localSessions.clear();
        if (redisTemplate != null) {
            try {
                var keys = redisTemplate.keys("urqr:fp:*");
                if (keys != null && !keys.isEmpty()) redisTemplate.delete(keys);
            } catch (Exception ignored) {}
        }
    }

    public void revokeTokenId(String jti) {
        if (jti == null || jti.isBlank()) return;
        localDenylist.put(jti, Instant.now().plus(DENYLIST_TTL));
        if (redisTemplate != null) {
            try { redisTemplate.opsForValue().set(DENY_PREFIX + jti, "1", DENYLIST_TTL); } catch (Exception ignored) {}
        }
    }

    public boolean isTokenRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        Instant exp = localDenylist.get(jti);
        if (exp != null && exp.isAfter(Instant.now())) return true;
        if (redisTemplate != null) {
            try {
                return Boolean.TRUE.equals(redisTemplate.hasKey(DENY_PREFIX + jti));
            } catch (Exception ignored) {}
        }
        return false;
    }

    public boolean isLoginRateLimited(String key) {
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.opsForValue().get(RATE_PREFIX + key);
                if (val != null && Integer.parseInt(val) >= 10) return true;
            } catch (Exception ignored) {}
        }
        FailureWindow local = localFailures.get(key);
        if (local == null) return false;
        if (local.expiresAt().isBefore(Instant.now())) {
            localFailures.remove(key);
            return false;
        }
        return local.count() >= 10;
    }

    public void recordLoginFailure(String key) {
        Instant now = Instant.now();
        localFailures.compute(key, (k, existing) -> {
            if (existing == null || existing.expiresAt().isBefore(now)) {
                return new FailureWindow(1, now.plus(RATE_LIMIT_TTL));
            }
            return new FailureWindow(existing.count() + 1, existing.expiresAt());
        });
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.opsForValue().increment(RATE_PREFIX + key);
                if (count != null && count == 1L) {
                    redisTemplate.expire(RATE_PREFIX + key, RATE_LIMIT_TTL);
                }
            } catch (Exception ignored) {}
        }
    }

    public void clearLoginFailures(String key) {
        localFailures.remove(key);
        if (redisTemplate != null) {
            try { redisTemplate.delete(RATE_PREFIX + key); } catch (Exception ignored) {}
        }
    }

    @Scheduled(fixedDelay = 300000)
    public void purgeExpiredLocalEntries() {
        Instant now = Instant.now();
        localSessions.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
        localDenylist.entrySet().removeIf(e -> e.getValue().isBefore(now));
        localFailures.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
    }
}
