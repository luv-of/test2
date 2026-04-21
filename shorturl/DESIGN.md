# 短链接服务 — 设计文档

## 1. 短码生成算法

### 生成策略
采用 **MD5 哈希 + Base62 编码** 方案：

1. 将原始 URL 拼接一个盐值（salt），计算 MD5 哈希
2. 取哈希的前 8 字节转为 long 值
3. 将该值通过 Base62（字符集：`a-z`、`A-Z`、`0-9`）编码
4. 截取前 6 位作为短码

6 位 Base62 编码可表示 62^6 ≈ **568 亿**种组合，空间充足。

### 哈希冲突解决方案

当生成的短码在数据库中已存在时，采用**递增盐值重试**策略：

1. 每次生成使用自增计数器作为盐值，确保同一 URL 每次生成不同的短码
2. 检测到冲突后，递增盐值重新生成
3. 最多重试 10 次，概率上冲突概率极低（6 位 Base62 的生日悖论碰撞概率在百万级数据量下仍 < 0.01%）
4. 若 10 次重试仍冲突，返回服务端错误

在极大规模场景下，可升级为**预生成短码池**方案：后台线程预先批量生成唯一短码存入池中，使用时直接从池中取出。

---

## 2. 数据库选型

### 选择：MySQL（开发环境使用 H2 内存数据库）

**核心原因：**

1. **ACID 事务保障**：短码的唯一性约束依赖数据库的唯一索引 + 事务，关系型数据库天然支持
2. **唯一索引**：`short_code` 字段设置 UNIQUE 索引，从数据库层面保证短码唯一性，避免并发写入时的竞态条件
3. **成熟稳定**：MySQL 是业界最成熟的开源关系型数据库，社区支持完善
4. **索引高效**：B+Tree 索引对短码的点查非常高效，6 字符短码的索引占用空间极小

### 表结构 DDL

```sql
CREATE TABLE url_mapping (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    short_code  VARCHAR(10)   NOT NULL UNIQUE,
    original_url TEXT          NOT NULL,
    created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    access_count BIGINT       NOT NULL DEFAULT 0,
    INDEX idx_short_code (short_code),
    INDEX idx_original_url (original_url(255))
);
```

### 关键索引
- **idx_short_code (UNIQUE)**：短码唯一索引，保证短码全局唯一，同时加速 `GET /:short_code` 查询
- **idx_original_url**：原始 URL 索引（前缀索引），可用于查重和统计分析

---

## 3. 速率限制方案

### 实现方案：Redis 计数器 + 固定窗口

1. 每个 IP 地址对应一个 Redis Key：`rate_limit:{ip}`
2. 每次请求递增计数器，首次请求设置 TTL（60 秒）
3. 当计数器超过阈值（10 次/分钟）时拒绝请求，返回 429
4. 利用 Redis 的原子操作 `INCR` 保证并发安全

**为什么选 Redis：**
- 原子操作天然支持高并发
- 自动过期（TTL）免去清理工作
- 内存操作性能极高（单次操作 < 1ms）

**扩展方向：**
- 可升级为**滑动窗口**方案（使用 Redis Sorted Set），实现更平滑的限流
- 支持分布式部署场景

---

## 4. 缓存优化方案

### 策略：Redis 热点缓存

1. **读缓存**：`GET /:short_code` 请求优先查 Redis，命中则直接返回（耗时 < 1ms）
2. **缓存回填**：Redis 未命中时查数据库，结果写入 Redis，TTL 设为 24 小时
3. **Key 设计**：`url:{short_code}` → `original_url`

### 为什么有效
- 短链接访问具有**明显的热点效应**（少数短链接占据大部分流量）
- 重定向是读多写少的场景，缓存命中率通常 > 95%
- 缓存层可将数据库读压力降低 1-2 个数量级

### 一致性保障
- 短链接一旦创建，原始 URL 不会变更，无需考虑缓存更新问题
- 若需要支持 URL 修改功能，可采用 Cache-Aside 模式，修改时删除缓存
