# 医院信息管理系统 数据库设计文档

| 项目 | 内容 |
| --- | --- |
| 实训题目 | 实训题目九：医院信息管理系统 |
| 数据库名称 | hospital_management |
| 数据库 | MySQL 8.0+（建议 8.0.16 及以上，CHECK 约束强制生效） |
| 存储引擎 | InnoDB（支持事务与外键） |
| 字符集 / 排序规则 | utf8mb4 / utf8mb4_general_ci |
| 文档阶段 | 仅结构设计（不建库、不执行 SQL、不生成建表语句） |
| 配套技术栈 | Spring Boot 3.x + Java 17 + Maven + MyBatis-Plus + Druid + Thymeleaf + Lombok + HttpSession |

---

## 1. 设计概述

### 1.1 范围与依据

本文档以老师提供的参考关系模式（十张业务表）为唯一基准，在完整保留其表与主要字段的前提下，进行字段类型、主外键、约束、索引的规范化设计，并按既定方案额外增加一张系统用户表 `sys_user` 用于登录与权限管理。

本阶段只做结构设计：不连接数据库、不执行 SQL、不生成建表语句、不编写 Java 代码。

### 1.2 设计目标

1. **忠实还原老师模式**：十张业务表一张不删、一个核心字段不删，字段语义不变。
2. **关联完整性**：所有可建立外键的关联均使用真实外键（InnoDB FOREIGN KEY）保证引用完整性；确实无法建立外键的关联，明确说明原因与替代方案。
3. **业务一致性**：通过主键、唯一键、CHECK 约束、默认值保证编号唯一、金额非负、日期逻辑正确、协助人员身份明确等业务规则。
4. **支撑登录权限**：`sys_user` 与业务人员通过可外键校验的定向关联字段绑定，密码哈希加盐存储（BCrypt），角色四种（ADMIN / DOCTOR / NURSE / PATIENT），登录态由后续 HttpSession 管理。
5. **面向开发**：全部单列主键（无复合主键），命名规范，时间戳字段齐全，兼容 MyBatis-Plus 的 `@TableId` / 驼峰映射 / 自动填充。

### 1.3 已确定的设计决策（本文档直接采纳，不再讨论）

| 决策项 | 取值 | 落地方式 |
| --- | --- | --- |
| 病人住院设计 | simple | 一条 `patient` 记录即一次住院，住院号为业务标识；不建患者档案表、不建住院记录表 |
| 处方设计 | single | 一条 `prescription` 记录即处方中的一种药品；不拆处方主表 / 明细表 |
| 手术协助人员 | both | `assistance` 保留老师字段并新增护士关联字段，医生、护士均可协助，身份由约束保证明确 |

### 1.4 总体约定

- **命名**：表名、字段名一律小写下划线（snake_case）；布尔字段 `is_` 前缀；创建/更新时间统一为 `created_at` / `updated_at`；外键列名与被引用列同名，便于对应。
- **类型策略**：
  - 金额一律 `DECIMAL(10,2)`，不用 FLOAT / DOUBLE；
  - 日期 `DATE`，时刻 `TIME`，时间戳 `DATETIME`；
  - 数量 `INT`；布尔/标志 `TINYINT(1)`；
  - 性别 `CHAR(1)`；业务编号 `VARCHAR(20)`；姓名 `VARCHAR(50)`；其余文本按需 `VARCHAR`。
- **取值约束策略**：取值集合小且稳定的字段（性别、角色、空床标志、协助身份等）用 CHECK 约束硬性限定；取值集合可能扩充的字段（职称、床型、手术室类型、手术类型、科别等）用字段备注给出建议字典值，由应用层下拉框控制，不写死 CHECK。
- **通用时间戳字段**（除特别说明外，每张表末尾两列）：
  - `created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP`：创建时间；
  - `updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP`，记录更新时自动刷新：更新时间。
  - 可由数据库默认值维护，也可交由 MyBatis-Plus 字段自动填充，二者取其一即可。
- **删除策略**：业务数据不做物理删除，统一 `ON DELETE RESTRICT / ON UPDATE RESTRICT`；需要"删除"语义时用状态字段（如 `sys_user.status`）或在应用层控制。
- **业务编号**：住院号、工号、各类单据编号均为系统生成的业务编码（编码规则见第 10 节确认事项 1），因此相应主键为 `VARCHAR`，插入时由应用赋值（MyBatis-Plus `IdType.INPUT`）。

---

## 2. 数据库总体设计

### 2.1 数据表清单（共 11 张 = 10 张业务表 + 1 张系统表）

| 序号 | 表名 | 中文名 | 定位 | 主键 |
| --- | --- | --- | --- | --- |
| 1 | patient | 病人表 | 一次住院一条记录（simple 设计） | admission_no |
| 2 | doctor | 医生表 | 医生基础信息 | doctor_no |
| 3 | nurse | 护士表 | 护士基础信息 | nurse_no |
| 4 | bed | 病床表 | 病床与占用状态 | bed_id |
| 5 | operating_room | 手术室表 | 手术室基础信息 | room_no |
| 6 | surgery | 手术表 | 手术安排与费用 | surgery_no |
| 7 | diagnosis | 诊断书表 | 出具给住院病人的诊断书 | diagnosis_no |
| 8 | receipt | 收据表 | 住院相关收费凭据 | receipt_no |
| 9 | assistance | 协助表 | 手术协助人员（医生/护士均可，both 设计） | assistance_no |
| 10 | prescription | 处方表 | 处方药品行（single 单表设计，一行一药） | id（自增） |
| 11 | sys_user | 系统用户表 | 登录账号与角色，关联业务人员 | id（自增） |

### 2.2 业务表与 sys_user 的关系

- `sys_user` 是纯系统表，四种角色：ADMIN（管理员）、DOCTOR（医生）、NURSE（护士）、PATIENT（病人）。
- **ADMIN 不关联任何业务记录**（三个关联字段均为 NULL）。
- DOCTOR / NURSE / PATIENT 账号分别通过 `doctor_no` / `nurse_no` / `admission_no` 三个**独立、定向**的关联字段绑定到 `doctor` / `nurse` / `patient` 业务记录。
- **PATIENT 账号绑定一条住院记录**：一个 PATIENT 账号通过 `admission_no` 绑定一条 `patient` 住院记录（simple 设计）；同一病人再次住院时，由管理员将该账号改绑到新的住院记录。这是实训范围内的临时处理方案——本系统定位为住院管理系统，不作为长期患者档案系统。
- 三个关联字段均为**真实外键**，且各自建唯一索引，保证：
  - 每位医生 / 护士 / 病人至多拥有一个账号（1:1）；
  - 每个账号至多关联一种业务身份（配合 CHECK 约束，角色与关联字段严格一致）。
