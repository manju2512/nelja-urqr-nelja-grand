package com.thoogudeepa.enterprise.security;

import com.thoogudeepa.enterprise.domain.enums.StaffRole;

public record AuthenticatedUser(
        String id,
        String name,
        StaffRole role,
        String assignedSection,
        String tableNumber,
        Integer seatNumber,
        String sessionId,
        String tokenId
) {
    public boolean isStaff() {
        return role != null && role != StaffRole.CUSTOMER;
    }
}
