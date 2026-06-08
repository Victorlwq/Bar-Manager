package org.example.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class TokenService {
    private static final String TOKEN_PREFIX = "token:";
    private final StringRedisTemplate redisTemplate;

    public TokenService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public String createToken(String phone) {
        String token = UUID.randomUUID().toString().replace("-", "");
        // 默认有效期 24 小时
        redisTemplate.opsForValue().set(TOKEN_PREFIX + token, phone, 24, TimeUnit.HOURS);
        return token;
    }

    public String getPhoneByToken(String token) {
        if (token == null) return null;
        return redisTemplate.opsForValue().get(TOKEN_PREFIX + token);
    }

    public void removeToken(String token) {
        if (token != null) {
            redisTemplate.delete(TOKEN_PREFIX + token);
        }
    }
}
