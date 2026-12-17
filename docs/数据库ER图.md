# 数据库 ER 图

> 依据：`sql/01_create_database.sql`（结构）与 `DATABASE_DESIGN.md`（设计说明）。
> 共 11 张表、17 条外键、8 个业务唯一键、11 个 CHECK 约束，全部外键为 `ON DELETE RESTRICT / ON UPDATE RESTRICT`。
> 本图只绘制 SQL 中真实存在的外键，不包含任何推断关系。

## 1. ER 图

```mermaid
erDiagram
    operating_room |o--o{ nurse : "room_no 固定归属"
    nurse |o--o{ bed : "nurse_no 负责病床"
    bed |o--o{ patient : "bed_id 本次住院床位"

    operating_room ||--o{ surgery : "room_no 安排手术室"
    doctor ||--o{ surgery : "doctor_no 主刀医生"
    patient ||--o{ surgery : "admission_no 住院号"

    doctor ||--o{ diagnosis : "doctor_no 出具医生"
    patient ||--o{ diagnosis : "admission_no 住院号"

    patient ||--o{ receipt : "admission_no 住院号"

    surgery ||--o{ assistance : "surgery_no 所属手术"
    doctor |o--o{ assistance : "doctor_no 协助医生"
    nurse |o--o{ assistance : "nurse_no 协助护士"

    patient ||--o{ prescription : "admission_no 住院号"
    doctor ||--o{ prescription : "doctor_no 开方医生"

    doctor |o--o| sys_user : "doctor_no 绑定账号"
    nurse |o--o| sys_user : "nurse_no 绑定账号"
    patient |o--o| sys_user : "admission_no 绑定账号"

    operating_room {
        varchar room_no PK "手术室编号"
        varchar type "手术室类型，可空"
        datetime created_at
        datetime updated_at
    }

    doctor {
        varchar doctor_no PK "医生工号"
        varchar name "姓名，普通索引"
        varchar title "职称"
        datetime created_at
        datetime updated_at
    }

    nurse {
        varchar nurse_no PK "护士工号"
        varchar name "姓名，普通索引"
        varchar title "职称"
        varchar room_no FK "固定归属手术室，可空"
        datetime created_at
        datetime updated_at
    }

    bed {
        varchar bed_id PK "病床编号"
        varchar ward_no "病房号，与 bed_no 组成联合唯一键"
        varchar bed_no "病房内床位号"
        varchar type "病床类型，可空"
        tinyint is_vacant "1=空闲 0=占用，CHECK 限定"
        varchar nurse_no FK "负责护士，可空"
        datetime created_at
        datetime updated_at
    }

    patient {
        varchar admission_no PK "住院号（业务主键）"
        varchar name "姓名，普通索引"
        char gender "M/F，CHECK 限定"
        varchar address "家庭地址，可空"
        varchar ward_no "病房号快照，非外键"
        varchar bed_id FK "本次住院床位，可空"
        date admission_date "入院日期"
        date discharge_date "出院日期，NULL 表示在院"
        datetime created_at
        datetime updated_at
    }

    surgery {
        varchar surgery_no PK "手术编号"
        varchar type "手术类型/名称"
        date surgery_date "手术日期"
        time start_time "计划开始时间，可空"
        decimal cost "手术费用，CHECK >= 0"
        varchar room_no FK "手术室编号"
        varchar doctor_no FK "主刀医生工号"
        varchar admission_no FK "住院号"
        datetime created_at
        datetime updated_at
    }

    diagnosis {
        varchar diagnosis_no PK "诊断书编号"
        varchar department "科别"
        varchar diagnosis_text "诊断结论"
        datetime diagnosis_date "实际开具时间"
        varchar doctor_no FK "出具医生工号"
        varchar admission_no FK "住院号"
        datetime created_at
        datetime updated_at
    }

    receipt {
        varchar receipt_no PK "收据编号"
        varchar item "收费项目"
        decimal amount "收费金额，CHECK >= 0"
        varchar cashier "收款员文本，非外键"
        date pay_date "收款日期"
        varchar admission_no FK "住院号"
        datetime created_at
        datetime updated_at
    }

    assistance {
        varchar assistance_no PK "协助编号"
        varchar surgery_no FK "手术编号"
        varchar doctor_no FK "协助医生，与 nurse_no 二选一"
        varchar nurse_no FK "协助护士，与 doctor_no 二选一"
        varchar role "协助角色"
        datetime created_at
        datetime updated_at
    }

    prescription {
        bigint id PK "药品明细行主键，自增"
        varchar prescription_no "处方单号，多行可重复；联合唯一键之一"
        varchar drug_name "药品名称；联合唯一键之一"
        varchar spec "规格，默认空串；联合唯一键之一"
        int quantity "数量，CHECK > 0"
        decimal cost "该行药品费用，CHECK >= 0"
        varchar admission_no FK "住院号"
        varchar doctor_no FK "开方医生工号"
        datetime created_at "兼作开方时间"
        datetime updated_at
    }

    sys_user {
        bigint id PK "用户 ID，自增"
        varchar username UK "登录用户名，唯一"
        varchar password "BCrypt 哈希，非明文"
        varchar role "ADMIN/DOCTOR/NURSE/PATIENT，CHECK 限定"
        varchar doctor_no FK,UK "DOCTOR 关联，唯一"
        varchar nurse_no FK,UK "NURSE 关联，唯一"
        varchar admission_no FK,UK "PATIENT 关联，唯一"
        tinyint status "1=启用 0=停用，CHECK 限定"
        datetime created_at
        datetime updated_at
    }
```

