package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 病床（对应表 bed）。
 */
@Data
@TableName("bed")
public class Bed {

    /** 病床编号，业务主键，非自增 */
    @TableId(value = "bed_id", type = IdType.INPUT)
    private String bedId;

    /** 病房号 */
    private String wardNo;

    /** 病房内床位号 */
    private String bedNo;

    /** 病床类型 */
    private String type;

    /** 空床标志：true=空闲，false=占用；仅表示病床当前是否空闲，与历史住院记录无关 */
    @TableField("is_vacant")
    private Boolean isVacant;

    /** 负责护士工号，可为 null */
    private String nurseNo;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
