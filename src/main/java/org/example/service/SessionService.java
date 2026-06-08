package org.example.service;

import org.example.model.SessionCode;
import org.example.repository.SettingsRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SessionService {

    private final SettingsRepository settingsRepository;
    private final Map<String, SessionCode> activeCodes = new ConcurrentHashMap<>();

    public SessionService(SettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    public String generateCode(String marketerId) {
        // 废弃该营销之前的验证码
        activeCodes.values().removeIf(sc -> marketerId.equals(sc.getMarketerId()));

        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder();
        Random rnd = new Random();
        while (sb.length() < 4) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        String code = sb.toString();

        SessionCode sessionCode = new SessionCode();
        sessionCode.setCode(code);
        sessionCode.setMarketerId(marketerId);
        int validMinutes = settingsRepository.getSettings().getCodeValidMinutes();
        sessionCode.setExpiresAt(Instant.now().plus(validMinutes, ChronoUnit.MINUTES));
        sessionCode.setUsed(false);
        
        activeCodes.put(code, sessionCode);
        return code;
    }

    public String verifyCode(String code) {
        if (code == null) return null;
        SessionCode sessionCode = activeCodes.get(code.toUpperCase());
        if (sessionCode != null && !sessionCode.isUsed() && sessionCode.getExpiresAt().isAfter(Instant.now())) {
            sessionCode.setUsed(true); // 一次性验证码
            return sessionCode.getMarketerId();
        }
        return null;
    }
}
