package org.example.controller;

import org.example.model.Role;
import org.example.model.User;
import org.example.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;

@Controller
public class ProfileController {

    private final UserRepository userRepository;
    private final org.example.service.UserService userService;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;
    private final org.example.repository.TableRepository tableRepository;
    private final org.example.service.MessageService messageService;

    public ProfileController(UserRepository userRepository,
                             org.example.service.UserService userService,
                             org.springframework.security.crypto.password.PasswordEncoder passwordEncoder,
                             org.example.repository.MarketingGroupRepository marketingGroupRepository,
                             org.example.repository.TableRepository tableRepository,
                             org.example.service.MessageService messageService) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.marketingGroupRepository = marketingGroupRepository;
        this.tableRepository = tableRepository;
        this.messageService = messageService;
    }

    @GetMapping("/profile/{id:.+}")
    public String viewProfile(@PathVariable String id,
                              @RequestParam(required = false) String groupId,
                              @RequestParam(required = false) String fromTableId,
                              Model model,
                              Authentication authentication) {
        User currentUser = null;
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = userService.findByPhone(authentication.getName());
        }
        
        User targetUser = userRepository.findById(id).orElse(null);
        if (targetUser == null) return "redirect:/home?error=userNotFound";

        String currentTableName = null;
        if (targetUser.getCurrentTableId() != null) {
            org.example.model.TableSpot table = tableRepository.findById(targetUser.getCurrentTableId()).orElse(null);
            currentTableName = table != null ? table.getTableNumber() : "未知";
        }
        boolean canSeeWechat = false;
        if (targetUser.getRole() != null && targetUser.getRole().name().equals("MARKETER")) {
            // 营销的微信所有人可见
            canSeeWechat = true;
        } else if (currentUser != null && (currentUser.getRole() != null && (currentUser.getRole().name().equals("ADMIN") || currentUser.getRole().name().equals("MARKETER")))) {
            // 管理员和营销可以看到所有人的微信
            canSeeWechat = true;
        } else if (currentUser != null && currentUser.isVerified()) {
            // 已验证用户可以看到在座玩家的微信
            if (targetUser.getCurrentTableId() != null) {
                canSeeWechat = true;
            }
        }
        
        if (groupId == null) {
            groupId = targetUser.getMarketingGroupId();
        }

        // 移除模拟相册数据
        model.addAttribute("user", targetUser);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("isOwn", currentUser != null && targetUser.getId().equals(currentUser.getId()));
        model.addAttribute("canSeeWechat", canSeeWechat);
        model.addAttribute("currentTableName", currentTableName);
        model.addAttribute("groupId", groupId);
        model.addAttribute("fromTableId", fromTableId);
        return "profile/view";
    }

    @GetMapping("/profile/edit")
    public String editProfile(Model model, Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user == null) return "redirect:/login";
        model.addAttribute("user", user);
        return "profile/edit";
    }

    @PostMapping("/profile/update")
    public String updateProfile(@ModelAttribute User userUpdate,
                                @RequestParam(required = false) String newPassword,
                                @RequestParam(required = false) String groupCode,
                                @RequestParam(required = false) MultipartFile avatarFile,
                                @RequestParam(required = false) MultipartFile qrCodeFile,
                                @RequestParam(required = false) List<MultipartFile> albumFiles,
                                Authentication authentication) {
        try {
            User user = userService.findByPhone(authentication.getName());
            if (user == null) return "redirect:/login";

            // 处理营销组绑定
            if (user.getMarketingGroupId() == null && groupCode != null && !groupCode.trim().isEmpty()) {
                Optional<org.example.model.MarketingGroup> group = marketingGroupRepository.findByCode(groupCode);
                if (group.isPresent()) {
                    user.setMarketingGroupId(group.get().getId());
                    messageService.logAction(user.getId(), user.getNickname(), "成功绑定营销组: " + group.get().getName());
                } else {
                    return "redirect:/profile/edit?error=invalidGroupCode";
                }
            }

            boolean phoneChanged = false;
            // 账号管理：修改手机号
            if (userUpdate.getPhone() != null && !userUpdate.getPhone().equals(user.getPhone())) {
                if (userRepository.findByPhone(userUpdate.getPhone()).isPresent()) {
                    return "redirect:/profile/edit?error=phoneExists";
                }
                user.setPhone(userUpdate.getPhone());
                phoneChanged = true;
            }

            // 账号管理：修改密码
            if (newPassword != null && !newPassword.trim().isEmpty()) {
                user.setPassword(passwordEncoder.encode(newPassword));
            }

            user.setNickname(userUpdate.getNickname());
            user.setAge(userUpdate.getAge());
            user.setGender(userUpdate.getGender());
            user.setBio(userUpdate.getBio());
            user.setWechatId(userUpdate.getWechatId());

            // 处理头像
            if (avatarFile != null && !avatarFile.isEmpty()) {
                user.setPhotoPath(userService.saveFile(avatarFile));
            } else if (userUpdate.getPhotoPath() != null && !userUpdate.getPhotoPath().isEmpty()) {
                user.setPhotoPath(userUpdate.getPhotoPath());
            }
            
            // 处理微信二维码
            if (qrCodeFile != null && !qrCodeFile.isEmpty()) {
                user.setWechatQrCode(userService.saveFile(qrCodeFile));
            } else if (userUpdate.getWechatQrCode() != null && !userUpdate.getWechatQrCode().isEmpty()) {
                user.setWechatQrCode(userUpdate.getWechatQrCode());
            }

            // 处理相册
            if (albumFiles != null && !albumFiles.isEmpty()) {
                for (MultipartFile file : albumFiles) {
                    if (!file.isEmpty() && user.getAlbum().size() < 3) {
                        user.getAlbum().add(userService.saveFile(file));
                    }
                }
            } else if (userUpdate.getAlbum() != null && !userUpdate.getAlbum().isEmpty()) {
                // 如果是 AJAX 上传的，会通过 album 列表传过来
                // 先过滤掉已经是 Base64 或者默认链接的，但在本系统中主要看是否为 /uploads/
                user.setAlbum(new java.util.ArrayList<>(userUpdate.getAlbum()));
            }

            userService.saveUserWithCacheEviction(user);
            
            if (phoneChanged) {
                // 如果修改了手机号，需要重新登录
                return "redirect:/login?phoneChanged";
            }
            
            return "redirect:/profile/" + user.getId() + "?success";
        } catch (Exception e) {
            e.printStackTrace();
            return "redirect:/profile/edit?error=uploadFailed";
        }
    }

    @PostMapping("/profile/album/clear")
    public String clearAlbum(Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user != null) {
            user.getAlbum().clear();
            userService.saveUserWithCacheEviction(user);
        }
        return "redirect:/profile/edit";
    }

    @GetMapping("/my-profile")
    public String myProfile(Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user == null) return "redirect:/login";
        return "redirect:/profile/" + user.getId();
    }
}
