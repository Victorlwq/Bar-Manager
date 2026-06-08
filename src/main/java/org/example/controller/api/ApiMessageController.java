package org.example.controller.api;

import org.example.dto.ApiResponse;
import org.example.model.Message;
import org.example.model.User;
import org.example.service.MessageService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/messages")
public class ApiMessageController {
    private final MessageService messageService;
    private final UserService userService;

    public ApiMessageController(MessageService messageService, UserService userService) {
        this.messageService = messageService;
        this.userService = userService;
    }

    @GetMapping
    public ApiResponse<List<Message>> list(Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        List<Message> userMessages = messageService.getMessagesForUser(user.getId());
        messageService.markAsRead(user.getId());
        return ApiResponse.success(userMessages);
    }
}
