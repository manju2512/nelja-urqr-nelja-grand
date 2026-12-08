package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.StaffMember;
import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface StaffMemberRepository extends JpaRepository<StaffMember, String> {
    List<StaffMember> findByRoleIn(List<StaffRole> roles);
    Optional<StaffMember> findByNameIgnoreCase(String name);
    List<StaffMember> findAllByOrderByRoleAscNameAsc();
}
