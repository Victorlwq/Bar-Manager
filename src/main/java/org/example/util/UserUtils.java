package org.example.util;

import org.example.model.User;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

public class UserUtils {

    /**
     * 创建一个不包含敏感信息（密码）的用户副本用于 API 返回
     */
    public static User toSafeUser(User user) {
        if (user == null) return null;
        User safe = new User();
        safe.setId(user.getId());
        safe.setPhone(user.getPhone());
        safe.setNickname(user.getNickname());
        safe.setAge(user.getAge());
        safe.setGender(user.getGender());
        safe.setRole(user.getRole());
        safe.setPhotoPath(user.getPhotoPath());
        safe.setAlbum(new ArrayList<>(user.getAlbum()));
        safe.setCurrentTableId(user.getCurrentTableId());
        safe.setSwitchCount(user.getSwitchCount());
        safe.setJoinCount(user.getJoinCount());
        safe.setVerified(user.isVerified());
        safe.setVerifiedByMarketerId(user.getVerifiedByMarketerId());
        safe.setBio(user.getBio());
        safe.setMaxTables(user.getMaxTables());
        // WeChat information should be handled explicitly based on permissions
        safe.setWechatId(null);
        safe.setWechatQrCode(null);
        safe.setVirtual(user.isVirtual());
        safe.setOwnerId(user.getOwnerId());
        safe.setVisible(user.isVisible());
        safe.setHistoricalPlayerIds(new HashSet<>(user.getHistoricalPlayerIds()));
        safe.setMarketingGroupId(user.getMarketingGroupId());
        
        // 关键：确保密码为空
        safe.setPassword(null);
        return safe;
    }

    public static List<User> toSafeUsers(java.util.Collection<User> users) {
        if (users == null) return new ArrayList<>();
        return users.stream().map(UserUtils::toSafeUser).collect(Collectors.toList());
    }
}
