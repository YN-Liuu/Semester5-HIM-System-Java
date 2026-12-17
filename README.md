# 医院信息管理系统

基于 Spring Boot 的医院信息管理系统实训项目，采用服务端渲染（Thymeleaf）与 Session 登录，不依赖前后端分离框架。

## 1. 项目简介

- 技术栈：Spring Boot 3.5.7、Java 17、Maven、Thymeleaf + thymeleaf-layout-dialect、MyBatis-Plus、MySQL、Druid 连接池、Lombok。
- 分层结构：Controller → Service → ServiceImpl → Mapper → Entity。
- 登录方式：HttpSession 保存登录态，登录成功后会更换会话 ID；未登录访问受保护页面跳转 `/login`。
- 四种角色：`ADMIN`（管理员）、`DOCTOR`（医生）、`NURSE`（护士）、`PATIENT`（病人）。
- 权限模型：`/模块/manage/**` 写操作仅 ADMIN；只读路径按角色放行，未登记路径默认拒绝并返回 403。

## 2. 功能模块

| 模块 | 基本职责 | 可访问角色 |
| --- | --- | --- |
| 登录与权限管理 | 登录、退出、Session 失效处理、角色授权 | 全部角色 |
| 手术室管理 | 手术室增删改查 | ADMIN 写；ADMIN/DOCTOR/NURSE 读 |
| 医生管理 | 医生增删改查，删除前校验关联业务 | ADMIN 写；ADMIN/DOCTOR/NURSE 读 |
| 护士管理 | 护士增删改查，删除前校验关联业务 | ADMIN 写；ADMIN/DOCTOR/NURSE 读 |
| 病床管理 | 病床增删改查、床位状态维护 | ADMIN 写；ADMIN/DOCTOR/NURSE 读 |
| 患者管理 | 入院登记、分床、转床、出院、信息修改、删除 | ADMIN 写；DOCTOR 按经手范围读；NURSE 按负责病床读 |
| 手术管理 | 手术增删改查、手术室与医生时间冲突校验、住院区间校验 | ADMIN 写；DOCTOR 本人主刀或协助；NURSE 本人协助 |
| 手术协助管理 | 协助记录新增、角色修改、删除 | ADMIN 写；DOCTOR/NURSE 仅看本人协助记录 |
| 诊断管理 | 诊断书增删改查 | ADMIN 写；DOCTOR 仅本人开具记录 |
| 收费管理 | 收费记录查询与新增（不提供编辑、删除、退款） | 仅 ADMIN |
| 处方管理 | 处方药品明细查询、新增、编辑、单条删除 | ADMIN 写；DOCTOR 仅本人开具记录 |

## 3. 环境要求

- JDK 17
- Maven 3.6+
- MySQL 8.0.16 或更高版本（低于该版本不会强制执行 CHECK 约束）
- 数据库名称：`hospital_management`
- 应用端口：`8080`
- 字符集：`utf8mb4` / `utf8mb4_general_ci`，存储引擎 InnoDB

## 4. 数据库初始化

按顺序执行两个脚本（脚本不包含 DROP、数据删除或级联删除）：

```bash
mysql -u root -p --default-character-set=utf8mb4 < sql/01_create_database.sql
mysql -u root -p --default-character-set=utf8mb4 < sql/02_init_data.sql
```

注意：

- 必须先建表再初始化数据，`02_init_data.sql` 不是可重复执行脚本。
- 结构唯一依据为根目录 `DATABASE_DESIGN.md`，脚本说明见 `sql/README.md`。
- 本项目不会自动执行任何 SQL。

## 5. 环境变量与启动方式

数据库连接全部通过环境变量注入，配置文件中没有硬编码账号密码。默认连接地址为 `127.0.0.1:3307`，**请显式设置 `DB_URL`，不要连接 3306**。

macOS / Linux：

```bash
export DB_URL='jdbc:mysql://127.0.0.1:3307/hospital_management?useUnicode=true&characterEncoding=UTF-8&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true'
export DB_USERNAME='你的数据库用户名'
export DB_PASSWORD='你的数据库密码'

mvn spring-boot:run
```

启动后访问 <http://127.0.0.1:8080/login>。

## 6. 测试

测试会连接真实数据库（部分用例含事务内写入，测试结束回滚），因此运行前必须设置数据库环境变量：

```bash
export DB_URL='jdbc:mysql://127.0.0.1:3307/hospital_management?useUnicode=true&characterEncoding=UTF-8&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true'
export DB_USERNAME='你的数据库用户名'
export DB_PASSWORD='你的数据库密码'

mvn test
```

说明：

- `DatabaseSafetyTest` 会断言实际连接端口为 3307 且库名为 `hospital_management`，连接 3306 时该测试失败。
- 未配置数据库时无法运行全部测试，只能执行编译类检查（`mvn -DskipTests compile`）。

## 7. 登录演示账号

以下账号来自 `sql/README.md`，仅用于本地演示；密码在数据库中以 BCrypt 哈希保存。

| 用户名 | 角色 | 关联业务记录 | 演示密码 |
| --- | --- | --- | --- |
| `admin` | ADMIN | 无 | `Admin@123` |
| `doctor001` | DOCTOR | 医生 `D001` 陈建国 | `Doctor@123` |
| `doctor003` | DOCTOR | 医生 `D003` 王志强 | `Doctor@123` |
| `nurse001` | NURSE | 护士 `N001` 周秀兰 | `Nurse@123` |
| `nurse004` | NURSE | 护士 `N004` 马丽 | `Nurse@123` |
| `patient001` | PATIENT | 住院号 `ZY20261201001` 李明宇 | `Patient@123` |
| `patient002` | PATIENT | 住院号 `ZY20261203002` 王芳 | `Patient@123` |

正式环境应停用或更换这些演示账号。

## 8. 目录结构

```text
.
├── pom.xml
├── DATABASE_DESIGN.md          # 数据库结构设计依据
├── README.md
├── sql/                        # 建库脚本、初始化数据与执行说明
│   ├── 01_create_database.sql
│   ├── 02_init_data.sql
│   └── README.md
└── src
    ├── main
    │   ├── java/com/hospital/management
    │   │   ├── config/         # MVC 配置、密码编码器
    │   │   ├── controller/     # 页面与请求入口
    │   │   ├── dto/            # LoginUser 等传输对象
    │   │   ├── entity/         # 11 张表对应实体
    │   │   ├── interceptor/    # 登录拦截器、角色拦截器
    │   │   ├── mapper/         # MyBatis-Plus BaseMapper
    │   │   ├── service/        # 业务接口
    │   │   │   └── impl/       # 业务实现
    │   │   └── util/           # SessionUtils 等工具
    │   └── resources
    │       ├── application.yml
    │       ├── static/css/     # 全站样式
    │       └── templates/      # Thymeleaf 模板（含 layouts、fragments）
    └── test/java/com/hospital/management  # 21 个测试类
```

## 9. 已知限制

- 手术室、医生的时间冲突为应用层预检，数据库没有对应唯一约束，高并发下不能保证绝对互斥。
- 系统未引入 CSRF Token，跨站请求伪造防护不在当前课程范围内。
- 收费模块只提供查询与新增，不提供编辑、删除、退款。
- 处方以“药品明细行”为单位建模，同一处方编号对应多行，不提供整单删除与整单汇总视图。
- 所有列表未实现分页，当前演示数据量较小。
- 药物剂量、频次、库存、药房、支付与药物相互作用等功能不在本项目范围内（数据库无对应字段）。
- 已登录用户访问未登记路由会得到 403 而非 404，这是默认拒绝策略的结果。
