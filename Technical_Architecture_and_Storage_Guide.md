# DrinkOrNot 系统架构与存储方案深度技术手册

## 1. 概述

DrinkOrNot 是一个基于 Spring Boot 3.x 构建的高性能社交订台系统。为了满足高并发场景下的数据一致性、系统响应速度以及异步审计需求，本系统采用了 **MySQL + Redis + RabbitMQ** 的黄金三角架构。

*   **MySQL (Spring Data JPA)**: 负责核心业务实体的持久化存储，确保数据的高可靠性与强一致性。
*   **Redis (Spring Data Redis)**: 充当二级缓存与原子状态管理器。利用旁路缓存提高读取速度，利用 Lua 脚本解决订台竞态条件，利用过期机制管理无状态 Token。
*   **RabbitMQ (Spring AMQP)**: 负责异步日志审计与系统解耦。通过手动 ACK 机制确保业务流水记录的可靠性，通过异步化降低核心接口的延迟。

---

## 2. MySQL 持久化层：Spring Data JPA 深度实践

### 2.1 实体模型设计与 JPA 注解详解

系统采用 JPA (Java Persistence API) 规范进行 ORM 映射。所有模型均位于 `org.example.model` 包下。

#### 2.1.1 核心实体及其注解
以 `User.java` 为例，系统广泛使用了以下注解：

*   **`@Entity`**: 声明该类为一个 JPA 实体，Hibernate 会据此生成对应的数据库表。
*   **`@Table(name = "\`users\`")`**: 指定表名。注意这里使用了反引号，这是为了兼容 MySQL 的保留字 `users`。
*   **`@Id`**: 声明主键字段。
*   **`@Column(length = 36)`**: 指定列的元数据。对于 UUID 类型的 ID，限制长度为 36 可以优化索引性能。
*   **`@Enumerated(EnumType.STRING)`**: 将枚举类型按字符串形式存储。这比默认的 `ORDINAL` (数字) 更具可读性且易于维护。
*   **`@Lob`**: 声明大数据对象。在 `User.bio` 中使用，映射为 MySQL 的 `TEXT` 类型，避免 `VARCHAR(255)` 的长度限制。
*   **`@ElementCollection` & `@CollectionTable`**:
    *   用于处理“一对多”的简单值集合（如 `album` 相册图片路径）。
    *   Hibernate 会自动创建中间表（如 `user_album`），并通过 `joinColumns` 建立外键关联。
    *   `fetch = FetchType.EAGER` 确保在加载用户信息时同步加载相册，提升前端渲染速度。

#### 2.1.2 自动建表与 DDL 策略
在 `application.properties` 中，系统配置了：
```properties
spring.jpa.hibernate.ddl-auto=update
spring.jpa.generate-ddl=true
```
*   **原理**: Hibernate 会在启动时扫描 `@Entity` 注解，对比数据库现有结构与代码定义的差异，自动执行 `ALTER TABLE` 或 `CREATE TABLE`。
*   **优化**: 为了防止外键约束导致的 DDL 修改失败，系统在 `DataMigrationService` 中实现了冷启动检查，并建议在重大结构变更时进行库重置。

### 2.2 仓库层 (Repository) 与 高级查询

系统继承了 `JpaRepository<T, ID>`，这不仅提供了基本的 CRUD 操作，还支持通过方法名自动生成 SQL。

*   **派生查询**: `Optional<User> findByPhone(String phone)` 自动生成 `SELECT * FROM users WHERE phone = ?`。
*   **自定义 @Query**: 在 `MessageRepository` 中，为了统计未读消息，我们使用了：
    ```java
    @Query("SELECT COUNT(m) FROM Message m WHERE m.receiverId = ?1 AND m.read = false")
    long countUnread(String userId);
    ```
*   **事务性更新**: 对于批量操作（如全量设为已读），配合 `@Modifying` 和 `@Transactional` 注解，确保底层执行 `UPDATE` 语句而非先查后改，大幅提升性能。

---

## 3. Redis 高性能层：缓存策略与原子操作

Redis 在本项目中承担了三项重任：登录态管理、对象缓存、订台原子性保证。

### 3.1 序列化方案设计 (`RedisConfig.java`)

系统配置了双重序列化策略：
1.  **`StringRedisTemplate`**: 用于存储简单的字符串映射（如 Token -> Phone）和需要 Lua 脚本处理的数值。它避免了 Jackson 序列化带来的额外双引号，确保 Lua 的 `tonumber` 函数能正常工作。
2.  **`RedisTemplate<String, Object>`**: 使用 `Jackson2JsonRedisSerializer`。它将 Java 对象转换为 JSON 字符串存入 Redis，使得在 Redis 客户端中可以直接读取可读的用户资料。

