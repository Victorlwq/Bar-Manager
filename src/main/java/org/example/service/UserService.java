package org.example.service;

import jakarta.annotation.PostConstruct;
import org.example.model.Role;
import org.example.model.User;
import org.example.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.UUID;

@Service
public class UserService implements UserDetailsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTemplate<String, Object> redisTemplate;
    private static final String CACHED_USER_PREFIX = "user:phone:";
    private static final String CACHED_USER_ID_PREFIX = "user:id:";

    @Value("${upload.path}")
    private String uploadPath;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, RedisTemplate<String, Object> redisTemplate) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.redisTemplate = redisTemplate;
    }

    public void initializeAdminUser() {
        // 初始化 Admin 账号 (按手机号检查，确保默认管理账号始终可用)
        if (userRepository.findByPhone("admin").isEmpty()) {
            User admin = new User();
            admin.setId(UUID.randomUUID().toString());
            admin.setPhone("admin");
            admin.setNickname("系统管理员");
            admin.setPassword(passwordEncoder.encode("admin123"));
            admin.setRole(Role.ADMIN);
            userRepository.save(admin);
        }
    }

    @Override
    public UserDetails loadUserByUsername(String phone) throws UsernameNotFoundException {
        User user = userRepository.findByPhone(phone)
                .orElseThrow(() -> new UsernameNotFoundException("用户不存在: " + phone));

        return new org.springframework.security.core.userdetails.User(
                user.getPhone(),
                user.getPassword(),
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }

    public void register(User user) {
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setRole(Role.CUSTOMER);
        saveUserWithCacheEviction(user);
    }

    public void createVirtualUser(User user, String ownerId) {
        user.setId(UUID.randomUUID().toString());
        user.setVirtual(true);
        user.setOwnerId(ownerId);
        user.setRole(Role.CUSTOMER);
        user.setVerified(true);
        // 自动设置营销组ID为创建者的营销组
        userRepository.findById(ownerId).ifPresent(owner -> {
            user.setMarketingGroupId(owner.getMarketingGroupId());
        });
        user.setPassword("VIRTUAL_USER_NO_PASSWORD");
        user.setPhone("V_" + UUID.randomUUID().toString().substring(0, 8));
        saveUserWithCacheEviction(user);
    }

    public java.util.List<User> findVirtualUsersByOwner(String ownerId) {
        return userRepository.findByVirtualTrueAndOwnerId(ownerId);
    }

    public java.util.List<User> findAllVirtualUsers() {
        return userRepository.findByVirtualTrue();
    }
    
    public User findByPhone(String phone) {
        if (phone == null) return null;
        String key = CACHED_USER_PREFIX + phone;
        
        // 1. 查询缓存 (旁路缓存 - 读)
        try {
            User cachedUser = (User) redisTemplate.opsForValue().get(key);
            if (cachedUser != null) {
                return cachedUser;
            }
        } catch (Exception e) {
            // 缓存查询失败，降级查数据库
            e.printStackTrace();
        }

        // 2. 缓存未命中，查数据库
        User user = userRepository.findByPhone(phone).orElse(null);
        
        // 3. 写入缓存，设置 1 小时有效期
        if (user != null) {
            try {
                redisTemplate.opsForValue().set(key, user, 1, java.util.concurrent.TimeUnit.HOURS);
                // 同时写入 ID 映射缓存
                redisTemplate.opsForValue().set(CACHED_USER_ID_PREFIX + user.getId(), user, 1, java.util.concurrent.TimeUnit.HOURS);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        
        return user;
    }

    public User findById(String id) {
        if (id == null) return null;
        String key = CACHED_USER_ID_PREFIX + id;

        try {
            User cachedUser = (User) redisTemplate.opsForValue().get(key);
            if (cachedUser != null) {
                return cachedUser;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        User user = userRepository.findById(id).orElse(null);

        if (user != null) {
            try {
                redisTemplate.opsForValue().set(key, user, 1, java.util.concurrent.TimeUnit.HOURS);
                // 同时写入 Phone 映射缓存
                redisTemplate.opsForValue().set(CACHED_USER_PREFIX + user.getPhone(), user, 1, java.util.concurrent.TimeUnit.HOURS);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return user;
    }

    /**
     * 保存用户并执行缓存双删策略
     */
    public void saveUserWithCacheEviction(User user) {
        if (user == null) return;
        String phoneKey = user.getPhone() != null ? CACHED_USER_PREFIX + user.getPhone() : null;
        String idKey = user.getId() != null ? CACHED_USER_ID_PREFIX + user.getId() : null;

        // 1. 第一次删除缓存
        if (phoneKey != null) redisTemplate.delete(phoneKey);
        if (idKey != null) redisTemplate.delete(idKey);

        // 2. 更新数据库
        userRepository.save(user);

        // 3. 异步延迟第二次删除缓存 (缓存双删)
        new Thread(() -> {
            try {
                Thread.sleep(500); // 延迟 500ms
                if (phoneKey != null) redisTemplate.delete(phoneKey);
                if (idKey != null) redisTemplate.delete(idKey);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
    }

    public String saveFile(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        try {
            File dir = new File(uploadPath);
            if (!dir.exists()) dir.mkdirs();

            String filename = UUID.randomUUID().toString() + "_" + file.getOriginalFilename();
            Path path = Paths.get(uploadPath, filename);
            Files.write(path, file.getBytes());
            return "/uploads/" + filename;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    public boolean isProfileComplete(User user) {
        if (user == null) return false;
        if (user.getRole() != null && (user.getRole().name().equals("ADMIN") || user.getRole().name().equals("MARKETER"))) return true;

        boolean hasNickname = user.getNickname() != null && !user.getNickname().trim().isEmpty();
        boolean hasPhoto = (user.getPhotoPath() != null && !user.getPhotoPath().isEmpty())
                || (user.getAlbum() != null && !user.getAlbum().isEmpty());

        return hasNickname && hasPhoto;
    }

    public int cleanupUnusedImages() {
        java.util.Set<String> usedFiles = new java.util.HashSet<>();
        userRepository.findAll().forEach(u -> {
            if (u.getPhotoPath() != null) usedFiles.add(u.getPhotoPath().replace("/uploads/", ""));
            if (u.getWechatQrCode() != null) usedFiles.add(u.getWechatQrCode().replace("/uploads/", ""));
            if (u.getAlbum() != null) {
                u.getAlbum().forEach(img -> usedFiles.add(img.replace("/uploads/", "")));
            }
        });

        int deletedCount = 0;
        File dir = new File(uploadPath);
        if (dir.exists() && dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile() && !usedFiles.contains(file.getName())) {
                        if (file.delete()) {
                            deletedCount++;
                        }
                    }
                }
            }
        }
        return deletedCount;
    }
}
