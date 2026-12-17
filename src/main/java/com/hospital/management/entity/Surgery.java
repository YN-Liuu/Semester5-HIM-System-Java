package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 手术（对应表 surgery）。
 */
@Data
@TableName("surgery")
public class Surgery {

    /** 手术编号，业务主键，非自增 */
    @TableId(value = "surgery_no", type = IdType.INPUT)
    private String surgeryNo;

    /** 手术类型或名称 */
    private String type;

    /** 手术日期 */
    private LocalDate surgeryDate;

    /** 计划开始时间，可为 null */
    private LocalTime startTime;

    /** 手术费用，不允许为负 */
    private BigDecimal cost;

    /** 手术室编号 */
    private String roomNo;

    /** 主刀医生工号 */
    private String doctorNo;

    /** 住院号 */
    private String admissionNo;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