## 2. 外键清单（17 条，均 ON DELETE RESTRICT / ON UPDATE RESTRICT）

| 序号 | 子表.字段 | 父表.字段 | 可空 |
| --- | --- | --- | --- |
| 1 | `nurse.room_no` | `operating_room.room_no` | 是 |
| 2 | `bed.nurse_no` | `nurse.nurse_no` | 是 |
| 3 | `patient.bed_id` | `bed.bed_id` | 是 |
| 4 | `surgery.room_no` | `operating_room.room_no` | 否 |
| 5 | `surgery.doctor_no` | `doctor.doctor_no` | 否 |
| 6 | `surgery.admission_no` | `patient.admission_no` | 否 |
| 7 | `diagnosis.doctor_no` | `doctor.doctor_no` | 否 |
| 8 | `diagnosis.admission_no` | `patient.admission_no` | 否 |
| 9 | `receipt.admission_no` | `patient.admission_no` | 否 |
| 10 | `assistance.surgery_no` | `surgery.surgery_no` | 否 |
| 11 | `assistance.doctor_no` | `doctor.doctor_no` | 是 |
| 12 | `assistance.nurse_no` | `nurse.nurse_no` | 是 |
| 13 | `prescription.admission_no` | `patient.admission_no` | 否 |
| 14 | `prescription.doctor_no` | `doctor.doctor_no` | 否 |
| 15 | `sys_user.doctor_no` | `doctor.doctor_no` | 是 |
| 16 | `sys_user.nurse_no` | `nurse.nurse_no` | 是 |
| 17 | `sys_user.admission_no` | `patient.admission_no` | 是 |

## 3. 主要业务关系说明

**手术室与人员。** 手术室是基础表，护士可通过 `nurse.room_no` 固定归属某个手术室（可为空，仅表示归属，不限制实际参与的手术），手术通过 `surgery.room_no` 指定执行手术室。

**病床与患者。** 病床通过 `bed.nurse_no` 指定负责护士；患者的 `patient.bed_id` 指向本次住院分配的病床，出院后仍保留该值作为历史追溯，因此同一张病床会被多条历史住院记录引用。`patient.ward_no` 只是分床时从病床同步过来的**病房号快照，不是外键**，病床搬迁不会回写历史记录。

**手术。** 一条手术记录同时关联手术室、主刀医生与住院号，三者都是必填外键。手术与协助是典型的一对多：一条手术可有多条协助记录。

**协助。** `assistance` 采用 both 设计，`doctor_no` 与 `nurse_no` **有且仅有一个非空**（由 CHECK 约束 `chk_assistance_assistant_identity` 保证）。同一台手术不能重复添加同一医生或同一护士，由 `uk_assistance_surgery_doctor`、`uk_assistance_surgery_nurse` 两个唯一键保证。

**诊断与收费。** 诊断书关联出具医生与住院号；收据只关联住院号。`receipt.cashier` 是收款员姓名/用户名的**纯文本快照，不是 `sys_user` 外键**，历史上不随用户改名而变化。

**处方。** `prescription` 是**药品明细行表**，不是处方单头表：主键是自增 `id`，`prescription_no` 在多行间重复出现，同一处方的不同药品各占一行。`(prescription_no, drug_name, spec)` 组成唯一键，防止同一处方下重复录入相同药品与规格；`quantity > 0`、`cost >= 0` 由 CHECK 约束保证。**没有剂量、频次、单价、库存等字段。**

**系统用户。** `sys_user` 通过 `doctor_no` / `nurse_no` / `admission_no` 三个可空外键关联业务人员，三者又各自唯一，因此一个业务人员最多绑定一个账号。CHECK 约束 `chk_sys_user_role_business` 保证角色与关联字段严格对应：ADMIN 三者全空，DOCTOR 只有 `doctor_no`，NURSE 只有 `nurse_no`，PATIENT 只有 `admission_no`。

## 4. 关系基数一览

| 父表 | 子表 | 基数 | 说明 |
| --- | --- | --- | --- |
| operating_room | nurse | 1 : N（可空） | 一名护士至多固定归属一个手术室 |
| nurse | bed | 1 : N（可空） | 一名护士可负责多张病床 |
| bed | patient | 1 : N（可空） | 一张床可被多条历史住院记录引用 |
| operating_room | surgery | 1 : N | 一个手术室安排多台手术 |
| doctor | surgery | 1 : N | 一名医生可主刀多台手术 |
| patient | surgery | 1 : N | 一次住院可有多台手术 |
| doctor | diagnosis | 1 : N | 一名医生可开具多份诊断书 |
| patient | diagnosis | 1 : N | 一次住院可有多份诊断书 |
| patient | receipt | 1 : N | 一次住院可有多张收据 |
| surgery | assistance | 1 : N | 一台手术可有多名协助人员 |
| doctor / nurse | assistance | 1 : N（可空） | 协助记录二选一关联医生或护士 |
| patient | prescription | 1 : N | 一次住院可有多行处方明细 |
| doctor | prescription | 1 : N | 一名医生可开具多行处方明细 |
| doctor / nurse / patient | sys_user | 1 : 0..1 | 一个业务人员最多绑定一个登录账号 |