### 3.2 旁路缓存 (Cache-Aside Pattern)

在 `UserService.java` 中，针对用户信息查询实现了经典的旁路缓存逻辑：

1.  **读取流程**:
    *   先根据 `phone` 或 `id` 生成 Redis Key。
    *   尝试从 Redis 获取。若命中，直接反序列化为 `User` 对象返回。
    *   若未命中（Cache Miss），则查询 MySQL。
    *   将从 MySQL 查到的结果写回 Redis，并设置 **1 小时过期时间 (TTL)**，防止缓存积压。

2.  **更新流程 (缓存双删策略)**:
    为了解决数据库与缓存的一致性问题，`saveUserWithCacheEviction` 方法采用了 **延迟双删 (Double Deletion)**：
    *   **步骤 1**: 立即删除 Redis 缓存。
    *   **步骤 2**: 执行 MySQL 数据库更新。
    *   **步骤 3**: 启动异步线程，在 500ms 后再次删除缓存。
    *   **原理**: 步骤 3 主要是为了防止在步骤 2 执行期间，有并发的读请求将数据库旧数据重新载入缓存。500ms 的延迟足以覆盖大多数主从同步或网络延迟。

### 3.3 订台原子性与 Lua 脚本应用

在台位管理中，最核心的挑战是“超卖”。如果多个用户同时点击加入一个仅剩 1 个位置的台位，单纯的 Java 同步锁无法在集群环境下生效。

#### 3.3.1 Redis 数据结构
*   `table:occupancy`: 一个 Redis Hash，存储 `tableId -> currentCount`。
*   `table:occupants:{tableId}`: 一个 Redis Set，存储当前在座的所有 `userId`。
*   `tables:available:{groupId}`: 一个 Redis Set，存储该组下所有未满员的台位 ID。

#### 3.3.2 Lua 脚本逻辑解析
`TableService` 预定义了 `JOIN_TABLE_LUA`：
```lua
local occupants_key = KEYS[1]
local occupancy_key = KEYS[2]
local available_key = KEYS[3]
local table_id = ARGV[1]
local user_id = ARGV[2]
local capacity = tonumber(ARGV[3])

-- 1. 幂等性检查：如果用户已在 Set 中，直接成功
if redis.call('SISMEMBER', occupants_key, user_id) == 1 then return 'SUCCESS' end

-- 2. 容量校验
local count = tonumber(redis.call('HGET', occupancy_key, table_id) or '0')
if count >= capacity then return 'TABLE_FULL' end

-- 3. 原子性预占位
redis.call('HINCRBY', occupancy_key, table_id, 1)
redis.call('SADD', occupants_key, user_id)

-- 4. 状态同步：若占位后已满，从可用列表移除
if (count + 1) >= capacity then redis.call('SREM', available_key, table_id) end
return 'SUCCESS'
```
*   **底层原理**: Redis 保证 Lua 脚本在执行期间是**原子性**的，不会有其他指令插入。这相当于在 Redis 服务器端加了一把全局锁，极大地简化了分布式并发控制。

---

## 4. RabbitMQ 异步层：可靠日志审计系统

为了保证核心业务流程（如注册、订台）的极致性能，我们将非核心的日志记录动作外排到了 RabbitMQ。

### 4.1 消息生产者 (Producer)

在 `MessageService` 中，每当产生一条 `Message`（类型为 `ACTION` 或 `NOTIFICATION`），在保存到 MySQL 后，会触发 `sendToRabbitMQ`。
*   **Exchange 类型**: `DirectExchange`。通过 `log.routing.key` 精确匹配队列。
*   **持久化**: 消息被标记为持久化，即便 RabbitMQ 重启也不会丢失。

### 4.2 消息消费者 (Consumer) 与 手动 ACK

`LogConsumer.java` 是日志记录的核心逻辑：

*   **`@RabbitListener`**: 监听 `log.queue`。
*   **手动确认机制 (Manual ACK)**:
    在 `application.properties` 中配置了 `acknowledge-mode=manual`。
    ```java
    try {
        writeLogToFile(message);
        channel.basicAck(tag, false); // 成功处理，确认签收
    } catch (Exception e) {
        channel.basicNack(tag, false, true); // 处理失败，回滚入队
    }
    ```
    *   **底层原理**: 传统的自动 ACK 会在消息投递给消费者的一瞬间就从队列删除。如果消费者在写入文件时崩溃，该条日志就永久丢失了。手动 ACK 要求代码显式调用 `basicAck`，确保日志已经实实在在地落盘（写入 `business.log`）后才删除消息。

### 4.3 业务日志过滤与安全隔离

