# 医院信息管理系统 SQL 脚本说明

## 1. 文件用途

| 文件 | 用途 |
| --- | --- |
| `01_create_database.sql` | 创建 `hospital_management` 数据库及设计文档规定的 11 张表，包含主键、17 条外键、唯一约束、CHECK 约束和索引 |
| `02_init_data.sql` | 向 11 张表插入 80 条演示数据，包含四种角色的 BCrypt 测试账号 |

结构唯一依据为项目根目录的 `DATABASE_DESIGN.md`。脚本不包含 `DROP DATABASE`、删除数据或级联删除操作。

注意：初始化脚本**不是可重复执行脚本**，应在表结构刚创建、业务表为空时执行一次。不要对已有数据的表重复执行。

## 2. 执行环境要求

- MySQL **8.0.16 或更高版本**。低于 8.0.16 的版本不会强制执行 CHECK 约束。
- 存储引擎：InnoDB。
- 字符集与排序规则：utf8mb4 / utf8mb4_general_ci。
- 执行账号需要创建数据库、创建表及插入数据的权限。
- 建议使用新的空数据库环境。`CREATE DATABASE IF NOT EXISTS` 不会修改已有数据库的字符集，也不会清除已有表或数据。

检查客户端版本：

```bash
mysql --version
```

## 3. 执行顺序

必须先执行建库脚本，再执行初始化数据脚本。

### 3.1 MySQL 命令行

在项目根目录执行。`-p` 会交互式询问密码，不要把真实密码写入脚本或命令历史。

```bash
mysql -u root -p --default-character-set=utf8mb4 < sql/01_create_database.sql
mysql -u root -p --default-character-set=utf8mb4 < sql/02_init_data.sql
```

如果 MySQL 使用非默认主机、端口或 socket，请按实际环境添加 `-h`、`-P` 或 `--socket` 参数。

### 3.2 数据库管理工具

在 DataGrip、Navicat、MySQL Workbench 等工具中：

1. 使用满足版本要求的 MySQL 连接。
2. 打开并**完整运行** `01_create_database.sql`，确认无错误。
3. 再打开并**完整运行** `02_init_data.sql`，确认事务提交成功。
4. 不要只选中部分 INSERT 语句执行，否则可能造成外键引用缺失。

## 4. 测试账号

以下账号仅用于本地实训和演示。密码列保存的是 BCrypt `$2y$`、cost=10 的 60 字符哈希，不是明文。

| 用户名 | 角色 | 关联业务记录 | 测试密码 |
| --- | --- | --- | --- |
| `admin` | ADMIN | 无关联，符合管理员规则 | `Admin@123` |
| `doctor001` | DOCTOR | 医生 `D001`（陈建国） | `Doctor@123` |
| `doctor003` | DOCTOR | 医生 `D003`（王志强） | `Doctor@123` |
| `nurse001` | NURSE | 护士 `N001`（周秀兰） | `Nurse@123` |
| `nurse004` | NURSE | 护士 `N004`（马丽） | `Nurse@123` |
| `patient001` | PATIENT | 住院记录 `ZY20261201001`（李明宇） | `Patient@123` |
| `patient002` | PATIENT | 住院记录 `ZY20261203002`（王芳） | `Patient@123` |

这些哈希已从最终 SQL 文件中提取并实际通过 `htpasswd -vb` 校验：7 个正确密码均通过，错误密码会被拒绝。非演示环境应停用这些账号或更换密码。

## 5. 验证方法

以下 SQL 可在执行完两个脚本后复制到 MySQL 客户端运行。

### 5.1 检查 11 张表

```sql
SELECT TABLE_NAME, ENGINE, TABLE_COLLATION
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = 'hospital_management'
ORDER BY TABLE_NAME;
```

应返回 11 行，表名为：`assistance`、`bed`、`diagnosis`、`doctor`、`nurse`、`operating_room`、`patient`、`prescription`、`receipt`、`surgery`、`sys_user`。所有表应为 InnoDB、utf8mb4_general_ci。

