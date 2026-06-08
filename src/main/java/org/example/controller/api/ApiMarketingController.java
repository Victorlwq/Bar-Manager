package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.User;
import org.example.repository.UserRepository;
import org.example.service.SessionService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/marketing")
public class ApiMarketingController {

    private final SessionService sessionService;
    private final UserService userService;
    private final UserRepository userRepository;
    private final org.example.service.TableService tableService;
    private final org.example.repository.TableRepository tableRepository;
    private final org.example.repository.SettingsRepository settingsRepository;
    private final org.example.service.MessageService messageService;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;

    public ApiMarketingController(SessionService sessionService, UserRepository userRepository, UserService userService, org.example.service.TableService tableService, org.example.repository.TableRepository tableRepository, org.example.repository.SettingsRepository settingsRepository, org.example.service.MessageService messageService, org.example.repository.MarketingGroupRepository marketingGroupRepository) {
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
    public ApiResponse<Map<String, Object>> dashboard(Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        Map<String, Object> data = new HashMap<>();
        data.put("marketer", marketer);
        
        if (marketer.getMarketingGroupId() != null) {
            marketingGroupRepository.findById(marketer.getMarketingGroupId()).ifPresent(group -> {
                data.put("group", group);
                List<User> groupMarketers = userRepository.findAll().stream()
                        .filter(u -> marketer.getMarketingGroupId().equals(u.getMarketingGroupId()) 
                                && u.getRole() != null && u.getRole().name().equals("MARKETER"))
                        .collect(Collectors.toList());
                data.put("groupMarketers", groupMarketers);
            });
        }
        return ApiResponse.success(data);
    }

    @PostMapping("/generate-code")
    public ApiResponse<String> generateCode(Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        String code = sessionService.generateCode(marketer.getId());
        messageService.logAction(marketer.getId(), marketer.getNickname(), "生成了入场验证码: " + code);
        return ApiResponse.success(code);
    }

    @PostMapping("/verify")
    public ApiResponse<String> verify(@RequestBody Map<String, String> body, Authentication authentication) {
        String code = body.get("code");
        String playerPhone = body.get("playerPhone"); // 可选：由营销代劳时提供
        
        String marketerId = sessionService.verifyCode(code);
        User operator = userService.findByPhone(authentication.getName());
        
        if (marketerId != null) {
            User marketer = userRepository.findById(marketerId).orElse(null);
            if (marketer == null) return ApiResponse.error(404, "营销人员不存在");

            // 核心逻辑：营销核销逻辑优化
            // 如果调用者是营销，他只能核销自己生成的码
            if (operator.getRole() != null && operator.getRole().name().equals("MARKETER")) {
                if (!operator.getId().equals(marketerId)) {
                    return ApiResponse.error(403, "您无权核销其他营销人员生成的验证码");
                }
                
                // 营销代劳核销，必须提供玩家手机号
                if (playerPhone == null || playerPhone.isEmpty()) {
                    return ApiResponse.error(400, "营销人员代劳核销请提供玩家手机号");
                }
                
                User targetPlayer = userService.findByPhone(playerPhone);
                if (targetPlayer == null) return ApiResponse.error(404, "玩家不存在");
                if (targetPlayer.getRole() != null && !targetPlayer.getRole().name().equals("CUSTOMER")) {
                    return ApiResponse.error(400, "该号码对应的用户不是玩家角色");
                }

                return performVerify(targetPlayer, marketer);
            } else {
                // 调用者是玩家本人
                if (operator.getRole() != null && !operator.getRole().name().equals("CUSTOMER")) {
                    return ApiResponse.error(400, "非玩家角色无需验证入场");
                }
                return performVerify(operator, marketer);
            }
        }
        return ApiResponse.error(400, "验证码无效或已过期");
    }

    private ApiResponse<String> performVerify(User player, User marketer) {
        if (player.getMarketingGroupId() == null || !player.getMarketingGroupId().equals(marketer.getMarketingGroupId())) {
            return ApiResponse.error(400, "该营销不属于您所在的营销组");
        }
        
        player.setVerified(true);
        player.setVerifiedByMarketerId(marketer.getId());
        userService.saveUserWithCacheEviction(player);
        
        marketer.getHistoricalPlayerIds().add(player.getId());
        userService.saveUserWithCacheEviction(marketer);

        messageService.sendNotification(marketer.getId(), marketer.getNickname(), player.getId(), "🎉", "验证成功！您已由营销 " + marketer.getNickname() + " 认证入场。");
        messageService.sendNotification(player.getId(), player.getNickname(), marketer.getId(), "👤", "玩家 " + player.getNickname() + " 成功核销入场。");
        messageService.logAction(marketer.getId(), marketer.getNickname(), "验证了玩家 " + player.getNickname() + " 入场");
        
        return ApiResponse.success("验证成功");
    }
    @GetMapping("/players")
    public ApiResponse<Map<String, Object>> getPlayers(Authentication authentication) {
        User currentUser = userService.findByPhone(authentication.getName());
        final String userGroupId = currentUser.getMarketingGroupId();
        
        if (userGroupId == null && !currentUser.getRole().name().equals("ADMIN")) {
            return ApiResponse.error(400, "尚未绑定营销组");
        }

        List<User> players = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("CUSTOMER") && u.isVerified())
                .filter(u -> {
                    if (currentUser.getRole().name().equals("ADMIN")) return true;
                    return userGroupId != null && userGroupId.equals(u.getMarketingGroupId());
                })
                .collect(Collectors.toList());

        List<org.example.model.TableSpot> tables = tableService.getTables();
        if (!currentUser.getRole().name().equals("ADMIN")) {
            tables = tables.stream()
                    .filter(t -> userGroupId != null && userGroupId.equals(t.getMarketingGroupId()))
                    .collect(Collectors.toList());
        }

        Map<String, String> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER"))
                .collect(Collectors.toMap(User::getId, u -> u.getNickname() != null ? u.getNickname() : "未知营销", (a, b) -> a));

        Map<String, Object> data = new HashMap<>();
        data.put("players", players);
        data.put("tables", tables);
        data.put("marketers", marketers);
        
        return ApiResponse.success(data);
    }