- 不采用"一张关联表 + 类型判别字段"的多态外键设计，因为多态外键无法用数据库约束保证完整性。

### 2.3 老师字段保留对照（总览）

十张业务表的老师字段全部保留，无删除、无合并；新增字段仅限：关联完整性所需的 `bed_id`（patient）、`nurse_no`（assistance）、代理主键 `id`（prescription）、业务时间 `diagnosis_date`（diagnosis）、统一时间戳。

| 表 | 老师字段保留 | 新增字段 |
| --- | --- | --- |
| patient | 7/7（住院号、姓名、性别、地址、病房编号、入院日期、出院日期） | bed_id、created_at、updated_at |
| doctor | 3/3（医生工号、姓名、职称） | created_at、updated_at |
| nurse | 4/4（护士工号、姓名、职称、手术室编号） | created_at、updated_at |
| bed | 6/6（病床编号、病房号、床位号、类型、空床标志、护士工号） | created_at、updated_at |
| operating_room | 2/2（手术室编号、类型） | created_at、updated_at |
| surgery | 8/8（手术编号、类型、日期、时间、费用、手术室编号、医生工号、住院号） | created_at、updated_at |
| diagnosis | 5/5（诊断书编号、科别、诊断、医生工号、住院号） | diagnosis_date、created_at、updated_at |
| receipt | 6/6（收据编号、项目、金额、收款员、日期、住院号） | created_at、updated_at |
| assistance | 4/4（协助编号、手术编号、医生工号、角色） | nurse_no、created_at、updated_at |
| prescription | 7/7（处方单号、药品名称、规格、数量、费用、住院号、医生工号） | id、created_at、updated_at |

---

## 3. 详细字段设计

说明：主键列"是"即主键；外键列给出被引用表.列；NULL 列"否"即 NOT NULL。`–` 表示该类型不含长度概念。

### 3.1 病人表 patient

simple 设计：一条记录代表一次住院，住院号 `admission_no` 为业务标识；不另建患者档案表或住院记录表。出院后记录保留，作为住院历史。

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| admission_no | 住院号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键，入院时生成，编码规则待确认 |
| name | 姓名 | VARCHAR | 50 | 否 | 否 | 否 | 无 | — |
| gender | 性别 | CHAR | 1 | 否 | 否 | 否 | 无 | CHECK：取值仅 M / F；M=男，F=女 |
| address | 地址 | VARCHAR | 200 | 是 | 否 | 否 | NULL | 家庭住址，入院登记建议必填 |
| ward_no | 病房编号 | VARCHAR | 20 | 是 | 否 | 否 | NULL | 老师字段。受控冗余快照：分配病床后由应用从 bed.ward_no 同步，不建外键（原因见 4.3-1） |
| bed_id | 病床编号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | **新增**。外键 → bed.bed_id；本次住院分配的病床，入院时允许暂未分床；出院后**不清空**，作为住院历史保留 |
| admission_date | 入院日期 | DATE | – | 否 | 否 | 否 | 无 | 老师字段"入院日期" |
| discharge_date | 出院日期 | DATE | – | 是 | 否 | 否 | NULL | 老师字段"出院日期"。NULL 表示在院；CHECK：非空时不得早于入院日期。在院/出院状态由本列是否为空推导，不另设状态列 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：外键 bed_id（InnoDB 自动创建）；`idx_patient_name (name)` 按姓名检索病人。

### 3.2 医生表 doctor

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| doctor_no | 医生工号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| name | 姓名 | VARCHAR | 50 | 否 | 否 | 否 | 无 | — |
| title | 职称 | VARCHAR | 30 | 否 | 否 | 否 | 无 | 建议字典：住院医师 / 主治医师 / 副主任医师 / 主任医师 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：`idx_doctor_name (name)` 按姓名检索医生。

### 3.3 护士表 nurse

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| nurse_no | 护士工号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| name | 姓名 | VARCHAR | 50 | 否 | 否 | 否 | 无 | — |
| title | 职称 | VARCHAR | 30 | 否 | 否 | 否 | 无 | 建议字典：护士 / 护师 / 主管护师 / 副主任护师 / 主任护师 |
| room_no | 手术室编号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 老师字段。外键 → operating_room.room_no；表示护士**固定归属**的手术室（NULL=未固定归属的病区护士）。仅代表归属关系，不限制护士实际参与的手术——实际参与哪台手术以 assistance 表记录为准 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：外键 room_no（自动）；`idx_nurse_name (name)` 按姓名检索护士。

### 3.4 病床表 bed

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| bed_id | 病床编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键，建议编码与病房床位对应（如 301-1） |
| ward_no | 病房号 | VARCHAR | 20 | 否 | 否 | 否 | 无 | 老师字段"病房号"；与 bed_no 组合唯一 |
| bed_no | 床位号 | VARCHAR | 10 | 否 | 否 | 否 | 无 | 同一病房内床位序号；与 ward_no 组合唯一 |
| type | 类型 | VARCHAR | 20 | 是 | 否 | 否 | NULL | 老师字段"类型"。建议字典：普通床 / 监护床 / 婴儿床等 |
| is_vacant | 空床标志 | TINYINT | 1 | 否 | 否 | 否 | 1 | 老师字段"空床标志"。CHECK：仅 0 / 1；1=空床可用，0=已占用。仅表示病床**当前**是否空闲，与历史住院记录无关 |
| nurse_no | 护士工号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 老师字段。外键 → nurse.nurse_no；负责护士，一个护士可负责多张床，允许暂未分配 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

约束：UNIQUE `(ward_no, bed_no)`，防止同一病房重复定义床位。
索引：上述唯一键；外键 nurse_no（自动）；`idx_bed_ward_vacant (ward_no, is_vacant)` 按病房查询空床。

### 3.5 手术室表 operating_room

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| room_no | 手术室编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键，如 OR01 |
| type | 类型 | VARCHAR | 30 | 是 | 否 | 否 | NULL | 老师字段"类型"。建议字典：普通手术室 / 层流洁净手术室 / 负压手术室 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：仅主键（数据量极小，无需额外索引）。

