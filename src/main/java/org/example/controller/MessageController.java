package org.example.controller;

import org.example.model.Message;
import org.example.model.User;
import org.example.repository.UserRepository;
import org.example.service.MessageService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.stream.Collectors;

@Controller
public class MessageController {
    private final MessageService messageService;
    private final UserService userService;

    private final UserRepository userRepository;

    public MessageController(MessageService messageService, UserService userService, UserRepository userRepository) {
        this.messageService = messageService;
        this.userService = userService;
        this.userRepository = userRepository;
    }

    @GetMapping("/messages")
    public String viewMessages(Authentication authentication, Model model) {
        User user = userService.findByPhone(authentication.getName());
        List<Message> userMessages = messageService.getMessagesForUser(user.getId());
        model.addAttribute("messages", userMessages);
        model.addAttribute("unreadCount", messageService.getUnreadCount(user.getId()));
        
        // 标记所有为已读
        messageService.markAsRead(user.getId());
        
        return "messages";
    }

    @GetMapping("/admin/logs")
    public String viewLogs(Model model) {
        List<Message> allLogs = messageService.getAllLogs();
        model.addAttribute("logs", allLogs);
        return "admin/logs";
    }

    @GetMapping("/admin/marketer-logs")
    public String viewMarketerLogs(@RequestParam(required = false) String marketerId, Model model) {
        List<Message> logs;
        if (marketerId != null && !marketerId.isEmpty()) {
            logs = messageService.getLogsByMarketer(marketerId);
        } else {
            logs = messageService.getAllLogs().stream()
                    .filter(m -> "ACTION".equals(m.getType()) || "NOTIFICATION".equals(m.getType()))
                    .collect(Collectors.toList());
        }
        
        List<User> marketers = userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("MARKETER"))
                .collect(Collectors.toList());
        
        model.addAttribute("logs", logs);
        model.addAttribute("marketers", marketers);
        model.addAttribute("selectedMarketerId", marketerId);
        return "admin/marketer_logs";
    }
}