系统实现了精细化的过滤算法，确保日志文件的审计价值：
1.  **字符检测**: 使用 `Character.UnicodeScript.HAN` 检测中文。只有包含中文字符的消息（即业务层构造的消息）才会被记录，有效排除了 RabbitMQ 内部产生的英文心跳或框架日志。
2.  **动作准入**: 只有包含“加入了台位”、“注册成功”等核心动作的关键词才会被写入 `business.log`。
3.  **日志隔离**: 
    *   `logs/business.log`: 纯净的中文业务流水。
    *   `logs/system.log`: Spring Boot 和 Hibernate 的技术堆栈日志。

---

## 5. 系统初始化与数据迁移逻辑

为了确保从旧的 JSON 存储平滑过渡到 MySQL，`DataMigrationService` 实现了 `CommandLineRunner` 接口。

1.  **启动探测**: 检查 `UserRepository.count()`。
2.  **幂等迁移**: 逐一读取 `data/*.json` 文件。如果 MySQL 中对应的表为空，则将 JSON 数据全量导入 MySQL。
3.  **状态同步**: 迁移完成后，调用 `TableService.syncAllTableCaches()`。
    *   该方法会遍历 MySQL 中的所有台位，重新计算各台人数并刷新 Redis 中的可用列表。
    *   这保证了冷启动或数据库迁移后，Redis 缓存与 MySQL 物理数据的高度一致。

---

## 6. 核心组件与注解手册 (逐类详解)

本章为开发者提供详尽的代码目录索引，说明每个关键类的职责及所用注解的底层逻辑。

### 6.1 `org.example.model` (领域模型层)

#### 6.1.1 `User` (用户实体)
*   **职责**: 系统最核心的实体，承载身份、角色、资料及社交状态。
*   **关键注解**:
    *   `@Id`: 唯一标识。底层映射为 `PRIMARY KEY`。
    *   `@Column(unique = true)`: 用于 `phone`。在数据库层级创建唯一索引，防止脏数据。
    *   `@JsonProperty("password")`: Jackson 注解。确保在 JSON 反序列化时能匹配字段，但在 API 返回时我们会手动置空以保证安全。
    *   `@Enumerated(EnumType.STRING)`: 枚举映射。Hibernate 会在写入前调用 `name()` 方法，读取后调用 `valueOf()`。

#### 6.1.2 `TableSpot` (台位实体)
*   **职责**: 记录现场台位的物理属性（编号、容量）及动态属性（当前成员）。
*   **关键注解**:
    *   `@ElementCollection`: 这里的 `occupantUserIds` 集合不对应独立实体，而是一组简单的 String。JPA 使用一个关联表来模拟这种非规范化关系。

### 6.2 `org.example.repository` (数据访问层)

#### 6.2.1 `UserRepository`
*   **职责**: 提供用户数据的检索门户。
*   **底层原理**: 基于 Spring Data JPA 的代理机制。当接口被调用时，Spring 会使用 `JdkDynamicAopProxy` 生成实现类，并将方法名解析为抽象语法树 (AST)，最终转换为对应数据库方言的 SQL。

### 6.3 `org.example.service` (业务逻辑层)

#### 6.3.1 `UserService` (缓存感知服务)
*   **职责**: 处理用户注册、资料更新及头像上传。
*   **底层原理 (Cache-Aside)**: 
    *   它是应用层最直接的性能屏障。通过在 Service 层编织缓存逻辑，可以将 90% 的查询压力挡在 Redis 内存中，极大地降低了磁盘 I/O。
    *   **延迟双删的精髓**: 第一次删除是为了尽快让后续读请求失效并回源数据库；第二次（延迟）删除是为了处理在数据库事务提交期间，其他线程可能读到旧数据并重新刷入缓存的“卡秒”并发问题。

#### 6.3.2 `TableService` (原子操作服务)
*   **职责**: 负责台位的创建、加入、离开及每日重置。
*   **底层原理 (Lua Atomicity)**:
    *   Redis 在处理命令时是单线程的。当 Lua 脚本执行时，Redis 会阻塞其他所有命令。
    *   这种设计在分布式环境下优于 `synchronized`（仅限单机）和 `Redisson` 分布式锁（开销较大），是处理“高频抢占”类业务的最佳实践。

#### 6.3.3 `LogConsumer` (可靠性消费者)
*   **职责**: 异步消费队列中的消息，执行过滤并落地到物理文件。
*   **手动 ACK 原理**:
    *   `channel.basicAck(deliveryTag, false)`: `deliveryTag` 是消息的唯一流水号。`false` 表示仅确认当前这一条。
    *   这种机制构成了“至少一次消费 (At Least Once)”的保障。

---

## 7. 存储系统底层原理深度剖析

