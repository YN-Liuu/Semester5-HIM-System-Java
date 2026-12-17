package com.hospital.management;

import com.hospital.management.entity.Receipt;
import com.hospital.management.service.ReceiptService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 收费新增服务层校验测试，全部使用事务回滚。
 */
@SpringBootTest
@Transactional
class ReceiptServiceTest {

    @Autowired
    private ReceiptService receiptService;

    @Test
    @DisplayName("合法收费记录可以新增")
    void createValidReceipt() {
        Receipt receipt = receiptService.createReceipt("TR1093S001", "测试收费",
                new BigDecimal("100.50"), "ZY20261201001",
                LocalDate.of(2026, 12, 10), "test-admin");

        assertNotNull(receipt);
        Receipt saved = receiptService.getById("TR1093S001");
        assertNotNull(saved);
        assertEquals("测试收费", saved.getItem());
        assertEquals(new BigDecimal("100.50"), saved.getAmount());
        assertEquals("test-admin", saved.getCashier());
        assertEquals(LocalDate.of(2026, 12, 10), saved.getPayDate());
        assertEquals("ZY20261201001", saved.getAdmissionNo());
    }

    @Test
    @DisplayName("重复收据编号被拒绝")
    void duplicateReceiptNoRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("R20261201001", "测试收费",
                        new BigDecimal("10.00"), "ZY20261201001",
                        LocalDate.of(2026, 12, 10), "test-admin"));
        assertEquals("收据编号 R20261201001 已存在，请更换编号", ex.getMessage());
    }

    @Test
    @DisplayName("不存在的住院号被拒绝且不产生记录")
    void missingPatientRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("TR1093S002", "测试收费",
                        new BigDecimal("10.00"), "ZY-NOT-EXIST",
                        LocalDate.of(2026, 12, 10), "test-admin"));
        assertEquals("住院记录 ZY-NOT-EXIST 不存在", ex.getMessage());
        assertNull(receiptService.getById("TR1093S002"));
    }

    @Test
    @DisplayName("负数金额被拒绝且不产生记录")
    void negativeAmountRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("TR1093S003", "测试收费",
                        new BigDecimal("-0.01"), "ZY20261201001",
                        LocalDate.of(2026, 12, 10), "test-admin"));
        assertEquals("金额不能小于0", ex.getMessage());
        assertNull(receiptService.getById("TR1093S003"));
    }

    @Test
    @DisplayName("金额为 0 按数据库约束允许")
    void zeroAmountAllowed() {
        Receipt receipt = receiptService.createReceipt("TR1093S004", "零金额测试",
                BigDecimal.ZERO, "ZY20261201001",
                LocalDate.of(2026, 12, 10), "test-admin");
        assertNotNull(receipt);
        assertEquals(new BigDecimal("0.00"), receiptService.getById("TR1093S004").getAmount());
    }

    @Test
    @DisplayName("收据编号、项目、日期必填及长度校验")
    void requiredAndLengthValidation() {
        assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("", "测试收费", BigDecimal.ONE,
                        "ZY20261201001", LocalDate.of(2026, 12, 10), "test-admin"));
        assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("D".repeat(21), "测试收费", BigDecimal.ONE,
                        "ZY20261201001", LocalDate.of(2026, 12, 10), "test-admin"));
        assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("TR1093S005", "", BigDecimal.ONE,
                        "ZY20261201001", LocalDate.of(2026, 12, 10), "test-admin"));
        assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("TR1093S006", "项".repeat(101), BigDecimal.ONE,
                        "ZY20261201001", LocalDate.of(2026, 12, 10), "test-admin"));
        assertThrows(IllegalArgumentException.class,
                () -> receiptService.createReceipt("TR1093S007", "测试收费", BigDecimal.ONE,
                        "ZY20261201001", null, "test-admin"));
    }
}
