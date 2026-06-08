package org.example.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "`users`")
public class User {
    @Id
    @Column(length = 36)
    private String id;

    public User() {
        this.id = java.util.UUID.randomUUID().toString();
        this.role = Role.CUSTOMER; // 默认角色
    }
    @Column(length = 20, unique = true)
    private String phone;
    @JsonProperty("password")
    private String password;
    private String nickname;
    private int age;
    private String gender; // MALE, FEMALE
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;
    
    private String photoPath;
    
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_album", joinColumns = @JoinColumn(name = "user_id", nullable = false))
    @Column(name = "photo_url")
    private List<String> album = new ArrayList<>();
    
    private String currentTableId;
    private int switchCount;
    private int joinCount;
    @Column(name = "`verified`")
    private boolean verified;
    private String verifiedByMarketerId;

    @Lob
    private String bio;
    
    private int maxTables = 5;
    private String wechatId;
    private String wechatQrCode;
    @Column(name = "`virtual`")
    private boolean virtual;
    private String ownerId;
    @Column(name = "`visible`")
    private boolean visible = true;
    
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_historical_players", joinColumns = @JoinColumn(name = "user_id", nullable = false))
    @Column(name = "player_id")
    private Set<String> historicalPlayerIds = new HashSet<>();
    
    private String marketingGroupId;

    public String getMarketingGroupId() {
        return marketingGroupId;
    }

    public void setMarketingGroupId(String marketingGroupId) {
        this.marketingGroupId = marketingGroupId;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean isVirtual() {
        return virtual;
    }

    public void setVirtual(boolean virtual) {
        this.virtual = virtual;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getWechatId() {
        return wechatId;
    }

    public void setWechatId(String wechatId) {
        this.wechatId = wechatId;
    }

    public String getWechatQrCode() {
        return wechatQrCode;
    }

    public void setWechatQrCode(String wechatQrCode) {
        this.wechatQrCode = wechatQrCode;
    }

    public java.util.Set<String> getHistoricalPlayerIds() {
        return historicalPlayerIds;
    }

    public void setHistoricalPlayerIds(java.util.Set<String> historicalPlayerIds) {
        this.historicalPlayerIds = historicalPlayerIds;
    }

    public String getVerifiedByMarketerId() {
        return verifiedByMarketerId;
    }

    public void setVerifiedByMarketerId(String verifiedByMarketerId) {
        this.verifiedByMarketerId = verifiedByMarketerId;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public int getAge() {
        return age;
    }

    public void setAge(int age) {
        this.age = age;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public String getPhotoPath() {
        return photoPath;
    }

    public void setPhotoPath(String photoPath) {
        this.photoPath = photoPath;
    }

    public List<String> getAlbum() {
        return album;
    }

    public void setAlbum(List<String> album) {
        this.album = album;
    }

    public String getCurrentTableId() {
        return currentTableId;
    }

    public void setCurrentTableId(String currentTableId) {
        this.currentTableId = currentTableId;
    }

    public int getSwitchCount() {
        return switchCount;
    }

    public void setSwitchCount(int switchCount) {
        this.switchCount = switchCount;
    }

    public int getJoinCount() {
        return joinCount;
    }

    public void setJoinCount(int joinCount) {
        this.joinCount = joinCount;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public int getMaxTables() {
        return maxTables;
    }

    public void setMaxTables(int maxTables) {
        this.maxTables = maxTables;
    }
}
