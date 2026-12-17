package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 收据（对应表 receipt）。
 */
@Data
@TableName("receipt")
public class Receipt {

    /** 收据编号，业务主键，非自增 */
    @TableId(value = "receipt_no", type = IdType.INPUT)
    private String receiptNo;

    /** 收费项目 */
    private String item;

    /** 收费金额，不允许为负 */
    private BigDecimal amount;

    /** 收款员姓名或系统用户名，纯文本，不关联系统用户表 */
    private String cashier;

    /** 收款日期 */
    private LocalDate payDate;

    /** 住院号 */
    private String admissionNo;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
