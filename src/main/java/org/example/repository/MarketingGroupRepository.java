package org.example.repository;

import org.example.model.MarketingGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface MarketingGroupRepository extends JpaRepository<MarketingGroup, String> {
    Optional<MarketingGroup> findByCode(String code);
}