### 3.6 手术表 surgery

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| surgery_no | 手术编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| type | 类型 | VARCHAR | 50 | 否 | 否 | 否 | 无 | 老师字段"类型"；手术类型/名称，如"阑尾切除术" |
| surgery_date | 日期 | DATE | – | 否 | 否 | 否 | 无 | 老师字段"日期"；手术日期 |
| start_time | 时间 | TIME | – | 是 | 否 | 否 | NULL | 老师字段"时间"；计划开始时间。与日期分两列保留（老师按两字段给出，合并会删字段，见 8-4） |
| cost | 费用 | DECIMAL | (10,2) | 否 | 否 | 否 | 0.00 | 老师字段"费用"。CHECK：≥ 0，不可为负 |
| room_no | 手术室编号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 外键 → operating_room.room_no |
| doctor_no | 医生工号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 老师字段。外键 → doctor.doctor_no；主刀医生 |
| admission_no | 住院号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 外键 → patient.admission_no |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：三个外键（自动）；`idx_surgery_date (surgery_date)` 按日期查询手术 / 排班视图。

### 3.7 诊断书表 diagnosis

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| diagnosis_no | 诊断书编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| department | 科别 | VARCHAR | 30 | 否 | 否 | 否 | 无 | 老师字段"科别"，如内科 / 外科 / 儿科 |
| diagnosis_text | 诊断 | VARCHAR | 500 | 否 | 否 | 否 | 无 | 老师字段"诊断"；诊断结论文本（因表名已为 diagnosis，列名加 _text 避免同名） |
| diagnosis_date | 开具时间 | DATETIME | – | 否 | 否 | 否 | 无 | **新增**。医生实际开具诊断书的时间；与 created_at（数据库记录创建时间）语义不同，不混用 |
| doctor_no | 医生工号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 老师字段。外键 → doctor.doctor_no；出具医生 |
| admission_no | 住院号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 外键 → patient.admission_no |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 数据库记录创建时间，不兼作开具时间（开具时间见 diagnosis_date） |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：两个外键（自动）；`idx_diagnosis_department (department)` 按科别检索诊断书。

### 3.8 收据表 receipt

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| receipt_no | 收据编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| item | 项目 | VARCHAR | 100 | 否 | 否 | 否 | 无 | 老师字段"项目"；收费项目：手术费 / 药品费 / 床位费 / 护理费等 |
| amount | 金额 | DECIMAL | (10,2) | 否 | 否 | 否 | 无 | 老师字段"金额"。CHECK：≥ 0，不可为负 |
| cashier | 收款员 | VARCHAR | 50 | 否 | 否 | 否 | 无 | 老师字段"收款员"。文本属性，不建外键（原因见 4.3-2）；可存操作人姓名或系统用户名 |
| pay_date | 日期 | DATE | – | 否 | 否 | 否 | 无 | 老师字段"日期"；收款日期 |
| admission_no | 住院号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 外键 → patient.admission_no |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

索引：外键 admission_no（自动）；`idx_receipt_pay_date (pay_date)` 按日期对账。

### 3.9 协助表 assistance

既定决策 both：协助人员既可为医生也可为护士。在老师原有字段基础上**新增 `nurse_no`**；`doctor_no` 与 `nurse_no` 有且仅有一个非空，保证一条协助记录的协助人员身份明确。

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| assistance_no | 协助编号 | VARCHAR | 20 | 否 | 是 | 否 | 无 | 业务主键 |
| surgery_no | 手术编号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 老师字段。外键 → surgery.surgery_no |
| doctor_no | 医生工号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 老师字段。外键 → doctor.doctor_no；协助医生 |
| nurse_no | 护士工号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | **新增**。外键 → nurse.nurse_no；协助护士 |
| role | 角色 | VARCHAR | 30 | 否 | 否 | 否 | 无 | 老师字段"角色"。协助角色：第一助手 / 第二助手 / 器械护士 / 巡回护士等 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

约束：
1. CHECK（表级）：`doctor_no` 与 `nurse_no` **有且仅有一个非空**（异或关系），由数据库强制保证身份明确；
2. UNIQUE `(surgery_no, doctor_no)`：同一医生对同一手术只能登记一条协助记录；医生行中该列组合的 nurse 无关列未参与，护士行 doctor_no 为 NULL 不参与判重（MySQL 唯一索引对 NULL 不判重，恰好实现"条件唯一"）；
3. UNIQUE `(surgery_no, nurse_no)`：同一护士对同一手术同理。

索引：主键 + 上述两个联合唯一键；三个外键列均被这些索引覆盖（InnoDB 不会重复建索引）。

### 3.10 处方表 prescription

single 单表设计：一条记录代表一张处方中的一种药品，不拆主表 / 明细表。因此**处方单号在同一张处方的多行药品间重复，不能作为行主键**，采用自增代理主键 `id`（单列主键兼容 MyBatis-Plus），并以"处方单号 + 药品名称 + 规格"三列唯一约束保证一张处方内同一药品同一规格只有一行；规格无值时以空字符串占位，保证唯一约束完全生效（见 8-2）。

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | 主键 | BIGINT | – | 否 | 是 | 否 | 自增 | 代理主键（原因见 8-2） |
| prescription_no | 处方单号 | VARCHAR | 20 | 否 | 否 | 否 | 无 | 老师字段。处方级分组标识，同张处方多行共用；非行级唯一（single 设计的必然结果） |
| drug_name | 药品名称 | VARCHAR | 100 | 否 | 否 | 否 | 无 | 老师字段"药品名称"；与 prescription_no、spec 组合唯一 |
| spec | 规格 | VARCHAR | 100 | 否 | 否 | 否 | ''（空字符串） | 老师字段"规格"，如 0.25g×24片/盒。**NOT NULL**：无规格时存空字符串，保证三列唯一约束对"无规格"药品同样生效（NULL 会使唯一约束失效） |
| quantity | 数量 | INT | – | 否 | 否 | 否 | 无 | 老师字段"数量"。CHECK：> 0 |
| cost | 费用 | DECIMAL | (10,2) | 否 | 否 | 否 | 0.00 | 老师字段"费用"。CHECK：≥ 0；该行药品费用 |
| admission_no | 住院号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 外键 → patient.admission_no |
| doctor_no | 医生工号 | VARCHAR | 20 | 否 | 否 | 是 | 无 | 老师字段。外键 → doctor.doctor_no；开方医生 |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 兼作开方时间；处方级时间取同单号各行最小值 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