### 5.2 检查初始化数据数量

```sql
USE hospital_management;

SELECT 'patient' AS table_name, COUNT(*) AS row_count FROM patient
UNION ALL SELECT 'doctor', COUNT(*) FROM doctor
UNION ALL SELECT 'nurse', COUNT(*) FROM nurse
UNION ALL SELECT 'bed', COUNT(*) FROM bed
UNION ALL SELECT 'operating_room', COUNT(*) FROM operating_room
UNION ALL SELECT 'surgery', COUNT(*) FROM surgery
UNION ALL SELECT 'diagnosis', COUNT(*) FROM diagnosis
UNION ALL SELECT 'receipt', COUNT(*) FROM receipt
UNION ALL SELECT 'assistance', COUNT(*) FROM assistance
UNION ALL SELECT 'prescription', COUNT(*) FROM prescription
UNION ALL SELECT 'sys_user', COUNT(*) FROM sys_user;
```

预期结果：

| 表 | 行数 | 表 | 行数 |
| --- | ---: | --- | ---: |
| patient | 7 | surgery | 5 |
| doctor | 6 | diagnosis | 7 |
| nurse | 6 | receipt | 9 |
| bed | 8 | assistance | 12 |
| operating_room | 3 | prescription | 10 |
| sys_user | 7 | **合计** | **80** |

### 5.3 检查约束和外键策略

```sql
SELECT CONSTRAINT_TYPE, COUNT(*) AS constraint_count
FROM information_schema.TABLE_CONSTRAINTS
WHERE CONSTRAINT_SCHEMA = 'hospital_management'
GROUP BY CONSTRAINT_TYPE
ORDER BY CONSTRAINT_TYPE;

SELECT COUNT(*) AS foreign_key_count,
       SUM(DELETE_RULE = 'RESTRICT' AND UPDATE_RULE = 'RESTRICT') AS restrict_fk_count
FROM information_schema.REFERENTIAL_CONSTRAINTS
WHERE CONSTRAINT_SCHEMA = 'hospital_management';
```

预期：PRIMARY KEY 11 个、FOREIGN KEY 17 个、UNIQUE 8 个、CHECK 11 个；`foreign_key_count` 与 `restrict_fk_count` 均为 17。

检查索引及字段顺序：

```sql
SELECT TABLE_NAME, INDEX_NAME, NON_UNIQUE,
       GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) AS indexed_columns
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = 'hospital_management'
GROUP BY TABLE_NAME, INDEX_NAME, NON_UNIQUE
ORDER BY TABLE_NAME, INDEX_NAME;
```

### 5.4 检查业务数据一致性

```sql
USE hospital_management;

-- 应为 0：占用床必须恰好对应一名在院病人，空闲床不能对应当前在院病人。
SELECT COUNT(*) AS bed_occupancy_mismatches
FROM (
    SELECT b.bed_id, b.is_vacant
    FROM bed b
    LEFT JOIN patient p ON p.bed_id = b.bed_id AND p.discharge_date IS NULL
    GROUP BY b.bed_id, b.is_vacant
    HAVING (b.is_vacant = 0 AND COUNT(p.admission_no) <> 1)
        OR (b.is_vacant = 1 AND COUNT(p.admission_no) <> 0)
) AS invalid_bed_state;

-- 应为 0：病人病房快照与所分配病床一致。
SELECT COUNT(*) AS ward_snapshot_mismatches
FROM patient p
JOIN bed b ON b.bed_id = p.bed_id
WHERE p.ward_no <> b.ward_no;

-- 应返回 5 名在院、2 名已出院。
SELECT SUM(discharge_date IS NULL) AS in_hospital_count,
       SUM(discharge_date IS NOT NULL) AS discharged_count
FROM patient;

-- 应返回 RX20261201001=3、RX20261203002=2、RX20261209004=2。
SELECT prescription_no, COUNT(*) AS drug_line_count
FROM prescription
GROUP BY prescription_no
HAVING COUNT(*) > 1
ORDER BY prescription_no;

-- 应返回医生协助 5 条、护士协助 7 条、身份无效 0 条。
SELECT SUM(doctor_no IS NOT NULL) AS doctor_assistance_rows,
       SUM(nurse_no IS NOT NULL) AS nurse_assistance_rows,
       SUM(NOT ((doctor_no IS NOT NULL AND nurse_no IS NULL)
             OR (doctor_no IS NULL AND nurse_no IS NOT NULL))) AS invalid_identity_rows
FROM assistance;
```

