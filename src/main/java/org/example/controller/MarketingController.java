package org.example.controller;

import org.example.model.Role;
import org.example.model.User;
import org.example.repository.UserRepository;
import org.example.service.SessionService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/marketing")
public class MarketingController {

    private final SessionService sessionService;
    private final UserRepository userRepository;
    private final UserService userService;
    private final org.example.service.TableService tableService;
    private final org.example.repository.TableRepository tableRepository;
    private final org.example.repository.SettingsRepository settingsRepository;
    private final org.example.service.MessageService messageService;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;

    public MarketingController(SessionService sessionService, UserRepository userRepository, UserService userService, org.example.service.TableService tableService, org.example.repository.TableRepository tableRepository, org.example.repository.SettingsRepository settingsRepository, org.example.service.MessageService messageService, org.example.repository.MarketingGroupRepository marketingGroupRepository) {
        this.sessionService = sessionService;
        this.userRepository = userRepository;
        this.userService = userService;
        this.tableService = tableService;
        this.tableRepository = tableRepository;
        this.settingsRepository = settingsRepository;
        this.messageService = messageService;
        this.marketingGroupRepository = marketingGroupRepository;
    }

    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        loadDashboardData(authentication, model);
        return "marketing/dashboard";
    }

    @PostMapping("/generate-code")
    public String generateCode(Authentication authentication, Model model) {
        User marketer = userService.findByPhone(authentication.getName());
        String code = sessionService.generateCode(marketer.getId());
        model.addAttribute("code", code);
        messageService.logAction(marketer.getId(), marketer.getNickname(), "生成了入场验证码: " + code);
        loadDashboardData(authentication, model);
        return "marketing/dashboard";
    }

    private void loadDashboardData(Authentication authentication, Model model) {
        User marketer = userService.findByPhone(authentication.getName());
        model.addAttribute("marketer", marketer);
        if (marketer.getMarketingGroupId() != null) {
            marketingGroupRepository.findById(marketer.getMarketingGroupId()).ifPresent(group -> {
                model.addAttribute("group", group);
                List<User> groupMarketers = userRepository.findAll().stream()
                        .filter(u -> marketer.getMarketingGroupId().equals(u.getMarketingGroupId()) 
                                && u.getRole() != null && u.getRole().name().equals("MARKETER"))
                        .collect(Collectors.toList());
                model.addAttribute("groupMarketers", groupMarketers);
            });
        }
    }

    @GetMapping("/players")
    public String groupPlayers(Authentication authentication, Model model) {
        User currentUser = userService.findByPhone(authentication.getName());
        if (currentUser == null) return "redirect:/login";

        final String userGroupId = currentUser.getMarketingGroupId();
        
        // 只有管理员可以无组查看
        if (userGroupId == null && !currentUser.getRole().name().equals("ADMIN")) {
            return "redirect:/profile/edit?error=needGroup";
        }

        List<User> players = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("CUSTOMER") && u.isVerified())
                .filter(u -> {
                    if (currentUser.getRole().name().equals("ADMIN")) return true;
                    return userGroupId != null && userGroupId.equals(u.getMarketingGroupId());
                })
                .collect(Collectors.toList());

        model.addAttribute("players", players);
        model.addAttribute("currentUser", currentUser);
        
        // 如果是营销或管理员，提供分配台位的数据
        if (!currentUser.getRole().name().equals("CUSTOMER")) {
            java.util.List<org.example.model.TableSpot> tables = tableService.getTables();
            if (!currentUser.getRole().name().equals("ADMIN")) {
                tables = tables.stream()
                        .filter(t -> userGroupId != null && userGroupId.equals(t.getMarketingGroupId()))
                        .collect(Collectors.toList());
            }
            model.addAttribute("tables", tables);
        }

        // 获取营销昵称映射
        java.util.Map<String, String> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER"))
                .collect(java.util.stream.Collectors.toMap(User::getId, u -> u.getNickname() != null ? u.getNickname() : "未知营销", (a, b) -> a));
        model.addAttribute("marketers", marketers);

        java.util.Map<String, String> tableNames = tableService.getTables().stream()
                .collect(java.util.stream.Collectors.toMap(org.example.model.TableSpot::getId, org.example.model.TableSpot::getTableNumber, (a, b) -> a));
        model.addAttribute("tableNames", tableNames);

        return "marketing/players";
    }

    @PostMapping("/players/unbind")
    public String unbindPlayer(@RequestParam String userId, Authentication authentication) {
        User operator = userService.findByPhone(authentication.getName());
        User targetUser = userRepository.findById(userId).orElse(null);
        
        if (targetUser != null && operator.getId().equals(targetUser.getVerifiedByMarketerId())) {
            tableService.unbindPlayer(userId);
            return "redirect:/marketing/players?success=unbound";
        }
        return "redirect:/marketing/players?error=noPermission";
    }

    @GetMapping("/performance")
    public String performance(Authentication authentication, Model model) {
        User marketer = userService.findByPhone(authentication.getName());
        List<User> historicalPlayers = marketer.getHistoricalPlayerIds().stream()
                .map(id -> userRepository.findById(id).orElse(null))
                .filter(u -> u != null)
                .collect(Collectors.toList());
        model.addAttribute("players", historicalPlayers);
        return "marketing/performance";
    }

    @GetMapping("/list")
    public String listMarketers(@RequestParam(required = false) String groupId, Model model, Authentication authentication) {
        org.example.model.AdminSettings settings = settingsRepository.getSettings();
        if (!settings.isMarketingSearchEnabled()) {
            return "redirect:/home?error=marketingDisabled";
        }

        User currentUser = null;
        if (authentication != null && authentication.isAuthenticated()) {
            currentUser = userService.findByPhone(authentication.getName());
        }

        if ("VERIFIED_ONLY".equals(settings.getMarketingVisibility())) {
            if (currentUser == null || !currentUser.isVerified()) {
                return "redirect:/login?error=verifiedOnly";
            }
        }

        List<User> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER") && u.isVisible())
                .collect(Collectors.toList());

        // 数据隔离：玩家只能看到所属营销组的营销
        if (currentUser != null && currentUser.getRole() != null && currentUser.getRole().name().equals("CUSTOMER")) {
            final String userGroupId = currentUser.getMarketingGroupId();
            marketers = marketers.stream()
                    .filter(m -> userGroupId != null && userGroupId.equals(m.getMarketingGroupId()))
                    .collect(Collectors.toList());
        }

        java.util.Map<String, String> groupNames = marketingGroupRepository.findAll().stream()
                .filter(g -> g != null && g.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        org.example.model.MarketingGroup::getId, 
                        g -> g.getName() != null ? g.getName() : "未命名组", 
                        (a, b) -> a));

        // 预处理每个营销的台位列表
        java.util.List<org.example.model.TableSpot> allTables = tableRepository.findAll();
        java.util.Map<String, java.util.List<org.example.model.TableSpot>> marketerTables = marketers.stream()
                .filter(m -> m != null && m.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        User::getId,
                        m -> allTables.stream()
                                .filter(t -> t != null && m.getId().equals(t.getOwnerId()))
                                .collect(java.util.stream.Collectors.toList()),
                        (a, b) -> a));
        
        model.addAttribute("marketers", marketers);
        model.addAttribute("marketerTables", marketerTables);
        model.addAttribute("groupNames", groupNames);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("groupId", groupId);
        return "marketing/list";
    }

    @GetMapping("/virtual-customers")
    public String virtualCustomers(Authentication authentication, Model model) {
        User marketer = userService.findByPhone(authentication.getName());
        List<User> virtualUsers = userService.findVirtualUsersByOwner(marketer.getId());
        model.addAttribute("virtualUsers", virtualUsers);
        
        java.util.Map<String, String> tableNames = tableService.getTables().stream()
                .collect(java.util.stream.Collectors.toMap(org.example.model.TableSpot::getId, org.example.model.TableSpot::getTableNumber, (a, b) -> a));
        model.addAttribute("tableNames", tableNames);
        
        return "marketing/virtual_customers";
    }

    @PostMapping("/virtual-customers/create")
    public String createVirtualCustomer(@org.springframework.web.bind.annotation.ModelAttribute User user, 
                                       @org.springframework.web.bind.annotation.RequestParam("avatarFile") org.springframework.web.multipart.MultipartFile avatarFile,
                                       Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        if (avatarFile != null && !avatarFile.isEmpty()) {
            String photoPath = userService.saveFile(avatarFile);
            user.setPhotoPath(photoPath);
            // 虚拟客户上传的照片同时作为相册的第一张图
            if (user.getAlbum() == null) user.setAlbum(new java.util.ArrayList<>());
            user.getAlbum().add(photoPath);
        }
        userService.createVirtualUser(user, marketer.getId());
        messageService.logAction(marketer.getId(), marketer.getNickname(), "创建了虚拟客户: " + user.getNickname());
        return "redirect:/marketing/virtual-customers?success";
    }

    @PostMapping("/virtual-customers/delete")
    public String deleteVirtualCustomer(@org.springframework.web.bind.annotation.RequestParam String id, Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        userRepository.findById(id).ifPresent(u -> {
            if (u.isVirtual() && marketer.getId().equals(u.getOwnerId())) {
                tableService.deleteUserCleanup(id);
                userRepository.deleteById(id);
                messageService.logAction(marketer.getId(), marketer.getNickname(), "删除了虚拟客户: " + u.getNickname());
            }
        });
        return "redirect:/marketing/virtual-customers?success=deleted";
    }
}
