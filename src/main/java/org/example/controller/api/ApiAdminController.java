package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.AdminSettings;
import org.example.model.MarketingGroup;
import org.example.model.User;
import org.example.repository.MarketingGroupRepository;
import org.example.repository.SettingsRepository;
import org.example.repository.UserRepository;
import org.example.service.MessageService;
import org.example.service.TableService;
import org.example.util.UserUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
public class ApiAdminController {

    private final SettingsRepository settingsRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final MarketingGroupRepository marketingGroupRepository;
    private final TableService tableService;
    private final MessageService messageService;
    private final org.example.service.UserService userService;

    public ApiAdminController(SettingsRepository settingsRepository, UserRepository userRepository, PasswordEncoder passwordEncoder, MarketingGroupRepository marketingGroupRepository, TableService tableService, MessageService messageService, org.example.service.UserService userService) {
        this.settingsRepository = settingsRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.marketingGroupRepository = marketingGroupRepository;
        this.tableService = tableService;
        this.messageService = messageService;
        this.userService = userService;
    }

    @GetMapping("/settings")
    public ApiResponse<AdminSettings> getSettings() {
        return ApiResponse.success(settingsRepository.getSettings());
    }

    @PostMapping("/settings")
    public ApiResponse<String> updateSettings(@RequestBody AdminSettings settings) {
        settingsRepository.save(settings);
        return ApiResponse.success("设置已更新");
    }

    @GetMapping("/groups")
    public ApiResponse<Map<String, Object>> listGroups() {
        Collection<MarketingGroup> groups = marketingGroupRepository.findAll();
        List<User> allUsers = new ArrayList<>(userRepository.findAll());

        Map<String, List<User>> groupMarketersMap = groups.stream()
                .collect(Collectors.toMap(
                        MarketingGroup::getId,
                        g -> allUsers.stream()
                                .filter(u -> u != null && g.getId().equals(u.getMarketingGroupId()) && u.getRole() != null && u.getRole().name().equals("MARKETER"))
                                .collect(Collectors.toList())
                ));

        Map<String, List<User>> groupPlayersMap = groups.stream()
                .collect(Collectors.toMap(
                        MarketingGroup::getId,
                        g -> allUsers.stream()
                                .filter(u -> u != null && g.getId().equals(u.getMarketingGroupId()) && u.getRole() != null && u.getRole().name().equals("CUSTOMER"))
                                .collect(Collectors.toList())
                ));

        Map<String, Object> data = new HashMap<>();
        data.put("groups", groups);
        data.put("groupMarketersMap", groupMarketersMap);
        data.put("groupPlayersMap", groupPlayersMap);
        return ApiResponse.success(data);
    }

    @PostMapping("/groups/create")
    public ApiResponse<MarketingGroup> createGroup(@RequestBody Map<String, String> body) {
        String name = body.get("name");
        MarketingGroup group = new MarketingGroup();
        group.setName(name);
        Random random = new Random();
        String code;
        do {
            code = String.format("%08d", random.nextInt(100000000));
        } while (marketingGroupRepository.findByCode(code).isPresent());
        group.setCode(code);
        marketingGroupRepository.save(group);
        messageService.logAction("ADMIN", "管理员", "创建了营销组: " + name + "，代码: " + code);
        return ApiResponse.success(group);
    }

    @PostMapping("/groups/delete")
    public ApiResponse<String> deleteGroup(@RequestBody Map<String, String> body) {
        String id = body.get("id");
        marketingGroupRepository.findById(id).ifPresent(g -> {
            userRepository.findAll().stream()
                .filter(u -> id.equals(u.getMarketingGroupId()))
                .forEach(u -> {
                    u.setMarketingGroupId(null);
                    userService.saveUserWithCacheEviction(u);
                });
            marketingGroupRepository.deleteById(id);
            messageService.logAction("ADMIN", "管理员", "删除了营销组: " + g.getName());
        });
        return ApiResponse.success("删除成功");
    }

    @PostMapping("/groups/update-code")
    public ApiResponse<String> updateGroupCode(@RequestBody Map<String, String> body) {
        String id = body.get("id");
        String code = body.get("code");
        if (code == null || !code.matches("\\d{8}")) {
            return ApiResponse.error(400, "代码必须为8位数字");
        }

        Optional<MarketingGroup> existing = marketingGroupRepository.findByCode(code);
        if (existing.isPresent() && !existing.get().getId().equals(id)) {
            return ApiResponse.error(400, "该代码已被其他营销组使用");
        }

        Optional<MarketingGroup> groupOpt = marketingGroupRepository.findById(id);
        if (groupOpt.isPresent()) {
            MarketingGroup g = groupOpt.get();
            String oldCode = g.getCode();
            g.setCode(code);
            marketingGroupRepository.save(g);
            messageService.logAction("ADMIN", "管理员", "修改了营销组 " + g.getName() + " 的代码: " + oldCode + " -> " + code);
            return ApiResponse.success("更新成功");
        }
        return ApiResponse.error(404, "营销组不存在");
    }

    @GetMapping("/users")
    public ApiResponse<Collection<User>> listUsers() {
        return ApiResponse.success(UserUtils.toSafeUsers(userRepository.findAll()));
    }

    @PostMapping("/users/update")
    public ApiResponse<String> updateUser(@RequestBody User userUpdate) {
        userRepository.findById(userUpdate.getId()).ifPresent(u -> {
            if (userUpdate.getPhone() != null) u.setPhone(userUpdate.getPhone());
            if (userUpdate.getNickname() != null) u.setNickname(userUpdate.getNickname());
            if (userUpdate.getRole() != null) u.setRole(userUpdate.getRole());
            if (userUpdate.getMarketingGroupId() != null) u.setMarketingGroupId(userUpdate.getMarketingGroupId());
            userService.saveUserWithCacheEviction(u);
        });
        return ApiResponse.success("更新成功");
    }

    @PostMapping("/users/delete")
    public ApiResponse<String> deleteUser(@RequestBody Map<String, String> body) {
        String id = body.get("id");
        tableService.deleteUserCleanup(id);
        userRepository.deleteById(id);
        return ApiResponse.success("删除成功");
    }

    @GetMapping("/logs")
    public ApiResponse<List<org.example.model.Message>> getLogs() {
        return ApiResponse.success(messageService.getAllLogs());
    }
}