## 6. 常见执行错误及处理方法

| 现象或错误 | 处理方法 |
| --- | --- |
| `ERROR 1045 (28000): Access denied` | 使用正确的 MySQL 用户名和密码，并确认账号具备建库、建表、插入权限；不要尝试把测试账号当作 MySQL 数据库账号 |
| `ERROR 1049 (42000): Unknown database` | 通常是没有先执行 `01_create_database.sql`；按规定顺序执行 |
| `ERROR 1050 (42S01): Table already exists` | 目标库已有同名表。不要重复执行建表脚本，也不要为省事删除已有数据；改用隔离的空环境，或先人工确认已有结构 |
| `ERROR 1062 (23000): Duplicate entry` | 初始化脚本已经执行过，或表中已有相同业务编号。不要重复执行 `02_init_data.sql`，先按第 5 节检查数据 |
| `ERROR 1452 (23000): foreign key constraint fails` | 确保完整执行建表脚本，并按文件原始顺序完整执行初始化脚本，不要局部跳过父表数据 |
| `ERROR 3819 (HY000): Check constraint is violated` | 检查是否修改过初始化数据或表结构；恢复使用交付文件，确认 MySQL 版本为 8.0.16+ |
| CHECK 约束未报错、未生效 | 检查实际服务端版本；MySQL 8.0.16 之前的版本不会强制执行 CHECK |
| 中文乱码 | 客户端连接使用 `--default-character-set=utf8mb4`，并确认管理工具连接编码为 utf8mb4 |
| `Warning 1681: Integer display width is deprecated` | 这是设计文档规定的 `TINYINT(1)` 在新版 MySQL 上的非致命弃用警告，不影响建表或数据插入，不应因此擅自更改字段类型 |
| 命令行提示找不到 `mysql` | 安装 MySQL 客户端，或将客户端 `bin` 目录加入 PATH 后重试 |

## 7. 本次实际验证结果

本次已在**独立临时 MySQL 9.5.0 实例**中实际执行两个 SQL 文件，未连接或修改现有 root 数据库：

- 11 张表全部创建成功，均为 InnoDB / utf8mb4_general_ci。
- 元数据核对结果：11 个主键、17 条外键、8 个唯一约束、11 个 CHECK 约束；17 条外键的删除和更新策略全部为 RESTRICT。
- 80 条初始化数据全部插入并提交成功，无 NOT NULL、UNIQUE、CHECK 或外键错误。
- 在院/出院人数为 5/2；病床占用不一致 0 条；病房快照不一致 0 条；协助身份无效 0 条。
- 多药品处方、空字符串规格、医生与护士协助、病床历史复用均已覆盖。
- 7 个 SQL 中的 BCrypt 哈希均通过真实密码校验，错误密码校验被拒绝。
- 仅出现两次 `TINYINT(1)` 显示宽度弃用警告，未影响执行结果；字段仍严格保持设计文档定义。

## 8. 尚需人工确认

- 目标部署环境的 MySQL 版本、连接地址、账号和密码需要由使用者提供；本机现有 MySQL root 账号需要密码，因此本次没有使用或修改该实例。
- 业务编号正式编码规则、职称和类型等字典值、后续 BCrypt 实现库选择，仍按 `DATABASE_DESIGN.md` 第 10 节处理，本阶段未因此改变表结构。
