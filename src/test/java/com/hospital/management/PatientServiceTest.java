package com.hospital.management;

import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Patient;
import com.hospital.management.service.BedService;
import com.hospital.management.service.PatientService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 患者业务 Service 层测试：入院、分床、转床、出院、删除与并发编号生成。
 * 除并发与回滚用例外，写操作测试均在事务中执行并自动回滚。
 */
@SpringBootTest
class PatientServiceTest {

    @Autowired
    private PatientService patientService;

    @Autowired
    private BedService bedService;

    // ================= 入院登记 =================

    @Test
    @Transactional
    @DisplayName("入院但不分床成功，床位字段为 NULL")
    void admitWithoutBed() {
        Patient patient = patientService.admit("测试患者甲", "M", "广州市天河区测试路1号", LocalDate.now(), null);

        assertNotNull(patient.getAdmissionNo());
        assertNull(patient.getBedId(), "未分床时 bed_id 应为 NULL");
        assertNull(patient.getWardNo(), "未分床时 ward_no 应为 NULL");
        assertNull(patient.getDischargeDate(), "入院时不应有出院日期");

        Patient saved = patientService.getById(patient.getAdmissionNo());
        assertNotNull(saved, "住院记录应已写入数据库");
        assertEquals("测试患者甲", saved.getName());
        assertEquals("M", saved.getGender());
    }

    @Test
    @Transactional
    @DisplayName("入院并分床成功，床位被占用且病房号取自床位记录")
    void admitWithBed() {
        Patient patient = patientService.admit("测试患者乙", "F", null, LocalDate.now(), "303-1");

        Bed bed = bedService.getById("303-1");
        assertFalse(bed.getIsVacant(), "分配后床位应为占用");
        assertEquals("303-1", patient.getBedId());
        assertEquals(bed.getWardNo(), patient.getWardNo(), "病房号必须来自床位记录");
    }

