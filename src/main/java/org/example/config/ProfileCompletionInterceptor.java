package org.example.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.model.User;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class ProfileCompletionInterceptor implements HandlerInterceptor {

    private final UserService userService;

    public ProfileCompletionInterceptor(UserService userService) {
        this.userService = userService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        
        if (auth != null && auth.isAuthenticated() && !auth.getPrincipal().equals("anonymousUser")) {
            String path = request.getRequestURI();
            
            // 排除掉基础路径
            if (path.startsWith("/profile/edit") || 
                path.startsWith("/profile/update") || 
                path.startsWith("/logout") || 
                path.startsWith("/css") || 
                path.startsWith("/js") || 
                path.startsWith("/error") ||
                path.startsWith("/api/upload") ||
                path.startsWith("/uploads")) {
                return true;
            }
            
            User user = userService.findByPhone(auth.getName());
            if (user != null) {
                // 检查资料完整性
                if (!userService.isProfileComplete(user)) {
                    if (!path.startsWith("/profile/edit") && !path.startsWith("/profile/update") && !path.startsWith("/logout") && !path.startsWith("/api/upload")) {
                        response.sendRedirect("/profile/edit?error=incompleteProfile");
                        return false;
                    }
                }
                
                // 检查营销组绑定情况 (仅限普通玩家)
                if (user.getRole() != null && user.getRole().name().equals("CUSTOMER") && user.getMarketingGroupId() == null) {
                    if (!path.startsWith("/profile/edit") && !path.startsWith("/profile/update") && !path.startsWith("/logout") && !path.startsWith("/api/upload")) {
                        response.sendRedirect("/profile/edit?error=needGroup");
                        return false;
                    }
                }
            }
        }
        
        return true;
    }
}
