package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.entity.Receipt;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 收费记录服务。
 */
public interface ReceiptService extends IService<Receipt> {

    /**
     * 新增收费记录。
     *
     * @param receiptNo   收据编号
     * @param item        收费项目
     * @param amount      金额
     * @param admissionNo 患者住院号
     * @param payDate     收款日期
     * @param cashier     收款员，由 Controller 从 Session 获取
     * @return 已保存的收费记录
     */
    Receipt createReceipt(String receiptNo, String item, BigDecimal amount,
                          String admissionNo, LocalDate payDate, String cashier);
}