    @Test
    @Transactional
    @DisplayName("入院分配到已占用床位失败且不写入患者记录")
    void admitWithOccupiedBedFails() {
        long before = patientService.count();

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.admit("测试患者丙", "M", null, LocalDate.now(), "301-1"));
        assertTrue(ex.getMessage().contains("已被占用"), "实际提示：" + ex.getMessage());
        assertEquals(before, patientService.count(), "失败后不应新增住院记录");
    }

    @Test
    @Transactional
    @DisplayName("入院分配到不存在的床位失败")
    void admitWithMissingBedFails() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> patientService.admit("测试患者丁", "M", null, LocalDate.now(), "BED-NOT-EXIST"));
        assertTrue(ex.getMessage().contains("不存在"), "实际提示：" + ex.getMessage());
    }

    @Test
    @Transactional
    @DisplayName("住院号格式为 ZY + 8 位日期 + 3 位序号")
    void admissionNoFormat() {
        LocalDate date = LocalDate.of(2026, 12, 15);
        Patient patient = patientService.admit("格式测试", "M", null, date, null);

        assertTrue(patient.getAdmissionNo().matches("ZY20261215\\d{3}"),
                "实际住院号：" + patient.getAdmissionNo());
    }

    @Test
    @Transactional
    @DisplayName("同日多次入院住院号不重复且连续递增")
    void sameDayNumbersIncrement() {
        LocalDate date = LocalDate.of(2026, 12, 15);
        Patient first = patientService.admit("同日测试一", "M", null, date, null);
        Patient second = patientService.admit("同日测试二", "F", null, date, null);

        assertTrue(!first.getAdmissionNo().equals(second.getAdmissionNo()), "同日住院号不应重复");
        int firstSeq = Integer.parseInt(first.getAdmissionNo().substring(10));
        int secondSeq = Integer.parseInt(second.getAdmissionNo().substring(10));
        assertEquals(firstSeq + 1, secondSeq, "序号应连续递增");
    }

    @Test
    @DisplayName("并发入院时住院号不重复")
    void concurrentAdmissionNumbersUnique() throws Exception {
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<String> admissionNos = java.util.Collections.synchronizedList(new ArrayList<>());
        List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<>());

        try {
            for (int i = 0; i < threads; i++) {
                final int index = i;
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        Patient patient = patientService.admit("并发测试" + index, "M", null, LocalDate.now(), null);
                        admissionNos.add(patient.getAdmissionNo());
                    } catch (Throwable t) {
                        errors.add(t);
                    }
                });
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS), "并发入院应在 30 秒内完成");

            assertEquals(0, errors.size(), "并发入院不应失败：" + errors);
            assertEquals(threads, admissionNos.size());
            Set<String> distinct = new HashSet<>(admissionNos);
            assertEquals(threads, distinct.size(), "并发生成的住院号必须互不相同：" + admissionNos);
        } finally {
            pool.shutdownNow();
            // 清理本次并发测试提交的真实数据
            for (String admissionNo : admissionNos) {
                patientService.removeById(admissionNo);
            }
        }
    }

    @Test
    @Transactional
    @DisplayName("性别非法与姓名为空被拒绝")
    void invalidBasicInfoRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> patientService.admit("测试", "X", null, LocalDate.now(), null));
        assertThrows(IllegalArgumentException.class,
                () -> patientService.admit("  ", "M", null, LocalDate.now(), null));
        assertThrows(IllegalArgumentException.class,
                () -> patientService.admit("测试", "M", null, null, null));
    }

    // ================= 修改基本信息 =================

    @Test
    @Transactional
    @DisplayName("修改姓名、性别、地址成功且不影响床位与住院日期")
    void updateBasicInfoKeepsBedAndDates() {
        Patient patient = patientService.admit("原名", "M", "旧地址", LocalDate.now(), "302-2");
        LocalDate admissionDate = patient.getAdmissionDate();

        patientService.updateBasicInfo(patient.getAdmissionNo(), "新名字", "F", "新地址");

        Patient updated = patientService.getById(patient.getAdmissionNo());
        assertEquals("新名字", updated.getName());
        assertEquals("F", updated.getGender());
        assertEquals("新地址", updated.getAddress());
        assertEquals("302-2", updated.getBedId(), "床位不应被修改");
        assertEquals("302", updated.getWardNo(), "病房号不应被修改");
        assertEquals(admissionDate, updated.getAdmissionDate(), "入院日期不应被修改");
        assertNull(updated.getDischargeDate(), "出院日期不应被修改");
    }

    @Test
    @Transactional
    @DisplayName("修改不存在的住院记录失败")
    void updateMissingRecordFails() {
        assertThrows(IllegalStateException.class,
                () -> patientService.updateBasicInfo("ZY-NOT-EXIST", "某人", "M", null));
    }

    // ================= 分床 =================

    @Test
    @Transactional
    @DisplayName("未分床在院患者分床成功")
    void assignBedSuccess() {
        Patient patient = patientService.admit("待分床患者", "M", null, LocalDate.now(), null);

        patientService.assignBed(patient.getAdmissionNo(), "303-1");

        Patient updated = patientService.getById(patient.getAdmissionNo());
        assertEquals("303-1", updated.getBedId());
        assertEquals("303", updated.getWardNo());
        assertFalse(bedService.getById("303-1").getIsVacant());
    }

    @Test
    @Transactional
    @DisplayName("已分床患者再次分床失败")
    void assignBedTwiceFails() {
        Patient patient = patientService.admit("已分床患者", "M", null, LocalDate.now(), "303-1");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.assignBed(patient.getAdmissionNo(), "302-2"));
        assertTrue(ex.getMessage().contains("已分配病床"), "实际提示：" + ex.getMessage());
        assertTrue(bedService.getById("302-2").getIsVacant(), "失败后目标床位应仍为空闲");
    }

    @Test
    @Transactional
    @DisplayName("已出院患者分床失败")
    void assignBedToDischargedFails() {
        Patient patient = patientService.admit("将出院患者", "M", null, LocalDate.now().minusDays(5), null);
        patientService.discharge(patient.getAdmissionNo(), LocalDate.now());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.assignBed(patient.getAdmissionNo(), "303-1"));
        assertTrue(ex.getMessage().contains("已出院"), "实际提示：" + ex.getMessage());
        assertTrue(bedService.getById("303-1").getIsVacant(), "已出院患者不应占用床位");
    }

    // ================= 转床 =================

    @Test
    @Transactional
    @DisplayName("转床成功：新床占用、旧床释放")
    void transferBedSuccess() {
        Patient patient = patientService.admit("转床患者", "M", null, LocalDate.now(), "302-2");
        assertFalse(bedService.getById("302-2").getIsVacant(), "前置条件：原床应被占用");

        patientService.transferBed(patient.getAdmissionNo(), "303-1");

        Patient updated = patientService.getById(patient.getAdmissionNo());
        assertEquals("303-1", updated.getBedId());
        assertEquals("303", updated.getWardNo());
        assertFalse(bedService.getById("303-1").getIsVacant(), "新床应为占用");
        assertTrue(bedService.getById("302-2").getIsVacant(), "旧床应被释放");
    }

    @Test
    @Transactional
    @DisplayName("转入已占用床位失败且原状态不变")
    void transferToOccupiedBedFails() {
        Patient patient = patientService.admit("转床失败患者", "M", null, LocalDate.now(), "302-2");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.transferBed(patient.getAdmissionNo(), "301-1"));
        assertTrue(ex.getMessage().contains("已被占用"), "实际提示：" + ex.getMessage());

        Patient after = patientService.getById(patient.getAdmissionNo());
        assertEquals("302-2", after.getBedId(), "失败后应仍在原床");
        assertFalse(bedService.getById("302-2").getIsVacant(), "原床应保持占用");
        assertFalse(bedService.getById("301-1").getIsVacant(), "目标床应保持原占用状态");
    }

    @Test
    @Transactional
    @DisplayName("转床到相同床位被拒绝")
    void transferToSameBedRejected() {
        Patient patient = patientService.admit("同床患者", "M", null, LocalDate.now(), "302-2");

        assertThrows(IllegalArgumentException.class,
                () -> patientService.transferBed(patient.getAdmissionNo(), "302-2"));
    }

    @Test
    @Transactional
    @DisplayName("未分床患者不能直接转床")
    void transferWithoutBedRejected() {
        Patient patient = patientService.admit("未分床转床", "M", null, LocalDate.now(), null);

        assertThrows(IllegalStateException.class,
                () -> patientService.transferBed(patient.getAdmissionNo(), "303-1"));
    }

    // ================= 出院 =================

    @Test
    @Transactional
    @DisplayName("出院成功：床位释放，历史床位信息保留")
    void dischargeSuccess() {
        Patient patient = patientService.admit("出院患者", "M", null, LocalDate.now().minusDays(3), "302-2");

        patientService.discharge(patient.getAdmissionNo(), LocalDate.now());

        Patient updated = patientService.getById(patient.getAdmissionNo());
        assertNotNull(updated.getDischargeDate());
        assertEquals("302-2", updated.getBedId(), "出院后 bed_id 必须保留");
        assertEquals("302", updated.getWardNo(), "出院后 ward_no 必须保留");
        assertTrue(bedService.getById("302-2").getIsVacant(), "床位应被释放");
    }

    @Test
    @Transactional
    @DisplayName("重复出院失败")
    void dischargeTwiceFails() {
        Patient patient = patientService.admit("重复出院", "M", null, LocalDate.now().minusDays(3), null);
        patientService.discharge(patient.getAdmissionNo(), LocalDate.now());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.discharge(patient.getAdmissionNo(), LocalDate.now()));
        assertTrue(ex.getMessage().contains("已出院"), "实际提示：" + ex.getMessage());
    }

    @Test
    @Transactional
    @DisplayName("出院日期早于入院日期失败")
    void dischargeBeforeAdmissionFails() {
        Patient patient = patientService.admit("日期校验", "M", null, LocalDate.now(), null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> patientService.discharge(patient.getAdmissionNo(), LocalDate.now().minusDays(1)));
        assertTrue(ex.getMessage().contains("不能早于入院日期"), "实际提示：" + ex.getMessage());
        assertNull(patientService.getById(patient.getAdmissionNo()).getDischargeDate());
    }

    @Test
    @DisplayName("出院过程中床位状态不一致时整体回滚")
    void dischargeRollsBackOnBedInconsistency() {
        Bed bed = new Bed();
        bed.setBedId("TBED900");
        bed.setWardNo("T-RB");
        bed.setBedNo("1");
        bed.setType("回滚测试床");
        bedService.save(bed);

        Patient patient = patientService.admit("回滚测试患者", "M", null, LocalDate.now(), "TBED900");
        try {
            // 人为制造不一致：床位已被占用却标记为空闲
            bedService.update(com.baomidou.mybatisplus.core.toolkit.Wrappers.<Bed>lambdaUpdate()
                    .eq(Bed::getBedId, "TBED900")
                    .set(Bed::getIsVacant, true));

            assertThrows(IllegalStateException.class,
                    () -> patientService.discharge(patient.getAdmissionNo(), LocalDate.now()));

            Patient after = patientService.getById(patient.getAdmissionNo());
            assertNull(after.getDischargeDate(), "失败后出院日期不应被提交");
        } finally {
            patientService.removeById(patient.getAdmissionNo());
            bedService.removeById("TBED900");
        }
    }

    // ================= 删除 =================

    @Test
    @Transactional
    @DisplayName("存在业务关联的住院记录无法删除并列出原因")
    void deleteReferencedRecordFails() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.deleteRecord("ZY20261125004"));
        String message = ex.getMessage();
        assertTrue(message.contains("无法删除"), "实际提示：" + message);
        assertTrue(message.contains("诊断书"), "应列出诊断书数量：" + message);
        assertTrue(message.contains("收据"), "应列出收据数量：" + message);
        assertTrue(message.contains("处方"), "应列出处方数量：" + message);
        assertTrue(message.contains("手术"), "应列出手术数量：" + message);
        assertNotNull(patientService.getById("ZY20261125004"), "被引用记录不应被删除");
    }

    @Test
    @Transactional
    @DisplayName("在院患者不允许直接删除")
    void deleteInHospitalRecordRejected() {
        Patient patient = patientService.admit("在院待删", "M", null, LocalDate.now(), null);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> patientService.deleteRecord(patient.getAdmissionNo()));
        assertTrue(ex.getMessage().contains("先办理出院"), "实际提示：" + ex.getMessage());
    }

    @Test
    @Transactional
    @DisplayName("无任何关联且已出院的临时患者可以删除")
    void deleteUnreferencedRecordSuccess() {
        Patient patient = patientService.admit("临时患者", "M", null, LocalDate.now().minusDays(2), null);
        patientService.discharge(patient.getAdmissionNo(), LocalDate.now());

        patientService.deleteRecord(patient.getAdmissionNo());

        assertNull(patientService.getById(patient.getAdmissionNo()), "删除后应查不到记录");
    }

    @Test
    @Transactional
    @DisplayName("删除不存在的住院记录失败")
    void deleteMissingRecordFails() {
        assertThrows(IllegalStateException.class, () -> patientService.deleteRecord("ZY-NOT-EXIST"));
    }
}
