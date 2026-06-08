package org.example.service;

import jakarta.annotation.PostConstruct;
import org.example.model.TableSpot;
import org.example.model.User;
import org.example.repository.SettingsRepository;
import org.example.repository.TableRepository;
import org.example.repository.UserRepository;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class TableService {

    private final TableRepository tableRepository;
    private final UserRepository userRepository;
    private final SettingsRepository settingsRepository;
    private final MessageService messageService;
    private final UserService userService;
    private final StringRedisTemplate redisTemplate;
    private LocalDate lastBusinessDate;

    // Redis Keys
    private static final String TABLE_OCCUPANTS_PREFIX = "table:occupants:";
    private static final String TABLE_OCCUPANCY_KEY = "table:occupancy";
    private static final String AVAILABLE_TABLES_PREFIX = "tables:available:";

    private static final String JOIN_TABLE_LUA =
            "local occupants_key = KEYS[1]\n" +
            "local occupancy_key = KEYS[2]\n" +
            "local available_key = KEYS[3]\n" +
            "local table_id = ARGV[1]\n" +
            "local user_id = ARGV[2]\n" +
            "local capacity = tonumber(ARGV[3])\n" +
            "local is_customer = ARGV[4]\n" +
            "\n" +
            "local is_member = redis.call('SISMEMBER', occupants_key, user_id)\n" +
            "if is_member == 1 then return 'SUCCESS' end\n" +
            "\n" +
            "if is_customer == '1' then\n" +
            "    local count = tonumber(redis.call('HGET', occupancy_key, table_id) or '0')\n" +
            "    if count >= capacity then return 'TABLE_FULL' end\n" +
            "    redis.call('HINCRBY', occupancy_key, table_id, 1)\n" +
            "    local new_count = count + 1\n" +
            "    if new_count >= capacity then redis.call('SREM', available_key, table_id) end\n" +
            "else\n" +
            "end\n" +
            "\n" +
            "redis.call('SADD', occupants_key, user_id)\n" +
            "return 'SUCCESS'";

    public TableService(TableRepository tableRepository, UserRepository userRepository, SettingsRepository settingsRepository, MessageService messageService, UserService userService, StringRedisTemplate redisTemplate) {
        this.tableRepository = tableRepository;
        this.userRepository = userRepository;
        this.settingsRepository = settingsRepository;
        this.messageService = messageService;
        this.userService = userService;
        this.redisTemplate = redisTemplate;
    }

    public void initializeBusinessDate() {
        String lastDateStr = settingsRepository.getSettings().getLastBusinessDate();
        if (lastDateStr != null) {
            this.lastBusinessDate = LocalDate.parse(lastDateStr);
        } else {
            this.lastBusinessDate = getBusinessDate();
            saveLastBusinessDate(this.lastBusinessDate);
        }
        syncAllTableCaches();
    }

    private void syncAllTableCaches() {
        // 清理旧缓存
        redisTemplate.delete(TABLE_OCCUPANCY_KEY);
        // 获取所有可用的台位 Key 前缀
        Set<String> keys = redisTemplate.keys(TABLE_OCCUPANTS_PREFIX + "*");
        if (keys != null) redisTemplate.delete(keys);
        Set<String> availKeys = redisTemplate.keys(AVAILABLE_TABLES_PREFIX + "*");
        if (availKeys != null) redisTemplate.delete(availKeys);

        // 从 DB 同步
        List<TableSpot> tables = tableRepository.findAll();
        for (TableSpot table : tables) {
            updateTableCache(table);
        }
    }

    private void updateTableCache(TableSpot table) {
        String occupantsKey = TABLE_OCCUPANTS_PREFIX + table.getId();
        String availableKey = AVAILABLE_TABLES_PREFIX + table.getMarketingGroupId();
        
        // 1. 成员列表
        if (!table.getOccupantUserIds().isEmpty()) {
            redisTemplate.opsForSet().add(occupantsKey, table.getOccupantUserIds().toArray(new String[0]));
        }
        
        // 2. 统计客户人数
        long customerCount = table.getOccupantUserIds().stream()
                .map(id -> userService.findById(id))
                .filter(u -> u != null && u.getRole() != null && u.getRole().name().equals("CUSTOMER"))
                .count();
        
        redisTemplate.opsForHash().put(TABLE_OCCUPANCY_KEY, table.getId(), String.valueOf(customerCount));
        
        // 3. 更新可用状态
        if (customerCount < table.getCapacity()) {
            redisTemplate.opsForSet().add(availableKey, table.getId());
        } else {
            redisTemplate.opsForSet().remove(availableKey, table.getId());
        }
    }

    private void saveLastBusinessDate(LocalDate date) {
        org.example.model.AdminSettings settings = settingsRepository.getSettings();
        settings.setLastBusinessDate(date.toString());
        settingsRepository.save(settings);
    }

    public LocalDate getBusinessDate() {
        LocalDateTime now = LocalDateTime.now();
        if (now.getHour() < 6) {
            return now.toLocalDate().minusDays(1);
        }
        return now.toLocalDate();
    }

    private synchronized void checkAndResetIfNewDay() {
        LocalDate current = getBusinessDate();
        if (!current.equals(lastBusinessDate)) {
            // 删除所有台位
            tableRepository.deleteAll();
            
            // 清理 Redis
            syncAllTableCaches();

            // 重置所有用户的状态
            userRepository.findAll().forEach(u -> {
                if (!u.isVirtual()) {
                    if (u.getCurrentTableId() != null || u.isVerified()) {
                        messageService.sendNotification("SYSTEM", "系统", u.getId(), "🕕", "每日场次已结束，您的入场状态及台位信息已自动重置。");
                    }
                    u.setCurrentTableId(null);
                    u.setSwitchCount(0);
                    u.setVerified(false);
                    u.setVerifiedByMarketerId(null);
                    userService.saveUserWithCacheEviction(u);
                } else {
                    // 虚拟用户也要清空台位，但保留验证状态和归属
                    u.setCurrentTableId(null);
                    userService.saveUserWithCacheEviction(u);
                }
            });
            lastBusinessDate = current;
            saveLastBusinessDate(current);
        }
    }

    public synchronized void deleteTable(String tableId) {
        TableSpot table = tableRepository.findById(tableId).orElse(null);
        if (table != null) {
            // 清理所有在该台位的用户的状态
            java.util.Set<String> userIds = new java.util.HashSet<>(table.getOccupantUserIds());
            for (String userId : userIds) {
                User user = userService.findById(userId);
                if (user != null) {
                    user.setCurrentTableId(null);
                    userService.saveUserWithCacheEviction(user);
                }
            }
            tableRepository.deleteById(tableId);
            // 清理 Redis
            redisTemplate.opsForHash().delete(TABLE_OCCUPANCY_KEY, tableId);
            redisTemplate.delete(TABLE_OCCUPANTS_PREFIX + tableId);
            // 从可用集合中移除 (每个营销组一个集合)
            if (table != null) {
                redisTemplate.opsForSet().remove(AVAILABLE_TABLES_PREFIX + table.getMarketingGroupId(), tableId);
            }

            messageService.logAction("SYSTEM", "管理", "删除了台位 " + tableId);
        }
    }

    public synchronized void deleteAllTables() {
        // 清理所有用户的台位信息
        userRepository.findAll().forEach(u -> {
            if (u.getCurrentTableId() != null) {
                u.setCurrentTableId(null);
                userService.saveUserWithCacheEviction(u);
            }
        });
        tableRepository.deleteAll();

        // 清理 Redis
        syncAllTableCaches();

        messageService.logAction("SYSTEM", "管理", "重置并清空了所有台位");
    }

    public synchronized java.util.List<TableSpot> getTables() {
        checkAndResetIfNewDay();
        return tableRepository.findAll();
    }

    public java.util.Map<String, Long> getCustomerCounts() {
        java.util.Map<String, String> entries = redisTemplate.<String, String>opsForHash().entries(TABLE_OCCUPANCY_KEY);
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, String> entry : entries.entrySet()) {
            counts.put(entry.getKey(), Long.parseLong(entry.getValue()));
        }
        return counts;
    }

    public java.util.Set<String> getAvailableTableIds(String groupId) {
        Set<String> ids = redisTemplate.opsForSet().members(AVAILABLE_TABLES_PREFIX + groupId);
        if (ids == null) return Collections.emptySet();
        return ids;
    }

    public synchronized void deleteUserCleanup(String userId) {
        User user = userService.findById(userId);
        if (user == null) return;

        // 1. 让该用户离开当前台位
        if (user.getCurrentTableId() != null) {
            leaveTable(userId);
        }

        // 2. 如果是营销，处理其关联数据
        if (user.getRole() != null && user.getRole().name().equals("MARKETER")) {
            // 删除其创建的所有台位
            java.util.List<TableSpot> ownedTables = tableRepository.findAll().stream()
                    .filter(t -> userId.equals(t.getOwnerId()))
                    .collect(java.util.stream.Collectors.toList());
            for (TableSpot table : ownedTables) {
                deleteTable(table.getId());
            }
            
            // 重置该营销验证的所有玩家状态
            userRepository.findAll().stream()
                .filter(u -> userId.equals(u.getVerifiedByMarketerId()))
                .map(User::getId)
                .collect(java.util.stream.Collectors.toList())
                .forEach(this::unbindPlayer);
        }
    }

    public synchronized String leaveTable(String userId) {
        User user = userService.findById(userId);
        if (user == null || user.getCurrentTableId() == null) return "NOT_IN_TABLE";

        String tableId = user.getCurrentTableId();
        TableSpot table = tableRepository.findById(tableId).orElse(null);
        if (table != null) {
            table.getOccupantUserIds().remove(userId);
            tableRepository.save(table);

            // 更新 Redis
            String occupantsKey = TABLE_OCCUPANTS_PREFIX + tableId;
            redisTemplate.opsForSet().remove(occupantsKey, userId);

            if (user.getRole() != null && user.getRole().name().equals("CUSTOMER")) {
                Long newCount = redisTemplate.opsForHash().increment(TABLE_OCCUPANCY_KEY, tableId, -1);
                if (newCount != null && newCount < table.getCapacity()) {
                    redisTemplate.opsForSet().add(AVAILABLE_TABLES_PREFIX + table.getMarketingGroupId(), tableId);
                }
            }
        }

        user.setCurrentTableId(null);
        userService.saveUserWithCacheEviction(user);

        messageService.sendNotification(user.getId(), user.getNickname(), user.getId(), "👋", "您已离开台位 " + (table != null ? table.getId() : ""));
        if (table != null) {
            messageService.logAction(user.getId(), user.getNickname(), "离开了台位 " + table.getId());
        }

        return "SUCCESS";
    }

    public synchronized void unbindPlayer(String userId) {
        User user = userService.findById(userId);
        if (user != null) {
            String marketerId = user.getVerifiedByMarketerId();
            leaveTable(userId);
            user.setVerified(false);
            user.setVerifiedByMarketerId(null);
            userService.saveUserWithCacheEviction(user);
            
            messageService.sendNotification("SYSTEM", "管理操作", userId, "🔓", "您与营销的绑定已解除，入场状态已重置。");
            if (marketerId != null) {
                messageService.sendNotification("SYSTEM", "管理操作", marketerId, "⚠️", "玩家 " + user.getNickname() + " 的绑定已解除。");
            }
        }
    }

    public synchronized String movePlayer(String operatorId, String targetUserId, String tableId) {
        checkAndResetIfNewDay();
        User operator = userService.findById(operatorId);
        User targetUser = userService.findById(targetUserId);
        if (operator == null || targetUser == null) return "USER_NOT_FOUND";

        if (targetUser.getRole() != null && targetUser.getRole().name().equals("ADMIN")) return "ADMIN_CANNOT_JOIN";

        TableSpot targetTable = tableRepository.findById(tableId).orElse(null);
        if (targetTable == null) return "TABLE_NOT_FOUND";

        // 权限检查
        if (operator.getRole() != null && operator.getRole().name().equals("MARKETER")) {
            // 营销只能操作所属营销组的台位
            if (operator.getMarketingGroupId() == null || !operator.getMarketingGroupId().equals(targetTable.getMarketingGroupId())) {
                return "NOT_YOUR_MARKETER_TABLE";
            }
            
            // 营销只能移动绑定了自己的玩家，或者属于自己的虚拟用户
            boolean isMyPlayer = operator.getId().equals(targetUser.getVerifiedByMarketerId());
            boolean isMyVirtualUser = targetUser.isVirtual() && operator.getId().equals(targetUser.getOwnerId());
            if (!isMyPlayer && !isMyVirtualUser) {
                return "NOT_YOUR_PLAYER";
            }
        } else if (operator.getRole() == null || !operator.getRole().name().equals("ADMIN")) {
            return "NO_PERMISSION";
        }

        // 如果已经在该台，无需操作
        if (tableId.equals(targetUser.getCurrentTableId())) return "SUCCESS";

        // 如果是虚拟用户且缺失营销组，尝试自动补全
        if (targetUser.isVirtual() && targetUser.getMarketingGroupId() == null) {
            targetUser.setMarketingGroupId(targetTable.getMarketingGroupId());
            userService.saveUserWithCacheEviction(targetUser);
        }

        // 使用 Lua 脚本进行 Redis 原子占位
        String isCustomerStr = (targetUser.getRole() != null && targetUser.getRole().name().equals("CUSTOMER")) ? "1" : "0";
        DefaultRedisScript<String> redisScript = new DefaultRedisScript<>(JOIN_TABLE_LUA, String.class);
        String occupantsKey = TABLE_OCCUPANTS_PREFIX + tableId;
        String availableKey = AVAILABLE_TABLES_PREFIX + targetTable.getMarketingGroupId();

        String redisResult;
        try {
            redisResult = redisTemplate.execute(redisScript,
                    Arrays.asList(occupantsKey, TABLE_OCCUPANCY_KEY, availableKey),
                    tableId, targetUser.getId(), String.valueOf(targetTable.getCapacity()), isCustomerStr);
        } catch (Exception e) {
            e.printStackTrace();
            return "REDIS_ERROR";
        }

        if ("TABLE_FULL".equals(redisResult)) return "TABLE_FULL";

        // 离开旧台
        if (targetUser.getCurrentTableId() != null) {
            leaveTable(targetUserId);
        }

        // 加入新台 (强制加入不消耗换台次数)
        targetTable = tableRepository.findById(tableId).orElse(targetTable);
        targetTable.getOccupantUserIds().add(targetUserId);
        targetUser.setCurrentTableId(tableId);
        userService.saveUserWithCacheEviction(targetUser);
        tableRepository.save(targetTable);

        messageService.sendNotification(operatorId, operator.getNickname(), targetUserId, "🔄", "您已被移动到台位 " + tableId);
        messageService.logAction(operatorId, operator.getNickname(), "将玩家 " + targetUser.getNickname() + " 移动到台位 " + tableId);

        return "SUCCESS";
    }

    public synchronized String joinTable(String userId, String tableId) {
        try {
            checkAndResetIfNewDay();
            User user = userService.findById(userId);
            if (user == null) return "USER_NOT_FOUND";

            if (user.getRole() != null && user.getRole().name().equals("ADMIN")) return "ADMIN_CANNOT_JOIN";

            TableSpot table = tableRepository.findById(tableId).orElse(null);
            if (table == null) return "TABLE_NOT_FOUND";

            // 非管理员只能加入所属营销组的台位
            if (user.isVirtual() && user.getMarketingGroupId() == null) {
                user.setMarketingGroupId(table.getMarketingGroupId());
                userService.saveUserWithCacheEviction(user);
            }

            if (user.getMarketingGroupId() == null || !user.getMarketingGroupId().equals(table.getMarketingGroupId())) {
                return "NOT_YOUR_MARKETER_TABLE";
            }

            if (user.getRole() != null && user.getRole().name().equals("CUSTOMER")) {
                if (!user.isVerified()) return "NOT_VERIFIED";
            }

            // 如果已经在该台，无需重复加入
            if (tableId.equals(user.getCurrentTableId())) return "SUCCESS";

            // 变换台位次数校验（客户）
            if (user.getCurrentTableId() != null && user.getRole() != null && user.getRole().name().equals("CUSTOMER")) {
                int maxSwitches = settingsRepository.getSettings().getMaxSwitches();
                if (user.getSwitchCount() >= maxSwitches) return "MAX_SWITCHES_REACHED";
            }

            // 使用 Lua 脚本进行 Redis 原子占位
            String isCustomerStr = (user.getRole() != null && user.getRole().name().equals("CUSTOMER")) ? "1" : "0";
            DefaultRedisScript<String> redisScript = new DefaultRedisScript<>(JOIN_TABLE_LUA, String.class);
            String occupantsKey = TABLE_OCCUPANTS_PREFIX + tableId;
            String availableKey = AVAILABLE_TABLES_PREFIX + table.getMarketingGroupId();

            String redisResult;
            try {
                redisResult = redisTemplate.execute(redisScript,
                        Arrays.asList(occupantsKey, TABLE_OCCUPANCY_KEY, availableKey),
                        tableId, user.getId(), String.valueOf(table.getCapacity()), isCustomerStr);
            } catch (Exception e) {
                e.printStackTrace();
                // 如果 Redis 异常，记录日志并尝试降级或返回错误
                return "REDIS_ERROR";
            }

            if ("TABLE_FULL".equals(redisResult)) return "TABLE_FULL";

            // 成功预占位（或已在位），执行离开旧台和加入新台的持久化逻辑
            if (user.getCurrentTableId() != null) {
                if (user.getRole() != null && user.getRole().name().equals("CUSTOMER")) {
                    user.setSwitchCount(user.getSwitchCount() + 1);
                }
                leaveTable(userId); // 会处理旧台的 Redis 和 DB 同步
            }

            // 重新获取一次 table (以防 leaveTable 后状态变了，虽然 synchronized 挡住了)
            table = tableRepository.findById(tableId).orElse(table);
            table.getOccupantUserIds().add(userId);
            user.setCurrentTableId(tableId);
            
            userService.saveUserWithCacheEviction(user);
            tableRepository.save(table);

            messageService.sendNotification(userId, user.getNickname(), userId, "🍻", "您已成功加入台位 " + tableId);
            messageService.logAction(userId, user.getNickname(), "加入了台位 " + tableId);

            return "SUCCESS";
        } catch (Exception e) {
            e.printStackTrace();
            return "INTERNAL_ERROR";
        }
    }

    public synchronized boolean addTable(String tableNumber, String name, int capacity, String ownerId, String ownerNickname, String marketingGroupId) {
        if (tableNumber == null || tableNumber.trim().isEmpty()) {
            return false;
        }
        String internalId = marketingGroupId + ":" + tableNumber;
        if (tableRepository.existsById(internalId)) {
            return false;
        }
        TableSpot table = new TableSpot();
        table.setId(internalId);
        table.setTableNumber(tableNumber);
        table.setName(name);
        table.setCapacity(capacity);
        table.setOwnerId(ownerId);
        table.setOwnerNickname(ownerNickname);
        table.setMarketingGroupId(marketingGroupId);
        tableRepository.save(table);
        updateTableCache(table);
        return true;
    }
}
