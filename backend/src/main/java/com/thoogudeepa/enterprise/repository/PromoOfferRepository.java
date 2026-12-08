package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.PromoOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PromoOfferRepository extends JpaRepository<PromoOffer, String> {
    Optional<PromoOffer> findByCodeIgnoreCase(String code);
    boolean existsByCodeIgnoreCase(String code);
}
