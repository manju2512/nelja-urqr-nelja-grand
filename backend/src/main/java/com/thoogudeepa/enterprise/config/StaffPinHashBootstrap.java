package com.thoogudeepa.enterprise.config;

import com.thoogudeepa.enterprise.domain.entity.StaffMember;
import com.thoogudeepa.enterprise.repository.StaffMemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Automatically upgrades any legacy plaintext staff PINs seeded by V2__seed_venue_data.sql
 * into BCrypt hashes at application startup without modifying historical Flyway migration checksums.
 */
@Component
public class StaffPinHashBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaffPinHashBootstrap.class);

    private final StaffMemberRepository staffRepo;
    private final PasswordEncoder passwordEncoder;

    public StaffPinHashBootstrap(StaffMemberRepository staffRepo, PasswordEncoder passwordEncoder) {
        this.staffRepo = staffRepo;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<StaffMember> members = staffRepo.findAll();
        int upgraded = 0;
        for (StaffMember m : members) {
            String pin = m.getPinCode();
            if (pin != null && !pin.isBlank()
                    && !pin.startsWith("$2a$")
                    && !pin.startsWith("$2b$")
                    && !pin.startsWith("$2y$")) {
                m.setPinCode(passwordEncoder.encode(pin));
                staffRepo.save(m);
                upgraded++;
            }
        }
        if (upgraded > 0) {
            log.info("Upgraded {} legacy plaintext staff PIN(s) to BCrypt hashes.", upgraded);
        }
    }
}