### 7.1 MySQL 与 JPA 的生命周期管理
JPA 实体在持久化过程中有四种状态：**New (瞬时)**, **Managed (托管)**, **Detached (脱离)**, **Removed (删除)**。
*   在本系统中，当我们调用 `userRepository.save()` 时，如果对象 ID 为空，则进入 `persist` 过程；如果 ID 已存在，则执行 `merge`。
*   **注意**: 我们的 `User` 实体在构造函数中通过 `UUID` 手动指定了 ID，这会导致 Hibernate 默认尝试执行 `merge`。但在配置了 `DataMigrationService` 场景下，这能确保导入数据的 ID 保持原样。

### 7.2 Redis 的内存回收与淘汰机制
本系统配置了缓存过期时间 (1 小时)。
*   **原理**: Redis 使用“定期删除”+“惰性删除”相结合的策略。
*   **内存安全**: 建议在生产环境将 `maxmemory-policy` 设置为 `allkeys-lru`，确保在极端情况下，系统能自动淘汰最久未访问的用户缓存，保证服务不挂起。

### 7.3 RabbitMQ 的信道与连接管理
系统使用 `CachingConnectionFactory`。
*   **性能点**: 它复用了 TCP 连接 (Connection)，并在连接内部开启多个信道 (Channel)。
*   **可靠性**: 生产者确认 (Publisher Confirms) 和 消费者手动确认 (Manual ACK) 共同构成了本系统日志链路的闭环。

---

## 8. 开发规范与维护手册

### 8.1 缓存 Key 命名规范
系统统一采用冒号分隔符，以便在 Redis 客户端工具中呈现树状结构：
*   用户缓存: `user:phone:{phone}` / `user:id:{id}`
*   Token 映射: `token:{uuid}`
*   台位动态: `table:occupants:{tableId}`

### 8.2 数据库迁移建议
如果需要手动修改数据库结构：
1.  修改 `org.example.model` 下的 Java 实体。
2.  本地测试通过后，Hibernate 会自动 `ALTER`。
3.  如果遇到“Cannot change column”错误，通常是因为外键引用。此时应先 `SET FOREIGN_KEY_CHECKS = 0;`，执行修改后再开启。

### 8.3 日志排查指南
*   如果怀疑业务逻辑有问题：检查 `logs/business.log`（查看操作流水）。
*   如果系统报错或无法启动：检查 `logs/system.log`（查看 Spring/Hibernate 报错信息）。
*   如果 RabbitMQ 积压：检查 RabbitMQ 管理界面 (15672 端口) 的 `log.queue` 深度。

---

## 9. 性能调优与安全加固指南

### 9.1 数据库连接池 (HikariCP) 优化
系统默认使用 HikariCP 作为连接池。
*   **关键配置**: 在 `application.properties` 中可以调整 `maximum-pool-size`。对于本系统，建议设置为 `cpu核心数 * 2 + 1`，以获得最佳的并发处理能力。
*   **防超时**: 配置了 `allowPublicKeyRetrieval=true` 和 `useSSL=false`，确保在 Windows 局域网测试环境下连接的稳定性。

### 9.2 Redis 内存与并发优化
*   **连接工厂**: 使用 `Lettuce` 作为 Redis 驱动，它基于 Netty 实现，支持异步非阻塞 I/O，非常适合处理高频的台位原子操作。
*   **序列化权衡**: 针对数值计算（台位人数）使用 String 序列化，针对复杂对象（用户信息）使用 JSON 序列化，在可读性与处理效率之间取得了平衡。

### 9.3 RabbitMQ 可靠性进阶
*   **QoS (Prefetch Count)**: 在高并发下，建议设置 `spring.rabbitmq.listener.simple.prefetch=1`。
*   **原理**: 这确保了每个消费者一次只接收一条消息，只有在 `basicAck` 之后才会接收下一条。这防止了单个消费者因瞬间涌入大量日志而导致内存溢出。

### 9.4 安全性设计
*   **防止 SQL 注入**: 通过 Spring Data JPA 的参数化查询（如 `?1` 占位符），系统从底层彻底杜绝了 SQL 注入攻击。
*   **数据脱敏**: 在 `UserUtils.toSafeUser` 中，系统会强制将 `password` 字段置空，并将 `phone` 进行星号遮掩，确保即便 Redis 缓存被非法获取，用户的敏感隐私也不会泄露。

---

## 10. 结语

DrinkOrNot 的存储架构设计初衷是 **“让简单的事情变快，让重要的事情变稳”**。通过对三项存储技术的深度集成，系统不仅具备了应对大流量挑战的能力，也通过异步化和精细化过滤，为管理员提供了一套清晰的审计追踪体系。希望后续开发者能够严格遵守本手册中的规范，共同维护系统的健壮性。
