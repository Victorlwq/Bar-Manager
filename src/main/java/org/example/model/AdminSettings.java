package org.example.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "admin_settings")
public class AdminSettings {
    @Id
    private Long id = 1L;
    private int codeValidMinutes = 5;
    private int maxSwitches = 3;
    private boolean marketingSearchEnabled = true;
    private String marketingVisibility = "ALL"; // ALL, VERIFIED_ONLY
    private String lastBusinessDate; // yyyy-MM-dd

    public String getLastBusinessDate() {
        return lastBusinessDate;
    }

    public void setLastBusinessDate(String lastBusinessDate) {
        this.lastBusinessDate = lastBusinessDate;
    }

    public boolean isMarketingSearchEnabled() {
        return marketingSearchEnabled;
    }

    public void setMarketingSearchEnabled(boolean marketingSearchEnabled) {
        this.marketingSearchEnabled = marketingSearchEnabled;
    }

    public String getMarketingVisibility() {
        return marketingVisibility;
    }

    public void setMarketingVisibility(String marketingVisibility) {
        this.marketingVisibility = marketingVisibility;
    }

    public int getCodeValidMinutes() {
        return codeValidMinutes;
    }

    public void setCodeValidMinutes(int codeValidMinutes) {
        this.codeValidMinutes = codeValidMinutes;
    }

    public int getMaxSwitches() {
        return maxSwitches;
    }

    public void setMaxSwitches(int maxSwitches) {
        this.maxSwitches = maxSwitches;
    }
}