约束：UNIQUE `(prescription_no, drug_name, spec)`；spec 为 NOT NULL（空字符串占位），保证约束对"无规格"行同样生效。
索引：上述唯一键（其最左前缀 prescription_no 同时覆盖"按处方单号取整张处方"的高频查询）；两个外键（自动）；`idx_prescription_drug (drug_name)` 按药品名称统计/查询（可选）。

### 3.11 系统用户表 sys_user

| 字段名 | 中文含义 | 数据类型 | 长度/精度 | 允许NULL | 主键 | 外键 | 默认值 | 约束 / 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | 用户ID | BIGINT | – | 否 | 是 | 否 | 自增 | 代理主键 |
| username | 用户名 | VARCHAR | 50 | 否 | 否 | 否 | 无 | UNIQUE，登录账号，全局唯一 |
| password | 密码 | VARCHAR | 100 | 否 | 否 | 否 | 无 | **BCrypt 哈希值（算法自带随机盐，禁止明文、禁止可逆加密）**；BCrypt 结果固定 60 字符，列宽 100 留余量；盐内嵌于哈希串，无需单独盐列 |
| role | 角色 | VARCHAR | 20 | 否 | 否 | 否 | 无 | CHECK：仅 ADMIN / DOCTOR / NURSE / PATIENT |
| doctor_no | 医生工号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 外键 → doctor.doctor_no，且 UNIQUE；role=DOCTOR 时必填，其余角色必须为空 |
| nurse_no | 护士工号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 外键 → nurse.nurse_no，且 UNIQUE；role=NURSE 时必填，其余角色必须为空 |
| admission_no | 住院号 | VARCHAR | 20 | 是 | 否 | 是 | NULL | 外键 → patient.admission_no（字段名与被引用列同名），且 UNIQUE；role=PATIENT 时必填，其余角色必须为空；绑定一条住院记录，同一病人再住院时由管理员改绑 |
| status | 状态 | TINYINT | 1 | 否 | 否 | 否 | 1 | CHECK：仅 0 / 1；1=启用，0=停用（停用即禁止登录） |
| created_at | 创建时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP | 通用字段 |
| updated_at | 更新时间 | DATETIME | – | 否 | 否 | 否 | CURRENT_TIMESTAMP（更新自动刷新） | 通用字段 |

CHECK（表级）——**角色与业务人员关联严格一致**，四选一：

- role = ADMIN：doctor_no、nurse_no、admission_no **全部为空**；
- role = DOCTOR：仅 doctor_no 非空；
- role = NURSE：仅 nurse_no 非空；
- role = PATIENT：仅 admission_no 非空。

唯一约束：UNIQUE `(username)`；UNIQUE `(doctor_no)`、UNIQUE `(nurse_no)`、UNIQUE `(admission_no)`（三者分别保证一位业务人员至多一个账号，构成 1:1）。

索引：主键 + 上述 4 个唯一索引（三个外键列被对应唯一索引覆盖，无需重复建索引）。登录仅按 username 查询，已由唯一索引覆盖，不另建索引。

说明：不设 real_name 之类冗余列——展示姓名统一通过关联的 doctor / nurse / patient 记录获取。

---

## 4. 主键与外键设计

### 4.1 主键设计一览

| 表 | 主键 | 类型 | 选取理由 |
| --- | --- | --- | --- |
| patient | admission_no | VARCHAR(20) | 老师模式以住院号为业务标识（simple 设计），自然键直接作主键 |
| doctor | doctor_no | VARCHAR(20) | 工号即业务标识 |
| nurse | nurse_no | VARCHAR(20) | 工号即业务标识 |
| bed | bed_id | VARCHAR(20) | 老师给出"病床编号"字段 |
| operating_room | room_no | VARCHAR(20) | 手术室编号即业务标识 |
| surgery | surgery_no | VARCHAR(20) | 手术编号即业务标识 |
| diagnosis | diagnosis_no | VARCHAR(20) | 诊断书编号即业务标识 |
| receipt | receipt_no | VARCHAR(20) | 收据编号即业务标识 |
| assistance | assistance_no | VARCHAR(20) | 协助编号即业务标识 |
| prescription | id | BIGINT 自增 | single 设计下行级无业务唯一键（处方单号跨行重复），必须用代理主键 |
| sys_user | id | BIGINT 自增 | 系统表常规代理主键 |

全部为**单列主键**，无复合主键，兼容 MyBatis-Plus `@TableId`（业务主键 `IdType.INPUT`，自增主键 `IdType.AUTO`）。

### 4.2 外键关系一览（共 17 条，全部真实外键）

| # | 子表.列 | 引用 | 可空 | 业务含义 | 建议策略 |
| --- | --- | --- | --- | --- | --- |
| 1 | patient.bed_id | bed.bed_id | 是 | 本次住院分配病床（出院后保留为历史） | RESTRICT |
| 2 | nurse.room_no | operating_room.room_no | 是 | 护士固定归属手术室（不限制实际参与，见 3.3） | RESTRICT |
| 3 | bed.nurse_no | nurse.nurse_no | 是 | 病床负责护士 | RESTRICT |
| 4 | surgery.room_no | operating_room.room_no | 否 | 手术所在手术室 | RESTRICT |
| 5 | surgery.doctor_no | doctor.doctor_no | 否 | 手术主刀医生 | RESTRICT |
| 6 | surgery.admission_no | patient.admission_no | 否 | 手术对象病人 | RESTRICT |
| 7 | diagnosis.doctor_no | doctor.doctor_no | 否 | 诊断书出具医生 | RESTRICT |
| 8 | diagnosis.admission_no | patient.admission_no | 否 | 诊断书对象病人 | RESTRICT |
| 9 | receipt.admission_no | patient.admission_no | 否 | 收据对象病人 | RESTRICT |
| 10 | prescription.admission_no | patient.admission_no | 否 | 处方对象病人 | RESTRICT |
| 11 | prescription.doctor_no | doctor.doctor_no | 否 | 开方医生 | RESTRICT |
| 12 | assistance.surgery_no | surgery.surgery_no | 否 | 协助所属手术 | RESTRICT |
| 13 | assistance.doctor_no | doctor.doctor_no | 是 | 协助医生（与 nurse_no 互斥） | RESTRICT |
| 14 | assistance.nurse_no | nurse.nurse_no | 是 | 协助护士（与 doctor_no 互斥） | RESTRICT |
| 15 | sys_user.doctor_no | doctor.doctor_no | 是 | 医生账号关联（UNIQUE，1:1） | RESTRICT |
| 16 | sys_user.nurse_no | nurse.nurse_no | 是 | 护士账号关联（UNIQUE，1:1） | RESTRICT |
| 17 | sys_user.admission_no | patient.admission_no | 是 | 病人账号关联（UNIQUE，1:1，绑定一条住院记录） | RESTRICT |

