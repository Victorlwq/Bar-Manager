package org.example.model;

import jakarta.persistence.*;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "`table_spots`")
public class TableSpot {
    @Id
    @Column(length = 100)
    private String id;
    private String tableNumber;
    private String name;
    private int capacity;
    private String ownerId;
    private String ownerNickname;
    private String marketingGroupId;
    
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "table_spot_occupants", joinColumns = @JoinColumn(name = "table_id", nullable = false))
    @Column(name = "user_id")
    private Set<String> occupantUserIds = new LinkedHashSet<>();

    public String getTableNumber() {
        return tableNumber;
    }

    public void setTableNumber(String tableNumber) {
        this.tableNumber = tableNumber;
    }

    public String getMarketingGroupId() {
        return marketingGroupId;
    }

    public void setMarketingGroupId(String marketingGroupId) {
        this.marketingGroupId = marketingGroupId;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
        // 如果字段缺失，从 id 中自动恢复（兼容旧数据或直接设置 id 的场景）
        if (id != null && id.contains(":")) {
            String[] parts = id.split(":");
            if (parts.length > 1) {
                if (this.marketingGroupId == null) {
                    this.marketingGroupId = parts[0];
                }
                if (this.tableNumber == null) {
                    this.tableNumber = parts[1];
                }
            }
        } else if (this.tableNumber == null && id != null) {
            this.tableNumber = id;
        }
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getOwnerNickname() {
        return ownerNickname;
    }

    public void setOwnerNickname(String ownerNickname) {
        this.ownerNickname = ownerNickname;
    }

    public Set<String> getOccupantUserIds() {
        return occupantUserIds;
    }

    public void setOccupantUserIds(Set<String> occupantUserIds) {
        this.occupantUserIds = occupantUserIds;
    }
}
