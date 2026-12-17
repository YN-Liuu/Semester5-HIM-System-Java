package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 处方药品行（对应表 prescription）。
 * single 设计：一条记录代表一张处方中的一种药品，处方单号在多行间可重复。
 */
@Data
@TableName("prescription")
public class Prescription {

    /** 处方药品行主键，数据库自增 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 处方单号，处方级分组标识，同张处方多行共用 */
    private String prescriptionNo;

    /** 药品名称 */
    private String drugName;

    /** 药品规格，无规格时为空字符串 */
    private String spec;

    /** 药品数量，必须大于 0 */
    private Integer quantity;

    /** 该行药品费用，不允许为负 */
    private BigDecimal cost;

    /** 住院号 */
    private String admissionNo;

    /** 开方医生工号 */
    private String doctorNo;

    /** 记录创建时间，兼作开方时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