统一采用 RESTRICT：业务编号不修改、业务记录不物理删除（停用走状态列），外键不会被级联更新/删除意外破坏。

### 4.3 无法建立普通外键的关联及处理方案

| # | 关联 | 无法建外键的原因 | 处理方案 |
| --- | --- | --- | --- |
| 1 | patient.ward_no → 病房 | bed.ward_no 在 bed 表中不唯一（一个病房有多张床），不能作被引用列 | 真实关联由 patient.bed_id 外键承担；ward_no 保留为老师字段，作为分床时的"病房快照"由应用同步（受控冗余，以 bed 为准） |
| 2 | receipt.cashier → 收款员账号 | 老师将其定义为文本属性；收款员未必是系统账号，且不排除手工收据场景 | 保留 VARCHAR 文本；如需强一致，可人工确认后改为关联 sys_user.username（见第 10 节 4） |
| 3 | 同一病床同一时刻至多一名在院病人 | 跨行业务规则，任何单表约束（主键/唯一/CHECK）都无法表达 | bed.is_vacant 标志 + Service 层事务控制：分床时对目标病床记录加行锁（或等效原子条件更新）后校验 is_vacant=1 并置 0；换床、出院在同一事务内同步病床状态（见 5.3） |
| 4 | 主刀医生不得重复登记为同一手术的协助医生 | 需要跨表比较（assistance.doctor_no 与 surgery.doctor_no） | 应用层校验；数据库层面已由"协助行必有 surgery_no 外键"保证数据可校验 |
| 5 | 同一手术室同时段不排两台手术 | 老师未提供结束时间，无法表达时间段重叠 | 应用层排班校验；如需数据库层支持，可增加 end_time 列（见第 10 节 5） |

---

## 5. 约束与索引设计

### 5.1 唯一性约束汇总

| 约束对象 | 表 | 约束 |
| --- | --- | --- |
| 住院号 | patient | 主键（唯一） |
| 医生工号 | doctor | 主键（唯一） |
| 护士工号 | nurse | 主键（唯一） |
| 手术室编号 | operating_room | 主键（唯一） |
| 手术编号 | surgery | 主键（唯一） |
| 诊断书编号 | diagnosis | 主键（唯一） |
| 收据编号 | receipt | 主键（唯一） |
| 处方单号 | prescription | **非行级唯一**（single 设计：一张处方多行共用单号）；行级唯一落在（处方单号, 药品名称, 规格），spec 为 NOT NULL（无规格存空字符串），约束完全生效 |
| 协助编号 | assistance | 主键（唯一） |
| 病房 + 床位 | bed | UNIQUE (ward_no, bed_no) |
| 手术内协助医生 | assistance | UNIQUE (surgery_no, doctor_no) |
| 手术内协助护士 | assistance | UNIQUE (surgery_no, nurse_no) |
| 用户名 | sys_user | UNIQUE (username) |
| 业务人员↔账号 | sys_user | UNIQUE (doctor_no) / UNIQUE (nurse_no) / UNIQUE (admission_no) |

### 5.2 数据库层业务约束（CHECK 等）

| 业务规则 | 落地方式 |
| --- | --- |
| 性别仅男/女 | patient.gender CHECK（M / F） |
| 手术费用、处方费用、收据金额非负 | surgery.cost ≥ 0；prescription.cost ≥ 0；receipt.amount ≥ 0（DECIMAL，杜绝浮点误差） |
| 处方数量为正 | prescription.quantity > 0 |
| 处方规格非空占位 | prescription.spec NOT NULL，无规格时存空字符串（保证三列唯一约束完全生效） |
| 空床标志、用户状态仅 0/1 | bed.is_vacant、sys_user.status CHECK |
| 出院日期不早于入院日期 | discharge_date 非空时 ≥ admission_date（表级 CHECK） |
| 手术协助人员身份明确 | assistance 表级 CHECK：doctor_no 与 nurse_no 有且仅有一个非空 |
| 用户角色取值合法 | sys_user.role CHECK（ADMIN/DOCTOR/NURSE/PATIENT） |
| 用户角色与业务关联一致 | sys_user 表级 CHECK（见 3.11 四选一规则） |
| 入院日期必填 | admission_date NOT NULL |

注：CHECK 约束需 MySQL 8.0.16 及以上才强制生效（此前版本仅语法解析不校验），技术选型已注明。

### 5.3 由应用层保证的业务规则（数据库无法表达，已说明原因）

| 规则 | 原因 | 应用层做法 |
| --- | --- | --- |
| 同一病床同一时刻至多一名在院病人（一张床可对应多条历史住院记录） | 跨行跨表规则，数据库约束无法表达 | 分床 / 换床 / 出院统一由 Service 层**事务**处理；分床时先对目标病床记录加**行锁（悲观锁）**或采用等效的原子条件更新（乐观并发控制），再校验 is_vacant=1 → 置 0 → 写入 patient.bed_id 与 ward_no 快照，防止并发将同一张空床分给两名病人 |
| 换床 | 状态迁移 | 同一事务内：原病床 is_vacant 置 1；新病床按上述并发控制方式锁定后置 0；同步更新 patient.bed_id 与 ward_no |
| 出院释放病床并同步病床状态 | 状态迁移 | 出院事务：置 discharge_date，bed.is_vacant 置 1（释放病床）；历史住院记录及其 bed_id **保留不清空**，is_vacant 仅反映病床当前是否空闲 |
| 在院 / 出院状态展示 | 由 discharge_date 是否为 NULL 推导，不设冗余状态列 | 查询条件 discharge_date IS NULL |
| 主刀医生不重复出现在协助记录 | 跨表比较 | 保存协助记录前校验 |
| 手术室排班时段冲突 | 无结束时间字段 | 排班时按日期 + 手术室查询校验 |
| 密码安全 | — | 注册/改密时 BCrypt 加密；登录时 BCrypt 校验；HttpSession 保存 userId、role 及关联业务编号 |
| 业务编号生成 | 系统生成编码 | 统一编号生成服务（格式见第 10 节 1） |

