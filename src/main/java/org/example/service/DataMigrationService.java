package org.example.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.*;
import org.example.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.util.List;

@Service
public class DataMigrationService implements CommandLineRunner {
    private static final Logger logger = LoggerFactory.getLogger(DataMigrationService.class);
    
    private final UserRepository userRepository;
    private final MarketingGroupRepository marketingGroupRepository;
    private final MessageRepository messageRepository;
    private final TableRepository tableRepository;
    private final TableService tableService;
    private final UserService userService;
    private final SettingsRepository settingsRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DataMigrationService(UserRepository userRepository, 
                                MarketingGroupRepository marketingGroupRepository, 
                                MessageRepository messageRepository, 
                                TableRepository tableRepository, 
                                SettingsRepository settingsRepository,
                                TableService tableService,
                                UserService userService) {
        this.userRepository = userRepository;
        this.marketingGroupRepository = marketingGroupRepository;
        this.messageRepository = messageRepository;
        this.tableRepository = tableRepository;
        this.settingsRepository = settingsRepository;
        this.tableService = tableService;
        this.userService = userService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        logger.info("Starting data migration check...");
        
        // 尝试检查表是否存在
        try {
            userRepository.count();
        } catch (Exception e) {
            logger.warn("Core tables not ready yet. This is expected on the very first run as Hibernate generates tables.");
            // 在某些环境下，这里可能需要返回，但通常 Hibernate 在 CommandLineRunner 运行前已经完成了 DDL。
        }

        // 1. 如果存在旧的 JSON 数据，优先进行迁移
        // 在迁移之前不进行任何 save 操作，确保 count() == 0 的检查准确
        try {
            if (marketingGroupRepository.count() == 0) {
                migrateMarketingGroups();
            }
            
            if (userRepository.count() == 0) {
                migrateUsers();
            }

            if (tableRepository.count() == 0) {
                migrateTables();
            }

            if (messageRepository.count() == 0) {
                migrateMessages();
            }

            if (settingsRepository.count() == 0) {
                migrateSettings();
            }
        } catch (Exception e) {
            logger.error("Error during data migration process", e);
        }

        // 2. 最后执行系统默认初始化（按需创建 Admin 或 业务日期）
        // initializeAdminUser 会检查 phone 是否已存在，所以即便迁移了也会安全跳过
        try {
            userService.initializeAdminUser();
            tableService.initializeBusinessDate();
        } catch (Exception e) {
            logger.error("Failed during system initialization.", e);
        }

        logger.info("Data migration check completed.");
    }

    private void migrateMarketingGroups() {
        File file = new File("data/marketing_groups.json");
        if (file.exists()) {
            try {
                List<MarketingGroup> groups = objectMapper.readValue(file, new TypeReference<List<MarketingGroup>>() {});
                marketingGroupRepository.saveAll(groups);
                logger.info("Migrated {} marketing groups", groups.size());
            } catch (IOException e) {
                logger.error("Failed to migrate marketing groups", e);
            }
        }
    }

    private void migrateUsers() {
        File file = new File("data/users.json");
        if (file.exists()) {
            try {
                List<User> users = objectMapper.readValue(file, new TypeReference<List<User>>() {});
                // 补全缺失字段，防止后续逻辑崩溃
                users.forEach(u -> {
                    if (u.getRole() == null) u.setRole(Role.CUSTOMER);
                    if (u.getNickname() == null) u.setNickname("用户" + u.getPhone());
                });
                userRepository.saveAll(users);
                logger.info("Migrated {} users", users.size());
            } catch (IOException e) {
                logger.error("Failed to migrate users", e);
            }
        }
    }

    private void migrateTables() {
        File file = new File("data/tables.json");
        if (file.exists()) {
            try {
                List<TableSpot> tables = objectMapper.readValue(file, new TypeReference<List<TableSpot>>() {});
                tableRepository.saveAll(tables);
                logger.info("Migrated {} tables", tables.size());
            } catch (IOException e) {
                logger.error("Failed to migrate tables", e);
            }
        }
    }

    private void migrateMessages() {
        File file = new File("data/messages.json");
        if (file.exists()) {
            try {
                List<Message> messages = objectMapper.readValue(file, new TypeReference<List<Message>>() {});
                messageRepository.saveAll(messages);
                logger.info("Migrated {} messages", messages.size());
            } catch (IOException e) {
                logger.error("Failed to migrate messages", e);
            }
        }
    }

    private void migrateSettings() {
        File file = new File("data/settings.json");
        if (file.exists()) {
            try {
                AdminSettings settings = objectMapper.readValue(file, AdminSettings.class);
                settingsRepository.save(settings);
                logger.info("Migrated admin settings");
            } catch (IOException e) {
                logger.error("Failed to migrate settings", e);
            }
        }
    }
}
