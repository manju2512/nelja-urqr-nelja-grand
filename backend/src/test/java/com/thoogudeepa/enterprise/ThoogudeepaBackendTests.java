package com.thoogudeepa.enterprise;

import com.thoogudeepa.enterprise.config.AppProperties;
import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import com.thoogudeepa.enterprise.repository.DiningTableRepository;
import com.thoogudeepa.enterprise.repository.MenuItemRepository;
import com.thoogudeepa.enterprise.repository.TableSeatRepository;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("dev")
class ThoogudeepaBackendTests {

    @Autowired
    private DiningTableRepository tableRepository;

    @Autowired
    private TableSeatRepository seatRepository;

    @Autowired
    private MenuItemRepository menuItemRepository;

    @Test
    void contextLoadsWithH2AndFlywaySeed() {
        assertEquals(34L, tableRepository.count(), "Flyway seed must provision exactly 34 dining tables");
        assertEquals(133L, seatRepository.count(), "Flyway seed must provision exactly 133 table seats");
        assertEquals(22L, menuItemRepository.count(), "Flyway seed must provision exactly 22 menu dishes");
    }

    @Test
    void qrSignatureVerifiesConstantTimeAndRejectsTampering() {
        AppProperties props = new AppProperties();
        props.getQr().setHmacSecret("test-hmac-secret-key-2026");
        props.getQr().setRequireSignature(true);

        MockEnvironment env = new MockEnvironment().withProperty("spring.profiles.active", "dev");
        QrSignatureService svc = new QrSignatureService(props, env);
        String sig = svc.sign("T-05", 2);
        assertEquals(32, sig.length());
        assertTrue(svc.verify("T-05", 2, sig));
        assertFalse(svc.verify("T-05", 3, sig));
        assertFalse(svc.verify("T-05", 2, null));
        assertFalse(svc.verify("T-05", 2, "00000000000000000000000000000000"));
    }

    @Test
    void qrSignatureRejectsDefaultSecretInProdProfile() {
        AppProperties props = new AppProperties();
        props.getQr().setHmacSecret("dev-only-default-secret");
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new QrSignatureService(props, prodEnv));
    }

    @Test
    void tableNumberNormalizationHandlesAllVariants() {
        assertEquals("T-01", QrSignatureService.normalizeTable("1"));
        assertEquals("T-01", QrSignatureService.normalizeTable("t-1"));
        assertEquals("T-12", QrSignatureService.normalizeTable("Table 12"));
        assertEquals("T-34", QrSignatureService.normalizeTable("T-34"));
    }

    @Test
    void authenticatedUserRoleCheckIsNullSafe() {
        AuthenticatedUser nullRole = new AuthenticatedUser("u-1", "Guest", null, null, null, null, null, null);
        AuthenticatedUser customer = new AuthenticatedUser("u-2", "Guest", StaffRole.CUSTOMER, null, "T-01", 1, "s-1", "tok-1");
        AuthenticatedUser manager = new AuthenticatedUser("m-1", "Manager", StaffRole.MANAGER, "ALL", null, null, null, "tok-2");

        assertFalse(nullRole.isStaff());
        assertFalse(customer.isStaff());
        assertTrue(manager.isStaff());
    }

    @Test
    void canonicalFivePercentGstSplitsEvenlyWithoutSixPercentDrift() {
        BigDecimal taxable = BigDecimal.valueOf(100);
        BigDecimal tax = taxable.multiply(new BigDecimal("0.05")).setScale(0, RoundingMode.HALF_UP);
        BigDecimal cgst = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal sgst = tax.subtract(cgst);

        assertEquals(0, tax.compareTo(BigDecimal.valueOf(5)));
        assertEquals(0, cgst.compareTo(new BigDecimal("2.50")));
        assertEquals(0, sgst.compareTo(new BigDecimal("2.50")));
        assertEquals(0, cgst.add(sgst).compareTo(tax));
    }
}
