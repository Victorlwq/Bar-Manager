package org.example.model;

import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "`marketing_groups`")
public class MarketingGroup {
    @Id
    @Column(length = 36)
    private String id;
    private String name;
    @Column(length = 8, unique = true)
    private String code; // 8-digit digital code, immutable
    
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "marketing_group_marketers", joinColumns = @JoinColumn(name = "group_id", nullable = false))
    @Column(name = "marketer_id")
    private Set<String> marketerIds = new HashSet<>();

    public MarketingGroup() {
        this.id = UUID.randomUUID().toString();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Set<String> getMarketerIds() {
        return marketerIds;
    }

    public void setMarketerIds(Set<String> marketerIds) {
        this.marketerIds = marketerIds;
    }
}
