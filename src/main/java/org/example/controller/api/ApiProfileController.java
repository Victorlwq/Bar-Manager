package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.User;
import org.example.repository.MarketingGroupRepository;
import org.example.repository.UserRepository;
import org.example.service.UserService;
import org.example.util.UserUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/profile")
public class ApiProfileController {

    private final UserRepository userRepository;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final MarketingGroupRepository marketingGroupRepository;
    private final org.example.service.MessageService messageService;

    public ApiProfileController(UserRepository userRepository, UserService userService, PasswordEncoder passwordEncoder, MarketingGroupRepository marketingGroupRepository, org.example.service.MessageService messageService) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.marketingGroupRepository = marketingGroupRepository;
        this.messageService = messageService;
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getProfile(@PathVariable String id, Authentication authentication) {
        User currentUser = null;
        if (authentication != null) {
            currentUser = userService.findByPhone(authentication.getName());
        }

        User targetUser = userRepository.findById(id).orElse(null);
        if (targetUser == null) return ApiResponse.error(404, "用户不存在");

        boolean canSeeWechat = false;
        if (targetUser.getRole() != null && targetUser.getRole().name().equals("MARKETER")) {
            canSeeWechat = true;
        } else if (currentUser != null && (currentUser.getRole().name().equals("ADMIN") || currentUser.getRole().name().equals("MARKETER"))) {
            canSeeWechat = true;
        } else if (currentUser != null && currentUser.isVerified() && targetUser.getCurrentTableId() != null) {
            canSeeWechat = true;
        }

        Map<String, Object> data = new java.util.HashMap<>();
        
        // 敏感信息处理：如果不是本人且不是管理员，脱敏处理
        boolean isOwn = currentUser != null && targetUser.getId().equals(currentUser.getId());
        boolean isAdmin = currentUser != null && currentUser.getRole().name().equals("ADMIN");
        
        if (!isOwn && !isAdmin) {
            // 创建一个副本进行返回，避免修改原始对象
            User safeUser = UserUtils.toSafeUser(targetUser);
            
            // 如果可以看微信，则设置微信信息
            if (canSeeWechat) {
                safeUser.setWechatId(targetUser.getWechatId());
                safeUser.setWechatQrCode(targetUser.getWechatQrCode());
            }
            
            // 手机号脱敏
            if (targetUser.getPhone() != null && targetUser.getPhone().length() >= 11) {
                safeUser.setPhone(targetUser.getPhone().substring(0, 3) + "****" + targetUser.getPhone().substring(7));
            } else {
                safeUser.setPhone("已隐藏");
            }
            
            data.put("user", safeUser);
        } else {
            data.put("user", UserUtils.toSafeUser(targetUser));
        }
        
        data.put("canSeeWechat", canSeeWechat);
        data.put("isOwn", isOwn);
        
        if (targetUser.getMarketingGroupId() != null) {
            marketingGroupRepository.findById(targetUser.getMarketingGroupId()).ifPresent(g -> data.put("group", g));
        }
        
        return ApiResponse.success(data);
    }

    @PostMapping("/update")
    public ApiResponse<User> updateProfile(@RequestBody User userUpdate, Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user == null) return ApiResponse.error(401, "未登录");

        if (userUpdate.getNickname() != null) user.setNickname(userUpdate.getNickname());
        if (userUpdate.getAge() > 0) user.setAge(userUpdate.getAge());
        if (userUpdate.getGender() != null) user.setGender(userUpdate.getGender());
        if (userUpdate.getBio() != null) user.setBio(userUpdate.getBio());
        if (userUpdate.getWechatId() != null) user.setWechatId(userUpdate.getWechatId());
        if (userUpdate.getPhotoPath() != null) user.setPhotoPath(userUpdate.getPhotoPath());
        if (userUpdate.getWechatQrCode() != null) user.setWechatQrCode(userUpdate.getWechatQrCode());
        if (userUpdate.getAlbum() != null) user.setAlbum(userUpdate.getAlbum());

        userService.saveUserWithCacheEviction(user);
        User safeUser = UserUtils.toSafeUser(user);
        safeUser.setWechatId(user.getWechatId());
        safeUser.setWechatQrCode(user.getWechatQrCode());
        return ApiResponse.success(safeUser);
    }

    @PostMapping("/bind-group")
    public ApiResponse<String> bindGroup(@RequestBody Map<String, String> body, Authentication authentication) {
        String code = body.get("code");
        User user = userService.findByPhone(authentication.getName());
        if (user.getMarketingGroupId() != null) return ApiResponse.error(400, "已绑定过营销组");

        Optional<org.example.model.MarketingGroup> group = marketingGroupRepository.findByCode(code);
        if (group.isPresent()) {
            user.setMarketingGroupId(group.get().getId());
            userService.saveUserWithCacheEviction(user);
            messageService.logAction(user.getId(), user.getNickname(), "成功绑定营销组: " + group.get().getName());
            return ApiResponse.success("绑定成功");
        }
        return ApiResponse.error(400, "验证码无效");
    }

    @PostMapping("/change-password")
    public ApiResponse<String> changePassword(@RequestBody Map<String, String> body, Authentication authentication) {
        String newPassword = body.get("newPassword");
        User user = userService.findByPhone(authentication.getName());
        user.setPassword(passwordEncoder.encode(newPassword));
        userService.saveUserWithCacheEviction(user);
        return ApiResponse.success("密码已修改");
    }
}
