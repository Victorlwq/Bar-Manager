package org.example.controller;

import org.example.model.User;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class AuthController {

    private final UserService userService;
    private final org.example.service.MessageService messageService;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;
    private final org.example.repository.TableRepository tableRepository;

    public AuthController(UserService userService, org.example.service.MessageService messageService, org.example.repository.MarketingGroupRepository marketingGroupRepository, org.example.repository.TableRepository tableRepository) {
        this.userService = userService;
        this.messageService = messageService;
        this.marketingGroupRepository = marketingGroupRepository;
        this.tableRepository = tableRepository;
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/register")
    public String registerForm(@org.springframework.web.bind.annotation.RequestParam(required = false) String groupId, Model model) {
        model.addAttribute("user", new User());
        if (groupId != null && !groupId.trim().isEmpty()) {
            marketingGroupRepository.findById(groupId).ifPresent(group -> {
                model.addAttribute("groupCode", group.getCode());
            });
        }
        return "register";
    }

    @PostMapping("/register")
    public String register(@ModelAttribute User user, @org.springframework.web.bind.annotation.RequestParam(required = false) String groupCode) {
        if (userService.findByPhone(user.getPhone()) != null) {
            return "redirect:/register?error=exists";
        }
        if (user.getAge() < 18) {
            return "redirect:/register?error=tooYoung";
        }
        
        // 处理营销组代码
        if (groupCode != null && !groupCode.trim().isEmpty()) {
            java.util.Optional<org.example.model.MarketingGroup> group = marketingGroupRepository.findByCode(groupCode);
            if (group.isPresent()) {
                user.setMarketingGroupId(group.get().getId());
            } else {
                return "redirect:/register?error=invalidGroupCode";
            }
        }
        
        userService.register(user);
        messageService.logAction(user.getId(), user.getNickname(), "新玩家注册成功");
        return "redirect:/login?registered";
    }

    @GetMapping("/home")
    public String home(Authentication authentication, Model model) {
        if (authentication != null) {
            User user = userService.findByPhone(authentication.getName());
            if (user != null) {
                model.addAttribute("currentUser", user);
                model.addAttribute("unreadCount", messageService.getUnreadCount(user.getId()));
                
                // 如果是营销人员，加载营销组信息
                if (user.getRole() != null && user.getRole().name().equals("MARKETER") && user.getMarketingGroupId() != null) {
                    marketingGroupRepository.findById(user.getMarketingGroupId()).ifPresent(group -> {
                        model.addAttribute("group", group);
                    });
                }
                
                // 如果用户已经加入台位，增加一个提醒
                if (user.getCurrentTableId() != null) {
                    org.example.model.TableSpot table = tableRepository.findById(user.getCurrentTableId()).orElse(null);
                    model.addAttribute("currentTable", table != null ? table.getTableNumber() : "未知");
                    model.addAttribute("currentTableId", user.getCurrentTableId());
                }
            }
        }
        return "home";
    }

    @GetMapping("/")
    public String index() {
        return "redirect:/tables";
    }
}
