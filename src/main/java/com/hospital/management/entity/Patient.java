package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 病人住院记录（对应表 patient）。
 * simple 设计：一条记录代表一次住院，住院号为业务主键。
 */
@Data
@TableName("patient")
public class Patient {

    /** 住院号，业务主键，非自增，新增时由应用赋值 */
    @TableId(value = "admission_no", type = IdType.INPUT)
    private String admissionNo;

    /** 姓名 */
    private String name;

    /** 性别：M=男，F=女 */
    private String gender;

    /** 家庭地址 */
    private String address;

    /** 病房编号快照，由分床时从 bed.ward_no 同步，不是外键 */
    private String wardNo;

    /** 本次住院分配的病床编号，出院后保留历史值 */
    private String bedId;

    /** 入院日期 */
    private LocalDate admissionDate;

    /** 出院日期，为 null 表示仍在院 */
    private LocalDate dischargeDate;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
