package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.HardwareDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HardwareDeviceRepository extends JpaRepository<HardwareDevice, String> {
    List<HardwareDevice> findAllByOrderByNameAsc();
}
