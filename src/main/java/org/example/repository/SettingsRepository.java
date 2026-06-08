package org.example.repository;

import org.example.model.AdminSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SettingsRepository extends JpaRepository<AdminSettings, Long> {
    default AdminSettings getSettings() {
        return findById(1L).orElseGet(() -> {
            AdminSettings settings = new AdminSettings();
            return save(settings);
        });
    }
}
