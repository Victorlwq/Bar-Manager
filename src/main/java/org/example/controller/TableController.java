package org.example.controller;

import org.example.model.Role;
import org.example.model.TableSpot;
import org.example.model.User;
import org.example.repository.TableRepository;
import org.example.repository.UserRepository;
import org.example.service.TableService;
import org.example.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/tables")
public class TableController {

    private final TableRepository tableRepository;
    private final TableService tableService;
    private final UserService userService;
    private final UserRepository userRepository;
    private final org.example.service.MessageService messageService;
    private final org.example.repository.MarketingGroupRepository marketingGroupRepository;

    public TableController(TableRepository tableRepository, TableService tableService, UserService userService, UserRepository userRepository, org.example.service.MessageService messageService, org.example.repository.MarketingGroupRepository marketingGroupRepository) {
        this.tableRepository = tableRepository;
        this.tableService = tableService;
        this.userService = userService;
        this.userRepository = userRepository;
        this.messageService = messageService;
        this.marketingGroupRepository = marketingGroupRepository;
    }

    @GetMapping
    public String listTables(@RequestParam(required = false) String groupId, Model model, Authentication authentication) {
        User user = null;
        if (authentication != null && authentication.isAuthenticated()) {
            user = userService.findByPhone(authentication.getName());
        }
        List<TableSpot> tables = tableService.getTables();
        
        // 尝试自动填充 groupId (如果用户已登录且未提供 groupId)
        if (groupId == null && user != null && user.getRole() != null) {
            groupId = user.getMarketingGroupId();
        }

        // 数据隔离过滤
        if (user != null && user.getRole() != null && user.getRole().name().equals("ADMIN")) {
            // 管理员看所有
        } else if (groupId != null) {
            // 明确指定营销组，则过滤该组（通过分享链接访问或登录用户查看自己组）
            final String finalGroupId = groupId;
            tables = tables.stream()
                    .filter(t -> finalGroupId.equals(t.getMarketingGroupId()))
                    .collect(Collectors.toList());
        } else {
            // 游客且未提供 groupId，返回空列表
            tables = java.util.Collections.emptyList();
        }
        
        java.util.Map<String, Long> customerCounts = tableService.getCustomerCounts();

        java.util.Map<String, String> groupNames = marketingGroupRepository.findAll().stream()
                .filter(g -> g != null && g.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        org.example.model.MarketingGroup::getId, 
                        g -> g.getName() != null ? g.getName() : "未命名组",
                        (a, b) -> a));
        
        if (groupId != null) {
            marketingGroupRepository.findById(groupId).ifPresent(g -> model.addAttribute("currentGroup", g));
        }