    @PostMapping("/players/unbind")
    public ApiResponse<String> unbind(@RequestBody Map<String, String> body, Authentication authentication) {
        String userId = body.get("userId");
        User operator = userService.findByPhone(authentication.getName());
        User targetUser = userRepository.findById(userId).orElse(null);
        
        if (targetUser != null && (operator.getRole().name().equals("ADMIN") || operator.getId().equals(targetUser.getVerifiedByMarketerId()))) {
            tableService.unbindPlayer(userId);
            return ApiResponse.success("成功解除绑定");
        }
        return ApiResponse.error(403, "没有权限");
    }

    @GetMapping("/virtual-customers")
    public ApiResponse<List<User>> getVirtualCustomers(Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        return ApiResponse.success(userService.findVirtualUsersByOwner(marketer.getId()));
    }

    @PostMapping("/virtual-customers/create")
    public ApiResponse<User> createVirtualCustomer(@RequestBody User user, Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        userService.createVirtualUser(user, marketer.getId());
        messageService.logAction(marketer.getId(), marketer.getNickname(), "创建了虚拟客户: " + user.getNickname());
        return ApiResponse.success(user);
    }

    @PostMapping("/virtual-customers/delete")
    public ApiResponse<String> deleteVirtualCustomer(@RequestBody Map<String, String> body, Authentication authentication) {
        String id = body.get("id");
        User marketer = userService.findByPhone(authentication.getName());
        User u = userRepository.findById(id).orElse(null);
        if (u != null && u.isVirtual() && (marketer.getRole().name().equals("ADMIN") || marketer.getId().equals(u.getOwnerId()))) {
            tableService.deleteUserCleanup(id);
            userRepository.deleteById(id);
            messageService.logAction(marketer.getId(), marketer.getNickname(), "删除了虚拟客户: " + u.getNickname());
            return ApiResponse.success("删除成功");
        }
        return ApiResponse.error(403, "无权删除");
    }

    @GetMapping("/performance")
    public ApiResponse<Map<String, Object>> getPerformance(Authentication authentication) {
        User marketer = userService.findByPhone(authentication.getName());
        List<User> historicalPlayers = marketer.getHistoricalPlayerIds().stream()
                .map(id -> userRepository.findById(id).orElse(null))
                .filter(u -> u != null)
                .collect(Collectors.toList());
        
        Map<String, Object> data = new HashMap<>();
        data.put("players", historicalPlayers);
        data.put("totalCount", historicalPlayers.size());
        
        // 简单统计今日核销
        long todayCount = historicalPlayers.stream()
                .filter(u -> u.isVerified()) // 简化逻辑，实际应根据核销时间
                .count();
        data.put("todayCount", todayCount);
        
        return ApiResponse.success(data);
    }

    @GetMapping("/list")
    public ApiResponse<Map<String, Object>> listMarketers(Authentication authentication) {
        org.example.model.AdminSettings settings = settingsRepository.getSettings();
        if (!settings.isMarketingSearchEnabled()) {
            return ApiResponse.error(403, "营销查找功能暂时关闭");
        }

        User currentUser = null;
        if (authentication != null) {
            currentUser = userService.findByPhone(authentication.getName());
        }
        
        if ("VERIFIED_ONLY".equals(settings.getMarketingVisibility())) {
            if (currentUser == null || !currentUser.isVerified()) {
                return ApiResponse.error(403, "仅限已入场用户可见");
            }
        }

        List<User> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER") && u.isVisible())
                .collect(Collectors.toList());

        if (currentUser != null && currentUser.getRole().name().equals("CUSTOMER")) {
            final String userGroupId = currentUser.getMarketingGroupId();
            marketers = marketers.stream()
                    .filter(m -> userGroupId != null && userGroupId.equals(m.getMarketingGroupId()))
                    .collect(Collectors.toList());
        }

        Map<String, String> groupNames = marketingGroupRepository.findAll().stream()
                .filter(g -> g != null && g.getId() != null)
                .collect(Collectors.toMap(org.example.model.MarketingGroup::getId, g -> g.getName() != null ? g.getName() : "未命名组", (a, b) -> a));

        List<org.example.model.TableSpot> allTables = tableRepository.findAll();
        Map<String, List<org.example.model.TableSpot>> marketerTables = marketers.stream()
                .collect(Collectors.toMap(User::getId, m -> allTables.stream().filter(t -> m.getId().equals(t.getOwnerId())).collect(Collectors.toList()), (a, b) -> a));
        
        Map<String, Object> data = new HashMap<>();
        data.put("marketers", marketers);
        data.put("marketerTables", marketerTables);
        data.put("groupNames", groupNames);
        
        return ApiResponse.success(data);
    }
}