### 5.4 索引设计

原则：主键索引、唯一索引、外键索引（InnoDB 对外键列自动建索引，不重复声明）之外，只为高频查询加少量二级索引；实训数据规模小，避免无意义索引。

| 表 | 索引 | 类型 | 用途 |
| --- | --- | --- | --- |
| patient | idx_patient_name (name) | 普通 | 按姓名查病人 |
| doctor | idx_doctor_name (name) | 普通 | 按姓名查医生 |
| nurse | idx_nurse_name (name) | 普通 | 按姓名查护士 |
| bed | uk (ward_no, bed_no) | 唯一 | 病房床位定义唯一 |
| bed | idx_bed_ward_vacant (ward_no, is_vacant) | 普通 | 按病房查空床 |
| surgery | idx_surgery_date (surgery_date) | 普通 | 按日期查手术 / 排班 |
| diagnosis | idx_diagnosis_department (department) | 普通 | 按科别查诊断书 |
| receipt | idx_receipt_pay_date (pay_date) | 普通 | 按日期对账 |
| prescription | uk (prescription_no, drug_name, spec) | 唯一 | 处方内同一药品同一规格唯一；左前缀覆盖"按单号取整张处方" |
| prescription | idx_prescription_drug (drug_name) | 普通（可选） | 按药品名称统计 |
| sys_user | uk (username) 等四个唯一键 | 唯一 | 登录与 1:1 关联 |

不建索引的字段说明：类型、职称、科别等低选择性字段除 diagnosis.department 外不加索引；小表（operating_room、assistance 等）主键/外键索引已够用。

---

## 6. 数据库关系说明（基数一览）

| 关系 | 基数 | 表达方式 | 说明 |
| --- | --- | --- | --- |
| 病床 — 病人 | 1 : N（历史视角） | patient.bed_id 外键 | 一张病床可对应**多条历史住院记录**（simple 设计，出院后记录与 bed_id 保留）；**一条住院记录至多关联一张病床**，入院时允许暂未分床；**同一时刻**经 is_vacant 保证至多一名在院病人（此时语义为 1:1）；分床 / 换床 / 出院由 Service 层事务 + 行锁控制并发（见 5.3） |
| 病人 — 手术 | 1 : N | surgery.admission_no | 一个病人（一次住院）可做多台手术 |
| 病人 — 诊断书 | 1 : N | diagnosis.admission_no | 一个病人可有多份诊断书 |
| 病人 — 收据 | 1 : N | receipt.admission_no | 一个病人可有多张收据 |
| 病人 — 处方 | 1 : N | prescription.admission_no | 一个病人可有多张处方；单张处方多行药品共用处方单号 |
| 医生 — 手术（主刀） | 1 : N | surgery.doctor_no | 一个医生可主刀多台手术 |
| 医生 — 手术（参与：主刀 + 协助） | M : N | surgery.doctor_no + assistance 两表 | 医生参与多台手术、一台手术多名医生参与；老师模式以"主刀列 + 协助表"表达，无需再造中间表 |
| 手术 — 协助记录 | 1 : N | assistance.surgery_no | 一台手术可有多条协助记录 |
| 医生 — 协助记录 | 1 : N（每条 0..1 医生） | assistance.doctor_no | 协助人员可为医生 |
| 护士 — 协助记录 | 1 : N（每条 0..1 护士） | assistance.nurse_no | 协助人员可为护士（both 设计落地） |
| 护士 — 病床 | 1 : N | bed.nurse_no | 一个护士可负责多张病床 |
| 手术室 — 手术 | 1 : N | surgery.room_no | 一间手术室可安排多台不同时间的手术 |
| 手术室 — 护士 | 1 : N（可选，固定归属） | nurse.room_no | room_no 表示护士**固定归属**的手术室：一间手术室可有多名归属护士，护士也可未归属；**不代表护士只能参与该手术室的手术**，实际参与以 assistance 表记录为准 |
| 医生/护士/病人 — 系统用户 | 1 : 1（可选双侧） | sys_user 三个定向外键 + 各自 UNIQUE | 每位业务人员至多一个账号；每个账号至多绑定一种业务身份；管理员无关联；病人账号绑定一条住院记录，同一病人再住院由管理员改绑 |
| 处方行 — 医生 / 病人 | 1 : N（行级冗余关联） | prescription 两外键 | single 设计下每行都带住院号与医生工号，属老师模式的既定形态，非异常冗余 |

老师参考字段无法完整表达的关系及最小调整（均已在第 8 节论证）：
1. 病人—病床：老师只给 patient.病房编号，无法外键 → patient 新增 bed_id；
2. 护士协助手术：老师 assistance 只有医生工号 → 新增 nurse_no（既定 both 决策的落地）；
3. 处方行主键：single 设计使处方单号不唯一 → 增加自增 id。

---

## 7. ER 关系图

