package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.StaffMember;
import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import com.thoogudeepa.enterprise.dto.AuthDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.StaffMemberRepository;
import com.thoogudeepa.enterprise.security.JwtService;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@Service
public class AuthService {

    private final StaffMemberRepository staffRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final DeviceFingerprintCacheService cacheService;
    private final Environment environment;

    public AuthService(StaffMemberRepository staffRepo, PasswordEncoder passwordEncoder,
                       JwtService jwtService, DeviceFingerprintCacheService cacheService,
                       Environment environment) {
        this.staffRepo = staffRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.cacheService = cacheService;
        this.environment = environment;
    }

    @Transactional
    public AuthDtos.LoginResponse loginWithPin(AuthDtos.LoginRequest request, String clientIp) {
        String rateKey = (clientIp != null ? clientIp : "unknown") + (request.staffId() != null && !request.staffId().isBlank() ? ":" + request.staffId().trim() : "");
        if (cacheService.isLoginRateLimited(rateKey)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Too many failed PIN attempts. Please wait 15 minutes.");
        }
        if (request.pin() == null || request.pin().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PIN_REQUIRED", "Staff PIN is required");
        }

        List<StaffMember> candidates;
        if (request.staffId() != null && !request.staffId().isBlank()) {
            StaffMember member = staffRepo.findById(request.staffId())
                    .orElseThrow(() -> { cacheService.recordLoginFailure(rateKey); return new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid staff profile or PIN"); });
            candidates = List.of(member);
        } else if (request.role() != null && !request.role().isBlank()) {
            // Strict role matching prevents Kitchen PIN from ever issuing a MANAGER token!
            candidates = staffRepo.findByRoleIn(resolveStrictRoles(request.role()));
        } else {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "ROLE_OR_STAFF_REQUIRED", "Specify role or staffId to log in");
        }

        StaffMember matched = null;
        for (StaffMember member : candidates) {
            if (verifyPin(member, request.pin())) {
                matched = member;
                break;
            }
        }

        if (matched == null) {
            cacheService.recordLoginFailure(rateKey);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_PIN", "Incorrect staff PIN");
        }

        cacheService.clearLoginFailures(rateKey);
        if (!isBcryptHash(matched.getPinCode())) {
            matched.setPinCode(passwordEncoder.encode(request.pin()));
        }
        matched.setStatus("ON_DUTY");
        if (matched.getShiftStartedAt() == null) {
            matched.setShiftStartedAt(Instant.now());
        }
        staffRepo.save(matched);

        String token = jwtService.generateStaffToken(
                matched.getId(), matched.getName(), matched.getRole(), matched.getAssignedSection()
        );
        return new AuthDtos.LoginResponse(
                true, token, matched.getId(), matched.getName(),
                matched.getRole().name(), matched.getAssignedSection()
        );
    }

    public void logout(String tokenId) {
        cacheService.revokeTokenId(tokenId);
    }

    private boolean isBcryptHash(String stored) {
        return stored != null && (stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$"));
    }

    private boolean verifyPin(StaffMember member, String rawPin) {
        String stored = member.getPinCode();
        if (stored == null) return false;
        if (isBcryptHash(stored)) {
            return passwordEncoder.matches(rawPin, stored);
        }
        boolean isDev = Arrays.asList(environment.getActiveProfiles()).contains("dev");
        if (!isDev) {
            // Production strictly requires BCrypt-hashed staff PINs (migrated at boot by StaffPinHashBootstrap)
            return false;
        }
        return MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8), rawPin.getBytes(StandardCharsets.UTF_8));
    }

    private List<StaffRole> resolveStrictRoles(String role) {
        return switch (role.toUpperCase()) {
            case "KITCHEN", "KDS" -> List.of(StaffRole.KITCHEN);
            case "WAITER", "CAPTAIN" -> List.of(StaffRole.WAITER, StaffRole.CAPTAIN);
            case "MANAGER" -> List.of(StaffRole.MANAGER, StaffRole.ADMIN);
            case "ADMIN" -> List.of(StaffRole.ADMIN);
            default -> throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unsupported login role: " + role);
        };
    }
}
