# DrinkOrNot 登录与身份认证逻辑手册

本手册详细介绍了 DrinkOrNot 系统的登录逻辑、身份认证机制以及相关的安全配置。系统采用了 **Spring Security** 为核心，支持 **传统 Web 表单登录 (Session)** 和 **API 令牌认证 (Token/Redis)** 双轨制。

---

## 1. 认证架构概览

系统针对不同的客户端提供了两种认证方式：
1.  **Web 管理后台认证**：基于传统的 Session 机制，适用于后台管理人员和营销人员在浏览器端的访问。
2.  **API/小程序认证**：基于 Token 机制，适用于移动端（如微信小程序）通过 RESTful API 进行访问。

### 核心组件
*   **SecurityConfig**: 全局安全配置类，定义权限规则、登录页面及过滤器链。
*   **ApiTokenFilter**: 自定义过滤器，负责拦截 API 请求并验证 Token。
*   **TokenService**: 负责 Token 的生成、存储（Redis）与查询。
*   **UserService**: 核心业务类，实现 `UserDetailsService`，负责加载用户信息及密码匹配。
*   **Redis**: 用于存储 Token 的持久化，保证无状态 API 的高效认证。

---

## 2. 传统 Web 端登录逻辑 (Session-based)

### 2.1 流程说明
1.  用户访问 `/login` 页面。
2.  提交用户名（手机号）和密码到 Spring Security 默认的登录接口（`/login` POST）。
3.  `UserService.loadUserByUsername` 被调用，从 MySQL 加载用户信息。
4.  Spring Security 校验密码（使用 `BCryptPasswordEncoder`）。
5.  校验成功后，创建 Session，并重定向至 `/home`。

### 2.2 控制器实现 (`AuthController.java`)
*   `GET /login`: 返回登录页面。
*   `GET /register`: 返回注册页面，支持通过 `groupId` 参数关联营销组。
*   `POST /register`: 处理用户注册，包含手机号去重、年龄校验（需满 18 岁）以及营销组代码（Invite Code）的绑定。

---

## 3. API 端登录逻辑 (Token-based)

主要用于微信小程序等移动端设备。

### 3.1 登录流程 (`ApiAuthController.login`)
1.  **请求**: 客户端发送包含 `phone` 和 `password` 的 JSON 请求。
2.  **验证**: `ApiAuthController` 调用 `UserService` 查找用户，并手动比对密码。
3.  **生成 Token**: 验证成功后，调用 `TokenService.createToken(phone)`。
4.  **存储**: `TokenService` 使用 UUID 生成 Token，并将其作为 Key，手机号作为 Value 存入 Redis。
5.  **响应**: 返回 Token 及脱敏后的用户信息 (`UserUtils.toSafeUser`)。

### 3.2 注册流程 (`ApiAuthController.register`)
*   支持通过 API 注册新用户。
*   校验项：手机号唯一性、年龄限制、营销组邀请码校验。
*   密码存储：通过 `PasswordEncoder` 进行强 Hash 加密。

---

## 4. 令牌管理与校验机制

### 4.1 Token 存储 (`TokenService.java`)
*   **存储位置**: Redis (String 类型)。
*   **Key 格式**: `token:{uuid}`。
*   **过期时间**: 默认为 24 小时 (`24, TimeUnit.HOURS`)。
*   **安全性**: Token 采用随机生成的 UUID，不包含敏感信息。

### 4.2 拦截器校验 (`ApiTokenFilter.java`)
每当 API 请求（路径以 `/api/` 开头）到达时：
1.  从 HTTP Header 中提取 `Authorization` 字段。
2.  解析 Token（支持 `Bearer <token>` 格式或原始 Token）。
3.  调用 `TokenService.getPhoneByToken(token)` 检查 Token 是否有效。
4.  如果有效，通过 `UserService` 加载用户并手动填充 `SecurityContextHolder` 中的身份信息。
5.  后续的控制器操作即可通过 `@AuthenticationPrincipal` 或 `SecurityContext` 获取当前用户。

---

## 5. 权限控制规则

配置位于 `SecurityConfig.java`：

| 路径模式 | 权限要求 | 说明 |
| :--- | :--- | :--- |
| `/login`, `/register`, `/api/auth/**` | `permitAll()` | 公开访问 |
| `/css/**`, `/js/**`, `/uploads/**` | `permitAll()` | 静态资源与文件上传公开 |
| `/api/admin/**`, `/admin/**` | `hasRole('ADMIN')` | 仅限管理员 |
| `/tables/manage/**` | `hasAnyRole('ADMIN', 'MARKETER')` | 管理员或营销员可管理台位 |
| `/marketing/**` | `hasAnyRole('MARKETER', 'ADMIN')` | 营销功能访问限制 |
| `/api/profile/**`, `/profile/**` | `authenticated()` | 必须登录 |
| 其他路径 | `authenticated()` | 默认需要认证 |

---

## 6. 关键数据模型

### User 实体重要字段
*   `id`: UUID。
*   `phone`: 登录账号。
*   `password`: BCrypt 加密后的密文。
*   `role`: 枚举类型 (`ADMIN`, `MARKETER`, `PLAYER`)。
*   `marketingGroupId`: 关联的营销组 ID，用于业绩统计和权限分级。

---

## 7. 常见问题排查

*   **登录失败**: 检查数据库中是否存在该手机号，以及密码是否正确（加密后的匹配）。
*   **API 401 错误**: 
    - 检查 Header 是否包含 `Authorization`。
    - 检查 Token 是否已在 Redis 中过期。
    - 检查 API 路径是否以 `/api/` 开头（否则不会被 `ApiTokenFilter` 处理）。
*   **权限不足 403**: 检查用户的 `role` 字段是否与 `SecurityConfig` 中的要求匹配。

---
*版本：1.0 | 维护者：技术团队 | 日期：2026-03-14*