```mermaid
erDiagram
    %% ===== 业务人员与基础设施 =====
    patient {
        varchar admission_no PK "住院号"
        varchar name "姓名"
        char gender "性别"
        varchar address "地址"
        varchar ward_no "病房编号-快照"
        varchar bed_id FK "病床编号"
        date admission_date "入院日期"
        date discharge_date "出院日期"
    }
    doctor {
        varchar doctor_no PK "医生工号"
        varchar name "姓名"
        varchar title "职称"
    }
    nurse {
        varchar nurse_no PK "护士工号"
        varchar name "姓名"
        varchar title "职称"
        varchar room_no FK "手术室编号"
    }
    bed {
        varchar bed_id PK "病床编号"
        varchar ward_no "病房号"
        varchar bed_no "床位号"
        varchar type "类型"
        tinyint is_vacant "空床标志"
        varchar nurse_no FK "负责护士工号"
    }
    operating_room {
        varchar room_no PK "手术室编号"
        varchar type "类型"
    }

    %% ===== 业务单据 =====
    surgery {
        varchar surgery_no PK "手术编号"
        varchar type "手术类型"
        date surgery_date "日期"
        time start_time "时间"
        decimal cost "费用"
        varchar room_no FK "手术室编号"
        varchar doctor_no FK "主刀医生工号"
        varchar admission_no FK "住院号"
    }
    diagnosis {
        varchar diagnosis_no PK "诊断书编号"
        varchar department "科别"
        varchar diagnosis_text "诊断"
        datetime diagnosis_date "开具时间"
        varchar doctor_no FK "医生工号"
        varchar admission_no FK "住院号"
    }
    receipt {
        varchar receipt_no PK "收据编号"
        varchar item "项目"
        decimal amount "金额"
        varchar cashier "收款员"
        date pay_date "日期"
        varchar admission_no FK "住院号"
    }
    prescription {
        bigint id PK "自增主键"
        varchar prescription_no "处方单号"
        varchar drug_name "药品名称"
        varchar spec "规格"
        int quantity "数量"
        decimal cost "费用"
        varchar admission_no FK "住院号"
        varchar doctor_no FK "开方医生工号"
    }
    assistance {
        varchar assistance_no PK "协助编号"
        varchar surgery_no FK "手术编号"
        varchar doctor_no FK "协助医生工号"
        varchar nurse_no FK "协助护士工号"
        varchar role "协助角色"
    }

    %% ===== 系统用户 =====
    sys_user {
        bigint id PK "用户ID"
        varchar username "用户名"
        varchar password "BCrypt密码"
        varchar role "角色"
        varchar doctor_no FK "医生工号"
        varchar nurse_no FK "护士工号"
        varchar admission_no FK "住院号"
        tinyint status "状态"
    }

    %% ===== 关系 =====
    bed |o--o{ patient : "入住-历史"
    nurse |o--o{ bed : "负责"
    operating_room |o--o{ nurse : "固定归属"

    patient ||--o{ surgery : "接受"
    doctor ||--o{ surgery : "主刀"
    operating_room ||--o{ surgery : "安排于"

    surgery ||--o{ assistance : "包含协助"
    doctor |o--o{ assistance : "医生协助"
    nurse |o--o{ assistance : "护士协助"

    patient ||--o{ diagnosis : "获得"
    doctor ||--o{ diagnosis : "出具"

    patient ||--o{ receipt : "缴纳"

    patient ||--o{ prescription : "使用"
    doctor ||--o{ prescription : "开具"

    doctor |o--o| sys_user : "拥有账号"
    nurse |o--o| sys_user : "拥有账号"
    patient |o--o| sys_user : "拥有账号"
```

读法说明：`||--o{` 为一对多；`|o` / `o|` 表示 0..1（可空一侧）。
- `bed |o--o{ patient`：bed 一侧的 `|o` 表示**一条住院记录关联 0..1 张病床**（入院时允许暂未分床）；patient 一侧的 `o{` 表示**一张病床对应 0..N 条历史住院记录**（病床跨住院周期复用，出院后记录与 bed_id 保留）。与第 6 节"病床 — 病人 1:N（历史视角）"一致。
- `operating_room |o--o{ nurse`：手术室与护士为**固定归属**关系（可空），不代表护士只能在该手术室参与手术，实际参与以 assistance 记录为准。
- `sys_user` 三条 1:1 关联为可选双侧 1:1，由唯一外键约束保证；PATIENT 账号通过 `admission_no` 绑定一条住院记录。

---

## 8. 设计问题与最小调整说明

老师参考模式存在以下设计缺口/隐患。处理原则：**先说明问题，再做最小必要调整，不擅自改变既定设计选择**。

| # | 发现的问题 | 影响 | 最小调整方案 | 理由 |
| --- | --- | --- | --- | --- |
| 1 | patient 仅有"病房编号"，与 bed 表无法建立引用完整性（bed.ward_no 不唯一，不可被外键引用） | 病人—病床关系无数据库约束，可能引用不存在的病房 | patient **新增 bed_id 外键**；病房编号保留为分床快照 | 同时满足"保留老师字段"与"优先真实外键"两项要求的最小改动（仅加一列） |
| 2 | single 单表设计下，处方单号在同一处方多行间重复，无法作行主键 | 处方表无合法主键 | **新增 BIGINT 自增 id 作代理主键**，并以 UNIQUE（处方单号, 药品名称, 规格）保证处方内同一药品同一规格不重复；spec 设为 NOT NULL、无规格存空字符串，避免 NULL 使唯一约束对"无规格"行失效 | 既定 single 决策的必然结果；代理主键兼容 MyBatis-Plus 单列 @TableId |
| 3 | assistance 原始仅"医生工号"，无法表达护士协助 | 既定 both 决策无法落地 | **新增 nurse_no 外键** + doctor_no/nurse_no 互斥 CHECK + 两个联合唯一键 | 医生、护士都以真实外键参与；一条记录身份由数据库强制明确 |
| 4 | 老师将手术"日期""时间"列为两个字段 | 若合并为 DATETIME 会删除老师字段 | 保留两列：surgery_date（DATE）+ start_time（TIME） | 不删除老师字段；如需结束时间/跨午夜支持见第 10 节 5 |
| 5 | 全部老师表无创建/更新时间 | 无法审计与排错 | 统一加 created_at / updated_at | 任务允许的辅助字段，不改变业务语义 |
| 6 | patient.ward_no 与 bed.ward_no 天然重复 | 两处数据可能不一致 | 受控冗余：以 bed 为准，分床/换床时应用同步；不建外键并已说明原因 | 保留老师字段的最小代价；冗余范围被明确圈定且只有这一处 |
| 7 | 无"在院/出院"状态字段 | 状态判断依赖约定 | 由 discharge_date 是否为 NULL 推导，**不新增状态列** | 避免同一状态两列表达的冗余 |
| 8 | receipt.收款员 为纯文本 | 无法约束到真实人员 | 保留文本，备注写明；是否改为关联系统用户列入待确认 | 不过度设计，保持老师字段语义 |
| 9 | prescription 无单价列，费用无法按"单价×数量"校验 | 费用准确性依赖录入 | 暂不加列，cost 即该行药品合计费用 | 最小改动；如需精确计费（增加单价列）需另行确认 |
| 10 | 老师未给诊断书开具时间字段，原方案以 created_at 兼作开具时间 | 记录创建时间与实际开具时间混用，录入晚于开具时失真 | **新增 diagnosis_date DATETIME NOT NULL** 记录医生实际开具时间；created_at 仍仅表示数据库记录创建时间 | 老师字段未覆盖的业务时间，属允许的辅助字段；两列语义分离 |

