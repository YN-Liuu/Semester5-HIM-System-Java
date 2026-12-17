package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Receipt;
import com.hospital.management.mapper.PatientMapper;
import com.hospital.management.mapper.ReceiptMapper;
import com.hospital.management.service.ReceiptService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 收费记录服务实现。
 * 仅注入 PatientMapper 做患者存在性校验，不注入 PatientService，
 * 避免与 PatientServiceImpl -> ReceiptService 形成循环依赖。
 */
@Service
public class ReceiptServiceImpl extends ServiceImpl<ReceiptMapper, Receipt>
        implements ReceiptService {

    private final PatientMapper patientMapper;

    public ReceiptServiceImpl(PatientMapper patientMapper) {
        this.patientMapper = patientMapper;
    }

    @Override
    @Transactional
    public Receipt createReceipt(String receiptNo, String item, BigDecimal amount,
                                 String admissionNo, LocalDate payDate, String cashier) {
        String normalizedNo = trimToEmpty(receiptNo);
        String normalizedItem = trimToEmpty(item);
        String normalizedAdmissionNo = trimToEmpty(admissionNo);
        String normalizedCashier = trimToEmpty(cashier);

        requireText(normalizedNo, "收据编号", 20);
        requireText(normalizedItem, "收费项目", 100);
        if (amount == null) {
            throw new IllegalArgumentException("金额不能为空");
        }
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("金额不能小于0");
        }
        if (payDate == null) {
            throw new IllegalArgumentException("收费日期不能为空");
        }
        requireText(normalizedAdmissionNo, "患者住院号", 20);
        requireText(normalizedCashier, "收款员", 50);

        if (getById(normalizedNo) != null) {
            throw new IllegalArgumentException("收据编号 " + normalizedNo + " 已存在，请更换编号");
        }
        if (patientMapper.selectById(normalizedAdmissionNo) == null) {
            throw new IllegalArgumentException("住院记录 " + normalizedAdmissionNo + " 不存在");
        }

        Receipt receipt = new Receipt();
        receipt.setReceiptNo(normalizedNo);
        receipt.setItem(normalizedItem);
        receipt.setAmount(amount);
        receipt.setCashier(normalizedCashier);
        receipt.setPayDate(payDate);
        receipt.setAdmissionNo(normalizedAdmissionNo);
        if (!save(receipt)) {
            throw new IllegalStateException("收费记录保存失败，请重试");
        }
        return receipt;
    }

    private void requireText(String value, String label, int maxLength) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength + " 个字符");
        }
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
