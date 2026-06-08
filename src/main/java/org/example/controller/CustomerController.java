package org.example.controller;

import org.example.model.User;
import org.example.service.SessionService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class CustomerController {

    private final SessionService sessionService;
    private final UserService userService;
    private final org.example.repository.UserRepository userRepository;
    private final org.example.service.MessageService messageService;

    public CustomerController(SessionService sessionService, UserService userService, org.example.repository.UserRepository userRepository, org.example.service.MessageService messageService) {
        this.sessionService = sessionService;
        this.userService = userService;
        this.userRepository = userRepository;
        this.messageService = messageService;
    }

    @PostMapping("/verify-code")
    public String verifyCode(@RequestParam String code, Authentication authentication) {
        String marketerId = sessionService.verifyCode(code);
        if (marketerId != null) {
            User user = userService.findByPhone(authentication.getName());
            User marketer = userService.findById(marketerId);
            
            if (user != null && marketer != null) {
                // 检查营销和玩家是否在同一个营销组
                if (user.getMarketingGroupId() == null || !user.getMarketingGroupId().equals(marketer.getMarketingGroupId())) {
                    return "redirect:/home?error=notSameGroup";
                }
                
                user.setVerified(true);
                user.setVerifiedByMarketerId(marketerId);
                userService.saveUserWithCacheEviction(user); // 确保状态持久化并清除缓存
                
                // 记录到营销的历史业绩中
                marketer.getHistoricalPlayerIds().add(user.getId());
                userService.saveUserWithCacheEviction(marketer);
                
                messageService.sendNotification(marketer.getId(), marketer.getNickname(), user.getId(), "🎉", "验证成功！您已由营销 " + marketer.getNickname() + " 认证入场。");
                messageService.sendNotification(user.getId(), user.getNickname(), marketer.getId(), "👤", "新玩家 " + user.getNickname() + " 使用您的验证码成功入场。");
                messageService.logAction(marketer.getId(), marketer.getNickname(), "验证了玩家 " + user.getNickname() + " 入场");
                
                return "redirect:/home?verified";
            }
        }
        return "redirect:/home?error=invalidCode";
    }
}
