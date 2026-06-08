package org.example.controller;

import org.example.model.AdminSettings;
import org.example.model.Role;
import org.example.model.User;
import org.example.repository.SettingsRepository;
import org.example.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final SettingsRepository settingsRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final org.example.repository.TableRepository tableRepository;
    private final org.example.service.UserService userService;
    private final org.example.service.TableService tableService;
    private final org.example.service.MessageService messageService;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;

    public AdminController(SettingsRepository settingsRepository, UserRepository userRepository, PasswordEncoder passwordEncoder, org.example.repository.TableRepository tableRepository, org.example.service.UserService userService, org.example.service.TableService tableService, org.example.service.MessageService messageService, org.example.repository.MarketingGroupRepository marketingGroupRepository) {
        this.settingsRepository = settingsRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tableRepository = tableRepository;
        this.userService = userService;
        this.tableService = tableService;
        this.messageService = messageService;
        this.marketingGroupRepository = marketingGroupRepository;
    }

    @GetMapping("/settings")
    public String settings(Model model) {
        model.addAttribute("settings", settingsRepository.getSettings());
        return "admin/settings";
    }

    @PostMapping("/settings")
    public String saveSettings(@ModelAttribute AdminSettings settings) {
        AdminSettings current = settingsRepository.getSettings();
        // 保持表单中未体现的系统自动维护字段
        settings.setLastBusinessDate(current.getLastBusinessDate());
        settingsRepository.save(settings);
        return "redirect:/admin/settings?success";
    }

    @GetMapping("/groups")
    public String groupList(Model model) {
        java.util.Collection<org.example.model.MarketingGroup> groups = marketingGroupRepository.findAll();
        java.util.List<User> allUsers = new java.util.ArrayList<>(userRepository.findAll());

        // 动态构建每个组的营销人员和玩家列表，确保数据实时准确
        java.util.Map<String, java.util.List<User>> groupMarketersMap = groups.stream()
                .collect(java.util.stream.Collectors.toMap(
                        org.example.model.MarketingGroup::getId,
                        g -> allUsers.stream()
                                .filter(u -> g.getId().equals(u.getMarketingGroupId()) && u.getRole() != null && u.getRole().name().equals("MARKETER"))
                                .collect(java.util.stream.Collectors.toList())
                ));

        java.util.Map<String, java.util.List<User>> groupPlayersMap = groups.stream()
                .collect(java.util.stream.Collectors.toMap(
                        org.example.model.MarketingGroup::getId,
                        g -> allUsers.stream()
                                .filter(u -> g.getId().equals(u.getMarketingGroupId()) && u.getRole() != null && u.getRole().name().equals("CUSTOMER"))
                                .collect(java.util.stream.Collectors.toList())
                ));

        model.addAttribute("groups", groups);
        model.addAttribute("groupMarketersMap", groupMarketersMap);
        model.addAttribute("groupPlayersMap", groupPlayersMap);

        java.util.Map<String, String> marketerNames = allUsers.stream()
                .filter(u -> u != null && u.getRole() != null && u.getRole().name().equals("MARKETER") && u.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        User::getId,
                        u -> u.getNickname() != null ? u.getNickname() : "未知营销",
                        (a, b) -> a));
        model.addAttribute("marketerNames", marketerNames);

        return "admin/group_list";
    }

    @PostMapping("/groups/create")
    public String createGroup(@RequestParam String name) {
        org.example.model.MarketingGroup group = new org.example.model.MarketingGroup();
        group.setName(name);
        // 生成 8 位数字代码
        java.util.Random random = new java.util.Random();
        String code;
        do {
            code = String.format("%08d", random.nextInt(100000000));
        } while (marketingGroupRepository.findByCode(code).isPresent());
        
        group.setCode(code);
        marketingGroupRepository.save(group);
        messageService.logAction("ADMIN", "管理员", "创建了营销组: " + name + "，代码: " + code);
        return "redirect:/admin/groups?success=created";
    }

    @PostMapping("/groups/delete")
    public String deleteGroup(@RequestParam String id) {
        marketingGroupRepository.findById(id).ifPresent(g -> {
            // 解绑所有属于该组的用户
            userRepository.findAll().stream()
                .filter(u -> id.equals(u.getMarketingGroupId()))
                .forEach(u -> {
                    u.setMarketingGroupId(null);
                    userRepository.save(u);
                });
            // 解绑所有属于该组的台子
            tableRepository.findAll().stream()
                .filter(t -> id.equals(t.getMarketingGroupId()))
                .forEach(t -> {
                    t.setMarketingGroupId(null);
                    tableRepository.save(t);
                });
            
            marketingGroupRepository.deleteById(id);
            messageService.logAction("ADMIN", "管理员", "删除了营销组: " + g.getName());
        });
        return "redirect:/admin/groups?success=deleted";
    }

    @PostMapping("/groups/update-code")
    public String updateGroupCode(@RequestParam String id, @RequestParam String code) {
        if (code == null || !code.matches("\\d{8}")) {
            return "redirect:/admin/groups?error=invalidCode";
        }

        Optional<org.example.model.MarketingGroup> existing = marketingGroupRepository.findByCode(code);
        if (existing.isPresent() && !existing.get().getId().equals(id)) {
            return "redirect:/admin/groups?error=codeExists";
        }

        marketingGroupRepository.findById(id).ifPresent(g -> {
            String oldCode = g.getCode();
            g.setCode(code);
            marketingGroupRepository.save(g);
            messageService.logAction("ADMIN", "管理员", "修改了营销组 " + g.getName() + " 的代码: " + oldCode + " -> " + code);
        });
        return "redirect:/admin/groups?success=updated";
    }

    @PostMapping("/groups/add-marketer")
    public String addMarketerToGroup(@RequestParam String groupId, @RequestParam String marketerId) {
        marketingGroupRepository.findById(groupId).ifPresent(group -> {
            userRepository.findById(marketerId).ifPresent(marketer -> {
                // 先从旧组移除 (如果有的话)
                if (marketer.getMarketingGroupId() != null) {
                    marketingGroupRepository.findById(marketer.getMarketingGroupId()).ifPresent(oldGroup -> {
                        oldGroup.getMarketerIds().remove(marketerId);
                        marketingGroupRepository.save(oldGroup);
                    });
                }
                
                marketer.setMarketingGroupId(groupId);
                userService.saveUserWithCacheEviction(marketer);
                
                group.getMarketerIds().add(marketerId);
                marketingGroupRepository.save(group);
                
                messageService.logAction("ADMIN", "管理员", "将营销 " + marketer.getNickname() + " 加入了组 " + group.getName());
            });
        });
        return "redirect:/admin/groups?success=marketerAdded";
    }

    @GetMapping("/marketing/create")
    public String createMarketerForm(Model model) {
        model.addAttribute("user", new User());
        return "admin/create_marketer";
    }

    @PostMapping("/marketing/create")
    public String createMarketer(@ModelAttribute User user) {
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setRole(Role.MARKETER);
        userService.saveUserWithCacheEviction(user);
        messageService.logAction("ADMIN", "管理员", "创建了新营销账号: " + user.getNickname());
        return "redirect:/admin/marketing?success=created";
    }

    @GetMapping("/marketing")
    public String marketerList(Model model) {
        java.util.List<User> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER"))
                .collect(java.util.stream.Collectors.toList());
        model.addAttribute("marketers", marketers);
        return "admin/marketer_list";
    }

    @PostMapping("/marketing/delete")
    public String deleteMarketer(@RequestParam String id) {
        userRepository.findById(id).ifPresent(u -> {
            tableService.deleteUserCleanup(id);
            userRepository.deleteById(id);
            messageService.logAction("ADMIN", "管理员", "删除了营销账号: " + u.getNickname());
        });
        return "redirect:/admin/marketing?success=deleted";
    }

    @PostMapping("/marketing/update-limit")
    public String updateMarketerLimit(@RequestParam String id, @RequestParam int maxTables) {
        userRepository.findById(id).ifPresent(u -> {
            u.setMaxTables(maxTables);
            userService.saveUserWithCacheEviction(u);
        });
        return "redirect:/admin/marketing?success=updated";
    }

    @PostMapping("/marketing/toggle-visibility")
    public String toggleMarketerVisibility(@RequestParam String id) {
        userRepository.findById(id).ifPresent(u -> {
            u.setVisible(!u.isVisible());
            userService.saveUserWithCacheEviction(u);
            messageService.logAction("ADMIN", "管理员", (u.isVisible() ? "开启" : "关闭") + "了营销 " + u.getNickname() + " 的对外可见性");
        });
        return "redirect:/admin/marketing?success=visibilityToggled";
    }

    @GetMapping("/users")
    public String userList(Model model) {
        model.addAttribute("users", userRepository.findAll());
        java.util.List<org.example.model.TableSpot> allTables = tableRepository.findAll();
        model.addAttribute("tables", allTables); // 传给用户列表，方便管理员分配台位
        
        java.util.Map<String, String> tableNames = allTables.stream()
                .collect(java.util.stream.Collectors.toMap(org.example.model.TableSpot::getId, org.example.model.TableSpot::getTableNumber, (a, b) -> a));
        model.addAttribute("tableNames", tableNames);
        
        java.util.Map<String, String> marketers = userRepository.findAll().stream()
                .filter(u -> u != null && u.getRole() != null && u.getRole().name().equals("MARKETER") && u.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        User::getId, 
                        u -> u.getNickname() != null ? u.getNickname() : "未知营销", 
                        (a, b) -> a));
        model.addAttribute("marketers", marketers);
        
        java.util.Map<String, String> groupNames = marketingGroupRepository.findAll().stream()
                .filter(g -> g != null && g.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        org.example.model.MarketingGroup::getId, 
                        g -> g.getName() != null ? g.getName() : "未命名组", 
                        (a, b) -> a));
        model.addAttribute("groupNames", groupNames);
        
        return "admin/user_list";
    }

    @PostMapping("/players/unbind")
    public String unbindPlayerAdmin(@RequestParam String userId) {
        tableService.unbindPlayer(userId);
        return "redirect:/admin/users?success=unbound";
    }

    @GetMapping("/virtual-customers")
    public String virtualCustomerList(Model model) {
        java.util.List<User> virtualUsers = userService.findAllVirtualUsers();
        model.addAttribute("virtualUsers", virtualUsers);
        java.util.Map<String, String> marketers = userRepository.findAll().stream()
                .filter(u -> u != null && u.getRole() != null && u.getRole().name().equals("MARKETER") && u.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        User::getId, 
                        u -> u.getNickname() != null ? u.getNickname() : "未知营销", 
                        (a, b) -> a));
        model.addAttribute("marketers", marketers);
        return "admin/virtual_customer_list";
    }

    @PostMapping("/virtual-customers/delete")
    public String deleteVirtualCustomerAdmin(@RequestParam String id) {
        tableService.deleteUserCleanup(id);
        userRepository.deleteById(id);
        return "redirect:/admin/virtual-customers?success=deleted";
    }

    @GetMapping("/users/edit/{id}")
    public String editUserForm(@PathVariable String id, Model model) {
        userRepository.findById(id).ifPresent(u -> {
            model.addAttribute("targetUser", u);
            model.addAttribute("groups", marketingGroupRepository.findAll());
        });
        return "admin/user_edit";
    }

    @PostMapping("/users/album/clear")
    public String clearUserAlbum(@RequestParam String id) {
        userRepository.findById(id).ifPresent(u -> {
            u.getAlbum().clear();
            userService.saveUserWithCacheEviction(u);
        });
        return "redirect:/admin/users/edit/" + id;
    }

    @PostMapping("/cleanup-images")
    public String cleanupImages(org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes) {
        int count = userService.cleanupUnusedImages();
        redirectAttributes.addFlashAttribute("cleanupCount", count);
        messageService.logAction("ADMIN", "管理员", "执行了冗余图片清理，共删除 " + count + " 个文件");
        return "redirect:/admin/settings?cleanupSuccess";
    }

    @PostMapping("/users/delete")
    public String deleteUser(@RequestParam String id) {
        tableService.deleteUserCleanup(id);
        userRepository.deleteById(id);
        messageService.logAction("ADMIN", "管理员", "删除了用户，ID: " + id);
        return "redirect:/admin/users?success=deleted";
    }

    @PostMapping("/users/reset-credentials")
    public String resetUserCredentials(@RequestParam String id, @RequestParam String newPhone, @RequestParam String newPassword) {
        userRepository.findById(id).ifPresent(u -> {
            u.setPhone(newPhone);
            u.setPassword(passwordEncoder.encode(newPassword));
            userService.saveUserWithCacheEviction(u);
            messageService.logAction("ADMIN", "管理员", "重置了用户凭据，ID: " + id + "，新手机号: " + newPhone);
        });
        return "redirect:/admin/users?success=reset";
    }

    @PostMapping("/users/update")
    public String updateUser(@RequestParam String id,
                             @RequestParam String phone,
                             @RequestParam(required = false) String newPassword,
                             @RequestParam String nickname,
                             @RequestParam int age,
                             @RequestParam String gender,
                             @RequestParam String role,
                             @RequestParam int maxTables,
                             @RequestParam(required = false) String marketingGroupId,
                             @RequestParam(required = false) String bio,
                             @RequestParam(required = false) String wechatId,
                             @RequestParam(required = false) String photoPath,
                             @RequestParam(required = false) String wechatQrCode,
                             @RequestParam(required = false) java.util.List<String> album,
                             @RequestParam(required = false) org.springframework.web.multipart.MultipartFile avatarFile,
                             @RequestParam(required = false) org.springframework.web.multipart.MultipartFile qrCodeFile,
                             @RequestParam(required = false) java.util.List<org.springframework.web.multipart.MultipartFile> albumFiles) {
        userRepository.findById(id).ifPresent(u -> {
            // 检查手机号冲突（如果修改了手机号）
            if (!u.getPhone().equals(phone)) {
                if (userRepository.findByPhone(phone).isPresent()) {
                    // 如果手机号已存在，且不是该用户自己（已在上面if判断过），则忽略修改手机号部分
                    // 这里简单处理：不修改手机号，继续更新其他资料。或者你可以抛出异常。
                } else {
                    u.setPhone(phone);
                }
            }
            if (newPassword != null && !newPassword.isEmpty()) {
                u.setPassword(passwordEncoder.encode(newPassword));
            }
            u.setNickname(nickname);
            u.setAge(age);
            u.setGender(gender);
            u.setRole(Role.valueOf(role));
            u.setMaxTables(maxTables);
            
            // 处理组变更对台位的影响
            String oldGroupId = u.getMarketingGroupId();
            String newGroupId = marketingGroupId != null && !marketingGroupId.trim().isEmpty() ? marketingGroupId : null;
            
            if ((oldGroupId == null && newGroupId != null) || (oldGroupId != null && !oldGroupId.equals(newGroupId))) {
                u.setMarketingGroupId(newGroupId);
                
                if (u.getRole() != null && u.getRole().name().equals("MARKETER")) {
                    // 如果营销换组了，将其名下的台位也转移到新组
                    tableRepository.findAll().stream()
                        .filter(t -> id.equals(t.getOwnerId()))
                        .forEach(t -> {
                            t.setMarketingGroupId(newGroupId);
                            tableRepository.save(t);
                        });
                } else if (u.getRole() != null && u.getRole().name().equals("CUSTOMER")) {
                    // 如果玩家换组了，且当前在桌，则强制离开（因为桌子属于旧组）
                    if (u.getCurrentTableId() != null) {
                        tableService.leaveTable(id);
                    }
                    // 解除入场验证（因为验证码是旧组营销生成的）
                    u.setVerified(false);
                    u.setVerifiedByMarketerId(null);
                }
            }

            u.setBio(bio);
            u.setWechatId(wechatId);

            // 处理头像
            if (avatarFile != null && !avatarFile.isEmpty()) {
                u.setPhotoPath(userService.saveFile(avatarFile));
            } else if (photoPath != null && !photoPath.isEmpty()) {
                u.setPhotoPath(photoPath);
            }

            // 处理微信二维码
            if (qrCodeFile != null && !qrCodeFile.isEmpty()) {
                u.setWechatQrCode(userService.saveFile(qrCodeFile));
            } else if (wechatQrCode != null && !wechatQrCode.isEmpty()) {
                u.setWechatQrCode(wechatQrCode);
            }

            // 处理相册
            if (albumFiles != null && !albumFiles.isEmpty() && albumFiles.stream().anyMatch(f -> !f.isEmpty())) {
                for (org.springframework.web.multipart.MultipartFile file : albumFiles) {
                    if (!file.isEmpty() && u.getAlbum().size() < 3) {
                        String path = userService.saveFile(file);
                        u.setAlbum(new java.util.ArrayList<>(u.getAlbum())); // 确保是可变的
                        u.getAlbum().add(path);
                    }
                }
            } else if (album != null && !album.isEmpty()) {
                u.setAlbum(new java.util.ArrayList<>(album));
            }

            userService.saveUserWithCacheEviction(u);
        });
        return "redirect:/admin/users/edit/" + id + "?success";
    }
}