---

## 9. 设计检查清单

| 检查项 | 结论 | 说明 |
| --- | --- | --- |
| 是否完整保留老师的十张业务表 | ✅ 通过 | 2.1 / 2.3：10 张业务表一张不少，老师字段 100% 保留（仅改名规范化），无删除、无合并、无替换 |
| 是否只额外增加一张 sys_user | ✅ 通过 | 新增表仅 sys_user；其余改动均为已有表内新增列/约束，未新增业务表 |
| 是否符合 simple 病人住院设计 | ✅ 通过 | patient 即住院记录，住院号为主键；未建患者档案表、住院记录表 |
| 是否符合 single 处方设计 | ✅ 通过 | prescription 单表一行一药；未拆主表/明细表；处方单号作为组标识保留 |
| 是否支持医生和护士共同参与手术协助 | ✅ 通过 | assistance 保留老师字段并新增 nurse_no；互斥 CHECK + 双唯一键保证每条协助记录身份明确、不重复 |
| 是否存在字段重复或不合理的数据冗余 | ✅ 通过（1 处受控冗余） | 唯一冗余为 patient.ward_no 快照（老师字段，不能删），已定义同步规则并以 bed 为准；prescription 行级住院号/医生工号是 single 设计既定形态；未加状态列、未加 real_name 等冗余 |
| 是否存在无法建立的外键或不合理的关联 | ✅ 通过 | 17 条真实外键全部可建立；5 处无法建外键的关联均在 4.3 说明原因与替代方案；未使用多态外键 |
| 是否满足后续 Spring Boot + MyBatis-Plus 开发需要 | ✅ 通过 | 全部单列主键（INPUT/AUTO 两种 IdType 可直接映射）；snake_case 与驼峰自动映射；created_at/updated_at 可自动填充；无复合主键、无多态外键等 MP 不友好结构；Druid / Thymeleaf / HttpSession 均可直接对接 |
| 金额是否使用 DECIMAL | ✅ 通过 | cost / amount 均 DECIMAL(10,2)，含非负 CHECK |
| 日期时间类型是否合理 | ✅ 通过 | 日期 DATE、时刻 TIME、时间戳 DATETIME，选择理由见各表 |
| 数量类型是否合理 | ✅ 通过 | quantity INT，CHECK > 0 |
| 编号唯一性是否齐全 | ✅ 通过 | 见 5.1：住院号、工号、手术室、手术、诊断书、收据、协助编号均为主键；处方单号按 single 设计语义处理并论证 |
| 诊断书开具时间是否与记录创建时间分离 | ✅ 通过 | diagnosis_date（开具时间，DATETIME NOT NULL）与 created_at（记录创建时间）两列并存，语义不混用 |
| 病床并发分配是否有并发控制方案 | ✅ 通过 | 分床/换床/出院由 Service 层事务处理，分床对目标病床行加锁或等效原子条件更新，见 5.3 |
| 病人账号与住院记录绑定关系是否明确 | ✅ 通过 | PATIENT 账号经 sys_user.admission_no 绑定一条住院记录；同一病人再住院由管理员改绑（simple 设计，非长期患者档案） |

---

## 10. 尚需人工确认的事项

1. **业务编号编码规则**：住院号、医生/护士工号、手术室编号、手术编号、诊断书编号、收据编号、处方单号、协助编号的格式与生成方式（建议如 ZY+日期+序号、D001、OR01 等），需负责人确认后写入编号生成服务。
2. **性别存储值**：当前设计存 M / F（CHAR(1)），前端展示映射为男/女；若希望直接存"男/女"可改为 VARCHAR(2)，需确认。
3. **BCrypt 实现选型**：推荐引入 `org.mindrot:jbcrypt`，或仅使用 spring-security-crypto 中的 BCryptPasswordEncoder（不启用 Spring Security 自动配置，符合"不引入 Spring Security 框架"的要求），需确认依赖取舍。
4. **收款员是否关联系统用户**：当前保留文本；如需强一致可改为外键关联 sys_user.username（仅限收款员必须登录系统收费的场景）。
5. **手术结束时间**：如需数据库层排班冲突校验，可增加 end_time 列；当前按最小调整未加。
6. **字典值确认**：医生/护士职称、床型、手术室类型、科别、协助角色、收费项目的标准字典（当前为备注中的建议值，未写死 CHECK）。
7. **MySQL 版本**：确认部署环境为 8.0.16+，否则 CHECK 约束不强制生效。

> 注：第二轮审核已确认并落入正文、不再列为待确认的事项——入院允许暂未分床（bed_id 可空）；出院后保留历史住院记录及 bed_id；PATIENT 账号再住院由管理员改绑；处方行级唯一键为（处方单号, 药品名称, 规格）且 spec NOT NULL。

---

## 11. 与后续开发的衔接说明（仅衔接要点，本阶段不写代码）

- **实体映射**：表 ↔ 实体类一一对应（Patient、Doctor、…、SysUser）；业务主键用 `@TableId(type = IdType.INPUT)`，prescription / sys_user 用 `IdType.AUTO`；created_at / updated_at 用 MyBatis-Plus 自动填充或数据库默认值（二选一，避免双重维护）。
- **登录流程**：按 username 查询 sys_user → BCrypt 校验 password → 校验 status=1 → 将 userId、role 及关联业务编号（doctor_no / nurse_no / admission_no）写入 HttpSession；权限拦截按 role 与该业务编号过滤数据。
- **病人端数据可见性**：PATIENT 角色以 session 中的 admission_no（住院号）过滤本人的手术、诊断书、收据、处方；同一病人再住院由管理员改绑账号的 admission_no。
- **业务编号生成**：应用层统一生成业务编号（第 10 节 1 确认后固化），插入时随实体写入 INPUT 主键。
- **事务边界**：入院分床、换床、出院、协助登记等跨表状态迁移统一放在 Service 层事务内，配合 5.3 的应用层规则实现；分床/换床对目标病床记录加行锁（或等效原子条件更新）防止并发分配同一病床；出院在同一事务内置 discharge_date、释放病床（is_vacant=1）并保留历史 bed_id。
