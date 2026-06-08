package org.example.config;

import org.example.model.User;
import org.example.service.MessageService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalModelAdvice {

    private final MessageService messageService;
    private final UserService userService;

    public GlobalModelAdvice(MessageService messageService, UserService userService) {
        this.messageService = messageService;
        this.userService = userService;
    }

    @ModelAttribute
    public void addUnreadCount(Authentication authentication, Model model) {
        if (authentication != null && authentication.isAuthenticated()) {
            User user = userService.findByPhone(authentication.getName());
            if (user != null) {
                model.addAttribute("unreadCount", messageService.getUnreadCount(user.getId()));
            }
        }
    }
}
