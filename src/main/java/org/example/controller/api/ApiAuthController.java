package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.User;
import org.example.service.TokenService;
import org.example.service.UserService;
import org.example.util.UserUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class ApiAuthController {

    private final UserService userService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;
    private final org.example.service.MessageService messageService;

    public ApiAuthController(UserService userService, TokenService tokenService, PasswordEncoder passwordEncoder, org.example.repository.MarketingGroupRepository marketingGroupRepository, org.example.service.MessageService messageService) {
        this.userService = userService;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.marketingGroupRepository = marketingGroupRepository;
        this.messageService = messageService;
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String phone = body.get("phone");
        String password = body.get("password");

        User user = userService.findByPhone(phone);
        if (user != null && passwordEncoder.matches(password, user.getPassword())) {
            String token = tokenService.createToken(phone);
            Map<String, Object> data = new HashMap<>();
            data.put("token", token);
            data.put("user", UserUtils.toSafeUser(user));
            return ApiResponse.success(data);
        }
        return ApiResponse.error(401, "手机号或密码错误");
    }

    @PostMapping("/register")
    public ApiResponse<String> register(@RequestBody Map<String, String> body) {
        String phone = body.get("phone");
        String password = body.get("password");
        String nickname = body.get("nickname");
        String ageStr = body.get("age");
        String gender = body.get("gender");
        String groupCode = body.get("groupCode");

        if (userService.findByPhone(phone) != null) {
            return ApiResponse.error(400, "该手机号已被注册");
        }
        
        int age;
        try {
            age = Integer.parseInt(ageStr);
        } catch (NumberFormatException e) {
            return ApiResponse.error(400, "年龄格式错误");
        }

        if (age < 18) {
            return ApiResponse.error(400, "抱歉，您必须年满18岁才能注册");
        }
        
        User user = new User();
        user.setPhone(phone);
        user.setPassword(password);
        user.setNickname(nickname);
        user.setAge(age);
        user.setGender(gender);
        
        // 处理营销组代码
        if (groupCode != null && !groupCode.trim().isEmpty()) {
            java.util.Optional<org.example.model.MarketingGroup> group = marketingGroupRepository.findByCode(groupCode);
            if (group.isPresent()) {
                user.setMarketingGroupId(group.get().getId());
            } else {
                return ApiResponse.error(400, "营销组代码无效");
            }
        }
        
        userService.register(user);
        messageService.logAction(user.getId(), user.getNickname(), "新玩家注册成功");
        return ApiResponse.success("注册成功");
    }

    @GetMapping("/me")
    public ApiResponse<User> me(@RequestHeader("Authorization") String authHeader) {
        String token = authHeader.replace("Bearer ", "");
        String phone = tokenService.getPhoneByToken(token);
        if (phone != null) {
            return ApiResponse.success(UserUtils.toSafeUser(userService.findByPhone(phone)));
        }
        return ApiResponse.error(401, "未登录");
    }
}
