package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.TableSpot;
import org.example.model.User;
import org.example.repository.MarketingGroupRepository;
import org.example.repository.TableRepository;
import org.example.repository.UserRepository;
import org.example.service.TableService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/tables")
public class ApiTableController {

    private final TableService tableService;
    private final UserService userService;
    private final UserRepository userRepository;
    private final TableRepository tableRepository;
    private final MarketingGroupRepository marketingGroupRepository;
    private final org.example.service.MessageService messageService;

    public ApiTableController(TableService tableService, UserService userService, UserRepository userRepository, TableRepository tableRepository, MarketingGroupRepository marketingGroupRepository, org.example.service.MessageService messageService) {
        this.tableService = tableService;
        this.userService = userService;
        this.userRepository = userRepository;
        this.tableRepository = tableRepository;
        this.marketingGroupRepository = marketingGroupRepository;
        this.messageService = messageService;
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> list(
            @RequestParam(required = false) String groupId,
            Authentication authentication) {
        User user = (authentication != null) ? userService.findByPhone(authentication.getName()) : null;
        List<TableSpot> tables = tableService.getTables();

        // 尝试自动填充 groupId (如果用户已登录且未提供 groupId)
        if (groupId == null && user != null && user.getRole() != null) {
            groupId = user.getMarketingGroupId();
        }

        // 数据隔离
        if (user != null && user.getRole() != null && user.getRole().name().equals("ADMIN")) {
            // 管理员看所有
        } else if (groupId != null) {
            // 游客或指定组访问
            final String finalGroupId = groupId;
            tables = tables.stream()
                    .filter(t -> finalGroupId.equals(t.getMarketingGroupId()))
                    .collect(Collectors.toList());
        } else {
            // 未登录且没传 groupId，返回空列表
            tables = java.util.Collections.emptyList();
        }

        Map<String, String> groupNames = marketingGroupRepository.findAll().stream()
                .filter(g -> g != null && g.getId() != null)
                .collect(Collectors.toMap(
                        org.example.model.MarketingGroup::getId,
                        g -> g.getName() != null ? g.getName() : "未命名组",
                        (a, b) -> a));

        Map<String, Long> customerCounts = tableService.getCustomerCounts();

        Map<String, Object> result = new HashMap<>();
        result.put("tables", tables);
        result.put("customerCounts", customerCounts);
        result.put("groupNames", groupNames);
        result.put("currentUser", user);

        return ApiResponse.success(result);
    }

    @GetMapping("/t/{id:.+}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String id, Authentication authentication) {
        User user = (authentication != null) ? userService.findByPhone(authentication.getName()) : null;
        TableSpot table = tableService.getTables().stream()
                .filter(t -> t.getId().equals(id))
                .findFirst().orElse(null);

        if (table == null) return ApiResponse.error(404, "台位不存在");
        
        // 放宽查看权限：登录用户即可查看台位列表和人员情况
        // 但 joinTable 会通过 TableService 强制执行验证码逻辑和营销组绑定
        
        List<User> occupants = table.getOccupantUserIds().stream()
                .map(userId -> userRepository.findById(userId).orElse(null))
                .filter(u -> u != null)
                .collect(Collectors.toList());

        Map<String, Object> result = new HashMap<>();
        result.put("table", table);
        result.put("occupants", org.example.util.UserUtils.toSafeUsers(occupants));
        result.put("currentUser", user);

        return ApiResponse.success(result);
    }

    @PostMapping("/join")
    public ApiResponse<String> join(@RequestBody Map<String, String> body, Authentication authentication) {
        String tableId = body.get("tableId");
        User user = userService.findByPhone(authentication.getName());
        String result = tableService.joinTable(user.getId(), tableId);
        if ("SUCCESS".equals(result)) {
            return ApiResponse.success("加入成功");
        }
        return ApiResponse.error(400, result);
    }

    @PostMapping("/admin-join")
    public ApiResponse<String> adminJoin(@RequestBody Map<String, String> body, Authentication authentication) {
        String playerPhone = body.get("playerPhone");
        String tableId = body.get("tableId");
        User operator = userService.findByPhone(authentication.getName());
        User targetPlayer = userService.findByPhone(playerPhone);
        
        if (targetPlayer == null) return ApiResponse.error(404, "玩家不存在");
        
        // 权限检查
        boolean canManage = false;
        if (operator.getRole().name().equals("ADMIN")) {
            canManage = true;
        } else if (operator.getRole().name().equals("MARKETER")) {
            TableSpot table = tableRepository.findById(tableId).orElse(null);
            if (table != null && operator.getId().equals(table.getOwnerId())) {
                canManage = true;
            }
        }
        
        if (!canManage) return ApiResponse.error(403, "无权操作该台位");
        
        // 自动帮未验证玩家核销（如果操作者是营销且玩家在该组）
        if (!targetPlayer.isVerified() && operator.getRole().name().equals("MARKETER")) {
            if (operator.getMarketingGroupId() != null && operator.getMarketingGroupId().equals(targetPlayer.getMarketingGroupId())) {
                targetPlayer.setVerified(true);
                targetPlayer.setVerifiedByMarketerId(operator.getId());
                userService.saveUserWithCacheEviction(targetPlayer);
                
                operator.getHistoricalPlayerIds().add(targetPlayer.getId());
                userService.saveUserWithCacheEviction(operator);
            }
        }

        String result = tableService.joinTable(targetPlayer.getId(), tableId);
        if ("SUCCESS".equals(result)) {
            return ApiResponse.success("添加成功");
        }
        return ApiResponse.error(400, result);
    }

    @PostMapping("/kick")
    public ApiResponse<String> kick(@RequestBody Map<String, String> body, Authentication authentication) {
        String userId = body.get("userId");
        String tableId = body.get("tableId");
        User operator = userService.findByPhone(authentication.getName());
        User targetUser = userRepository.findById(userId).orElse(null);
        
        if (targetUser == null) return ApiResponse.error(404, "用户不存在");

        boolean canKick = false;
        if (operator.getRole().name().equals("ADMIN")) {
            canKick = true;
        } else if (operator.getRole().name().equals("MARKETER")) {
            TableSpot table = tableService.getTables().stream().filter(t -> t.getId().equals(tableId)).findFirst().orElse(null);
            if (table != null && operator.getId().equals(table.getOwnerId())) {
                canKick = true;
            } else if (operator.getId().equals(targetUser.getVerifiedByMarketerId())) {
                canKick = true;
            }
        }

        if (canKick) {
            tableService.leaveTable(userId);
            return ApiResponse.success("踢出成功");
        }
        return ApiResponse.error(403, "无权执行此操作");
    }

    @PostMapping("/move")
    public ApiResponse<String> move(@RequestBody Map<String, String> body, Authentication authentication) {
        String userId = body.get("userId");
        String targetTableId = body.get("targetTableId");
        User operator = userService.findByPhone(authentication.getName());
        String result = tableService.movePlayer(operator.getId(), userId, targetTableId);
        
        if ("SUCCESS".equals(result)) {
            return ApiResponse.success("移动成功");
        }
        return ApiResponse.error(400, result);
    }

    @PostMapping("/manage/add")
    public ApiResponse<String> add(@RequestBody Map<String, Object> body, Authentication authentication) {
        String id = (String) body.get("id");
        String name = (String) body.get("name");
        int capacity = Integer.parseInt(body.get("capacity").toString());
        User user = userService.findByPhone(authentication.getName());

        if (user.getRole().name().equals("MARKETER")) {
            long count = tableService.getTables().stream()
                    .filter(t -> user.getId().equals(t.getOwnerId()))
                    .count();
            if (count >= user.getMaxTables()) {
                return ApiResponse.error(400, "已达到最大创建台位限制");
            }
        }
        
        boolean success = tableService.addTable(id, name, capacity, user.getId(), user.getNickname(), user.getMarketingGroupId());
        if (!success) {
            return ApiResponse.error(400, "该台位编号已存在");
        }
        
        messageService.logAction(user.getId(), user.getNickname(), "新增了台位: " + id + " (" + name + ")");
        
        return ApiResponse.success("新增成功");
    }

    @PostMapping("/manage/update")
    public ApiResponse<String> update(@RequestBody Map<String, Object> body, Authentication authentication) {
        String id = (String) body.get("id");
        int capacity = Integer.parseInt(body.get("capacity").toString());

        TableSpot table = tableRepository.findById(id).orElse(null);
        if (table != null) {
            table.setCapacity(capacity);
            tableRepository.save(table);

            // 同步 Redis
            tableService.initializeBusinessDate(); // 重新同步或写一个 updateTableCache

            User user = userService.findByPhone(authentication.getName());
            messageService.logAction(user.getId(), user.getNickname(), "更新了台位 " + id + " 的容量为 " + capacity);
            return ApiResponse.success("更新成功");
        }
        return ApiResponse.error(404, "台位不存在");
    }

    @PostMapping("/manage/delete")
    public ApiResponse<String> delete(@RequestBody Map<String, String> body, Authentication authentication) {
        String id = body.get("id");
        tableService.deleteTable(id);
        return ApiResponse.success("删除成功");
    }

    @PostMapping("/manage/reset")
    public ApiResponse<String> reset(Authentication authentication) {
        tableService.deleteAllTables();
        return ApiResponse.success("重置成功");
    }
}