        model.addAttribute("tables", tables);
        model.addAttribute("customerCounts", customerCounts);
        model.addAttribute("groupNames", groupNames);
        model.addAttribute("currentUser", user);
        model.addAttribute("groupId", groupId);
        return "tables/list";
    }

    @PostMapping("/join")
    public String joinTable(@RequestParam String tableId, @RequestParam(required = false) String groupId, Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user == null) return "redirect:/login";
        String result = tableService.joinTable(user.getId(), tableId);
        if ("SUCCESS".equals(result)) {
            String redirectUrl = "/tables/t/" + org.springframework.web.util.UriUtils.encodePath(tableId, "UTF-8");
            if (groupId != null) {
                redirectUrl += "?groupId=" + groupId;
            }
            return "redirect:" + redirectUrl;
        }
        return "redirect:/tables?error=" + result;
    }

    @GetMapping("/join")
    public String joinTableGet() {
        return "redirect:/tables";
    }

    @GetMapping("/leave")
    public String leaveTableGet() {
        return "redirect:/tables";
    }

    @PostMapping("/leave")
    public String leaveTable(Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        tableService.leaveTable(user.getId());
        return "redirect:/tables";
    }

    @PostMapping("/kick")
    public String kickPlayer(@RequestParam String userId, @RequestParam String tableId, Authentication authentication) {
        User operator = userService.findByPhone(authentication.getName());
        User targetUser = userRepository.findById(userId).orElse(null);
        
        if (targetUser == null) return "redirect:/tables/t/" + org.springframework.web.util.UriUtils.encodePath(tableId, "UTF-8") + "?error=userNotFound";

        // 踢人逻辑：如果是管理员，或者该台子是营销自己的台子，或者该玩家是营销自己的玩家
        boolean canKick = false;
        if (operator.getRole() != null && operator.getRole().name().equals("ADMIN")) {
            canKick = true;
        } else if (operator.getRole() != null && operator.getRole().name().equals("MARKETER")) {
            TableSpot table = tableRepository.findById(tableId).orElse(null);
            if (table != null && operator.getId().equals(table.getOwnerId())) {
                canKick = true;
            } else if (operator.getId().equals(targetUser.getVerifiedByMarketerId())) {
                canKick = true;
            }
        }

        if (canKick) {
            tableService.leaveTable(userId);
            return "redirect:/tables/t/" + org.springframework.web.util.UriUtils.encodePath(tableId, "UTF-8") + "?success=kicked";
        }
        return "redirect:/tables/t/" + org.springframework.web.util.UriUtils.encodePath(tableId, "UTF-8") + "?error=noPermission";
    }

    @PostMapping("/move")
    public String movePlayer(@RequestParam String userId, @RequestParam String targetTableId, @RequestParam(required = false) String fromTableId, Authentication authentication) {
        User operator = userService.findByPhone(authentication.getName());
        String result = tableService.movePlayer(operator.getId(), userId, targetTableId);
        
        if ("SUCCESS".equals(result)) {
            return "redirect:/tables/t/" + org.springframework.web.util.UriUtils.encodePath(targetTableId, "UTF-8");
        }
        
        String redirectUrl = fromTableId != null ? "/tables/t/" + org.springframework.web.util.UriUtils.encodePath(fromTableId, "UTF-8") : "/tables";
        return "redirect:" + redirectUrl + "?error=" + result;
    }

    @GetMapping("/manage")
    public String manageTables(Model model, Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        List<TableSpot> allTables = tableService.getTables();
        
        if (user != null && user.getRole() != null && user.getRole().name().equals("ADMIN")) {
            // Admin sees everything
        } else if (user != null && user.getRole() != null && user.getRole().name().equals("MARKETER")) {
            // Marketer sees their group's tables
            final String groupId = user.getMarketingGroupId();
            allTables = allTables.stream()
                    .filter(t -> groupId != null && groupId.equals(t.getMarketingGroupId()))
                    .collect(Collectors.toList());
        } else {
            allTables = new java.util.ArrayList<>();
        }
        model.addAttribute("tables", allTables);
        return "tables/manage";
    }

    @GetMapping("/t/{id:.+}")
    public String tableDetail(@PathVariable String id, @RequestParam(required = false) String groupId, Model model, Authentication authentication) {
        User user = null;
        if (authentication != null && authentication.isAuthenticated()) {
            user = userService.findByPhone(authentication.getName());
        }
        
        TableSpot table = tableRepository.findById(id).orElse(null);
        if (table == null) return "redirect:/tables?error=notFound";

        // 尝试自动填充 groupId
        if (groupId == null) {
            groupId = table.getMarketingGroupId();
        }
        
        // 允许查看，但加入权限由 TableService.joinTable 集中控制
        // 这样即便是登录了别的组的用户，通过分享链接也能看到台位信息
        
        java.util.List<User> occupants = table.getOccupantUserIds().stream()
                .filter(userId -> userId != null)
                .map(userId -> userRepository.findById(userId).orElse(null))
                .filter(u -> u != null)
                .sorted((u1, u2) -> {
                    String r1 = u1.getRole() != null ? u1.getRole().name() : "";
                    String r2 = u2.getRole() != null ? u2.getRole().name() : "";
                    if (r1.equals("MARKETER") && !r2.equals("MARKETER")) return -1;
                    if (!r1.equals("MARKETER") && r2.equals("MARKETER")) return 1;
                    return 0;
                })
                .collect(java.util.stream.Collectors.toList());
        
        long customerCount = occupants.stream()
                .filter(u -> u.getRole() != null && u.getRole().name().equals("CUSTOMER"))
                .count();
        
        model.addAttribute("table", table);
        model.addAttribute("occupants", occupants);
        model.addAttribute("customerCount", customerCount);
        model.addAttribute("currentUser", user);
        model.addAttribute("groupId", groupId);
        return "tables/detail";
    }

    @PostMapping("/manage/add")
    public String addTable(@RequestParam String id, @RequestParam String name, @RequestParam int capacity, Authentication authentication) {
        User user = userService.findByPhone(authentication.getName());
        if (user.getRole() != null && user.getRole().name().equals("MARKETER")) {
            long count = tableService.getTables().stream()
                    .filter(t -> user.getId().equals(t.getOwnerId()))
                    .count();
            if (count >= user.getMaxTables()) {
                return "redirect:/tables/manage?error=limitReached";
            }
        }
        boolean success = tableService.addTable(id, name, capacity, user.getId(), user.getNickname(), user.getMarketingGroupId());
        if (!success) {
            return "redirect:/tables/manage?error=alreadyExists";
        }
        messageService.logAction(user.getId(), user.getNickname(), "新增了台位: " + id + " (" + name + ")");
        return "redirect:/tables/manage?success";
    }

    @PostMapping("/manage/update")
    public String updateTable(@RequestParam String id, @RequestParam int capacity) {
        TableSpot table = tableRepository.findById(id).orElse(null);
        if (table != null) {
            table.setCapacity(capacity);
            tableRepository.save(table);
            
            Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            User user = userService.findByPhone(auth.getName());
            messageService.logAction(user.getId(), user.getNickname(), "更新了台位 " + id + " 的容量为 " + capacity);
        }
        return "redirect:/tables/manage?success";
    }

    @GetMapping("/manage/delete")
    public String deleteTable(@RequestParam String id) {
        tableService.deleteTable(id);
        return "redirect:/tables/manage?success";
    }

    @GetMapping("/manage/reset")
    public String resetTables(Authentication authentication) {
        tableService.deleteAllTables();
        return "redirect:/tables/manage?success";
    }
}
